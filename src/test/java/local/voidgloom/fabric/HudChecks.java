package local.voidgloom.fabric;

import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** Encounter boundary checks and complete rendering through the same surface used by Minecraft. */
public final class HudChecks {
    private static final UUID BOSS = new UUID(0, 1);
    private static final UUID HEAD = new UUID(0, 2);
    private static final Position POINT = new Position(1, 64, 2);

    private HudChecks() { }

    public static void main(String[] args) {
        phaseAndAlerts();
        parser();
        focus();
        widgets();
        layout();
        System.out.println("PASS HUD phase thresholds, glyph alert boundaries, telemetry parsing, seven widgets and viewport bounds");
    }

    private static void phaseAndAlerts() {
        require(ObserverHud.phase(210_000_000) == 1 && ObserverHud.phase(140_000_001) == 1, "Phase 1 above 140M");
        require(ObserverHud.phase(140_000_000) == 2 && ObserverHud.phase(70_000_001) == 2, "Phase 2 at 140M");
        require(ObserverHud.phase(70_000_000) == 3 && ObserverHud.phase(35_000_001) == 3, "Phase 3 at 70M");
        require(ObserverHud.phase(35_000_000) == 4 && ObserverHud.phase(0) == 4, "Phase 4 at 35M");
        require(ObserverHud.glyphColor(61, 0) == ObserverHud.GREEN, "Green only above three seconds");
        require(ObserverHud.glyphColor(60, 0) == ObserverHud.YELLOW && ObserverHud.glyphColor(20, 0) == ObserverHud.YELLOW,
                "Three and one second boundaries are yellow");
        require(ObserverHud.glyphColor(19, 0) == ObserverHud.RED && ObserverHud.glyphColor(19, 4) != ObserverHud.RED,
                "Below one second alternates red intensity every four ticks");
        require(ObserverHud.ratio(-1, 100) == 0 && ObserverHud.ratio(300, 100) == 1
                && ObserverHud.ratio(Double.NaN, 1) == 0 && ObserverHud.ratio(1, 0) == 0, "Bars clamp malformed and out-of-range values");
        require(ObserverHud.safetyLabel(engine(State.NORMAL, ThreatLevel.NONE)).equals("CLEAN (Normal)"), "Normal safety");
        require(ObserverHud.safetyLabel(engine(State.NORMAL, ThreatLevel.SUSPICIOUS)).equals("SUSPICIOUS"), "Suspicious safety");
        require(ObserverHud.safetyLabel(engine(State.DEFENSIVE_EVADE, ThreatLevel.NONE)).equals("DEFENSIVE EVADE"), "Evade persists through quiet period");
        require(ObserverHud.safetyLabel(engine(State.EMERGENCY_ABORT, ThreatLevel.NONE)).equals("EMERGENCY ABORT"), "Latched abort has highest priority");
        require(ObserverHud.safetyLabel(HudTelemetry.Engine.unavailable()).equals("UNMONITORED"), "Absent detector cannot claim clean");
    }

    private static void parser() {
        int[] mana = HudSampler.parseMana("§b1,250/2,000✎ Mana   §c3,000/3,000❤");
        require(mana != null && mana[0] == 1250 && mana[1] == 2000, "Only the mana symbol supplies mana");
        int[] puaMana = HudSampler.parseMana("1,365/1,365\uE003");
        require(puaMana != null && puaMana[0] == 1365 && puaMana[1] == 1365, "SkyBlock 26.2 PUA mana icon parses cleanly");
        int[] overflowMana = HudSampler.parseMana("§b135/1,014✎ Mana  §3400ʬ");
        int[] puaOverflowMana = HudSampler.parseMana("§b135/1,014\uE003 400\uE017");
        require(overflowMana != null && overflowMana[0] == 535 && overflowMana[1] == 1014
                        && puaOverflowMana != null && puaOverflowMana[0] == 535 && puaOverflowMana[1] == 1014,
                "Overflow Mana adds cleanly to regular mana in both symbol formats");
        int[] puaVit = HudSampler.parseVitality("§4139/139\uE028");
        int[] symVit = HudSampler.parseVitality("42/139♨");
        require(puaVit != null && puaVit[0] == 139 && puaVit[1] == 139
                        && symVit != null && symVit[0] == 42 && symVit[1] == 139,
                "Both SkyBlock PUA and Unicode Vitality icons parse cleanly");
        require(HudSampler.parseMana("3,000/3,000❤") == null && HudSampler.parseMana("500/0✎ Mana") == null,
                "Health and invalid totals never become mana");
        int[] charges = HudSampler.parseCharges("§eCharges: 3/5");
        require(charges != null && charges[0] == 3 && charges[1] == 5, "Explicit remaining charges");
        require(HudSampler.parseCharges("2/5 Charges")[0] == 2, "Alternate remaining charges format");
        require(HudSampler.parseCharges("Charges: 5") == null && HudSampler.parseCharges("Charges: 8/5") == null,
                "Static item capacity and invalid counts never masquerade as remaining charges");
        // Also exercises styled action-bar traversal, including partially empty charge banks.
        int[] symbols = HudSampler.symbolCharges(Component.literal("ⓩⓩⓩ").withStyle(ChatFormatting.YELLOW)
                .append(Component.literal("ⓩⓩ").withStyle(ChatFormatting.GRAY)));
        require(symbols != null && symbols[0] == 3 && symbols[1] == 5, "Styled action bar distinguishes available and depleted charges");
        require(HudSampler.symbolCharges(Component.literal("ⓩⓩⓩⓩⓩ")) == null, "Uncolored charge symbols have unknown availability");
    }

    private static void focus() {
        var focus = new HudSampler.Focus();
        for (int tick = 1; tick <= 16; tick++) require(focus.update(tick, BOSS, HEAD) == tick, "Continuous gaze accumulates up to 16 ticks");
        require(focus.update(16, BOSS, HEAD) == 16, "Duplicate tick never advances focus");
        require(focus.update(17, BOSS, null) == 0 && focus.update(18, BOSS, HEAD) == 1, "Looking away breaks gaze continuity");
        require(focus.update(20, BOSS, HEAD) == 1, "Observation gap resets focus");
        require(focus.update(21, new UUID(0, 999), HEAD) == 1, "New encounter resets focus");
        require(focus.update(22, BOSS, new UUID(0, 888)) == 1, "Target switch resets focus");
    }

    private static void widgets() {
        var later = new Glyph(new UUID(0, 10), GlyphStage.LANDED, POINT, 190L);
        var urgent = new Glyph(new UUID(0, 11), GlyphStage.LANDED, POINT, 110L);
        var unknown = new Glyph(new UUID(0, 12), GlyphStage.LANDED, POINT, null);
        var resolved = new Glyph(new UUID(0, 13), GlyphStage.RESOLVED, POINT, 101L);
        var view = view(Status.TRACKING, 100, 105_000_000L, Radiation.PREPARING, List.of(later, unknown, urgent, resolved));
        require(ObserverHud.urgentGlyph(view).equals(urgent), "Soonest valid unresolved landing wins across concurrent glyphs");
        var telemetry = new HudTelemetry(engine(State.DEFENSIVE_EVADE, ThreatLevel.ELEVATED),
                new HudTelemetry.Gear(true, true, true, 3, 5, 1250, 2000), HEAD, 9, 14, 23, 35.0);
        var surface = render(view, telemetry, "Recording", "capture-test.jsonl", "Baritone | 8 steps");
        for (String required : List.of("VOIDGLOOM IV", "PHASE 2", "175M", "140M", "105M", "70M", "35M",
                "MALEVOLENT HITSHIELD", "CPS 10.0", "YANG GLYPH", "0.5s / 5.0s", "NUKEKUBI GAZE", "1 HEADS",
                "[+] LOCK  9/14", "WINDUP  23/40t", "DEFENSIVE EVADE", "WAND OF ATONEMENT", "~4.0 / 6.0s",
                "3/5 charges", "VEIL ~ON", "1250/2000", "capture-test.jsonl", "Baritone")) {
            require(surface.contains(required), "Rendered widget: " + required);
        }
        require(surface.fills.stream().anyMatch(fill -> fill.x() == 9 && fill.y() == 42 && fill.right() == 150),
                "105M fills exactly half the boss health bar");
        require(surface.fills.stream().anyMatch(fill -> fill.x() == 9 && fill.y() == 80 && fill.right() == 150),
                "50 shield hits fill half the depletion bar");
        var lost = render(view(Status.LOST, 101, null, Radiation.UNKNOWN, List.of(urgent)), telemetry, "Live", null, null);
        require(lost.contains("BOSS SIGNAL LOST") && !lost.contains("0.5s / 5.0s") && !lost.contains("[+] LOCK"),
                "Loss of observation suppresses stale countdowns and target locks");
        require(lost.contains("DEFENSIVE EVADE"), "Safety survives loss of boss signal");
        var replay = render(view, HudTelemetry.unavailable(23), "Replay", null, null);
        require(replay.contains("CPS --") && replay.contains("-- charges") && replay.contains("UNMONITORED")
                && replay.contains("SHIELD --"), "Replay cannot borrow live equipment or input measurements");
        var active = render(view(Status.TRACKING, 100, 35_000_000L, Radiation.ACTIVE, List.of()), telemetry, "Live", null, null);
        require(active.contains("LASERS ACTIVE") && active.contains("EST."), "Active beam warning labels its geometry as estimated");
        var expired = new Glyph(new UUID(0, 15), GlyphStage.WINDOW_ELAPSED, POINT, 100L);
        require(ObserverHud.urgentGlyph(view(Status.TRACKING, 100, null, Radiation.ENDED, List.of(expired))) != null,
                "Zero-tick glyph deadline remains visible briefly");
        require(ObserverHud.urgentGlyph(view(Status.TRACKING, 110, null, Radiation.ENDED, List.of(expired))) == null,
                "Expired glyph warning retires without a stale timer");
        for (Status status : Status.values()) render(view(status, 100, null, Radiation.UNKNOWN, List.of()),
                HudTelemetry.unavailable(null), "Replay complete", null, null);
        var withDist = new HudTelemetry(engine(State.NORMAL, ThreatLevel.NONE),
                new HudTelemetry.Gear(true, true, true, 5, 5, 1000, 2000), HEAD, 5, 14, 10, 0.0, 3.4);
        var distSurface = render(view, withDist, "Engine on", null, null);
        require(distSurface.contains("◇ 3.4m ◇"), "HUD header displays target distance when finite");
        var previewSurface = render(ObserverHud.previewFight(), withDist, "Preview", null, null);
        require(previewSurface.contains("VOIDGLOOM IV") && previewSurface.contains("PHASE 2"),
                "HUD preview renders boss telemetry cleanly inside panel bounds");
        var vitTelemetry = new HudTelemetry(engine(State.NORMAL, ThreatLevel.NONE),
                new HudTelemetry.Gear(true, true, true, null, null, 1365, 1365, 139, 139),
                HEAD, 5, 14, 10, 0.0, 3.4);
        var vitSurface = render(view, vitTelemetry, "Engine on", null, null);
        require(vitSurface.contains("VITALITY") && vitSurface.contains("139/139 VIT"),
                "HUD displays live Vitality pool bar when action bar Vitality is available");
        var waitSurface = render(view(Status.WAITING, 100, null, Radiation.UNKNOWN, List.of()),
                HudTelemetry.unavailable(null), "autoVoidgloom", null, null);
        require(waitSurface.contains("Waiting for your Tier IV boss") && waitSurface.contains("FAILSAFE"),
                "Standby HUD renders clean readiness card inside panel bounds");
    }

    private static void layout() {
        for (int[] size : new int[][] {{960, 540}, {640, 360}, {480, 270}}) {
            var compact = ObserverHud.previewPlacement(size[0], size[1], 6, 6, 0.65);
            double heightFraction = (ObserverHud.previewContentHeight() * compact.scale()) / size[1];
            double widthFraction = (ObserverHud.WIDTH * compact.scale()) / size[0];
            require(heightFraction <= 0.45 && widthFraction <= 0.30,
                    "Default 0.65x HUD stays compact across GUI Scales 2/3/4: " + size[0] + "x" + size[1]
                            + " widthFrac=" + widthFraction + " heightFrac=" + heightFraction);
        }
        for (Status status : Status.values()) {
            var view = view(status, 100, null, Radiation.UNKNOWN, List.of());
            for (int[] size : new int[][] {{320, 240}, {640, 360}, {1920, 1080}, {100, 80}, {24, 24}}) {
                var layout = ObserverHud.layout(size[0], size[1], view, "long notice", "long route");
                require(layout.scale() > 0 && layout.scale() <= 1, "Positive bounded HUD scale");
                require(ObserverHud.WIDTH * layout.scale() <= size[0] - 12 + 0.001
                        && layout.height() * layout.scale() <= size[1] - 12 + 0.001, "All widgets fit GUI-scaled viewport");
                var placed = ObserverHud.placement(size[0], size[1], view, "long notice", "long route", 2000, 2000, 1.5);
                require(placed.x() >= 0 && placed.y() >= 0
                        && placed.x() + ObserverHud.WIDTH * placed.scale() <= size[0] + 0.01
                        && placed.y() + layout.height() * placed.scale() <= size[1] + 0.01,
                        "Custom HUD placement clamps cleanly inside viewport without overflowing");
            }
        }
    }

    private static HudTelemetry.Engine engine(State state, ThreatLevel threat) {
        return new HudTelemetry.Engine(true, state, threat, 10.0, HEAD, 14, 80, true);
    }

    private static View view(Status status, long tick, Long hp, Radiation radiation, List<Glyph> glyphs) {
        return new View(status, BOSS, tick, hp, 180, Shield.ACTIVE, 50, 2, false, radiation, 1, false,
                false, false, true, true, glyphs, List.of(new Head(HEAD, HeadStage.PRESENT, POINT)));
    }

    private static RecordingSurface render(View view, HudTelemetry telemetry, String mode, String notice, String route) {
        var surface = new RecordingSurface(ObserverHud.layout(800, 600, view, notice, route).height());
        ObserverHud.draw(surface, view, telemetry, mode, notice, route);
        return surface;
    }

    private record Fill(int x, int y, int right, int bottom, int color) { }

    private static final class RecordingSurface implements ObserverHud.Surface {
        private final int height;
        private final List<String> strings = new ArrayList<>();
        private final List<Fill> fills = new ArrayList<>();
        private RecordingSurface(int height) { this.height = height; }
        @Override public void fill(int x1, int y1, int x2, int y2, int color) {
            require(x1 >= 0 && y1 >= 0 && x1 <= x2 && y1 <= y2 && x2 <= ObserverHud.WIDTH && y2 <= height,
                    "Rectangle remains inside panel: " + x1 + "," + y1 + " to " + x2 + "," + y2);
            fills.add(new Fill(x1, y1, x2, y2, color));
        }
        @Override public void text(String value, int x, int y, int color, int maxWidth) {
            require(x >= 0 && x + maxWidth <= ObserverHud.WIDTH && y >= 0 && y + 9 <= height, "Text bounds stay inside panel");
            strings.add(value);
        }
        @Override public int width(String value) { return value.length() * 5; }
        private boolean contains(String part) { return strings.stream().anyMatch(value -> value.contains(part)); }
    }

    private static void require(boolean condition, String reason) { if (!condition) throw new AssertionError(reason); }
}
