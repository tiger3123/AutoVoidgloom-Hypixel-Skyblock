package local.voidgloom.core;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import local.voidgloom.core.FightTracker.GlyphStage;
import local.voidgloom.core.FightTracker.Radiation;
import local.voidgloom.core.FightTracker.Shield;
import local.voidgloom.core.FightTracker.Status;
import local.voidgloom.core.Frame.Body;
import local.voidgloom.core.Frame.Label;
import local.voidgloom.core.Frame.LabelSource;
import local.voidgloom.core.Frame.Position;
import local.voidgloom.core.Frame.Signal;
import local.voidgloom.core.Frame.SignalKind;

public final class ObserverChecks {
    private static final UUID SESSION = uuid(1);
    private static final UUID BOSS = uuid(2);
    private static final UUID OTHER = uuid(3);
    private static final UUID TIER_THREE = uuid(4);
    private static final UUID RADICAL = uuid(5);
    private static final UUID GLYPH_ONE = uuid(6);
    private static final UUID GLYPH_TWO = uuid(7);
    private static final UUID HEAD_ONE = uuid(8);
    private static final UUID HEAD_TWO = uuid(9);
    private static final String PLAYER = "LocalTester";

    private ObserverChecks() { }

    public static void main(String[] args) throws IOException {
        Path output = Path.of(args[0]);
        List<Frame> original = new ArrayList<>();
        Files.deleteIfExists(output);
        try (Replay.Recorder recorder = new Replay.Recorder(output)) {
            for (int tick = 0; tick <= 826; tick++) {
                Frame frame = demo(tick);
                original.add(frame);
                require(recorder.append(frame), "Demo must fit format limits");
            }
        }
        List<Frame> replay = Replay.read(output);
        require(original.equals(replay), "JSONL round trip");
        verifyFight(replay);
        verifyExpiredGlyph(replay);
        verifyIdentity();
        verifySession();
        verifyLiveDecisions();
        verifyRadiationEstimate();
        verifyHypixelLiveNameplates();
        verifyMalformed();
        verifyRecorderSequence(output.getParent());
        System.out.println("PASS 827 replay frames, identity checks, stale-frame guards and JSONL validation");
    }

    private static void verifyFight(List<Frame> replay) {
        var tracker = new FightTracker(SESSION, PLAYER);
        var deterministic = new FightTracker(SESSION, PLAYER);
        for (Frame frame : replay) {
            var view = tracker.accept(frame);
            require(view.equals(deterministic.accept(frame)), "Deterministic replay at tick " + frame.tick());
            var decision = SlayerDecision.from(new FightTracker.Observation(view, Map.of(), false));
            if (frame.tick() < 8) require(view.status() == Status.WAITING, "Wait for stable owner");
            if (frame.tick() == 8) {
                require(BOSS.equals(view.boss()) && view.hitsLeft() == 100, "First shield and own UUID");
                require(view.hp() == 210_000_000 && view.secondsLeft() == 240, "HP and timer parsed independently");
            }
            if (frame.tick() == 72) require(view.hitsLeft() == 1, "Singular hit label");
            if (frame.tick() == 120) require(view.radiation() == Radiation.PREPARING, "Mount prepares radiation");
            if (frame.tick() == 129) require(view.radiation() == Radiation.ACTIVE, "Beam confirmation");
            if (frame.tick() == 211) require(view.shield() == Shield.EXPECTED && view.glyphEligible(), "Second shield predicted");
            if (frame.tick() == 216) require(view.shieldRounds() == 2, "Second shield confirmed");
            if (frame.tick() == 237) require(view.holdingBeacon() && view.glyphs().isEmpty(), "Carry has no deadline");
            if (frame.tick() == 258) require(view.glyphs().getFirst().stage() == GlyphStage.FLYING
                    && view.glyphs().getFirst().deadline() == null, "Flight has no deadline");
            if (frame.tick() == 270) require(view.glyphs().getFirst().deadline() == 370, "Landing starts window");
            if (frame.tick() == 270) require(decision.action() == SlayerDecision.Action.GLYPH,
                    "Landed glyph takes precedence over an active hitshield");
            if (frame.tick() == 305) require(view.glyphs().getFirst().stage() == GlyphStage.RESOLVED, "Explicit glyph resolution");
            if (frame.tick() == 471) require(view.shieldRounds() == 3 && view.headsEligible(), "Third shield confirmed");
            if (frame.tick() == 510) require(view.heads().size() == 2, "Heads kept by UUID");
            if (frame.tick() == 510) require(decision.action() == SlayerDecision.Action.HEAD,
                    "Observed heads are handled before shield or DPS");
            if (frame.tick() == 555) require(view.shieldRounds() == 3 && !view.shieldExpected(), "HP recovery does not rearm threshold");
            if (frame.tick() == 652) require(view.radiation() == Radiation.ACTIVE && view.radiationRounds() == 3
                    && view.glyphs().getLast().stage() == GlyphStage.LANDED && view.heads().size() == 2, "Concurrent mechanics");
            if (frame.tick() == 652) require(decision.action() == SlayerDecision.Action.RADIATION,
                    "Do not drive into a glyph when beam geometry is unknown during radiation");
            if (frame.tick() == 700) require(view.glyphs().getLast().deadline() == 752, "Duplicate landing keeps original deadline");
            if (frame.tick() == 724) require(view.glyphs().getLast().stage() == GlyphStage.RESOLVED, "Second glyph resolves before deadline");
            if (frame.tick() >= 805) require(view.status() == Status.SUCCEEDED && BOSS.equals(view.boss()), "Outcome remains idempotent");
        }
        System.out.println("PASS three shield rounds, three radiation phases, concurrent glyph and heads, duplicate deadlines");
    }

    private static void verifyExpiredGlyph(List<Frame> replay) {
        var tracker = new FightTracker(SESSION, PLAYER);
        for (Frame frame : replay) {
            if (frame.tick() > 752) break;
            Frame variant = frame.tick() == 724 ? frame(SESSION, frame.tick(), frame.bodies(), frame.labels(), List.of()) : frame;
            tracker.accept(variant);
        }
        require(tracker.view().glyphs().getLast().stage() == GlyphStage.WINDOW_ELAPSED, "Unresolved window ends on time");
        require(tracker.view().status() == Status.TRACKING, "Window expiry alone is not a confirmed fight outcome");
    }

    private static Frame demo(long tick) {
        double bossX = tick < 335 ? 0 : 3;
        var bodies = new ArrayList<Body>();
        var labels = new ArrayList<Label>();
        var signals = new ArrayList<Signal>();
        appendEntity(bodies, labels, OTHER, 8, "[Lv655] ♃ Voidgloom Seraph IV 210M/210M❤", "LocalTester2");
        appendEntity(bodies, labels, TIER_THREE, 14, "[Lv534] Voidgloom Seraph III 50M/50M❤", PLAYER);
        appendEntity(bodies, labels, RADICAL, 19, "[Lv310] Voidling Radical 15M❤", null);
        if (tick < 805) {
            boolean mounted = between(tick, 120, 192) || between(tick, 348, 436) || between(tick, 613, 704);
            boolean held = between(tick, 237, 257) || between(tick, 615, 637);
            bodies.add(new Body(BOSS, pos(bossX, 64), held, mounted));
            labels.add(label(20, bossX, 67.2, "[Lv655] ♃ §dVoidgloom Seraph IV §a" + health(tick) + "M/210M❤"));
            if (tick >= 7) labels.add(label(21, bossX, 67.5, PLAYER + "’s SLAYER BOSS"));
            long seconds = 240 - tick / 20;
            labels.add(label(22, bossX, 67.8, String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)));
            if (tick <= 72) labels.add(label(23, bossX, 66.8, hitLabel(tick, 8, 72)));
            if (between(tick, 216, 272)) labels.add(label(23, bossX, 66.8, hitLabel(tick, 216, 272)));
            if (between(tick, 471, 536)) labels.add(label(23, bossX, 66.8, hitLabel(tick, 471, 536)));
        }
        switch ((int) tick) {
            case 129, 359, 626 -> signals.add(signal(SignalKind.RADIATION_STARTED, null, null));
            case 193, 437, 705 -> signals.add(signal(SignalKind.RADIATION_ENDED, null, null));
            case 258 -> signals.add(signal(SignalKind.GLYPH_FLYING, GLYPH_ONE, pos(2, 66)));
            case 270 -> signals.add(signal(SignalKind.GLYPH_LANDED, GLYPH_ONE, pos(3, 64)));
            case 305 -> {
                signals.add(signal(SignalKind.GLYPH_MISSING, GLYPH_ONE, null));
                signals.add(signal(SignalKind.GLYPH_RESOLVED, GLYPH_ONE, null));
            }
            case 481 -> signals.add(signal(SignalKind.HEAD_PRESENT, HEAD_ONE, pos(5, 67)));
            case 510 -> signals.add(signal(SignalKind.HEAD_PRESENT, HEAD_TWO, pos(0, 68)));
            case 638 -> signals.add(signal(SignalKind.GLYPH_FLYING, GLYPH_TWO, pos(4, 66)));
            case 652, 700 -> signals.add(signal(SignalKind.GLYPH_LANDED, GLYPH_TWO, pos(6, 64)));
            case 674 -> signals.add(signal(SignalKind.HEAD_MISSING, HEAD_ONE, null));
            case 698 -> signals.add(signal(SignalKind.HEAD_CLEARED, HEAD_TWO, null));
            case 724 -> signals.add(signal(SignalKind.GLYPH_RESOLVED, GLYPH_TWO, null));
            case 805, 806 -> signals.add(signal(SignalKind.SUCCESS, null, null));
            default -> { }
        }
        return frame(SESSION, tick, bodies, labels, signals);
    }

    private static int health(long tick) {
        if (tick < 80) return 210;
        if (tick < 120) return 200;
        if (tick < 211) return 174;
        if (tick < 280) return 139;
        if (tick < 348) return 125;
        if (tick < 465) return 104;
        if (tick < 541) return 69;
        if (tick < 550) return 62;
        if (tick < 555) return 72;
        if (tick < 613) return 61;
        if (tick < 760) return 34;
        return 9;
    }

    private static String hitLabel(long tick, int start, int end) {
        long hits = tick <= start ? 100 : 100 - 99 * (tick - start) / (end - start);
        return hits == 1 ? "1 Hit" : hits + " Hits";
    }

    private static void verifyIdentity() {
        var tracker = new FightTracker(SESSION, PLAYER);
        List<Body> bodies = List.of(new Body(BOSS, pos(0, 64), false, false), new Body(OTHER, pos(0.2, 64), false, false));
        List<Label> ambiguous = List.of(label(30, 0.1, 67, "Voidgloom Seraph IV 210M❤"),
                label(31, 0.1, 67.5, PLAYER + "'s SLAYER BOSS"));
        for (int tick = 0; tick < 4; tick++) {
            require(tracker.accept(frame(SESSION, tick, bodies, ambiguous, List.of())).status() == Status.WAITING,
                    "Equally aligned bodies are ambiguous");
        }
        for (String name : List.of("Voidgloom Seraph III", "Voidgloom Seraph II", "Voidgloom Seraph I", "Voidgloom Seraph IVX",
                "[Lv655] 210M❤", "Voidling Devotee", "Voidling Radical", "Voidling Fanatic", "Voidcrazed Maniac", "Special Zealot")) {
            var negative = new FightTracker(SESSION, PLAYER);
            var labels = List.of(label(31, 0, 67, name), label(32, 0, 67.5, PLAYER + "'s SLAYER BOSS"));
            negative.accept(frame(SESSION, 0, bodies.subList(0, 1), labels, List.of()));
            require(negative.accept(frame(SESSION, 1, bodies.subList(0, 1), labels, List.of())).status() == Status.WAITING,
                    "Reject " + name);
        }
        System.out.println("PASS Tier I–III, mini-bosses and ambiguous nameplates are excluded");
    }

    private static void verifySession() {
        var tracker = new FightTracker(SESSION, PLAYER);
        for (int tick = 0; tick < 10; tick++) tracker.accept(demo(tick));
        var foreign = new Signal(SignalKind.SUCCESS, OTHER, null, null);
        require(tracker.accept(frame(SESSION, 10, List.of(), List.of(), List.of(foreign))).status() == Status.LOST,
                "Other player's result cannot complete fight");
        require(tracker.accept(demo(11)).status() == Status.TRACKING, "Same UUID can return");
        require(tracker.accept(frame(uuid(80), 20, List.of(), List.of(), List.of(signal(SignalKind.SUCCESS, null, null))))
                .status() == Status.TRACKING, "Other world is ignored");
        require(tracker.accept(frame(SESSION, 11, List.of(), List.of(), List.of(signal(SignalKind.SUCCESS, null, null))))
                .status() == Status.TRACKING, "Duplicate tick ignored");
        require(tracker.accept(frame(SESSION, 12, List.of(), List.of(), List.of())).status() == Status.LOST,
                "Despawn has no result");
        require(tracker.accept(frame(SESSION, 53, List.of(), List.of(), List.of())).status() == Status.WAITING,
                "Loss eventually releases tracker");
    }

    private static void verifyMalformed() {
        for (String input : List.of("", "null\n", "{\"version\":2}\n", "{not JSON}\n", " ".repeat(98_305))) {
            try {
                Replay.read(new StringReader(input));
                throw new AssertionError("Malformed replay was accepted");
            } catch (IOException expected) { }
        }
    }

    private static void verifyLiveDecisions() {
        var tracker = new FightTracker(SESSION, PLAYER);
        UUID zealot = uuid(66);
        UUID unlabeled = uuid(67);
        var bodies = new ArrayList<Body>();
        var labels = new ArrayList<Label>();
        appendEntity(bodies, labels, OTHER, 0, "Voidgloom Seraph IV 210M❤", "SomeoneElse");
        appendEntity(bodies, labels, RADICAL, 4, "Voidling Radical 15M❤", null);
        bodies.add(new Body(zealot, pos(8, 64), false, false));
        labels.add(label(700, 8, 67, "[Lv100] Zealot Bruiser 65K❤"));
        bodies.add(new Body(unlabeled, pos(12, 64), false, false));
        var farm = tracker.acceptLive(frame(SESSION, 0, bodies, labels, List.of()), true);
        require(farm.farmTargets().keySet().equals(Set.of(RADICAL, zealot)), "Use positive farm identities only");

        appendEntity(bodies, labels, BOSS, 14, "Voidgloom Seraph IV 210M❤", PLAYER);
        var pending = tracker.acceptLive(frame(SESSION, 1, bodies, labels, List.of()), true);
        require(pending.pendingBoss() && pending.farmTargets().isEmpty()
                && SlayerDecision.from(pending).action() == SlayerDecision.Action.WAIT, "Wait on one valid owner sample");
        var locked = tracker.acceptLive(frame(SESSION, 2, bodies, labels, List.of()), true);
        require(locked.view().status() == Status.TRACKING && locked.farmTargets().isEmpty(), "Only fight the locked UUID");

        var lost = tracker.acceptLive(frame(SESSION, 3, List.of(), List.of(), List.of()), true);
        require(SlayerDecision.from(lost).action() == SlayerDecision.Action.WAIT, "Do not fall back to farming during occlusion");
        var conflict = tracker.acceptLive(frame(SESSION, 4, List.of(), List.of(), List.of(
                signal(SignalKind.SUCCESS, null, null), signal(SignalKind.FAILED, null, null))), true);
        require(conflict.view().status() == Status.LOST, "Conflicting outcomes cannot end the fight");
        var finished = tracker.acceptLive(frame(SESSION, 5, List.of(), List.of(), List.of(signal(SignalKind.SUCCESS, null, null))), true);
        require(finished.view().status() == Status.SUCCEEDED, "Owner-correlated result survives despawn");
        require(SlayerDecision.from(null).action() == SlayerDecision.Action.WAIT, "No live observation cannot trigger an action");
        System.out.println("PASS pending and lost bosses block farming, terminal messages must agree, farm identities are explicit");
    }

    private static void verifyRecorderSequence(Path directory) throws IOException {
        Path recording = directory.resolve("test-sequence.jsonl");
        try {
            try (var recorder = new Replay.Recorder(recording)) {
                require(recorder.append(demo(20)), "Start recording mid-fight");
                try {
                    recorder.append(demo(22));
                    throw new AssertionError("Recorder accepted a discontinuity");
                } catch (IllegalArgumentException expected) { }
                require(recorder.append(demo(21)), "Rejected gap must leave writer usable");
            }
            require(Replay.read(recording).size() == 2, "Recording stays readable after rejected gap");
        } finally {
            Files.deleteIfExists(recording);
        }
    }

    private static void verifyRadiationEstimate() {
        var tracker = new FightTracker(SESSION, PLAYER);
        var labels = List.of(label(20, 0, 67.2, "Voidgloom Seraph IV 175M❤"), label(21, 0, 67.5, PLAYER + "'s SLAYER BOSS"));
        for (long tick = 0; tick <= 43; tick++) {
            var body = new Body(BOSS, pos(0, 64), false, tick < 43);
            var view = tracker.accept(frame(SESSION, tick, List.of(body), labels, List.of()));
            if (tick >= 1 && tick <= 40) require(tracker.radiationWindupTicks() == 41 - tick,
                    "HUD windup uses the original mounted tick and counts down 40 to 1");
            if (tick == 0 || tick >= 41) require(tracker.radiationWindupTicks() == null,
                    "HUD never invents a windup without a visible preparing boss");
            if (tick == 40) require(view.radiation() == Radiation.PREPARING, "Windup remains a preparation estimate");
            if (tick == 41) require(view.radiation() == Radiation.ESTIMATED_ACTIVE && view.radiationRounds() == 0,
                    "Mounted estimate does not manufacture a beam confirmation");
            if (tick == 43) require(view.radiation() == Radiation.ENDED, "A dismount releases the estimate");
        }
    }

    private static void verifyHypixelLiveNameplates() {
        var tracker = new FightTracker(SESSION, PLAYER);
        UUID devotee = uuid(77);
        var farmObs = tracker.acceptLive(frame(SESSION, 0,
                List.of(new Body(devotee, pos(10, 64), false, false)),
                List.of(label(201, 10, 67, "[Lv210] Voidling Devotee 12M❤")),
                List.of()), true);
        require(farmObs.farmTargets().get(devotee) == FightTracker.FarmTarget.TIER_FOUR_MINIBOSS,
                "Voidling Devotee is classified as a T4 miniboss farm target");

        List<Body> bossBody = List.of(new Body(BOSS, pos(0, 64), false, false));
        List<Label> hitshieldLabels = List.of(
                label(202, 0, 67.2, "☠ Voidgloom Seraph IV 100 Hits"),
                label(203, 0, 66.9, "Spawned by: " + PLAYER));
        tracker.acceptLive(frame(SESSION, 1, bossBody, hitshieldLabels, List.of()), true);
        var locked = tracker.acceptLive(frame(SESSION, 2, bossBody, hitshieldLabels, List.of()), true);
        require(locked.view().status() == Status.TRACKING && BOSS.equals(locked.view().boss()),
                "Hypixel 'Spawned by: <Player>' locks own Voidgloom Seraph IV boss");
        require(locked.view().shield() == Shield.ACTIVE && Integer.valueOf(100).equals(locked.view().hitsLeft()),
                "Hypixel inline '100 Hits' nameplate activates hitshield state");

        var hpLabels = List.of(
                label(202, 0, 67.2, "☠ Voidgloom Seraph IV 181.4M❤"),
                label(203, 0, 66.9, "Spawned by: " + PLAYER));
        var hpObs = tracker.acceptLive(frame(SESSION, 3, bossBody, hpLabels, List.of()), true);
        require(Long.valueOf(181_400_000L).equals(hpObs.view().hp()),
                "Hypixel icon-prefixed Voidgloom Seraph IV nameplate parses boss HP accurately");

        // Verify multi-tier FightTracker supports Tier I, Tier II, and Tier III when explicitly selected.
        var t1 = new FightTracker(SESSION, PLAYER, 1);
        var t1Labels = List.of(label(204, 0, 67.2, "☠ Voidgloom Seraph I 300K❤"), label(205, 0, 66.9, "Spawned by: " + PLAYER));
        t1.acceptLive(frame(SESSION, 0, bossBody, t1Labels, List.of()), true);
        var t1View = t1.acceptLive(frame(SESSION, 1, bossBody, t1Labels, List.of()), true).view();
        require(t1View.status() == Status.TRACKING && Long.valueOf(300_000L).equals(t1View.hp()),
                "Tier I FightTracker locks and tracks 300K Voidgloom Seraph I");

        var t2 = new FightTracker(SESSION, PLAYER, 2);
        var t2Labels = List.of(label(206, 0, 67.2, "☠ Voidgloom Seraph II 12M❤"), label(207, 0, 66.9, "Spawned by: " + PLAYER));
        t2.acceptLive(frame(SESSION, 0, bossBody, t2Labels, List.of()), true);
        var t2View = t2.acceptLive(frame(SESSION, 1, bossBody, t2Labels, List.of()), true).view();
        require(t2View.status() == Status.TRACKING && Long.valueOf(12_000_000L).equals(t2View.hp()),
                "Tier II FightTracker locks and tracks 12M Voidgloom Seraph II");

        var t3 = new FightTracker(SESSION, PLAYER, 3);
        var t3Labels = List.of(label(208, 0, 67.2, "☠ Voidgloom Seraph III 50M❤"), label(209, 0, 66.9, "Spawned by: " + PLAYER));
        t3.acceptLive(frame(SESSION, 0, bossBody, t3Labels, List.of()), true);
        var t3View = t3.acceptLive(frame(SESSION, 1, bossBody, t3Labels, List.of()), true).view();
        require(t3View.status() == Status.TRACKING && Long.valueOf(50_000_000L).equals(t3View.hp()),
                "Tier III FightTracker locks and tracks 50M Voidgloom Seraph III");

        // V7: Hypixel tierless Voidgloom Seraph nameplates, inline hits + timer, and drifted 1.8m armor stand
        var tierlessTracker = new FightTracker(SESSION, PLAYER, 4);
        var tierlessHits = List.of(
                label(210, 1.8, 67.2, "☠ Voidgloom Seraph 100 Hits"),
                label(211, 1.8, 66.8, "Spawned by: " + PLAYER));
        tierlessTracker.acceptLive(frame(SESSION, 0, bossBody, tierlessHits, List.of()), true);
        var tHitsView = tierlessTracker.acceptLive(frame(SESSION, 1, bossBody, tierlessHits, List.of()), true).view();
        require(tHitsView.status() == Status.TRACKING && tHitsView.shield() == Shield.ACTIVE
                        && Integer.valueOf(100).equals(tHitsView.hitsLeft()),
                "Tierless '☠ Voidgloom Seraph 100 Hits' at 1.8m offset locks boss & activates hitshield");

        var tierlessTimerHits = List.of(
                label(210, 0, 67.2, "☠ Voidgloom Seraph 98 Hits 3:55"),
                label(211, 0, 66.8, "Spawned by: " + PLAYER));
        var tTimerView = tierlessTracker.acceptLive(frame(SESSION, 2, bossBody, tierlessTimerHits, List.of()), true).view();
        require(Integer.valueOf(98).equals(tTimerView.hitsLeft()) && Integer.valueOf(235).equals(tTimerView.secondsLeft()),
                "Tierless inline hits + timer parses both hits and remaining seconds");

        var tierlessHp = List.of(
                label(210, 0, 67.2, "☠ Voidgloom Seraph 181.4M❤"),
                label(211, 0, 66.8, "Spawned by: " + PLAYER));
        var tHpView = tierlessTracker.acceptLive(frame(SESSION, 3, bossBody, tierlessHp, List.of()), true).view();
        require(Long.valueOf(181_400_000L).equals(tHpView.hp()),
                "Tierless '☠ Voidgloom Seraph 181.4M❤' parses live boss HP");
    }

    private static void appendEntity(List<Body> bodies, List<Label> labels, UUID id, double x, String name, String owner) {
        bodies.add(new Body(id, pos(x, 64), false, false));
        labels.add(new Label(id, id, pos(x, 64), LabelSource.ENTITY, name));
        if (owner != null) labels.add(label(100 + (int) x, x, 67.5, owner + "'s SLAYER BOSS"));
    }

    private static Frame frame(UUID session, long tick, List<Body> bodies, List<Label> labels, List<Signal> signals) {
        return new Frame(Frame.VERSION, session, tick, PLAYER, bodies, labels, signals);
    }

    private static Signal signal(SignalKind kind, UUID subject, Position position) {
        return new Signal(kind, BOSS, subject, position);
    }

    private static Label label(int id, double x, double y, String text) {
        LabelSource source = id % 2 == 0 ? LabelSource.TEXT_DISPLAY : LabelSource.ARMOR_STAND;
        return new Label(uuid(id), null, pos(x, y), source, text);
    }

    private static Position pos(double x, double y) { return new Position(x, y, 0); }
    private static UUID uuid(int value) { return new UUID(0, value); }
    private static boolean between(long value, int start, int end) { return value >= start && value <= end; }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
