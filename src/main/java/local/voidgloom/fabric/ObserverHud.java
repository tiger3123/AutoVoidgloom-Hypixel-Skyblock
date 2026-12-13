package local.voidgloom.fabric;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import local.voidgloom.core.FightTracker.Glyph;
import local.voidgloom.core.FightTracker.GlyphStage;
import local.voidgloom.core.FightTracker.Head;
import local.voidgloom.core.FightTracker.HeadStage;
import local.voidgloom.core.FightTracker.Radiation;
import local.voidgloom.core.FightTracker.Shield;
import local.voidgloom.core.FightTracker.Status;
import local.voidgloom.core.FightTracker.View;
import local.voidgloom.core.Frame.Position;
import local.voidgloom.safety.FailsafeController.State;
import local.voidgloom.safety.WatchdogDetector.ThreatLevel;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Vector HUD extracted through the 26.2 GUI API. All timers are sampled on the client tick. */
public final class ObserverHud {
    public static final int WIDTH = 300;
    static final int TEXT = 0xFFF1F4FA;
    static final int MUTED = 0xFFB0B8CC;
    static final int PURPLE = 0xFFBF91FF;
    static final int GREEN = 0xFF68DEAD;
    static final int YELLOW = 0xFFFFD166;
    static final int RED = 0xFFFF536F;
    private static final int TRACK = 0xFF1E2436;
    private static final int BLUE = 0xFF73C9FF;
    private static final int CARD_BG = 0xC8131826;
    private static final int CARD_BORDER = 0xFF283044;
    private static final long MAX_HP = 210_000_000L;
    private static final long[] THRESHOLDS = {35, 70, 105, 140, 175};

    private ObserverHud() { }

    /** Small drawing boundary also lets the actual widget layout run without a GPU in checks. */
    interface Surface {
        void fill(int x1, int y1, int x2, int y2, int color);
        void text(String value, int x, int y, int color, int maxWidth);
        int width(String value);
    }

    public record Layout(float scale, int height) { }

    public record Placement(int x, int y, float scale) { }

    private static final UUID PREVIEW_BOSS = new UUID(0, 1);
    private static final UUID PREVIEW_HEAD = new UUID(0, 2);

    public static Layout layout(int width, int height, View fight, String notice, String route) {
        int content = (fight.status() == Status.TRACKING || fight.status() == Status.LOST ? 310 : 136)
                + (notice == null ? 0 : 12) + (route == null ? 0 : 12);
        return new Layout(Math.max(0, Math.min(1f, Math.min((width - 12f) / WIDTH, (height - 12f) / content))), content);
    }

    public static Placement placement(int viewportWidth, int viewportHeight, View fight, String notice, String route,
                                      int desiredX, int desiredY, double desiredScale) {
        Layout base = layout(viewportWidth, viewportHeight, fight, notice, route);
        int contentHeight = base.height();
        double safeDesired = Double.isFinite(desiredScale) ? Math.clamp(desiredScale, 0.35, 1.5) : 0.65;
        float guiAdapt = Math.clamp(Math.min(viewportWidth / 960f, viewportHeight / 540f), 0.55f, 1.0f);
        float fitScale = Math.max(0f, Math.min((viewportWidth - 12f) / WIDTH, (viewportHeight - 12f) / contentHeight));
        float scale = fitScale <= 0f ? base.scale() : Math.min((float) safeDesired * guiAdapt, fitScale);
        int maxX = Math.max(0, (int) Math.floor(viewportWidth - WIDTH * scale));
        int maxY = Math.max(0, (int) Math.floor(viewportHeight - contentHeight * scale));
        int x = Math.clamp(desiredX, 0, maxX);
        int y = Math.clamp(desiredY, 0, maxY);
        return new Placement(x, y, scale);
    }

    public static View previewFight() {
        var pos = new Position(0, 64, 0);
        return new View(
                Status.TRACKING,
                PREVIEW_BOSS,
                100L,
                105_000_000L,
                172,
                Shield.ACTIVE,
                50,
                2,
                false,
                Radiation.PREPARING,
                1,
                false,
                false,
                false,
                true,
                true,
                List.of(new Glyph(new UUID(0, 10), GlyphStage.LANDED, pos, 148L)),
                List.of(new Head(PREVIEW_HEAD, HeadStage.PRESENT, pos)));
    }

    public static int previewContentHeight() {
        return layout(WIDTH + 12, 1000, previewFight(), null, null).height();
    }

    public static Placement previewPlacement(int viewportWidth, int viewportHeight,
                                             int desiredX, int desiredY, double desiredScale) {
        return placement(viewportWidth, viewportHeight, previewFight(), null, null, desiredX, desiredY, desiredScale);
    }

    public static void drawPreview(GuiGraphicsExtractor graphics, Font font,
                                   int desiredX, int desiredY, double desiredScale) {
        if (graphics.guiWidth() < 24 || graphics.guiHeight() < 24) return;
        View fight = previewFight();
        Placement placement = placement(graphics.guiWidth(), graphics.guiHeight(), fight, null, null,
                desiredX, desiredY, desiredScale);
        HudTelemetry telemetry = new HudTelemetry(
                new HudTelemetry.Engine(true, State.NORMAL, ThreatLevel.NONE, 10.0, PREVIEW_HEAD, 10, 40, false),
                new HudTelemetry.Gear(true, true, true, 5, 5, 1450, 2000),
                PREVIEW_HEAD,
                10,
                14,
                24,
                25.0,
                3.2);
        drawPlaced(graphics, font, placement, fight, telemetry, "Preview", null, null);
    }

    static void draw(GuiGraphicsExtractor graphics, Font font, View fight, HudTelemetry telemetry,
                     String mode, String notice, String route) {
        if (graphics.guiWidth() < 24 || graphics.guiHeight() < 24) return;
        local.voidgloom.config.ModConfig cfg = local.voidgloom.config.ModConfig.getInstance();
        Placement placement = placement(graphics.guiWidth(), graphics.guiHeight(), fight, notice, route,
                cfg.hudX, cfg.hudY, cfg.hudScale);
        drawPlaced(graphics, font, placement, fight, telemetry, mode, notice, route);
    }

    private static void drawPlaced(GuiGraphicsExtractor graphics, Font font, Placement placement,
                                   View fight, HudTelemetry telemetry, String mode, String notice, String route) {
        graphics.pose().pushMatrix();
        try {
            graphics.pose().translate(placement.x(), placement.y());
            graphics.pose().scale(placement.scale(), placement.scale());
            draw(new Surface() {
                @Override public void fill(int x1, int y1, int x2, int y2, int color) {
                    graphics.fill(x1, y1, x2, y2, color);
                }
                @Override public void text(String value, int x, int y, int color, int maxWidth) {
                    graphics.text(font, font.plainSubstrByWidth(value, Math.max(0, maxWidth)), x, y, color, false);
                }
                @Override public int width(String value) { return font.width(value); }
            }, fight, telemetry, mode, notice, route);
        } finally {
            graphics.pose().popMatrix();
        }
    }

    static void draw(Surface canvas, View fight, HudTelemetry telemetry, String mode, String notice, String route) {
        int height = layout(WIDTH + 12, 1000, fight, notice, route).height();
        Glyph urgent = urgentGlyph(fight);
        int urgentTicks = urgent == null ? 100 : Math.clamp(urgent.deadline() - fight.tick(), 0, 100);
        boolean activeRad = fight.status() == Status.TRACKING
                && (fight.radiation() == Radiation.ACTIVE || fight.radiation() == Radiation.ESTIMATED_ACTIVE);
        boolean prepRad = fight.status() == Status.TRACKING && fight.radiation() == Radiation.PREPARING;
        int topAccent;
        if (telemetry.engine().safety() == State.EMERGENCY_ABORT || activeRad || (urgent != null && urgentTicks < 20)) {
            topAccent = RED;
        } else if (telemetry.engine().safety() == State.DEFENSIVE_EVADE || prepRad
                || (fight.status() == Status.TRACKING && fight.shield() == Shield.ACTIVE)) {
            topAccent = YELLOW;
        } else if (fight.status() == Status.TRACKING) {
            topAccent = GREEN;
        } else {
            topAccent = PURPLE;
        }

        // Obsidian Void outer surface & 1px frame
        canvas.fill(0, 0, WIDTH, height, 0xEE0B0E17);
        canvas.fill(0, 0, 1, height, CARD_BORDER);
        canvas.fill(WIDTH - 1, 0, WIDTH, height, CARD_BORDER);
        canvas.fill(0, height - 1, WIDTH, height, CARD_BORDER);
        canvas.fill(0, 0, WIDTH, 2, topAccent);

        // Tactical header deck
        canvas.fill(1, 2, WIDTH - 1, 23, 0xFF151A2A);
        canvas.fill(1, 23, WIDTH - 1, 24, CARD_BORDER);
        text(canvas, "VOIDGLOOM IV", 9, 9, PURPLE, 130);
        if (telemetry.targetDistance() != null && Double.isFinite(telemetry.targetDistance()) && telemetry.targetDistance() >= 0) {
            String distLabel = format("◇ %.1fm ◇", telemetry.targetDistance());
            int modeWidth = Math.min(canvas.width(mode), 145);
            int available = Math.max(0, 291 - modeWidth - 110);
            if (available >= 24) {
                text(canvas, distLabel, 102, 9, 0xFF00F5D4, Math.min(72, available));
            }
        }
        right(canvas, mode, 291, 9, MUTED, 145);

        boolean encounter = fight.status() == Status.TRACKING || fight.status() == Status.LOST;
        int safetyY;
        int footer;
        if (encounter) {
            // Card 1: Boss HP & Hitshield
            canvas.fill(5, 25, WIDTH - 5, 98, CARD_BG);
            canvas.fill(9, 63, WIDTH - 9, 64, CARD_BORDER);
            boss(canvas, fight);
            shield(canvas, fight, telemetry);

            // Card 2: Threat Mechanics (Glyph, Nukekubi, Radiation)
            canvas.fill(5, 100, WIDTH - 5, 214, CARD_BG);
            canvas.fill(9, 135, WIDTH - 9, 136, CARD_BORDER);
            canvas.fill(9, 174, WIDTH - 9, 175, CARD_BORDER);
            glyph(canvas, fight);
            gaze(canvas, fight, telemetry);
            radiation(canvas, fight, telemetry);
            safetyY = 215;
            footer = 310;
        } else {
            int idleColor = switch (fight.status()) {
                case WAITING -> PURPLE;
                case SUCCEEDED -> GREEN;
                case FAILED -> RED;
                default -> MUTED;
            };
            canvas.fill(5, 25, WIDTH - 5, 45, CARD_BG);
            canvas.fill(5, 25, 7, 45, idleColor);
            text(canvas, switch (fight.status()) {
                case WAITING -> "Waiting for your Tier IV boss";
                case SUCCEEDED -> "Fight complete";
                case FAILED -> "Fight failed";
                default -> "Encounter unavailable";
            }, 11, 31, TEXT, 280);
            safetyY = 45;
            footer = 136;
        }
        safety(canvas, telemetry, safetyY);
        canvas.fill(5, safetyY + 29, WIDTH - 5, safetyY + 91, CARD_BG);
        gear(canvas, telemetry, safetyY + 31);
        if (notice != null) {
            canvas.fill(5, footer - 1, WIDTH - 5, footer + 10, 0xCC191D2B);
            text(canvas, notice, 9, footer, YELLOW, 282);
            footer += 12;
        }
        if (route != null) {
            text(canvas, route, 9, footer, MUTED, 282);
        }
    }

    private static void boss(Surface canvas, View fight) {
        boolean known = fight.status() == Status.TRACKING && fight.hp() != null;
        String phase = known ? "PHASE " + phase(fight.hp()) + " / 4" : fight.status() == Status.LOST ? "BOSS SIGNAL LOST" : "PHASE -- / 4";
        text(canvas, phase, 9, 29, known ? PURPLE : YELLOW, 140);
        right(canvas, known ? format("%.1fM  %.1f%%", fight.hp() / 1_000_000.0, ratio(fight.hp(), MAX_HP) * 100)
                : "HP -- / 210M", 291, 29, TEXT, 145);
        bar(canvas, 9, 42, 282, 7, known ? ratio(fight.hp(), MAX_HP) : null, PURPLE);
        for (long threshold : THRESHOLDS) {
            int x = 9 + (int) Math.round(282 * threshold / 210.0);
            canvas.fill(x, 41, x + 1, 50, 0xFFDCD1EF);
            String label = threshold + "M";
            text(canvas, label, x - canvas.width(label) / 2, 53, MUTED, 40);
        }
        if (fight.secondsLeft() != null) {
            // Time stays beside the shield heading to keep the health ruler uncluttered.
            right(canvas, duration(fight.secondsLeft()), 291, 67, MUTED, 42);
        }
    }

    private static void shield(Surface canvas, View fight, HudTelemetry telemetry) {
        boolean tracking = fight.status() == Status.TRACKING;
        Integer hits = null;
        if (tracking && fight.shield() == Shield.ACTIVE && fight.hitsLeft() != null) hits = Math.clamp(fight.hitsLeft(), 0, 100);
        else if (tracking && fight.shield() == Shield.CLEARED) hits = 0;
        text(canvas, "MALEVOLENT HITSHIELD", 9, 67, TEXT, 175);
        right(canvas, hits == null ? "-- hits" : hits + " / 100", 242, 67, BLUE, 68);
        bar(canvas, 9, 80, 282, 5, hits == null ? null : hits / 100.0, BLUE);
        String state = tracking ? state(fight.shield()) + "  |  round " + fight.shieldRounds() + "/3" : "signal lost";
        text(canvas, state, 9, 89, MUTED, 175);
        Double cps = telemetry.engine().cps();
        text(canvas, cps == null ? "CPS --" : format("CPS %.1f", cps), 188, 89, BLUE, 61);
        bar(canvas, 250, 91, 41, 4, cps == null ? null : ratio(cps, 12.5), BLUE);
    }

    private static void glyph(Surface canvas, View fight) {
        Glyph glyph = urgentGlyph(fight);
        int ticks = glyph == null ? 0 : Math.clamp(glyph.deadline() - fight.tick(), 0, 100);
        int color = glyph == null ? MUTED : glyphColor(ticks, fight.tick());
        text(canvas, "YANG GLYPH", 9, 102, color, 160);
        right(canvas, glyph == null ? "-- / 5.0s" : format("%.1fs / 5.0s", ticks / 20.0), 291, 102, color, 120);
        bar(canvas, 9, 115, 282, 6, glyph == null ? null : ticks / 100.0, color);
        String detail;
        if (glyph != null) {
            var point = glyph.position();
            detail = (ticks == 0 ? "DEADLINE ELAPSED" : "LANDING WINDOW ~") + (point == null ? ""
                    : format("  %.0f, %.0f, %.0f", point.x(), point.y(), point.z()));
        } else if (fight.status() != Status.TRACKING) detail = "Signal unavailable";
        else if (fight.holdingBeacon()) detail = "Beacon held  |  awaiting release";
        else if (fight.releaseObserved()) detail = "Release observed  |  awaiting landing";
        else if (fight.glyphs().stream().anyMatch(value -> value.stage() == GlyphStage.MISSING)) detail = "Glyph signal lost";
        else if (fight.glyphs().stream().anyMatch(value -> value.stage() == GlyphStage.LANDED)) detail = "Landing time unavailable";
        else if (fight.glyphs().stream().anyMatch(value -> value.stage() == GlyphStage.FLYING)) detail = "Beacon in flight";
        else detail = fight.glyphEligible() ? "Ready for next glyph" : "Inactive this phase";
        text(canvas, detail, 9, 125, glyph != null && ticks < 20 ? color : MUTED, 282);
    }

    private static void gaze(Surface canvas, View fight, HudTelemetry telemetry) {
        long heads = fight.heads().stream().filter(head -> head.stage() == HeadStage.PRESENT).count();
        text(canvas, "NUKEKUBI GAZE", 9, 140, TEXT, 150);
        badge(canvas, fight.status() == Status.TRACKING ? heads + " HEADS" : "-- HEADS", 208, 137, 83, BLUE);
        int goal = Math.clamp(telemetry.gazeGoal(), 12, 16);
        boolean locked = fight.status() == Status.TRACKING && telemetry.gazeTarget() != null
                && fight.heads().stream().anyMatch(head -> head.stage() == HeadStage.PRESENT && head.id().equals(telemetry.gazeTarget()));
        bar(canvas, 9, 153, 282, 5, locked ? ratio(telemetry.gazeTicks(), goal) : null, GREEN);
        text(canvas, locked ? "[+] LOCK  " + Math.min(telemetry.gazeTicks(), goal) + "/" + goal + " ticks ~"
                : "[ ] ACQUIRING  |  continuous focus 12-16t", 9, 162, locked ? GREEN : MUTED, 282);
    }

    private static void radiation(Surface canvas, View fight, HudTelemetry telemetry) {
        boolean preparing = fight.status() == Status.TRACKING && fight.radiation() == Radiation.PREPARING;
        boolean active = fight.status() == Status.TRACKING && (fight.radiation() == Radiation.ACTIVE || fight.radiation() == Radiation.ESTIMATED_ACTIVE);
        int color = active ? glyphColor(0, fight.tick()) : preparing ? YELLOW : MUTED;
        text(canvas, "BROKEN HEART RADIATION", 9, 178, color, 231);
        Integer windup = preparing ? telemetry.windupTicks() : null;
        String label = active ? "LASERS ACTIVE  |  EVADE" : preparing
                ? "WINDUP  " + (windup == null ? "--" : Math.clamp(windup, 0, 40)) + "/40t  |  retreat 14m"
                : state(fight.radiation());
        bar(canvas, 9, 191, 238, 5, windup == null ? null : ratio(windup, 40), color);
        text(canvas, label, 9, 201, color, 238);
        lasers(canvas, telemetry.laserAngle(), active, preparing, color);
    }

    private static void lasers(Surface canvas, Double angle, boolean active, boolean preparing, int color) {
        int cx = 272, cy = 193;
        canvas.fill(250, 176, 293, 212, 0xFF0D111C);
        canvas.fill(cx, cy - 15, cx + 1, cy + 16, 0xFF1F273B);
        canvas.fill(cx - 15, cy, cx + 16, cy + 1, 0xFF1F273B);
        canvas.fill(cx - 2, cy - 2, cx + 3, cy + 3, active ? RED : preparing ? YELLOW : MUTED);
        double rotation = Math.toRadians(angle == null || !Double.isFinite(angle) ? 0 : angle);
        for (int beam = 0; beam < 4; beam++) {
            double direction = rotation + beam * Math.PI / 2;
            for (int distance = 6; distance <= 14; distance += 2) {
                int x = cx + (int) Math.round(Math.sin(direction) * distance);
                int y = cy - (int) Math.round(Math.cos(direction) * distance);
                canvas.fill(x - 1, y - 1, x + 1, y + 1, active || preparing ? color : TRACK);
            }
        }
        text(canvas, active && angle != null ? "EST." : "4-WAY", 254, 210, MUTED, 37);
    }

    private static void safety(Surface canvas, HudTelemetry telemetry, int y) {
        var engine = telemetry.engine();
        String label = safetyLabel(engine);
        int color = engine.safety() == State.EMERGENCY_ABORT ? RED : engine.safety() == State.DEFENSIVE_EVADE
                || engine.threat() != ThreatLevel.NONE ? YELLOW : engine.running() ? GREEN : MUTED;
        canvas.fill(6, y + 5, 294, y + 28, 0xFF171D2E);
        canvas.fill(6, y + 5, 8, y + 28, color);
        canvas.fill(6, y + 5, 294, y + 6, CARD_BORDER);
        canvas.fill(6, y + 27, 294, y + 28, CARD_BORDER);
        text(canvas, "FAILSAFE", 13, y + 12, MUTED, 66);
        right(canvas, label, 287, y + 12, color, 202);
    }

    private static void gear(Surface canvas, HudTelemetry telemetry, int y) {
        var gear = telemetry.gear();
        var engine = telemetry.engine();
        int wand = Math.clamp(engine.wandTicks(), 0, 120);
        text(canvas, "WAND OF ATONEMENT", 9, y, TEXT, 165);
        right(canvas, !gear.wand() ? "--" : !engine.running() ? "UNKNOWN" : wand > 0 ? format("~%.1f / 6.0s", wand / 20.0) : "READY",
                291, y, wand > 0 ? GREEN : MUTED, 110);
        bar(canvas, 9, y + 11, 282, 3, gear.wand() && engine.running() ? wand / 120.0 : null, GREEN);
        if (gear.vitality() != null && gear.maxVitality() != null) {
            int vitColor = gear.vitality() >= 50 ? GREEN : gear.vitality() >= 25 ? YELLOW : RED;
            text(canvas, "VITALITY", 9, y + 21, TEXT, 52);
            bar(canvas, 65, y + 23, 136, 4, ratio(gear.vitality(), gear.maxVitality()), vitColor);
            right(canvas, gear.vitality() + "/" + gear.maxVitality() + " VIT", 291, y + 21, vitColor, 85);
        } else {
            text(canvas, "FLORID", 9, y + 21, TEXT, 51);
            text(canvas, gear.charges() == null ? "-- charges" : gear.charges() + "/" + gear.capacity() + " charges", 65, y + 21, MUTED, 100);
            if (gear.charges() != null && gear.capacity() != null) {
                int capacity = Math.clamp(gear.capacity(), 1, 10);
                for (int index = 0; index < capacity; index++) canvas.fill(184 + index * 10, y + 21, 191 + index * 10, y + 28,
                        index < gear.charges() ? GREEN : TRACK);
            }
        }
        text(canvas, "WITHER CLOAK", 9, y + 36, TEXT, 128);
        right(canvas, !gear.cloak() || !engine.running() ? "SHIELD --" : engine.cloakRequested() ? "VEIL ~ON" : "VEIL ~OFF",
                291, y + 36, engine.cloakRequested() ? BLUE : MUTED, 125);
        text(canvas, "MANA", 9, y + 51, BLUE, 35);
        bar(canvas, 50, y + 53, 151, 4, gear.mana() == null || gear.maxMana() == null ? null : ratio(gear.mana(), gear.maxMana()), BLUE);
        right(canvas, gear.mana() == null ? "--" : gear.mana() + "/" + gear.maxMana(), 291, y + 51, MUTED, 85);
    }

    static int phase(long hp) { return hp > 140_000_000 ? 1 : hp > 70_000_000 ? 2 : hp > 35_000_000 ? 3 : 4; }

    static Glyph urgentGlyph(View fight) {
        if (fight.status() != Status.TRACKING) return null;
        Glyph landed = fight.glyphs().stream().filter(glyph -> glyph.stage() == GlyphStage.LANDED && glyph.deadline() != null)
                .min(Comparator.comparing(Glyph::deadline).thenComparing(Glyph::id)).orElse(null);
        if (landed != null) return landed;
        return fight.glyphs().stream().filter(glyph -> glyph.stage() == GlyphStage.WINDOW_ELAPSED && glyph.deadline() != null
                        && fight.tick() >= glyph.deadline() && fight.tick() - glyph.deadline() < 10)
                .max(Comparator.comparing(Glyph::deadline).thenComparing(Glyph::id)).orElse(null);
    }

    static int glyphColor(int ticks, long tick) {
        return ticks > 60 ? GREEN : ticks >= 20 ? YELLOW : (tick / 4) % 2 == 0 ? RED : 0xFFFFA0AC;
    }

    static String safetyLabel(HudTelemetry.Engine engine) {
        if (engine.safety() == State.EMERGENCY_ABORT) return "EMERGENCY ABORT";
        if (engine.safety() == State.DEFENSIVE_EVADE) return "DEFENSIVE EVADE";
        if (!engine.running()) return "UNMONITORED";
        return engine.threat() == ThreatLevel.NONE ? "CLEAN (Normal)" : "SUSPICIOUS";
    }

    static double ratio(double value, double total) {
        return !Double.isFinite(value) || !Double.isFinite(total) || total <= 0 ? 0 : Math.clamp(value / total, 0, 1);
    }

    private static void bar(Surface canvas, int x, int y, int width, int height, Double fraction, int color) {
        canvas.fill(x, y, x + width, y + height, TRACK);
        if (fraction != null) {
            int filled = (int) Math.round(width * ratio(fraction, 1));
            if (filled > 0) canvas.fill(x, y, x + filled, y + height, color);
        } else {
            for (int offset = 3; offset < width; offset += 9) canvas.fill(x + offset, y + height / 2,
                    x + Math.min(offset + 3, width), y + height / 2 + 1, MUTED);
        }
    }

    private static void badge(Surface canvas, String value, int x, int y, int width, int color) {
        canvas.fill(x, y, x + width, y + 13, 0xFF2C3047);
        text(canvas, value, x + 5, y + 3, color, width - 10);
    }

    private static void text(Surface canvas, String value, int x, int y, int color, int maxWidth) {
        canvas.text(value, x, y, color, Math.max(0, Math.min(maxWidth, WIDTH - 9 - x)));
    }

    private static void right(Surface canvas, String value, int right, int y, int color, int maxWidth) {
        text(canvas, value, right - Math.min(canvas.width(value), maxWidth), y, color, maxWidth);
    }

    private static String state(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT).replace('_', ' '); }
    private static String format(String value, Object... arguments) { return String.format(Locale.ROOT, value, arguments); }
    private static String duration(int seconds) { return format("%d:%02d", Math.max(0, seconds) / 60, Math.max(0, seconds) % 60); }
}
