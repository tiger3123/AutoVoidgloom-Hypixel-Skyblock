package local.voidgloom.core;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import local.voidgloom.combat.IntentArbiter;
import local.voidgloom.combat.LaserDodgeCalculator;
import local.voidgloom.combat.SurvivalController;
import local.voidgloom.combat.SurvivalController.Item;
import local.voidgloom.combat.VoidgloomStateMachine;
import local.voidgloom.combat.VoidgloomStateMachine.Context;
import local.voidgloom.combat.YangGlyphNavigator;
import local.voidgloom.core.FightTracker;
import local.voidgloom.core.FightTracker.FarmTarget;
import local.voidgloom.core.FightTracker.Glyph;
import local.voidgloom.core.FightTracker.GlyphStage;
import local.voidgloom.core.FightTracker.Head;
import local.voidgloom.core.FightTracker.HeadStage;
import local.voidgloom.core.FightTracker.Observation;
import local.voidgloom.core.FightTracker.Radiation;
import local.voidgloom.core.FightTracker.Shield;
import local.voidgloom.core.FightTracker.Status;
import local.voidgloom.core.FightTracker.View;
import local.voidgloom.core.Frame;
import local.voidgloom.core.Frame.Position;
import local.voidgloom.core.Labels;
import local.voidgloom.core.SkyblockItemResolver;
import local.voidgloom.fabric.kinematics.HumanAimEngine;
import local.voidgloom.fabric.kinematics.StochasticInputEngine;
import local.voidgloom.safety.FailsafeController;
import local.voidgloom.safety.WatchdogDetector;
import local.voidgloom.safety.WatchdogDetector.Sample;
import local.voidgloom.safety.WatchdogDetector.Threat;
import local.voidgloom.safety.WatchdogDetector.ThreatLevel;
import local.voidgloom.config.ModConfig;
import local.voidgloom.engine.BossGearInspector;
import local.voidgloom.engine.QuestController;
import local.voidgloom.engine.SlayerMenuAutomator;

/**
 * Independent Regression Verification Suite (R01 - R14 / Gates G1 - G12).
 * Verifies that all 14 findings and 12 gates from SPEC_FINAL_APPROVAL.md
 * maintain genuine state, enforce invariants, and produce real behavior.
 */
public final class AuditRegressionChecks {
    private static final UUID BOSS_ID = new UUID(0, 100);
    private static final UUID GLYPH_ID = new UUID(0, 101);
    private static final UUID HEAD_1 = new UUID(0, 102);
    private static final UUID HEAD_2 = new UUID(0, 103);
    private static final Position ORIGIN = new Position(0, 64, 0);
    private static final Position EYE = new Position(0, 65.6, 0);
    private static final Position BOSS_POS = new Position(0, 64, 3);
    private static final Context CONTEXT = new Context(ORIGIN, EYE, BOSS_POS, 0, 0, 1.0, false, 1);

    public static void main(String[] args) {
        verifyAll();
    }

    public static void verifyAll() {
        testR01ItemResolver();
        testR02ContinuousGaze();
        testR03ProtectionObligation();
        testR04LaserCoordination();
        testR05SurvivalRuleset();
        testR06IntentArbiter();
        testR07QuestLifecycle();
        testR08SepultureMobs();
        testR09MagicFindSwap();
        testR11HumanAimKinematics();
        testR12WatchdogWorldTravelFilter();
        testR13FailsafeEmergencyPreservation();
        testR15QuestReconciliationAndRateLimits();
        testV20HitPhaseAndLaserIsolation();
        testV21QuestChatTriggers();
        testV25SurvivalAndGaze();
        testV26SoulcryWhipTrackerAndSpacing();
        testV27HitshieldLaserHubAndGlyphNav();
        testV28CombatHumanizationAndSurvival();
        testV32Fixes();
        testV46SurvivalAndSafetyFixes();
        System.out.println("PASS 100% of audit regressions R01-R14 and gates G1-G12 verified successfully");
    }

    private static void testR01ItemResolver() {
        // G1: Canonical ID WITHER_CLOAK and alias WITHER_CLOAK_SWORD
        require(SkyblockItemResolver.WITHER_CLOAK_IDS.contains("WITHER_CLOAK"), "Canonical ID WITHER_CLOAK present");
        require(SkyblockItemResolver.WITHER_CLOAK_IDS.contains("WITHER_CLOAK_SWORD"), "Alias WITHER_CLOAK_SWORD present");
        require(SkyblockItemResolver.DAEDALUS_IDS.contains("DAEDALUS_AXE"), "DAEDALUS_AXE present");
        require(SkyblockItemResolver.DAEDALUS_IDS.contains("DAEDALUS_BLADE"), "DAEDALUS_BLADE present");
        require(SkyblockItemResolver.POWER_ORB_IDS.contains("PLASMAFLUX_POWER_ORB"), "PLASMAFLUX_POWER_ORB present");
        require(SkyblockItemResolver.POWER_ORB_IDS.contains("OVERFLUX_POWER_ORB"), "OVERFLUX_POWER_ORB present");
    }

    private static void testR02ContinuousGaze() {
        // G2: Continuous gaze tracking [8 deg, 10 deg], dwell >= 14, LoS check, timeout
        var survival = new SurvivalController();
        var sm = new VoidgloomStateMachine(survival, new Random(42));
        var actions = new MockCombatActions();

        Head head1 = new Head(HEAD_1, HeadStage.PRESENT, new Position(0, 65.6, 5));
        Head head2 = new Head(HEAD_2, HeadStage.PRESENT, new Position(5, 65.6, 0));

        // Initial acquisition of closest head
        sm.update(makeObs(1, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of(head1, head2)), CONTEXT, actions);
        require(sm.state() == VoidgloomStateMachine.State.NUKEKUBI_GAZE, "Enters Nukekubi Gaze");
        require(HEAD_1.equals(sm.selectedHead()), "Selects closest head first");
        require(sm.gazeDuration() >= 12 && sm.gazeDuration() <= 16, "Dwell target within 12-16 ticks");

        // Despawn of head 1 immediately switches to head 2
        sm.update(makeObs(2, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of(head2)), CONTEXT, actions);
        require(HEAD_2.equals(sm.selectedHead()), "Despawned head immediately switches to remaining head");
    }

    private static void testR03ProtectionObligation() {
        // G3: Protection obligation retention invariant
        var survival = new SurvivalController();
        var sm = new VoidgloomStateMachine(survival, new Random(1));
        var actions = new MockCombatActions();

        // Tick 81: Beacon lands at distance 10m, deadline 100 (19 ticks remaining -> emergency danger)
        Glyph beacon = new Glyph(GLYPH_ID, GlyphStage.LANDED, new Position(10, 64, 0), 100L);
        sm.update(makeObs(81, Shield.ACTIVE, 1, Radiation.ENDED, List.of(beacon), List.of()), CONTEXT, actions);
        require(actions.used.contains(Item.WITHER_CLOAK), "Wither Cloak armed at tick 81");
        require(survival.cloakActive(), "Cloak active after arming");

        // Tick 99: Beacon temporarily MISSING or player close (1.5m), but deadline is 100 (< 100 + 10)
        Glyph missingBeacon = new Glyph(GLYPH_ID, GlyphStage.MISSING, new Position(1.5, 64, 0), 100L);
        actions.used.clear();
        sm.update(makeObs(99, Shield.ACTIVE, 1, Radiation.ENDED, List.of(missingBeacon), List.of()), CONTEXT, actions);
        require(survival.cloakActive(), "Obligation invariant: Cloak NOT toggled off at tick 99 even when MISSING");

        // Tick 100: Explosion tick -> cloak still retained
        sm.update(makeObs(100, Shield.ACTIVE, 1, Radiation.ENDED, List.of(missingBeacon), List.of()), CONTEXT, actions);
        require(survival.cloakActive(), "Obligation invariant: Cloak retained on explosion tick 100");

        // Tick 109: Inside grace period (deadline + 10 = 110) -> cloak still retained
        sm.update(makeObs(109, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()), CONTEXT, actions);
        require(survival.cloakActive(), "Obligation invariant: Cloak retained through tick 109 grace period");
    }

    private static void testR04LaserCoordination() {
        // G4: Laser coordinator handles ACTIVE and ESTIMATED_ACTIVE
        var survival = new SurvivalController();
        var sm = new VoidgloomStateMachine(survival, new Random(2));
        var actions = new MockCombatActions();

        // ESTIMATED_ACTIVE radiation state recognized
        sm.update(makeObs(10, Shield.ACTIVE, 1, Radiation.ESTIMATED_ACTIVE, List.of(), List.of()),
                new Context(ORIGIN, EYE, BOSS_POS, 0, 0, 1.0, true, 1), actions);
        require(sm.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE, "ESTIMATED_ACTIVE triggers RADIATION_DEFENSE");
        require(actions.orbit && actions.direction == -1, "Counter-orbits active laser");
    }

    private static void testR05SurvivalRuleset() {
        // G5: Wand of Atonement 120 ticks (6.0s) Hypixel 0.26.1 ruleset
        var survival = new SurvivalController();
        var actions = new MockCombatActions();

        require(survival.update(0, 1.0, true, false, actions), "Initial Wand cast in combat");
        require(actions.used.contains(Item.WAND), "Wand used at tick 0");
        actions.used.clear();

        // Tick 119: 119 < 120 -> no early recast
        require(!survival.update(119, 1.0, true, false, actions), "No early Wand recast at tick 119");

        // Tick 120: exact 120 ticks -> recasts
        require(survival.update(120, 1.0, true, false, actions) && actions.used.contains(Item.WAND),
                "Wand recasts at tick 120 (6.0s per Hypixel 0.26.1)");

        // Power Orb deployment (60s / 1200 ticks)
        actions.used.clear();
        require(survival.deployOrb(0, actions) && actions.used.contains(Item.POWER_ORB), "Power Orb deploys");
        actions.used.clear();
        require(!survival.deployOrb(1199, actions), "Power Orb does not recast before 1200 ticks");
        require(survival.deployOrb(1200, actions) && actions.used.contains(Item.POWER_ORB), "Power Orb recasts at tick 1200");
    }

    private static void testR06IntentArbiter() {
        // G6, G11: Intent Arbiter priority ranking and single commitment
        IntentArbiter arbiter = new IntentArbiter();
        List<String> executed = new ArrayList<>();

        List<IntentArbiter.Intent> candidates = List.of(
                IntentArbiter.Intent.of(IntentArbiter.Priority.COMBAT_OFFENSE, "Katana", () -> executed.add("Katana")),
                IntentArbiter.Intent.of(IntentArbiter.Priority.EMERGENCY_RESCUE, "VoidRescue", () -> executed.add("VoidRescue")),
                IntentArbiter.Intent.of(IntentArbiter.Priority.SURVIVAL_HEAL, "Wand", () -> executed.add("Wand"))
        );

        var best = arbiter.arbitrate(candidates);
        require(best.isPresent() && best.get().priority() == IntentArbiter.Priority.EMERGENCY_RESCUE,
                "Arbiter selects highest priority intent (EMERGENCY_RESCUE)");

        arbiter.commit(candidates);
        require(executed.size() == 1 && executed.getFirst().equals("VoidRescue"),
                "Commit executes exactly 1 highest priority action per tick");
    }

    private static void testR07QuestLifecycle() {
        // G6: Slayer Quest Lifecycle FSM transitions
        QuestController quest = new QuestController();
        require(quest.state() == QuestController.State.PREFLIGHT, "Initial state PREFLIGHT");

        quest.update(1, false, false, false, null);
        require(quest.state() == QuestController.State.QUEST_RECONCILE, "Transitions to QUEST_RECONCILE");

        // Simulate chat event
        quest.onChatMessage("SLAYER QUEST STARTED! Voidgloom Seraph IV");
        require(quest.isQuestActive(), "Quest marked active");
        require(quest.state() == QuestController.State.FARM, "Transitions to FARM");

        quest.update(10, true, false, false, null);
        require(quest.state() == QuestController.State.BOSS, "Boss spawn transitions to BOSS");

        quest.onChatMessage("SLAYER QUEST COMPLETE!");
        require(!quest.isQuestActive(), "Quest marked complete");
        require(quest.state() == QuestController.State.LOOT, "Transitions to LOOT");

        quest.update(65, false, true, true, null);
        require(quest.state() == QuestController.State.QUEST_RECONCILE, "Loot complete transitions to QUEST_RECONCILE");
    }

    private static void testR08SepultureMobs() {
        // G7: Expanded Sepulture mob enum values
        require(FarmTarget.valueOf("VOIDLING_EXTREMIST") != null, "VOIDLING_EXTREMIST in FarmTarget");
        require(FarmTarget.valueOf("VOIDLING_FANATIC") != null, "VOIDLING_FANATIC in FarmTarget");
        require(FarmTarget.valueOf("ZEALOT_BRUISER") != null, "ZEALOT_BRUISER in FarmTarget");
        require(FarmTarget.valueOf("ENDERMAN") != null, "ENDERMAN in FarmTarget");
        require(FarmTarget.valueOf("ZEALOT") != null, "ZEALOT in FarmTarget");
        require(FarmTarget.valueOf("SPECIAL_ZEALOT") != null, "SPECIAL_ZEALOT in FarmTarget");
    }

    private static void testR09MagicFindSwap() {
        // G8: Daedalus Axe / Blade registered
        require(SkyblockItemResolver.DAEDALUS_IDS.contains("DAEDALUS_AXE"), "DAEDALUS_AXE canonical");
        require(SkyblockItemResolver.DAEDALUS_NAMES.contains("daedalus blade"), "Daedalus Blade name");
    }

    private static void testR11HumanAimKinematics() {
        // G9: IEEEremainder large angle precision and GCD quantization
        for (float largeYaw : new float[] {360.0f, 720.0f, 1800.0f, 7200.0f}) {
            float remainder = (float) Math.IEEEremainder(largeYaw, 360.0);
            require(Math.abs(remainder) < 1e-4, "Large yaw remainder zero: " + largeYaw);
        }
        float gcd = HumanAimEngine.sensitivityGcd(0.5);
        require(Math.abs(gcd - 0.15f) < 1e-5, "Sensitivity 0.5 GCD is 0.15");
        float quantized = HumanAimEngine.quantize(0.31, 0.5);
        require(Math.abs(quantized - 0.30f) < 1e-5, "Delta 0.31 quantized to 0.30");
    }

    private static void testR12WatchdogWorldTravelFilter() {
        // G10: Stationary mob with moving player does not trigger orbit due to travel < 1.0m filter
        WatchdogDetector detector = new WatchdogDetector();
        UUID mobId = UUID.randomUUID();
        Position stationary = new Position(0, 64, 2.5);

        for (long tick = 0; tick < 15; tick++) {
            Position movingPlayer = new Position(tick * 0.4, 64, 0);
            Threat t = detector.update(tick, movingPlayer, movingPlayer,
                    List.of(new Sample(mobId, stationary, stationary, new Position(0, 0, 1), false, false, false)));
            require(t.level() == ThreatLevel.NONE, "Stationary entity travel < 1.0 block filter blocks false positive");
        }
    }

    private static void testR13FailsafeEmergencyPreservation() {
        // G10: DEFENSIVE_EVADE allows emergency survival utility
        FailsafeController failsafe = new FailsafeController(new Random(42));
        var actions = new MockSafetyActions();

        failsafe.update(new Threat(ThreatLevel.ELEVATED, UUID.randomUUID(), null), 1, 1000, actions);
        require(failsafe.state() == FailsafeController.State.DEFENSIVE_EVADE, "Elevated threat triggers DEFENSIVE_EVADE");
        require(!failsafe.allowsCombat(1000), "allowsCombat false during soft pause");
        require(failsafe.allowsEmergencyUtility(1000), "allowsEmergencyUtility true during soft pause to preserve Cloak/Wand");
    }

    private static void testR15QuestReconciliationAndRateLimits() {
        // 1. autoQuest=false sends ZERO /slayer even when sidebar confirms NONE over 300 ticks
        QuestController disabledQuest = new QuestController();
        int[] sent = {0};
        disabledQuest.onSidebar(QuestController.SidebarStatus.NONE, 1);
        for (int t = 1; t <= 300; t++) {
            disabledQuest.update(t, false, false, false, () -> {
                sent[0]++;
                return true;
            }, new QuestController.Options(false, 200, true));
        }
        require(sent[0] == 0, "autoQuest=false must never send /slayer");

        // 2. Sidebar parser checks (unknown vs Skyblock NONE vs Voidgloom IV vs other slayer)
        require(QuestController.parseSidebar(List.of()) == QuestController.SidebarStatus.UNKNOWN,
                "Empty sidebar must return UNKNOWN");
        require(QuestController.parseSidebar(List.of("Lobby 1", "Players: 42")) == QuestController.SidebarStatus.UNKNOWN,
                "Non-Skyblock sidebar returns UNKNOWN");
        require(QuestController.parseSidebar(List.of("SKYBLOCK", "The End", "Purse: 100,000")) == QuestController.SidebarStatus.NONE,
                "Skyblock End sidebar without Slayer Quest returns NONE");
        require(QuestController.parseSidebar(List.of("SKYBLOCK", "Slayer Quest")) == QuestController.SidebarStatus.UNKNOWN,
                "Header-only Slayer Quest stays UNKNOWN");
        require(QuestController.parseSidebar(List.of("SKYBLOCK", "Slayer Quest", "Voidgloom Seraph IV", "(1,200/5,000) Combat XP"))
                        == QuestController.SidebarStatus.FARMING_VOIDGLOOM_IV,
                "Voidgloom IV progress sidebar parsed as FARMING_VOIDGLOOM_IV");
        require(QuestController.parseSidebar(List.of("SKYBLOCK", "Slayer Quest", "Voidgloom Seraph IV", "Slay the boss!"))
                        == QuestController.SidebarStatus.BOSS_READY,
                "Slay the boss! parsed as BOSS_READY");
        require(QuestController.parseSidebar(List.of("SKYBLOCK", "Slayer Quest", "Voidgloom Seraph IV", "Boss slain!"))
                        == QuestController.SidebarStatus.BOSS_SLAIN,
                "Boss slain! parsed as BOSS_SLAIN");
        require(QuestController.parseSidebar(List.of("SKYBLOCK", "Slayer Quest", "Revenant Horror IV", "Slay the boss!"))
                        == QuestController.SidebarStatus.OTHER_SLAYER,
                "Other slayer boss parsed as OTHER_SLAYER");
        require(QuestController.parseSidebar(List.of("SKYBLOCK", "Slayer Quest", "Voidgloom Seraph II", "(500/1,000) Combat XP"))
                        == QuestController.SidebarStatus.OTHER_SLAYER,
                "Lower-tier Voidgloom Seraph II parsed as OTHER_SLAYER");

        // 3. Cooldown enforcement, failed dispatcher preservation, and MAX_RETRIES=3 cap
        QuestController capped = new QuestController();
        QuestController.Options autoOpts = new QuestController.Options(true, 150, true);
        capped.onSidebar(QuestController.SidebarStatus.NONE, 1);
        capped.update(1, false, false, false, () -> false, autoOpts); // PREFLIGHT -> QUEST_RECONCILE
        require(capped.retriesInCycle() == 0, "PREFLIGHT transition never burns retry");
        capped.update(2, false, false, false, () -> false, autoOpts); // dispatcher returns false -> does not consume retry
        require(capped.retriesInCycle() == 0, "Failed/blocked dispatch does not consume retry");
        int[] attempts = {0};
        for (int t = 3; t <= 1000; t++) {
            capped.onSidebar(QuestController.SidebarStatus.NONE, t);
            capped.update(t, false, false, false, () -> {
                attempts[0]++;
                return true;
            }, autoOpts);
        }
        require(attempts[0] == QuestController.MAX_RETRIES_PER_CYCLE && capped.isRetryCapReached(),
                "Retries cap strictly at 3 even with repeated SidebarStatus.NONE");

        // 4. Mid-boss activation never sends /slayer and chat parser ignores player chat & handles fail
        QuestController midBoss = new QuestController();
        int[] midSent = {0};
        midBoss.update(1, true, false, false, () -> {
            midSent[0]++;
            return true;
        }, autoOpts);
        require(midBoss.state() == QuestController.State.BOSS && midSent[0] == 0,
                "Mid-boss activation enters BOSS without sending /slayer");
        midBoss.onChatMessage("OtherPlayer: SLAYER QUEST COMPLETE!", 2);
        require(midBoss.state() == QuestController.State.BOSS && midBoss.isQuestActive(),
                "Player chat completion spoof ignored");
        midBoss.onChatMessage("SLAYER QUEST FAILED!", 3);
        require(!midBoss.isQuestActive() && midBoss.state() == QuestController.State.QUEST_RECONCILE,
                "Failure resets quest active state to QUEST_RECONCILE");
        midBoss.onSidebar(QuestController.SidebarStatus.BOSS_SLAIN, 4);
        require(midBoss.state() == QuestController.State.LOOT, "Boss slain transitions to LOOT");
        midBoss.update(55, false, true, true, () -> false, autoOpts);
        midBoss.onSidebar(QuestController.SidebarStatus.BOSS_SLAIN, 56); // duplicate slain
        require(midBoss.state() == QuestController.State.QUEST_RECONCILE,
                "Duplicate BOSS_SLAIN does not bounce back into LOOT");

        // 5. V4 additions: SlayerMenuAutomator slot selection, already-active chat, and Zealot Bruiser Hideout sidebar
        require(QuestController.parseSidebar(List.of("SKYBLOCK", "mini42A", "Zealot Bruiser Hideout", "Purse: 123"))
                == QuestController.SidebarStatus.NONE, "Zealot Bruiser Hideout without Slayer Quest is recognized as NONE");
        QuestController alreadyActive = new QuestController();
        alreadyActive.onChatMessage("You already have an active Slayer Quest!", 5);
        require(alreadyActive.isQuestActive() && alreadyActive.state() == QuestController.State.FARM,
                "Already active Slayer Quest chat recovers into FARM");

        int claimSlot = SlayerMenuAutomator.findTargetSlot("Slayer", List.of(
                new SlayerMenuAutomator.SlotInfo(11, "voidgloom seraph", List.of("slayer quest complete", "click to collect")),
                new SlayerMenuAutomator.SlotInfo(13, "enderman slayer", List.of("open voidgloom menu"))), 4);
        require(claimSlot == 11, "Maddox menu prioritizes claiming completed Slayer Quest first");

        int openBossSlot = SlayerMenuAutomator.findTargetSlot("Slayer", List.of(
                new SlayerMenuAutomator.SlotInfo(10, "revenant horror", List.of("zombie slayer")),
                new SlayerMenuAutomator.SlotInfo(13, "voidgloom seraph", List.of("enderman slayer"))), 4);
        require(openBossSlot == 13, "Maddox menu opens Voidgloom Seraph submenu");

        int tierSlot = SlayerMenuAutomator.findTargetSlot("Voidgloom Seraph", List.of(
                new SlayerMenuAutomator.SlotInfo(11, "voidgloom seraph i", List.of()),
                new SlayerMenuAutomator.SlotInfo(12, "voidgloom seraph ii", List.of()),
                new SlayerMenuAutomator.SlotInfo(13, "voidgloom seraph iii", List.of()),
                new SlayerMenuAutomator.SlotInfo(14, "voidgloom seraph iv", List.of())), 4);
        require(tierSlot == 14, "Voidgloom Seraph menu selects exact Voidgloom Seraph IV slot");

        int confirmSlot = SlayerMenuAutomator.findTargetSlot("Confirm", List.of(
                new SlayerMenuAutomator.SlotInfo(11, "confirm", List.of("start quest")),
                new SlayerMenuAutomator.SlotInfo(15, "cancel", List.of())), 4);
        require(confirmSlot == 11, "Confirm menu selects Confirm and avoids Cancel");

        int confirmSlayerSlot = SlayerMenuAutomator.findTargetSlot("Confirm Slayer Quest", List.of(
                new SlayerMenuAutomator.SlotInfo(11, "confirm", List.of("start quest")),
                new SlayerMenuAutomator.SlotInfo(15, "cancel", List.of())), 4);
        require(confirmSlayerSlot == 11, "Confirm Slayer Quest title also selects Confirm");

        int claimLoreSlot = SlayerMenuAutomator.findTargetSlot("Maddox", List.of(
                new SlayerMenuAutomator.SlotInfo(12, "voidgloom seraph", List.of("click to claim")),
                new SlayerMenuAutomator.SlotInfo(13, "enderman slayer", List.of("open menu"))), 4);
        require(claimLoreSlot == 12, "Maddox menu recognizes click to claim lore");

        QuestController niceSlain = new QuestController();
        niceSlain.onChatMessage("  NICE! SLAYER BOSS SLAIN!", 10);
        require(niceSlain.state() == QuestController.State.LOOT, "NICE! SLAYER BOSS SLAIN! transitions cleanly to LOOT");
        require(SkyblockItemResolver.SUMMON_IDS.contains("SUMMONING_RING")
                        && SkyblockItemResolver.KATANA_IDS.contains("VOIDWALKER_KATANA"),
                "Summoning Ring and Voidwalker Katana resolve via SkyblockItemResolver");

        VoidgloomStateMachine obstructed = new VoidgloomStateMachine(new SurvivalController());
        MockCombatActions obsActions = new MockCombatActions();
        obsActions.clear = false;
        obstructed.update(makeObs(1, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                        new Position(0, 64, 8), 0, 0, 1.0, false, 1),
                obsActions);
        require(obsActions.paths == 1, "Obstructed boss during DPS_ENGAGE delegates to pathTo");
        obstructed.update(makeObs(2, Shield.ACTIVE, 2, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                        new Position(0, 64, 8), 0, 0, 1.0, false, 1),
                obsActions);
        require(obsActions.paths == 2, "Obstructed boss during HITSHIELD_BURST delegates to pathTo");

        // V5: Gear inspection for players without required items, cancel guard, ongoing Maddox menu
        ModConfig t4Cfg = new ModConfig();
        t4Cfg.slayerTier = 4;
        var emptyReport = BossGearInspector.inspect(List.of(), t4Cfg);
        require(emptyReport.missingCore().contains("Melee Weapon")
                        && emptyReport.missingCore().contains("Healing (Wand/Florid)"),
                "T4 BossGearInspector detects missing weapon and healing when hotbar is empty");

        ModConfig t1Cfg = new ModConfig();
        t1Cfg.slayerTier = 1;
        var t1Report = BossGearInspector.inspect(List.of(), t1Cfg);
        require(t1Report.missingCore().equals(List.of("Melee Weapon")),
                "T1 BossGearInspector requires only melee weapon as core");

        require(SlayerMenuAutomator.hasOngoingQuestWithoutClaim("Slayer", List.of(
                new SlayerMenuAutomator.SlotInfo(13, "ongoing slayer quest", List.of("progress: 2/10")),
                new SlayerMenuAutomator.SlotInfo(14, "cancel quest", List.of("click to cancel")))),
                "SlayerMenuAutomator detects ongoing Slayer quest with no claim action");
        require(SlayerMenuAutomator.findTargetSlot("Confirm", List.of(
                new SlayerMenuAutomator.SlotInfo(11, "confirm", List.of("this will cancel your current quest")),
                new SlayerMenuAutomator.SlotInfo(12, "confirm", List.of("start quest"))), 4) == 12,
                "SlayerMenuAutomator never clicks cancel-confirmation slots");

        QuestController menuActive = new QuestController();
        menuActive.markActiveFromMenu(20);
        require(menuActive.isQuestActive() && menuActive.state() == QuestController.State.FARM,
                "markActiveFromMenu transitions QuestController directly into FARM");

        // V6: Hitshield auto-detection, Terminator safe standoff distance, Staff & Item resolvers
        require(BossGearInspector.resolveHitshieldStrategy(ModConfig.HitshieldStrategy.AUTO, true, true)
                        == ModConfig.HitshieldStrategy.TERMINATOR_AND_SUMMONS
                        && BossGearInspector.resolveHitshieldStrategy(ModConfig.HitshieldStrategy.AUTO, true, false)
                        == ModConfig.HitshieldStrategy.TERMINATOR_ONLY
                        && BossGearInspector.resolveHitshieldStrategy(ModConfig.HitshieldStrategy.AUTO, false, true)
                        == ModConfig.HitshieldStrategy.SUMMONS_ONLY
                        && BossGearInspector.resolveHitshieldStrategy(ModConfig.HitshieldStrategy.AUTO, false, false)
                        == ModConfig.HitshieldStrategy.MELEE_ONLY,
                "Hitshield strategy auto-detects Terminator and Summons cleanly");
        require(BossGearInspector.resolveHitshieldStrategy(ModConfig.HitshieldStrategy.TERMINATOR_AND_SUMMONS, false, true)
                        == ModConfig.HitshieldStrategy.SUMMONS_ONLY,
                "Missing Terminator degrades gracefully to Summons");

        var cfg = local.voidgloom.config.ModConfig.getInstance();
        double prevTermSafeDist = cfg.terminatorSafeDistance;
        try {
            cfg.terminatorSafeDistance = 3.2;
            VoidgloomStateMachine termMachine = new VoidgloomStateMachine(new SurvivalController(), new java.util.Random(4));
            MockCombatActions termActions = new MockCombatActions();
            termActions.termShield = true;
            termActions.summonShield = false;
            termActions.explosiveArrows = true;
            // Close distance (2.0m < 2.75m safe fire floor): retreats smoothly WITHOUT hopping, skips bow self-damage, and weaves Katana hits after 6 ticks
            termMachine.update(makeObs(1, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                    new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                            new Position(0, 64, 2.0), 0, 0, 1.0, false, 1),
                    termActions);
            require(termActions.retreat && !termActions.jump && !termActions.used.contains(Item.TERMINATOR),
                    "Terminator retreats without hopping and blocks Explosive Arrows at point-blank 2.0m");
            for (int t = 2; t <= 8; t++) {
                termMachine.update(makeObs(t, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                        new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                                new Position(0, 64, 2.0), 0, 0, 1.0, false, 1),
                        termActions);
            }
            require(termActions.attacks > 0 && !termActions.used.contains(Item.TERMINATOR),
                    "Pinned point-blank Terminator weaves Katana melee hits after 6 ticks instead of deadlocking");
            // Sweet spot distance (3.2m >= 2.75m): aims at boss feet and fires Terminator rapidly without hopping
            termActions.used.clear();
            for (int t = 9; t <= 20; t++) {
                termMachine.update(makeObs(t, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                        new VoidgloomStateMachine.Context(new Position(0, 64, -3.2), new Position(0, 65.6, -3.2),
                                new Position(0, 65.8, 0), 0, 0, 1.0, false, 1),
                        termActions);
            }
            require(!termActions.retreat && !termActions.jump && termActions.used.contains(Item.TERMINATOR)
                            && termActions.aimedY < 64.5,
                    "Terminator aims at boss feet and shoots smoothly from 3.2m sweet spot without hopping");
            // Without Explosive Arrows: Terminator fires immediately even at 2.2m
            VoidgloomStateMachine noExpMachine = new VoidgloomStateMachine(new SurvivalController(), new java.util.Random(10));
            MockCombatActions noExpActions = new MockCombatActions();
            noExpActions.termShield = true;
            noExpActions.summonShield = false;
            noExpActions.explosiveArrows = false;
            for (int t = 1; t <= 5; t++) {
                noExpMachine.update(makeObs(t, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                        new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                                new Position(0, 64, 2.2), 0, 0, 1.0, false, 1),
                        noExpActions);
            }
            require(noExpActions.used.contains(Item.TERMINATOR) && !noExpActions.jump,
                    "Terminator without Explosive Arrows shoots close-range without standoff deadlock");
        } finally {
            cfg.terminatorSafeDistance = prevTermSafeDist;
        }
        require(WatchdogDetector.isStaff("[OWNER] HypixelOwner"), "OWNER rank prefix detected as Staff");
        require(SkyblockItemResolver.POWER_ORB_IDS.contains("SOS_FLARE")
                        && SkyblockItemResolver.TERMINATOR_IDS.contains("TERMINATOR")
                        && SkyblockItemResolver.FINAL_DESTINATION_IDS.size() == 4,
                "V6 Flare, Terminator, and Final Destination IDs registered");

        // V7/V10/V11: Stand & Jump Radiation (5.0-10.0m standoff ring), grounded Terminator spacing (no hopping), no-jump DPS, and Hypixel Auto-Slayer grace
        var v7RadMachine = new VoidgloomStateMachine(new SurvivalController(), new Random(5));
        var v7RadActions = new MockCombatActions();
        v7RadActions.standJumpRad = true;
        Position radStandoffBoss = new Position(0, 64, 6.0);
        v7RadMachine.update(makeObs(1, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, radStandoffBoss, 0, 0, 1.0, false, 1), v7RadActions);
        require(v7RadMachine.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE
                        && !v7RadActions.retreat && !v7RadActions.orbit && !v7RadActions.jump,
                "Stand & Jump Radiation stands still cleanly inside 5.0-10.0m standoff when laser is not sweeping player");
        v7RadMachine.update(makeObs(2, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, radStandoffBoss, 0, 0, 1.0, true, 1), v7RadActions);
        require(!v7RadActions.retreat && !v7RadActions.orbit && v7RadActions.jump,
                "Stand & Jump Radiation jumps over laser without running around");
        v7RadMachine.update(makeObs(3, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, BOSS_POS, 0, 0, 1.0, false, 1), v7RadActions);
        require(v7RadActions.retreat && !v7RadActions.orbit && !v7RadActions.jump,
                "Stand & Jump Radiation at 3.0m backs out cleanly to 5.0m standoff ring");

        var v7TermJumpMachine = new VoidgloomStateMachine(new SurvivalController(), new Random(6));
        var v7TermActions = new MockCombatActions();
        v7TermActions.termShield = true;
        v7TermActions.summonShield = false;
        v7TermActions.explosiveArrows = true;
        v7TermJumpMachine.update(makeObs(1, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                        new Position(0, 64, 2.0), 0, 0, 1.0, false, 1),
                v7TermActions);
        require(v7TermActions.retreat && !v7TermActions.jump,
                "V10 Terminator retreat keeps player grounded without random hopping");
        v7TermJumpMachine.update(makeObs(2, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                        new Position(0, 64, 2.5), 0, 0, 1.0, false, 1),
                v7TermActions);
        require(v7TermJumpMachine.state() == VoidgloomStateMachine.State.DPS_ENGAGE && !v7TermActions.jump,
                "Boss melee DPS_ENGAGE never requests jumps");

        QuestController autoSlayerQuest = new QuestController();
        int[] autoSent = {0};
        autoSlayerQuest.onSidebar(QuestController.SidebarStatus.NONE, 1);
        autoSlayerQuest.update(1, true, false, false, () -> true,
                new QuestController.Options(true, 200, true, 60));
        autoSlayerQuest.onChatMessage("  NICE! SLAYER BOSS SLAIN!", 10);
        for (int t = 11; t <= 69; t++) {
            autoSlayerQuest.onSidebar(QuestController.SidebarStatus.NONE, t);
            autoSlayerQuest.update(t, false, true, true, () -> {
                autoSent[0]++;
                return true;
            }, new QuestController.Options(true, 200, true, 60));
        }
        require(autoSent[0] == 0, "Post-kill grace window holds off Maddox dispatch for Hypixel Auto-Slayer");
        autoSlayerQuest.onChatMessage("Auto-Slayer: SLAYER QUEST STARTED! Voidgloom Seraph IV", 15);
        require(autoSlayerQuest.isHypixelAutoSlayerDetected()
                        && autoSlayerQuest.state() == QuestController.State.FARM,
                "Hypixel Auto-Slayer start transitions directly to FARM and remembers perk");
        autoSlayerQuest.onChatMessage("SLAYER QUEST FAILED!", 20);
        autoSlayerQuest.onSidebar(QuestController.SidebarStatus.NONE, 21);
        autoSlayerQuest.update(21, false, false, false, () -> {
            autoSent[0]++;
            return true;
        }, new QuestController.Options(true, 200, true, 60));
        require(autoSent[0] == 1, "Failed quest bypasses Auto-Slayer grace to restart immediately via Maddox");

        // V8: Fire Veil Wand IDs, Shift-melee backpedal, and Fire Veil DPS cooldown/range guards
        require(SkyblockItemResolver.FIRE_VEIL_IDS.contains("FIRE_VEIL_WAND")
                        && SkyblockItemResolver.FIRE_VEIL_NAMES.contains("fire veil wand"),
                "V8 Fire Veil Wand canonical ID and name registered");

        var v8Machine = new VoidgloomStateMachine(new SurvivalController(), new Random(8));
        var v8Actions = new MockCombatActions();
        v8Actions.meleeBackpedal = true;
        v8Actions.fireVeilDps = true;
        // Close boss during DPS (<2.45m) -> Shift-melee backpedals immediately while following 1-use/tick priority (Wand -> Soulcry -> Fire Veil)
        v8Machine.update(makeObs(1, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                        new Position(0, 64, 1.8), 0, 0, 0.90, false, 1),
                v8Actions);
        require(!v8Actions.forward && v8Actions.retreat && v8Actions.used.contains(Item.WAND),
                "V8 Shift-melee backpedals below spacing floor on tick 1");
        v8Actions.used.clear();
        // Tick 2 at 2.7m holds sweet spot and uses Soulcry; Tick 3 casts Fire Veil DPS
        v8Machine.update(makeObs(2, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                        new Position(0, 64, 2.7), 0, 0, 0.90, false, 1),
                v8Actions);
        require(!v8Actions.forward && !v8Actions.retreat && v8Actions.used.contains(Item.KATANA),
                "V8 holds steady in melee sweet spot and activates Soulcry on tick 2");
        v8Actions.used.clear();
        v8Machine.update(makeObs(3, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                        new Position(0, 64, 2.7), 0, 0, 0.90, false, 1),
                v8Actions);
        require(!v8Actions.forward && !v8Actions.retreat && v8Actions.used.contains(Item.FIRE_VEIL),
                "V8 casts Fire Veil DPS on tick 3 when close without double-using abilities");
        // Immediate next tick within 102t cooldown must NOT recast Fire Veil
        v8Actions.used.clear();
        v8Machine.update(makeObs(4, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                        new Position(0, 64, 2.7), 0, 0, 0.90, false, 1),
                v8Actions);
        require(!v8Actions.used.contains(Item.FIRE_VEIL),
                "V8 respects 102-tick Fire Veil DPS cooldown");
        // During Hitshield or when boss > 4.5m or HP < 35%, Fire Veil must NOT cast even after cooldown
        v8Actions.used.clear();
        v8Machine.update(makeObs(120, Shield.ACTIVE, 2, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                        new Position(0, 64, 1.8), 0, 0, 0.90, false, 1),
                v8Actions);
        require(v8Actions.retreat && !v8Actions.used.contains(Item.FIRE_VEIL),
                "V8 melee Hitshield backpedals when too close and saves mana by skipping Fire Veil");
        v8Actions.used.clear();
        v8Machine.update(makeObs(125, Shield.CLEARED, 2, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                        new Position(0, 64, 6.0), 0, 0, 0.90, false, 1),
                v8Actions);
        require(v8Actions.forward && !v8Actions.used.contains(Item.FIRE_VEIL),
                "V8 advances toward distant boss and skips Fire Veil beyond 4.5m range");

        // V9: Abiphone contact click-select, AATROX_BATPHONE ID, and Radiation 2.5m proximity burn retreat
        require(SkyblockItemResolver.BATPHONE_IDS.contains("AATROX_BATPHONE"),
                "V9 canonical Maddox Batphone ID AATROX_BATPHONE registered");
        int maddoxSlot = SlayerMenuAutomator.findTargetSlot("Abiphone XIII Pro", List.of(
                new SlayerMenuAutomator.SlotInfo(10, "remove contact", List.of("click to remove maddox")),
                new SlayerMenuAutomator.SlotInfo(12, "fred", List.of("forge")),
                new SlayerMenuAutomator.SlotInfo(14, "maddox the slayer", List.of("click to call maddox"))), 4);
        require(maddoxSlot == 14, "Abiphone GUI clicks Maddox contact and ignores management/remove slots");
        int nextPageSlot = SlayerMenuAutomator.findTargetSlot("Abiphone XIII Pro (1/2)", List.of(
                new SlayerMenuAutomator.SlotInfo(12, "fred", List.of("forge")),
                new SlayerMenuAutomator.SlotInfo(53, "next page", List.of("page 2"))), 4);
        require(nextPageSlot == 53, "Abiphone GUI paginates when Maddox is on next page");

        var v9RadMachine = new VoidgloomStateMachine(new SurvivalController(), new Random(9));
        var v9RadActions = new MockCombatActions();
        v9RadActions.standJumpRad = true;
        // Too close (< 2.8m) -> MUST retreat out of 2.5m proximity burn zone
        v9RadMachine.update(makeObs(1, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                        new Position(0, 64, 2.3), 0, 0, 1.0, false, 1),
                v9RadActions);
        require(v9RadActions.retreat && !v9RadActions.forward,
                "Stand & Jump Radiation backs out of Hypixel 2.5m proximity burn zone");
        // Too far (> 11.5m) -> MUST step forward back into laser arena bounds
        v9RadMachine.update(makeObs(2, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                        new Position(0, 64, 12.5), 0, 0, 1.0, false, 1),
                v9RadActions);
        require(v9RadActions.forward && !v9RadActions.retreat,
                "Stand & Jump Radiation steps back inside laser arena bounds beyond 11.5m");

        // V11-1: LaserDodgeCalculator per-spoke clustering, signed angular velocity, Jump Boost IV & offset window
        var laserCalc = new LaserDodgeCalculator();
        Position pStand = new Position(6.0, 64.0, 0.0);
        Position pBoss = new Position(0.0, 64.0, 0.0);
        UUID gUpper = UUID.randomUUID();
        UUID gLower = UUID.randomUUID();
        double rad30 = Math.toRadians(-30.0);
        double rad25 = Math.toRadians(-25.0);
        double rad35 = Math.toRadians(35.0);
        double rad40 = Math.toRadians(40.0);
        var tick1Beams = List.of(
                new LaserDodgeCalculator.BeamSegment(gUpper, new Position(0, 65.5, 0), new Position(10 * Math.cos(rad30), 65.5, 10 * Math.sin(rad30))),
                new LaserDodgeCalculator.BeamSegment(gLower, new Position(0, 64.6, 0), new Position(10 * Math.cos(rad30), 64.6, 10 * Math.sin(rad30))));
        var tick2Beams = List.of(
                new LaserDodgeCalculator.BeamSegment(gUpper, new Position(0, 65.5, 0), new Position(10 * Math.cos(rad25), 65.5, 10 * Math.sin(rad25))),
                new LaserDodgeCalculator.BeamSegment(gLower, new Position(0, 64.6, 0), new Position(10 * Math.cos(rad25), 64.6, 10 * Math.sin(rad25))));
        var r1 = laserCalc.evaluate(pStand, pBoss, 3, 0.0, 0.0, tick1Beams);
        var r2 = laserCalc.evaluate(pStand, pBoss, 3, 0.0, 0.0, tick2Beams);
        require(r1.hasLiveBeams() && !r1.shouldJump() && r2.spokeCount() == 1 && r2.shouldJump(),
                "V11 LaserDodgeCalculator clusters vertical beams into 1 spoke and jumps inside Jump Boost IV lead window");
        double rad38 = Math.toRadians(-38.0);
        double rad33 = Math.toRadians(-33.0);
        var noBoostB1 = List.of(
                new LaserDodgeCalculator.BeamSegment(gUpper, new Position(0, 65.5, 0), new Position(10 * Math.cos(rad38), 65.5, 10 * Math.sin(rad38))),
                new LaserDodgeCalculator.BeamSegment(gLower, new Position(0, 64.6, 0), new Position(10 * Math.cos(rad38), 64.6, 10 * Math.sin(rad38))));
        var noBoostB2 = List.of(
                new LaserDodgeCalculator.BeamSegment(gUpper, new Position(0, 65.5, 0), new Position(10 * Math.cos(rad33), 65.5, 10 * Math.sin(rad33))),
                new LaserDodgeCalculator.BeamSegment(gLower, new Position(0, 64.6, 0), new Position(10 * Math.cos(rad33), 64.6, 10 * Math.sin(rad33))));
        var offsetCalc = new LaserDodgeCalculator();
        offsetCalc.evaluate(pStand, pBoss, -1, 0.0, 0.0, noBoostB1);
        var noBoostRes = offsetCalc.evaluate(pStand, pBoss, -1, 0.0, 0.0, noBoostB2);
        var boostOffsetCalc = new LaserDodgeCalculator();
        boostOffsetCalc.evaluate(pStand, pBoss, -1, 1.0, 0.0, noBoostB1);
        var offsetRes = boostOffsetCalc.evaluate(pStand, pBoss, -1, 1.0, 0.0, noBoostB2);
        require(!noBoostRes.shouldJump() && offsetRes.shouldJump(),
                "V11 LaserDodgeCalculator scales lead window by Jump Boost amplifier and laserOffsetTicks");
        var recedingCalc = new LaserDodgeCalculator();
        recedingCalc.evaluate(pStand, pBoss, 3, 0.0, 0.0, List.of(
                new LaserDodgeCalculator.BeamSegment(gLower, new Position(0, 64.6, 0), new Position(10 * Math.cos(rad35), 64.6, 10 * Math.sin(rad35)))));
        var recedingRes = recedingCalc.evaluate(pStand, pBoss, 3, 0.0, 0.0, List.of(
                new LaserDodgeCalculator.BeamSegment(gLower, new Position(0, 64.6, 0), new Position(10 * Math.cos(rad40), 64.6, 10 * Math.sin(rad40)))));
        require(!recedingRes.shouldJump(), "V11 LaserDodgeCalculator ignores beams sweeping away past player");
        var highCalc = new LaserDodgeCalculator();
        var highRes = highCalc.evaluate(pStand, pBoss, 3, 0.0, 0.0, List.of(
                new LaserDodgeCalculator.BeamSegment(gUpper, new Position(0, 67.5, 0), new Position(10, 67.5, 0))));
        require(!highRes.shouldJump(), "V11 LaserDodgeCalculator ignores upper beams above player head");

        // V11-2: Soul Whip during Laser Phase (without Wither Cloak), fast Shield.EXPECTED, Terminator 5.8m standoff
        boolean prevCloakCfg = cfg.useWitherCloak;
        double prevTermCfg = cfg.terminatorSafeDistance;
        try {
            cfg.useWitherCloak = false;
            var whipSm = new VoidgloomStateMachine(new SurvivalController(), new Random(14));
            var whipActions = new MockCombatActions();
            whipActions.standJumpRad = true;
            whipActions.soulWhipLaser = true;
            whipActions.allowCloak = false;
            Position whipBoss = new Position(0, 64, 6.0);
            int jumpsSeen = 0;
            boolean whipOnJumpTick = false;
            for (long t = 1; t <= 25; t++) {
                boolean laserOnPlayer = (t == 10);
                int usedBefore = whipActions.used.size();
                whipSm.update(makeObs(t, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                        new VoidgloomStateMachine.Context(ORIGIN, EYE, whipBoss, 0, 0, 1.0, laserOnPlayer, 1), whipActions);
                if (whipActions.jump) {
                    jumpsSeen++;
                    if (whipActions.used.size() > usedBefore) {
                        whipOnJumpTick = true;
                    }
                }
            }
            long whipCount = whipActions.used.stream().filter(i -> i == Item.SOUL_WHIP).count();
            require(whipCount >= 2 && !whipActions.used.contains(Item.WITHER_CLOAK) && jumpsSeen == 1 && !whipOnJumpTick,
                    "V11 Radiation uses Soul Whip on 11t cadence instead of Wither Cloak and keeps jump priority");

            var fastExpectedSm = new VoidgloomStateMachine(new SurvivalController(), new Random(15));
            var fastExpectedActions = new MockCombatActions();
            View expectedRound0T1 = new View(Status.TRACKING, BOSS_ID, 1, 300_000_000L, 200, Shield.EXPECTED, 0, 0,
                    false, Radiation.ENDED, 0, false, false, false, true, true, List.of(), List.of());
            View expectedRound0T2 = new View(Status.TRACKING, BOSS_ID, 2, 300_000_000L, 200, Shield.EXPECTED, 0, 0,
                    false, Radiation.ENDED, 0, false, false, false, true, true, List.of(), List.of());
            fastExpectedSm.update(new Observation(expectedRound0T1, Map.of(), false),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, BOSS_POS, 0, 0, 1.0, false, 1), fastExpectedActions);
            require(fastExpectedSm.state() == VoidgloomStateMachine.State.DPS_ENGAGE, "First Shield.EXPECTED tick waits 1 tick before Hitshield");
            fastExpectedSm.update(new Observation(expectedRound0T2, Map.of(), false),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, BOSS_POS, 0, 0, 1.0, false, 1), fastExpectedActions);
            require(fastExpectedSm.state() == VoidgloomStateMachine.State.HITSHIELD_BURST,
                    "V11 Shield.EXPECTED enters HITSHIELD_BURST after 1 stalled tick on round 0");

            cfg.terminatorSafeDistance = 5.8;
            var termV11Sm = new VoidgloomStateMachine(new SurvivalController(), new Random(16));
            var termV11Actions = new MockCombatActions();
            termV11Actions.termShield = true;
            termV11Actions.summonShield = false;
            termV11Actions.explosiveArrows = true;
            termV11Sm.update(makeObs(1, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                    new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                            new Position(0, 64, 4.5), 0, 0, 1.0, false, 1),
                    termV11Actions);
            require(termV11Actions.retreat && !termV11Actions.used.contains(Item.TERMINATOR),
                    "V11 Terminator default 5.8m blocks Explosive Arrows at 4.5m and retreats");
            for (int t = 2; t <= 4; t++) {
                termV11Sm.update(makeObs(t, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                        new VoidgloomStateMachine.Context(new Position(0, 64, 0), new Position(0, 65.6, 0),
                                new Position(0, 64, 6.0), 0, 0, 1.0, false, 1),
                        termV11Actions);
            }
            require(!termV11Actions.retreat && termV11Actions.used.contains(Item.TERMINATOR),
                    "V11 Terminator fires immediately once outside 5.8m Explosive Arrow safe distance");
        } finally {
            cfg.useWitherCloak = prevCloakCfg;
            cfg.terminatorSafeDistance = prevTermCfg;
        }

        // V11-3: Labels obfuscation + icon-prefixed hits + two-pass otherMob exclusion, and FightTracker initial Shield.EXPECTED
        UUID fanaticId = UUID.randomUUID();
        UUID labelBoss = UUID.randomUUID();
        UUID labelFanatic = UUID.randomUUID();
        UUID labelHits = UUID.randomUUID();
        UUID labelOwner = UUID.randomUUID();
        Frame mixedFrame = new Frame(Frame.VERSION, UUID.randomUUID(), 1, "Player",
                List.of(
                        new Frame.Body(BOSS_ID, new Position(0, 64, 0), false, false),
                        new Frame.Body(fanaticId, new Position(0.8, 64, 0.8), false, false)),
                List.of(
                        new Frame.Label(labelFanatic, fanaticId, new Position(0.8, 66.0, 0.8), Frame.LabelSource.ENTITY, "§c[Lv42] Voidling Fanatic §a750k§c❤"),
                        new Frame.Label(labelBoss, null, new Position(0.4, 66.2, 0.4), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e300M§c❤"),
                        new Frame.Label(labelHits, null, new Position(0.4, 66.6, 0.4), Frame.LabelSource.ARMOR_STAND, "§f§e§k1a2§r §e⚔93 Hits"),
                        new Frame.Label(labelOwner, null, new Position(0.4, 65.8, 0.4), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer")),
                List.of());
        var evidenceMap = Labels.associate(mixedFrame);
        var bossEv = evidenceMap.get(BOSS_ID);
        var fanaticEv = evidenceMap.get(fanaticId);
        require(bossEv != null && bossEv.tiers().contains("IV") && bossEv.hits().contains(93)
                        && fanaticEv != null && fanaticEv.otherMob() && fanaticEv.hits().isEmpty(),
                "V11 Labels strips obfuscation/icon prefixes on Hits and excludes Voidling Fanatic in two-pass associate");
        Frame initialFullHpFrame1 = new Frame(mixedFrame.version(), UUID.randomUUID(), 1, "Player",
                List.of(new Frame.Body(BOSS_ID, new Position(0, 64, 0), false, false)),
                List.of(
                        new Frame.Label(labelBoss, null, new Position(0.4, 66.2, 0.4), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e210M§c❤"),
                        new Frame.Label(labelOwner, null, new Position(0.4, 65.8, 0.4), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer")),
                List.of());
        Frame initialFullHpFrame2 = new Frame(initialFullHpFrame1.version(), initialFullHpFrame1.session(), 2, "Player",
                initialFullHpFrame1.bodies(), initialFullHpFrame1.labels(), List.of());
        var ftExpected = new FightTracker(initialFullHpFrame1.session(), "Player", 4);
        ftExpected.acceptLive(initialFullHpFrame1, true);
        View ftExpectedView = ftExpected.acceptLive(initialFullHpFrame2, true).view();
        require(ftExpectedView.status() == Status.TRACKING && ftExpectedView.shield() == Shield.EXPECTED,
                "V11 FightTracker sets Shield.EXPECTED immediately on initial full-HP Seraph IV lock");
        Frame mixedFrame2 = new Frame(mixedFrame.version(), mixedFrame.session(), 2, "Player",
                mixedFrame.bodies(), mixedFrame.labels(), List.of());
        var ftActive = new FightTracker(mixedFrame.session(), "Player", 4);
        ftActive.acceptLive(mixedFrame, true);
        View ftActiveView = ftActive.acceptLive(mixedFrame2, true).view();
        require(ftActiveView.status() == Status.TRACKING && ftActiveView.shield() == Shield.ACTIVE
                        && Integer.valueOf(93).equals(ftActiveView.hitsLeft()),
                "V11 FightTracker transitions directly to Shield.ACTIVE when icon/obfuscated Hits label appears");

        // V11-4: YangGlyphNavigator tightened <=0.55m arrival, +1 step-up jump, and GLYPH_EVASION laser jump
        var navV11 = new YangGlyphNavigator();
        var navActions = new MockCombatActions();
        Glyph navGlyph = new Glyph(UUID.randomUUID(), GlyphStage.LANDED, new Position(5, 64, 0), 100L);
        navV11.update(navGlyph, new Position(4.5, 64.0, 0.5), 1, true, false, false, navActions);
        require(navActions.forward, "YangGlyphNavigator walks closer when 1.0m from beacon (>0.55m arrival radius)");
        navV11.update(navGlyph, new Position(5.3, 64.0, 0.4), 2, true, false, true, navActions);
        require(!navActions.forward && navActions.jump,
                "YangGlyphNavigator stops only inside <=0.55m and still forwards laserJump");
        navV11.update(navGlyph, new Position(4.0, 63.0, 0.5), 3, false, false, false, navActions);
        require(navActions.forward && navActions.jump,
                "YangGlyphNavigator steps up onto +1 ledge when beacon is above feet");
        navActions.clear = false;
        navActions.paths = 0;
        navV11.update(navGlyph, new Position(0, 64, 0), 4, false, false, true, navActions);
        require(navActions.paths > 0 && navActions.jump,
                "YangGlyphNavigator preserves laserJump while pathing around obstacles");

        // V11-5: SkyblockItemResolver Soul Whip registry
        require(SkyblockItemResolver.SOUL_WHIP_IDS.contains("SOUL_WHIP")
                        && SkyblockItemResolver.SOUL_WHIP_NAMES.contains("soul whip"),
                "V11 SkyblockItemResolver registers SOUL_WHIP canonical ID and name");

        // V12-1: Labels Pass-0 Boss Guard prevents nearby Voidling Fanatic ArmorStand from contaminating BOSS_ID
        UUID fanaticOverlapId = UUID.randomUUID();
        Frame overlapFrame = new Frame(Frame.VERSION, UUID.randomUUID(), 1, "Player",
                List.of(
                        new Frame.Body(BOSS_ID, new Position(0, 64, 0), false, false),
                        new Frame.Body(fanaticOverlapId, new Position(0.8, 64, 0.8), false, false)),
                List.of(
                        new Frame.Label(UUID.randomUUID(), null, new Position(0.15, 66.2, 0.15), Frame.LabelSource.ARMOR_STAND, "§c[Lv42] Voidling Fanatic §a750k§c❤"),
                        new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.5, 0.0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e210M§c❤"),
                        new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.0, 0.0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer")),
                List.of());
        var overlapEv = Labels.associate(overlapFrame);
        require(overlapEv.get(BOSS_ID) != null && !overlapEv.get(BOSS_ID).otherMob()
                        && overlapEv.get(BOSS_ID).tiers().contains("IV")
                        && overlapEv.get(fanaticOverlapId) != null && overlapEv.get(fanaticOverlapId).otherMob(),
                "V12 Labels Pass 0 blocks stray nearby Fanatic ArmorStand from attaching otherMob onto active boss");

        // V12-2: FightTracker exits Hitshield immediately in 1 tick when Hypixel switches from Hits to HP❤
        UUID hypixelSession = UUID.randomUUID();
        var hypixelFt = new FightTracker(hypixelSession, "Player", 4);
        var hitsOnlyLabels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.5, 0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e100 Hits"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.0, 0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"));
        var bossOnlyBody = List.of(new Frame.Body(BOSS_ID, new Position(0, 64, 0), false, false));
        hypixelFt.acceptLive(new Frame(Frame.VERSION, hypixelSession, 1, "Player", bossOnlyBody, hitsOnlyLabels, List.of()), true);
        View lockHitsView = hypixelFt.acceptLive(new Frame(Frame.VERSION, hypixelSession, 2, "Player", bossOnlyBody, hitsOnlyLabels, List.of()), true).view();
        require(lockHitsView.shield() == Shield.ACTIVE && Integer.valueOf(100).equals(lockHitsView.hitsLeft()),
                "V12 FightTracker tracks Hypixel Hits-only Hitphase");
        var postBreakHpLabels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.5, 0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e205.5M§c❤"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.0, 0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"));
        View brokenView = hypixelFt.acceptLive(new Frame(Frame.VERSION, hypixelSession, 3, "Player", bossOnlyBody, postBreakHpLabels, List.of()), true).view();
        require(brokenView.shield() == Shield.CLEARED && !brokenView.shieldExpected(),
                "V12 FightTracker transitions immediately in 1 tick to Shield.CLEARED when Hits switches back to HP");

        // V12-3: VoidgloomStateMachine only activates Terminator standoff on confirmed Shield.ACTIVE and drops back to Shift-melee on Shield.CLEARED
        var v12Sm = new VoidgloomStateMachine(new SurvivalController(), new Random(20));
        var v12Actions = new MockCombatActions();
        v12Actions.termShield = true;
        v12Actions.summonShield = false;
        v12Actions.explosiveArrows = true;
        for (int t = 1; t <= 2; t++) {
            v12Sm.update(new Observation(new View(Status.TRACKING, BOSS_ID, t, 210_000_000L, 200, Shield.EXPECTED, 0, 0,
                            true, Radiation.ENDED, 0, false, false, false, true, true, List.of(), List.of()), Map.of(), false),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, BOSS_POS, 0, 0, 1.0, false, 1), v12Actions);
        }
        require(v12Sm.state() == VoidgloomStateMachine.State.HITSHIELD_BURST && !v12Sm.isTerminatorActive()
                        && !v12Actions.used.contains(Item.TERMINATOR) && !v12Actions.retreat,
                "V12 Unconfirmed Shield.EXPECTED stays in melee instead of running away spamming Terminator");
        v12Actions.used.clear();
        for (int t = 3; t <= 5; t++) {
            v12Sm.update(makeObs(t, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0, 0, 1.0, false, 1), v12Actions);
        }
        require(v12Sm.state() == VoidgloomStateMachine.State.HITSHIELD_BURST && v12Sm.isTerminatorActive()
                        && v12Actions.used.contains(Item.TERMINATOR),
                "V12 Confirmed Shield.ACTIVE activates Terminator at standoff distance");
        v12Sm.update(makeObs(6, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0, 0, 1.0, false, 1), v12Actions);
        require(v12Sm.state() == VoidgloomStateMachine.State.DPS_ENGAGE && !v12Sm.isTerminatorActive() && v12Actions.forward,
                "V12 Shield.CLEARED immediately drops Terminator standoff and advances to Shift-melee");

        // V13-1 (R1): Shifted combat uses sparse lateral micro-taps and tap-and-release backpedal (no rapid A-D oscillation)
        var v13Inputs = new StochasticInputEngine(new Random(42));
        int backTicks = 0;
        int backTransitions = 0;
        boolean prevBack = false;
        int sideTicks = 0;
        int prevSideDir = 0;
        boolean directFlip = false;
        for (int t = 0; t < 200; t++) {
            var m = v13Inputs.shiftedMovement(t * 50L, false, true, true, false, true, false);
            if (m.backward()) backTicks++;
            if (m.backward() != prevBack) backTransitions++;
            prevBack = m.backward();
            int sideDir = m.left() ? -1 : (m.right() ? 1 : 0);
            if (sideDir != 0) sideTicks++;
            if (prevSideDir != 0 && sideDir != 0 && prevSideDir != sideDir) directFlip = true;
            prevSideDir = sideDir;
        }
        require(!directFlip && sideTicks / 200.0 < 0.35 && backTransitions >= 4 && backTicks / 200.0 < 0.78,
                "V13 shiftedMovement avoids rapid A-D oscillation and uses tap-and-release S spacing");

        // V13-2 (R2 & R5): Earlier Jump Boost IV laser lead (8 ticks before impact) and glyph destination laser safety check
        var earlyLaserCalc = new LaserDodgeCalculator();
        double earlyRad45 = Math.toRadians(-45.0);
        double earlyRad40 = Math.toRadians(-40.0);
        var earlyB1 = List.of(
                new LaserDodgeCalculator.BeamSegment(gUpper, new Position(0, 65.5, 0), new Position(10 * Math.cos(earlyRad45), 65.5, 10 * Math.sin(earlyRad45))));
        var earlyB2 = List.of(
                new LaserDodgeCalculator.BeamSegment(gUpper, new Position(0, 65.5, 0), new Position(10 * Math.cos(earlyRad40), 65.5, 10 * Math.sin(earlyRad40))));
        earlyLaserCalc.evaluate(pStand, pBoss, 3, 0.0, 0.0, earlyB1);
        var earlyRes = earlyLaserCalc.evaluate(pStand, pBoss, 3, 0.0, 0.0, earlyB2);
        require(earlyRes.shouldJump(), "V13 Jump Boost IV initiates laser jump 8 ticks early (-40 deg at 5 deg/tick)");
        require(!earlyLaserCalc.isPositionLaserSafe(new Position(6.0, 64.0, 0.0), pBoss, 10.0, earlyB2),
                "V13 isPositionLaserSafe rejects glyph destinations in imminent laser sweep");
        require(earlyLaserCalc.isPositionLaserSafe(new Position(-6.0, 64.0, 0.0), pBoss, 10.0, earlyB2),
                "V13 isPositionLaserSafe permits glyph destinations clear of beams");

        // V13-3 (R4): Terminator hitshield preserves Soulcry cooldown and activates Katana immediately when hitphase breaks
        boolean prevUseVeilR4 = cfg.useFireVeil;
        boolean prevUseWandR4 = cfg.useWand;
        boolean prevUseSoulcryR4 = cfg.useSoulcry;
        try {
            cfg.useFireVeil = true;
            cfg.useWand = true;
            cfg.useSoulcry = true;
            var r4Sm = new VoidgloomStateMachine(new SurvivalController(), new Random(99));
            var r4Actions = new MockCombatActions();
            r4Actions.termShield = true;
            r4Actions.summonShield = false;
            r4Actions.explosiveArrows = true;
            r4Actions.fireVeilDps = true;
            for (long t = 1; t <= 4; t++) {
                r4Sm.update(makeObs(t, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                        new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.2), 0, 0, 0.80, false, 1),
                        r4Actions);
            }
            require(r4Actions.used.getFirst() == Item.KATANA && r4Actions.used.contains(Item.TERMINATOR),
                    "V16 Terminator Hitphase activates Soulcry before firing Terminator");
            r4Actions.used.clear();
            r4Actions.attacks = 0;
            r4Sm.update(makeObs(5, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 2.5), 0, 0, 0.80, false, 1),
                    r4Actions);
            require(r4Actions.attacks == 1,
                    "V16 Hitphase break immediately starts melee on first tick without Wand/Fire Veil delay");
            r4Actions.used.clear();
            r4Actions.attacks = 0;
            r4Sm.update(makeObs(85, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 2.5), 0, 0, 0.80, false, 1),
                    r4Actions);
            require(r4Actions.used.contains(Item.KATANA) && r4Actions.attacks == 1,
                    "V16 Post-Hitphase DPS immediately re-activates Soulcry as soon as off cooldown");
        } finally {
            cfg.useFireVeil = prevUseVeilR4;
            cfg.useWand = prevUseWandR4;
            cfg.useSoulcry = prevUseSoulcryR4;
        }

        // V13-4 (R5): Zero non-glyph boss teleports + Yang Glyph blocks unsafe laser teleports
        var r5Sm = new VoidgloomStateMachine(new SurvivalController(), new Random(101));
        var r5Actions = new MockCombatActions();
        r5Actions.aotvMin = 5.0;
        r5Sm.update(makeObs(1, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 12.0), 0, 0, 1.0, false, 1), r5Actions);
        r5Sm.update(makeObs(2, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 12.0), 0, 0, 1.0, false, 1), r5Actions);
        require(!r5Actions.used.contains(Item.TELEPORT),
                "V13 Zero boss teleports during Hitshield or DPS even at 12m distance");
        var unsafeNav = new YangGlyphNavigator();
        r5Actions.used.clear();
        r5Actions.allowGlyphTp = false;
        unsafeNav.update(new Glyph(GLYPH_ID, GlyphStage.LANDED, new Position(10, 64, 0), 100L), ORIGIN, 1, true, false, false, r5Actions);
        require(!r5Actions.used.contains(Item.TELEPORT) && r5Actions.forward,
                "V13 YangGlyphNavigator blocks teleport when destination is laser-unsafe and walks instead");

        // V13-5 (R7 & R8): Un-gated Soul Whip spam, non-constant combat clicks, and organic aim drift
        var r7Sm = new VoidgloomStateMachine(new SurvivalController(), new Random(102));
        var r7Actions = new MockCombatActions();
        r7Actions.standJumpRad = true;
        r7Actions.soulWhipLaser = true;
        r7Actions.aimAngle = 32.0; // outside old 18 deg cone
        for (long t = 1; t <= 12; t++) {
            r7Sm.update(makeObs(t, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0, 0, 1.0, false, 1), r7Actions);
        }
        long r7WhipCount = r7Actions.used.stream().filter(item -> item == Item.SOUL_WHIP).count();
        require(r7WhipCount >= 3,
                "V13 Soul Whip fires continuously without requiring <18 deg aim lock");
        v13Inputs.reset();
        long sumCombatMs = 0;
        long sumShieldMs = 0;
        long sumRightMs = 0;
        for (int i = 0; i < 500; i++) {
            long cMs = v13Inputs.combatClickIntervalMs(false);
            long sMs = v13Inputs.combatClickIntervalMs(true);
            long rMs = v13Inputs.rightClickIntervalMs();
            require(cMs >= 111 && cMs <= 166 && sMs >= 111 && sMs <= 166 && rMs >= 111 && rMs <= 166,
                    "V13 combat & right click intervals stay strictly inside 6.0-9.0 CPS envelope (111-166ms)");
            sumCombatMs += cMs;
            sumShieldMs += sMs;
            sumRightMs += rMs;
        }
        double meanCombatCps = 1000.0 / (sumCombatMs / 500.0);
        double meanShieldCps = 1000.0 / (sumShieldMs / 500.0);
        double meanRightCps = 1000.0 / (sumRightMs / 500.0);
        require(meanCombatCps >= 7.0 && meanCombatCps <= 8.0
                        && meanShieldCps >= 7.0 && meanShieldCps <= 8.0
                        && meanRightCps >= 7.0 && meanRightCps <= 8.0,
                "V13 mean melee, shield, and Soul Whip CPS stays cleanly within 7-8 CPS: melee="
                        + meanCombatCps + ", shield=" + meanShieldCps + ", whip=" + meanRightCps);

        v13Inputs.reset();
        List<Long> clickTimes = new ArrayList<>();
        for (long ms = 0; ms <= 3000; ms += 50) {
            if (v13Inputs.combatClick(ms, true, true).press()) clickTimes.add(ms);
        }
        Set<Long> uniqueDeltas = new java.util.HashSet<>();
        for (int i = 1; i < clickTimes.size(); i++) uniqueDeltas.add(clickTimes.get(i) - clickTimes.get(i - 1));
        double simCps = (clickTimes.size() - 1) * 1000.0 / Math.max(1L, clickTimes.getLast() - clickTimes.getFirst());
        require(simCps >= 6.5 && simCps <= 8.5 && uniqueDeltas.size() >= 2,
                "V13 50ms-tick quantized combatClick sustains 7-8 CPS with non-constant intervals: cps=" + simCps);
        var r8Aim = new HumanAimEngine(new Random(7));
        var o1 = r8Aim.organicOffset(BOSS_ID, 1000L, 0.6, 2.9);
        var o2 = r8Aim.organicOffset(BOSS_ID, 1200L, 0.6, 2.9);
        require(Math.abs(o1.dy() - o2.dy()) > 1e-4 && Math.abs(o1.dy() - 2.9 * 0.58) > 1e-3
                        && o1.dy() >= 2.9 * 0.48 && o1.dy() <= 2.9 * 0.72,
                "V13 HumanAimEngine organicOffset drifts organically in upper-mid torso without static center lock");

        // V14-1 (Issue 3): Isolate own boss from nearby foreign player's Seraph Hitphase labels
        UUID foreignBossId = UUID.randomUUID();
        UUID v14Session = UUID.randomUUID();
        var v14Bodies = List.of(
                new Frame.Body(BOSS_ID, new Position(0, 64, 0), false, false),
                new Frame.Body(foreignBossId, new Position(1.8, 64, 0), false, false));
        var v14Labels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.0, 0.0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.5, 0.0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e165M§c❤"),
                new Frame.Label(UUID.randomUUID(), null, new Position(1.5, 66.0, 0.0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bOtherPlayer"),
                new Frame.Label(UUID.randomUUID(), null, new Position(1.5, 66.5, 0.0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e85 Hits"),
                new Frame.Label(UUID.randomUUID(), null, new Position(1.5, 66.9, 0.0), Frame.LabelSource.ARMOR_STAND, "§e⚔85 Hits"));
        var v14Ft = new FightTracker(v14Session, "Player", 4);
        v14Ft.acceptLive(new Frame(Frame.VERSION, v14Session, 1, "Player", v14Bodies,
                v14Labels.subList(0, 2), List.of()), true);
        v14Ft.acceptLive(new Frame(Frame.VERSION, v14Session, 2, "Player", v14Bodies,
                v14Labels.subList(0, 2), List.of()), true);
        View v14View = v14Ft.acceptLive(new Frame(Frame.VERSION, v14Session, 3, "Player", v14Bodies, v14Labels, List.of()), true).view();
        var v14Ev = Labels.associate(new Frame(Frame.VERSION, v14Session, 3, "Player", v14Bodies, v14Labels, List.of()));
        require(v14Ev.get(BOSS_ID) != null && v14Ev.get(BOSS_ID).hitCount() == null
                        && v14View.shield() != Shield.ACTIVE,
                "V14 Foreign player's nearby Voidgloom Hits stand never triggers Hitphase on our boss");

        // V14-2 (Issue 4): Multi-tick packet spoke velocity continuity & earlier laser jump trigger
        var v14Laser = new LaserDodgeCalculator();
        double rad50 = Math.toRadians(-50.0);
        double rad45 = Math.toRadians(-45.0);
        var lB1 = List.of(new LaserDodgeCalculator.BeamSegment(gUpper, new Position(0, 65.5, 0),
                new Position(10 * Math.cos(rad50), 65.5, 10 * Math.sin(rad50))));
        var lB2 = List.of(new LaserDodgeCalculator.BeamSegment(gUpper, new Position(0, 65.5, 0),
                new Position(10 * Math.cos(rad45), 65.5, 10 * Math.sin(rad45))));
        v14Laser.evaluate(pStand, pBoss, 3, 0.0, 0.0, lB1);
        var lRes2 = v14Laser.evaluate(pStand, pBoss, 3, 0.0, 0.0, lB2);
        var lResDuplicate = v14Laser.evaluate(pStand, pBoss, 3, 0.0, 0.0, lB2); // duplicate tick between packets
        require(lRes2.shouldJump() && lResDuplicate.shouldJump(),
                "V14 LaserDodgeCalculator preserves spoke omega across duplicate packet ticks and jumps early");

        // V14-3 (Issue 5): Biomechanical human aim drift stays tightly within realistic torso bounds
        var bioAim = new HumanAimEngine(new Random(2026));
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        double maxAbsX = 0.0;
        for (int t = 0; t < 120; t++) {
            var off = bioAim.organicOffset(BOSS_ID, 10_000L + t * 50L, 0.6, 2.9);
            minY = Math.min(minY, off.dy());
            maxY = Math.max(maxY, off.dy());
            maxAbsX = Math.max(maxAbsX, Math.abs(off.dx()));
        }
        require(minY >= 2.9 * 0.54 - 1e-6 && maxY <= 2.9 * 0.67 + 1e-6
                        && (maxY - minY) > 0.01 && (maxY - minY) <= 0.39 && maxAbsX <= 0.08,
                "V14 Biomechanical aim stays tightly bounded on torso without wide artificial oscillation: rangeY="
                        + (maxY - minY) + ", maxX=" + maxAbsX);

        // V15: Smooth C^2 minimum-jerk organic drift has no abrupt per-frame jumps
        var smoothAim = new HumanAimEngine(new Random(2027));
        HumanAimEngine.AimOffset prevSmooth = smoothAim.organicOffset(BOSS_ID, 20_000L, 0.6, 2.9);
        double maxStepJump = 0.0;
        for (int step = 1; step <= 120; step++) {
            var nextSmooth = smoothAim.organicOffset(BOSS_ID, 20_000L + step * 16L, 0.6, 2.9);
            double stepDist = Math.hypot(nextSmooth.dx() - prevSmooth.dx(),
                    Math.hypot(nextSmooth.dy() - prevSmooth.dy(), nextSmooth.dz() - prevSmooth.dz()));
            maxStepJump = Math.max(maxStepJump, stepDist);
            prevSmooth = nextSmooth;
        }
        require(maxStepJump < 0.025,
                "V15 Minimum-jerk organic fixation glide moves smoothly between frames: maxStep=" + maxStepJump);

        // V16-1A: Terminator Hitshield activates Katana Soulcry BEFORE firing Terminator
        double prevV16TermDist = cfg.terminatorSafeDistance;
        boolean prevV16Soulcry = cfg.useSoulcry;
        try {
            cfg.terminatorSafeDistance = 5.0;
            cfg.useSoulcry = true;
            var v16TermSm = new VoidgloomStateMachine(new SurvivalController(), new Random(1601));
            var v16TermActions = new MockCombatActions();
            v16TermActions.termShield = true;
            v16TermActions.summonShield = false;
            v16TermActions.explosiveArrows = true;
            for (long t = 1; t <= 3; t++) {
                v16TermSm.update(makeObs(t, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                        new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0, 0, 1.0, false, 1),
                        v16TermActions);
            }
            int katanaIdx = v16TermActions.used.indexOf(Item.KATANA);
            int termIdx = v16TermActions.used.indexOf(Item.TERMINATOR);
            require(katanaIdx >= 0 && termIdx > katanaIdx,
                    "V16 Terminator Hitshield activates Soulcry (Katana) BEFORE firing Terminator: used=" + v16TermActions.used);
        } finally {
            cfg.terminatorSafeDistance = prevV16TermDist;
            cfg.useSoulcry = prevV16Soulcry;
        }

        // V16-1B: Foreign boss Hitphase label even with lagged owner stand NEVER triggers Hitshield on our boss
        UUID v16Sess = UUID.randomUUID();
        var v16Ft = new FightTracker(v16Sess, "Player", 4);
        var v16OwnInitLabels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.0, 0.0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.5, 0.0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e200M§c❤"));
        var v16OwnHitLabels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.0, 0.0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.5, 0.0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e50 Hits"));
        var v16OwnHpLabels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.0, 0.0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.5, 0.0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e165M§c❤"));
        var v16Bodies = List.of(
                new Frame.Body(BOSS_ID, new Position(0, 64, 0), false, false),
                new Frame.Body(foreignBossId, new Position(0.6, 64, 0), false, false));
        v16Ft.acceptLive(new Frame(Frame.VERSION, v16Sess, 1, "Player", v16Bodies.subList(0, 1), v16OwnInitLabels, List.of()), true);
        v16Ft.acceptLive(new Frame(Frame.VERSION, v16Sess, 2, "Player", v16Bodies.subList(0, 1), v16OwnHitLabels, List.of()), true);
        v16Ft.acceptLive(new Frame(Frame.VERSION, v16Sess, 3, "Player", v16Bodies.subList(0, 1), v16OwnHpLabels, List.of()), true);
        var v16CrossedLabels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.0, 0.0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.5, 0.0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e165M§c❤"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0.6, 66.5, 0.0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e85 Hits"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0.6, 66.9, 0.0), Frame.LabelSource.ARMOR_STAND, "§e⚔85 Hits"));
        View v16CrossedView = v16Ft.acceptLive(
                new Frame(Frame.VERSION, v16Sess, 4, "Player", v16Bodies, v16CrossedLabels, List.of()), true).view();
        require(v16CrossedView.shield() != Shield.ACTIVE && v16CrossedView.hitsLeft() == null,
                "V16 Foreign boss close Hitphase label (without foreign owner stand & above 140M threshold) never triggers Shield.ACTIVE on our boss");

        // V16-1C: HumanAimEngine smoothLook moves immediately on tick 1 without dead-tick freeze
        var smoothLookAim = new HumanAimEngine(new Random(2028));
        var tick1Rot = smoothLookAim.smoothLook(0.0f, 0.0f, 60.0f, 10.0f, 0.5, 1.0);
        require(tick1Rot.yaw() > 1.0f && tick1Rot.yaw() < 60.0f,
                "V16 HumanAimEngine.smoothLook rotates smoothly on tick 1 with zero initial stall: yaw=" + tick1Rot.yaw());

        // V17-1A: Two-mode smoothLook (fast acquisition turn >18 deg vs calm pocket tracking <=18 deg without arcPitch wobble)
        var v17AcqAim = new HumanAimEngine(new Random(2029));
        var acqStep = v17AcqAim.smoothLook(0.0f, 0.0f, 80.0f, 0.0f, 0.5, 1.0);
        var v17TrackAim = new HumanAimEngine(new Random(2029));
        var trackStep = v17TrackAim.smoothLook(0.0f, 0.0f, 8.0f, 0.0f, 0.5, 1.0);
        require(acqStep.yaw() / 80.0f > trackStep.yaw() / 8.0f && Math.abs(trackStep.pitch()) < 1e-4f,
                "V17-1A Two-mode smoothLook uses faster acquisition gain and zero vertical arc wobble during close tracking");

        // V17-1B: Laser + Hitshield overlap (2:16-2:21) fires Terminator between laser jumps while holding laser spacing
        var v17LaserShieldSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2030));
        var v17LaserShieldAct = new MockCombatActions();
        v17LaserShieldAct.standJumpRad = true;
        v17LaserShieldAct.termShield = true;
        v17LaserShieldAct.soulWhipLaser = true;
        var v17LaserShieldCtx = new VoidgloomStateMachine.Context(
                new Position(0, 64, 0), new Position(0, 65.62, 0), new Position(0, 64, 7.0),
                0, 0, 1.0, false, 1);
        for (int t = 1; t <= 4; t++) {
            v17LaserShieldSm.update(
                    makeObs(t, Shield.ACTIVE, 1, Radiation.ACTIVE, List.of(), List.of()),
                    v17LaserShieldCtx, v17LaserShieldAct);
        }
        require(v17LaserShieldSm.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE
                        && v17LaserShieldAct.used.contains(Item.TERMINATOR)
                        && !v17LaserShieldAct.used.contains(Item.SOUL_WHIP),
                "V17-1B Laser Phase overlapping active Hitshield continues firing Terminator between laser jumps: used="
                        + v17LaserShieldAct.used);

        // V17-1C: Yang Glyph close-range downward look (2:31-2:32) aims at beacon base/floor (y + 0.15) within 2.6m
        var v17Nav = new local.voidgloom.combat.YangGlyphNavigator();
        var v17NavAct = new MockCombatActions();
        var v17Glyph = new Glyph(UUID.randomUUID(), GlyphStage.LANDED, new Position(0, 64, 1.8), 100L);
        v17Nav.update(v17Glyph, new Position(0, 64, 0), 10L, false, true, false, v17NavAct);
        require(Math.abs(v17NavAct.aimedY - 64.15) < 1e-4,
                "V17-1C YangGlyphNavigator pitches downward to beacon base (y+0.15) when within 2.6m: aimedY=" + v17NavAct.aimedY);

        // V18-1A: Foreign Nukekubi head isolation — headsEligible=false prevents entering NUKEKUBI_GAZE
        var v18HeadSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2031));
        var v18HeadAct = new MockCombatActions();
        List<Head> foreignHeads = List.of(new Head(UUID.randomUUID(), HeadStage.PRESENT, new Position(5, 66, 0)));
        View noHeadsEligibleView = new View(Status.TRACKING, BOSS_ID, 1, 180_000_000L, 200, Shield.CLEARED, 0, 1,
                false, Radiation.ENDED, 0, false, false, false, true, false, List.of(), foreignHeads);
        v18HeadSm.update(new Observation(noHeadsEligibleView, Map.of(), false),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 2.5), 0, 0, 1.0, false, 1), v18HeadAct);
        require(v18HeadSm.state() == VoidgloomStateMachine.State.DPS_ENGAGE,
                "V18-1A Ignores Nukekubi heads when headsEligible=false (pre-70M phase): state=" + v18HeadSm.state());

        // V18-1B: Earlier Jump Boost IV laser jump (-52 deg at 4 deg/tick = 13t <= 14.5t) and NO premature jump during stationary windup at -22 deg
        var v18LaserCalc = new LaserDodgeCalculator();
        double v18Rad56 = Math.toRadians(-56.0);
        double v18Rad52 = Math.toRadians(-52.0);
        var v18RotB1 = List.of(new LaserDodgeCalculator.BeamSegment(gUpper,
                new Position(0, 65.5, 0), new Position(10 * Math.cos(v18Rad56), 65.5, 10 * Math.sin(v18Rad56))));
        var v18RotB2 = List.of(new LaserDodgeCalculator.BeamSegment(gUpper,
                new Position(0, 65.5, 0), new Position(10 * Math.cos(v18Rad52), 65.5, 10 * Math.sin(v18Rad52))));
        v18LaserCalc.evaluate(pStand, pBoss, 3, 0.0, 0.0, v18RotB1);
        var v18RotRes = v18LaserCalc.evaluate(pStand, pBoss, 3, 0.0, 0.0, v18RotB2);
        require(v18RotRes.shouldJump(),
                "V18-1B Rotating laser at -52 deg (4 deg/tick) triggers early Jump Boost IV lead window");
        var v18WindupCalc = new LaserDodgeCalculator();
        double v18Rad22 = Math.toRadians(-22.0);
        var v18WindupBeam = List.of(new LaserDodgeCalculator.BeamSegment(gUpper,
                new Position(0, 65.5, 0), new Position(10 * Math.cos(v18Rad22), 65.5, 10 * Math.sin(v18Rad22))));
        var v18WindupRes = v18WindupCalc.evaluate(pStand, pBoss, 3, 0.0, 0.0, v18WindupBeam);
        require(!v18WindupRes.shouldJump(),
                "V18-1B Stationary windup beam at -22 deg (>14 deg) does NOT jump prematurely");

        // V18-1C: GLYPH_EVASION forwards laserJump even when radiation==PREPARING & walks forward at close range despite downward pitch angle
        var v18GlyphSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2032));
        var v18GlyphAct = new MockCombatActions();
        var v18Glyph = new Glyph(UUID.randomUUID(), GlyphStage.LANDED, new Position(0, 64, 2.0), 100L);
        v18GlyphAct.aimAngle = 55.0; // within <= 2.6m downward pitch
        v18GlyphSm.update(makeObs(10, Shield.CLEARED, 1, Radiation.PREPARING, List.of(v18Glyph), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 5.0), 0, 0, 1.0, true, 1), v18GlyphAct);
        require(v18GlyphSm.state() == VoidgloomStateMachine.State.GLYPH_EVASION
                        && v18GlyphAct.jump && v18GlyphAct.forward,
                "V18-1C GLYPH_EVASION forwards laserJump during PREPARING radiation and walks into close beacon even at 55 deg downward pitch");

        // V19-1A: QuestController.parseSidebar detects BOSS_READY on completed kill/XP counter and 'Slay the boss' without '!'
        var v19FullXp = QuestController.parseSidebar(List.of(
                "Slayer Quest",
                "Voidgloom Seraph IV",
                "4,800/4,800 Combat XP"), 4);
        var v19NoBang = QuestController.parseSidebar(List.of(
                "Slayer Quest",
                "Voidgloom Seraph IV",
                "Slay the boss"), 4);
        require(v19FullXp == QuestController.SidebarStatus.BOSS_READY
                        && v19NoBang == QuestController.SidebarStatus.BOSS_READY,
                "V19-1A Sidebar detects BOSS_READY on completed XP/kill progress and plain 'Slay the boss'");

        // V19-1B: NUKEKUBI_GAZE strafes to align Boss with Head, attacks boss during DPS while keeping orbit==true,
        // and notePreDeployedSummons skips duplicate summon click on round 1.
        var v19GazeSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2040));
        v19GazeSm.notePreDeployedSummons(1L);
        var v19GazeAct = new MockCombatActions();
        v19GazeAct.termShield = false;
        v19GazeAct.summonShield = true;
        Head v19Head = new Head(HEAD_1, HeadStage.PRESENT, new Position(0, 65.5, 6.0));
        // Boss offset to +X (left of player->head ray) within 28 deg and melee range
        // Tick 5 casts WAND upkeep, tick 6 activates Soulcry (KATANA), tick 7 lands melee DPS hit while orbiting/gazing
        for (int t = 5; t <= 7; t++) {
            v19GazeSm.update(makeObs(t, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of(v19Head)),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(1.0, 64, 3.0), 0, 0, 1.0, false, 1),
                    v19GazeAct);
        }
        require(v19GazeSm.state() == VoidgloomStateMachine.State.NUKEKUBI_GAZE
                        && v19GazeAct.orbit && v19GazeAct.direction == -1
                        && v19GazeAct.used.contains(Item.KATANA) && v19GazeAct.attacks >= 1,
                "V19-1B NUKEKUBI_GAZE strafes to align boss in front of head and keeps hitting boss during DPS");
        v19GazeAct.used.clear();
        v19GazeSm.update(makeObs(8, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 3.0), 0, 0, 1.0, false, 1),
                v19GazeAct);
        require(!v19GazeAct.used.contains(Item.SUMMON),
                "V19-1B Pre-deployed summons from spawn window avoid double-toggling Summoning Ring in round 1: used="
                        + v19GazeAct.used);

        // V19-1C: RADIATION_DEFENSE spaces consecutive jumps (>=10 ticks), and GLYPH_EVASION ignores stale laser flag when Ended
        var v19RadSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2041));
        var v19RadAct = new MockCombatActions();
        v19RadAct.standJumpRad = true;
        int radJumpCount = 0;
        for (int t = 40; t <= 48; t++) {
            v19RadAct.jump = false;
            v19RadSm.update(makeObs(t, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0, 0, 1.0, true, 1),
                    v19RadAct);
            if (v19RadAct.jump) radJumpCount++;
        }
        require(radJumpCount == 1,
                "V19-1C RADIATION_DEFENSE executes 1 clean jump per spoke instead of pogo-jumping every tick: jumps="
                        + radJumpCount);
        v19RadAct.jump = false;
        Glyph v19GlyphOnly = new Glyph(GLYPH_ID, GlyphStage.LANDED, new Position(0, 64, 3.0), 100L);
        v19RadSm.update(makeObs(49, Shield.CLEARED, 1, Radiation.ENDED, List.of(v19GlyphOnly), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0, 0, 1.0, true, 1),
                v19RadAct);
        require(!v19RadAct.jump,
                "V19-1C GLYPH_EVASION does not jump when radiation is ENDED");

        // V19-1D: WatchdogDetector escalates overhead hovering invisible player and rapid teleporting bot
        var v19Wd = new WatchdogDetector();
        Threat v19HoverThreat = Threat.none();
        for (int t = 0; t < 25; t++) {
            v19HoverThreat = v19Wd.update(t, new Position(0, 64, 0), new Position(0, 65.6, 0),
                    List.of(new Sample(HEAD_2, new Position(0.4, 67.2, 0.3), new Position(0.4, 68.8, 0.3),
                            new Position(0, -1, 0), false, true, false)));
            if (t == 7) {
                require(v19HoverThreat.level().ordinal() >= ThreatLevel.ELEVATED.ordinal(),
                        "V19-1D Overhead invisible player escalates to ELEVATED by tick 8: " + v19HoverThreat.level());
            }
        }
        require(v19HoverThreat.level() == ThreatLevel.CRITICAL,
                "V19-1D Persistent overhead invisible bot escalates to CRITICAL: " + v19HoverThreat.level());
        var v19BlinkWd = new WatchdogDetector();
        Threat v19BlinkThreat = Threat.none();
        for (int t = 0; t < 5; t++) {
            Position p = (t % 2 == 0) ? new Position(4.0, 64.5, 0.0) : new Position(-4.0, 64.5, 0.0);
            v19BlinkThreat = v19BlinkWd.update(t, new Position(0, 64, 0), new Position(0, 65.6, 0),
                    List.of(new Sample(HEAD_2, p, p, new Position(0, 0, 1), true, true, false)));
        }
        require(v19BlinkThreat.level().ordinal() >= ThreatLevel.ELEVATED.ordinal(),
                "V19-1D Rapid teleporting invisible entity escalates to ELEVATED+: " + v19BlinkThreat.level());

        // V19-1E: Labels.associate protects ownBossBodies even when Seraph tier nameplate is ambiguous across bodies
        UUID v19MobId = UUID.randomUUID();
        Frame v19ProtectedFrame = new Frame(Frame.VERSION, UUID.randomUUID(), 1, "Player",
                List.of(
                        new Frame.Body(BOSS_ID, new Position(0.0, 64, 0), false, false),
                        new Frame.Body(v19MobId, new Position(0.82, 64, 0), false, false)),
                List.of(
                        new Frame.Label(UUID.randomUUID(), null, new Position(0.0, 66.0, 0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"),
                        new Frame.Label(UUID.randomUUID(), null, new Position(0.41, 66.8, 0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e210M§c❤"),
                        new Frame.Label(UUID.randomUUID(), null, new Position(0.15, 66.2, 0), Frame.LabelSource.ARMOR_STAND, "§c[Lv42] Voidling Fanatic §a750k§c❤")),
                List.of());
        var v19OverlapEv = Labels.associate(v19ProtectedFrame);
        require(v19OverlapEv.get(BOSS_ID) == null || !v19OverlapEv.get(BOSS_ID).otherMob(),
                "V19-1E Own owner-matched boss body never gets contaminated by overlapping Fanatic label");
    }

    private static void testV20HitPhaseAndLaserIsolation() {
        // V20-1A: FightTracker keeps Shield.ACTIVE across 20t occlusion & 1t undamaged HP flicker;
        // clears immediately on real damage; Labels attaches solo-boss 1.9m drifted Hits; rejects mid-DPS foreign hit.
        UUID v20Sess = UUID.randomUUID();
        var v20Ft = new FightTracker(v20Sess, "Player", 4);
        var ownBody = List.of(new Frame.Body(BOSS_ID, new Position(0, 64, 0), false, false));
        var initLabels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.0, 0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.5, 0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e210M§c❤"));
        var activeHitLabels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.0, 0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.5, 0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e60 Hits"));
        v20Ft.acceptLive(new Frame(Frame.VERSION, v20Sess, 1, "Player", ownBody, initLabels, List.of()), true);
        v20Ft.acceptLive(new Frame(Frame.VERSION, v20Sess, 2, "Player", ownBody, activeHitLabels, List.of()), true);
        v20Ft.acceptLive(new Frame(Frame.VERSION, v20Sess, 3, "Player", ownBody, activeHitLabels, List.of()), true);
        // 20-tick label occlusion (no hits, no HP) stays ACTIVE (LABEL_GRACE=28)
        for (int t = 4; t <= 22; t++) {
            v20Ft.acceptLive(new Frame(Frame.VERSION, v20Sess, t, "Player", ownBody, List.of(initLabels.getFirst()), List.of()), true);
        }
        require(v20Ft.view().shield() == Shield.ACTIVE,
                "V20-1A Shield.ACTIVE survives 20-tick stand occlusion without flapping: shield=" + v20Ft.view().shield());
        // 1-tick undamaged HP flicker (210M == previousHp) keeps Shield.ACTIVE; 2nd undamaged HP or real damage clears
        View flickerView = v20Ft.acceptLive(new Frame(Frame.VERSION, v20Sess, 23, "Player", ownBody, initLabels, List.of()), true).view();
        require(flickerView.shield() == Shield.ACTIVE,
                "V20-1A Single-tick undamaged HP flicker while hits==60 does NOT drop Shield.ACTIVE");
        var dmgLabels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.0, 0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.5, 0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e195M§c❤"));
        View brokenView = v20Ft.acceptLive(new Frame(Frame.VERSION, v20Sess, 24, "Player", ownBody, dmgLabels, List.of()), true).view();
        require(brokenView.shield() == Shield.CLEARED,
                "V20-1A Confirmed boss HP damage breaks Hitshield immediately on tick 1");
        // Mid-DPS foreign hit stand at 150M (> 140M * 1.02) is rejected
        var bogusHitLabels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.0, 0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.5, 0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e150M§c❤"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0.4, 66.9, 0), Frame.LabelSource.ARMOR_STAND, "§e⚔70 Hits"));
        View bogusView = v20Ft.acceptLive(new Frame(Frame.VERSION, v20Sess, 25, "Player", ownBody, bogusHitLabels, List.of()), true).view();
        require(bogusView.shield() == Shield.CLEARED,
                "V20-1A Mid-DPS foreign Hits stand at 150M (>140M*1.02) cannot re-trigger Hitshield");
        // Solo-boss 1.9m drifted Hits stand still attaches cleanly
        Frame soloDriftFrame = new Frame(Frame.VERSION, UUID.randomUUID(), 1, "Player",
                ownBody,
                List.of(
                        new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.0, 0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"),
                        new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.5, 0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV"),
                        new Frame.Label(UUID.randomUUID(), null, new Position(1.3, 66.9, 0), Frame.LabelSource.ARMOR_STAND, "§e⚔55 Hits")),
                List.of());
        var soloDriftEv = Labels.associate(soloDriftFrame).get(BOSS_ID);
        require(soloDriftEv != null && soloDriftEv.hits().contains(55),
                "V20-1A Solo-boss 1.3m drifted Hits stand attaches without foreign-boss interference");

        // V20-1B: Terminator Hit Phase preserves V12-3 on Shield.EXPECTED, holds Terminator calmly on Shield.ACTIVE (orbit=false),
        // avoids Katana swaps at 4.2m & healthy Wand swaps, and fires on 5-tick cadence at 6.0m.
        var cfg = ModConfig.getInstance();
        double prevTermDist = cfg.terminatorSafeDistance;
        boolean prevWand = cfg.useWand;
        try {
            cfg.terminatorSafeDistance = 5.8;
            cfg.useWand = true;
            var v20TermSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2080));
            var v20TermAct = new MockCombatActions();
            v20TermAct.termShield = true;
            v20TermAct.summonShield = false;
            v20TermAct.explosiveArrows = true;
            // Tick 1 & 2 with Shield.EXPECTED (round 0): preserves V12-3 (stays non-Terminator until Shield.ACTIVE is confirmed)
            View expView1 = new View(Status.TRACKING, BOSS_ID, 1, 210_000_000L, 200, Shield.EXPECTED, 0, 0,
                    true, Radiation.ENDED, 0, false, false, false, false, false, List.of(), List.of());
            View expView2 = new View(Status.TRACKING, BOSS_ID, 2, 210_000_000L, 200, Shield.EXPECTED, 0, 0,
                    true, Radiation.ENDED, 0, false, false, false, false, false, List.of(), List.of());
            v20TermSm.update(new Observation(expView1, Map.of(), false),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 4.2), 0, 0, 0.85, false, 1), v20TermAct);
            v20TermSm.update(new Observation(expView2, Map.of(), false),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 4.2), 0, 0, 0.85, false, 1), v20TermAct);
            require(!v20TermSm.isTerminatorActive(),
                    "V20-1B Preserves V12-3: Shield.EXPECTED does not prematurely activate Terminator");
            v20TermAct.used.clear();
            v20TermAct.attacks = 0;
            v20TermAct.holdTermCalls = 0;
            for (long t = 3; t <= 12; t++) {
                v20TermSm.update(makeObs(t, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                        new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 4.2), 0, 0, 0.85, false, 1),
                        v20TermAct);
                require(v20TermSm.state() == VoidgloomStateMachine.State.HITSHIELD_BURST && v20TermSm.isTerminatorActive(),
                        "V20-1B Confirmed Shield.ACTIVE enters Terminator HITSHIELD_BURST on tick=" + t);
                require(!v20TermAct.orbit, "V20-1B Terminator HITSHIELD_BURST passes orbit=false (no A/D spam) on tick=" + t);
            }
            require(v20TermAct.attacks == 0 && v20TermAct.holdTermCalls >= 8 && !v20TermAct.used.contains(Item.WAND),
                    "V20-1B Holds Terminator calmly at 4.2m without Katana swap or healthy Wand swap: attacks="
                            + v20TermAct.attacks + ", hold=" + v20TermAct.holdTermCalls + ", used=" + v20TermAct.used);
            // At 6.0m, Terminator fires with >=5 tick spacing
            List<Long> shotTicks = new ArrayList<>();
            for (long t = 13; t <= 28; t++) {
                v20TermAct.used.clear();
                v20TermSm.update(makeObs(t, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                        new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0, 0, 0.85, false, 1),
                        v20TermAct);
                if (v20TermAct.used.contains(Item.TERMINATOR)) shotTicks.add(t);
            }
            require(shotTicks.size() >= 3, "V20-1B Terminator fires repeatedly at 6.0m: shots=" + shotTicks);
            for (int i = 1; i < shotTicks.size(); i++) {
                require(shotTicks.get(i) - shotTicks.get(i - 1) >= 5,
                        "V20-1B Terminator respects 5-tick shortbow cadence: shots=" + shotTicks);
            }
        } finally {
            cfg.terminatorSafeDistance = prevTermDist;
            cfg.useWand = prevWand;
        }

        // V20-1C: FightTracker blocks RADIATION_STARTED when !mounted, exits ACTIVE on dismount,
        // blocks GLYPH when !glyphEligible, and blocks HEAD_PRESENT when !headsEligible.
        UUID isoSess = UUID.randomUUID();
        var isoFt = new FightTracker(isoSess, "Player", 4);
        var unmountedBody = List.of(new Frame.Body(BOSS_ID, new Position(0, 64, 0), false, false));
        var mountedBody = List.of(new Frame.Body(BOSS_ID, new Position(0, 64, 0), false, true));
        var p1Labels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.0, 0), Frame.LabelSource.ARMOR_STAND, "§eSpawned by: §bPlayer"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.5, 0), Frame.LabelSource.ARMOR_STAND, "§c☠ §bVoidgloom Seraph IV §e190M§c❤"));
        isoFt.acceptLive(new Frame(Frame.VERSION, isoSess, 1, "Player", unmountedBody, p1Labels, List.of()), true);
        isoFt.acceptLive(new Frame(Frame.VERSION, isoSess, 2, "Player", unmountedBody, p1Labels, List.of()), true);
        UUID bogusGlyphId = UUID.randomUUID();
        UUID bogusHeadId = UUID.randomUUID();
        View isoV3 = isoFt.acceptLive(new Frame(Frame.VERSION, isoSess, 3, "Player", unmountedBody, p1Labels, List.of(
                new Frame.Signal(Frame.SignalKind.RADIATION_STARTED, BOSS_ID, null, null),
                new Frame.Signal(Frame.SignalKind.GLYPH_FLYING, BOSS_ID, bogusGlyphId, new Position(2, 65, 2)),
                new Frame.Signal(Frame.SignalKind.GLYPH_LANDED, BOSS_ID, bogusGlyphId, new Position(2, 64, 2)),
                new Frame.Signal(Frame.SignalKind.HEAD_PRESENT, BOSS_ID, bogusHeadId, new Position(0, 66, 3)))), true).view();
        require(isoV3.radiation() != Radiation.ACTIVE && isoV3.glyphs().isEmpty() && isoV3.heads().isEmpty(),
                "V20-1C Unmounted Phase-1 boss ignores unmounted RADIATION_STARTED, pre-phase GLYPH, and pre-phase HEAD: view=" + isoV3);
        isoFt.acceptLive(new Frame(Frame.VERSION, isoSess, 4, "Player", mountedBody, p1Labels,
                List.of(new Frame.Signal(Frame.SignalKind.RADIATION_STARTED, BOSS_ID, null, null))), true);
        require(isoFt.view().radiation() == Radiation.ACTIVE, "V20-1C Mounted boss accepts RADIATION_STARTED");
        isoFt.acceptLive(new Frame(Frame.VERSION, isoSess, 5, "Player", unmountedBody, p1Labels, List.of()), true);
        require(isoFt.view().radiation() == Radiation.ENDED, "V20-1C Dismount immediately clears Radiation.ACTIVE");

        // V20-1D: NUKEKUBI_GAZE prefers clear-sight head over occluded closer head,
        // and does not switch heads prematurely at tick 13 before continuousGazeTicks reaches target.
        var v20GazeSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2081));
        Head occludedHead = new Head(HEAD_1, HeadStage.PRESENT, new Position(0, 65.6, 4.0));
        Head clearHead = new Head(HEAD_2, HeadStage.PRESENT, new Position(0.8, 65.6, 5.0));
        var v20GazeAct = new MockCombatActions() {
            @Override public boolean clearSight(Position point) {
                return Math.abs(point.x() - clearHead.position().x()) < 0.2;
            }
        };
        v20GazeSm.update(makeObs(1, Shield.CLEARED, 3, Radiation.ENDED, List.of(), List.of(occludedHead, clearHead)),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, BOSS_POS, 0, 0, 1.0, false, 1), v20GazeAct);
        require(HEAD_2.equals(v20GazeSm.selectedHead()),
                "V20-1D NUKEKUBI_GAZE selects clear-sight head over occluded closer head");
        // Keep angle slightly off (9.5 deg -> not increments past gaze target yet) across tick 1..13 with both clear: must hold head
        var holdSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2082));
        var holdAct = new MockCombatActions();
        Head stayA = new Head(HEAD_1, HeadStage.PRESENT, new Position(0, 65.6, 5.0));
        Head stayB = new Head(HEAD_2, HeadStage.PRESENT, new Position(4, 65.6, 0.0));
        for (int t = 1; t <= 13; t++) {
            holdSm.update(makeObs(t, Shield.CLEARED, 3, Radiation.ENDED, List.of(), List.of(stayA, stayB)),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, BOSS_POS, 9.5f, 0, 1.0, false, 1), holdAct);
        }
        require(HEAD_1.equals(holdSm.selectedHead()),
                "V20-1D Holds unbroken Nukekubi head past tick 13 until gaze completes instead of premature abandon");
    }

    private static void testV21QuestChatTriggers() {
        var q = new QuestController();
        q.onChatMessage("SLAYER QUEST STARTED!", 1L);
        require(q.state() == QuestController.State.FARM, "V21-1 Quest starts in FARM");
        // Ignore Enderman Autopet swap & Miniboss spawn messages
        q.onChatMessage("§cAutopet §eequipped your §7[Lvl 100] §dEnderman§e! §a§lVIEW RULE", 30L);
        q.onChatMessage("SLAYER MINIBOSS! The Voidling Radical spawned!", 31L);
        require(q.state() == QuestController.State.FARM,
                "V21-1 Enderman Autopet & Miniboss chat keep FARM state: state=" + q.state());
        // Mid-farm non-Enderman Autopet rule (e.g., Ender Dragon on final kill) triggers SPAWN_PENDING
        q.onChatMessage("§cAutopet §eequipped your §7[Lvl 100] §6Ender Dragon§e! §a§lVIEW RULE", 35L);
        require(q.state() == QuestController.State.SPAWN_PENDING,
                "V21-1 Non-Enderman Autopet swap during FARM transitions to SPAWN_PENDING: state=" + q.state());
        // Live Hypixel "SLAYER BOSS! The Voidgloom Seraph IV spawned!" transitions to BOSS
        q.onChatMessage("SLAYER BOSS! The Voidgloom Seraph IV spawned!", 45L);
        require(q.state() == QuestController.State.BOSS,
                "V21-1 SLAYER BOSS! Voidgloom Seraph IV spawned transitions to BOSS: state=" + q.state());
    }

    private static void testV25SurvivalAndGaze() {
        // V25-A1: Off-axis Nukekubi head at HP=0.75 completes full 14 continuous gaze ticks without mid-gaze abort,
        // then weaves Syphon melee burst between heads; critical HP=0.35 gets 6t Florid rapid burst & rapid-drop trigger.
        var gSurvival = new SurvivalController();
        var gSm = new VoidgloomStateMachine(gSurvival, new Random(2501));
        var gAct = new MockCombatActions();
        gAct.aimAngle = 0.0;
        Head offAxisHead1 = new Head(HEAD_1, HeadStage.PRESENT, new Position(-6.0, 65.6, 0.0));
        Head offAxisHead2 = new Head(HEAD_2, HeadStage.PRESENT, new Position(6.0, 65.6, 0.0));
        boolean brokeAt14 = false;
        boolean sawBetweenBurst = false;
        // Start with context looking directly at head 1 (-X = yaw +90)
        for (int t = 1; t <= 22; t++) {
            gAct.attacks = 0;
            gSm.update(makeObs(t, Shield.CLEARED, 3, Radiation.ENDED, List.of(), List.of(offAxisHead1, offAxisHead2)),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, BOSS_POS, 90.0f, 0.0f, 0.75, false, 1), gAct);
            if (t == 15 && gSm.selectedHead().equals(HEAD_1)) brokeAt14 = true; // continuousGazeTicks hit 14 on t=15 (after t=1 WAND)
            if (t == 16 && gSm.selectedHead().equals(HEAD_2)) {
                brokeAt14 = true;
            }
            if (t >= 16 && HEAD_2.equals(gSm.selectedHead()) && gAct.attacks > 0) {
                sawBetweenBurst = true;
            }
        }
        require(brokeAt14 && sawBetweenBurst,
                "V25-A Nukekubi completes 14 continuous ticks without 8t self-sabotage and weaves Syphon between heads: broke="
                        + brokeAt14 + ", burst=" + sawBetweenBurst);

        // V25-A2: Critical HP < 0.38 allows 6-tick rapid Florid burst, rapid drop triggers proactive Florid,
        // and PostShield Soulcry NEVER defers healing at HP=0.48
        var fSurvival = new SurvivalController();
        var fAct = new MockCombatActions();
        require(fSurvival.update(1, 0.92, true, false, fAct) && fAct.used.equals(List.of(Item.WAND)),
                "V25-A2 Wand upkeep on tick 1");
        fAct.used.clear();
        require(fSurvival.update(5, 0.62, true, false, fAct) && fAct.used.equals(List.of(Item.FLORID)),
                "V25-A2 Rapid HP drop (0.92 -> 0.62) triggers proactive Florid before <0.50");
        fAct.used.clear();
        require(fSurvival.update(30, 0.35, true, false, fAct) && fAct.used.equals(List.of(Item.FLORID)),
                "V25-A2 Critical HP 0.35 triggers Florid");
        fAct.used.clear();
        require(!fSurvival.update(35, 0.35, true, false, fAct)
                        && fSurvival.update(36, 0.35, true, false, fAct) && fAct.used.equals(List.of(Item.FLORID)),
                "V25-A2 Critical HP (<0.38) shortens Florid cooldown to 6 ticks for rapid panic recovery");

        var deferSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2502));
        var deferAct = new MockCombatActions();
        deferSm.update(makeObs(1, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, BOSS_POS, 0, 0, 0.90, false, 1), deferAct);
        deferAct.used.clear();
        deferSm.update(makeObs(2, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, BOSS_POS, 0, 0, 0.48, false, 1), deferAct);
        require(deferAct.used.contains(Item.FLORID),
                "V25-A2 Low HP (0.48) immediately prioritizes Florid over post-shield Soulcry: used=" + deferAct.used);

        // V25-B: canJumpNow()==false on tick 40 does NOT lock out laser jump when grounded on tick 42
        var jSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2503));
        var jAct = new MockCombatActions();
        jAct.standJumpRad = true;
        jAct.canJump = false;
        jSm.update(makeObs(40, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0, 0, 1.0, true, 1), jAct);
        jAct.canJump = true;
        jAct.jump = false;
        jSm.update(makeObs(42, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0, 0, 1.0, true, 1), jAct);
        require(jAct.jump,
                "V25-B Airborne tick (canJumpNow=false) never locks out 10-tick laser jump cooldown once grounded");
    }

    private static void testV26SoulcryWhipTrackerAndSpacing() {
        // V26-A1: RADIATION_DEFENSE activates Katana Soulcry BEFORE Soul Whip for multiplied Syphon healing
        ModConfig cfg = ModConfig.getInstance();
        boolean prevSoulcry = cfg.useSoulcry;
        boolean prevCloak = cfg.useWitherCloak;
        try {
            cfg.useSoulcry = true;
            cfg.useWitherCloak = false;
            var whipSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2601));
            var whipAct = new MockCombatActions();
            whipAct.standJumpRad = true;
            whipAct.soulWhipLaser = true;
            whipAct.allowCloak = false;
            for (long t = 1; t <= 12; t++) {
                whipSm.update(makeObs(t, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                        new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0, 0, 1.0, false, 1), whipAct);
            }
            int firstKatanaIdx = whipAct.used.indexOf(Item.KATANA);
            int firstWhipIdx = whipAct.used.indexOf(Item.SOUL_WHIP);
            require(firstKatanaIdx >= 0 && firstWhipIdx > firstKatanaIdx,
                    "V26-A1 Laser Phase activates Katana Soulcry BEFORE using Soul Whip: used=" + whipAct.used);
        } finally {
            cfg.useSoulcry = prevSoulcry;
            cfg.useWitherCloak = prevCloak;
        }

        // V26-A2: FightTracker keeps Status.TRACKING past 45 ticks of label occlusion while locked boss body stays alive
        UUID sess = UUID.randomUUID();
        String playerName = "Tester26";
        var ft = new FightTracker(sess, playerName, 4);
        var bossBody = new Frame.Body(BOSS_ID, new Position(0, 64, 3.0), false, false);
        var ownLabels = List.of(
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 67.2, 3.0), Frame.LabelSource.ARMOR_STAND, "☠ Voidgloom Seraph IV 190M❤"),
                new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.9, 3.0), Frame.LabelSource.ARMOR_STAND, "Spawned by: " + playerName));
        ft.acceptLive(new Frame(Frame.VERSION, sess, 1L, playerName, List.of(bossBody), ownLabels, List.of()), false);
        var locked = ft.acceptLive(new Frame(Frame.VERSION, sess, 2L, playerName, List.of(bossBody), ownLabels, List.of()), false);
        require(locked.view().status() == Status.TRACKING, "V26-A2 FightTracker locks boss on tick 2");
        for (long t = 3L; t <= 55L; t++) {
            var obs = ft.acceptLive(new Frame(Frame.VERSION, sess, t, playerName, List.of(bossBody), List.of(), List.of()), false);
            require(obs.view().status() == Status.TRACKING && BOSS_ID.equals(obs.view().boss()),
                    "V26-A2 FightTracker preserves Status.TRACKING across 50+ ticks of label occlusion on tick=" + t);
        }

        // V26-D1: Shift-melee backpedal threshold raised to 2.55m (engageDist=3.0m) while holding sweet spot at 2.7m
        var backSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2602));
        var backAct = new MockCombatActions();
        backAct.meleeBackpedal = true;
        backSm.update(makeObs(1L, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 2.35), 0, 0, 1.0, false, 1), backAct);
        require(backAct.retreat && !backAct.forward,
                "V26-D1 Shift-melee initiates backpedal at 2.35m (<2.55m threshold)");
        backSm.update(makeObs(2L, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 2.70), 0, 0, 1.0, false, 1), backAct);
        require(!backAct.retreat && !backAct.forward,
                "V26-D1 Shift-melee holds sweet spot cleanly at 2.70m");
    }

    private static void testV27HitshieldLaserHubAndGlyphNav() {
        // V27-A: Round 2/3 inline "100 Hits" (hp == null) confirms Shield.ACTIVE after >2% melee burst drop (149M -> 140M)
        UUID sess27 = UUID.randomUUID();
        String p27 = "Tester27";
        var ft27 = new FightTracker(sess27, p27, 4);
        var body27 = List.of(new Frame.Body(BOSS_ID, new Position(0, 64, 3.0), false, false));
        var owner27 = new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.0, 3.0),
                Frame.LabelSource.ARMOR_STAND, "Spawned by: " + p27);
        var r1Hits = new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.5, 3.0),
                Frame.LabelSource.ARMOR_STAND, "☠ Voidgloom Seraph IV 100 Hits");
        var r1HpDmg = new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.5, 3.0),
                Frame.LabelSource.ARMOR_STAND, "☠ Voidgloom Seraph IV 149M❤");
        var r2InlineHits = new Frame.Label(UUID.randomUUID(), null, new Position(0, 66.5, 3.0),
                Frame.LabelSource.ARMOR_STAND, "☠ Voidgloom Seraph IV 98 Hits");
        ft27.acceptLive(new Frame(Frame.VERSION, sess27, 1L, p27, body27, List.of(owner27, r1Hits), List.of()), true);
        ft27.acceptLive(new Frame(Frame.VERSION, sess27, 2L, p27, body27, List.of(owner27, r1Hits), List.of()), true);
        ft27.acceptLive(new Frame(Frame.VERSION, sess27, 3L, p27, body27, List.of(owner27, r1HpDmg), List.of()), true);
        require(ft27.view().shield() == Shield.CLEARED, "V27-A Round 1 shield cleared at 149M");
        // Huge Ferocity hit jumps straight from 149M HP to inline "98 Hits" (hp == null) -> confirms ACTIVE by tick 5
        ft27.acceptLive(new Frame(Frame.VERSION, sess27, 4L, p27, body27, List.of(owner27, r2InlineHits), List.of()), true);
        var r2Confirmed = ft27.acceptLive(new Frame(Frame.VERSION, sess27, 5L, p27, body27, List.of(owner27, r2InlineHits), List.of()), true);
        require(r2Confirmed.view().shield() == Shield.ACTIVE && r2Confirmed.view().shieldRounds() == 2,
                "V27-A Round 2 inline Hits (hp == null) after 149M burst confirms Shield.ACTIVE: shield="
                        + r2Confirmed.view().shield() + ", rounds=" + r2Confirmed.view().shieldRounds());

        // V27-B1: STAND_AND_JUMP Laser Phase backs out cleanly when at 4.2m (< 5.0m safe hub standoff)
        var hubSm = new VoidgloomStateMachine(new SurvivalController(), new Random(2701));
        var hubAct = new MockCombatActions();
        hubAct.standJumpRad = true;
        hubSm.update(makeObs(10L, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 4.2), 0, 0, 1.0, false, 1), hubAct);
        require(hubAct.retreat && !hubAct.forward,
                "V27-B1 STAND_AND_JUMP Laser Phase backs out from 4.2m (<5.0m hub floor)");

        // V27-B2: LaserDodgeCalculator close-range hitbox angular half-width yields smaller ticksToImpact at 2.5m than 6.0m
        var calcClose = new LaserDodgeCalculator();
        var calcFar = new LaserDodgeCalculator();
        UUID gId = UUID.randomUUID();
        double radZero = 0.0;
        double radSixteen = Math.toRadians(16.0);
        var beamsZero = List.of(new LaserDodgeCalculator.BeamSegment(gId, new Position(0, 65.4, 0), new Position(10 * Math.cos(radZero), 65.4, 10 * Math.sin(radZero))));
        var beamsSixteen = List.of(new LaserDodgeCalculator.BeamSegment(gId, new Position(0, 65.4, 0), new Position(10 * Math.cos(radSixteen), 65.4, 10 * Math.sin(radSixteen))));
        Position bearTwentyFive = new Position(Math.cos(Math.toRadians(25.0)) * 2.5, 64.0, Math.sin(Math.toRadians(25.0)) * 2.5);
        Position bearSix = new Position(Math.cos(Math.toRadians(25.0)) * 6.0, 64.0, Math.sin(Math.toRadians(25.0)) * 6.0);
        calcClose.evaluate(bearTwentyFive, new Position(0, 64, 0), 3, 0.0, 4.0, beamsZero);
        var closeRes = calcClose.evaluate(bearTwentyFive, new Position(0, 64, 0), 3, 0.0, 4.0, beamsSixteen);
        calcFar.evaluate(bearSix, new Position(0, 64, 0), 3, 0.0, 4.0, beamsZero);
        var farRes = calcFar.evaluate(bearSix, new Position(0, 64, 0), 3, 0.0, 4.0, beamsSixteen);
        require(closeRes.minTicksToImpact() < farRes.minTicksToImpact(),
                "V27-B2 LaserDodgeCalculator triggers earlier at close 2.5m via hitbox half-width: close="
                        + closeRes.minTicksToImpact() + ", far=" + farRes.minTicksToImpact());

        // V27-C1: YangGlyphNavigator backs out of inner laser hub during holdForSafeWarp & breaks warp aim stall after 5t
        var nav27 = new YangGlyphNavigator();
        var hubNavAct = new MockCombatActions() {
            boolean backHub = true;
            boolean directClear = false;
            @Override public boolean canTeleportToGlyph(Position destination) { return false; }
            @Override public boolean shouldHoldForLaserSafeWarp(Position destination, long ticksRemaining) { return true; }
            @Override public boolean shouldBackOutOfLaserHub() { return backHub; }
            @Override public boolean glyphDirectWalkClear(Position destination) { return directClear; }
        };
        Glyph farGlyph = new Glyph(GLYPH_ID, GlyphStage.LANDED, new Position(8, 64, 8), 90L);
        nav27.update(farGlyph, new Position(0, 64, 0), 10L, true, true, false, hubNavAct);
        require(hubNavAct.retreat && !hubNavAct.forward,
                "V27-C1 YangGlyphNavigator backs out of inner laser hub while holding for safe warp");
        var stallNav = new YangGlyphNavigator();
        var stallAct = new MockCombatActions();
        stallAct.aimAngle = 25.0; // outside 14 deg glyphWarpAimReady
        stallAct.clear = true;
        var directWalkFalseAct = new MockCombatActions() {
            @Override public boolean glyphDirectWalkClear(Position destination) { return false; }
        };
        directWalkFalseAct.aimAngle = 25.0;
        directWalkFalseAct.clear = true;
        for (long t = 1; t <= 6; t++) {
            directWalkFalseAct.paths = 0;
            stallNav.update(farGlyph, new Position(0, 64, 0), t, true, true, false, directWalkFalseAct);
        }
        require(directWalkFalseAct.paths >= 1,
                "V27-C1 YangGlyphNavigator breaks warp aim stall after 5t and routes safely: paths=" + directWalkFalseAct.paths);
    }

    private static void testV28CombatHumanizationAndSurvival() {
        // 1. SurvivalController 0.18 rapid-drop Florid trigger while preserving 120-tick Wand cooldown
        var s28 = new SurvivalController();
        var s28Act = new MockCombatActions();
        require(s28.update(1, 0.81, true, false, s28Act) && s28Act.used.equals(List.of(Item.WAND)),
                "V28 Survival casts Wand on tick 1");
        s28Act.used.clear();
        // Drop 0.81 -> 0.62 (0.19 >= 0.18) triggers proactive Florid
        require(s28.update(5, 0.62, true, false, s28Act) && s28Act.used.equals(List.of(Item.FLORID)),
                "V28 Survival triggers proactive Florid on 0.19 (>=0.18) rapid HP drop");
        s28Act.used.clear();
        require(!s28.update(120, 0.90, true, false, s28Act),
                "V28 Wand respects exact 120-tick cooldown (1 + 120 = 121)");
        require(s28.update(121, 0.90, true, false, s28Act) && s28Act.used.equals(List.of(Item.WAND)),
                "V28 Wand recasts cleanly at tick 121");

        // 2. Nukekubi gaze resilience (10.5 deg wobble decays -2 instead of hard reset; LoS loss hard-resets)
        var g28Sm = new VoidgloomStateMachine(new SurvivalController(), new Random(2801));
        var g28Act = new MockCombatActions();
        Head headA = new Head(HEAD_1, HeadStage.PRESENT, new Position(0, 65.6, 5.0));
        Head headB = new Head(HEAD_2, HeadStage.PRESENT, new Position(5.0, 65.6, 0.0));
        for (int t = 1; t <= 6; t++) {
            g28Sm.update(makeObs(t, Shield.CLEARED, 2, Radiation.ENDED, List.of(), List.of(headA, headB)),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, BOSS_POS, 0.0f, 0.0f, 1.0, false, 1), g28Act);
        }
        require(g28Sm.continuousGazeTicks() == 6,
                "V28 Gaze builds 6 continuous ticks: got=" + g28Sm.continuousGazeTicks());
        g28Sm.update(makeObs(7, Shield.CLEARED, 2, Radiation.ENDED, List.of(), List.of(headA, headB)),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, BOSS_POS, 10.5f, 0.0f, 1.0, false, 1), g28Act);
        require(g28Sm.continuousGazeTicks() == 4,
                "V28 Brief 10.5 deg wobble decays continuousGazeTicks to 4 instead of wiping to 0: got="
                        + g28Sm.continuousGazeTicks());
        g28Act.clear = false;
        g28Sm.update(makeObs(8, Shield.CLEARED, 2, Radiation.ENDED, List.of(), List.of(headA, headB)),
                new VoidgloomStateMachine.Context(ORIGIN, EYE, BOSS_POS, 0.0f, 0.0f, 1.0, false, 1), g28Act);
        require(g28Sm.continuousGazeTicks() == 0,
                "V28 Line-of-sight loss still hard-resets continuousGazeTicks to 0: got=" + g28Sm.continuousGazeTicks());

        // 3. Terminator hitshield respects >=5-tick spacing with non-robotic cadence
        var t28Sm = new VoidgloomStateMachine(new SurvivalController(), new Random(2802));
        List<Long> shotTicks = new ArrayList<>();
        for (long t = 1; t <= 40; t++) {
            var t28Act = new MockCombatActions();
            t28Act.termShield = true;
            t28Act.summonShield = false;
            t28Sm.update(makeObs(t, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()),
                    new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0.0f, 0.0f, 1.0, false, 1),
                    t28Act);
            if (t28Act.used.contains(Item.TERMINATOR)) {
                shotTicks.add(t);
            }
        }
        require(shotTicks.size() >= 4, "V28 Terminator fires reliably at 6.0m: shots=" + shotTicks);
        for (int i = 1; i < shotTicks.size(); i++) {
            long gap = shotTicks.get(i) - shotTicks.get(i - 1);
            require(gap >= 5 && gap <= 6, "V28 Terminator shot spacing is 5-6 ticks: gap=" + gap);
        }

        // 4. StochasticInputEngine hitshield CPS faster than melee DPS while staying within 7-8 CPS envelope
        var in28 = new StochasticInputEngine(new Random(2803));
        long sumShield = 0;
        long sumDps = 0;
        for (int i = 0; i < 1000; i++) {
            long s = in28.combatClickIntervalMs(true);
            long d = in28.combatClickIntervalMs(false);
            require(s >= 111 && s <= 166 && d >= 111 && d <= 166,
                    "V28 Click intervals remain strictly inside 111-166ms");
            sumShield += s;
            sumDps += d;
        }
        double meanShield = sumShield / 1000.0;
        double meanDps = sumDps / 1000.0;
        require(meanShield < meanDps && meanShield >= 125.0 && meanDps <= 142.85,
                "V28 Hitshield CPS is faster than DPS while staying inside 7-8 CPS: shieldMs="
                        + meanShield + ", dpsMs=" + meanDps);

        // 5. YangGlyphNavigator preserves holdForSafeWarp when allowWarp=false (Florid/Wand tick)
        // and completes tick-2 Etherwarp when Shift was already primed even if laserJump activates
        var navSafe = new YangGlyphNavigator();
        var holdOnHealAct = new MockCombatActions() {
            @Override public boolean canTeleportToGlyph(Position destination) { return true; }
            @Override public boolean shouldHoldForLaserSafeWarp(Position destination, long ticksRemaining) { return true; }
            @Override public boolean shouldBackOutOfLaserHub() { return true; }
        };
        Glyph farNavGlyph = new Glyph(GLYPH_ID, GlyphStage.LANDED, new Position(8, 64, 8), 90L);
        navSafe.update(farNavGlyph, new Position(0, 64, 0), 10L, false, false, false, holdOnHealAct);
        require(holdOnHealAct.retreat && !holdOnHealAct.forward && holdOnHealAct.paths == 0,
                "V28 YangGlyphNavigator holds for safe laser warp instead of walking into beams when allowWarp=false");

        var navPrimed = new YangGlyphNavigator();
        var primedAct = new MockCombatActions() {
            @Override public boolean isGlyphShiftPrimed() { return true; }
        };
        navPrimed.update(farNavGlyph, new Position(0, 64, 0), 11L, true, false, true, primedAct);
        require(primedAct.used.contains(Item.TELEPORT),
                "V28 YangGlyphNavigator finishes tick-2 Etherwarp when Shift is primed even if laserJump triggers");

        // 6. Combined Safe + Fast Yang Glyph caps holdForSafeWarp at 8 ticks, pre-arms warp, and guards in-flight ping
        var navCap = new YangGlyphNavigator();
        int[] prepCalls = { 0 };
        var capAct = new MockCombatActions() {
            @Override public boolean canTeleportToGlyph(Position destination) { return false; }
            @Override public boolean shouldHoldForLaserSafeWarp(Position destination, long ticksRemaining) { return true; }
            @Override public void prepareGlyphWarp(Position destination) { prepCalls[0]++; }
        };
        Glyph capGlyph = new Glyph(UUID.randomUUID(), GlyphStage.LANDED, new Position(12, 64, 0), 90L);
        for (long t = 1L; t <= 8L; t++) {
            capAct.forward = false;
            capAct.paths = 0;
            navCap.update(capGlyph, new Position(0, 64, 0), t, true, false, false, capAct);
            require(!capAct.forward && capAct.paths == 0,
                    "V29 Safe+Fast holds and prepares AOTV during brief laser block tick=" + t);
        }
        require(prepCalls[0] == 8, "V29 Safe+Fast pre-arms AOTV + Shift while waiting for laser to clear");
        capAct.forward = false;
        navCap.update(capGlyph, new Position(0, 64, 0), 9L, true, false, false, capAct);
        require(capAct.forward,
                "V29 Safe+Fast stops freezing after 8-tick safe-hold cap and advances toward glyph");

        var navFlight = new YangGlyphNavigator();
        var flightAct = new MockCombatActions() {
            @Override public boolean isGlyphWarpInFlight(long tick) { return true; }
        };
        navFlight.update(capGlyph, new Position(0, 64, 0), 10L, true, false, false, flightAct);
        require(!flightAct.forward && !flightAct.retreat && flightAct.paths == 0,
                "V29 In-flight Etherwarp ping guard prevents sprinting past beacon before server teleport lands");

        // V30: Laser Phase suppresses Soul Whip when boss LoS is blocked and strafes to recover sight, then resumes Soul Whip once clear
        ModConfig cfg30 = ModConfig.getInstance();
        boolean prevWhip30 = cfg30.useSoulWhipInLaser;
        boolean prevSoulcry30 = cfg30.useSoulcry;
        boolean prevCloak30 = cfg30.useWitherCloak;
        try {
            cfg30.useSoulWhipInLaser = true;
            cfg30.useSoulcry = false;
            cfg30.useWitherCloak = false;
            var laserLosSm = new VoidgloomStateMachine(new SurvivalController(), new Random(3001));
            var laserLosAct = new MockCombatActions();
            laserLosAct.standJumpRad = true;
            laserLosAct.soulWhipLaser = true;
            laserLosAct.allowCloak = false;
            laserLosAct.clear = false;
            boolean sawOrbitRecovery = false;
            for (long t = 1L; t <= 8L; t++) {
                laserLosAct.orbit = false;
                laserLosSm.update(makeObs(t, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                        new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0.0f, 0.0f, 1.0, false, 1),
                        laserLosAct);
                if (laserLosAct.orbit) sawOrbitRecovery = true;
            }
            require(!laserLosAct.used.contains(Item.SOUL_WHIP) && sawOrbitRecovery,
                    "V30 Laser Phase suppresses Soul Whip when boss is occluded and requests orbit recovery: used="
                            + laserLosAct.used + ", orbit=" + sawOrbitRecovery);
            laserLosAct.clear = true;
            for (long t = 9L; t <= 16L; t++) {
                laserLosAct.orbit = false;
                laserLosSm.update(makeObs(t, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                        new VoidgloomStateMachine.Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0.0f, 0.0f, 1.0, false, 1),
                        laserLosAct);
            }
            require(laserLosAct.used.contains(Item.SOUL_WHIP) && !laserLosAct.orbit,
                    "V30 Laser Phase resumes Soul Whip and stops strafing once clearSight(boss) is restored");
        } finally {
            cfg30.useSoulWhipInLaser = prevWhip30;
            cfg30.useSoulcry = prevSoulcry30;
            cfg30.useWitherCloak = prevCloak30;
        }
    }

    private static void testV32Fixes() {
        // V32-A1: QuestController.parseSidebar handles k/m/b suffixes and decimals without false BOSS_READY on mid-quest re-enable
        require(QuestController.parseSidebar(List.of("Slayer Quest", "Voidgloom Seraph IV", "(550/22k) Combat XP"))
                        == QuestController.SidebarStatus.FARMING_VOIDGLOOM_IV,
                "V32-A1 (550/22k) Combat XP parses as FARMING_VOIDGLOOM_IV instead of BOSS_READY");
        require(QuestController.parseSidebar(List.of("Slayer Quest", "Voidgloom Seraph IV", "(1,200/22k) Combat XP"))
                        == QuestController.SidebarStatus.FARMING_VOIDGLOOM_IV,
                "V32-A1 (1,200/22k) Combat XP parses as FARMING_VOIDGLOOM_IV");
        require(QuestController.parseSidebar(List.of("Slayer Quest", "Voidgloom Seraph IV", "(1.5k/22k) Combat XP"))
                        == QuestController.SidebarStatus.FARMING_VOIDGLOOM_IV,
                "V32-A1 (1.5k/22k) Combat XP parses as FARMING_VOIDGLOOM_IV");
        require(QuestController.parseSidebar(List.of("Slayer Quest", "Voidgloom Seraph IV", "(0/22k) Combat XP"))
                        == QuestController.SidebarStatus.FARMING_VOIDGLOOM_IV,
                "V32-A1 (0/22k) Combat XP parses as FARMING_VOIDGLOOM_IV");
        require(QuestController.parseSidebar(List.of("Slayer Quest", "Voidgloom Seraph IV", "(22k/22k) Combat XP"))
                        == QuestController.SidebarStatus.BOSS_READY,
                "V32-A1 (22k/22k) Combat XP parses as BOSS_READY");
        require(QuestController.parseSidebar(List.of("Slayer Quest", "Voidgloom Seraph IV", "(5,000/5,000) Combat XP"))
                        == QuestController.SidebarStatus.BOSS_READY,
                "V32-A1 (5,000/5,000) Combat XP parses as BOSS_READY");

        // V32-A2: WINDOW_ELAPSED glyph stays active up to deadline+65 while isGlyphBlockStillPresent == true
        var smGlyphWindow = new VoidgloomStateMachine(new SurvivalController(), new Random(3201));
        boolean[] beaconPresent = { true };
        var glyphWinAct = new MockCombatActions() {
            @Override public boolean isGlyphBlockStillPresent(Position pos) { return beaconPresent[0]; }
        };
        Glyph expiredBlockStillLive = new Glyph(GLYPH_ID, GlyphStage.WINDOW_ELAPSED, new Position(8, 64, 0), 65L);
        smGlyphWindow.update(makeObs(75L, Shield.CLEARED, 1, Radiation.ENDED, List.of(expiredBlockStillLive), List.of()),
                CONTEXT, glyphWinAct);
        require(smGlyphWindow.state() == VoidgloomStateMachine.State.GLYPH_EVASION,
                "V32-A2 WINDOW_ELAPSED glyph remains in GLYPH_EVASION when physical beacon still exists: state="
                        + smGlyphWindow.state());
        beaconPresent[0] = false;
        smGlyphWindow.update(makeObs(76L, Shield.CLEARED, 1, Radiation.ENDED, List.of(expiredBlockStillLive), List.of()),
                CONTEXT, glyphWinAct);
        require(smGlyphWindow.state() != VoidgloomStateMachine.State.GLYPH_EVASION,
                "V32-A2 Leaves GLYPH_EVASION once physical beacon disappears past deadline: state="
                        + smGlyphWindow.state());

        // V32-A3: Foreign laser (laserAtPlayerAltitude == true with Radiation.ENDED) jumps in HITSHIELD_BURST, DPS_ENGAGE, GLYPH_EVASION
        Context foreignLaserCtx = new Context(ORIGIN, EYE, new Position(0, 64, 2.5), 0.0f, 0.0f, 1.0, true, 1);

        var smShieldJump = new VoidgloomStateMachine(new SurvivalController(), new Random(3202));
        var shieldJumpAct = new MockCombatActions();
        shieldJumpAct.standJumpRad = true;
        smShieldJump.update(makeObs(1L, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()), foreignLaserCtx, shieldJumpAct);
        require(smShieldJump.state() == VoidgloomStateMachine.State.HITSHIELD_BURST && shieldJumpAct.jump,
                "V32-A3 Jumps over foreign sweeping beam at player altitude in HITSHIELD_BURST: state="
                        + smShieldJump.state() + ", jump=" + shieldJumpAct.jump);

        var smDpsJump = new VoidgloomStateMachine(new SurvivalController(), new Random(3203));
        var dpsJumpAct = new MockCombatActions();
        dpsJumpAct.standJumpRad = true;
        smDpsJump.update(makeObs(1L, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()), foreignLaserCtx, dpsJumpAct);
        require(smDpsJump.state() == VoidgloomStateMachine.State.DPS_ENGAGE && dpsJumpAct.jump,
                "V32-A3 Jumps over foreign sweeping beam at player altitude in DPS_ENGAGE: state="
                        + smDpsJump.state() + ", jump=" + dpsJumpAct.jump);

        var smGlyphJump = new VoidgloomStateMachine(new SurvivalController(), new Random(3204));
        var glyphJumpAct = new MockCombatActions();
        glyphJumpAct.standJumpRad = true;
        glyphJumpAct.allowGlyphTp = false;
        Glyph farLiveGlyph = new Glyph(GLYPH_ID, GlyphStage.LANDED, new Position(10, 64, 0), 80L);
        smGlyphJump.update(makeObs(10L, Shield.CLEARED, 1, Radiation.ENDED, List.of(farLiveGlyph), List.of()),
                foreignLaserCtx, glyphJumpAct);
        require(smGlyphJump.state() == VoidgloomStateMachine.State.GLYPH_EVASION && glyphJumpAct.jump,
                "V32-A3 Jumps over foreign sweeping beam at player altitude in GLYPH_EVASION: state="
                        + smGlyphJump.state() + ", jump=" + glyphJumpAct.jump);

        // V32/V33-A4: NUKEKUBI_GAZE weaves Drain hits ONLY when Vitality is low/needed (no removed Syphon),
        // stays focused on head while Florid handles HP when Vitality is plentiful, and finishes <=8M boss
        List<Head> oneHead = List.of(new Head(HEAD_1, HeadStage.PRESENT, new Position(3.0, 66.5, -1.0)));
        Context closeBossCtx = new Context(ORIGIN, EYE, new Position(0, 64, 2.5), 0.0f, 0.0f, 0.28, false, 1);
        var smLowVitGaze = new VoidgloomStateMachine(new SurvivalController(), new Random(3205));
        var lowVitGazeAct = new MockCombatActions() {
            @Override public boolean needsDrainVitality() { return true; }
            @Override public boolean canAffordFlorid() { return false; }
        };
        for (long t = 10L; t <= 14L; t++) {
            smLowVitGaze.update(makeObs(t, Shield.CLEARED, 1, Radiation.ENDED, List.of(), oneHead), closeBossCtx, lowVitGazeAct);
        }
        require(lowVitGazeAct.attacks > 0,
                "V33-A4 NUKEKUBI_GAZE weaves Drain hits when Vitality is depleted: attacks=" + lowVitGazeAct.attacks);

        var smRichVitGaze = new VoidgloomStateMachine(new SurvivalController(), new Random(3305));
        var richVitGazeAct = new MockCombatActions() {
            @Override public boolean needsDrainVitality() { return false; }
            @Override public boolean canAffordFlorid() { return true; }
        };
        for (long t = 10L; t <= 14L; t++) {
            smRichVitGaze.update(makeObs(t, Shield.CLEARED, 1, Radiation.ENDED, List.of(), oneHead), closeBossCtx, richVitGazeAct);
        }
        require(richVitGazeAct.used.contains(Item.FLORID) && richVitGazeAct.attacks == 0,
                "V33-A4 Without Syphon, plentiful Vitality heals via Florid without breaking head gaze: used="
                        + richVitGazeAct.used + ", attacks=" + richVitGazeAct.attacks);

        Context fullHpBossCtx = new Context(ORIGIN, EYE, new Position(0, 64, 2.5), 0.0f, 0.0f, 0.90, false, 1);
        var smFinishGaze = new VoidgloomStateMachine(new SurvivalController(), new Random(3206));
        var finishGazeAct = new MockCombatActions();
        for (long t = 10L; t <= 14L; t++) {
            Observation lowBossObs = new Observation(
                    new View(Status.TRACKING, BOSS_ID, t, 6_000_000L, 200, Shield.CLEARED, 0, 1,
                            false, Radiation.ENDED, 1, false, false, false, true, true, List.of(), oneHead),
                    Map.of(), false);
            smFinishGaze.update(lowBossObs, fullHpBossCtx, finishGazeAct);
        }
        require(finishGazeAct.attacks > 0,
                "V32/V33-A4 NUKEKUBI_GAZE finishes <=8M HP boss instead of stalling staring at head: attacks="
                        + finishGazeAct.attacks);

        // V32-A5: Terminator dead-pocket weave triggers within <=2 ticks when wall-trapped at dist=1.4
        var smTermPocket = new VoidgloomStateMachine(new SurvivalController(), new Random(3207));
        var termPocketAct = new MockCombatActions() {
            @Override public boolean isWallTrapped() { return true; }
        };
        termPocketAct.termShield = true;
        termPocketAct.summonShield = false;
        Context pocketCtx = new Context(ORIGIN, EYE, new Position(0, 64, 1.4), 0.0f, 0.0f, 1.0, false, 1);
        for (long t = 1L; t <= 2L; t++) {
            smTermPocket.update(makeObs(t, Shield.ACTIVE, 1, Radiation.ENDED, List.of(), List.of()), pocketCtx, termPocketAct);
        }
        require(termPocketAct.attacks > 0,
                "V32-A5 Wall-trapped Terminator dead pocket weaves Katana strike within <=2 ticks: attacks=" + termPocketAct.attacks);

        // V32-A6: YangGlyphNavigator closeTouchArrival stops walking & elevated +1 live beacon Etherwarps without Jump-Boost overshoot
        var navClose = new YangGlyphNavigator();
        var closeAct = new MockCombatActions() {
            @Override public boolean isGlyphBlockStillPresent(Position pos) { return true; }
        };
        Glyph closeLiveGlyph = new Glyph(GLYPH_ID, GlyphStage.LANDED, new Position(1, 64, 0), 60L);
        navClose.update(closeLiveGlyph, new Position(0.55, 64.0, 0.5), 10L, false, false, false, closeAct);
        require(!closeAct.forward && !closeAct.jump,
                "V32-A6 closeTouchArrival stops walking/jumping once within 1.25m of live beacon: fwd="
                        + closeAct.forward + ", jump=" + closeAct.jump);

        var navElevated = new YangGlyphNavigator();
        boolean[] elevPrimed = { false };
        var elevAct = new MockCombatActions() {
            @Override public boolean isGlyphBlockStillPresent(Position pos) { return true; }
            @Override public Position resolveGlyphWarpTarget(Position destination) { return destination; }
            @Override public void prepareGlyphWarp(Position destination) { elevPrimed[0] = true; }
            @Override public boolean isGlyphShiftPrimed() { return elevPrimed[0]; }
        };
        Glyph elevGlyph = new Glyph(GLYPH_ID, GlyphStage.LANDED, new Position(2.0, 65.0, 0.0), 60L);
        navElevated.update(elevGlyph, ORIGIN, 10L, true, false, false, elevAct);
        boolean jumpTick1 = elevAct.jump;
        elevAct.jump = false;
        navElevated.update(elevGlyph, ORIGIN, 11L, true, false, false, elevAct);
        require(!jumpTick1 && !elevAct.jump && elevAct.used.contains(Item.TELEPORT),
                "V32-A6 Elevated +1 live beacon with warp target Etherwarps instead of Jump-Boost overshoot: jump1="
                        + jumpTick1 + ", jump2=" + elevAct.jump + ", used=" + elevAct.used);

        // V41: Urgent Yang Glyph (ticksRemaining <= 65, horiz > 3.5) primes/warps even when laserJump=true
        var navUrgentAir = new YangGlyphNavigator();
        boolean[] airPrimed = { false };
        var airAct = new MockCombatActions() {
            @Override public Position resolveGlyphWarpTarget(Position destination) { return destination; }
            @Override public void prepareGlyphWarp(Position destination) { airPrimed[0] = true; }
            @Override public boolean isGlyphShiftPrimed() { return airPrimed[0]; }
        };
        Glyph urgentAirGlyph = new Glyph(UUID.randomUUID(), GlyphStage.LANDED, new Position(10, 64, 0), 70L);
        navUrgentAir.update(urgentAirGlyph, ORIGIN, 10L, true, false, true, airAct);
        require(!airAct.jump && airAct.used.contains(Item.TELEPORT),
                "V41 Urgent Yang Glyph (60t remaining) Etherwarps even with laserJump active: jump="
                        + airAct.jump + ", used=" + airAct.used);
    }

    private static void testV46SurvivalAndSafetyFixes() {
        // V46-A: Laser Ragnarock blocks unsafe starts (horizDist < 4.8 or !safeToStartRagnarockLaser)
        var smRag = new VoidgloomStateMachine(new SurvivalController(), new Random(4601L));
        boolean[] ragLaserSafe = { true };
        var ragAct = new MockCombatActions() {
            @Override public boolean crimsonMeleeMode() { return true; }
            @Override public boolean standAndJumpRadiation() { return true; }
            @Override public boolean useRagnarockInLaser() { return true; }
            @Override public boolean safeToStartRagnarockLaser() { return ragLaserSafe[0]; }
        };
        Context tooCloseCtx = new Context(ORIGIN, EYE, new Position(0, 64, 4.2), 0f, 0f, 0.70, false, 1);
        for (long t = 1L; t <= 25L; t++) {
            smRag.update(makeObs(t, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()), tooCloseCtx, ragAct);
        }
        require(!ragAct.used.contains(Item.RAGNAROCK),
                "V46-A Ragnarock blocked at 4.2m inside laser ring: used=" + ragAct.used);

        ragLaserSafe[0] = false;
        Context safeDistCtx = new Context(ORIGIN, EYE, new Position(0, 64, 5.4), 0f, 0f, 0.70, false, 1);
        smRag.update(makeObs(26L, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()), safeDistCtx, ragAct);
        require(!ragAct.used.contains(Item.RAGNAROCK),
                "V46-A Ragnarock blocked when safeToStartRagnarockLaser() is false: used=" + ragAct.used);

        ragLaserSafe[0] = true;
        smRag.update(makeObs(27L, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()), safeDistCtx, ragAct);
        require(ragAct.used.contains(Item.RAGNAROCK),
                "V46-A Ragnarock starts cleanly once distance >= 5.0m and laser start is safe: used=" + ragAct.used);

        // V46-B: Laser phase-lock break strafe fires during active jump when shouldStrafeToBreakLaserPhaseLock is true
        var smPhaseLock = new VoidgloomStateMachine(new SurvivalController(), new Random(4602L));
        var phaseLockAct = new MockCombatActions() {
            @Override public boolean crimsonMeleeMode() { return true; }
            @Override public boolean standAndJumpRadiation() { return true; }
            @Override public boolean shouldStrafeToBreakLaserPhaseLock() { return true; }
        };
        Context imminentLaserCtx = new Context(ORIGIN, EYE, new Position(0, 64, 6.0), 0f, 0f, 0.70, true, -1);
        smPhaseLock.update(makeObs(1L, Shield.CLEARED, 1, Radiation.ACTIVE, List.of(), List.of()),
                imminentLaserCtx, phaseLockAct);
        require(phaseLockAct.jump && phaseLockAct.orbit && phaseLockAct.direction == -1,
                "V46-B Phase-lock laser jump enables strafe in laserDirection: jump="
                        + phaseLockAct.jump + ", orbit=" + phaseLockAct.orbit + ", dir=" + phaseLockAct.direction);

        // V46-C: DPS low-HP crimson recovery without Florid widens melee reach (<30%) and kiting (<22% with hysteresis)
        var smDpsLow = new VoidgloomStateMachine(new SurvivalController(), new Random(4603L));
        var dpsLowAct = new MockCombatActions() {
            @Override public boolean crimsonMeleeMode() { return true; }
            @Override public boolean canAffordFlorid() { return false; }
        };
        dpsLowAct.meleeBackpedal = true;
        Context warnHpCtx = new Context(ORIGIN, EYE, new Position(0, 64, 3.0), 0f, 0f, 0.25, false, 1);
        smDpsLow.update(makeObs(1L, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()), warnHpCtx, dpsLowAct);
        require(dpsLowAct.retreat && !dpsLowAct.forward,
                "V46-C DPS <30% HP without Florid widens backpedal reach at 3.0m: ret="
                        + dpsLowAct.retreat + ", fwd=" + dpsLowAct.forward);

        Context critHpCtx = new Context(ORIGIN, EYE, new Position(0, 64, 4.0), 0f, 0f, 0.20, false, 1);
        smDpsLow.update(makeObs(2L, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()), critHpCtx, dpsLowAct);
        require(dpsLowAct.retreat && !dpsLowAct.forward,
                "V46-C DPS <22% HP without Florid triggers critical disengage at 4.0m: ret="
                        + dpsLowAct.retreat + ", fwd=" + dpsLowAct.forward);

        Context midRecovCtx = new Context(ORIGIN, EYE, new Position(0, 64, 4.0), 0f, 0f, 0.27, false, 1);
        smDpsLow.update(makeObs(5L, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()), midRecovCtx, dpsLowAct);
        require(dpsLowAct.retreat && !dpsLowAct.forward,
                "V46-C Hysteresis keeps low-HP DPS recovery active at 27% HP until >= 32%: ret="
                        + dpsLowAct.retreat + ", fwd=" + dpsLowAct.forward);

        Context recoveredCtx = new Context(ORIGIN, EYE, new Position(0, 64, 4.0), 0f, 0f, 0.34, false, 1);
        smDpsLow.update(makeObs(6L, Shield.CLEARED, 1, Radiation.ENDED, List.of(), List.of()), recoveredCtx, dpsLowAct);
        require(!dpsLowAct.retreat,
                "V46-C Low-HP DPS recovery exits once HP >= 32% at 4.0m: ret=" + dpsLowAct.retreat);
        System.out.println("PASS V46 Laser Ragnarock guard, phase-lock strafe & low-HP DPS recovery checks");
    }

    private static Observation makeObs(long tick, Shield shield, int round, Radiation rad, List<Glyph> glyphs, List<Head> heads) {
        return new Observation(new View(Status.TRACKING, BOSS_ID, tick, 70_000_000L, 200, shield,
                shield == Shield.ACTIVE ? 100 : 0, round, false, rad, 1, false, false, false, true, true, glyphs, heads),
                Map.of(), false);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("REGRESSION CHECK FAILED: " + message);
    }

    private static final class MockSafetyActions implements FailsafeController.Actions {
        @Override public void halt() { }
        @Override public void clearInputs() { }
        @Override public void deflect(UUID entity, double degrees) { }
        @Override public void idle(FailsafeController.Idle behavior, long durationMs) { }
        @Override public void command(String command) { }
        @Override public boolean connected() { return true; }
        @Override public void disconnect() { }
        @Override public void notifyUser(String message) { }
    }

    private static class MockCombatActions implements VoidgloomStateMachine.Actions {
        final List<Item> used = new ArrayList<>();
        boolean clear = true;
        boolean termShield = false;
        boolean summonShield = true;
        boolean standJumpRad = false;
        boolean explosiveArrows = true;
        boolean meleeBackpedal = false;
        boolean fireVeilDps = false;
        boolean soulWhipLaser = false;
        boolean allowCloak = true;
        boolean allowGlyphTp = true;
        boolean canJump = true;
        double aotvMin = Double.POSITIVE_INFINITY;
        double aimAngle = 0.0;
        boolean forward, retreat, orbit, jump;
        int direction, paths, attacks, holdTermCalls;
        double aimedY = Double.NaN;
        @Override public void holdTerminator() { holdTermCalls++; }
        @Override public boolean canJumpNow() { return canJump; }
        @Override public boolean use(Item item) {
            if (item == Item.WITHER_CLOAK && !allowCloak) return false;
            used.add(item);
            return true;
        }
        @Override public double aim(Position point) { aimedY = point.y(); return aimAngle; }
        @Override public boolean clearSight(Position point) { return clear; }
        @Override public boolean canTeleportToGlyph(Position destination) { return allowGlyphTp; }
        @Override public double bossAotvMinDistance() { return aotvMin; }
        @Override public void move(boolean f, boolean r, boolean o, boolean j) { forward = f; retreat = r; orbit = o; jump = j; }
        @Override public void pathTo(Position point) { paths++; }
        @Override public void cancelPath() { }
        @Override public void attack(boolean shield) { attacks++; }
        @Override public void orbitDirection(int dir) { direction = dir; }
        @Override public boolean useTerminatorForShield() { return termShield; }
        @Override public boolean useSummonsForShield() { return summonShield; }
        @Override public boolean standAndJumpRadiation() { return standJumpRad; }
        @Override public boolean terminatorHasExplosiveArrows() { return explosiveArrows; }
        @Override public boolean canBackpedalInMelee() { return meleeBackpedal; }
        @Override public boolean useFireVeilDps() { return fireVeilDps; }
        @Override public boolean useSoulWhipInLaser() { return soulWhipLaser; }
    }
}
