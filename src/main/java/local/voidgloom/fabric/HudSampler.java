package local.voidgloom.fabric;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import local.voidgloom.core.FightTracker;
import local.voidgloom.core.FightTracker.HeadStage;
import local.voidgloom.core.FightTracker.Status;
import local.voidgloom.engine.ZealotFarmController;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Samples once per encounter tick, never during render extraction. No gameplay inputs are changed. */
final class HudSampler {
    private static final Pattern MANA = Pattern.compile(
            "([\\d,]+)\\s*/\\s*([\\d,]+)\\s*[✎\\uE003](?:\\s*Mana)?(?:\\s+([\\d,]+)\\s*[ʬ\\uE017])?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern VITALITY = Pattern.compile("([\\d,]+)\\s*/\\s*([\\d,]+)\\s*[♨\\uE028]");
    private static final Pattern CHARGES = Pattern.compile("(?i)Charges?\\s*:?\\s*(\\d+)\\s*/\\s*(\\d+)|(\\d+)\\s*/\\s*(\\d+)\\s*Charges?");
    private final Focus focus = new Focus();
    private long tick = -1;
    private long manaAt = Long.MIN_VALUE / 2;
    private long vitalityAt = Long.MIN_VALUE / 2;
    private long chargesAt = Long.MIN_VALUE / 2;
    private int[] mana;
    private int[] vitality;
    private int[] charges;

    void actionBar(Component message) {
        String raw = message.getString();
        int[] parsedMana = parseMana(raw);
        if (parsedMana != null) { mana = parsedMana; manaAt = tick; }
        int[] parsedVitality = parseVitality(raw);
        if (parsedVitality != null) { vitality = parsedVitality; vitalityAt = tick; }
        int[] parsedCharges = parseCharges(raw);
        if (parsedCharges == null) parsedCharges = symbolCharges(message);
        if (parsedCharges != null) { charges = parsedCharges; chargesAt = tick; }
    }

    HudTelemetry sample(Minecraft client, FightTracker tracker) {
        var view = tracker.view();
        var engine = ZealotFarmController.hudTelemetry(view.tick());
        tick = view.tick();
        UUID lookedAt = null;
        double best = Math.cos(Math.toRadians(8));
        Vec3 eye = client.player.getEyePosition();
        Vec3 look = client.player.getViewVector(1);
        if (view.status() == Status.TRACKING && Double.isFinite(eye.x) && Double.isFinite(eye.y) && Double.isFinite(eye.z)) {
            for (var candidate : view.heads()) {
                if (candidate.stage() != HeadStage.PRESENT || candidate.position() == null) continue;
                var point = candidate.position();
                if (!Double.isFinite(point.x()) || !Double.isFinite(point.y()) || !Double.isFinite(point.z())) continue;
                Vec3 target = new Vec3(point.x(), point.y(), point.z());
                double dot = look.dot(target.subtract(eye).normalize());
                if (dot > best && client.level.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, client.player)).getType() == HitResult.Type.MISS) {
                    best = dot;
                    lookedAt = candidate.id();
                }
            }
        }
        int focused = focus.update(tick, view.boss(), lookedAt);
        int goal = lookedAt != null && lookedAt.equals(engine.selectedHead()) && engine.gazeGoal() >= 12
                ? engine.gazeGoal() : 16;
        Double angle = null;
        var entity = view.status() == Status.TRACKING && view.boss() != null ? client.level.getEntity(view.boss()) : null;
        if (entity != null) {
            // Boss yaw is the same four-beam estimate used by the combat adapter, relative to the camera.
            angle = (double) entity.getYRot() - client.player.getYRot();
        }
        Entity distanceTarget = entity != null ? entity : ZealotFarmController.visualTarget();
        Double targetDistance = null;
        if (distanceTarget != null && distanceTarget.level() == client.level && distanceTarget.isAlive()) {
            targetDistance = (double) client.player.distanceTo(distanceTarget);
        }
        return new HudTelemetry(engine, gear(client), lookedAt, focused, goal,
                tracker.radiationWindupTicks(), angle, targetDistance);
    }

    static final class Focus {
        private UUID boss;
        private UUID head;
        private long tick = -1;
        private int ticks;

        int update(long currentTick, UUID currentBoss, UUID target) {
            boolean continuous = Objects.equals(boss, currentBoss) && Objects.equals(head, target);
            if (target == null) ticks = 0;
            else if (continuous && currentTick == tick) { /* Paused ticks preserve focus without advancing it. */ }
            else ticks = continuous && currentTick == tick + 1 ? Math.min(ticks + 1, 16) : 1;
            tick = currentTick;
            boss = currentBoss;
            head = target;
            return ticks;
        }
    }

    private HudTelemetry.Gear gear(Minecraft client) {
        boolean wand = false, florid = false, cloak = false;
        int[] itemCharges = null;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = client.player.getInventory().getItem(slot);
            if (stack.isEmpty()) continue;
            wand |= local.voidgloom.core.SkyblockItemResolver.isWand(stack);
            cloak |= local.voidgloom.core.SkyblockItemResolver.isWitherCloak(stack);
            if (local.voidgloom.core.SkyblockItemResolver.isFlorid(stack)) {
                florid = true;
                var lore = stack.get(DataComponents.LORE);
                if (lore != null) for (var line : lore.lines()) {
                    int[] parsed = parseCharges(line.getString());
                    if (parsed != null) itemCharges = parsed;
                }
            }
        }
        int[] available = tick - chargesAt <= 40 ? charges : itemCharges;
        int[] availableMana = tick - manaAt <= 60 ? mana : null;
        int[] availableVitality = tick - vitalityAt <= 60 ? vitality : null;
        return new HudTelemetry.Gear(wand, florid, cloak, florid && available != null ? available[0] : null,
                florid && available != null ? available[1] : null,
                availableMana == null ? null : availableMana[0], availableMana == null ? null : availableMana[1],
                availableVitality == null ? null : availableVitality[0], availableVitality == null ? null : availableVitality[1]);
    }

    static int[] parseMana(String value) {
        var match = MANA.matcher(ChatFormatting.stripFormatting(value));
        if (!match.find()) return null;
        try {
            int regular = Integer.parseInt(match.group(1).replace(",", ""));
            int total = Integer.parseInt(match.group(2).replace(",", ""));
            int overflow = match.group(3) != null
                    ? Math.max(0, Integer.parseInt(match.group(3).replace(",", "")))
                    : 0;
            return total > 0 && regular >= 0 && regular <= total ? new int[] {regular + overflow, total} : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }
    static int[] parseVitality(String value) { return parsePair(VITALITY, value, false); }
    static int[] parseCharges(String value) { return parsePair(CHARGES, value, true); }

    private static int[] parsePair(Pattern pattern, String value, boolean alternatives) {
        var match = pattern.matcher(ChatFormatting.stripFormatting(value));
        if (!match.find()) return null;
        int group = alternatives && match.group(1) == null ? 3 : 1;
        try {
            int current = Integer.parseInt(match.group(group).replace(",", ""));
            int total = Integer.parseInt(match.group(group + 1).replace(",", ""));
            return total > 0 && current <= total ? new int[] {current, total} : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    static int[] symbolCharges(Component message) {
        int[] count = new int[3];
        message.visit((Style style, String text) -> {
            int symbols = (int) text.codePoints().filter(point -> point == 'ⓩ').count();
            if (symbols == 0) return Optional.<Boolean>empty();
            count[1] += symbols;
            int color = style.getColor() == null ? -1 : style.getColor().getValue();
            if (color == 0xFFFF55 || color == 0xFFAA00 || color == 0x55FF55) count[0] += symbols;
            else if (color != 0xAAAAAA && color != 0x555555) count[2] += symbols;
            return Optional.<Boolean>empty();
        }, Style.EMPTY);
        return count[1] > 0 && count[2] == 0 ? new int[] {count[0], count[1]} : null;
    }
}
