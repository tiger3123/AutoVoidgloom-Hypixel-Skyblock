package local.voidgloom.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import local.voidgloom.combat.SurvivalController;
import local.voidgloom.combat.SurvivalController.Item;
import local.voidgloom.combat.VoidgloomStateMachine;
import local.voidgloom.combat.YangGlyphNavigator;
import local.voidgloom.core.FightTracker.Glyph;
import local.voidgloom.core.FightTracker.GlyphStage;
import local.voidgloom.core.FightTracker.Head;
import local.voidgloom.core.FightTracker.HeadStage;
import local.voidgloom.core.FightTracker.Observation;
import local.voidgloom.core.FightTracker.Radiation;
import local.voidgloom.core.FightTracker.Shield;
import local.voidgloom.core.FightTracker.Status;
import local.voidgloom.core.FightTracker.View;
import local.voidgloom.core.Frame.Position;
import local.voidgloom.fabric.kinematics.HumanAimEngine;
import local.voidgloom.fabric.kinematics.StochasticInputEngine;
import local.voidgloom.safety.FailsafeController;
import local.voidgloom.safety.WatchdogDetector;
import local.voidgloom.safety.WatchdogDetector.Sample;
import local.voidgloom.safety.WatchdogDetector.Threat;
import local.voidgloom.safety.WatchdogDetector.ThreatLevel;

/** Seeded replay checks of safety boundaries, timed input and concurrent encounter mechanics. */
public final class BackendChecks {
    private static final UUID BOSS = new UUID(0, 1);
    private static final UUID BOT = new UUID(0, 2);
    private static final Position ORIGIN = new Position(0, 0, 0);

    private BackendChecks() { }

    public static void main(String[] args) {
        watchdog();
        failsafe();
        aim();
        stochastic();
        survival();
        navigation();
        combat();
    }

    private static Sample sample(Position position, Position look, boolean spectator, boolean invisible, boolean excluded) {
        return new Sample(BOT, position, position, look, spectator, invisible, excluded);
    }

    private static Threat scan(WatchdogDetector detector, long tick, Sample value) {
        return detector.update(tick, ORIGIN, ORIGIN, List.of(value));
    }

    private static void watchdog() {
        for (int direction : new int[] {-1, 1}) {
            var detector = new WatchdogDetector();
            Threat result = Threat.none();
            for (int tick = 0; tick <= 48; tick++) {
                double angle = Math.toRadians(175 + direction * 10 * tick);
                // Both entities move through the world; detection uses horizontal relative position.
                Position player = new Position(tick, 4, tick / 2.0);
                Position entity = new Position(player.x() + 3 * Math.cos(angle), 6, player.z() + 3 * Math.sin(angle));
                result = detector.update(tick, player, player, List.of(sample(entity, ORIGIN, false, false, false)));
                if (tick < 9) require(result.level() == ThreatLevel.NONE, "Orbit requires the full ten-tick window");
                if (tick == 9) {
                    require(result.level() == ThreatLevel.ELEVATED, "10 degrees/tick detects both orbit directions across wraparound");
                    require(Math.abs(result.metrics().meanRadius() - 3) < 1e-10, "Radius excludes vertical displacement");
                }
            }
            require(result.level() == ThreatLevel.CRITICAL, "Persistent orbit escalates to critical");
        }
        for (int scenario = 0; scenario < 4; scenario++) {
            var detector = new WatchdogDetector();
            for (int tick = 0; tick < 20; tick++) {
                double angle = Math.toRadians(scenario == 0 ? tick % 2 * 30 : tick * 25);
                double radius = scenario == 1 ? 3 + (tick % 2 == 0 ? 1 : -1) : scenario == 2 ? 7 : 3;
                Threat result = scan(detector, tick, sample(new Position(radius * Math.cos(angle), 0, radius * Math.sin(angle)),
                        ORIGIN, false, false, scenario == 3));
                require(result.level() == ThreatLevel.NONE, "Reversing, radially unstable, distant and excluded entities cannot trigger");
            }
        }
        var detector = new WatchdogDetector();
        Sample scrutiny = sample(new Position(16, 0, 0), new Position(-4, 0, 0), true, false, false);
        for (int tick = 0; tick < 30; tick++) {
            Threat result = scan(detector, tick, scrutiny);
            require(result.level() == (tick < 29 ? ThreatLevel.SUSPICIOUS : ThreatLevel.ELEVATED), "Thirty continuous normalized gaze samples required");
        }
        require(scan(detector, 29, scrutiny).metrics().gazeTicks() == 30, "Duplicate ticks never extend gaze");
        require(scan(detector, 31, scrutiny).metrics().gazeTicks() == 1, "A missing tick breaks gaze continuity");
        scan(detector, 32, sample(new Position(16, 0, 0), new Position(0, 0, 1), true, false, false));
        require(scan(detector, 33, scrutiny).metrics().gazeTicks() == 1, "Looking away resets the gaze counter");
        detector.update(34, ORIGIN, ORIGIN, List.of());
        require(scan(detector, 35, scrutiny).metrics().gazeTicks() == 1, "Despawn discards old tracking state");
        detector.reset();
        for (int tick = 0; tick < 90; tick++) {
            Threat result = scan(detector, tick, sample(new Position(3, 0, 0), new Position(-1, 0, 0), false, true, false));
            if (tick == 89) require(result.level() == ThreatLevel.CRITICAL, "Persistent invisible scrutiny escalates");
        }
        require(scan(new WatchdogDetector(), 0, sample(new Position(17, 0, 0), new Position(-1, 0, 0), true, false, false)).level()
                == ThreatLevel.NONE, "Scrutiny outside sixteen blocks is ignored");
        System.out.println("PASS watchdog orbit thresholds, exclusions, angle wrap, gaze continuity and escalation");
    }

    private static void failsafe() {
        var controller = new FailsafeController(new Random(4));
        var actions = new SafetyActions();
        Threat elevated = new Threat(ThreatLevel.ELEVATED, BOT, null);
        controller.update(elevated, 0, 0, actions);
        require(controller.state() == FailsafeController.State.DEFENSIVE_EVADE && actions.halts == 1 && actions.clears == 1,
                "Elevated threat immediately stops combat and clears input");
        require(Math.abs(actions.deflection) >= 45 && Math.abs(actions.deflection) <= 90, "Deflection is 45–90 degrees");
        controller.update(Threat.none(), 1, 50, actions);
        controller.update(Threat.none(), 40, 2000, actions);
        require(!controller.allowsCombat(2000), "Defense cannot resume early");
        controller.update(Threat.none(), 101, 5050, actions);
        require(controller.state() == FailsafeController.State.NORMAL && !controller.allowsCombat(5050)
                && controller.allowsCombat(6000), "Quiet period is followed by reaction latency");
        controller.update(elevated, 110, 6000, actions);
        controller.update(Threat.none(), 111, 6050, actions);
        require(controller.state() == FailsafeController.State.DEFENSIVE_EVADE, "A second evade cannot reuse the old quiet period");
        controller.update(new Threat(ThreatLevel.CRITICAL, BOT, null), 112, 6100, actions);
        controller.update(Threat.none(), 114, 6249, actions);
        require(controller.locked() && actions.commands == 0, "Abort locks immediately but delays the command 150ms");
        controller.update(Threat.none(), 115, 6250, actions);
        require(actions.commands == 1 && actions.disconnects == 0, "Command sent exactly once after delay");
        controller.update(Threat.none(), 134, 7200, actions);
        require(actions.disconnects == 0, "No disconnect before twenty ticks after the command");
        controller.update(Threat.none(), 135, 7250, actions);
        controller.update(Threat.none(), 200, 10000, actions);
        require(actions.disconnects == 1 && actions.commands == 1 && controller.locked(), "Disconnect is one-shot and macro remains locked");
        controller = new FailsafeController(new Random(5));
        actions = new SafetyActions();
        controller.update(elevated, 0, 0, actions);
        controller.update(elevated, 100, 5000, actions);
        require(controller.locked(), "Persistent elevated threat escalates even without detector escalation");
        actions.online = false;
        controller.update(Threat.none(), 104, 5200, actions);
        controller.update(Threat.none(), 124, 6200, actions);
        require(actions.commands == 0 && actions.disconnects == 0, "Already disconnected sessions receive no network actions");
        System.out.println("PASS defensive quiet periods, reaction delay, persistent-threat abort and disconnect deadline");
    }

    private static void aim() {
        require(HumanAimEngine.minimumJerk(-1) == 0 && HumanAimEngine.minimumJerk(2) == 1
                && HumanAimEngine.minimumJerk(0.5) == 0.5, "Minimum-jerk endpoints and midpoint");
        for (double sensitivity : new double[] {0, 0.5, 1}) {
            float gcd = HumanAimEngine.sensitivityGcd(sensitivity);
            var engine = new HumanAimEngine(new Random(8));
            float yaw = 0, pitch = 0;
            for (int time = 0; time <= 600; time += 5) {
                var next = engine.aim(yaw, pitch, 90, 20, sensitivity, time);
                require(onGrid(next.yaw() - yaw, gcd) && onGrid(next.pitch() - pitch, gcd), "Every applied mouse delta is quantized");
                yaw = next.yaw();
                pitch = next.pitch();
            }
            require(Math.abs(yaw - 90) < gcd && Math.abs(pitch - 20) < gcd, "Aim converges within one sensitivity step");
        }
        var engine = new HumanAimEngine(new Random(9));
        engine.aim(0, 0, 90, 0, 0.5, 0);
        var overshoot = engine.aim(0, 0, 90, 0, 0.5, 383);
        require(overshoot.yaw() > 92.5 && overshoot.yaw() < 97.5, "Three to eight percent overshoot near 85 percent of the trajectory");
        var settled = engine.aim(overshoot.yaw(), overshoot.pitch(), 90, 0, 0.5, 450);
        require(Math.abs(settled.yaw() - 90) < 0.16, "Overshoot receives a damped terminal correction");
        engine.reset();
        engine.aim(179, 89.99f, -179, 100, 1, 0);
        var wrapped = engine.aim(179, 89.99f, -179, 100, 1, 1000);
        require(wrapped.yaw() > 179 && wrapped.yaw() < 182 && wrapped.pitch() <= 90, "Shortest yaw path and bounded pitch");
        System.out.println("PASS sensitivity quantization, smooth trajectories, overshoot correction and pitch limits");
    }

    private static boolean onGrid(float delta, float gcd) {
        return Math.abs(delta / gcd - Math.rint(delta / gcd)) < 0.002;
    }

    private static void stochastic() {
        var engine = new StochasticInputEngine(new Random(10));
        long[] delays = new long[20000];
        long totalIntervals = 0;
        for (int i = 0; i < delays.length; i++) {
            delays[i] = engine.reactionDelayMs();
            long interval = engine.clickIntervalMs();
            long hold = engine.holdDurationMs();
            require(delays[i] >= 120 && interval >= 80 && interval <= 133 && hold >= 45 && hold <= 110,
                    "Reaction, Weibull interval and hold bounds");
            totalIntervals += interval;
        }
        Arrays.sort(delays);
        double cps = 1000.0 * delays.length / totalIntervals;
        require(delays[delays.length / 2] >= 185 && delays[delays.length / 2] <= 200 && cps >= 7.5 && cps <= 12.5,
                "Seeded reaction median and mean CPS match the requested distributions");
        engine.reset();
        require(engine.click(0, true, true).press(), "First shield click presses");
        require(engine.releaseExpired(44).held(), "Polling does not cancel the sampled hold");
        require(engine.releaseExpired(99).release(), "Shield hold releases before the next two-tick cycle");
        require(!engine.click(99, true, true).press() && engine.click(100, true, true).press(), "Shield clicks keep a 100ms cadence");
        require(engine.click(101, false, false).release(), "Disabling combat releases the button immediately");
        engine.react(1000);
        require(!engine.ready(1119) && engine.ready(2000), "Reaction gate blocks early actions");
        engine.onHit(2000);
        require(!engine.movement(2049, true, false, true, false, true, false).forward()
                && engine.movement(2050, true, false, true, false, true, false).forward(), "W-tap releases forward for exactly 50ms");
        engine.reset();
        boolean left = engine.movement(0, true, false, true, true, true, false).left();
        require(engine.movement(399, true, false, true, true, true, false).left() == left, "Strafe phase is at least 400ms");
        require(engine.movement(901, false, true, true, false, true, true).left() != left, "Strafe alternates within 900ms");
        require(!engine.movement(902, true, false, true, true, false, true).jump(), "Predictive and laser jumps require grounded feet");
        System.out.println("PASS stochastic reaction/CPS distributions, hold/release, strafe timing and hit-confirmed W-tap");
    }

    private static void survival() {
        var controller = new SurvivalController();
        var actions = new CombatActions();
        require(controller.update(0, 1, true, false, actions) && actions.used.equals(List.of(Item.WAND)), "Combat begins with wand upkeep");
        actions.used.clear();
        require(!controller.update(119, 1, true, false, actions) && controller.update(120, 1, true, false, actions), "Wand recasts after 120 ticks");
        actions.used.clear();
        require(controller.update(121, 0.49, true, false, actions) && actions.used.equals(List.of(Item.FLORID)), "Florid burst below fifty percent");
        actions.used.clear();
        require(controller.update(122, 0.29, true, false, actions) && actions.used.equals(List.of(Item.END_STONE)), "End Stone mitigation below thirty percent");
        actions.used.clear();
        require(controller.update(123, 0.1, true, true, actions) && actions.used.equals(List.of(Item.WITHER_CLOAK)) && controller.cloakActive(),
                "Lethal glyph cloak takes priority over healing");
        require(!controller.protect(124, true, actions) && !controller.protect(132, false, actions), "Cloak never toggles repeatedly during danger or toggle cooldown");
        require(controller.protect(133, false, actions) && !controller.cloakActive(), "Cloak is released after danger");
        require(controller.update(134, Double.NaN, true, true, actions) && controller.cloakActive(),
                "A new lethal threat reactivates cloak immediately even during toggle cooldown or unknown health");
        controller = new SurvivalController();
        actions = new CombatActions();
        actions.available.remove(Item.WAND);
        require(!controller.update(0, 0.9, false, false, actions), "Missing items do not consume cooldown");
        actions.available.add(Item.WAND);
        require(controller.update(1, 0.9, false, false, actions), "Wand also maintains injured players outside combat");
        System.out.println("PASS survival priorities, wand upkeep, emergency cloak and unavailable-item retry");
    }

    private static void navigation() {
        var navigator = new YangGlyphNavigator();
        var actions = new CombatActions();
        Glyph glyph = new Glyph(BOT, GlyphStage.LANDED, new Position(10, 0, 0), 100L);
        navigator.update(glyph, ORIGIN, 0, actions);
        require(actions.used.equals(List.of(Item.TELEPORT)) && actions.forward && actions.paths == 0, "Clear distant glyph uses AOTE then approaches");
        navigator.update(glyph, ORIGIN, 19, actions);
        require(actions.used.size() == 1, "Teleport cooldown prevents repeated warps");
        actions.visible = false;
        navigator.update(glyph, ORIGIN, 20, actions);
        require(actions.paths == 1 && !actions.forward, "Obstructed glyph delegates movement to Baritone pathfinding");
        require(!navigator.emergency(glyph, ORIGIN, 80) && navigator.emergency(glyph, ORIGIN, 81)
                && !navigator.emergency(glyph, YangGlyphNavigator.center(glyph), 99), "Cloak uses strict twenty-tick and two-meter boundaries");
        actions.visible = true;
        navigator.update(glyph, YangGlyphNavigator.center(glyph), 90, actions);
        require(!actions.forward && !actions.orbit, "Glyph arrival stops navigation");
        System.out.println("PASS glyph warp, obstructed A* delegation, arrival and strict emergency thresholds");
    }

    private static Observation observation(long tick, Shield shield, int round, Radiation radiation, List<Glyph> glyphs, List<Head> heads) {
        return new Observation(new View(Status.TRACKING, BOSS, tick, 70_000_000L, 200, shield, 100, round, false,
                radiation, 1, false, false, false, true, true, glyphs, heads), Map.of(), false);
    }

    private static VoidgloomStateMachine.Context context(double health, boolean beam) {
        return new VoidgloomStateMachine.Context(ORIGIN, ORIGIN, new Position(0, 0, 4), 0, 0, health, beam, 1);
    }

    private static void combat() {
        var controller = new VoidgloomStateMachine(new SurvivalController(), new Random(12));
        var actions = new CombatActions();
        Glyph glyph = new Glyph(BOT, GlyphStage.LANDED, new Position(10, 0, 0), 20L);
        Head near = new Head(new UUID(0, 3), HeadStage.PRESENT, new Position(0, 0, 5));
        Head far = new Head(new UUID(0, 4), HeadStage.PRESENT, new Position(5, 0, 0));
        controller.update(observation(1, Shield.ACTIVE, 1, Radiation.PREPARING, List.of(glyph), List.of(far, near)), context(0.1, true), actions);
        require(controller.state() == VoidgloomStateMachine.State.GLYPH_EVASION && actions.used.equals(List.of(Item.WITHER_CLOAK))
                && actions.attacks.isEmpty(), "Glyph and lethal cloak outrank radiation, gaze, shield and healing");
        controller.update(observation(2, Shield.ACTIVE, 1, Radiation.PREPARING, List.of(), List.of(far, near)), context(1, true), actions);
        require(controller.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE && actions.retreat && !actions.orbit && !actions.jump,
                "Radiation windup retreats to fourteen meters");
        controller.update(observation(41, Shield.ACTIVE, 1, Radiation.ACTIVE, List.of(), List.of(far, near)), context(1, true), actions);
        require(actions.orbit && actions.jump && actions.direction == -1, "Active radiation counter-rotates and jumps on beam intersection");
        controller.update(observation(42, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of(far, near)), context(1, false), actions);
        require(controller.state() == VoidgloomStateMachine.State.NUKEKUBI_GAZE && controller.selectedHead().equals(near.id())
                && controller.gazeDuration() >= 12 && controller.gazeDuration() <= 16 && actions.orbit, "Heads sort by crosshair distance and orbit while gazing");
        controller.update(observation(43, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of(far, near)), context(1, false), actions);
        require(controller.selectedHead().equals(near.id()), "Gaze lock remains stable during its dwell interval");
        controller.update(observation(44, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of(far)), context(1, false), actions);
        require(controller.selectedHead().equals(far.id()), "Despawn immediately advances to the next head");
        controller.update(new Observation(observation(44, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of(far)).view(), Map.of(), true),
                context(1, false), actions);
        require(controller.state() == VoidgloomStateMachine.State.WAIT && !actions.orbit,
                "Invalid identity halts movement even when the observation tick is repeated");

        controller = new VoidgloomStateMachine(new SurvivalController(), new Random(13));
        actions = new CombatActions();
        for (long tick = 0; tick <= 85; tick++) {
            actions.tick = tick;
            controller.update(observation(tick, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()), context(1, false), actions);
        }
        require(actions.used.subList(0, 3).equals(List.of(Item.WAND, Item.KATANA, Item.SUMMON)), "Shield setup uses Soulcry then summons after survival upkeep");
        require(actions.used.stream().filter(item -> item == Item.SUMMON).count() == 1
                && actions.used.stream().filter(item -> item == Item.KATANA).count() == 2, "Summons are once per shield round and Soulcry respects eighty ticks");
        for (int i = 1; i < actions.attacks.size(); i++) require(actions.attacks.get(i) - actions.attacks.get(i - 1) >= 2, "Shield attack requests are at least two ticks apart");
        int attacks = actions.attacks.size();
        controller.update(observation(85, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()), context(1, false), actions);
        require(actions.attacks.size() == attacks, "Duplicate observations cannot attack twice");
        actions.tick = 86;
        controller.update(observation(86, Shield.ACTIVE, 2, Radiation.ENDED, List.of(), List.of()), context(1, false), actions);
        require(actions.used.getLast() == Item.SUMMON, "A new shield round deploys summons again");
        actions.tick = 87;
        controller.update(observation(87, Shield.CLEARED, 2, Radiation.ENDED, List.of(), List.of()), context(1, false), actions);
        require(controller.state() == VoidgloomStateMachine.State.DPS_ENGAGE && !actions.shieldAttack, "Shield drop switches immediately to DPS");
        System.out.println("PASS combat priority arbitration, radiation timing, multi-head gaze and hitshield utility/click cadence");
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private static final class SafetyActions implements FailsafeController.Actions {
        int halts, clears, commands, disconnects;
        double deflection;
        boolean online = true;
        @Override public void halt() { halts++; }
        @Override public void clearInputs() { clears++; }
        @Override public void deflect(UUID entity, double degrees) { deflection = degrees; }
        @Override public void idle(FailsafeController.Idle behavior, long durationMs) {
            if (behavior == FailsafeController.Idle.SNEAK) require(durationMs >= 150 && durationMs <= 250, "Sneak tap length");
        }
        @Override public void command(String value) { require(value.equals("lobby") || value.equals("hub"), "Abort command"); commands++; }
        @Override public boolean connected() { return online; }
        @Override public void disconnect() { disconnects++; }
        @Override public void notifyUser(String message) { require(!message.isBlank(), "Safety notifies the player"); }
    }

    private static final class CombatActions implements VoidgloomStateMachine.Actions {
        final EnumSet<Item> available = EnumSet.allOf(Item.class);
        final List<Item> used = new ArrayList<>();
        final List<Long> attacks = new ArrayList<>();
        boolean visible = true, forward, retreat, orbit, jump, shieldAttack;
        int paths, direction;
        long tick;
        @Override public boolean use(Item item) { if (!available.contains(item)) return false; used.add(item); return true; }
        @Override public double aim(Position value) { return 0; }
        @Override public boolean clearSight(Position value) { return visible; }
        @Override public void move(boolean advance, boolean back, boolean circle, boolean leap) {
            forward = advance; retreat = back; orbit = circle; jump = leap;
        }
        @Override public void pathTo(Position value) { paths++; }
        @Override public void cancelPath() { }
        @Override public void attack(boolean shield) { attacks.add(tick); shieldAttack = shield; }
        @Override public void orbitDirection(int value) { direction = value; }
    }
}
