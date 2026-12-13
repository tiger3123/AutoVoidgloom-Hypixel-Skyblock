package local.voidgloom.backend;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import local.voidgloom.combat.SurvivalController;
import local.voidgloom.combat.SurvivalController.Item;
import local.voidgloom.combat.VoidgloomStateMachine;
import local.voidgloom.combat.VoidgloomStateMachine.Context;
import local.voidgloom.combat.VoidgloomStateMachine.State;
import local.voidgloom.combat.YangGlyphNavigator;
import local.voidgloom.core.FightTracker;
import local.voidgloom.core.FightTracker.Glyph;
import local.voidgloom.core.FightTracker.GlyphStage;
import local.voidgloom.core.FightTracker.Head;
import local.voidgloom.core.FightTracker.HeadStage;
import local.voidgloom.core.FightTracker.Observation;
import local.voidgloom.core.FightTracker.Radiation;
import local.voidgloom.core.FightTracker.Shield;
import local.voidgloom.core.Frame.Position;
import local.voidgloom.fabric.kinematics.HumanAimEngine;
import local.voidgloom.fabric.kinematics.StochasticInputEngine;
import local.voidgloom.safety.FailsafeController;
import local.voidgloom.safety.WatchdogDetector;
import local.voidgloom.safety.WatchdogDetector.Sample;
import local.voidgloom.safety.WatchdogDetector.Threat;
import local.voidgloom.safety.WatchdogDetector.ThreatLevel;

/** Seeded behavioral contracts, independent of native Minecraft initialization. */
public final class BackendContractChecks {
    private static final UUID ENTITY = new UUID(0, 1);
    private static final UUID SECOND = new UUID(0, 2);
    private static final UUID BOSS = new UUID(0, 3);
    private static final Position ORIGIN = new Position(0, 64, 0);
    private static final Position EYE = new Position(0, 65.6, 0);
    private static final Position BOSS_POSITION = new Position(0, 64, 3);
    private static final Context CONTEXT = new Context(ORIGIN, EYE, BOSS_POSITION, 0, 0, 1, false, 1);

    private BackendContractChecks() { }

    public static void main(String[] args) {
        verifyOrbit();
        verifyGaze();
        verifyFailsafe();
        verifyAim();
        verifyInputs();
        verifyCombat();
        verifySurvival();
        System.out.println("PASS backend contracts: orbit/gaze, failsafe timers, quantized aim, stochastic input, combat priority and survival");
    }

    private static void verifyOrbit() {
        for (int direction : new int[] {-1, 1}) {
            var detector = new WatchdogDetector();
            Threat threat = Threat.none();
            for (int tick = 0; tick < 10; tick++) {
                double angle = Math.toRadians(170 + direction * 12 * tick);
                threat = detector.update(tick, ORIGIN, EYE, List.of(orbit(angle, 3, false)));
                require(threat.level() == (tick < 9 ? ThreatLevel.NONE : ThreatLevel.ELEVATED), "Full orbit window, including angle wrapping");
            }
            require(threat.metrics().directionConsistency() == 1 && threat.metrics().radialVariance() < 1e-20,
                    "Consistent direction and fixed radius");
            require(Math.signum(threat.metrics().meanAngularSpeed()) == direction, "Signed angular velocity");
            for (int tick = 10; tick < 49; tick++) {
                threat = detector.update(tick, ORIGIN, EYE, List.of(orbit(Math.toRadians(170 + direction * 12 * tick), 3, false)));
            }
            require(threat.level() == ThreatLevel.CRITICAL, "Persistent orbit escalates");
            require(detector.update(49, ORIGIN, EYE, List.of()).level() == ThreatLevel.NONE, "Despawn purges history");
            require(detector.update(50, ORIGIN, EYE, List.of(orbit(1, 3, false))).level() == ThreatLevel.NONE, "Respawn needs new window");
        }
        for (int mode = 0; mode < 5; mode++) {
            var detector = new WatchdogDetector();
            Threat threat = Threat.none();
            for (int tick = 0; tick < 30; tick++) {
                double angle = Math.toRadians(mode == 0 ? tick % 2 * 30 : tick * (mode == 1 ? 9 : 12));
                double radius = mode == 2 ? 6 : mode == 3 ? (tick % 2 == 0 ? 2 : 5) : 3;
                threat = detector.update(tick, ORIGIN, EYE, List.of(orbit(angle, radius, mode == 4)));
            }
            require(threat.level() == ThreatLevel.NONE, "Reject reversed direction, slow speed, wrong radius, radial variance and exclusions: " + mode);
        }
        var detector = new WatchdogDetector();
        for (int tick = 0; tick < 9; tick++) detector.update(tick, ORIGIN, EYE, List.of(orbit(tick, 3, false)));
        require(detector.update(10, ORIGIN, EYE, List.of(orbit(10, 3, false))).level() == ThreatLevel.NONE, "A skipped tick breaks the orbit window");

        WatchdogDetector sprintDetector = new WatchdogDetector();
        UUID mobId = UUID.randomUUID();
        Position stationaryMob = new Position(0, 64, 1.5);
        for (long tick = 45; tick <= 55; tick++) {
            Position sprintingPlayer = new Position((tick - 50) * 0.5, 64, 0);
            Threat t = sprintDetector.update(tick, sprintingPlayer, sprintingPlayer,
                    List.of(new Sample(mobId, stationaryMob, stationaryMob, new Position(0, 0, 1), false, false, false)));
            require(t.level() == ThreatLevel.NONE, "Sprinting past a stationary mob must not trigger orbit");
        }

        for (double r : new double[] {1.5, 5.5}) {
            for (int direction : new int[] {-1, 1}) {
                WatchdogDetector boundaryDet = new WatchdogDetector();
                UUID botId = UUID.randomUUID();
                for (long tick = 0; tick < 10; tick++) {
                    double angle = Math.toRadians(direction * tick * 10.0);
                    Position m = new Position(r * Math.cos(angle), 64, r * Math.sin(angle));
                    Threat t = boundaryDet.update(tick, ORIGIN, EYE,
                            List.of(new Sample(botId, m, m, new Position(0, 0, 1), false, false, false)));
                    if (tick == 9) {
                        require(t.level() == ThreatLevel.ELEVATED, "Exact boundary radius " + r + "m must detect at tick 9");
                    }
                }
            }
        }
    }

    private static Sample orbit(double angle, double radius, boolean excluded) {
        Position point = new Position(radius * Math.cos(angle), 64, radius * Math.sin(angle));
        return new Sample(ENTITY, point, point, new Position(0, 0, 1), false, false, excluded);
    }

    private static void verifyGaze() {
        var detector = new WatchdogDetector();
        Position feet = new Position(8, 64, 0);
        Position eye = new Position(8, 65.6, 0);
        Sample observer = new Sample(ENTITY, feet, eye, new Position(-4, 0, 0), true, false, false);
        for (int tick = 0; tick < 90; tick++) {
            Threat threat = detector.update(tick, ORIGIN, EYE, List.of(observer));
            ThreatLevel expected = tick < 29 ? ThreatLevel.SUSPICIOUS : tick < 89 ? ThreatLevel.ELEVATED : ThreatLevel.CRITICAL;
            require(threat.level() == expected, "Gaze must persist for 30 contiguous ticks");
        }
        Sample away = new Sample(ENTITY, feet, eye, new Position(1, 0, 0), true, false, false);
        require(detector.update(90, ORIGIN, EYE, List.of(away)).metrics().gazeTicks() == 0, "Looking away breaks gaze continuity");
        Sample tooFar = new Sample(ENTITY, new Position(16.1, 64, 0), eye, new Position(-1, 0, 0), false, true, false);
        require(detector.update(91, ORIGIN, EYE, List.of(tooFar)).level() == ThreatLevel.NONE, "Invisible scrutiny radius is bounded");
        Sample normal = new Sample(ENTITY, feet, eye, new Position(-1, 0, 0), false, false, false);
        for (int tick = 92; tick < 140; tick++) require(detector.update(tick, ORIGIN, EYE, List.of(normal)).level() == ThreatLevel.NONE,
                "Visible ordinary players watching are not staff evidence");
    }

    private static void verifyFailsafe() {
        var actions = new SafetyActions();
        var failsafe = new FailsafeController(new Random(17));
        failsafe.update(new Threat(ThreatLevel.SUSPICIOUS, ENTITY, null), 0, 0, actions);
        require(failsafe.allowsCombat(0), "Suspicion alone does not halt combat");
        failsafe.update(new Threat(ThreatLevel.ELEVATED, ENTITY, null), 1, 50, actions);
        require(failsafe.state() == FailsafeController.State.DEFENSIVE_EVADE && actions.halts == 1,
                "Elevated threat immediately halts combat and utility");
        require(Math.abs(actions.deflection) >= 45 && Math.abs(actions.deflection) <= 90, "Deflection is 45 to 90 degrees");
        for (int tick = 2; tick < 60; tick++) failsafe.update(Threat.none(), tick, tick * 50L, actions);
        require(failsafe.state() == FailsafeController.State.DEFENSIVE_EVADE, "No resume before 3 seconds");
        for (int tick = 60; tick <= 105; tick++) failsafe.update(Threat.none(), tick, tick * 50L, actions);
        require(failsafe.state() == FailsafeController.State.NORMAL && failsafe.allowsCombat(6000), "Threat clearance resumes after quiet interval and reaction delay");
        require(actions.idles > 0, "Defensive idle actions are scheduled");
        failsafe.update(new Threat(ThreatLevel.CRITICAL, ENTITY, null), 120, 6000, actions);
        require(failsafe.locked() && !failsafe.allowsCombat(100000), "Critical threat locks macro");
        failsafe.update(Threat.none(), 122, 6149, actions);
        require(actions.commands == 0, "Command waits 150 milliseconds");
        failsafe.update(Threat.none(), 123, 6150, actions);
        require(actions.commands == 1 && actions.disconnects == 0, "Exactly one lobby or hub command");
        failsafe.update(Threat.none(), 142, 7100, actions);
        require(actions.disconnects == 0, "Disconnect waits 20 ticks after command");
        failsafe.update(Threat.none(), 143, 7150, actions);
        failsafe.update(Threat.none(), 144, 7200, actions);
        require(actions.commands == 1 && actions.disconnects == 1 && failsafe.locked(), "Disconnect once; clearing threats cannot unlock abort");
        var disconnected = new SafetyActions();
        disconnected.connected = false;
        failsafe = new FailsafeController(new Random(1));
        failsafe.update(new Threat(ThreatLevel.CRITICAL, ENTITY, null), 0, 0, disconnected);
        failsafe.update(Threat.none(), 3, 150, disconnected);
        failsafe.update(Threat.none(), 23, 1150, disconnected);
        require(disconnected.commands == 0 && disconnected.disconnects == 0, "Do not act on an absent connection");
    }

    private static void verifyAim() {
        near(HumanAimEngine.sensitivityGcd(0.5), 0.15, 1e-6, "Vanilla GCD");
        near(HumanAimEngine.minimumJerk(0), 0, 0, "Minimum jerk starts at zero");
        near(HumanAimEngine.minimumJerk(0.5), 0.5, 0, "Minimum jerk midpoint");
        near(HumanAimEngine.minimumJerk(1), 1, 0, "Minimum jerk endpoint");
        var aim = new HumanAimEngine(new Random(2));
        float yaw = 0, pitch = 0;
        float maximum = 0;
        for (int ms = 0; ms <= 700; ms += 5) {
            var next = aim.aim(yaw, pitch, 90, 20, 0.5, ms);
            quantized(next.yaw() - yaw, 0.15, "Yaw uses whole GCD increments");
            quantized(next.pitch() - pitch, 0.15, "Pitch uses whole GCD increments");
            yaw = next.yaw();
            pitch = next.pitch();
            maximum = Math.max(maximum, yaw);
        }
        require(maximum >= 92.5 && maximum <= 97.5, "Three to eight percent overshoot");
        near(yaw, 90, 0.151, "Overshoot converges to target");
        near(pitch, 20, 0.151, "Pitch converges to target");
        var retargeted = aim.aim(yaw, pitch, 100, 20, 0.5, 705);
        near(retargeted.yaw(), yaw, 0.151, "Retargeting a completed trajectory starts smoothly");
        aim.reset();
        yaw = 179; pitch = 89.9f;
        for (int ms = 0; ms <= 500; ms += 5) {
            var next = aim.aim(yaw, pitch, -179, 110, 1, ms);
            require(Math.abs(HumanAimEngine.wrap(next.yaw() - yaw)) < 2 && next.pitch() <= 90 && next.pitch() >= -90,
                    "Shortest yaw arc and bounded pitch at sensitivity extreme");
            quantized(next.pitch() - pitch, HumanAimEngine.sensitivityGcd(1), "Pitch boundary keeps GCD");
            yaw = next.yaw(); pitch = next.pitch();
        }
        for (float largeYaw : new float[] {360.0f, 720.0f, 1800.0f, 7200.0f}) {
            HumanAimEngine largeAim = new HumanAimEngine(new Random(42));
            float gcd = HumanAimEngine.sensitivityGcd(0.01);
            float exactDelta = 5 * gcd;
            var next = largeAim.aim(largeYaw, 0, largeYaw + exactDelta, 0, 0.01, 1000);
            float actualDelta = (float) HumanAimEngine.wrap(next.yaw() - HumanAimEngine.wrap(largeYaw));
            double steps = actualDelta / (double) gcd;
            double err = Math.abs(steps - Math.rint(steps));
            require(err < 1e-4, "Large yaw " + largeYaw + " preserves GCD precision: err=" + err);
        }
    }

    private static void verifyInputs() {
        var inputs = new StochasticInputEngine(new Random(42));
        long[] reactions = new long[20000];
        for (int i = 0; i < reactions.length; i++) {
            reactions[i] = inputs.reactionDelayMs();
            require(reactions[i] >= 120, "Log-normal reaction has a 120 ms floor");
            long interval = inputs.clickIntervalMs(), hold = inputs.holdDurationMs();
            require(interval >= 80 && interval <= 134 && hold >= 45 && hold <= 110, "Weibull CPS envelope and hold limits");
        }
        java.util.Arrays.sort(reactions);
        require(reactions[reactions.length / 2] >= 188 && reactions[reactions.length / 2] <= 195, "Log-normal median matches specified parameters");
        inputs.reset();
        inputs.react(1000);
        require(!inputs.click(1100, true, false).press(), "Reaction gates click scheduling");
        require(inputs.click(2000, true, false).press(), "Ready engine dispatches press");
        require(inputs.releaseExpired(2020).held(), "Button survives across intermediate updates");
        require(inputs.releaseExpired(2111).release(), "Button release expires without another attack");
        inputs.reset();
        var initial = inputs.movement(0, true, false, true, false, true, false);
        for (int ms = 1; ms < 400; ms++) require(inputs.movement(ms, true, false, true, false, true, false).left() == initial.left(), "Strafe phase minimum 400ms");
        require(inputs.movement(901, true, false, true, false, true, false).left() != initial.left(), "Strafe phase maximum 900ms");
        inputs.onHit(1000);
        require(!inputs.movement(1049, true, false, false, false, true, false).forward(), "W-tap releases forward for 50ms");
        require(inputs.movement(1050, true, false, false, true, true, false).forward(), "Forward resumes exactly at 50ms");
        require(inputs.movement(1050, true, false, false, true, true, false).jump(), "Predictive obstruction requests grounded jump");
        require(!inputs.movement(1050, true, false, false, true, false, false).jump(), "No repeated jump request in mid-air");
    }

    private static void verifyCombat() {
        var actions = new CombatActions();
        var survival = new SurvivalController();
        var machine = new VoidgloomStateMachine(survival, new Random(3));
        Glyph glyph = new Glyph(ENTITY, GlyphStage.LANDED, new Position(10, 64, 0), 100L);
        Head near = new Head(ENTITY, HeadStage.PRESENT, new Position(0, 65.6, 5));
        Head far = new Head(SECOND, HeadStage.PRESENT, new Position(5, 65.6, 0));
        machine.update(view(0, Radiation.ACTIVE, Shield.ACTIVE, 1, List.of(glyph), List.of(far, near)), CONTEXT, actions);
        require(machine.state() == State.GLYPH_EVASION, "Glyph outranks all concurrent mechanics");
        machine.update(view(1, Radiation.PREPARING, Shield.ACTIVE, 1, List.of(), List.of(near)), CONTEXT, actions);
        require(machine.state() == State.RADIATION_DEFENSE && actions.retreat && !actions.jump, "Radiation windup retreats before heads and shield");
        machine.update(view(2, Radiation.ENDED, Shield.ACTIVE, 1, List.of(), List.of(far, near)), CONTEXT, actions);
        require(machine.state() == State.NUKEKUBI_GAZE && machine.selectedHead().equals(ENTITY) && actions.orbit,
                "Closest crosshair head first, with orbital movement");
        require(machine.gazeDuration() >= 12 && machine.gazeDuration() <= 16, "Gaze dwell sampled in specified range");
        machine.update(view(3, Radiation.ENDED, Shield.ACTIVE, 1, List.of(), List.of(far)), CONTEXT, actions);
        require(machine.selectedHead().equals(SECOND), "Despawned head immediately replaced");
        actions.available = EnumSet.of(Item.KATANA, Item.SUMMON);
        actions.used.clear();
        for (int tick = 4; tick < 85; tick++) {
            actions.currentTick = tick;
            machine.update(view(tick, Radiation.ENDED, Shield.ACTIVE, 1, List.of(), List.of()), CONTEXT, actions);
        }
        require(machine.state() == State.HITSHIELD_BURST && actions.used.getFirst() == Item.KATANA
                && actions.used.get(1) == Item.SUMMON, "Soulcry precedes summon deployment");
        require(actions.used.stream().filter(item -> item == Item.SUMMON).count() == 1, "Summons once per shield round");
        require(actions.used.stream().filter(item -> item == Item.KATANA).count() == 2, "Soulcry cooldown is 80 ticks");
        for (int i = 1; i < actions.attackTicks.size(); i++) require(actions.attackTicks.get(i) - actions.attackTicks.get(i - 1) >= 2, "Shield attacks have a two-tick minimum cycle");
        int uses = actions.used.size();
        machine.update(view(85, Radiation.ENDED, Shield.ACTIVE, 2, List.of(), List.of()), CONTEXT, actions);
        require(actions.used.size() == uses + 1 && actions.used.getLast() == Item.SUMMON, "Next shield round redeploys summons");
        machine.update(view(86, Radiation.ENDED, Shield.CLEARED, 2, List.of(), List.of()), CONTEXT, actions);
        require(machine.state() == State.DPS_ENGAGE, "Shield drop restores DPS");
        int attacks = actions.attackTicks.size();
        machine.update(view(86, Radiation.ENDED, Shield.CLEARED, 2, List.of(), List.of()), CONTEXT, actions);
        require(actions.attackTicks.size() == attacks, "Duplicate frames cannot repeat attacks");

        actions = new CombatActions();
        actions.available = EnumSet.of(Item.WITHER_CLOAK, Item.TELEPORT);
        machine = new VoidgloomStateMachine(new SurvivalController(), new Random(7));
        machine.update(view(81, Radiation.ACTIVE, Shield.ACTIVE, 1, List.of(glyph), List.of(near)), CONTEXT, actions);
        require(actions.used.getFirst() == Item.WITHER_CLOAK && actions.attacks == 0, "Imminent glyph uses Cloak before all combat");
        actions.clear = false;
        machine.update(view(82, Radiation.ACTIVE, Shield.ACTIVE, 1, List.of(glyph), List.of()), CONTEXT, actions);
        require(actions.paths > 0, "Obstructed glyph engages A* route callback");
        long cloakUses = actions.used.stream().filter(item -> item == Item.WITHER_CLOAK).count();
        Glyph elapsed = new Glyph(ENTITY, GlyphStage.WINDOW_ELAPSED, glyph.position(), glyph.deadline());
        machine.update(view(100, Radiation.ACTIVE, Shield.ACTIVE, 1, List.of(elapsed), List.of()), CONTEXT, actions);
        require(actions.used.stream().filter(item -> item == Item.WITHER_CLOAK).count() == cloakUses,
                "Veil remains active on the glyph explosion tick");
        var navigator = new YangGlyphNavigator();
        require(!navigator.emergency(glyph, ORIGIN, 80) && navigator.emergency(glyph, ORIGIN, 81), "Cloak deadline is strictly under 20 ticks");
        require(!navigator.emergency(glyph, YangGlyphNavigator.center(glyph), 99), "No emergency cloak at the beacon");
        actions = new CombatActions();
        machine = new VoidgloomStateMachine(new SurvivalController(), new Random(1));
        machine.update(view(0, Radiation.PREPARING, Shield.CLEARED, 1, List.of(), List.of()), CONTEXT, actions);
        machine.update(view(40, Radiation.ACTIVE, Shield.CLEARED, 1, List.of(), List.of()),
                new Context(ORIGIN, EYE, BOSS_POSITION, 0, 0, 1, true, 1), actions);
        require(actions.orbit && actions.jump && actions.direction == -1, "Active radiation counter-orbits and jumps on beam intersection");
    }

    private static Observation view(long tick, Radiation radiation, Shield shield, int round, List<Glyph> glyphs, List<Head> heads) {
        return new Observation(new FightTracker.View(FightTracker.Status.TRACKING, BOSS, tick, 100_000_000L, 200,
                shield, shield == Shield.ACTIVE ? 100 : 0, round, false, radiation, 1, false,
                false, false, true, true, glyphs, heads), Map.of(), false);
    }

    private static void verifySurvival() {
        var actions = new CombatActions();
        actions.available = EnumSet.allOf(Item.class);
        var survival = new SurvivalController();
        require(!survival.update(0, 1, false, false, actions), "Healthy idle needs no Wand");
        require(survival.update(0, 0.94, false, false, actions) && actions.used.getLast() == Item.WAND, "Low HP upkeep outside combat");
        require(!survival.update(119, 1, true, false, actions), "No early Wand recast");
        require(survival.update(120, 1, true, false, actions) && actions.used.getLast() == Item.WAND, "Wand recast exactly 120 ticks later");
        require(survival.update(121, 0.29, true, false, actions) && actions.used.getLast() == Item.END_STONE, "Critical HP damage reduction");
        require(survival.update(122, 0.29, true, false, actions) && actions.used.getLast() == Item.FLORID, "Florid burst follows emergency reduction");
        require(survival.update(123, 0.29, true, true, actions) && actions.used.getLast() == Item.WITHER_CLOAK, "Cloak has emergency priority");
        int uses = actions.used.size();
        survival.update(124, 1, true, true, actions);
        require(survival.cloakActive() && actions.used.size() == uses, "Do not toggle Veil off while danger persists");
        var missing = new CombatActions();
        survival = new SurvivalController();
        survival.update(0, 1, true, false, missing);
        missing.available = EnumSet.of(Item.WAND);
        require(survival.update(1, 1, true, false, missing), "Missing item cannot consume its cooldown");
    }

    private static void quantized(double delta, double gcd, String reason) { near(delta / gcd, Math.rint(delta / gcd), 2e-4, reason); }
    private static void near(double actual, double expected, double tolerance, String reason) { require(Math.abs(actual - expected) <= tolerance, reason + ": " + actual); }
    private static void require(boolean condition, String reason) { if (!condition) throw new AssertionError(reason); }

    private static final class SafetyActions implements FailsafeController.Actions {
        int halts, commands, disconnects, idles;
        double deflection;
        boolean connected = true;
        @Override public void halt() { halts++; }
        @Override public void clearInputs() { }
        @Override public void deflect(UUID entity, double degrees) { deflection = degrees; }
        @Override public void idle(FailsafeController.Idle behavior, long durationMs) {
            require(durationMs >= 150 && durationMs <= 400, "Idle duration envelope");
            if (behavior == FailsafeController.Idle.SNEAK) require(durationMs <= 250, "Sneak tap maximum duration");
            idles++;
        }
        @Override public void command(String command) { require(command.equals("lobby") || command.equals("hub"), "Valid abort command"); commands++; }
        @Override public boolean connected() { return connected; }
        @Override public void disconnect() { disconnects++; }
        @Override public void notifyUser(String message) { }
    }

    private static final class CombatActions implements VoidgloomStateMachine.Actions {
        EnumSet<Item> available = EnumSet.noneOf(Item.class);
        final List<Item> used = new ArrayList<>();
        final List<Integer> attackTicks = new ArrayList<>();
        boolean clear = true, retreat, orbit, jump;
        int paths, attacks, currentTick, direction;
        @Override public boolean use(Item item) { if (!available.contains(item)) return false; used.add(item); return true; }
        @Override public double aim(Position point) { return 0; }
        @Override public boolean clearSight(Position point) { return clear; }
        @Override public void move(boolean forward, boolean backward, boolean orbital, boolean leap) { retreat = backward; orbit = orbital; jump = leap; }
        @Override public void pathTo(Position point) { paths++; }
        @Override public void cancelPath() { }
        @Override public void attack(boolean shield) { attacks++; attackTicks.add(currentTick); }
        @Override public void orbitDirection(int value) { direction = value; }
    }
}
