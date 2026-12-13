package local.voidgloom.fabric;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import local.voidgloom.config.ModConfig;
import local.voidgloom.core.Frame.Position;
import local.voidgloom.fabric.kinematics.HumanAimEngine;
import local.voidgloom.gui.HudEditScreen;
import local.voidgloom.gui.ModNotificationHud;
import local.voidgloom.gui.SkyblockerConfigBridge;
import local.voidgloom.gui.VoidgloomConfigScreen;
import local.voidgloom.safety.FailsafeController;
import local.voidgloom.safety.WatchdogDetector;
import local.voidgloom.render.WorldVisualRenderer;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ConfigAndVisualsChecks {
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        testConfigDefaultsAndNormalization();
        testConfigJsonRoundtrip();
        testStaffDetectionAndFailsafeSuspicious();
        testVisualsCoordinateMath();
        testV3SafetyOptionsAndActions();
        testV3VisualGeometryAndResponsiveTabs();
        testV4SmoothTrackingAndSkyblockerBridge();
        testV17VisualGroundAlignmentAndNotifications();
        System.out.println("PASS ModConfig defaults, normalization, GSON serialization and file persistence");
        System.out.println("PASS Staff rank prefix heuristics and Tier 1 Suspicious idle deflection");
        System.out.println("PASS 3D in-world ESP coordinate math, camera offsets and AABB inflation");
        System.out.println("PASS V3 safety options, abort actions, ESP geometry builders and 4-tab layout");
        System.out.println("PASS V4 smooth small-angle tracking and Skyblocker Dandelion config UI builder");
        System.out.println("PASS V17 destination ground alignment, 3D target brackets, and notification HUD");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void testConfigDefaultsAndNormalization() {
        ModConfig config = new ModConfig();
        require(!config.macroEnabled, "macroEnabled defaults to false");
        require(config.farmZealots, "farmZealots defaults to true");
        require(config.targetMinibosses, "targetMinibosses defaults to true");
        require(config.farmWeaponSlot == 0, "farmWeaponSlot defaults to 0");
        require(config.bossWeaponSlot == 0, "bossWeaponSlot defaults to 0");

        require(config.useSoulcry, "useSoulcry defaults to true");
        require(config.useSummons, "useSummons defaults to true");
        require(config.useAote, "useAote defaults to true");
        require(Math.abs(config.aimSpeedMultiplier - 1.0) < 1e-6, "aimSpeedMultiplier defaults to 1.0");
        require(config.gazeFocusTicks == 14, "gazeFocusTicks defaults to 14");
        require(Math.abs(config.wandHpThreshold - 0.95) < 1e-6, "wandHpThreshold defaults to 0.95");
        require(Math.abs(config.floridHpThreshold - 0.50) < 1e-6, "floridHpThreshold defaults to 0.50");
        require(Math.abs(config.endStoneHpThreshold - 0.30) < 1e-6, "endStoneHpThreshold defaults to 0.30");
        require(config.cloakDeadlineTicks == 20, "cloakDeadlineTicks defaults to 20");

        require(config.espEnabled, "espEnabled defaults to true");
        require(config.renderBreadcrumbs, "renderBreadcrumbs defaults to true");
        require(config.renderDestinationBox, "renderDestinationBox defaults to true");
        require(config.renderTargetHitbox, "renderTargetHitbox defaults to true");
        require(config.renderGlyphEsp, "renderGlyphEsp defaults to true");
        require(config.renderLaserEsp, "renderLaserEsp defaults to true");
        require(config.renderObserverHud, "renderObserverHud defaults to true");

        require(config.autoQuest, "autoQuest defaults to true for automatic step-1 slayer handling");
        require(config.slayerTier == 4, "slayerTier defaults to 4");
        require(config.uiBackend == ModConfig.UiBackend.SKYBLOCKER_MOULCONFIG, "uiBackend defaults to SKYBLOCKER_MOULCONFIG");
        require(config.slayerCommandCooldownTicks == 200, "slayerCommandCooldownTicks defaults to 200");
        require(config.failsafeAction == ModConfig.FailsafeAction.LOBBY_AND_DISCONNECT, "failsafeAction defaults to LOBBY_AND_DISCONNECT");
        require(config.watchdogOrbitDetect && config.spectatorGazeDetect && config.staffTabCheck && config.suspiciousMicroGlance,
                "All safety detection toggles default to true");
        require(config.hudX == 6 && config.hudY == 6 && Math.abs(config.hudScale - 0.65) < 1e-6,
                "HUD position/scale default to (6, 6, 0.65)");
        require(config.spawnAreaMode == ModConfig.SpawnAreaMode.ALL_END_MOBS
                        && config.questMethod == ModConfig.QuestMethod.ABIPHONE_GUI
                        && config.missingItemPolicy == ModConfig.MissingItemPolicy.ADAPT_AND_WARN
                        && config.abortIfNoHealAtLowHp
                        && config.soulcryOnMiniboss
                        && config.patrolWhenEmpty
                        && config.maxTargetRange == 48
                        && config.pathLookaheadBlocks == 2
                        && config.autoLoot
                        && config.lootRadius == 8
                        && config.usePowerOrb && config.useMagicFindSwap && !config.useWitherCloak
                        && config.useSoulWhipInLaser && Math.abs(config.laserOffsetTicks) < 1e-6
                        && config.useWand && config.useFlorid && config.useEndStone
                        && Math.abs(config.bossCombatDistance - 3.0) < 1e-6
                        && config.orbitInCombat && config.stopOnWorldTeleport && config.voidRescueEnabled
                        && config.autoShowHudWhenActive
                        && config.hitshieldStrategy == ModConfig.HitshieldStrategy.AUTO
                        && Math.abs(config.terminatorSafeDistance - 5.8) < 1e-6
                        && config.terminatorAimFeet
                        && !config.despawnSummonsAfterShield
                        && config.finalDestinationShift == ModConfig.FinalDestinationShiftMode.AUTO_WHEN_WEARING
                        && config.radiationDodgeMode == ModConfig.RadiationDodgeMode.STAND_AND_JUMP
                        && config.autoSlayerMode == ModConfig.AutoSlayerMode.AUTO_DETECT
                        && config.bossOnlyWandUpkeep
                        && Math.abs(config.farmHealHpThreshold - 0.55) < 1e-6
                        && Math.abs(config.aotvWarpDistance - 7.5) < 1e-6
                        && config.meleeBackpedal
                        && Math.abs(config.overfluxTetherRadius - 11.5) < 1e-6
                        && config.useFireVeil,
                "V5/V6/V7/V8/V11 expanded options initialize to safe hands-free defaults");

        // Clamping & normalization
        config.aimSpeedMultiplier = 99.0;
        config.gazeFocusTicks = 99;
        config.wandHpThreshold = 5.0;
        config.floridHpThreshold = -1.0;
        config.cloakDeadlineTicks = -5;
        config.farmWeaponSlot = 15;
        config.slayerTier = 9;
        config.slayerCommandCooldownTicks = 10;
        config.maxTargetRange = 999;
        config.pathLookaheadBlocks = 99;
        config.lootRadius = 99;
        config.bossCombatDistance = 9.0;
        config.terminatorSafeDistance = 99.0;
        config.laserOffsetTicks = 99.0;
        config.useSoulWhipInLaser = false;
        config.failsafeAction = null;
        config.uiBackend = null;
        config.spawnAreaMode = null;
        config.questMethod = null;
        config.missingItemPolicy = null;
        config.hitshieldStrategy = null;
        config.finalDestinationShift = null;
        config.radiationDodgeMode = null;
        config.autoSlayerMode = null;
        config.farmHealHpThreshold = 9.0;
        config.aotvWarpDistance = 99.0;
        config.overfluxTetherRadius = 99.0;
        config.hudX = -50;
        config.hudY = 99999;
        config.hudScale = Double.NaN;
        config.normalize();

        require(config.aimSpeedMultiplier == 3.0, "aimSpeedMultiplier clamped to max 3.0");
        require(config.gazeFocusTicks == 20, "gazeFocusTicks clamped to max 20");
        require(config.wandHpThreshold == 1.0, "wandHpThreshold clamped to max 1.0");
        require(config.floridHpThreshold == 0.0, "floridHpThreshold clamped to min 0.0");
        require(config.cloakDeadlineTicks == 1, "cloakDeadlineTicks clamped to min 1");
        require(config.farmWeaponSlot == 9, "farmWeaponSlot clamped to 9");
        require(config.slayerTier == 4, "slayerTier clamped to max 4");
        require(config.slayerCommandCooldownTicks == 100, "slayerCommandCooldownTicks clamped to min 100");
        require(config.maxTargetRange == 64 && config.pathLookaheadBlocks == 5 && config.lootRadius == 12
                        && Math.abs(config.bossCombatDistance - 3.5) < 1e-6
                        && Math.abs(config.terminatorSafeDistance - 9.5) < 1e-6
                        && Math.abs(config.laserOffsetTicks - 6.0) < 1e-6
                        && Math.abs(config.farmHealHpThreshold - 0.90) < 1e-6
                        && Math.abs(config.aotvWarpDistance - 18.0) < 1e-6
                        && Math.abs(config.overfluxTetherRadius - 18.0) < 1e-6,
                "V5/V6/V7/V8/V11 range/lookahead/loot/distance bounds clamp cleanly");
        config.laserOffsetTicks = -99.0;
        config.normalize();
        require(Math.abs(config.laserOffsetTicks - (-4.0)) < 1e-6, "laserOffsetTicks clamped to min -4.0");
        ModConfig copyTarget = new ModConfig();
        copyTarget.copyFrom(config);
        require(Math.abs(copyTarget.aotvWarpDistance - 18.0) < 1e-6
                        && Math.abs(copyTarget.overfluxTetherRadius - 18.0) < 1e-6
                        && copyTarget.maxTargetRange == 64
                        && !copyTarget.useSoulWhipInLaser
                        && Math.abs(copyTarget.laserOffsetTicks - (-4.0)) < 1e-6,
                "ModConfig.copyFrom synchronizes normalized fields accurately");
        require(config.failsafeAction == ModConfig.FailsafeAction.LOBBY_AND_DISCONNECT, "null failsafeAction falls back to default");
        require(config.uiBackend == ModConfig.UiBackend.SKYBLOCKER_MOULCONFIG, "null uiBackend falls back to SKYBLOCKER_MOULCONFIG");
        require(config.spawnAreaMode == ModConfig.SpawnAreaMode.ALL_END_MOBS
                        && config.questMethod == ModConfig.QuestMethod.ABIPHONE_GUI
                        && config.missingItemPolicy == ModConfig.MissingItemPolicy.ADAPT_AND_WARN
                        && config.hitshieldStrategy == ModConfig.HitshieldStrategy.AUTO
                        && config.finalDestinationShift == ModConfig.FinalDestinationShiftMode.AUTO_WHEN_WEARING
                        && config.radiationDodgeMode == ModConfig.RadiationDodgeMode.STAND_AND_JUMP
                        && config.autoSlayerMode == ModConfig.AutoSlayerMode.AUTO_DETECT,
                "V5/V6/V7 enum fields fall back cleanly when null");
        require(config.hudX == 0 && config.hudY == 4096, "HUD offsets normalized to [0, 4096]");
        require(Math.abs(config.hudScale - 0.65) < 1e-6, "NaN hudScale falls back to 0.65");
        config.hudScale = 0.1;
        config.normalize();
        require(Math.abs(config.hudScale - 0.35) < 1e-6, "hudScale clamped to min 0.35");
        config.hudScale = 5.0;
        config.normalize();
        require(Math.abs(config.hudScale - 1.5) < 1e-6, "hudScale clamped to max 1.5");
    }

    private static void testConfigJsonRoundtrip() throws IOException {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        ModConfig original = new ModConfig();
        original.aimSpeedMultiplier = 1.75;
        original.gazeFocusTicks = 16;
        original.wandHpThreshold = 0.85;
        original.farmZealots = false;
        original.renderBreadcrumbs = false;

        String json = gson.toJson(original);
        require(json.contains("\"aimSpeedMultiplier\": 1.75"), "JSON contains aimSpeedMultiplier");
        require(json.contains("\"farmZealots\": false"), "JSON contains farmZealots");

        ModConfig deserialized = gson.fromJson(json, ModConfig.class);
        require(Math.abs(deserialized.aimSpeedMultiplier - 1.75) < 1e-6, "Deserialized aimSpeed matches");
        require(deserialized.gazeFocusTicks == 16, "Deserialized gazeFocus matches");
        require(!deserialized.farmZealots, "Deserialized farmZealots matches");
        require(!deserialized.renderBreadcrumbs, "Deserialized renderBreadcrumbs matches");

        // Test temporary file write and atomic move
        Path tempDir = Files.createTempDirectory("voidgloom-test-config");
        try {
            Path testFile = tempDir.resolve("config.json");
            Files.writeString(testFile, json);
            require(Files.exists(testFile) && Files.size(testFile) > 0, "Test config written successfully");
            ModConfig loadedFromFile = gson.fromJson(Files.readString(testFile), ModConfig.class);
            require(loadedFromFile.gazeFocusTicks == 16, "File loaded config matches");
        } finally {
            Files.walk(tempDir)
                    .sorted((a, b) -> b.compareTo(a))
                    .forEach(p -> {
                        try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                    });
        }

        // Test ModConfig singleton save and load lifecycle + V9->V10 migration
        Path liveCfgPath = ModConfig.configPath();
        boolean hadLiveCfg = Files.exists(liveCfgPath);
        String prevLiveJson = hadLiveCfg ? Files.readString(liveCfgPath) : null;
        try {
            ModConfig instance = ModConfig.getInstance();
            instance.save();
            require(Files.exists(liveCfgPath), "config.json was written to disk by ModConfig.save()");
            ModConfig loaded = ModConfig.load();
            require(loaded != null && loaded.gazeFocusTicks == instance.gazeFocusTicks, "ModConfig.load() reloaded configuration from disk");

            // Legacy V9 config without configVersion migrates untouched defaults once -> V11
            Files.writeString(liveCfgPath, """
                    {
                      "hudScale": 1.0,
                      "terminatorSafeDistance": 4.5,
                      "aotvWarpDistance": 10.0,
                      "useWitherCloak": true
                    }
                    """);
            ModConfig migratedV9 = ModConfig.load();
            require(migratedV9.configVersion == 11
                            && Math.abs(migratedV9.hudScale - 0.65) < 1e-6
                            && Math.abs(migratedV9.terminatorSafeDistance - 5.8) < 1e-6
                            && Math.abs(migratedV9.aotvWarpDistance - 7.5) < 1e-6
                            && !migratedV9.useWitherCloak
                            && migratedV9.useSoulWhipInLaser
                            && Math.abs(migratedV9.laserOffsetTicks) < 1e-6,
                    "Legacy V9 config migrates defaults to V11 (hudScale 0.65, terminator 5.8, aotv 7.5, cloak off, Soul Whip on)");

            // V10 config migrates V10 defaults -> V11 cleanly
            Files.writeString(liveCfgPath, """
                    {
                      "configVersion": 10,
                      "hudScale": 0.90,
                      "terminatorSafeDistance": 3.2,
                      "aotvWarpDistance": 10.0,
                      "useWitherCloak": true
                    }
                    """);
            ModConfig migratedCustom = ModConfig.load();
            require(migratedCustom.configVersion == 11
                            && Math.abs(migratedCustom.hudScale - 0.90) < 1e-6
                            && Math.abs(migratedCustom.terminatorSafeDistance - 5.8) < 1e-6
                            && Math.abs(migratedCustom.aotvWarpDistance - 7.5) < 1e-6
                            && !migratedCustom.useWitherCloak
                            && migratedCustom.useSoulWhipInLaser,
                    "V10->V11 migration preserves custom hudScale 0.90 and upgrades V10 combat defaults");
        } finally {
            if (hadLiveCfg && prevLiveJson != null) {
                Files.writeString(liveCfgPath, prevLiveJson);
            } else {
                Files.deleteIfExists(liveCfgPath);
                Path cfgParent = liveCfgPath.getParent();
                if (cfgParent != null && Files.isDirectory(cfgParent)) {
                    try (var s = Files.list(cfgParent)) {
                        if (s.findAny().isEmpty()) Files.deleteIfExists(cfgParent);
                    }
                    Path cfgRoot = cfgParent.getParent();
                    if (cfgRoot != null && Files.isDirectory(cfgRoot)) {
                        try (var s = Files.list(cfgRoot)) {
                            if (s.findAny().isEmpty()) Files.deleteIfExists(cfgRoot);
                        }
                    }
                }
            }
        }
    }

    private static void testStaffDetectionAndFailsafeSuspicious() {
        // Staff prefix verification
        require(WatchdogDetector.isStaff("[ADMIN] Minikloon"), "Admin prefix detected");
        require(WatchdogDetector.isStaff("[GM] HypixelGM"), "GM prefix detected");
        require(WatchdogDetector.isStaff("[MOD] Moderator"), "Mod prefix detected");
        require(WatchdogDetector.isStaff("§c[ADMIN]§r Boss"), "Formatted staff detected");
        require(!WatchdogDetector.isStaff("[MVP+] Player"), "Normal player not staff");
        require(!WatchdogDetector.isStaff(null), "Null safely handled");

        // Staff TabList threat escalation
        WatchdogDetector detector = new WatchdogDetector();
        List<String> staffList = List.of("Player1", "§c[ADMIN] Minikloon", "Player2");
        WatchdogDetector.Threat staffThreat = detector.update(1,
                new local.voidgloom.core.Frame.Position(0, 64, 0),
                new local.voidgloom.core.Frame.Position(0, 65.6, 0),
                List.of(),
                staffList);
        require(staffThreat.level() == WatchdogDetector.ThreatLevel.CRITICAL,
                "Staff in TabList escalates threat level to CRITICAL");

        // Failsafe ThreatLevel.SUSPICIOUS handling
        FailsafeController failsafe = new FailsafeController();
        TestActions actions = new TestActions();
        WatchdogDetector.Threat suspiciousThreat = new WatchdogDetector.Threat(
                WatchdogDetector.ThreatLevel.SUSPICIOUS,
                UUID.randomUUID(),
                null);

        failsafe.update(suspiciousThreat, 1, 1000, actions);
        require(failsafe.allowsCombat(1000), "ThreatLevel.SUSPICIOUS allows active combat to continue");
        require(failsafe.state() == FailsafeController.State.NORMAL, "ThreatLevel.SUSPICIOUS does not force evasion");
        require(actions.idleCount > 0, "ThreatLevel.SUSPICIOUS triggers subtle idle micro-glances");

        // Manual Emergency Abort trigger
        failsafe.triggerEmergencyAbort(2, 1050, actions);
        require(failsafe.locked(), "triggerEmergencyAbort locks the failsafe controller");
        require(!failsafe.allowsCombat(1050), "Emergency abort locks combat");
        require(actions.halted && actions.inputsCleared, "Emergency abort halts and clears inputs");
    }

    private static void testV3SafetyOptionsAndActions() {
        // 1. WatchdogDetector options: turning off staff/orbit/gaze disables threat and invalidates cached state
        WatchdogDetector detector = new WatchdogDetector();
        Position player = new Position(0, 64, 0);
        Position eye = new Position(0, 65.6, 0);
        UUID botId = UUID.randomUUID();
        for (int t = 0; t < 50; t++) {
            double theta = Math.toRadians(t * 20.0);
            Position p = new Position(Math.cos(theta) * 3.0, 64, Math.sin(theta) * 3.0);
            detector.update(t, player, eye, List.of(new WatchdogDetector.Sample(
                    botId, p, p, new Position(-1, 0, 0), false, false, false)),
                    List.of(), new WatchdogDetector.Options(true, true, true));
        }
        WatchdogDetector.Threat cachedCritical = detector.update(49, player, eye, List.of(), List.of(),
                new WatchdogDetector.Options(true, true, true));
        require(cachedCritical.level() == WatchdogDetector.ThreatLevel.CRITICAL, "Orbit sustained reaches CRITICAL");
        WatchdogDetector.Threat clearedOnDisable = detector.update(50, player, eye, List.of(), List.of(),
                new WatchdogDetector.Options(false, true, true));
        require(clearedOnDisable.level() == WatchdogDetector.ThreatLevel.NONE,
                "Disabling orbitDetect invalidates stale CRITICAL threat");

        // Spectator gaze disabled suppresses SUSPICIOUS/gaze, staff disabled ignores [ADMIN]
        WatchdogDetector gazeDetector = new WatchdogDetector();
        UUID specId = UUID.randomUUID();
        WatchdogDetector.Sample spectator = new WatchdogDetector.Sample(
                specId, new Position(4, 64, 0), new Position(4, 65.6, 0), new Position(-1, 0, 0), true, true, false);
        require(gazeDetector.update(1, player, eye, List.of(spectator), List.of("[ADMIN] Watchdog"),
                new WatchdogDetector.Options(true, false, false)).level() == WatchdogDetector.ThreatLevel.NONE,
                "Disabling gazeDetect & staffTabCheck ignores spectator scrutiny and staff prefixes");

        // 2. FailsafeController 3 abort actions & latched immutability
        FailsafeController pauseOnly = new FailsafeController(new java.util.Random(1));
        TestActions pauseActions = new TestActions();
        pauseOnly.triggerEmergencyAbort(1, 1000, pauseActions, FailsafeController.Action.PAUSE_ONLY);
        pauseOnly.update(WatchdogDetector.Threat.none(), 30, 5000, pauseActions,
                new FailsafeController.Options(FailsafeController.Action.LOBBY_AND_DISCONNECT, true));
        require(pauseOnly.locked() && pauseActions.commands.isEmpty() && !pauseActions.disconnected,
                "PAUSE_ONLY locks without sending commands or disconnecting even if options change mid-abort");

        FailsafeController lobbyOnly = new FailsafeController(new java.util.Random(1));
        TestActions lobbyActions = new TestActions();
        lobbyOnly.triggerEmergencyAbort(1, 1000, lobbyActions, FailsafeController.Action.LOBBY_ONLY);
        lobbyOnly.update(WatchdogDetector.Threat.none(), 5, 1150, lobbyActions,
                new FailsafeController.Options(FailsafeController.Action.LOBBY_ONLY, true));
        lobbyOnly.update(WatchdogDetector.Threat.none(), 30, 3000, lobbyActions,
                new FailsafeController.Options(FailsafeController.Action.LOBBY_ONLY, true));
        require(lobbyActions.commands.size() == 1 && !lobbyActions.disconnected,
                "LOBBY_ONLY sends one escape command and never disconnects");

        // 3. suspiciousMicroGlance=false suppresses Idle.LOOK under SUSPICIOUS
        FailsafeController noGlance = new FailsafeController(new java.util.Random(2));
        TestActions noGlanceActions = new TestActions();
        noGlance.update(new WatchdogDetector.Threat(WatchdogDetector.ThreatLevel.SUSPICIOUS, UUID.randomUUID(), null),
                1, 1000, noGlanceActions,
                new FailsafeController.Options(FailsafeController.Action.LOBBY_AND_DISCONNECT, false));
        require(noGlance.allowsCombat(1000) && noGlanceActions.idleCount == 0,
                "suspiciousMicroGlance=false suppresses LOOK callback without affecting NORMAL combat");
    }

    private static void testV3VisualGeometryAndResponsiveTabs() {
        List<WorldVisualRenderer.LineSegment> lasers = WorldVisualRenderer.buildLaserSegments(
                new Vec3(10, 64, 20), 0f, 10.0, 0.12, 0xEEFF536F);
        require(lasers.size() == 4, "Laser builder emits 4 orthogonal beams");
        for (WorldVisualRenderer.LineSegment seg : lasers) {
            require(Math.abs(seg.from().y - 64.12) < 1e-6 && Math.abs(seg.to().y - 64.12) < 1e-6,
                    "Laser segments lie at boss foot plane + yOffset");
            require(Math.abs(seg.from().distanceTo(seg.to()) - 10.0) < 1e-5,
                    "Laser beam length matches 10.0m");
        }

        AABB target = new AABB(0, 64, 0, 1, 67, 1);
        List<WorldVisualRenderer.LineSegment> chevron = WorldVisualRenderer.buildTargetChevron(target, 0xFFE6C8FF);
        require(chevron.size() == 8, "Target chevron emits 8 wireframe segments");
        require(chevron.stream().allMatch(s -> s.from().y > target.maxY && s.to().y > target.maxY),
                "Target chevron floats cleanly above target bounding box");

        WorldVisualRenderer.ColoredBox normalGlyph = WorldVisualRenderer.buildGlyphBox(new BlockPos(2, 64, 3), false);
        WorldVisualRenderer.ColoredBox urgentGlyph = WorldVisualRenderer.buildGlyphBox(new BlockPos(2, 64, 3), true);
        require(normalGlyph.outlineColor() != urgentGlyph.outlineColor(), "Urgent glyph switches to warning palette");
        WorldVisualRenderer.LineSegment pillar = WorldVisualRenderer.buildGlyphPillar(new BlockPos(2, 64, 3), 2.5, true);
        require(Math.abs(pillar.from().x - 2.5) < 1e-6 && Math.abs(pillar.to().y - 67.5) < 1e-6,
                "Glyph pillar rises 2.5m from top center of landing block");

        int[] tabWidths = {40, 42, 36, 40}; // "General", "Combat", "Safety", "Visuals"
        var desktop = VoidgloomConfigScreen.computeTabLayout(604, 414, tabWidths);
        require(desktop.mode() == VoidgloomConfigScreen.TabLayoutMode.SINGLE_ROW && desktop.contentTopOffset() == 70,
                "Standard desktop panel fits 4 tabs on a single row");
        var narrow = VoidgloomConfigScreen.computeTabLayout(250, 300, tabWidths);
        require(narrow.mode() == VoidgloomConfigScreen.TabLayoutMode.TWO_ROW && narrow.contentTopOffset() == 96,
                "Narrow viewport drops cleanly to 2-row tab header with shifted content origin");
        var tiny = VoidgloomConfigScreen.computeTabLayout(160, 160, tabWidths);
        require(tiny.mode() == VoidgloomConfigScreen.TabLayoutMode.COMPACT,
                "Tiny viewport switches to compact tab selector");

        int[] clampedPos = HudEditScreen.clampPosition(900, 500, 180, 190, 960, 540);
        require(clampedPos[0] == 780 && clampedPos[1] == 350, "HudEditScreen clamps dragged HUD box inside viewport");
        require(Math.abs(HudEditScreen.stepScale(0.65, 0.05) - 0.70) < 1e-6
                        && Math.abs(HudEditScreen.stepScale(0.35, -0.05) - 0.35) < 1e-6
                        && Math.abs(HudEditScreen.stepScale(1.50, 0.05) - 1.50) < 1e-6,
                "HudEditScreen steps scale cleanly by 0.05 within [0.35, 1.50]");
    }

    private static void testV4SmoothTrackingAndSkyblockerBridge() throws IOException {
        // 1. Small 2-degree tracking after settled curve converges smoothly without sideways wobble
        HumanAimEngine aim = new HumanAimEngine(new java.util.Random(7));
        float yaw = 0f;
        float pitch = 0f;
        for (int ms = 0; ms <= 300; ms += 10) {
            var rot = aim.aim(yaw, pitch, 10f, 5f, 0.5, ms);
            yaw = rot.yaw();
            pitch = rot.pitch();
        }
        // Now shift target by 2 degrees cleanly
        for (int ms = 310; ms <= 400; ms += 10) {
            var rot = aim.aim(yaw, pitch, 12f, 5f, 0.5, ms);
            require(Math.abs(HumanAimEngine.wrap(rot.yaw() - yaw)) <= 3.1,
                    "Small tracking adjustment steps smoothly without jumps");
            require(rot.pitch() >= 4.0f && rot.pitch() <= 6.0f,
                    "Small yaw adjustment does not inject large vertical wobble");
            yaw = rot.yaw();
            pitch = rot.pitch();
        }
        require(Math.abs(yaw - 12f) < 0.4, "Damped tracking settles cleanly on 12 deg");

        // 2. Sudden 5-deg shift stays damped across subsequent ticks without tick-2 snap
        for (int ms = 410; ms <= 550; ms += 10) {
            var rot = aim.aim(yaw, pitch, 17f, 5f, 0.5, ms);
            require(Math.abs(HumanAimEngine.wrap(rot.yaw() - yaw)) <= 3.1,
                    "Continued 5-deg damped tracking never snaps in one tick: delta=" + HumanAimEngine.wrap(rot.yaw() - yaw));
            yaw = rot.yaw();
            pitch = rot.pitch();
        }
        require(Math.abs(yaw - 17f) < 0.4, "Continued damped tracking settles cleanly on 17 deg");

        // 3. Skyblocker Dandelion ConfigManagerImpl & MoulConfigAdapter compatibility + persistence
        Path tempDandelionDir = Files.createTempDirectory("voidgloom-dandelion-test");
        try {
            Path cfgFile = tempDandelionDir.resolve("config.json");
            var manager = SkyblockerConfigBridge.createManager(cfgFile);
            require(manager instanceof net.azureaaron.dandelion.impl.ConfigManagerImpl<?>,
                    "SkyblockerConfigBridge.createManager returns Dandelion ConfigManagerImpl (no ClassCastException)");
            ModConfig customCfg = new ModConfig();
            customCfg.slayerTier = 3;
            customCfg.useFireVeil = false;
            customCfg.overfluxTetherRadius = 9.5;
            var dandelionScreen = SkyblockerConfigBridge.build(manager, customCfg, null);
            require(dandelionScreen != null, "Skyblocker Dandelion config screen builder succeeds cleanly");
            var adapter = new net.azureaaron.dandelion.impl.moulconfig.MoulConfigAdapter(
                    manager, net.minecraft.network.chat.Component.literal("test"), null);
            require(adapter != null, "MoulConfigAdapter constructs cleanly without ConfigManagerImpl ClassCastException");
            require(manager.save() && Files.exists(cfgFile), "Dandelion ConfigManager saves synced config cleanly");
            String writtenJson = Files.readString(cfgFile);
            require(writtenJson.contains("\"slayerTier\": 3")
                            && writtenJson.contains("\"useFireVeil\": false")
                            && writtenJson.contains("\"overfluxTetherRadius\": 9.5"),
                    "Saved Dandelion config file preserves custom live ModConfig state");
            customCfg.hudX = 128;
            customCfg.hudY = 84;
            customCfg.hudScale = 0.80;
            SkyblockerConfigBridge.syncFromLive(manager, customCfg);
            require(manager.save(), "Dandelion ConfigManager re-saves after syncFromLive");
            String syncedJson = Files.readString(cfgFile);
            require(syncedJson.contains("\"hudX\": 128")
                            && syncedJson.contains("\"hudY\": 84")
                            && syncedJson.contains("\"hudScale\": 0.8"),
                    "SkyblockerConfigBridge.syncFromLive pushes HudEditScreen edits into Dandelion manager");
        } catch (IOException ioe) {
            throw new AssertionError("Dandelion config persistence test failed", ioe);
        } finally {
            try {
                Files.walk(tempDandelionDir)
                        .sorted((a, b) -> b.compareTo(a))
                        .forEach(p -> {
                            try { Files.deleteIfExists(p); } catch (Exception ignored) { }
                        });
            } catch (IOException ignored) { }
        }
    }

    private static void testVisualsCoordinateMath() {
        Vec3 cameraPos = new Vec3(100.5, 65.0, 200.5);
        AABB destinationBox = new AABB(105, 64, 210, 106, 65, 211);

        AABB cameraRelative = destinationBox.move(cameraPos.scale(-1));
        require(Math.abs(cameraRelative.minX - 4.5) < 1e-6, "Relative minX offset is correct");
        require(Math.abs(cameraRelative.minY - (-1.0)) < 1e-6, "Relative minY offset is correct");
        require(Math.abs(cameraRelative.minZ - 9.5) < 1e-6, "Relative minZ offset is correct");

        // Target box inflation test
        AABB targetBox = new AABB(0, 0, 0, 1, 2, 1);
        AABB inflated = targetBox.inflate(0.05);
        require(Math.abs(inflated.minX - (-0.05)) < 1e-6, "Inflated minX matches");
        require(Math.abs(inflated.maxX - 1.05) < 1e-6, "Inflated maxX matches");
        require(Math.abs(inflated.maxY - 2.05) < 1e-6, "Inflated maxY matches");

        // Path node line coordinate interpolation
        Vec3 p1 = new Vec3(10.0, 64.08, 10.0);
        Vec3 p2 = new Vec3(11.0, 64.08, 10.0);
        Vec3 rel1 = p1.subtract(cameraPos);
        Vec3 rel2 = p2.subtract(cameraPos);
        require(Math.abs(rel1.x - (-90.5)) < 1e-6, "Path node 1 camera relative offset matches");
        require(Math.abs(rel2.x - (-89.5)) < 1e-6, "Path node 2 camera relative offset matches");
    }

    private static void testV17VisualGroundAlignmentAndNotifications() {
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        blocks.put(new BlockPos(10, 64, 10), Blocks.STONE.defaultBlockState());
        blocks.put(new BlockPos(20, 64, 20), Blocks.STONE_SLAB.defaultBlockState());
        blocks.put(new BlockPos(30, 65, 30), Blocks.BEACON.defaultBlockState());

        BlockGetter level = new BlockGetter() {
            @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
            @Override public BlockState getBlockState(BlockPos pos) {
                return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
            }
            @Override public FluidState getFluidState(BlockPos pos) { return Fluids.EMPTY.defaultFluidState(); }
            @Override public int getHeight() { return 256; }
            @Override public int getMinY() { return 0; }
        };

        // Feet destination in air (Y=65) snaps down onto solid stone floor (Y=64..65), never floating at [65..66]
        AABB stoneGround = WorldVisualRenderer.resolveDestinationGroundBox(level, new BlockPos(10, 65, 10));
        require(stoneGround != null
                        && Math.abs(stoneGround.minY - 64.0) < 1e-6
                        && Math.abs(stoneGround.maxY - 65.0) < 1e-6,
                "Destination feet air block resolves to ground block box below: got=" + stoneGround);
        require(Math.abs(WorldVisualRenderer.resolveBreadcrumbSurfaceY(level, new BlockPos(10, 65, 10)) - 65.06) < 1e-6,
                "Full-block breadcrumb sits cleanly at top surface + 0.06");

        // Bottom slab below feet aligns box to exact slab top [64.0, 64.5] and breadcrumb Y=64.56
        AABB slabGround = WorldVisualRenderer.resolveDestinationGroundBox(level, new BlockPos(20, 65, 20));
        require(slabGround != null
                        && Math.abs(slabGround.minY - 64.0) < 1e-6
                        && Math.abs(slabGround.maxY - 64.5) < 1e-6,
                "Destination above bottom slab aligns to exact slab collision box: got=" + slabGround);
        require(Math.abs(WorldVisualRenderer.resolveBreadcrumbSurfaceY(level, new BlockPos(20, 65, 20)) - 64.56) < 1e-6,
                "Slab breadcrumb follows actual 0.5m slab top height");

        // Solid block directly at destination (e.g. Yang Glyph Beacon) keeps exact block box
        AABB beaconBox = WorldVisualRenderer.resolveDestinationGroundBox(level, new BlockPos(30, 65, 30));
        require(beaconBox != null
                        && Math.abs(beaconBox.minY - 65.0) < 1e-6
                        && Math.abs(beaconBox.maxY - 66.0) < 1e-6,
                "Solid destination block (Beacon) keeps exact collision box");

        // Destination reticle, corner brackets, and ground ring geometry counts & bounds
        require(WorldVisualRenderer.buildDestinationPadSegments(stoneGround, 0xEE99FFF0).size() == 8,
                "Destination landing pad emits 8 reticle segments");
        AABB target = new AABB(0, 64, 0, 1, 67, 1);
        require(WorldVisualRenderer.buildTargetCornerBrackets(target, 0xEEBF91FF).size() == 24,
                "3D target brackets emit 24 corner segments across 8 vertices");
        require(WorldVisualRenderer.buildTargetGroundRing(target, 0xEEBF91FF).size() == 8,
                "3D target ground ring emits 8 octagonal ring segments");

        // Notification HUD activation banner, dedup, expiry, and ObserverHud collision avoidance
        ModNotificationHud.clearForTest();
        try {
            ModNotificationHud.notifyActivation(true, false, "Tier 4", 1_000L);
            require(ModNotificationHud.isActivationVisible(1_500L)
                            && "◆ ENGINE ACTIVE".equals(ModNotificationHud.lastActivationTitle(1_500L)),
                    "Activation capsule shows active title within lifetime");
            require(!ModNotificationHud.isActivationVisible(1_000L + ModNotificationHud.BANNER_DURATION_MS + 1L),
                    "Activation capsule expires after BANNER_DURATION_MS");

            ModNotificationHud.notifyActivation(false, true, "Lobby Only", 5_000L);
            require("▲ EMERGENCY ABORT".equals(ModNotificationHud.lastActivationTitle(5_100L)),
                    "Emergency abort banner displays distinct critical state");

            ModNotificationHud.pushToast(ModNotificationHud.Level.INFO, "Observer", "Enabled", 10_000L);
            ModNotificationHud.pushToast(ModNotificationHud.Level.INFO, "Observer", "Enabled", 11_000L);
            require(ModNotificationHud.activeToastCount(11_000L) == 1,
                    "Duplicate notification within dedup window coalesces cleanly");
            ModNotificationHud.pushToast(ModNotificationHud.Level.WARNING, "Alert", "Low Mana", 11_500L);
            require(ModNotificationHud.activeToastCount(11_500L) == 2,
                    "Distinct toast appends cleanly to stack");
            require(ModNotificationHud.activeToastCount(11_500L + ModNotificationHud.TOAST_DURATION_MS + 1L) == 0,
                    "Toasts expire after TOAST_DURATION_MS");

            require(ModNotificationHud.computeToastAnchorX(960, 232, 6, 195) == 716,
                    "Toasts anchor top-right when ObserverHud sits top-left");
            require(ModNotificationHud.computeToastAnchorX(960, 232, 740, 195) == 12,
                    "Toasts flip cleanly to top-left when ObserverHud sits top-right");
        } finally {
            ModNotificationHud.clearForTest();
        }
    }

    private static final class TestActions implements FailsafeController.Actions {
        boolean halted = false;
        boolean inputsCleared = false;
        int idleCount = 0;
        final List<String> commands = new ArrayList<>();
        boolean disconnected = false;

        @Override public void halt() { halted = true; }
        @Override public void clearInputs() { inputsCleared = true; }
        @Override public void deflect(UUID entity, double degrees) { }
        @Override public void idle(FailsafeController.Idle behavior, long durationMs) { idleCount++; }
        @Override public void command(String command) { commands.add(command); }
        @Override public boolean connected() { return true; }
        @Override public void disconnect() { disconnected = true; }
        @Override public void notifyUser(String message) { }
    }
}
