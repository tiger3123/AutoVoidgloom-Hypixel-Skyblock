package local.voidgloom.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * 8-Step Slayer Quest Lifecycle FSM (Gate G6 / R07) with safe Hypixel chat & sidebar reconciliation.
 * PREFLIGHT -> QUEST_RECONCILE -> START_PENDING -> FARM -> SPAWN_PENDING -> BOSS -> LOOT -> QUEST_RECONCILE
 */
public final class QuestController {
    public static final int MAX_RETRIES_PER_CYCLE = 3;
    private static final Pattern FORMATTING = Pattern.compile("§.");
    private static final Pattern SERVER_TAG_PATTERN = Pattern.compile("\\b(?:mini|mega|m)\\d+[a-z]?\\b");
    private static final Pattern LOWER_TIER_VOIDGLOOM = Pattern.compile("\\bvoidgloom\\s+seraph\\s+(?:i{1,3}|[1-3])\\b");
    private static final Pattern TIER_FOUR_VOIDGLOOM = Pattern.compile("\\bvoidgloom\\s+seraph\\s+(?:iv|4)\\b");
    private static final Pattern ANY_VOIDGLOOM_TIER = Pattern.compile("\\bvoidgloom\\s+seraph\\s+(iv|iii|ii|i|[1-4])\\b");
    private static final Pattern PROGRESS_PATTERN = Pattern.compile(
            "(\\d[\\d,]*(?:\\.\\d+)?)\\s*([kmb])?\\s*/\\s*(\\d[\\d,]*(?:\\.\\d+)?)\\s*([kmb])?(?!\\s*/\\s*\\d)");

    public enum State {
        PREFLIGHT,
        QUEST_RECONCILE,
        START_PENDING,
        FARM,
        SPAWN_PENDING,
        BOSS,
        LOOT
    }

    public enum SidebarStatus {
        UNKNOWN,
        NONE,
        FARMING_VOIDGLOOM_IV,
        BOSS_READY,
        BOSS_SLAIN,
        OTHER_SLAYER
    }

    public record Options(boolean autoQuest, int cooldownTicks, boolean dispatchAllowed, int postKillGraceTicks) {
        public Options(boolean autoQuest, int cooldownTicks, boolean dispatchAllowed) {
            this(autoQuest, cooldownTicks, dispatchAllowed, 60);
        }
        public static Options disabled() { return new Options(false, 200, false, 60); }
    }

    private State state = State.PREFLIGHT;
    private SidebarStatus lastSidebarStatus = SidebarStatus.UNKNOWN;
    private long currentTick;
    private long stateEnterTick;
    private int combatXpAccumulated;
    private boolean questActive;
    private boolean completionConsumed;
    private boolean needsBatphone;
    private long lastChatActiveTick = -10_000;
    private long lastCommandTick = -10_000;
    private long lastBossCompletedTick = -10_000;
    private boolean hypixelAutoSlayerDetected;
    private int retriesInCycle;
    private boolean retryCapReached;
    private boolean rareLootActive;

    public State state() { return state; }
    public SidebarStatus sidebarStatus() { return lastSidebarStatus; }
    public boolean isQuestActive() { return questActive; }
    public boolean needsBatphone() { return needsBatphone; }
    public boolean isHypixelAutoSlayerDetected() { return hypixelAutoSlayerDetected; }
    public int combatXpAccumulated() { return combatXpAccumulated; }
    public int retriesInCycle() { return retriesInCycle; }
    public boolean isRetryCapReached() { return retryCapReached; }
    public long lastCommandTick() { return lastCommandTick; }
    public long stateEnterTick() { return stateEnterTick; }

    private void transition(State next, long tick) {
        state = next;
        stateEnterTick = tick;
        rareLootActive = false;
    }

    public void noteRareLootActive() {
        if (state == State.LOOT) {
            rareLootActive = true;
        }
    }

    public void onChatMessage(String rawMessage) {
        onChatMessage(rawMessage, currentTick);
    }

    public void onChatMessage(String rawMessage, long tick) {
        if (rawMessage == null) return;
        String stripped = FORMATTING.matcher(rawMessage).replaceAll("");
        for (String rawLine : stripped.split("\\R")) {
            String message = rawLine.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
            if (message.isEmpty()) continue;
            if (message.contains(": ")
                    && !message.startsWith("slayer quest:")
                    && !message.startsWith("auto-slayer:")
                    && !message.startsWith("✆")
                    && !message.startsWith("[npc] maddox")) continue;

            if (message.contains("auto-slayer")) {
                hypixelAutoSlayerDetected = true;
                if (message.startsWith("auto-slayer:")) {
                    message = message.substring("auto-slayer:".length()).strip();
                }
            }
            if (message.equals("slayer quest complete!") || message.equals("slayer quest completed!")
                    || message.equals("nice! slayer boss slain!")
                    || message.startsWith("voidgloom seraph") && message.contains("defeated")
                    || message.startsWith("talk to maddox to claim")) {
                questActive = false;
                lastBossCompletedTick = tick;
                retriesInCycle = 0;
                retryCapReached = false;
                if (!completionConsumed) {
                    completionConsumed = true;
                    transition(State.LOOT, tick);
                }
            } else if (message.startsWith("slayer quest started!") || message.startsWith("slayer quest: voidgloom seraph")
                    || message.contains("you already have an active slayer quest")) {
                if (isOtherSlayerBoss(message)) continue;
                if (lastBossCompletedTick >= 0 && tick - lastBossCompletedTick <= 140 && tick - lastCommandTick > 40) {
                    hypixelAutoSlayerDetected = true;
                }
                questActive = true;
                lastChatActiveTick = tick;
                retriesInCycle = 0;
                retryCapReached = false;
                completionConsumed = false;
                transition(State.FARM, tick);
            } else if (message.contains("you need a booster cookie")
                    || message.contains("maddox batphone")
                    || message.contains("you don't have an abiphone")
                    || message.contains("you do not have an abiphone")
                    || message.contains("cannot call maddox")
                    || message.contains("don't have maddox")) {
                needsBatphone = true;
            } else if (message.startsWith("your slayer boss has spawned") || message.equals("boss spawned!")
                    || (message.contains("slayer boss!") && message.contains("spawned"))
                    || (message.contains("voidgloom seraph") && message.contains("spawned") && !message.contains("spawning"))) {
                questActive = true;
                lastChatActiveTick = tick;
                retriesInCycle = 0;
                retryCapReached = false;
                completionConsumed = false;
                transition(State.BOSS, tick);
            } else if (message.contains("slayer boss spawning") || message.contains("your slayer boss is spawning")
                    || (state == State.FARM && tick - stateEnterTick > 25
                            && (lastBossCompletedTick < 0 || tick - lastBossCompletedTick > 25)
                            && message.startsWith("autopet equipped your") && !message.contains("enderman!"))) {
                questActive = true;
                lastChatActiveTick = tick;
                retriesInCycle = 0;
                retryCapReached = false;
                completionConsumed = false;
                if (state != State.BOSS) {
                    transition(State.SPAWN_PENDING, tick);
                }
            } else if (message.equals("slayer quest failed!") || message.equals("you died! slayer quest failed!")
                    || message.equals("your slayer quest has been cancelled!")) {
                questActive = false;
                lastBossCompletedTick = -10_000;
                retriesInCycle = 0;
                retryCapReached = false;
                completionConsumed = false;
                transition(State.QUEST_RECONCILE, tick);
            }
        }
    }

    public static SidebarStatus parseSidebar(List<String> rawLines) {
        return parseSidebar(rawLines, 4);
    }

    public static SidebarStatus parseSidebar(List<String> rawLines, int desiredTier) {
        if (rawLines == null || rawLines.isEmpty()) return SidebarStatus.UNKNOWN;
        int safeTier = Math.clamp(desiredTier, 1, 4);
        List<String> lines = new ArrayList<>(rawLines.size());
        for (String raw : rawLines) {
            if (raw == null) continue;
            String normalized = FORMATTING.matcher(raw).replaceAll("").trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
            if (!normalized.isEmpty()) lines.add(normalized);
        }
        if (lines.isEmpty()) return SidebarStatus.UNKNOWN;

        int slayerIdx = -1;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.equals("slayer quest") || line.startsWith("slayer quest:") || line.endsWith("slayer quest")) {
                slayerIdx = i;
                break;
            }
        }

        if (slayerIdx < 0) {
            for (String line : lines) {
                if (line.contains("skyblock") || line.contains("purse:") || line.contains("bits:")
                        || line.contains("coins") || line.contains("bank")
                        || line.contains("the end") || line.contains("void sepulture")
                        || line.contains("zealot bruiser") || line.contains("hideout")
                        || line.contains("dragon's nest") || line.contains("zealot") || line.contains("end island")
                        || SERVER_TAG_PATTERN.matcher(line).find()) {
                    return SidebarStatus.NONE;
                }
            }
            return SidebarStatus.UNKNOWN;
        }

        StringBuilder block = new StringBuilder();
        int end = Math.min(lines.size(), slayerIdx + 5);
        for (int i = slayerIdx + 1; i < end; i++) {
            if (!block.isEmpty()) block.append(' ');
            block.append(lines.get(i));
        }
        String summary = block.toString();
        if (summary.isEmpty()) return SidebarStatus.UNKNOWN;

        if (isOtherSlayerBoss(summary)) return SidebarStatus.OTHER_SLAYER;
        int parsedTier = extractVoidgloomTier(summary);
        if (parsedTier > 0 && parsedTier != safeTier) return SidebarStatus.OTHER_SLAYER;

        if (summary.contains("boss slain!")) return SidebarStatus.BOSS_SLAIN;
        if (summary.contains("slay the boss") || summary.contains("boss spawning")) return SidebarStatus.BOSS_READY;

        boolean matchesTier = safeTier == 4 ? TIER_FOUR_VOIDGLOOM.matcher(summary).find() : parsedTier == safeTier;
        if (matchesTier && isProgressComplete(summary)) {
            return SidebarStatus.BOSS_READY;
        }
        if (matchesTier
                && (summary.contains("kills")
                        || summary.contains("combat xp")
                        || summary.contains("slay endermen")
                        || summary.contains("kill endermen")
                        || PROGRESS_PATTERN.matcher(summary).find())) {
            return SidebarStatus.FARMING_VOIDGLOOM_IV;
        }
        return SidebarStatus.UNKNOWN;
    }

    private static boolean isProgressComplete(String summary) {
        var m = PROGRESS_PATTERN.matcher(summary);
        while (m.find()) {
            double cur = parseScaledNumber(m.group(1), m.group(2));
            double total = parseScaledNumber(m.group(3), m.group(4));
            if (Double.isFinite(cur) && Double.isFinite(total) && total > 0.0 && cur + 1e-6 >= total) {
                return true;
            }
        }
        return false;
    }

    private static double parseScaledNumber(String num, String suffix) {
        if (num == null || num.isEmpty()) return Double.NaN;
        try {
            double value = Double.parseDouble(num.replace(",", "").trim());
            if (suffix != null && !suffix.isEmpty()) {
                value *= switch (suffix.toLowerCase(Locale.ROOT)) {
                    case "k" -> 1_000.0;
                    case "m" -> 1_000_000.0;
                    case "b" -> 1_000_000_000.0;
                    default -> 1.0;
                };
            }
            return value;
        } catch (NumberFormatException ignored) {
            return Double.NaN;
        }
    }

    private static int extractVoidgloomTier(String lower) {
        var m = ANY_VOIDGLOOM_TIER.matcher(lower);
        if (!m.find()) return -1;
        return switch (m.group(1)) {
            case "1", "i" -> 1;
            case "2", "ii" -> 2;
            case "3", "iii" -> 3;
            case "4", "iv" -> 4;
            default -> -1;
        };
    }

    private static boolean isOtherSlayerBoss(String lower) {
        return lower.contains("revenant") || lower.contains("tarantula") || lower.contains("sven")
                || lower.contains("inferno") || lower.contains("riftstalker");
    }

    @SuppressWarnings("unused")
    private static boolean isOtherSlayerText(String lower) {
        return isOtherSlayerBoss(lower) || LOWER_TIER_VOIDGLOOM.matcher(lower).find();
    }

    public void onSidebar(SidebarStatus status, long tick) {
        SidebarStatus resolved = status == null ? SidebarStatus.UNKNOWN : status;
        lastSidebarStatus = resolved;
        switch (resolved) {
            case FARMING_VOIDGLOOM_IV -> {
                if (lastBossCompletedTick >= 0 && tick - lastBossCompletedTick <= 140 && tick - lastCommandTick > 40) {
                    hypixelAutoSlayerDetected = true;
                }
                questActive = true;
                retriesInCycle = 0;
                retryCapReached = false;
                completionConsumed = false;
                if (state == State.PREFLIGHT || state == State.QUEST_RECONCILE || state == State.START_PENDING
                        || (state == State.SPAWN_PENDING && tick - stateEnterTick > 18)) {
                    transition(State.FARM, tick);
                }
            }
            case BOSS_READY -> {
                questActive = true;
                retriesInCycle = 0;
                retryCapReached = false;
                completionConsumed = false;
                if (state != State.BOSS && state != State.SPAWN_PENDING) {
                    transition(State.SPAWN_PENDING, tick);
                }
            }
            case BOSS_SLAIN -> {
                questActive = false;
                if (lastBossCompletedTick < 0 || tick - lastBossCompletedTick > 100) {
                    lastBossCompletedTick = tick;
                }
                retriesInCycle = 0;
                retryCapReached = false;
                if (!completionConsumed && state != State.LOOT) {
                    completionConsumed = true;
                    transition(State.LOOT, tick);
                }
            }
            case NONE -> {
                if (!questActive || tick - lastChatActiveTick >= 40) {
                    questActive = false;
                }
                completionConsumed = false;
            }
            case OTHER_SLAYER -> questActive = false;
            case UNKNOWN -> { /* Retain current questActive when sidebar is missing/ambiguous. */ }
        }
    }

    public void update(long tick, boolean bossTracking, boolean bossSucceeded, boolean lootDone, Runnable commandDispatcher) {
        update(tick, bossTracking, bossSucceeded, lootDone,
                commandDispatcher == null ? null : () -> {
                    commandDispatcher.run();
                    return true;
                },
                Options.disabled());
    }

    public void update(long tick, boolean bossTracking, boolean bossSucceeded, boolean lootDone,
                       BooleanSupplier commandDispatcher, Options options) {
        currentTick = tick;
        Options opts = options == null ? Options.disabled() : options;
        int cooldown = Math.clamp(opts.cooldownTicks(), 100, 1200);

        if (bossTracking) {
            questActive = true;
            retriesInCycle = 0;
            retryCapReached = false;
            completionConsumed = false;
            if (state != State.BOSS) transition(State.BOSS, tick);
            return;
        }

        switch (state) {
            case PREFLIGHT -> transition(State.QUEST_RECONCILE, tick);
            case QUEST_RECONCILE -> {
                int effectiveGrace = hypixelAutoSlayerDetected
                        ? Math.max(opts.postKillGraceTicks(), 120)
                        : Math.max(0, opts.postKillGraceTicks());
                boolean inPostKillGrace = lastBossCompletedTick >= 0 && tick - lastBossCompletedTick < effectiveGrace;
                if (questActive) {
                    transition(State.FARM, tick);
                } else if (opts.autoQuest() && opts.dispatchAllowed() && !inPostKillGrace
                        && (lastSidebarStatus == SidebarStatus.NONE || lastSidebarStatus == SidebarStatus.BOSS_SLAIN)
                        && !retryCapReached && retriesInCycle < MAX_RETRIES_PER_CYCLE
                        && tick - lastCommandTick >= cooldown
                        && commandDispatcher != null && commandDispatcher.getAsBoolean()) {
                    lastCommandTick = tick;
                    retriesInCycle++;
                    if (retriesInCycle >= MAX_RETRIES_PER_CYCLE) retryCapReached = true;
                    transition(State.START_PENDING, tick);
                }
            }
            case START_PENDING -> {
                if (questActive) {
                    retriesInCycle = 0;
                    retryCapReached = false;
                    transition(State.FARM, tick);
                } else if (tick - stateEnterTick >= cooldown) {
                    transition(State.QUEST_RECONCILE, tick);
                }
            }
            case FARM, SPAWN_PENDING -> {
                if (!questActive && lastSidebarStatus == SidebarStatus.NONE) {
                    transition(State.QUEST_RECONCILE, tick);
                }
            }
            case BOSS -> {
                if (bossSucceeded) {
                    questActive = false;
                    lastBossCompletedTick = tick;
                    retriesInCycle = 0;
                    retryCapReached = false;
                    if (!completionConsumed) {
                        completionConsumed = true;
                        transition(State.LOOT, tick);
                    }
                }
            }
            case LOOT -> {
                int maxLootTicks = rareLootActive ? 150 : 50;
                if (lootDone || tick - stateEnterTick >= maxLootTicks) {
                    transition(State.QUEST_RECONCILE, tick);
                }
            }
        }
    }

    public void addCombatXp(int xp) {
        combatXpAccumulated += Math.max(0, xp);
    }

    public void reset() {
        state = State.PREFLIGHT;
        lastSidebarStatus = SidebarStatus.UNKNOWN;
        currentTick = 0;
        stateEnterTick = 0;
        combatXpAccumulated = 0;
        questActive = false;
        completionConsumed = false;
        needsBatphone = false;
        lastChatActiveTick = -10_000;
        lastCommandTick = -10_000;
        lastBossCompletedTick = -10_000;
        hypixelAutoSlayerDetected = false;
        retriesInCycle = 0;
        retryCapReached = false;
        rareLootActive = false;
    }

    public void markActiveFromMenu(long tick) {
        questActive = true;
        lastChatActiveTick = tick;
        retriesInCycle = 0;
        retryCapReached = false;
        completionConsumed = false;
        transition(State.FARM, tick);
    }
}
