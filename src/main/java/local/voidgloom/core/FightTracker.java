package local.voidgloom.core;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import local.voidgloom.core.Frame.Body;
import local.voidgloom.core.Frame.Position;
import local.voidgloom.core.Frame.Signal;
import local.voidgloom.core.Labels.Evidence;

public final class FightTracker {
    public static final long MAX_HP = 210_000_000;
    public static final int GLYPH_WINDOW_TICKS = 100;
    private static final long[] SHIELD_HP = {140_000_000, 70_000_000};
    private static final long[] RADIATION_HP = {175_000_000, 105_000_000, 35_000_000};
    private static final int LABEL_GRACE = 28;
    private static final int TRACKING_GRACE = 40;
    private static final int RADIATION_WINDUP_TICKS = 40;

    public enum Status { WAITING, TRACKING, LOST, SUCCEEDED, FAILED }
    public enum Shield { UNKNOWN, EXPECTED, ACTIVE, CLEARED }
    public enum Radiation { UNKNOWN, EXPECTED, PREPARING, ESTIMATED_ACTIVE, ACTIVE, ENDED }
    public enum GlyphStage { FLYING, LANDED, MISSING, RESOLVED, WINDOW_ELAPSED }
    public enum HeadStage { PRESENT, MISSING, CLEARED }
    public enum FarmTarget { ENDERMAN, ZEALOT, ZEALOT_BRUISER, VOIDLING_FANATIC, VOIDLING_EXTREMIST, TIER_FOUR_MINIBOSS, SPECIAL_ZEALOT }

    public record Glyph(UUID id, GlyphStage stage, Position position, Long deadline) { }
    public record Head(UUID id, HeadStage stage, Position position) { }
    public record View(Status status, UUID boss, long tick, Long hp, Integer secondsLeft,
                       Shield shield, Integer hitsLeft, int shieldRounds, boolean shieldExpected,
                       Radiation radiation, int radiationRounds, boolean radiationExpected,
                       boolean holdingBeacon, boolean releaseObserved, boolean glyphEligible,
                       boolean headsEligible, List<Glyph> glyphs, List<Head> heads) { }

    public static long maxHpForTier(int tier) {
        return switch (Math.clamp(tier, 1, 4)) {
            case 1 -> 300_000L;
            case 2 -> 12_000_000L;
            case 3 -> 50_000_000L;
            default -> MAX_HP;
        };
    }

    private final UUID session;
    private final String player;
    private final int targetTier;
    private final LinkedHashSet<UUID> retired = new LinkedHashSet<>();
    private long tick = -1;
    private long candidateTick;
    private UUID candidate;
    private UUID terminalBoss;
    private Status terminalStatus;
    private Fight fight;

    public FightTracker(UUID session, String player) {
        this(session, player, 4);
    }

    public FightTracker(UUID session, String player, int targetTier) {
        this.session = Objects.requireNonNull(session);
        this.player = Objects.requireNonNull(player);
        this.targetTier = Math.clamp(targetTier, 1, 4);
    }

    public UUID trackedBoss() {
        return fight == null ? null : fight.id;
    }

    /** Remaining observed mounted windup, including frames where other mechanics have priority. */
    public Integer radiationWindupTicks() {
        if (fight == null || fight.lastSeen != tick || fight.radiation != Radiation.PREPARING) return null;
        return Math.clamp(RADIATION_WINDUP_TICKS - (tick - fight.mountedSince), 0, RADIATION_WINDUP_TICKS);
    }

    public record Observation(View view, Map<UUID, FarmTarget> farmTargets, boolean pendingBoss) { }

    public static Set<UUID> namedSeraphs(Frame frame) {
        Set<UUID> matches = new HashSet<>();
        Labels.associate(frame).forEach((id, evidence) -> {
            if (!evidence.otherMob() && evidence.tiers().size() == 1) matches.add(id);
        });
        return Set.copyOf(matches);
    }

    public View accept(Frame frame) {
        return observe(frame, false).view();
    }

    public Observation acceptLive(Frame frame, boolean classifyFarmTargets) {
        return observe(frame, classifyFarmTargets);
    }

    private Observation observe(Frame frame, boolean classifyFarmTargets) {
        if (!session.equals(frame.session()) || !player.equals(frame.player()) || frame.tick() <= tick) {
            return new Observation(view(), Map.of(), false);
        }
        tick = frame.tick();
        Map<UUID, Evidence> labels = Labels.associate(frame);
        updateFight(frame, labels);
        boolean pendingBoss = fight == null && frame.bodies().stream().map(Body::id)
                .anyMatch(id -> !retired.contains(id) && ownedTargetBoss(labels.get(id)));
        var targets = new LinkedHashMap<UUID, FarmTarget>();
        if (classifyFarmTargets && fight == null && !pendingBoss) {
            for (Body body : frame.bodies()) {
                Evidence evidence = labels.get(body.id());
                if (evidence == null || !evidence.tiers().isEmpty() || !evidence.owners().isEmpty()
                        || evidence.mobs().size() != 1) continue;
                switch (evidence.mobs().iterator().next()) {
                    case ENDERMAN -> targets.put(body.id(), FarmTarget.ENDERMAN);
                    case ZEALOT -> targets.put(body.id(), FarmTarget.ZEALOT);
                    case ZEALOT_BRUISER -> targets.put(body.id(), FarmTarget.ZEALOT_BRUISER);
                    case VOIDLING_FANATIC -> targets.put(body.id(), FarmTarget.VOIDLING_FANATIC);
                    case VOIDLING_EXTREMIST -> targets.put(body.id(), FarmTarget.VOIDLING_EXTREMIST);
                    case SPECIAL_ZEALOT -> targets.put(body.id(), FarmTarget.SPECIAL_ZEALOT);
                    case TIER_FOUR_MINIBOSS -> targets.put(body.id(), FarmTarget.TIER_FOUR_MINIBOSS);
                    case OTHER -> { }
                }
            }
        }
        return new Observation(view(), Map.copyOf(targets), pendingBoss);
    }

    private void updateFight(Frame frame, Map<UUID, Evidence> labels) {
        // An outcome may arrive after the entity has despawned. A contradictory nameplate still wins.
        if (fight != null && !contradicted(labels.get(fight.id))) {
            Status outcome = outcome(frame);
            if (outcome != null) {
                finish(outcome);
                return;
            }
        }
        Body body = updateIdentity(frame, labels);
        if (fight == null) return;

        if (body != null) {
            Evidence bossEvidence = labels.get(fight.id);
            if (bossEvidence != null && bossEvidence.contradictsOwner(player)) {
                bossEvidence = null;
            }
            fight.observe(body, bossEvidence, tick);
            for (Signal signal : frame.signals()) {
                if (fight.id.equals(signal.boss())) fight.signal(signal, tick);
            }
        }
        fight.advance(tick);
    }

    private Status outcome(Frame frame) {
        boolean success = false;
        boolean failure = false;
        for (Signal signal : frame.signals()) {
            if (!fight.id.equals(signal.boss())) continue;
            success |= signal.kind() == Frame.SignalKind.SUCCESS;
            failure |= signal.kind() == Frame.SignalKind.FAILED;
        }
        if (success == failure) return null;
        return success ? Status.SUCCEEDED : Status.FAILED;
    }

    private boolean contradicted(Evidence evidence) {
        if (evidence == null) return false;
        if (evidence.contradictsOwner(player)) return true;
        String targetToken = switch (Math.clamp(targetTier, 1, 4)) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            default -> "IV";
        };
        boolean wrongExplicitTier = evidence.tiers().stream()
                .anyMatch(t -> !"ANY".equals(t) && !targetToken.equals(t));
        if (wrongExplicitTier) return true;
        return evidence.otherMob() && evidence.tiers().isEmpty() && evidence.owners().isEmpty();
    }

    private Body updateIdentity(Frame frame, Map<UUID, Evidence> labels) {
        if (fight != null) {
            Evidence evidence = labels.get(fight.id);
            if (contradicted(evidence)) {
                finish(null);
            } else {
                if (ownedTargetBoss(evidence)) fight.identitySeen = tick;
                for (Body body : frame.bodies()) {
                    if (fight.id.equals(body.id())) {
                        fight.identitySeen = tick;
                        return body;
                    }
                }
                if (tick - fight.lastSeen <= TRACKING_GRACE) return null;
                finish(null);
            }
        }

        Body possible = null;
        for (Body body : frame.bodies()) {
            Evidence evidence = labels.get(body.id());
            if (retired.contains(body.id()) || !ownedTargetBoss(evidence)) continue;
            if (possible != null) {
                candidate = null;
                return null;
            }
            possible = body;
        }
        if (possible == null) {
            candidate = null;
            return null;
        }
        if (possible.id().equals(candidate) && tick > candidateTick && tick - candidateTick <= 6) {
            fight = new Fight(possible.id(), tick, targetTier);
            terminalBoss = null;
            terminalStatus = null;
            candidate = null;
            return possible;
        }
        candidate = possible.id();
        candidateTick = tick;
        return null;
    }

    private boolean ownedTargetBoss(Evidence evidence) {
        return evidence != null && evidence.matchesTier(targetTier) && evidence.ownedBy(player);
    }

    private void finish(Status status) {
        if (status != null) {
            retired.add(fight.id);
            if (retired.size() > 64) retired.removeFirst();
        }
        terminalBoss = status == null ? null : fight.id;
        terminalStatus = status;
        fight = null;
    }

    public View view() {
        if (fight == null) {
            return new View(terminalStatus == null ? Status.WAITING : terminalStatus, terminalBoss, tick, null, null,
                    Shield.UNKNOWN, null, 0, false, Radiation.UNKNOWN, 0, false, false, false,
                    false, false, List.of(), List.of());
        }
        return fight.view(tick);
    }

    private static final class Fight {
        private final UUID id;
        private final long maxHp;
        private final long[] shieldHp;
        private final long[] radiationHp;
        private final Map<UUID, Glyph> glyphs = new LinkedHashMap<>();
        private final Map<UUID, Head> heads = new LinkedHashMap<>();
        private long lastSeen = -1;
        private long identitySeen;
        private long lastHitSeen = -1;
        private Long previousHp;
        private Long hp;
        private Integer seconds;
        private Integer hits;
        private Integer lastReportedHits;
        private int shieldRounds;
        private int radiationRounds;
        private int shieldThresholds;
        private int radiationThresholds;
        private boolean shieldExpected;
        private boolean radiationExpected;
        private boolean holding;
        private boolean mounted;
        private long mountedSince;
        private long releaseTick = -1;
        private boolean glyphEligible;
        private boolean headsEligible;
        private boolean sawHitsWithoutHp;
        private int hpWithoutHitsTicks;
        private int unexpectedHitsTicks;
        private boolean initialShieldGuessed;
        private Shield shield = Shield.UNKNOWN;
        private Radiation radiation = Radiation.UNKNOWN;

        private Fight(UUID id, long tick, int targetTier) {
            this.id = id;
            this.maxHp = maxHpForTier(targetTier);
            this.shieldHp = switch (targetTier) {
                case 1 -> new long[] {200_000L, 100_000L};
                case 2 -> new long[] {8_000_000L, 4_000_000L};
                case 3 -> new long[] {33_333_333L, 16_666_666L};
                default -> SHIELD_HP;
            };
            this.radiationHp = switch (targetTier) {
                case 1, 2 -> new long[0];
                case 3 -> new long[] {41_666_666L, 25_000_000L, 8_333_333L};
                default -> RADIATION_HP;
            };
            identitySeen = tick;
        }

        private void observe(Body body, Evidence evidence, long tick) {
            boolean consecutive = lastSeen == tick - 1;
            if (!consecutive && lastSeen >= 0) {
                boolean longGap = tick - lastSeen > 15;
                if (longGap) {
                    glyphs.replaceAll((id, glyph) -> switch (glyph.stage()) {
                        case FLYING, LANDED -> new Glyph(id, GlyphStage.MISSING, glyph.position(), glyph.deadline());
                        default -> glyph;
                    });
                } else {
                    glyphs.replaceAll((id, glyph) -> glyph.stage() == GlyphStage.LANDED
                            && glyph.deadline() != null && tick >= glyph.deadline()
                            ? new Glyph(id, GlyphStage.WINDOW_ELAPSED, glyph.position(), glyph.deadline())
                            : glyph);
                }
                heads.replaceAll((id, head) -> head.stage() == HeadStage.PRESENT
                        ? new Head(id, HeadStage.MISSING, head.position()) : head);
                radiation = Radiation.UNKNOWN;
            }
            if (holding && !body.holdingBeacon() && consecutive) releaseTick = tick;
            holding = body.holdingBeacon();
            glyphEligible |= holding;
            if (holding || !consecutive) releaseTick = -1;

            hp = evidence == null ? null : evidence.hp();
            seconds = evidence == null ? null : evidence.secondsLeft();
            Integer observedHits = evidence == null ? null : evidence.hitCount();
            if (observedHits != null && shield != Shield.ACTIVE && shieldRounds >= 1 && !shieldExpected) {
                if (shieldRounds > shieldHp.length) {
                    observedHits = null;
                    unexpectedHitsTicks = 0;
                } else if (hp != null) {
                    // Boss nameplate is still explicitly showing HP alongside a stray Hits stand -> strict 2% guard.
                    if (hp > Math.round(shieldHp[shieldRounds - 1] * 1.02)) {
                        observedHits = null;
                        unexpectedHitsTicks = 0;
                    } else if (++unexpectedHitsTicks < 2) {
                        observedHits = null;
                    }
                } else {
                    // Live Hypixel replaces HP with "100 Hits" inline (hp == null). Allow up to 25% pre-burst HP margin
                    // (e.g. 146M -> 140M in 1 Ferocity swing) or 3 consecutive inline-hit ticks on our locked boss.
                    boolean plausibleBurst = previousHp == null
                            || previousHp <= Math.round(shieldHp[shieldRounds - 1] * 1.25);
                    int requiredTicks = plausibleBurst ? 2 : 3;
                    if (++unexpectedHitsTicks < requiredTicks) {
                        observedHits = null;
                    }
                }
            } else if (observedHits == null) {
                unexpectedHitsTicks = 0;
            }
            boolean damageObserved = hp != null && previousHp != null && hp < previousHp;
            boolean unchangedOrHigherHp = hp != null
                    && ((previousHp != null && hp >= previousHp) || (previousHp == null && hp >= maxHp * 0.99));
            int crossedShields = 0;
            if (hp != null) {
                if (!initialShieldGuessed && previousHp == null && hp >= maxHp * 0.99
                        && shieldRounds == 0 && observedHits == null) {
                    shieldExpected = true;
                    initialShieldGuessed = true;
                }
                glyphEligible |= hp <= shieldHp[0];
                headsEligible |= hp <= shieldHp[1];
                if (!consecutive && lastSeen >= 0) previousHp = null;
                crossedShields = detectThresholds(hp);
                previousHp = hp;
            } else if (observedHits == null && previousHp != null && shieldRounds < 3 && !body.mounted()) {
                for (int index = 0; index < shieldHp.length; index++) {
                    if ((shieldThresholds & (1 << index)) == 0
                            && previousHp > shieldHp[index]
                            && previousHp <= Math.round(shieldHp[index] * 1.035)) {
                        shieldThresholds |= (1 << index);
                        shieldExpected = true;
                        crossedShields |= (1 << index);
                    }
                }
            } else if (!initialShieldGuessed && previousHp == null && shieldRounds == 0
                    && !body.mounted() && radiationRounds == 0
                    && evidence != null && !evidence.tiers().isEmpty()) {
                shieldExpected = true;
                initialShieldGuessed = true;
            }
            updateShield(observedHits, hp, damageObserved && consecutive && !body.mounted(), unchangedOrHigherHp, crossedShields != 0, tick);

            if (body.mounted() && (!mounted || !consecutive) && radiation != Radiation.ACTIVE) {
                radiation = Radiation.PREPARING;
                mountedSince = tick;
                radiationExpected = false;
            } else if (body.mounted() && radiation == Radiation.PREPARING && tick - mountedSince >= RADIATION_WINDUP_TICKS) {
                radiation = Radiation.ESTIMATED_ACTIVE;
            } else if (!body.mounted() && (mounted || radiation == Radiation.ACTIVE
                    || radiation == Radiation.PREPARING || radiation == Radiation.ESTIMATED_ACTIVE)) {
                radiation = radiationExpected ? Radiation.EXPECTED : Radiation.ENDED;
            } else if (radiationExpected && !body.mounted() && radiation != Radiation.ACTIVE) {
                radiation = Radiation.EXPECTED;
            }
            mounted = body.mounted();
            if (radiationRounds >= 1 || (shieldRounds >= 1 && shield == Shield.CLEARED && hp != null && hp <= Math.round(maxHp * 0.78))) {
                glyphEligible = true;
            }
            lastSeen = tick;
        }

        private int detectThresholds(long hp) {
            if (previousHp == null) return 0;
            int crossedShields = newlyCrossed(previousHp, hp, shieldHp, shieldThresholds);
            shieldThresholds |= crossedShields;
            shieldExpected |= crossedShields != 0;
            int crossedRadiation = newlyCrossed(previousHp, hp, radiationHp, radiationThresholds);
            radiationThresholds |= crossedRadiation;
            radiationExpected |= crossedRadiation != 0;
            return crossedShields;
        }

        private void updateShield(Integer observedHits, Long observedHp, boolean damageObserved,
                                  boolean unchangedOrHigherHp, boolean crossedNewShield, long tick) {
            if (observedHits != null) {
                boolean newRound = shield == Shield.CLEARED || shieldRounds == 0
                        || shieldExpected && lastReportedHits != null && observedHits > lastReportedHits;
                if (newRound && shieldRounds < 3) {
                    shieldRounds++;
                    shieldExpected = false;
                }
                if (shieldRounds >= 2) glyphEligible = true;
                if (shieldRounds >= 3) headsEligible = true;
                shield = Shield.ACTIVE;
                hits = observedHits;
                lastReportedHits = observedHits;
                lastHitSeen = tick;
                hpWithoutHitsTicks = 0;
                if (observedHp == null) sawHitsWithoutHp = true;
            } else if (damageObserved && !crossedNewShield) {
                shieldExpected = false;
                hpWithoutHitsTicks = 0;
                if (lastHitSeen >= 0 || shield == Shield.ACTIVE || shield == Shield.EXPECTED) {
                    shield = Shield.CLEARED;
                    hits = null;
                    sawHitsWithoutHp = false;
                }
            } else if (shield == Shield.ACTIVE && observedHp != null && sawHitsWithoutHp) {
                // Live Hypixel hitphase swaps between "X Hits" (no HP) and HP once the shield breaks;
                // confirm un-damaged flickers with prior HP >= current over 2 ticks (unless <= 12 hits)
                // so 1-tick stand occlusion never puts Terminator away, while direct HP locks clear immediately.
                boolean undamagedFlicker = unchangedOrHigherHp && lastReportedHits != null && lastReportedHits > 12;
                if (!undamagedFlicker || ++hpWithoutHitsTicks >= 2) {
                    shield = Shield.CLEARED;
                    shieldExpected = false;
                    hits = null;
                    sawHitsWithoutHp = false;
                    hpWithoutHitsTicks = 0;
                }
            } else if (shield == Shield.ACTIVE && tick - lastHitSeen > LABEL_GRACE) {
                shield = Shield.UNKNOWN;
                hits = null;
                sawHitsWithoutHp = false;
                hpWithoutHitsTicks = 0;
            } else if (observedHp == null) {
                hpWithoutHitsTicks = 0;
            }
            if (shieldExpected && shield != Shield.ACTIVE) shield = Shield.EXPECTED;
        }

        private static int newlyCrossed(long previous, long current, long[] thresholds, int seen) {
            int mask = 0;
            for (int index = 0; index < thresholds.length; index++) {
                if (previous > thresholds[index] && current <= thresholds[index]) mask |= 1 << index;
            }
            return mask & ~seen;
        }

        private void signal(Signal signal, long tick) {
            UUID subject = signal.subject();
            switch (signal.kind()) {
                case RADIATION_STARTED -> {
                    if (mounted && radiation != Radiation.ACTIVE && radiationRounds < 3 && (radiationRounds == 0
                            || radiation == Radiation.PREPARING || radiation == Radiation.ESTIMATED_ACTIVE
                            || radiation == Radiation.EXPECTED)) {
                        radiation = Radiation.ACTIVE;
                        radiationRounds++;
                        radiationExpected = false;
                    }
                }
                case RADIATION_ENDED -> {
                    if (radiation == Radiation.ACTIVE) radiation = Radiation.ENDED;
                }
                case GLYPH_FLYING -> {
                    if (!glyphEligible) break;
                    glyphs.putIfAbsent(subject, new Glyph(subject, GlyphStage.FLYING, signal.position(), null));
                    releaseTick = -1;
                }
                case GLYPH_LANDED -> {
                    if (!glyphEligible) break;
                    Glyph glyph = glyphs.get(subject);
                    if (glyph != null && glyph.stage() == GlyphStage.FLYING) {
                        glyphs.put(subject, new Glyph(subject, GlyphStage.LANDED, signal.position(), tick + GLYPH_WINDOW_TICKS));
                    }
                }
                case GLYPH_MISSING -> {
                    Glyph glyph = glyphs.get(subject);
                    if (glyph != null && (glyph.stage() == GlyphStage.LANDED || glyph.stage() == GlyphStage.FLYING)) {
                        glyphs.put(subject, new Glyph(subject, GlyphStage.MISSING, glyph.position(), glyph.deadline()));
                    }
                }
                case GLYPH_RESOLVED -> {
                    Glyph glyph = glyphs.get(subject);
                    if (glyph != null && glyph.deadline() != null && tick <= glyph.deadline() + 65) {
                        glyphs.put(subject, new Glyph(subject, GlyphStage.RESOLVED, glyph.position(), glyph.deadline()));
                    }
                }
                case HEAD_PRESENT -> {
                    if (!headsEligible) break;
                    Head head = heads.get(subject);
                    if (head == null || head.stage() != HeadStage.CLEARED) {
                        heads.put(subject, new Head(subject, HeadStage.PRESENT, signal.position()));
                    }
                }
                case HEAD_MISSING, HEAD_CLEARED -> {
                    Head head = heads.get(subject);
                    if (head != null && head.stage() != HeadStage.CLEARED) {
                        HeadStage stage = signal.kind() == Frame.SignalKind.HEAD_CLEARED ? HeadStage.CLEARED : HeadStage.MISSING;
                        heads.put(subject, new Head(subject, stage, head.position()));
                    }
                }
                case SUCCESS, FAILED -> { }
            }
        }

        private void advance(long tick) {
            glyphs.replaceAll((id, glyph) -> glyph.stage() == GlyphStage.LANDED && tick >= glyph.deadline()
                    ? new Glyph(id, GlyphStage.WINDOW_ELAPSED, glyph.position(), glyph.deadline()) : glyph);
        }

        private View view(long tick) {
            boolean visible = lastSeen == tick;
            return new View(visible ? Status.TRACKING : Status.LOST, id, tick, visible ? hp : null,
                    visible ? seconds : null, visible ? shield : Shield.UNKNOWN,
                    visible && shield == Shield.ACTIVE && lastHitSeen == tick ? hits : null, shieldRounds, shieldExpected,
                    visible ? radiation : Radiation.UNKNOWN, radiationRounds, radiationExpected, visible && holding,
                    visible && releaseTick >= 0 && tick - releaseTick <= 20, glyphEligible, headsEligible,
                    visible ? List.copyOf(glyphs.values()) : List.of(), visible ? List.copyOf(heads.values()) : List.of());
        }
    }
}
