package local.voidgloom.engine;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.mojang.blaze3d.platform.InputConstants;
import local.voidgloom.combat.LaserDodgeCalculator;
import local.voidgloom.combat.SurvivalController;
import local.voidgloom.combat.SurvivalController.Item;
import local.voidgloom.combat.VoidgloomStateMachine;
import local.voidgloom.config.ModConfig;
import local.voidgloom.core.FightTracker.FarmTarget;
import local.voidgloom.core.FightTracker.GlyphStage;
import local.voidgloom.core.FightTracker.Observation;
import local.voidgloom.core.FightTracker.Radiation;
import local.voidgloom.core.FightTracker.Status;
import local.voidgloom.core.FightTracker.View;
import local.voidgloom.core.Frame.Position;
import local.voidgloom.core.SkyblockItemResolver;
import local.voidgloom.fabric.BaritonePreview;
import local.voidgloom.fabric.HudTelemetry;
import local.voidgloom.fabric.LocalGridPathfinder;
import local.voidgloom.fabric.kinematics.HumanAimEngine;
import local.voidgloom.fabric.kinematics.StochasticInputEngine;
import local.voidgloom.gui.ModNotificationHud;
import local.voidgloom.safety.FailsafeController;
import local.voidgloom.safety.WatchdogDetector;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.TeamColor;
import org.lwjgl.glfw.GLFW;

public final class ZealotFarmController {
    private static final double MAX_WORLD_DISPLACEMENT_SQUARED = 100 * 100;
    private static final double VOID_STOP_Y = 0;
    private static final int ARENA_CLIFF_DEPTH = 5;
    private static final double MAX_FARM_VERTICAL_DY = 5.0;
    private static final double MAX_CROSS_FLOOR_VERTICAL_DY = 24.0;
    private static final HotbarRole KATANA = new HotbarRole(
            SkyblockItemResolver.KATANA_IDS, SkyblockItemResolver.KATANA_NAMES);
    private static final HotbarRole SUMMON = new HotbarRole(
            SkyblockItemResolver.SUMMON_IDS, SkyblockItemResolver.SUMMON_NAMES);
    private static final HotbarRole TELEPORT = new HotbarRole(
            SkyblockItemResolver.TELEPORT_IDS, SkyblockItemResolver.TELEPORT_NAMES);
    private static final HotbarRole WAND = new HotbarRole(
            SkyblockItemResolver.WAND_IDS, SkyblockItemResolver.WAND_NAMES);
    private static final HotbarRole FLORID = new HotbarRole(
            SkyblockItemResolver.FLORID_IDS, SkyblockItemResolver.FLORID_NAMES);
    private static final HotbarRole END_STONE = new HotbarRole(
            SkyblockItemResolver.END_STONE_IDS, SkyblockItemResolver.END_STONE_NAMES);
    private static final HotbarRole CLOAK = new HotbarRole(
            SkyblockItemResolver.WITHER_CLOAK_IDS, SkyblockItemResolver.WITHER_CLOAK_NAMES);
    private static final HotbarRole DAEDALUS = new HotbarRole(
            SkyblockItemResolver.DAEDALUS_IDS, SkyblockItemResolver.DAEDALUS_NAMES);
    private static final HotbarRole POWER_ORB = new HotbarRole(
            SkyblockItemResolver.POWER_ORB_IDS, SkyblockItemResolver.POWER_ORB_NAMES);
    private static final HotbarRole FIRE_VEIL = new HotbarRole(
            SkyblockItemResolver.FIRE_VEIL_IDS, SkyblockItemResolver.FIRE_VEIL_NAMES);
    private static final HotbarRole BATPHONE = new HotbarRole(
            SkyblockItemResolver.BATPHONE_IDS, SkyblockItemResolver.BATPHONE_NAMES);
    private static final HotbarRole TERMINATOR = new HotbarRole(
            SkyblockItemResolver.TERMINATOR_IDS, SkyblockItemResolver.TERMINATOR_NAMES);
    private static final HotbarRole SOUL_WHIP = new HotbarRole(
            SkyblockItemResolver.SOUL_WHIP_IDS, SkyblockItemResolver.SOUL_WHIP_NAMES);
    private static final HotbarRole RAGNAROCK = new HotbarRole(
            SkyblockItemResolver.RAGNAROCK_IDS, SkyblockItemResolver.RAGNAROCK_NAMES);
    private static final HotbarRole BAD_HEALTH = new HotbarRole(
            SkyblockItemResolver.BAD_HEALTH_IDS, SkyblockItemResolver.BAD_HEALTH_NAMES);
    private static final HotbarRole WEIRD_TUBA = new HotbarRole(
            SkyblockItemResolver.WEIRD_TUBA_IDS, SkyblockItemResolver.WEIRD_TUBA_NAMES);
    private static final double SHORT_PULL_DISPLACEMENT_SQUARED = 25 * 25;
    private static final Pattern MOB_LABEL_HP_PATTERN = Pattern.compile(
            "([0-9][0-9,.]*)\\s*([kmb])?\\s*(?:/\\s*[0-9][0-9,.]*[kmb]?\\s*)?❤", Pattern.CASE_INSENSITIVE);
    private static ZealotFarmController run;
    private static volatile List<LaserDodgeCalculator.BeamSegment> liveLaserBeams = List.of();
    private static Connection lastSlayerConnection;
    private static long lastSlayerDispatchMs;

    private final ClientLevel level;
    private final LocalPlayer player;
    private final Settings settings;
    private final Movement movement = new Movement();
    private final WatchdogDetector watchdog = new WatchdogDetector();
    private final FailsafeController failsafe = new FailsafeController();
    private final HumanAimEngine aim = new HumanAimEngine();
    private final StochasticInputEngine inputs = new StochasticInputEngine();
    private final SurvivalController survival = new SurvivalController();
    private final VoidgloomStateMachine combat = new VoidgloomStateMachine(survival);
    private final QuestController quest = new QuestController();
    private final SlayerMenuAutomator slayerMenu = new SlayerMenuAutomator();
    private final local.voidgloom.combat.IntentArbiter arbiter = new local.voidgloom.combat.IntentArbiter();
    private final Random random = new Random();
    private Vec3 lastPosition;
    private Vec3 lastSafePosition;
    private long tick;
    private long nowMs;
    private long nextTeleport;
    private long lastUseTick = -1;
    private long lastAttackQueuedTick = -1;
    private UUID farmTarget;
    private FarmTarget farmTargetKind;
    private UUID reactionTarget;
    private Entity target;
    private Connection abortConnection;
    private Position defensiveLook;
    private FailsafeController.Idle idle;
    private long idleUntil;
    private List<BlockPos> route = List.of();
    private int routeIndex;
    private BlockPos routeGoal;
    private long nextRoute;
    private long nextMinibossSoulcry;
    private Vec3 lastEngagedFarmPos;
    private Vec3 lastKilledOrHitFarmPos;
    private long lastKilledOrHitFarmTick = -100L;
    private Vec3 orbAnchorPos;
    private long orbActiveUntilTick = -1;
    private Vec3 cachedBestArenaSpot;
    private long cachedBestArenaTick = -100L;
    private Vec3 cachedBestArenaFrom;
    private long preOrbArenaRelocateStartTick = -1L;
    private Vec3 preOrbArenaTarget;
    private int outOfOrbAuraTicks;
    private int bossDeepBelowOutsideOrbTicks;
    private long postGlyphOrbReturnUntilTick = -100L;
    private Long lastBossHp;
    private Vec3 homeAnchor;
    private BlockPos patrolGoal;
    private final ArrayDeque<BlockPos> recentFailedPatrolGoals = new ArrayDeque<>(12);
    private long lastTeleportTick = -100;
    private long glyphShiftPrimedTick = -100;
    private long glyphWarpArmUntilTick = -100;
    private long lastGlyphWarpSentTick = -100;
    private Vec3 lastGlyphWarpSentOrigin;
    private int consecutiveFailedGlyphWarps;
    private long glyphWarpFailSuppressUntilTick = -100L;
    private Vec3 lastFailedGlyphWarpOrigin;
    private boolean elevationEtherwarpRequest;
    private boolean elevationInstantWarpRequest;
    private boolean hitshieldInstantWarpRequest;
    private Vec3 hitshieldWarpTarget;
    private long hitshieldWarpUntilTick = -100L;
    private long nextHitshieldWarpTick = -100L;
    private long elevationShiftPrimedTick = -100L;
    private long elevationWarpArmUntilTick = -100L;
    private long lastElevationWarpSentTick = -100L;
    private Vec3 lastElevationWarpSentOrigin;
    private long elevationEtherwarpFailedUntilTick = -100L;
    private long lastAttackSwapTick = -100;
    private long aotvUnsneakUntilTick = -1;
    private long terrainUnsneakTick = -100;
    private long lastBossSeenTick = -100;
    private long lastRadiationJumpTick = -100;
    private double lastAimDeltaDeg;
    private Vec3 lastBossProgressPos;
    private int bossStuckTicks;
    private boolean fdSneaking;
    private ModConfig.HitshieldStrategy activeShieldStrategy = ModConfig.HitshieldStrategy.MELEE_ONLY;
    private boolean liveHasExplosiveArrows = true;
    private volatile boolean externalHaltRequested;
    private volatile String externalHaltReason;
    private volatile String pendingBatphoneCommand;
    private volatile long pendingBatphoneAtMs;
    private long emptyTargetTicks;
    private String gearNotice;
    private int orbitDirection;
    private float lastBossYaw;
    private UUID lastBoss;
    private UUID hurtTarget;
    private int lastHurtTime;
    private WatchdogDetector.ThreatLevel hudThreat = WatchdogDetector.ThreatLevel.NONE;
    private final ArrayDeque<Long> attackTimes = new ArrayDeque<>();
    private final Map<UUID, Long> farmBlacklistUntil = new HashMap<>();
    private final LaserDodgeCalculator laserCalculator = new LaserDodgeCalculator();
    private UUID lastEngagedFarmId;
    private long farmEngagedSinceTick;
    private double farmClosestDistSq = Double.POSITIVE_INFINITY;
    private int farmWarpsForTarget;
    private double farmDistBeforeWarp = Double.POSITIVE_INFINITY;
    private long lastFarmWarpTick = -100;
    private long lastFarmProgressTick;
    private double lastFarmProgressDist = Double.POSITIVE_INFINITY;
    private int farmTargetMissingLabelTicks;
    private boolean lootFinishedForSuccess;
    private boolean retryCapNotified;
    private Vec3 lastFarmMovePos;
    private int farmTargetHurtBefore;
    private long farmTargetFirstAttackTick = -1;
    private boolean farmTargetMultiHit;
    private long minibossShiftSinceTick = -1;
    private int wallPushTicks;
    private long renderTurnStartNs;
    private long renderTurnSpanNs = 50_000_000L;
    private float renderBaseYaw;
    private float renderBasePitch;
    private float renderTargetYaw;
    private float renderTargetPitch;
    private float renderLastAppliedYaw;
    private float renderLastAppliedPitch;
    private boolean renderInterpActive;
    private static final Pattern ORB_TIMER_PATTERN = Pattern.compile("(?i)(\\d+)\\s*s\\b");
    private Vec3 lastTrackedBossPos;
    private Vec3 preTeleportBossAimPoint;
    private long bossTeleportReactUntilTick = -1;
    private long orbEquipTick = -100;
    private long orbHoldUntilTick = -100;
    private boolean worldOrbStandSeen;
    private double lastGroundedPlayerY = Double.NaN;
    private boolean lastLaserAtAltitude;
    private long lastFarmSeenTick = -100;
    private Vec3 preSwitchFarmLookPoint;
    private long farmTurnReactUntilTick = -1;
    private VoidgloomStateMachine.State lastBossCombatState;
    private Vec3 preStateSwitchLookPoint;
    private long stateTurnReactUntilTick = -1;
    private long stateTurnTriggerTick = -100;
    private Vec3 lastAppliedLookPoint;
    private boolean bossTickConsecutive;
    private boolean glyphUrgentForTurn;
    private UUID lastTrackedBossId;
    private long spawnPreActionStartTick = -1;
    private boolean spawnPreActionLatched;
    private boolean spawnPreActionSummonsUsed;
    private long spawnPreActionSoulcryTick = -100;
    private long spawnPreActionNextTermTick = -100;
    private long spawnPreActionBadHealthTick = -1000;
    private long spawnPreActionWeirdTubaTick = -1000;
    private SkyblockItemResolver.ArmorProfile liveArmorProfile = SkyblockItemResolver.ArmorProfile.STANDARD;
    private long ragnarockChannelUntilTick = -100L;
    private long ragnarockCastStartTick = -100L;
    private long ragnarockBuffUntilTick = -100L;
    private int ragnarockLastHurtTime;
    private long lastPlayerHurtTick = -100L;
    private long lastServerSoulcryCooldownUntilCombatTick = -1000L;
    private long nextBaritoneFallbackTick = -100L;
    private BlockPos lastFailedBaritoneGoal;
    private int farmWhiffTicks;
    private long farmLastConfirmedHitTick = -100;
    private long farmTargetLastHp = -1L;
    private long lastOrbPlacedTick = -1000L;
    private long orbDistanceSuppressedUntilTick = -1000L;
    private int orbStandMissingTicks;
    private UUID ownOrbEntityId;
    private final Set<UUID> knownForeignOrbIds = new HashSet<>();
    private int liveRenderFrames;
    private boolean renderedSinceLastStep;
    private int noRenderSteps;
    private long lastRenderFrameNs;
    private boolean renderAimActive;
    private long renderAimExpireNs;
    private Vec3 renderAimStaticPoint;
    private Entity renderAimEntity;
    private Vec3 renderAimOffset = Vec3.ZERO;
    private double frameVelYaw;
    private double frameVelPitch;
    private double gcdRemYaw;
    private double gcdRemPitch;
    private double renderArcSign = 1.0;
    private double renderSweepSpeedScale = 1.0;
    private float renderExpectedYaw;
    private float renderExpectedPitch;
    private boolean hasRenderExpected;
    private long manualMouseYieldUntilMs;
    private float prevStepRotYaw;
    private float prevStepRotPitch;
    private boolean hasPrevStepRot;
    private double stepMeasuredRotDeltaDeg;
    private final ArrayDeque<Long> externalSnapTicks = new ArrayDeque<>();
    private int committedStrafeDir;
    private long committedStrafeUntilTick = -100L;
    private long lastShiftChangeTick = -100L;
    private boolean lastAppliedSneak;
    private long lastMoveAppliedTick = -100L;
    private boolean orbReturning;
    private long bossPathActiveUntilTick = -100L;
    private Vec3 arenaEscapeTarget;
    private long arenaEscapeUntilTick = -100L;
    private int arenaEscapeSideDir;
    private int arenaEscapeMode;
    private long headBonkEscapeUntilTick = -100L;
    private boolean glyphPathLaserJump;
    private long activeGlyphTicksRemaining = 80L;
    private long lastSoulcryCastTick = -1000L;
    private long lastKatanaCastMs;
    private Item lastAbilityAttemptItem;
    private long lastAbilityAttemptMs;
    private boolean soulcryActionBarEverSeen;
    private boolean silentSoulcryServer;
    private long nextHumanPostAbilityAttackTick = -100L;
    private static final Pattern ABILITY_COOLDOWN_PATTERN = Pattern.compile(
            "(?i)this ability is on cooldown for (\\d+)\\s*s");
    private static final Pattern ACTION_BAR_HP_PATTERN = Pattern.compile("([\\d,]+)\\s*/\\s*([\\d,]+)\\s*[❤\\uE010]");
    private static final Pattern ACTION_BAR_MANA_PATTERN = Pattern.compile(
            "([\\d,]+)\\s*/\\s*([\\d,]+)\\s*[✎\\uE003](?:\\s*Mana)?(?:\\s+([\\d,]+)\\s*[ʬ\\uE017])?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ACTION_BAR_VITALITY_PATTERN = Pattern.compile("([\\d,]+)\\s*/\\s*([\\d,]+)\\s*[♨\\uE028]");
    private static final Pattern LORE_VITALITY_COST_PATTERN = Pattern.compile("(?i)vitality\\s*cost\\s*:\\s*([\\d,]+)");
    private static final Pattern LORE_MANA_COST_PATTERN = Pattern.compile("(?i)mana\\s*cost\\s*:\\s*([\\d,]+)");
    private static final Pattern LORE_TELEPORT_BLOCKS_PATTERN = Pattern.compile("(?i)teleport\\s+(\\d+)\\s+blocks?\\s+ahead");
    private static final Pattern ACTION_BAR_RAG_CASTING_PATTERN = Pattern.compile("(?i)\\bcasting\\s+in\\s+(\\d+)s\\b");
    private static final Pattern ACTION_BAR_RAG_CASTING_FINAL_PATTERN = Pattern.compile("(?i)(?:^|\\s)casting(?:\\s|$)");
    private int actionBarHp;
    private int actionBarMaxHp;
    private int actionBarMana;
    private int actionBarMaxMana;
    private int actionBarOverflowMana;
    private int actionBarVitality;
    private int actionBarMaxVitality;
    private long lastActionBarHpTick = -1000L;
    private long lastActionBarManaTick = -1000L;
    private long lastActionBarVitalityTick = -1000L;
    private int pendingVitalityDeduction;
    private long lastVitalitySpendTick = -1000L;
    private long vitalityDepletedUntilTick = -1000L;
    private long lastDrainProcTick = -1000L;
    private int drainProcsSinceDepletion;
    private double jumpStartY = Double.NaN;
    private double jumpMaxDeltaY;
    private double measuredJumpPeakDeltaY = Double.NaN;
    private boolean trackingLaserJumpPeak;
    private boolean farmTargetOnOtherFloor;
    private int roamVerticalDir = 1;
    private long patrolGoalSetTick = -1000L;
    private final ArrayDeque<Vec3> recentRoamSpots = new ArrayDeque<>();
    private UUID activeLootItemId;
    private long lootApproachStartTick = -100L;
    private long lootStandStartTick = -100L;
    private long recentRareDropChatTick = -1000L;
    private final Set<UUID> ignoredLootIds = new HashSet<>();
    private long minibossSpawnWaitUntilTick = -100L;
    private Vec3 minibossSpawnSpot;
    private Vec3 lastPatrolProgressPos;
    private int patrolStuckTicks;
    private List<Vec3> liveTeleportPadStands = List.of();
    private Vec3 lastGlobalFarmCheckPos;
    private long lastGlobalFarmMoveTick;
    private Vec3 lastGlyphProgressPos;
    private int glyphStuckTicks;
    private long glyphJumpSuppressUntilTick = -100L;
    private List<LaserDodgeCalculator.BeamSegment> foreignLaserBeams = List.of();
    private boolean foreignLaserCloseForRagnarock;
    private Vec3 lastFarmZeroMovePos;
    private int farmZeroMoveTicks;
    private long combatClockOffset;
    private boolean hasCombatClock;
    private boolean katanaEverSeenNonGolden;
    private boolean katanaEverSeenGolden;
    private boolean katanaWasGolden;
    private long soulcryConfirmedUntilCombatTick = -1000L;
    private long pendingSoulcryAttemptTick = -1000L;
    private int consecutiveUnconfirmedSoulcries;
    private long soulflowEmptyUntilTick = -1000L;
    private long lastSoulcryBlockLogTick = -1000L;
    private double lastLaserMinTicksToImpact = Double.POSITIVE_INFINITY;
    private long nextPatrolSearchTick = -100L;
    private Vec3 lastPatrolSearchPos;
    private long nextCrossFloorScanTick = -100L;
    private Vec3 lastCrossFloorScanPos;
    private long nextElevationWarpScanTick = -100L;
    private Vec3 lastElevationWarpScanPlayerPos;
    private Vec3 lastElevationWarpScanDest;
    private final Map<UUID, Long> recentUnreachableWallMobUntil = new HashMap<>();
    private double roamExploreAngle;
    private boolean roamExploreAngleInitialized;
    private double lastPatrolBestGoalDistSq = Double.POSITIVE_INFINITY;
    private int consecutivePatrolFailures;
    private Vec3 lastPatrolSuccessPos;
    private int lastLookaheadRouteIdx = -1;
    private List<BlockPos> lastLookaheadRouteRef;

    private ZealotFarmController(Minecraft client, Settings settings) {
        level = client.level;
        player = client.player;
        lastPosition = player.position();
        this.settings = settings;
    }

    public static boolean start(Minecraft client, Path options) throws IOException {
        if (client == null || client.level == null || client.player == null || client.gameMode == null
                || client.player.isDeadOrDying() || client.player.isSpectator()
                || client.player.getY() < VOID_STOP_Y) return false;
        if (run != null) stop(client);
        Settings loaded = Settings.load(options);
        ModConfig cfg = ModConfig.getInstance();
        BossGearInspector.ReadinessReport report = BossGearInspector.inspect(client.player, cfg);
        if (cfg.missingItemPolicy == ModConfig.MissingItemPolicy.STRICT_ABORT_MISSING_CORE && !report.missingCore().isEmpty()) {
            String summary = report.summary(cfg.slayerTier);
            client.player.sendOverlayMessage(Component.literal("autoVoidgloom: " + summary));
            ModNotificationHud.pushToast(ModNotificationHud.Level.CRITICAL, "Missing Core Gear", summary);
            return false;
        }
        if (AutoFarmBridge.disableExternalAutoFarm()) {
            client.player.sendOverlayMessage(Component.literal("autoVoidgloom: paused AutoFarm to avoid conflict."));
            ModNotificationHud.pushToast(ModNotificationHud.Level.WARNING, "AutoFarm Paused", "Disabled to avoid conflict");
        }
        run = new ZealotFarmController(client, loaded);
        run.homeAnchor = client.player.position();
        if (cfg.missingItemPolicy == ModConfig.MissingItemPolicy.ADAPT_AND_WARN
                && (!report.missingCore().isEmpty() || !report.missingRecommended().isEmpty())) {
            run.gearNotice = report.summary(cfg.slayerTier);
            client.player.sendOverlayMessage(Component.literal("autoVoidgloom: " + run.gearNotice));
            ModNotificationHud.pushToast(ModNotificationHud.Level.WARNING, "Gear Advisory", run.gearNotice);
        }
        cfg.macroEnabled = true;
        return true;
    }

    public static String gearNotice() {
        return run == null ? null : run.gearNotice;
    }

    static boolean toggle(Minecraft client, Path options) throws IOException {
        if (run != null && !run.failsafe.locked()) {
            stop(client);
            return false;
        }
        if (run != null) stop(client); // Only an explicit toggle releases an emergency lock.
        return start(client, options);
    }

    public static boolean isActive() {
        return run != null && !run.failsafe.locked() && ModConfig.getInstance().macroEnabled;
    }

    public static FailsafeController.State safetyState() {
        return run == null ? FailsafeController.State.NORMAL : run.failsafe.state();
    }

    /** Read-only telemetry; CPS counts dispatched attacks in the last second, not scheduled clicks. */
    public static HudTelemetry.Engine hudTelemetry(long encounterTick) {
        if (run == null) return HudTelemetry.Engine.unavailable();
        long now = monotonicMs();
        run.attackTimes.removeIf(time -> now - time >= 1000);
        return new HudTelemetry.Engine(true, run.failsafe.state(), run.hudThreat,
                (double) run.attackTimes.size(), run.combat.selectedHead(), run.combat.gazeDuration(),
                Math.clamp(run.survival.wandReadyAt() - encounterTick, 0, 120), run.survival.cloakActive());
    }

    public static void stop(Minecraft client) {
        ZealotFarmController previous = run;
        run = null;
        ModConfig.getInstance().macroEnabled = false;
        if (previous != null) {
            previous.slayerMenu.disarm();
            previous.farmBlacklistUntil.clear();
            previous.laserCalculator.reset();
            liveLaserBeams = List.of();
            previous.movement.clear(client);
            previous.inputs.reset();
            previous.route = List.of();
            previous.routeGoal = null;
            previous.aim.reset();
            previous.orbAnchorPos = null;
            previous.orbActiveUntilTick = -1;
            previous.cachedBestArenaSpot = null;
            previous.cachedBestArenaFrom = null;
            previous.cachedBestArenaTick = -100L;
            previous.preOrbArenaTarget = null;
            previous.preOrbArenaRelocateStartTick = -1L;
            previous.outOfOrbAuraTicks = 0;
            previous.bossDeepBelowOutsideOrbTicks = 0;
            previous.postGlyphOrbReturnUntilTick = -100L;
            previous.farmWarpsForTarget = 0;
            previous.farmTargetMissingLabelTicks = 0;
            previous.pendingBatphoneCommand = null;
            previous.pendingBatphoneAtMs = 0L;
            previous.lastEngagedFarmId = null;
            previous.lastFarmMovePos = null;
            previous.farmTargetHurtBefore = 0;
            previous.farmTargetFirstAttackTick = -1;
            previous.farmTargetMultiHit = false;
            previous.minibossShiftSinceTick = -1;
            previous.wallPushTicks = 0;
            previous.lastEngagedFarmPos = null;
            previous.lastKilledOrHitFarmPos = null;
            previous.lastKilledOrHitFarmTick = -100L;
            previous.renderInterpActive = false;
            previous.lastTrackedBossId = null;
            previous.spawnPreActionStartTick = -1;
            previous.spawnPreActionLatched = false;
            previous.spawnPreActionSummonsUsed = false;
            previous.spawnPreActionSoulcryTick = -100;
            previous.spawnPreActionNextTermTick = -100;
            previous.spawnPreActionBadHealthTick = -1000;
            previous.spawnPreActionWeirdTubaTick = -1000;
            previous.liveArmorProfile = SkyblockItemResolver.ArmorProfile.STANDARD;
            previous.ragnarockChannelUntilTick = -100L;
            previous.ragnarockCastStartTick = -100L;
            previous.ragnarockBuffUntilTick = -100L;
            previous.ragnarockLastHurtTime = 0;
            previous.lastPlayerHurtTick = -100L;
            previous.lastServerSoulcryCooldownUntilCombatTick = -1000L;
            previous.nextBaritoneFallbackTick = -100L;
            previous.lastFailedBaritoneGoal = null;
            previous.farmWhiffTicks = 0;
            previous.farmLastConfirmedHitTick = -100;
            previous.farmTargetLastHp = -1L;
            previous.lastOrbPlacedTick = -1000L;
            previous.orbDistanceSuppressedUntilTick = -1000L;
            previous.orbStandMissingTicks = 0;
            previous.liveRenderFrames = 0;
            previous.renderedSinceLastStep = false;
            previous.noRenderSteps = 0;
            previous.lastRenderFrameNs = 0L;
            previous.renderAimActive = false;
            previous.renderAimEntity = null;
            previous.renderAimStaticPoint = null;
            previous.frameVelYaw = 0.0;
            previous.frameVelPitch = 0.0;
            previous.gcdRemYaw = 0.0;
            previous.gcdRemPitch = 0.0;
            previous.hasRenderExpected = false;
            previous.hasPrevStepRot = false;
            previous.externalSnapTicks.clear();
            previous.committedStrafeDir = 0;
            previous.committedStrafeUntilTick = -100L;
            previous.lastShiftChangeTick = -100L;
            previous.lastAppliedSneak = false;
            previous.lastMoveAppliedTick = -100L;
            previous.orbReturning = false;
            previous.bossPathActiveUntilTick = -100L;
            previous.arenaEscapeTarget = null;
            previous.arenaEscapeUntilTick = -100L;
            previous.arenaEscapeSideDir = 0;
            previous.arenaEscapeMode = 0;
            previous.headBonkEscapeUntilTick = -100L;
            previous.glyphPathLaserJump = false;
            previous.activeGlyphTicksRemaining = 80L;
            previous.lastSoulcryCastTick = -1000L;
            previous.lastKatanaCastMs = 0L;
            previous.lastAbilityAttemptItem = null;
            previous.lastAbilityAttemptMs = 0L;
            previous.soulcryActionBarEverSeen = false;
            previous.silentSoulcryServer = false;
            previous.nextHumanPostAbilityAttackTick = -100L;
            previous.ownOrbEntityId = null;
            previous.knownForeignOrbIds.clear();
            previous.actionBarHp = 0;
            previous.actionBarMaxHp = 0;
            previous.actionBarMana = 0;
            previous.actionBarMaxMana = 0;
            previous.actionBarOverflowMana = 0;
            previous.actionBarVitality = 0;
            previous.actionBarMaxVitality = 0;
            previous.lastActionBarHpTick = -1000L;
            previous.lastActionBarManaTick = -1000L;
            previous.lastActionBarVitalityTick = -1000L;
            previous.pendingVitalityDeduction = 0;
            previous.lastVitalitySpendTick = -1000L;
            previous.vitalityDepletedUntilTick = -1000L;
            previous.lastDrainProcTick = -1000L;
            previous.drainProcsSinceDepletion = 0;
            previous.jumpStartY = Double.NaN;
            previous.jumpMaxDeltaY = 0.0;
            previous.measuredJumpPeakDeltaY = Double.NaN;
            previous.trackingLaserJumpPeak = false;
            previous.farmTargetOnOtherFloor = false;
            previous.roamVerticalDir = 1;
            previous.patrolGoalSetTick = -1000L;
            previous.recentRoamSpots.clear();
            previous.recentFailedPatrolGoals.clear();
            previous.activeLootItemId = null;
            previous.lootApproachStartTick = -100L;
            previous.lootStandStartTick = -100L;
            previous.recentRareDropChatTick = -1000L;
            previous.ignoredLootIds.clear();
            previous.minibossSpawnWaitUntilTick = -100L;
            previous.minibossSpawnSpot = null;
            previous.lastPatrolProgressPos = null;
            previous.patrolStuckTicks = 0;
            previous.lastGlyphProgressPos = null;
            previous.glyphStuckTicks = 0;
            previous.glyphJumpSuppressUntilTick = -100L;
            previous.foreignLaserBeams = List.of();
            previous.foreignLaserCloseForRagnarock = false;
            previous.lastFarmZeroMovePos = null;
            previous.farmZeroMoveTicks = 0;
            previous.combatClockOffset = 0L;
            previous.hasCombatClock = false;
            previous.katanaEverSeenNonGolden = false;
            previous.katanaEverSeenGolden = false;
            previous.katanaWasGolden = false;
            previous.soulcryConfirmedUntilCombatTick = -1000L;
            previous.pendingSoulcryAttemptTick = -1000L;
            previous.consecutiveUnconfirmedSoulcries = 0;
            previous.soulflowEmptyUntilTick = -1000L;
            previous.lastSoulcryBlockLogTick = -1000L;
            previous.lastLaserMinTicksToImpact = Double.POSITIVE_INFINITY;
            previous.elevationEtherwarpRequest = false;
            previous.elevationInstantWarpRequest = false;
            previous.hitshieldInstantWarpRequest = false;
            previous.hitshieldWarpTarget = null;
            previous.hitshieldWarpUntilTick = -100L;
            previous.nextHitshieldWarpTick = -100L;
            previous.elevationShiftPrimedTick = -100L;
            previous.elevationWarpArmUntilTick = -100L;
            previous.lastElevationWarpSentTick = -100L;
            previous.lastElevationWarpSentOrigin = null;
            previous.elevationEtherwarpFailedUntilTick = -100L;
            previous.nextPatrolSearchTick = -100L;
            previous.lastPatrolSearchPos = null;
            previous.nextCrossFloorScanTick = -100L;
            previous.lastCrossFloorScanPos = null;
            previous.nextElevationWarpScanTick = -100L;
            previous.lastElevationWarpScanPlayerPos = null;
            previous.lastElevationWarpScanDest = null;
            previous.recentUnreachableWallMobUntil.clear();
            previous.roamExploreAngle = 0.0;
            previous.roamExploreAngleInitialized = false;
            previous.lastPatrolBestGoalDistSq = Double.POSITIVE_INFINITY;
            previous.consecutivePatrolFailures = 0;
            previous.lastPatrolSuccessPos = null;
            previous.lastLookaheadRouteIdx = -1;
            previous.lastLookaheadRouteRef = null;
        }
    }

    public static void onActionBar(Component message) {
        ZealotFarmController current = run;
        if (current == null || message == null) return;
        String stripped = ChatFormatting.stripFormatting(message.getString());
        if (stripped == null || stripped.isBlank()) return;
        Matcher hpMatch = ACTION_BAR_HP_PATTERN.matcher(stripped);
        if (hpMatch.find()) {
            try {
                int hp = Integer.parseInt(hpMatch.group(1).replace(",", ""));
                int maxHp = Integer.parseInt(hpMatch.group(2).replace(",", ""));
                if (maxHp > 0 && hp >= 0) {
                    current.actionBarHp = Math.min(hp, maxHp * 2);
                    current.actionBarMaxHp = maxHp;
                    current.lastActionBarHpTick = current.tick;
                }
            } catch (NumberFormatException ignored) { }
        }
        Matcher manaMatch = ACTION_BAR_MANA_PATTERN.matcher(stripped);
        if (manaMatch.find()) {
            try {
                int mana = Integer.parseInt(manaMatch.group(1).replace(",", ""));
                int maxMana = Integer.parseInt(manaMatch.group(2).replace(",", ""));
                int overflow = manaMatch.group(3) != null
                        ? Math.max(0, Integer.parseInt(manaMatch.group(3).replace(",", "")))
                        : 0;
                if (maxMana > 0 && mana >= 0) {
                    current.actionBarMana = mana;
                    current.actionBarMaxMana = maxMana;
                    current.actionBarOverflowMana = overflow;
                    current.lastActionBarManaTick = current.tick;
                }
            } catch (NumberFormatException ignored) { }
        }
        Matcher vitMatch = ACTION_BAR_VITALITY_PATTERN.matcher(stripped);
        if (vitMatch.find()) {
            try {
                int vit = Integer.parseInt(vitMatch.group(1).replace(",", ""));
                int maxVit = Integer.parseInt(vitMatch.group(2).replace(",", ""));
                if (maxVit > 0 && vit >= 0) {
                    current.actionBarVitality = Math.min(vit, maxVit * 2);
                    current.actionBarMaxVitality = maxVit;
                    current.lastActionBarVitalityTick = current.tick;
                    if (current.tick > current.lastVitalitySpendTick) {
                        current.pendingVitalityDeduction = 0;
                    }
                    if (vit >= current.resolveVitalityCost(FLORID, 25)) {
                        current.vitalityDepletedUntilTick = -1000L;
                        current.drainProcsSinceDepletion = 0;
                    }
                }
            } catch (NumberFormatException ignored) { }
        }
        String lowerBar = stripped.toLowerCase(Locale.ROOT);
        if (lowerBar.contains("not enough vitality") || lowerBar.contains("don't have enough vitality")) {
            current.noteInsufficientVitality();
        }
        if (lowerBar.contains("(soulcry)")) {
            long clk = current.combatClockTick();
            current.soulcryActionBarEverSeen = true;
            current.soulcryConfirmedUntilCombatTick = clk + 78L;
            current.pendingSoulcryAttemptTick = -1000L;
            current.consecutiveUnconfirmedSoulcries = 0;
            current.combat.rescheduleSoulcry(clk + 80L);
        }
        if (current.ragnarockChannelUntilTick >= 0) {
            Matcher ragCastMatch = ACTION_BAR_RAG_CASTING_PATTERN.matcher(stripped);
            if (ragCastMatch.find()) {
                try {
                    int secs = Math.clamp(Integer.parseInt(ragCastMatch.group(1)), 1, 5);
                    current.ragnarockChannelUntilTick = Math.max(
                            current.ragnarockChannelUntilTick,
                            current.tick + secs * 20L + 16L);
                } catch (NumberFormatException ignored) { }
            } else if (ACTION_BAR_RAG_CASTING_FINAL_PATTERN.matcher(stripped).find()
                    && current.tick >= current.ragnarockCastStartTick + 45L) {
                current.ragnarockChannelUntilTick = Math.min(
                        current.ragnarockChannelUntilTick,
                        current.tick + 6L);
            }
        }
    }

    public static void onBatphoneMenuCommand(String rawCommand) {
        ZealotFarmController current = run;
        if (current == null || rawCommand == null) return;
        String trimmed = rawCommand.strip();
        if (trimmed.startsWith("/")) trimmed = trimmed.substring(1).strip();
        if (!trimmed.toLowerCase(Locale.ROOT).startsWith("cb ")) return;
        long now = monotonicMs();
        if (!current.slayerMenu.isArmed(now)) return;
        current.pendingBatphoneCommand = trimmed;
        current.pendingBatphoneAtMs = now;
    }

    public static void onChatMessage(String rawText) {
        if (run != null && rawText != null) {
            String normalized = ChatFormatting.stripFormatting(rawText);
            if (normalized != null) {
                String trimmed = normalized.strip();
                String lower = trimmed.toLowerCase(Locale.ROOT);
                boolean isPlayerChat = lower.contains(": ");
                boolean staffWhisper = lower.startsWith("from ") && WatchdogDetector.isStaff(trimmed);
                if ((!isPlayerChat && (lower.contains("you were spawned in limbo")
                        || lower.contains("moved to limbo")
                        || lower.contains("a kick occurred in your connection")
                        || lower.contains("evacuating to hub")
                        || lower.contains("important! this server will restart")
                        || lower.contains("macro check")
                        || lower.contains("verify you are human")
                        || lower.contains("you are afk")
                        || lower.contains("captcha")))
                        || staffWhisper) {
                    run.externalHaltReason = "autoVoidgloom: stopped (" + trimmed + ")";
                    run.externalHaltRequested = true;
                }
                if (!lower.contains(": ")) {
                    if (lower.startsWith("your ")
                            && (lower.contains("power orb despawned") || lower.contains("flare despawned"))) {
                        run.clearOwnOrbAnchor(true);
                    }
                    if ((lower.contains("crazy rare drop") || lower.contains("insane drop")
                            || lower.contains("pray rngesus") || lower.contains("extraordinary drop")
                            || lower.contains("very rare drop"))
                            && !lower.contains("twilight arrow poison") && !lower.contains("endersnake rune")) {
                        run.recentRareDropChatTick = run.tick;
                    }
                    if (lower.contains("slayer miniboss!") && ModConfig.getInstance().targetMinibosses) {
                        // ~10% natural human distraction skips waiting; 90% waits briefly for the miniboss to materialize.
                        if (run.random.nextDouble() >= 0.10) {
                            run.minibossSpawnWaitUntilTick = run.tick + 34L;
                            run.minibossSpawnSpot = run.lastKilledOrHitFarmPos != null ? run.lastKilledOrHitFarmPos
                                    : (run.lastEngagedFarmPos != null ? run.lastEngagedFarmPos
                                            : (run.player != null ? run.player.position() : null));
                        }
                    }
                    if (lower.contains("not enough vitality") || lower.contains("don't have enough vitality")) {
                        run.noteInsufficientVitality();
                    }
                    if (lower.contains("not enough soulflow")) {
                        run.soulflowEmptyUntilTick = run.tick + 120L;
                        run.pendingSoulcryAttemptTick = -1000L;
                        run.combat.rescheduleSoulcry(run.combatClockTick() + 120L);
                    }
                    if (lower.contains("ragnarock")
                            && (lower.contains("cancel") || lower.contains("took damage") || lower.contains("interrupted"))) {
                        run.ragnarockChannelUntilTick = -100L;
                        run.ragnarockCastStartTick = -100L;
                        run.ragnarockBuffUntilTick = -100L;
                        run.combat.rescheduleRagnarock(run.combatClockTick() + 400L);
                        AutoFarmMod.LOGGER.info("autoVoidgloom: Ragnarock cancelled by damage (20s cooldown)");
                    } else if (lower.contains("ragnarock")
                            && (lower.contains("gained") || lower.contains("strength"))) {
                        run.ragnarockChannelUntilTick = -100L;
                        run.ragnarockCastStartTick = -100L;
                        run.ragnarockBuffUntilTick = run.tick + 200L;
                        AutoFarmMod.LOGGER.info("autoVoidgloom: Ragnarock Strength buff active (chat)");
                    }
                    long nowMonotonic = monotonicMs();
                    boolean recentKatanaAttempt = nowMonotonic - run.lastKatanaCastMs <= 1600L;
                    if (nowMonotonic - run.lastAbilityAttemptMs <= 1200L || recentKatanaAttempt) {
                        if (run.lastAbilityAttemptItem == Item.RAGNAROCK
                                || (run.ragnarockChannelUntilTick >= 0
                                        && run.tick - run.ragnarockCastStartTick <= 25L
                                        && ABILITY_COOLDOWN_PATTERN.matcher(lower).find())) {
                            Matcher ragCdMatch = ABILITY_COOLDOWN_PATTERN.matcher(lower);
                            if (lower.contains("not enough mana")) {
                                run.ragnarockChannelUntilTick = -100L;
                                run.ragnarockCastStartTick = -100L;
                                run.combat.rescheduleRagnarock(run.combatClockTick() + 20L);
                            } else if (ragCdMatch.find()) {
                                try {
                                    int secs = Math.clamp(Integer.parseInt(ragCdMatch.group(1)), 1, 30);
                                    run.ragnarockChannelUntilTick = -100L;
                                    run.ragnarockCastStartTick = -100L;
                                    run.combat.rescheduleRagnarock(run.combatClockTick() + secs * 20L);
                                } catch (NumberFormatException ignored) { }
                            }
                        } else if (run.lastAbilityAttemptItem == Item.FLORID) {
                            Matcher cdMatch = ABILITY_COOLDOWN_PATTERN.matcher(lower);
                            if (cdMatch.find()) {
                                try {
                                    int secs = Math.clamp(Integer.parseInt(cdMatch.group(1)), 1, 20);
                                    run.survival.rescheduleFlorid(run.combatClockTick() + secs * 20L);
                                } catch (NumberFormatException ignored) { }
                            }
                        } else if (run.lastAbilityAttemptItem == Item.BAD_HEALTH) {
                            Matcher cdMatch = ABILITY_COOLDOWN_PATTERN.matcher(lower);
                            if (cdMatch.find()) {
                                try {
                                    int secs = Math.clamp(Integer.parseInt(cdMatch.group(1)), 1, 10);
                                    run.combat.rescheduleBadHealth(run.combatClockTick() + secs * 20L + 2L);
                                } catch (NumberFormatException ignored) { }
                            }
                        } else if (run.lastAbilityAttemptItem == Item.WEIRD_TUBA) {
                            Matcher cdMatch = ABILITY_COOLDOWN_PATTERN.matcher(lower);
                            if (lower.contains("not enough mana")) {
                                run.combat.rescheduleWeirdTuba(run.combatClockTick() + 20L);
                            } else if (cdMatch.find()) {
                                try {
                                    int secs = Math.clamp(Integer.parseInt(cdMatch.group(1)), 1, 25);
                                    run.combat.rescheduleWeirdTuba(run.combatClockTick() + secs * 20L + 2L);
                                } catch (NumberFormatException ignored) { }
                            }
                        } else if (run.lastAbilityAttemptItem == Item.KATANA
                                || (recentKatanaAttempt
                                        && run.lastAbilityAttemptItem != Item.RAGNAROCK
                                        && run.lastAbilityAttemptItem != Item.WEIRD_TUBA
                                        && run.lastAbilityAttemptItem != Item.BAD_HEALTH
                                        && run.lastAbilityAttemptItem != Item.FLORID
                                        && ABILITY_COOLDOWN_PATTERN.matcher(lower).find())) {
                            Matcher cdMatch = ABILITY_COOLDOWN_PATTERN.matcher(lower);
                            if (cdMatch.find()) {
                                try {
                                    int rawSecs = Integer.parseInt(cdMatch.group(1));
                                    if (run.lastAbilityAttemptItem == Item.KATANA || rawSecs <= 5) {
                                        int secs = Math.clamp(rawSecs, 1, 10);
                                        // Pad +2..5t past secs*20 without crossing the 25t 1s cooldown ceiling.
                                        long delayTicks = secs * 20L + 2L + run.random.nextInt(4);
                                        long combatRetry = run.combatClockTick() + delayTicks;
                                        if (run.consecutiveUnconfirmedSoulcries > 0) {
                                            run.silentSoulcryServer = true;
                                        }
                                        run.pendingSoulcryAttemptTick = -1000L;
                                        run.consecutiveUnconfirmedSoulcries = 0;
                                        run.lastServerSoulcryCooldownUntilCombatTick = Math.max(
                                                run.lastServerSoulcryCooldownUntilCombatTick, combatRetry);
                                        run.combat.rescheduleSoulcry(combatRetry);
                                        run.nextMinibossSoulcry = run.tick + delayTicks;
                                        run.spawnPreActionSoulcryTick = (run.tick + delayTicks) - 84L;
                                    }
                                } catch (NumberFormatException ignored) { }
                            } else if (lower.contains("not enough mana") && run.lastAbilityAttemptItem == Item.KATANA) {
                                long combatRetry = run.combatClockTick() + 18L;
                                run.pendingSoulcryAttemptTick = -1000L;
                                run.consecutiveUnconfirmedSoulcries = 0;
                                run.combat.rescheduleSoulcry(combatRetry);
                                run.nextMinibossSoulcry = run.tick + 18L;
                                run.spawnPreActionSoulcryTick = (run.tick + 18L) - 84L;
                            }
                        } else if (run.lastAbilityAttemptItem == Item.POWER_ORB
                                && lower.contains("not enough mana")) {
                            run.clearOwnOrbAnchor(false);
                            run.orbDistanceSuppressedUntilTick = run.tick + 40L;
                        } else if (run.lastAbilityAttemptItem == Item.WAND
                                && lower.contains("not enough mana")) {
                            run.survival.rescheduleWand(run.combatClockTick() + 18L);
                        } else if (run.lastAbilityAttemptItem == Item.TELEPORT
                                && lower.contains("there are blocks in the way")) {
                            run.nextTeleport = Math.max(run.nextTeleport, run.tick + 35L);
                            run.hitshieldWarpTarget = null;
                            run.hitshieldWarpUntilTick = -100L;
                            run.nextHitshieldWarpTick = Math.max(run.nextHitshieldWarpTick, run.tick + 20L);
                        }
                    }
                }
            }
            run.quest.onChatMessage(rawText, run.tick);
        }
    }

    public static void tick(Minecraft client, Observation observation) {
        if (run == null) return;
        ModConfig cfg = ModConfig.getInstance();
        // Abort timers must run before macroEnabled checks and survive a dimension/player replacement, open GUI, pause, and missing observations.
        if (run.failsafe.locked()) {
            run.tick++;
            run.nowMs = monotonicMs();
            run.failsafe.update(WatchdogDetector.Threat.none(), run.tick, run.nowMs,
                    run.new Adapter(client), failsafeOptions(cfg));
            return;
        }
        if (!cfg.macroEnabled) {
            stop(client);
            return;
        }
        if (AutoFarmBridge.isExternalAutoFarmActive()) {
            stop(client);
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("autoVoidgloom: paused because AutoFarm was enabled."));
            }
            ModNotificationHud.pushToast(ModNotificationHud.Level.WARNING, "Engine Paused", "AutoFarm was enabled");
            return;
        }
        if (run.externalHaltRequested) {
            String reason = run.externalHaltReason != null ? run.externalHaltReason : "autoVoidgloom: stopped safely.";
            AutoFarmMod.LOGGER.info("autoVoidgloom stopped: {}", reason);
            stop(client);
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal(reason));
            }
            ModNotificationHud.pushToast(ModNotificationHud.Level.WARNING, "Engine Halted", reason);
            return;
        }
        if (client.level != run.level || client.player != run.player || client.gameMode == null
                || run.player.isDeadOrDying() || run.player.isSpectator()) {
            AutoFarmMod.LOGGER.info("autoVoidgloom stopped: world/player mismatch (levelMatch={}, playerMatch={}, hasGameMode={}, dead={}, spectator={})",
                    client.level == run.level, client.player == run.player, client.gameMode != null,
                    run.player.isDeadOrDying(), run.player.isSpectator());
            stop(client);
            return;
        }
        if (client.player.getY() < VOID_STOP_Y) {
            if (cfg.voidRescueEnabled && observation != null && run.lastSafePosition != null && client.player.getY() > -30
                    && isTheEnd(client.level, readSidebarLines(client))) {
                run.tick++;
                run.nowMs = monotonicMs();
                run.movement.clear(client);
                run.inputs.reset();
                UUID bossId = observation.view() != null ? observation.view().boss() : null;
                run.watchdog.update(run.tick, position(run.player.position()), position(run.player.getEyePosition()),
                        run.safetySamples(bossId), List.of(),
                        new WatchdogDetector.Options(cfg.watchdogOrbitDetect, cfg.spectatorGazeDetect, cfg.staffTabCheck));
                run.rescueFromVoid(client);
                return;
            }
            AutoFarmMod.LOGGER.info("autoVoidgloom stopped below Y=0 (y={})", client.player.getY());
            stop(client);
            client.player.sendOverlayMessage(Component.literal("autoVoidgloom: engine stopped below Y=0."));
            ModNotificationHud.pushToast(ModNotificationHud.Level.CRITICAL, "Void Boundary Stop", "Player fell below Y=0");
            return;
        }
        try {
            run.step(client, observation);
        } catch (RuntimeException exception) {
            stop(client);
            AutoFarmMod.LOGGER.error("Stopped the Slayer engine after a client error", exception);
            client.player.sendOverlayMessage(Component.literal("autoVoidgloom: engine stopped. See latest.log."));
        }
    }

    private static boolean isTheEnd(ClientLevel level) {
        return isTheEnd(level, List.of());
    }

    private static boolean isTheEnd(ClientLevel level, List<String> sidebarLines) {
        if (level == null) return false;
        try {
            if (level.dimension() != null) {
                if (level.dimension() == Level.END
                        || (level.dimension().identifier() != null && level.dimension().identifier().getPath().contains("end"))) {
                    return true;
                }
            }
            var dt = level.dimensionType();
            if (dt != null && !dt.hasCeiling() && (dt.hasFixedTime() || dt.hasEndFlashes() || dt.hasEnderDragonFight())) {
                return true;
            }
        } catch (Exception ignored) { }
        if (sidebarLines != null) {
            for (String raw : sidebarLines) {
                if (raw == null) continue;
                String lower = raw.toLowerCase(Locale.ROOT);
                if (lower.contains("the end") || lower.contains("dragon's nest")
                        || lower.contains("void sepulture") || lower.contains("zealot bruiser")) {
                    return true;
                }
            }
        }
        return false;
    }

    private void rescueFromVoid(Minecraft client) {
        double sens = 0.5;
        if (client != null && client.options != null && client.options.sensitivity() != null
                && client.options.sensitivity().get() != null) {
            sens = client.options.sensitivity().get();
        }
        float currentPitch = player.getXRot();
        float pitchStep = HumanAimEngine.quantize(-87.5 - currentPitch, sens);
        player.setXRot(Math.clamp(currentPitch + pitchStep, -90.0f, 90.0f));
        aim.reset();
        renderExpectedYaw = player.getYRot();
        renderExpectedPitch = player.getXRot();
        hasRenderExpected = true;
        renderAimActive = false;
        renderAimEntity = null;
        frameVelYaw = 0.0;
        frameVelPitch = 0.0;
        Adapter adapter = new Adapter(client);
        if (ModConfig.getInstance().useAote && adapter.use(Item.TELEPORT)) {
            lastTeleportTick = tick;
        }
        player.sendOverlayMessage(Component.literal("autoVoidgloom: void rescue triggered!"));
        ModNotificationHud.pushToast(ModNotificationHud.Level.WARNING, "Void Rescue", "Attempted upward teleport recovery");
    }

    private static boolean isClientRunnableWhenUnfocused(Minecraft client) {
        if (client == null) return false;
        if (client.isWindowActive()) return true;
        return client.options == null || !client.options.pauseOnLostFocus;
    }

    private static long monotonicMs() { return System.nanoTime() / 1_000_000; }

    public enum TargetRole { NONE, BOSS_DPS, BOSS_SHIELD, BOSS_LASER, BOSS_GLYPH, MINIBOSS, SPAWN_MOB }

    public static Entity visualTarget() {
        return run == null ? null : run.target;
    }

    public static TargetRole visualTargetRole() {
        ZealotFarmController current = run;
        if (current == null || current.target == null) return TargetRole.NONE;
        if (current.farmTarget != null) {
            boolean mini = current.farmTargetKind == FarmTarget.TIER_FOUR_MINIBOSS
                    || current.hasMinibossLabelNearby(current.target);
            return mini ? TargetRole.MINIBOSS : TargetRole.SPAWN_MOB;
        }
        return switch (current.combat.state()) {
            case GLYPH_EVASION -> TargetRole.BOSS_GLYPH;
            case RADIATION_DEFENSE -> TargetRole.BOSS_LASER;
            case HITSHIELD_BURST -> TargetRole.BOSS_SHIELD;
            default -> TargetRole.BOSS_DPS;
        };
    }

    public static List<BlockPos> visualRoute() {
        return run == null ? List.of() : List.copyOf(run.route);
    }

    public static BlockPos visualDestination() {
        return run == null ? null : run.routeGoal;
    }

    public static List<LaserDodgeCalculator.BeamSegment> visualLaserBeams() {
        return liveLaserBeams;
    }

    public static void emergencyAbort(Minecraft client) {
        ModConfig cfg = ModConfig.getInstance();
        cfg.macroEnabled = false;
        String detail = cfg.failsafeAction == null
                ? ModConfig.FailsafeAction.LOBBY_AND_DISCONNECT.label()
                : cfg.failsafeAction.label();
        ModNotificationHud.notifyActivation(false, true, detail);
        if (run != null) {
            long now = monotonicMs();
            run.nowMs = now;
            run.failsafe.triggerEmergencyAbort(run.tick, now, run.new Adapter(client), mapAbortAction(cfg.failsafeAction));
            run.suspend(client);
        }
    }

    private static FailsafeController.Action mapAbortAction(ModConfig.FailsafeAction action) {
        if (action == null) return FailsafeController.Action.LOBBY_AND_DISCONNECT;
        return switch (action) {
            case LOBBY_AND_DISCONNECT -> FailsafeController.Action.LOBBY_AND_DISCONNECT;
            case LOBBY_ONLY -> FailsafeController.Action.LOBBY_ONLY;
            case PAUSE_ONLY -> FailsafeController.Action.PAUSE_ONLY;
        };
    }

    private static FailsafeController.Options failsafeOptions(ModConfig cfg) {
        return new FailsafeController.Options(mapAbortAction(cfg.failsafeAction), cfg.suspiciousMicroGlance);
    }

    static List<String> readSidebarLines(Minecraft client) {
        if (client == null || client.level == null || client.player == null) return List.of();
        try {
            Scoreboard scoreboard = client.level.getScoreboard();
            if (scoreboard == null) return List.of();
            Objective objective = null;
            String playerName = client.player.getScoreboardName();
            PlayerTeam team = playerName == null ? null : scoreboard.getPlayersTeam(playerName);
            if (team != null) {
                objective = team.getColor()
                        .map(TeamColor::displaySlot)
                        .map(scoreboard::getDisplayObjective)
                        .orElse(null);
            }
            if (objective == null) {
                objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
            }
            if (objective == null) return List.of();
            List<PlayerScoreEntry> entries = new ArrayList<>();
            for (PlayerScoreEntry entry : scoreboard.listPlayerScores(objective)) {
                if (entry != null && !entry.isHidden()) entries.add(entry);
            }
            entries.sort(Comparator.comparingInt(PlayerScoreEntry::value).reversed()
                    .thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER));
            List<String> lines = new ArrayList<>(Math.min(entries.size(), 15) + 1);
            Component title = objective.getDisplayName();
            if (title != null) {
                String strippedTitle = ChatFormatting.stripFormatting(title.getString());
                if (strippedTitle != null && !strippedTitle.isBlank()) lines.add(strippedTitle);
            }
            int limit = Math.min(entries.size(), 15);
            for (int i = 0; i < limit; i++) {
                PlayerScoreEntry entry = entries.get(i);
                PlayerTeam entryTeam = scoreboard.getPlayersTeam(entry.owner());
                String formatted = null;
                Component displayComp = entry.display();
                if (displayComp != null) {
                    String candidate = PlayerTeam.formatNameForTeam(entryTeam, displayComp).getString();
                    String strippedCand = ChatFormatting.stripFormatting(candidate);
                    if (strippedCand != null && !strippedCand.isBlank()) {
                        formatted = candidate;
                    }
                }
                if (formatted == null && entryTeam != null) {
                    String combined = entryTeam.getPlayerPrefix().getString() + entryTeam.getPlayerSuffix().getString();
                    String strippedCombined = ChatFormatting.stripFormatting(combined);
                    if (strippedCombined != null && !strippedCombined.isBlank()) {
                        formatted = combined;
                    }
                }
                if (formatted == null) {
                    formatted = PlayerTeam.formatNameForTeam(entryTeam, entry.ownerName()).getString();
                }
                String stripped = ChatFormatting.stripFormatting(formatted);
                if (stripped != null && !stripped.isBlank()) lines.add(stripped);
            }
            return lines;
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    private void step(Minecraft client, Observation observation) {
        tick++;
        nowMs = monotonicMs();
        if (observation != null && observation.view() != null) {
            combatClockOffset = observation.view().tick() - tick;
            hasCombatClock = true;
        }
        ModConfig cfg = ModConfig.getInstance();
        Adapter adapter = new Adapter(client);
        UUID bossId = observation == null ? null : observation.view().boss();
        List<String> tabList = new ArrayList<>();
        if (cfg.staffTabCheck && client.getConnection() != null) {
            try {
                for (var info : client.getConnection().getListedOnlinePlayers()) {
                    if (info.getProfile() != null && info.getProfile().name() != null) {
                        tabList.add(info.getProfile().name());
                    }
                    if (info.getTabListDisplayName() != null) {
                        tabList.add(info.getTabListDisplayName().getString());
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        var threat = watchdog.update(tick, position(player.position()), position(player.getEyePosition()),
                safetySamples(bossId), tabList,
                new WatchdogDetector.Options(cfg.watchdogOrbitDetect, cfg.spectatorGazeDetect, cfg.staffTabCheck));
        hudThreat = threat.level();
        failsafe.update(threat, tick, nowMs, adapter, failsafeOptions(cfg));
        boolean activeBossOverride = !failsafe.locked() && observation != null
                && (observation.pendingBoss()
                        || observation.view().status() == Status.TRACKING
                        || (observation.view().status() == Status.LOST
                                && lastTrackedBossId != null && tick - lastBossSeenTick <= 40));
        if (!failsafe.allowsCombat(nowMs) && !activeBossOverride) {
            if (!failsafe.locked()) {
                defensiveStep(client);
                if (failsafe.allowsEmergencyUtility(nowMs)) {
                    boolean cloakDanger = false;
                    if (observation != null && observation.view() != null) {
                        var view = observation.view();
                        boolean activeLaser = view.radiation() == Radiation.ACTIVE || view.radiation() == Radiation.ESTIMATED_ACTIVE;
                        Entity boss = view.boss() == null ? null : level.getEntity(view.boss());
                        cloakDanger = activeLaser && boss != null && player.position().distanceToSqr(boss.position()) < 36.0;
                    }
                    survival.update(combatClockTick(), healthRatio(), false, cloakDanger, adapter);
                }
            }
            return;
        }
        double dispSq = player.position().distanceToSqr(lastPosition);
        boolean recentOwnTeleport = tick - lastTeleportTick <= 25;
        boolean unexpectedDisplacement = dispSq > MAX_WORLD_DISPLACEMENT_SQUARED
                || (!recentOwnTeleport && dispSq > SHORT_PULL_DISPLACEMENT_SQUARED)
                || (recentOwnTeleport && dispSq > 68.0 * 68.0);
        if (cfg.stopOnWorldTeleport && unexpectedDisplacement) {
            AutoFarmMod.LOGGER.info("autoVoidgloom stopped: unexpected displacement={}m (ticksSinceTp={})",
                    Math.round(Math.sqrt(dispSq)), tick - lastTeleportTick);
            stop(client);
            player.sendOverlayMessage(Component.literal("autoVoidgloom: engine stopped after a position change."));
            ModNotificationHud.pushToast(ModNotificationHud.Level.CRITICAL, "Unexpected Teleport", "Engine stopped on warp/pull");
            return;
        }
        if (hasCaptchaItem(player.getInventory())) {
            stop(client);
            player.sendOverlayMessage(Component.literal("autoVoidgloom: captcha item detected, engine stopped."));
            ModNotificationHud.pushToast(ModNotificationHud.Level.CRITICAL, "Captcha Detected", "Engine halted immediately");
            return;
        }
        lastPosition = player.position();
        if (player.onGround() && player.getY() >= 0) {
            lastSafePosition = player.position();
        }
        if (cfg.autoQuest && !client.isPaused() && isClientRunnableWhenUnfocused(client)
                && client.gui != null && client.gui.screen() instanceof AbstractContainerScreen<?> container
                && slayerMenu.isHandling(container, quest, nowMs)) {
            movement.clear(client);
            inputs.releaseExpired(nowMs);
            inputs.releaseExpiredRight(nowMs);
            quest.onSidebar(QuestController.parseSidebar(readSidebarLines(client), cfg.slayerTier), tick);
            if (slayerMenu.isOngoingOnly(container)) {
                slayerMenu.disarm();
                quest.markActiveFromMenu(tick);
                player.closeContainer();
                return;
            }
            slayerMenu.tick(client, container, cfg.slayerTier, nowMs);
            return;
        }
        String batphoneCmd = pendingBatphoneCommand;
        if (batphoneCmd != null) {
            pendingBatphoneCommand = null;
            if (cfg.autoQuest && !client.isPaused() && isClientRunnableWhenUnfocused(client)
                    && (client.gui == null || client.gui.screen() == null)
                    && nowMs - pendingBatphoneAtMs <= 8_000L) {
                route = List.of();
                routeGoal = null;
                movement.clear(client);
                fdSneaking = false;
                slayerMenu.arm(nowMs, 10_000L);
                adapter.command(batphoneCmd);
                return;
            }
        }
        if (client.isPaused() || (client.gui != null && client.gui.screen() != null) || !isClientRunnableWhenUnfocused(client) || observation == null) {
            suspend(client);
            return;
        }
        refreshLiveTeleportPadStands();
        stepMeasuredRotDeltaDeg = hasPrevStepRot
                ? Math.hypot(HumanAimEngine.wrap(player.getYRot() - prevStepRotYaw), player.getXRot() - prevStepRotPitch)
                : 0.0;
        prevStepRotYaw = player.getYRot();
        prevStepRotPitch = player.getXRot();
        hasPrevStepRot = true;
        if (renderedSinceLastStep) {
            noRenderSteps = 0;
            renderedSinceLastStep = false;
        } else if (liveRenderFrames > 0 && ++noRenderSteps >= 2) {
            liveRenderFrames = 0;
        }
        // Expire held inputs even on ticks without an attack request.
        inputs.releaseExpired(nowMs);
        inputs.releaseExpiredRight(nowMs);
        quest.onSidebar(QuestController.parseSidebar(readSidebarLines(client), cfg.slayerTier), tick);
        boolean canDispatchQuest = cfg.autoQuest
                && !client.isPaused()
                && (client.gui == null || client.gui.screen() == null)
                && isClientRunnableWhenUnfocused(client)
                && failsafe.allowsCombat(nowMs)
                && !observation.pendingBoss()
                && observation.view().status() != Status.LOST;
        int postKillGrace = switch (cfg.autoSlayerMode) {
            case HYPIXEL_AUTO_SLAYER -> 160;
            case AUTO_DETECT -> 60;
            case MANUAL_MADDOX -> 0;
        };
        QuestController.Options questOpts = new QuestController.Options(
                cfg.autoQuest, cfg.slayerCommandCooldownTicks, canDispatchQuest, postKillGrace);
        if (observation.pendingBoss() || observation.view().status() == Status.LOST) {
            boolean resumedLostBoss = false;
            if (!observation.pendingBoss() && tick - lastBossSeenTick <= 40 && lastTrackedBossId != null) {
                Entity lostBoss = level.getEntity(lastTrackedBossId);
                if (lostBoss instanceof EnderMan && lostBoss.isAlive()
                        && player.distanceToSqr(lostBoss) <= 36.0 * 36.0) {
                    View v = observation.view();
                    observation = new Observation(
                            new View(Status.TRACKING, lastTrackedBossId, v.tick(),
                                    v.hp() != null ? v.hp() : lastBossHp, v.secondsLeft(),
                                    v.shield(), v.hitsLeft(), v.shieldRounds(), v.shieldExpected(),
                                    v.radiation(), v.radiationRounds(), v.radiationExpected(),
                                    v.holdingBeacon(), v.releaseObserved(),
                                    v.glyphEligible(), v.headsEligible(),
                                    v.glyphs(), v.heads()),
                            observation.farmTargets(), false);
                    bossId = lastTrackedBossId;
                    resumedLostBoss = true;
                }
            }
            if (!resumedLostBoss) {
                if (observation.pendingBoss()) {
                    BossGearInspector.ReadinessReport liveGear = BossGearInspector.inspect(player, cfg);
                    executeSpawnPreAction(client, adapter, cfg, liveGear, observation, true);
                    return;
                }
                boolean wearingFd = SkyblockItemResolver.isWearingFullFinalDestination(player);
                boolean keepBossSneak = shouldHoldFinalDestinationSneak(cfg, wearingFd)
                        && tick - lastBossSeenTick <= 15;
                if (keepBossSneak) {
                    pauseMovementPreserveSneak(client, true);
                    Vec3 spawnLook = findSpawningBossLookPoint(observation, 16.0);
                    if (spawnLook != null) {
                        lookAt(client, spawnLook);
                    }
                } else {
                    suspend(client);
                }
                return;
            }
        }
        Status status = observation.view().status();
        BossGearInspector.ReadinessReport liveGear = BossGearInspector.inspect(player, cfg);
        liveArmorProfile = liveGear.armorProfile();
        activeShieldStrategy = liveGear.resolvedHitshieldStrategy();
        liveHasExplosiveArrows = BossGearInspector.usesExplosiveArrowSafety(player);
        if (status != Status.SUCCEEDED) {
            lootFinishedForSuccess = false;
            activeLootItemId = null;
            lootApproachStartTick = -100L;
            lootStandStartTick = -100L;
            ignoredLootIds.clear();
        }
        if (status == Status.SUCCEEDED && !lootFinishedForSuccess) {
            lastTrackedBossId = null;
            spawnPreActionStartTick = -1;
            spawnPreActionLatched = false;
            spawnPreActionSummonsUsed = false;
            lastKilledOrHitFarmPos = null;
            lastKilledOrHitFarmTick = -100L;
            fdSneaking = false;
            adapter.cancelPath();
            List<local.voidgloom.combat.IntentArbiter.Intent> lootIntents = new ArrayList<>();
            lootIntents.add(local.voidgloom.combat.IntentArbiter.Intent.of(
                    local.voidgloom.combat.IntentArbiter.Priority.LIFECYCLE_QUEST_LOOT,
                    "quest_loot",
                    () -> {
                        boolean lootDone = pickupLoot(client, adapter);
                        quest.update(tick, false, true, lootDone,
                                () -> tryDispatchSlayer(client, adapter, cfg), questOpts);
                        notifyQuestRetryCap(adapter);
                        if (lootDone || quest.state() != QuestController.State.LOOT) {
                            lootFinishedForSuccess = true;
                        }
                    }
            ));
            arbiter.commit(lootIntents);
            return;
        }
        quest.update(tick, status == Status.TRACKING, false, false,
                () -> tryDispatchSlayer(client, adapter, cfg), questOpts);
        notifyQuestRetryCap(adapter);
        if (status == Status.TRACKING
                || quest.state() == QuestController.State.FARM
                || quest.state() == QuestController.State.SPAWN_PENDING
                || quest.state() == QuestController.State.BOSS) {
            slayerMenu.disarm();
        }
        if (status != Status.TRACKING) {
            lastBossHp = null;
            bossStuckTicks = 0;
            lastBossProgressPos = null;
            lastTrackedBossPos = null;
            preTeleportBossAimPoint = null;
            bossTeleportReactUntilTick = -1;
            orbEquipTick = -100;
            orbHoldUntilTick = -100;
            lastLaserAtAltitude = false;
            lastLaserMinTicksToImpact = Double.POSITIVE_INFINITY;
            bossTickConsecutive = false;
            lastBossCombatState = null;
        ragnarockChannelUntilTick = -100L;
        ragnarockCastStartTick = -100L;
        ragnarockBuffUntilTick = -100L;
        ragnarockLastHurtTime = 0;
        lastPlayerHurtTick = -100L;
        lastServerSoulcryCooldownUntilCombatTick = -1000L;
        lastSoulcryBlockLogTick = -1000L;
        lastLaserMinTicksToImpact = Double.POSITIVE_INFINITY;
            preStateSwitchLookPoint = null;
            stateTurnReactUntilTick = -1;
            stateTurnTriggerTick = -100;
            glyphUrgentForTurn = false;
            activeGlyphTicksRemaining = 80L;
            arenaEscapeTarget = null;
            arenaEscapeUntilTick = -100L;
            arenaEscapeSideDir = 0;
            arenaEscapeMode = 0;
            headBonkEscapeUntilTick = -100L;
            glyphPathLaserJump = false;
            trackingLaserJumpPeak = false;
            lastGlyphWarpSentTick = -100;
            lastGlyphWarpSentOrigin = null;
            consecutiveFailedGlyphWarps = 0;
            glyphWarpFailSuppressUntilTick = -100L;
            lastFailedGlyphWarpOrigin = null;
            lastGlyphProgressPos = null;
            glyphStuckTicks = 0;
            glyphJumpSuppressUntilTick = -100L;
            foreignLaserBeams = List.of();
            foreignLaserCloseForRagnarock = false;
            jumpStartY = Double.NaN;
            jumpMaxDeltaY = 0.0;
            laserCalculator.reset();
            liveLaserBeams = List.of();
            boolean waitingForQuestMenu = cfg.autoQuest
                    && !quest.isRetryCapReached()
                    && (slayerMenu.isArmed(nowMs)
                            || (quest.state() == QuestController.State.START_PENDING && tick - quest.stateEnterTick() <= 200)
                            || pendingBatphoneCommand != null);
            if (waitingForQuestMenu) {
                spawnPreActionStartTick = -1;
                spawnPreActionLatched = false;
                spawnPreActionSummonsUsed = false;
                adapter.cancelPath();
                movement.clear(client);
                fdSneaking = false;
                double hp = healthRatio();
                if (hp < cfg.farmHealHpThreshold) {
                    survival.update(observation.view().tick(), hp, false, false, adapter);
                }
                return;
            }
            recordNearbyDyingEndermanForSpawn();
            boolean sidebarStillFarming = quest.sidebarStatus() == QuestController.SidebarStatus.FARMING_VOIDGLOOM_IV;
            boolean hasOwnSeraphStand = findNearbySeraphStand(16.0) != null;
            long spawnPendingWindow = sidebarStillFarming ? 18L : 100L;
            boolean ownQuestSpawningTrigger = quest.sidebarStatus() == QuestController.SidebarStatus.BOSS_READY
                    || hasOwnSeraphStand
                    || ((quest.state() == QuestController.State.SPAWN_PENDING
                            || quest.state() == QuestController.State.BOSS)
                            && tick >= quest.stateEnterTick()
                            && tick - quest.stateEnterTick() <= spawnPendingWindow);
            if (ownQuestSpawningTrigger) {
                spawnPreActionLatched = true;
            }
            boolean prematureAutopetHold = sidebarStillFarming && !hasOwnSeraphStand
                    && spawnPreActionStartTick >= 0 && tick - spawnPreActionStartTick > 18L;
            boolean activePreActionLatch = spawnPreActionLatched
                    && spawnPreActionStartTick >= 0
                    && tick >= spawnPreActionStartTick
                    && tick - spawnPreActionStartTick <= 90
                    && !prematureAutopetHold
                    && quest.sidebarStatus() != QuestController.SidebarStatus.NONE
                    && quest.sidebarStatus() != QuestController.SidebarStatus.BOSS_SLAIN
                    && quest.sidebarStatus() != QuestController.SidebarStatus.OTHER_SLAYER;
            boolean bossSpawningHold = ownQuestSpawningTrigger || activePreActionLatch;
            if (bossSpawningHold
                    && spawnPreActionStartTick >= 0
                    && tick - spawnPreActionStartTick > 90L
                    && !hasOwnSeraphStand
                    && !observation.pendingBoss()
                    && findSpawningBossLookPoint(observation, 16.0) == null) {
                bossSpawningHold = false;
            }
            if (bossSpawningHold) {
                executeSpawnPreAction(client, adapter, cfg, liveGear, observation, false);
                return;
            }
            spawnPreActionStartTick = -1;
            spawnPreActionLatched = false;
            spawnPreActionSummonsUsed = false;
            if (cfg.farmZealots && cfg.targetMinibosses && tick <= minibossSpawnWaitUntilTick) {
                Entity spawnedMini = findNearbyMinibossEntity(observation, 16.0);
                if (spawnedMini != null) {
                    minibossSpawnWaitUntilTick = -100L;
                    minibossSpawnSpot = null;
                    target = spawnedMini;
                    farmTarget = spawnedMini.getUUID();
                    farmTargetKind = FarmTarget.TIER_FOUR_MINIBOSS;
                    farmTargetMissingLabelTicks = 0;
                    farmTargetOnOtherFloor = false;
                    emptyTargetTicks = 0;
                    patrolGoal = null;
                    patrolGoalSetTick = -1000L;
                    engageFarm(client, adapter);
                    return;
                }
                adapter.cancelPath();
                farmTarget = null;
                farmTargetKind = null;
                farmTargetOnOtherFloor = false;
                target = null;
                boolean keepMiniSneak = (!isNoCombatShiftArmor()
                || cfg.finalDestinationShift == ModConfig.FinalDestinationShiftMode.ALWAYS_IN_COMBAT)
                && cfg.finalDestinationShift != ModConfig.FinalDestinationShiftMode.OFF;
                pauseMovementPreserveSneak(client, keepMiniSneak);
                Vec3 waitLook = minibossSpawnSpot != null ? minibossSpawnSpot.add(0, 1.35, 0) : null;
                if (waitLook != null && player.position().distanceToSqr(waitLook) <= 20.0 * 20.0) {
                    lookAt(client, waitLook);
                }
                return;
            }
            Entity nextFarm = cfg.farmZealots ? selectFarmTarget(observation) : null;
            if (nextFarm == null) {
                target = null;
                farmTarget = null;
                farmTargetKind = null;
                farmTargetMissingLabelTicks = 0;
                farmTargetOnOtherFloor = false;
            } else {
                UUID nextId = nextFarm.getUUID();
                FarmTarget observedKind = observation.farmTargets().get(nextId);
                if (observedKind != null) {
                    farmTargetKind = observedKind;
                    farmTargetMissingLabelTicks = 0;
                } else if (!Objects.equals(nextId, farmTarget)) {
                    farmTargetKind = null;
                    farmTargetMissingLabelTicks = 0;
                }
                target = nextFarm;
                farmTarget = nextId;
            }
            double hp = healthRatio();
            boolean fightingMiniboss = target != null
                    && farmTargetKind == FarmTarget.TIER_FOUR_MINIBOSS
                    && player.distanceToSqr(target) <= 36.0;
            if (survival.cloakActive()) {
                survival.protect(observation.view().tick(), false, adapter);
            }
            boolean allowFarmHeal = hp < cfg.farmHealHpThreshold || (fightingMiniboss && hp < 0.70);
            if (allowFarmHeal) {
                survival.update(combatClockTick(), hp, false, false, adapter);
            }
            if (target == null) {
                fdSneaking = false;
                movement.key(client, client.options.keyShift, false);
                lastGlobalFarmCheckPos = null;
                lastGlobalFarmMoveTick = tick;
                emptyTargetTicks++;
                if (cfg.patrolWhenEmpty && cfg.farmZealots
                        && quest.state() != QuestController.State.START_PENDING
                        && emptyTargetTicks >= 18) {
                    patrolAroundAnchor(client, adapter);
                } else {
                    suspend(client);
                }
            } else {
                emptyTargetTicks = 0;
                patrolGoal = null;
                patrolGoalSetTick = -1000L;
                roamExploreAngleInitialized = false;
                lastPatrolBestGoalDistSq = Double.POSITIVE_INFINITY;
                consecutivePatrolFailures = 0;
                if (homeAnchor == null) {
                    homeAnchor = player.position();
                }
                List<local.voidgloom.combat.IntentArbiter.Intent> farmIntents = new ArrayList<>();
                farmIntents.add(local.voidgloom.combat.IntentArbiter.Intent.of(
                        local.voidgloom.combat.IntentArbiter.Priority.COMBAT_OFFENSE,
                        "zealot_farm",
                        () -> engageFarm(client, adapter)
                ));
                arbiter.commit(farmIntents);
            }
            return;
        }
        emptyTargetTicks = 0;
        patrolGoal = null;
        patrolGoalSetTick = -1000L;
        roamExploreAngleInitialized = false;
        lastPatrolBestGoalDistSq = Double.POSITIVE_INFINITY;
        consecutivePatrolFailures = 0;
        farmTargetOnOtherFloor = false;
        spawnPreActionStartTick = -1;
        spawnPreActionLatched = false;
        spawnPreActionSummonsUsed = false;
        lastKilledOrHitFarmPos = null;
        lastKilledOrHitFarmTick = -100L;
        lastEngagedFarmPos = null;
        lastGlobalFarmCheckPos = null;
        lastGlobalFarmMoveTick = tick;
        lastTrackedBossId = bossId;
        lastBossHp = observation.view().hp();
        if (farmTarget != null) {
            adapter.cancelPath();
            farmTarget = null;
            farmTargetKind = null;
        }
        farmTurnReactUntilTick = -1;
        preSwitchFarmLookPoint = null;
        lastFarmSeenTick = -100;
        target = bossId == null ? null : level.getEntity(bossId);
        if (!(target instanceof EnderMan) || !target.isAlive()) {
            suspend(client);
            return;
        }
        bossTickConsecutive = tick == lastBossSeenTick + 1;
        if (bossTickConsecutive && lastTrackedBossPos != null
                && target.position().distanceToSqr(lastTrackedBossPos) >= 3.8 * 3.8
                && yawErrorTo(target.position()) > 55.0) {
            preTeleportBossAimPoint = lastTrackedBossPos.add(0, target.getBbHeight() * 0.45, 0);
            bossTeleportReactUntilTick = (!glyphUrgentForTurn
                    && combat.state() != VoidgloomStateMachine.State.RADIATION_DEFENSE
                    && yawErrorTo(target.position()) > 60.0)
                    ? tick + 1 + random.nextInt(2)
                    : tick;
        }
        lastTrackedBossPos = target.position();
        lastBossSeenTick = tick;
        reactTo(target.getUUID());
        // Track terrain stalling across boss approach, melee, and Terminator spacing
        double bossHorizDist = Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ());
        boolean movingRequested = client.options != null && (client.options.keyUp.isDown()
                || client.options.keyDown.isDown()
                || client.options.keyLeft.isDown()
                || client.options.keyRight.isDown());
        boolean bossCombatMoving = (combat.state() == VoidgloomStateMachine.State.DPS_ENGAGE
                || combat.state() == VoidgloomStateMachine.State.HITSHIELD_BURST)
                && (bossHorizDist > cfg.bossCombatDistance + 0.7
                        || Math.abs(player.getY() - target.getY()) >= 1.8
                        || movingRequested || player.horizontalCollision);
        if (bossCombatMoving) {
            if (lastBossProgressPos != null && player.position().subtract(lastBossProgressPos).horizontalDistanceSqr() < 0.04 * 0.04) {
                bossStuckTicks++;
            } else {
                bossStuckTicks = 0;
                lastBossProgressPos = player.position();
            }
        } else {
            bossStuckTicks = 0;
            lastBossProgressPos = player.position();
        }
        // Reaction latency gates attacks and ordinary movement, never urgent defensive abilities.
        Position bossPoint = position(aimPoint(target));
        LaserHazard hazard = scanLaserHazard(target);
        boolean foreignLaserThreat = scanForeignLaserThreat(target);
        lastLaserAtAltitude = hazard.beamAtAltitude() || foreignLaserThreat;
        boolean inBossLaserNow = combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE
                || !liveLaserBeams.isEmpty()
                || !foreignLaserBeams.isEmpty();
        if (inBossLaserNow && player.verticalCollision && !player.onGround()
                && player.getDeltaMovement().y <= 0.05
                && !Double.isNaN(lastGroundedPlayerY)
                && player.getY() - lastGroundedPlayerY < 1.85) {
            headBonkEscapeUntilTick = tick + 30L;
        }
        boolean urgentGlyph = false;
        long minGlyphTicks = 80L;
        boolean hasLandedGlyph = false;
        for (var g : observation.view().glyphs()) {
            if (g.stage() == GlyphStage.LANDED && g.deadline() != null) {
                long rem = g.deadline() - tick;
                if (!hasLandedGlyph || rem < minGlyphTicks) {
                    minGlyphTicks = rem;
                    hasLandedGlyph = true;
                }
                if (rem < 25) {
                    urgentGlyph = true;
                }
            }
        }
        activeGlyphTicksRemaining = hasLandedGlyph ? minGlyphTicks : 80L;
        glyphUrgentForTurn = urgentGlyph;
        final Observation bossObs = observation;
        List<local.voidgloom.combat.IntentArbiter.Intent> combatIntents = new ArrayList<>();
        combatIntents.add(local.voidgloom.combat.IntentArbiter.Intent.of(
                local.voidgloom.combat.IntentArbiter.Priority.COMBAT_OFFENSE,
                "voidgloom_boss",
                () -> {
                    if (player.hurtTime > 0) {
                        lastPlayerHurtTick = tick;
                    }
                    if (ragnarockChannelUntilTick >= 0) {
                        if (tick >= ragnarockCastStartTick + 3L && player.hurtTime > ragnarockLastHurtTime) {
                            ragnarockChannelUntilTick = -100L;
                            ragnarockCastStartTick = -100L;
                            ragnarockBuffUntilTick = -100L;
                            combat.rescheduleRagnarock(combatClockTick() + 400L);
                            AutoFarmMod.LOGGER.info("autoVoidgloom: Ragnarock channel interrupted by hurtTime");
                        } else {
                            ragnarockLastHurtTime = player.hurtTime;
                        }
                    }
                    if (ragnarockChannelUntilTick >= 0 && tick >= ragnarockChannelUntilTick) {
                        ragnarockChannelUntilTick = -100L;
                        ragnarockCastStartTick = -100L;
                        ragnarockBuffUntilTick = tick + 200L;
                        AutoFarmMod.LOGGER.info("autoVoidgloom: Ragnarock channel completed -> +1.5x Strength buff active (10s)");
                    }
                    invalidateFarOrb(cfg);
                    updateBossPowerOrbDeployment(client, adapter, cfg, hazard);
                    syncSoulcryState(bossObs.view().tick());
                    fdSneaking = computeBossFdSneak(cfg, liveGear.wearingFinalDestination(), target, adapter);
                    Vec3 ctxEye = combat.state() == VoidgloomStateMachine.State.NUKEKUBI_GAZE
                            ? player.getEyePosition().subtract(0, nukekubiEyeYCompensation(), 0)
                            : player.getEyePosition();
                    combat.update(bossObs, new VoidgloomStateMachine.Context(position(player.position()), position(ctxEye),
                            bossPoint, player.getYRot(), player.getXRot(), healthRatio(), hazard.beamAtAltitude() || foreignLaserThreat, hazard.sweepDirection()), adapter);
                    if (lastBossCombatState == VoidgloomStateMachine.State.GLYPH_EVASION
                            && combat.state() != VoidgloomStateMachine.State.GLYPH_EVASION
                            && hasActiveOrb() && orbDist3D(player.position()) > orbSoftRadius()) {
                        postGlyphOrbReturnUntilTick = tick + 80L;
                        orbReturning = true;
                    }
                    lastBossCombatState = combat.state();
                    if (combat.state() != VoidgloomStateMachine.State.GLYPH_EVASION) {
                        lastGlyphProgressPos = null;
                        glyphStuckTicks = 0;
                    }
                    if (lastMoveAppliedTick != tick
                            || combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE
                            || combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION) {
                        boolean updatedSneak = computeBossFdSneak(cfg, liveGear.wearingFinalDestination(), target, adapter);
                        fdSneaking = updatedSneak;
                        if (updatedSneak != lastAppliedSneak) {
                            lastAppliedSneak = updatedSneak;
                            lastShiftChangeTick = tick;
                        }
                        movement.key(client, client.options.keyShift, fdSneaking);
                    }
                    if (cfg.abortIfNoHealAtLowHp && healthRatio() < 0.22 && !survival.cloakActive()) {
                        if (!liveGear.hasAnyHealing()) {
                            if (healthRatio() < 0.14) {
                                player.sendOverlayMessage(Component.literal("autoVoidgloom: emergency abort (critical HP, no healing items)"));
                                ModNotificationHud.pushToast(ModNotificationHud.Level.CRITICAL, "Critical HP Abort", "No healing items available");
                                emergencyAbort(client);
                                return;
                            }
                            adapter.move(false, true, cfg.orbitInCombat, false);
                        }
                    }
                }
        ));
        arbiter.commit(combatIntents);
    }

    private double healthRatio() {
        double vanilla = player.getHealth() / Math.max(1.0, player.getMaxHealth());
        if (lastActionBarHpTick >= 0 && tick - lastActionBarHpTick <= 25 && actionBarMaxHp > 0) {
            double sb = Math.clamp(actionBarHp / (double) actionBarMaxHp, 0.0, 1.0);
            return Math.min(vanilla, sb);
        }
        return vanilla;
    }

    private int usableActionBarMana() {
        return Math.max(0, actionBarMana) + Math.max(0, actionBarOverflowMana);
    }

    private boolean hasEnoughMana(int minMana, double minRatio) {
        if (lastActionBarManaTick < 0 || tick - lastActionBarManaTick > 30 || actionBarMaxMana <= 0) {
            return true;
        }
        int usable = usableActionBarMana();
        return usable >= minMana && (usable / (double) actionBarMaxMana) >= minRatio;
    }

    private void reactTo(UUID id) {
        if (Objects.equals(reactionTarget, id)) return;
        reactionTarget = id;
        inputs.react(nowMs);
        if (farmTarget == null) {
            aim.reset();
        }
    }

    private void suspend(Minecraft client) {
        fdSneaking = false;
        glyphShiftPrimedTick = -100;
        glyphWarpArmUntilTick = -100;
        lastGlyphWarpSentTick = -100;
        lastGlyphWarpSentOrigin = null;
        consecutiveFailedGlyphWarps = 0;
        glyphWarpFailSuppressUntilTick = -100L;
        lastFailedGlyphWarpOrigin = null;
        elevationShiftPrimedTick = -100L;
        elevationWarpArmUntilTick = -100L;
        lastElevationWarpSentTick = -100L;
        lastElevationWarpSentOrigin = null;
        hitshieldInstantWarpRequest = false;
        hitshieldWarpTarget = null;
        hitshieldWarpUntilTick = -100L;
        nextHitshieldWarpTick = -100L;
        farmTurnReactUntilTick = -1;
        preSwitchFarmLookPoint = null;
        lastFarmSeenTick = -100;
        bossTickConsecutive = false;
        lastBossCombatState = null;
        ragnarockChannelUntilTick = -100L;
        ragnarockCastStartTick = -100L;
        ragnarockBuffUntilTick = -100L;
        ragnarockLastHurtTime = 0;
        lastPlayerHurtTick = -100L;
        lastServerSoulcryCooldownUntilCombatTick = -1000L;
        lastSoulcryBlockLogTick = -1000L;
        lastLaserMinTicksToImpact = Double.POSITIVE_INFINITY;
        stateTurnReactUntilTick = -1;
        stateTurnTriggerTick = -100;
        preStateSwitchLookPoint = null;
        glyphUrgentForTurn = false;
        movement.clear(client);
        route = List.of();
        routeGoal = null;
        lastLookaheadRouteIdx = -1;
        lastLookaheadRouteRef = null;
        inputs.reset();
        reactionTarget = null;
        aim.reset();
        renderInterpActive = false;
        renderAimActive = false;
        renderAimEntity = null;
        hasRenderExpected = false;
        renderSweepSpeedScale = 1.0;
        lastAimDeltaDeg = 0;
        committedStrafeDir = 0;
        committedStrafeUntilTick = -100L;
        lastShiftChangeTick = -100L;
        lastAppliedSneak = false;
        lastMoveAppliedTick = -100L;
        orbReturning = false;
        bossPathActiveUntilTick = -100L;
        arenaEscapeTarget = null;
        arenaEscapeUntilTick = -100L;
        arenaEscapeSideDir = 0;
        arenaEscapeMode = 0;
        headBonkEscapeUntilTick = -100L;
        glyphPathLaserJump = false;
        activeGlyphTicksRemaining = 80L;
        liveTeleportPadStands = List.of();
        lastGlobalFarmCheckPos = null;
        lastGlobalFarmMoveTick = 0L;
        lastGlyphProgressPos = null;
        glyphStuckTicks = 0;
        nextHumanPostAbilityAttackTick = -100L;
        glyphJumpSuppressUntilTick = -100L;
        foreignLaserBeams = List.of();
        foreignLaserCloseForRagnarock = false;
        lastFarmZeroMovePos = null;
        farmZeroMoveTicks = 0;
    }

    private void pauseMovementPreserveSneak(Minecraft client, boolean keepSneak) {
        movement.key(client, client.options.keyUp, false);
        movement.key(client, client.options.keyDown, false);
        movement.key(client, client.options.keyLeft, false);
        movement.key(client, client.options.keyRight, false);
        movement.key(client, client.options.keyJump, false);
        movement.key(client, client.options.keySprint, false);
        movement.key(client, client.options.keyAttack, false);
        fdSneaking = keepSneak;
        movement.key(client, client.options.keyShift, keepSneak);
        route = List.of();
        routeGoal = null;
        renderInterpActive = false;
        renderAimActive = false;
        renderAimEntity = null;
        hasRenderExpected = false;
        renderSweepSpeedScale = 1.0;
        lastAimDeltaDeg = 0;
        committedStrafeDir = 0;
        committedStrafeUntilTick = -100L;
        lastShiftChangeTick = -100L;
        lastAppliedSneak = false;
        lastMoveAppliedTick = -100L;
        orbReturning = false;
        bossPathActiveUntilTick = -100L;
        arenaEscapeTarget = null;
        arenaEscapeUntilTick = -100L;
        arenaEscapeSideDir = 0;
        arenaEscapeMode = 0;
        headBonkEscapeUntilTick = -100L;
        glyphPathLaserJump = false;
        glyphWarpArmUntilTick = -100;
        lastGlyphWarpSentTick = -100;
        lastGlyphWarpSentOrigin = null;
        consecutiveFailedGlyphWarps = 0;
        glyphWarpFailSuppressUntilTick = -100L;
        lastFailedGlyphWarpOrigin = null;
    }

    private void executeSpawnPreAction(Minecraft client, Adapter adapter, ModConfig cfg,
                                       BossGearInspector.ReadinessReport liveGear,
                                       Observation observation, boolean pendingBoss) {
        adapter.cancelPath();
        farmTarget = null;
        farmTargetKind = null;
        lastEngagedFarmId = null;
        farmTurnReactUntilTick = -1;
        preSwitchFarmLookPoint = null;
        Entity spawningBoss = findNearbySpawningSeraphEntity(16.0);
        target = spawningBoss;
        if (spawningBoss == null) {
            renderAimEntity = null;
        }
        if (spawnPreActionStartTick < 0) {
            spawnPreActionStartTick = tick;
        }
        activeShieldStrategy = liveGear.resolvedHitshieldStrategy();
        liveArmorProfile = liveGear.armorProfile();
        liveHasExplosiveArrows = BossGearInspector.usesExplosiveArrowSafety(player);
        boolean keepSneak = (!isNoCombatShiftArmor() || cfg.finalDestinationShift == ModConfig.FinalDestinationShiftMode.ALWAYS_IN_COMBAT)
                && shouldHoldFinalDestinationSneak(cfg, liveGear.wearingFinalDestination());
        Vec3 spawnLook = findSpawningBossLookPoint(observation, 16.0);
        double hp = healthRatio();
        if (hp < cfg.farmHealHpThreshold) {
            survival.update(combatClockTick(), hp, false, false, adapter);
        }
        Vec3 aimPos = spawnLook == null
                ? null
                : ((adapter.useTerminatorForShield() && cfg.terminatorAimFeet)
                        ? new Vec3(spawnLook.x, Math.max(player.getY() + 0.25, spawnLook.y - 0.9), spawnLook.z)
                        : spawnLook);
        long elapsed = tick - spawnPreActionStartTick;
        if (elapsed < 2 || aimPos == null) {
            pauseMovementPreserveSneak(client, keepSneak);
            if (aimPos != null) {
                lookAt(client, aimPos);
            }
            return;
        }
        double horiz = Math.hypot(player.getX() - spawnLook.x, player.getZ() - spawnLook.z);
        boolean deployingSummons = adapter.useSummonsForShield() && !spawnPreActionSummonsUsed
                && hasHotbarRole(SUMMON) && lastUseTick != tick;
        boolean useTerm = adapter.useTerminatorForShield() && hasHotbarRole(TERMINATOR);
        double safeMin = Math.clamp(cfg.terminatorSafeDistance, 2.2, 9.5);
        boolean needBackOff = !deployingSummons && useTerm && liveHasExplosiveArrows && horiz < safeMin
                && angleErrorTo(aimPos) < 35.0
                && !obstacleAhead(false, true, false, false)
                && (!isTerrainModeledUnderPlayer() || !cliffAhead(false, true, false, false));
        if (needBackOff) {
            fdSneaking = false;
            movement.apply(client, new StochasticInputEngine.Motion(false, true, false, false, false, false), false);
        } else {
            Vec3 relocateTo = null;
            if (!deployingSummons && isTerrainModeledUnderPlayer()
                    && isBadArenaSpot(player.position(), ARENA_CLIFF_DEPTH)) {
                Vec3 bestArena = findBestBossArenaSpot(12, ARENA_CLIFF_DEPTH);
                if (bestArena != null && player.position().distanceTo(bestArena) >= 1.5
                        && scoreBossArenaSpot(bestArena, ARENA_CLIFF_DEPTH)
                                >= scoreBossArenaSpot(player.position(), ARENA_CLIFF_DEPTH) + 10.0) {
                    relocateTo = bestArena;
                }
            }
            if (relocateTo != null) {
                steerPreSpawnToward(client, relocateTo, keepSneak);
            } else {
                pauseMovementPreserveSneak(client, keepSneak);
            }
        }
        double angle = lookAt(client, aimPos);
        if (deployingSummons && adapter.use(Item.SUMMON)) {
            spawnPreActionSummonsUsed = true;
            combat.notePreDeployedSummons(combatClockTick());
            return;
        }
        boolean soulcryReady = tick >= Math.max(spawnPreActionSoulcryTick + 84L,
                Math.max(nextMinibossSoulcry, lastSoulcryCastTick + 84L));
        if (!soulcryReady && lastSoulcryCastTick >= 0 && tick - lastSoulcryCastTick < 84L) {
            combat.notePreCastSoulcry(toCombatClock(lastSoulcryCastTick), 84L);
        }
        if (useTerm) {
            if (cfg.useSoulcry && hasHotbarRole(KATANA)
                    && soulcryReady && lastUseTick != tick) {
                if (adapter.use(Item.KATANA)) {
                    spawnPreActionSoulcryTick = tick;
                    lastSoulcryCastTick = tick;
                    combat.notePreCastSoulcry(combatClockTick(), 84L);
                    return;
                }
            }
            selectHotbarRole(TERMINATOR);
            boolean bossImminent = pendingBoss || findNearbySeraphStand(16.0) != null
                    || (elapsed >= 5 && (quest.sidebarStatus() == QuestController.SidebarStatus.BOSS_READY
                            || quest.state() == QuestController.State.SPAWN_PENDING
                            || quest.state() == QuestController.State.BOSS));
            if (isCrimsonMeleeMode() && bossImminent && cfg.useWeirdTuba && hasHotbarRole(WEIRD_TUBA)
                    && healthRatio() >= 0.50 && hasEnoughMana(resolveManaCost(WEIRD_TUBA, 150), 0.0)
                    && lastUseTick != tick && tick >= spawnPreActionWeirdTubaTick + 405L) {
                if (adapter.use(Item.WEIRD_TUBA)) {
                    spawnPreActionWeirdTubaTick = tick;
                    combat.notePreCastWeirdTuba(combatClockTick());
                    return;
                }
            }
            if (bossImminent && angle < 22.0 && (!liveHasExplosiveArrows || horiz >= safeMin - 0.65)
                    && tick >= spawnPreActionNextTermTick && lastUseTick != tick) {
                if (adapter.use(Item.TERMINATOR)) {
                    spawnPreActionNextTermTick = tick + 4 + random.nextInt(2);
                }
            }
            return;
        }
        if (cfg.useSoulcry && hasHotbarRole(KATANA)
                && soulcryReady && lastUseTick != tick) {
            if (adapter.use(Item.KATANA)) {
                spawnPreActionSoulcryTick = tick;
                lastSoulcryCastTick = tick;
                combat.notePreCastSoulcry(combatClockTick(), 84L);
                return;
            }
        }
        boolean bossImminentSpawn = pendingBoss || findNearbySeraphStand(16.0) != null
                || (elapsed >= 5 && (quest.sidebarStatus() == QuestController.SidebarStatus.BOSS_READY
                        || quest.state() == QuestController.State.SPAWN_PENDING
                        || quest.state() == QuestController.State.BOSS));
        if (isCrimsonMeleeMode() && bossImminentSpawn && cfg.useWeirdTuba && hasHotbarRole(WEIRD_TUBA)
                && healthRatio() >= 0.50 && hasEnoughMana(resolveManaCost(WEIRD_TUBA, 150), 0.0)
                && lastUseTick != tick && tick >= spawnPreActionWeirdTubaTick + 405L) {
            if (adapter.use(Item.WEIRD_TUBA)) {
                spawnPreActionWeirdTubaTick = tick;
                return;
            }
        }
        if (isCrimsonMeleeMode() && bossImminentSpawn && cfg.useSwordOfBadHealth && hasHotbarRole(BAD_HEALTH)
                && healthRatio() >= 0.58 && lastUseTick != tick && tick >= spawnPreActionBadHealthTick + 105L) {
            if (adapter.use(Item.BAD_HEALTH)) {
                spawnPreActionBadHealthTick = tick;
                return;
            }
        }
        selectHotbarRole(KATANA);
    }

    private void steerPreSpawnToward(Minecraft client, Vec3 goal, boolean keepSneak) {
        Vec3 steer = goal;
        if (!isOpenClip(player.position(), goal)) {
            List<BlockPos> hopPath = LocalGridPathfinder.findPath(
                    level, player.blockPosition(), BlockPos.containing(goal.x, goal.y, goal.z), 1, 260, true);
            if (hopPath.size() >= 2) {
                BlockPos hop = hopPath.get(1);
                steer = new Vec3(hop.getX() + 0.5, hop.getY(), hop.getZ() + 0.5);
            }
        }
        Vec3 diff = steer.subtract(player.position()).multiply(1, 0, 1);
        if (diff.lengthSqr() < 0.09) {
            pauseMovementPreserveSneak(client, keepSneak);
            return;
        }
        Vec3 dir = diff.normalize();
        Vec3 heading = player.getViewVector(1.0F).multiply(1, 0, 1);
        heading = heading.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : heading.normalize();
        Vec3 leftVec = new Vec3(heading.z, 0, -heading.x);
        double fwdDot = dir.dot(heading);
        double leftDot = dir.dot(leftVec);
        boolean fwd = fwdDot > 0.3 && !obstacleAhead(true, false, false, false)
                && !cliffAhead(true, false, false, false);
        boolean back = !fwd && fwdDot < -0.3 && !obstacleAhead(false, true, false, false)
                && !cliffAhead(false, true, false, false);
        boolean strafeLeft = leftDot > 0.3 && !obstacleAhead(false, false, true, true)
                && !cliffAhead(false, false, true, true);
        boolean strafeRight = leftDot < -0.3 && !obstacleAhead(false, false, true, false)
                && !cliffAhead(false, false, true, false);
        fdSneaking = false;
        movement.apply(client, new StochasticInputEngine.Motion(fwd, back, strafeLeft, strafeRight, false, false), false);
    }

    private boolean computeBossFdSneak(ModConfig cfg, boolean wearingFd, Entity boss, Adapter adapter) {
        var s = combat.state();
        if (hitshieldWarpTarget != null) {
            return false;
        }
        if (tick <= elevationShiftPrimedTick + 1 || tick <= elevationWarpArmUntilTick) {
            return true;
        }
        if (s == VoidgloomStateMachine.State.GLYPH_EVASION) {
            return tick <= glyphShiftPrimedTick + 1 || tick <= glyphWarpArmUntilTick || lastTeleportTick == tick;
        }
        if (isNoCombatShiftArmor() && cfg.finalDestinationShift != ModConfig.FinalDestinationShiftMode.ALWAYS_IN_COMBAT) {
            return false;
        }
        if (s == VoidgloomStateMachine.State.RADIATION_DEFENSE
                || (arenaEscapeMode != 0 && tick <= arenaEscapeUntilTick)) {
            // Release Shift during Laser Phase and arena corner/headroom escapes for full movement speed.
            return false;
        }
        if (boss != null && player.getY() - boss.getY() >= 1.8
                && hasSolidFloorBelow(boss.position(), 2) && boss.getY() > VOID_STOP_Y + 2
                && !(s == VoidgloomStateMachine.State.HITSHIELD_BURST && combat.isTerminatorActive()
                        && route.isEmpty() && clearSight(boss.position().add(0, 0.45, 0)))) {
            // Allow clean walk-off/descent to a boss on solid ground below without Shift edge-holding.
            return false;
        }
        if (s == VoidgloomStateMachine.State.HITSHIELD_BURST && combat.isTerminatorActive() && boss != null) {
            if (!shouldHoldFinalDestinationSneak(cfg, wearingFd)) return false;
            double safeMin = Math.clamp(cfg.terminatorSafeDistance, 2.2, 9.5);
            double horiz = Math.hypot(player.getX() - boss.getX(), player.getZ() - boss.getZ());
            double thresh = fdSneaking ? (safeMin - 0.3) : (safeMin + 0.8);
            if (horiz < thresh) return false;
        }
        boolean fdHold = shouldHoldFinalDestinationSneak(cfg, wearingFd);
        double maxMeleeShift = fdSneaking ? 7.5 : 5.5;
        boolean closeMeleeShift = cfg.meleeBackpedal
                && cfg.finalDestinationShift != ModConfig.FinalDestinationShiftMode.OFF
                && (s == VoidgloomStateMachine.State.DPS_ENGAGE
                        || (s == VoidgloomStateMachine.State.HITSHIELD_BURST && !combat.isTerminatorActive()))
                && boss != null
                && Math.hypot(player.getX() - boss.getX(), player.getZ() - boss.getZ()) <= maxMeleeShift;
        boolean desired = (fdHold || closeMeleeShift)
                && tick > aotvUnsneakUntilTick && tick > terrainUnsneakTick && tick > lastRadiationJumpTick + 2;
        if (desired != fdSneaking
                && tick > aotvUnsneakUntilTick && tick > terrainUnsneakTick && tick > lastRadiationJumpTick + 2
                && !(s == VoidgloomStateMachine.State.HITSHIELD_BURST && combat.isTerminatorActive() && !desired)
                && tick - lastShiftChangeTick < 10) {
            return fdSneaking;
        }
        return desired;
    }

    private boolean selectHotbarRole(HotbarRole role) {
        if (player == null) return false;
        if (isRagnarockChannelingNow() && role != RAGNAROCK && role != FLORID
                && role != END_STONE && role != CLOAK && role != TELEPORT) {
            return false;
        }
        var inv = player.getInventory();
        for (int slot = 0; slot < 9; slot++) {
            if (role.matches(inv.getItem(slot))) {
                inv.setSelectedSlot(slot);
                return true;
            }
        }
        return false;
    }

    private static boolean isPowerOrbStandLabel(String lower) {
        return lower.contains("overflux") || lower.contains("plasmaflux")
                || lower.contains("mana flux") || lower.contains("radiant")
                || lower.contains("sos flare") || lower.contains("alert flare")
                || lower.contains("warning flare");
    }

    private String resolveOwnPowerOrbToken() {
        if (player == null) return "";
        var inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (!POWER_ORB.matches(stack)) continue;
            String id = SkyblockItemResolver.getItemId(stack).toLowerCase(Locale.ROOT);
            String name = SkyblockItemResolver.getCleanName(stack);
            if (id.contains("plasmaflux") || name.contains("plasmaflux")) return "plasmaflux";
            if (id.contains("overflux") || name.contains("overflux")) return "overflux";
            if (id.contains("mana_flux") || name.contains("mana flux")) return "mana flux";
            if (id.contains("radiant") || name.contains("radiant")) return "radiant";
            if (id.contains("sos_flare") || name.contains("sos flare")) return "sos flare";
            if (id.contains("alert_flare") || name.contains("alert flare")) return "alert flare";
            if (id.contains("warning_flare") || name.contains("warning flare")) return "warning flare";
        }
        return "";
    }

    private boolean matchesOwnPowerOrbLabel(String lower) {
        String token = resolveOwnPowerOrbToken();
        return token.isEmpty() ? isPowerOrbStandLabel(lower) : lower.contains(token);
    }

    private void snapshotExistingWorldOrbsAsForeign() {
        knownForeignOrbIds.clear();
        if (level == null || level.entitiesForRendering() == null) return;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || !stand.isAlive() || stand.getCustomName() == null) continue;
            String stripped = ChatFormatting.stripFormatting(stand.getCustomName().getString());
            if (stripped == null || stripped.isBlank()) continue;
            if (isPowerOrbStandLabel(stripped.toLowerCase(Locale.ROOT))) {
                knownForeignOrbIds.add(stand.getUUID());
            }
        }
    }

    private void clearOwnOrbAnchor(boolean clearSuppression) {
        orbAnchorPos = null;
        orbActiveUntilTick = -1;
        outOfOrbAuraTicks = 0;
        bossDeepBelowOutsideOrbTicks = 0;
        postGlyphOrbReturnUntilTick = -100L;
        ownOrbEntityId = null;
        worldOrbStandSeen = false;
        orbStandMissingTicks = 0;
        if (clearSuppression) {
            orbDistanceSuppressedUntilTick = -1000L;
        }
        survival.invalidateOrb();
    }

    private void syncWorldPowerOrb() {
        if (level == null || player == null || player.position() == null) return;
        // Strictly never adopt any world Power Orb unless WE currently have an active self-deployed anchor.
        if (orbAnchorPos == null || tick >= orbActiveUntilTick) {
            ownOrbEntityId = null;
            worldOrbStandSeen = false;
            orbStandMissingTicks = 0;
            return;
        }
        if (ownOrbEntityId != null) {
            Entity bound = level.getEntity(ownOrbEntityId);
            if (bound instanceof ArmorStand stand && stand.isAlive() && stand.position() != null
                    && stand.getCustomName() != null) {
                String stripped = ChatFormatting.stripFormatting(stand.getCustomName().getString());
                if (stripped != null && !stripped.isBlank()
                        && isPowerOrbStandLabel(stripped.toLowerCase(Locale.ROOT))) {
                    orbAnchorPos = new Vec3(stand.getX(), resolveGroundedOrbY(stand), stand.getZ());
                    worldOrbStandSeen = true;
                    orbStandMissingTicks = 0;
                    orbDistanceSuppressedUntilTick = -1000L;
                    Matcher m = ORB_TIMER_PATTERN.matcher(stripped);
                    if (m.find()) {
                        try {
                            long parsedSeconds = Long.parseLong(m.group(1));
                            orbActiveUntilTick = Math.max(tick + 1L, tick + parsedSeconds * 20L);
                        } catch (NumberFormatException ignored) { }
                    }
                    return;
                }
            }
            boolean nearExpectedOrb = orbDist3D(player.position()) <= 14.0;
            if (nearExpectedOrb && ++orbStandMissingTicks >= 40) {
                clearOwnOrbAnchor(false);
            }
            return;
        }
        if (tick >= lastOrbPlacedTick && tick - lastOrbPlacedTick <= 60L) {
            ArmorStand bestOrb = null;
            double bestDistSq = 5.5 * 5.5;
            long parsedSeconds = -1L;
            for (Entity e : level.entitiesForRendering()) {
                if (!(e instanceof ArmorStand stand) || !stand.isAlive() || stand.position() == null) continue;
                if (knownForeignOrbIds.contains(stand.getUUID())) continue;
                if (Math.abs(stand.getY() - player.getY()) > 8.5) continue;
                double dSq = Math.pow(stand.getX() - orbAnchorPos.x, 2) + Math.pow(stand.getZ() - orbAnchorPos.z, 2);
                if (dSq > bestDistSq) continue;
                Component custom = stand.getCustomName();
                if (custom == null) continue;
                String stripped = ChatFormatting.stripFormatting(custom.getString());
                if (stripped == null || stripped.isBlank()) continue;
                String lower = stripped.toLowerCase(Locale.ROOT);
                if (!matchesOwnPowerOrbLabel(lower)) continue;
                bestDistSq = dSq;
                bestOrb = stand;
                parsedSeconds = -1L;
                Matcher m = ORB_TIMER_PATTERN.matcher(stripped);
                if (m.find()) {
                    try {
                        parsedSeconds = Long.parseLong(m.group(1));
                    } catch (NumberFormatException ignored) { }
                }
            }
            if (bestOrb != null) {
                ownOrbEntityId = bestOrb.getUUID();
                orbAnchorPos = new Vec3(bestOrb.getX(), resolveGroundedOrbY(bestOrb), bestOrb.getZ());
                worldOrbStandSeen = true;
                orbStandMissingTicks = 0;
                orbDistanceSuppressedUntilTick = -1000L;
                if (parsedSeconds >= 0L) {
                    orbActiveUntilTick = Math.max(tick + 1L, tick + parsedSeconds * 20L);
                } else if (orbActiveUntilTick <= tick) {
                    orbActiveUntilTick = tick + 200L;
                }
                return;
            }
        }
        if (worldOrbStandSeen) {
            boolean nearExpectedOrb = orbDist3D(player.position()) <= 14.0;
            if (nearExpectedOrb && ++orbStandMissingTicks >= 40) {
                clearOwnOrbAnchor(false);
            }
        }
    }

    private void updateBossPowerOrbDeployment(Minecraft client, Adapter adapter, ModConfig cfg, LaserHazard hazard) {
        boolean orbMissing = orbAnchorPos == null || tick >= orbActiveUntilTick;
        boolean inSafeLaserOrbWindow = combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE
                && orbMissing
                && !isRagnarockChannelingNow()
                && !combat.isHoldingOffForRagnarock()
                && (!hazard.beamAtAltitude() || !player.onGround())
                && healthRatio() >= 0.35;
        double minOrbHp = inSafeLaserOrbWindow ? 0.35 : (orbMissing ? 0.42 : 0.62);
        boolean badOrbWindow = !cfg.usePowerOrb || !hasHotbarRole(POWER_ORB)
                || isRagnarockChannelingNow()
                || (isCrimsonMeleeMode() && tick <= ragnarockBuffUntilTick && healthRatio() >= 0.55)
                || healthRatio() < minOrbHp
                || (hazard.beamAtAltitude() && !inSafeLaserOrbWindow)
                || combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION
                || (combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE && !inSafeLaserOrbWindow)
                || (combat.state() == VoidgloomStateMachine.State.NUKEKUBI_GAZE && healthRatio() < 0.78);
        if (badOrbWindow) {
            orbEquipTick = -100;
            orbHoldUntilTick = -100;
            preOrbArenaTarget = null;
            preOrbArenaRelocateStartTick = -1L;
            return;
        }
        if (orbAnchorPos != null && tick < orbActiveUntilTick) {
            orbEquipTick = -100;
            preOrbArenaTarget = null;
            preOrbArenaRelocateStartTick = -1L;
            if (tick <= orbHoldUntilTick) {
                selectHotbarRole(POWER_ORB);
                movement.key(client, client.options.keyAttack, false);
                lastUseTick = tick;
            }
            return;
        }
        if (tick < orbDistanceSuppressedUntilTick) {
            orbEquipTick = -100;
            return;
        }
        if (!inSafeLaserOrbWindow && orbEquipTick < 0 && isTerrainModeledUnderPlayer()) {
            if (!player.onGround()) {
                return;
            }
            if (isBadArenaSpot(player.position(), ARENA_CLIFF_DEPTH)) {
                boolean urgentFallback = healthRatio() < 0.65
                        || (preOrbArenaRelocateStartTick >= 0 && tick - preOrbArenaRelocateStartTick >= 50L);
                if (!urgentFallback) {
                    Vec3 best = findBestBossArenaSpot(14, ARENA_CLIFF_DEPTH);
                    if (best != null && player.position().distanceTo(best) > 2.0
                            && scoreBossArenaSpot(best, ARENA_CLIFF_DEPTH)
                                    >= scoreBossArenaSpot(player.position(), ARENA_CLIFF_DEPTH) + 10.0) {
                        if (preOrbArenaRelocateStartTick < 0) {
                            preOrbArenaRelocateStartTick = tick;
                        }
                        preOrbArenaTarget = best;
                        return;
                    }
                }
            }
            preOrbArenaTarget = null;
            preOrbArenaRelocateStartTick = -1L;
        }
        if (orbEquipTick < 0) {
            if (lastUseTick == tick || !hasEnoughMana(0, 0.50)) return;
            if (selectHotbarRole(POWER_ORB)) {
                movement.key(client, client.options.keyAttack, false);
                orbEquipTick = tick;
                lastUseTick = tick;
            }
            return;
        }
        long orbSettleTicks = inSafeLaserOrbWindow ? 1L : 4L;
        if (tick < orbEquipTick + orbSettleTicks) {
            selectHotbarRole(POWER_ORB);
            movement.key(client, client.options.keyAttack, false);
            lastUseTick = tick;
            return;
        }
        if (!inSafeLaserOrbWindow && isTerrainModeledUnderPlayer() && !player.onGround() && tick < orbEquipTick + 40) {
            selectHotbarRole(POWER_ORB);
            movement.key(client, client.options.keyAttack, false);
            lastUseTick = tick;
            return;
        }
        orbEquipTick = -100;
        survival.invalidateOrb();
        if (survival.deployOrb(combatClockTick(), adapter)) {
            orbHoldUntilTick = tick + 3;
        }
    }

    private void invalidateFarOrb(ModConfig cfg) {
        syncWorldPowerOrb();
        if (orbAnchorPos == null) return;
        if (tick >= orbActiveUntilTick) {
            clearOwnOrbAnchor(true);
            return;
        }
        boolean glyph = combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION;
        double dist3 = orbDist3D(player.position());
        if (!glyph && target != null && player.getY() - target.getY() >= 4.0
                && orbDist3D(target.position()) > orbHardRadius() + 0.5) {
            bossDeepBelowOutsideOrbTicks++;
        } else {
            bossDeepBelowOutsideOrbTicks = 0;
        }
        if (!glyph && dist3 > 23.5) {
            long remainingCap = Math.min(orbActiveUntilTick, tick + 300L);
            clearOwnOrbAnchor(false);
            orbDistanceSuppressedUntilTick = Math.max(orbDistanceSuppressedUntilTick, remainingCap);
            return;
        }
        if (!glyph && dist3 > 17.5) {
            outOfOrbAuraTicks++;
            if (outOfOrbAuraTicks >= 50 && hasEnoughMana(0, 0.51) && healthRatio() >= 0.62) {
                clearOwnOrbAnchor(false);
            }
        } else {
            outOfOrbAuraTicks = 0;
        }
    }

    private boolean hasActiveOrb() {
        return orbAnchorPos != null && tick < orbActiveUntilTick;
    }

    private double orbSoftRadius() {
        return Math.clamp(ModConfig.getInstance().overfluxTetherRadius, 6.0, 16.0);
    }

    private double orbHardRadius() {
        return Math.min(16.5, Math.max(orbSoftRadius() + 4.0, 15.5));
    }

    private double orbDist3D(Vec3 pos) {
        if (pos == null || orbAnchorPos == null) return 0.0;
        return pos.distanceTo(orbAnchorPos);
    }

    private double resolveGroundedOrbY(ArmorStand stand) {
        if (level == null || !isTerrainModeledUnderPlayer()) return stand.getY();
        BlockPos base = BlockPos.containing(stand.getX(), Math.floor(stand.getY()), stand.getZ());
        for (int dy = 0; dy >= -3; dy--) {
            BlockPos cand = base.offset(0, dy, 0);
            if (isWalkableGoalBlock(cand)) {
                return cand.getY();
            }
        }
        return Math.max(VOID_STOP_Y + 1.0, stand.getY() - 1.0);
    }

    private int countOpenRadialDirectionsAtRadius(Vec3 origin, double radius, int cliffDepth) {
        if (origin == null || level == null) return 8;
        int openCount = 0;
        for (int i = 0; i < 8; i++) {
            double ang = i * (Math.PI / 4.0);
            double dx = Math.cos(ang);
            double dz = Math.sin(ang);
            Vec3 p1 = origin.add(dx * radius * 0.5, 0, dz * radius * 0.5);
            Vec3 p2 = origin.add(dx * radius, 0, dz * radius);
            if (isOpenOrStairClip(origin, p1, cliffDepth) && isOpenOrStairClip(origin, p2, cliffDepth)) {
                openCount++;
            }
        }
        return openCount;
    }

    private boolean isStairOrSlabBlock(BlockPos pos) {
        if (pos == null || level == null) return false;
        var block = level.getBlockState(pos).getBlock();
        return block instanceof StairBlock || block instanceof SlabBlock;
    }

    private int countNearbyStairBlocks(Vec3 pos, int radius) {
        if (pos == null || level == null) return 0;
        BlockPos base = BlockPos.containing(pos.x, pos.y + 0.05, pos.z);
        int count = 0;
        for (int ox = -radius; ox <= radius; ox++) {
            for (int oz = -radius; oz <= radius; oz++) {
                BlockPos cand = base.offset(ox, 0, oz);
                if (isStairOrSlabBlock(cand) || isStairOrSlabBlock(cand.below())) {
                    count++;
                }
            }
        }
        return count;
    }

    private int countNearbySlopeSteps(Vec3 pos, int radius) {
        if (pos == null || level == null) return 0;
        double baseFloorY = findSolidFloorTopBelow(pos.add(0, 0.25, 0), 2);
        if (Double.isNaN(baseFloorY)) baseFloorY = pos.y;
        int bx = (int) Math.floor(pos.x);
        int bz = (int) Math.floor(pos.z);
        int slopeSteps = 0;
        for (int ox = -radius; ox <= radius; ox++) {
            for (int oz = -radius; oz <= radius; oz++) {
                if (ox == 0 && oz == 0) continue;
                double ny = findSolidFloorTopBelow(new Vec3(bx + 0.5 + ox, baseFloorY + 1.5, bz + 0.5 + oz), 3);
                if (!Double.isNaN(ny)) {
                    double diff = Math.abs(ny - baseFloorY);
                    if (diff >= 0.45 && diff <= 2.2) {
                        slopeSteps++;
                    }
                }
            }
        }
        return slopeSteps;
    }

    private boolean isOnOrNearStairs(Vec3 pos) {
        if (pos == null || level == null || !isTerrainModeledUnderPlayer()) return false;
        BlockPos feet = BlockPos.containing(pos.x, pos.y + 0.05, pos.z);
        BlockPos floor = BlockPos.containing(pos.x, pos.y - 0.15, pos.z);
        if (isStairOrSlabBlock(feet) || isStairOrSlabBlock(floor)) {
            return true;
        }
        int stairs = countNearbyStairBlocks(pos, 2);
        if (stairs >= 3) {
            return true;
        }
        int slopes = countNearbySlopeSteps(pos, 2);
        return (stairs >= 1 && slopes >= 3) || slopes >= 7;
    }

    private int countFlatWalkableNeighbors(BlockPos center) {
        int count = 0;
        for (int ox = -2; ox <= 2; ox++) {
            for (int oz = -2; oz <= 2; oz++) {
                BlockPos cand = center.offset(ox, 0, oz);
                if (isWalkableGoalBlock(cand)
                        && !isStairOrSlabBlock(cand)
                        && !isStairOrSlabBlock(cand.below())) {
                    count++;
                }
            }
        }
        return count;
    }

    private boolean isBadArenaSpot(Vec3 pos, int cliffDepth) {
        if (pos == null || level == null || !isTerrainModeledUnderPlayer()) return false;
        BlockPos floorBlock = BlockPos.containing(pos.x, pos.y - 0.1, pos.z);
        return LocalGridPathfinder.isThinPerchBlock(level, floorBlock)
                || isTeleportPadHazardAt(pos)
                || isCliffOrVoid(pos, cliffDepth)
                || isNearCliffOrVoid(pos, 2.5, Math.max(4, cliffDepth))
                || hasLowHardCeiling(pos)
                || !hasClearJumpHeadroom(pos)
                || countOpenRadialDirections(pos, cliffDepth) <= 4
                || isOnOrNearStairs(pos);
    }

    private double scoreBossArenaSpot(Vec3 center, int cliffDepth) {
        int openNear = countOpenRadialDirections(center, cliffDepth);
        int openMid = countOpenRadialDirectionsAtRadius(center, 4.3, cliffDepth);
        int flatArea = countFlatWalkableNeighbors(BlockPos.containing(center.x, center.y, center.z));
        int nearbyStairs = countNearbyStairBlocks(center, 2);
        int nearbySlopes = countNearbySlopeSteps(center, 2);
        boolean stairSpot = isOnOrNearStairs(center);
        double score = openNear * 3.0 + (openNear >= 6 ? 4.0 : 0.0) + (openNear >= 7 ? 3.0 : 0.0);
        score += openMid * 2.0 + (openMid >= 6 ? 4.0 : 0.0);
        score += flatArea * 0.6;
        if (stairSpot) {
            score -= 28.0;
        } else if (nearbyStairs == 0 && nearbySlopes <= 1) {
            score += 10.0;
        }
        score -= nearbyStairs * 3.5 + Math.max(0, nearbySlopes - 1) * 1.8;
        if (hasWideJumpHeadroom(center)) {
            score += 9.0;
        } else if (hasClearJumpHeadroom(center)) {
            score += 2.0;
        } else {
            score -= 14.0;
        }
        if (hasLowHardCeiling(center)) score -= 10.0;
        if (isNearCliffOrVoid(center, 2.5, 5)) {
            score -= 12.0;
        } else if (isNearCliffOrVoid(center, 3.8, 5)) {
            score -= 3.0;
        } else {
            score += 8.0;
        }
        if (isTeleportPadHazardAt(center)
                || LocalGridPathfinder.isThinPerchBlock(level, BlockPos.containing(center.x, center.y - 0.1, center.z))) {
            score -= 25.0;
        }
        score -= Math.max(0.0, player.position().distanceTo(center) - 2.0) * 0.45;
        if (target != null) {
            double bossD = Math.hypot(center.x - target.getX(), center.z - target.getZ());
            if (bossD >= 3.0 && bossD <= 11.0) {
                score += 4.0;
            } else if (bossD > 14.0) {
                score -= (bossD - 14.0) * 1.5;
            }
        }
        return score;
    }

    private Vec3 findBestBossArenaSpot(int searchRadius, int cliffDepth) {
        if (player == null || level == null || !isTerrainModeledUnderPlayer()) return null;
        Vec3 origin = player.position();
        if (cachedBestArenaFrom != null && tick - cachedBestArenaTick <= 10L
                && cachedBestArenaFrom.distanceToSqr(origin) < 2.5 * 2.5) {
            return cachedBestArenaSpot;
        }
        record Cand(Vec3 pos, double score) { }
        List<Cand> cands = new ArrayList<>();
        BlockPos pBlock = player.blockPosition();
        int step = searchRadius <= 8 ? 1 : 2;
        for (int dx = -searchRadius; dx <= searchRadius; dx += step) {
            for (int dz = -searchRadius; dz <= searchRadius; dz += step) {
                if (Math.hypot(dx, dz) > searchRadius) continue;
                BlockPos chosen = null;
                for (int dy : new int[] { 0, 1, -1, 2, -2 }) {
                    BlockPos cand = pBlock.offset(dx, dy, dz);
                    if (isWalkableGoalBlock(cand)) {
                        chosen = cand;
                        break;
                    }
                }
                if (chosen == null) continue;
                Vec3 center = new Vec3(chosen.getX() + 0.5, chosen.getY(), chosen.getZ() + 0.5);
                if (isCliffOrVoid(center, cliffDepth) || isNearCliffOrVoid(center, 2.5, cliffDepth)
                        || isTeleportPadHazardAt(center)
                        || LocalGridPathfinder.isThinPerchBlock(level, chosen.below())
                        || isOnOrNearStairs(center)) {
                    continue;
                }
                if (countOpenRadialDirections(center, cliffDepth) <= 4 || !hasClearJumpHeadroom(center)) continue;
                cands.add(new Cand(center, scoreBossArenaSpot(center, cliffDepth)));
            }
        }
        cands.sort((a, b) -> Double.compare(b.score(), a.score()));
        Vec3 best = null;
        for (int i = 0; i < Math.min(5, cands.size()); i++) {
            Vec3 c = cands.get(i).pos();
            boolean reachable = isOpenClip(origin, c);
            if (!reachable) {
                List<BlockPos> path = LocalGridPathfinder.findPath(
                        level, pBlock, BlockPos.containing(c.x, c.y, c.z), 1, 280, true);
                reachable = path.size() >= 2;
            }
            if (reachable) {
                best = c;
                break;
            }
        }
        cachedBestArenaSpot = best;
        cachedBestArenaFrom = origin;
        cachedBestArenaTick = tick;
        return best;
    }

    private boolean withinOrbTetherIfStepForward() {
        if (orbAnchorPos == null || tick >= orbActiveUntilTick) return true;
        Vec3 heading = player.getViewVector(1.0F).multiply(1, 0, 1);
        if (heading.lengthSqr() < 1e-6) return true;
        heading = heading.normalize();
        double maxR = orbSoftRadius();
        double curDist = orbDist3D(player.position());
        Vec3 stepFwd = player.position().add(heading.scale(1.2));
        double nextDist = orbDist3D(stepFwd);
        return nextDist <= maxR || nextDist < curDist;
    }

    private boolean isOutsideOrbTether() {
        if (orbAnchorPos == null || tick >= orbActiveUntilTick) return false;
        return orbDist3D(player.position()) > orbSoftRadius();
    }

    private boolean withinOrbTetherIfStepBack() {
        if (orbAnchorPos == null || tick >= orbActiveUntilTick) return true;
        Vec3 heading = player.getViewVector(1.0F).multiply(1, 0, 1);
        if (heading.lengthSqr() < 1e-6) return true;
        heading = heading.normalize();
        double maxR = orbSoftRadius();
        double curDist = orbDist3D(player.position());
        Vec3 stepBack = player.position().add(heading.scale(-1.5));
        double nextDist = orbDist3D(stepBack);
        return nextDist <= maxR || nextDist < curDist;
    }

    private long resolvePowerOrbDurationTicks() {
        if (player == null) return 1200L;
        var inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (!POWER_ORB.matches(stack)) continue;
            String id = SkyblockItemResolver.getItemId(stack).toLowerCase(Locale.ROOT);
            String name = SkyblockItemResolver.getCleanName(stack);
            if (id.contains("radiant") || id.contains("mana_flux")
                    || name.contains("radiant") || name.contains("mana flux")) {
                return 600L;
            }
            return 1200L;
        }
        return 1200L;
    }

    private int orbReturnOrbitDirection() {
        Vec3 heading = player.getViewVector(1.0F).multiply(1, 0, 1);
        boolean leftOpen = !obstacleAhead(false, false, true, true);
        boolean rightOpen = !obstacleAhead(false, false, true, false);
        if (heading.lengthSqr() >= 1e-6 && orbAnchorPos != null && tick < orbActiveUntilTick) {
            heading = heading.normalize();
            double leftX = player.getX() + heading.z * 1.5;
            double leftZ = player.getZ() - heading.x * 1.5;
            double rightX = player.getX() - heading.z * 1.5;
            double rightZ = player.getZ() + heading.x * 1.5;
            double leftDistSq = (leftX - orbAnchorPos.x) * (leftX - orbAnchorPos.x)
                    + (leftZ - orbAnchorPos.z) * (leftZ - orbAnchorPos.z);
            double rightDistSq = (rightX - orbAnchorPos.x) * (rightX - orbAnchorPos.x)
                    + (rightZ - orbAnchorPos.z) * (rightZ - orbAnchorPos.z);
            if (leftOpen && (!rightOpen || leftDistSq <= rightDistSq)) return -1;
            if (rightOpen) return 1;
        }
        return leftOpen ? -1 : 1;
    }

    private record LaserHazard(boolean beamAtAltitude, int sweepDirection) { }

    private static Position lerpEyePosition(Entity entity) {
        if (!isFiniteEntity(entity)) return new Position(0.0, 64.0, 0.0);
        try {
            var interp = entity.getInterpolation();
            if (interp != null && interp.hasActiveInterpolation()) {
                Vec3 targetPos = interp.position();
                Vec3 pos = entity.position();
                if (isFiniteVec(targetPos) && isFiniteVec(pos)
                        && Double.isFinite(entity.getEyeHeight()) && targetPos.distanceToSqr(pos) < 64.0) {
                    return new Position(targetPos.x, targetPos.y + entity.getEyeHeight(), targetPos.z);
                }
            }
        } catch (Throwable ignored) { }
        return position(entity.getEyePosition());
    }

    private int resolveVitalityCost(HotbarRole role, int defaultCost) {
        if (player == null || player.getInventory() == null) return defaultCost;
        var inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (!role.matches(stack)) continue;
            var lore = stack.get(DataComponents.LORE);
            if (lore == null) continue;
            for (var line : lore.lines()) {
                String plain = ChatFormatting.stripFormatting(line.getString());
                if (plain == null) continue;
                Matcher m = LORE_VITALITY_COST_PATTERN.matcher(plain);
                if (m.find()) {
                    try {
                        int parsed = Integer.parseInt(m.group(1).replace(",", ""));
                        if (parsed > 0) return Math.clamp(parsed, 1, 500);
                    } catch (NumberFormatException ignored) { }
                }
            }
        }
        return defaultCost;
    }

    private int resolveManaCost(HotbarRole role, int defaultCost) {
        if (player == null || player.getInventory() == null) return defaultCost;
        var inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (!role.matches(stack)) continue;
            var lore = stack.get(DataComponents.LORE);
            if (lore == null) continue;
            for (var line : lore.lines()) {
                String plain = ChatFormatting.stripFormatting(line.getString());
                if (plain == null) continue;
                Matcher m = LORE_MANA_COST_PATTERN.matcher(plain);
                if (m.find()) {
                    try {
                        int parsed = Integer.parseInt(m.group(1).replace(",", ""));
                        if (parsed > 0) return Math.clamp(parsed, 1, 2000);
                    } catch (NumberFormatException ignored) { }
                }
            }
        }
        return defaultCost;
    }

    private double resolveAotvWarpDistance() {
        if (player == null || player.getInventory() == null) return 8.0;
        var inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (!TELEPORT.matches(stack)) continue;
            var lore = stack.get(DataComponents.LORE);
            if (lore == null) continue;
            for (var line : lore.lines()) {
                String plain = ChatFormatting.stripFormatting(line.getString());
                if (plain == null) continue;
                Matcher m = LORE_TELEPORT_BLOCKS_PATTERN.matcher(plain);
                if (m.find()) {
                    try {
                        int parsed = Integer.parseInt(m.group(1));
                        if (parsed > 0) return Math.clamp(parsed, 6.0, 12.0);
                    } catch (NumberFormatException ignored) { }
                }
            }
        }
        return 8.0;
    }

    private boolean hasFreshVitality() {
        return lastActionBarVitalityTick >= 0 && tick - lastActionBarVitalityTick <= 60 && actionBarMaxVitality > 0;
    }

    private int effectiveVitality() {
        if (!hasFreshVitality()) return -1;
        int deduct = (tick - lastVitalitySpendTick <= 16) ? pendingVitalityDeduction : 0;
        long staleTicks = Math.max(0L, tick - lastActionBarVitalityTick);
        int passiveRegen = staleTicks >= 20L
                ? (int) Math.floor((staleTicks / 20.0) * Math.max(1.0, actionBarMaxVitality * 0.05))
                : 0;
        return Math.clamp(actionBarVitality - deduct + passiveRegen, 0, Math.max(actionBarMaxVitality, actionBarVitality));
    }

    private boolean hasEnoughVitality(int cost) {
        if (cost <= 0) return true;
        if (hasFreshVitality()) {
            int eff = effectiveVitality();
            if (tick < vitalityDepletedUntilTick && lastActionBarVitalityTick <= lastVitalitySpendTick && eff < cost) {
                return false;
            }
            return eff >= cost;
        }
        if (tick < vitalityDepletedUntilTick) return false;
        return true;
    }

    private void recordVitalitySpend(int cost) {
        if (cost <= 0) return;
        if (tick - lastVitalitySpendTick > 16) {
            pendingVitalityDeduction = 0;
        }
        pendingVitalityDeduction += cost;
        lastVitalitySpendTick = tick;
    }

    private void noteInsufficientVitality() {
        int floridCost = resolveVitalityCost(FLORID, 25);
        vitalityDepletedUntilTick = Math.max(vitalityDepletedUntilTick, tick + 30L);
        drainProcsSinceDepletion = 0;
        if (hasFreshVitality()) {
            actionBarVitality = Math.min(actionBarVitality, Math.max(0, floridCost - 1));
            pendingVitalityDeduction = 0;
        }
        long combatClk = combatClockTick();
        if (lastAbilityAttemptItem == Item.WAND) {
            survival.rescheduleWand(combatClk + 20L);
        } else {
            survival.rescheduleFlorid(combatClk + 12L);
        }
    }

    private long combatClockTick() {
        return hasCombatClock ? Math.max(0L, tick + combatClockOffset) : tick;
    }

    private long toCombatClock(long controllerTick) {
        return hasCombatClock ? Math.max(0L, controllerTick + combatClockOffset) : controllerTick;
    }

    private ItemStack findHotbarStack(HotbarRole role) {
        if (player == null || player.getInventory() == null) return null;
        var inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (role.matches(stack)) return stack;
        }
        return null;
    }

    private ItemStack findHotbarKatanaStack() {
        return findHotbarStack(KATANA);
    }

    private ItemStack findHotbarTeleportStack() {
        return findHotbarStack(TELEPORT);
    }

    private record ElevationWarpTarget(Vec3 aimPoint, BlockPos floorBlock) { }

    private boolean isElevationEtherwarpInFlight() {
        if (lastElevationWarpSentTick < 0 || lastElevationWarpSentOrigin == null || player == null) {
            return false;
        }
        if (Math.abs(player.position().y - lastElevationWarpSentOrigin.y) >= 1.2
                || player.position().distanceToSqr(lastElevationWarpSentOrigin) > 2.0 * 2.0) {
            lastElevationWarpSentTick = -100L;
            lastElevationWarpSentOrigin = null;
            elevationEtherwarpFailedUntilTick = -100L;
            return false;
        }
        if (tick < lastElevationWarpSentTick || tick - lastElevationWarpSentTick >= 4L) {
            lastElevationWarpSentTick = -100L;
            lastElevationWarpSentOrigin = null;
            elevationEtherwarpFailedUntilTick = tick + 120L;
            return false;
        }
        return true;
    }

    private ElevationWarpTarget findElevationEtherwarpTarget(Vec3 dest, boolean bossMode) {
        if (dest == null || level == null || player == null || dest.y - player.getY() < 1.8) return null;
        if (tick < elevationEtherwarpFailedUntilTick || tick < soulflowEmptyUntilTick) return null;
        ItemStack tpStack = findHotbarTeleportStack();
        if (!SkyblockItemResolver.hasEtherwarp(tpStack)) return null;
        if (lastActionBarManaTick >= 0 && tick - lastActionBarManaTick <= 40
                && actionBarMaxMana > 0 && usableActionBarMana() < 90) {
            return null;
        }
        BlockPos destBlock = BlockPos.containing(dest.x, dest.y, dest.z);
        record Offset(int ox, int oz, int distSq) { }
        List<Offset> offsets = new ArrayList<>(9);
        for (int ox = -1; ox <= 1; ox++) {
            for (int oz = -1; oz <= 1; oz++) {
                offsets.add(new Offset(ox, oz, ox * ox + oz * oz));
            }
        }
        offsets.sort(Comparator.comparingInt(Offset::distSq));
        Vec3 sneakEye = sneakEyePosition();
        int minLandY = player.blockPosition().getY() + 2;
        for (Offset off : offsets) {
            for (int oy : new int[] { 0, -1 }) {
                BlockPos floorPos = destBlock.offset(off.ox(), oy, off.oz()).below();
                ElevationWarpTarget match = tryAimEtherwarpFloor(sneakEye, floorPos, minLandY, bossMode);
                if (match != null) return match;
            }
        }
        // Fallback: if ledge lip occludes the target itself, warp onto the visible front edge at target height.
        var lipClip = level.clip(new ClipContext(
                sneakEye, new Vec3(dest.x, dest.y - 0.35, dest.z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (lipClip.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            BlockPos lipBlock = lipClip.getBlockPos();
            for (int oy : new int[] { -1, -2 }) {
                BlockPos floorPos = new BlockPos(lipBlock.getX(), destBlock.getY() + oy, lipBlock.getZ());
                ElevationWarpTarget match = tryAimEtherwarpFloor(sneakEye, floorPos, minLandY, bossMode);
                if (match != null) return match;
            }
        }
        for (double t : new double[] { 0.80, 0.68, 0.56, 0.44, 0.32 }) {
            int cx = (int) Math.floor(player.getX() + (dest.x - player.getX()) * t);
            int cz = (int) Math.floor(player.getZ() + (dest.z - player.getZ()) * t);
            for (int oy : new int[] { -1, -2 }) {
                BlockPos floorPos = new BlockPos(cx, destBlock.getY() + oy, cz);
                ElevationWarpTarget match = tryAimEtherwarpFloor(sneakEye, floorPos, minLandY, bossMode);
                if (match != null) return match;
            }
        }
        return null;
    }

    private ElevationWarpTarget findDownwardEtherwarpTarget(Vec3 dest) {
        return findDownwardEtherwarpTarget(dest, false);
    }

    private ElevationWarpTarget findDownwardEtherwarpTarget(Vec3 dest, boolean bossMode) {
        if (dest == null || level == null || player == null || player.getY() - dest.y < 3.0) return null;
        if (dest.y <= VOID_STOP_Y + 2 || !hasSolidFloorBelow(dest, 2)) return null;
        if (tick < elevationEtherwarpFailedUntilTick || tick < soulflowEmptyUntilTick) return null;
        ItemStack tpStack = findHotbarTeleportStack();
        if (!SkyblockItemResolver.hasEtherwarp(tpStack)) return null;
        if (lastActionBarManaTick >= 0 && tick - lastActionBarManaTick <= 40
                && actionBarMaxMana > 0 && usableActionBarMana() < 90) {
            return null;
        }
        BlockPos destBlock = BlockPos.containing(dest.x, dest.y, dest.z);
        record Offset(int ox, int oz, int distSq) { }
        int range = bossMode ? 3 : 1;
        List<Offset> offsets = new ArrayList<>((range * 2 + 1) * (range * 2 + 1));
        for (int ox = -range; ox <= range; ox++) {
            for (int oz = -range; oz <= range; oz++) {
                int dSq = ox * ox + oz * oz;
                if (bossMode && dSq > 11) continue;
                offsets.add(new Offset(ox, oz, dSq));
            }
        }
        if (bossMode) {
            // Prefer landing 2.2..3.5m beside the boss rather than directly inside its hitbox.
            offsets.sort(Comparator.comparingDouble(o -> Math.abs(Math.sqrt(o.distSq()) - 2.8)));
        } else {
            offsets.sort(Comparator.comparingInt(Offset::distSq));
        }
        Vec3 sneakEye = sneakEyePosition();
        int maxLandY = player.blockPosition().getY() - 2;
        for (Offset off : offsets) {
            for (int oy : new int[] { 0, -1 }) {
                BlockPos floorPos = destBlock.offset(off.ox(), oy, off.oz()).below();
                ElevationWarpTarget match = tryAimDownwardEtherwarpFloor(sneakEye, floorPos, maxLandY, bossMode);
                if (match != null) return match;
            }
        }
        if (!bossMode) {
            int midX = (int) Math.floor(player.getX() + (dest.x - player.getX()) * 0.65);
            int midZ = (int) Math.floor(player.getZ() + (dest.z - player.getZ()) * 0.65);
            for (int oy : new int[] { -1, -2 }) {
                ElevationWarpTarget match = tryAimDownwardEtherwarpFloor(
                        sneakEye, new BlockPos(midX, destBlock.getY() + oy, midZ), maxLandY, false);
                if (match != null) return match;
            }
        }
        return null;
    }

    private ElevationWarpTarget tryAimDownwardEtherwarpFloor(Vec3 sneakEye, BlockPos floorPos, int maxLandY, boolean bossMode) {
        BlockPos landFeet = floorPos.above();
        if (landFeet.getY() > maxLandY || landFeet.getY() <= (int) VOID_STOP_Y + 2) return null;
        if (!isEtherwarpLandableBlock(floorPos) || LocalGridPathfinder.isThinPerchBlock(level, floorPos)) {
            return null;
        }
        Vec3 feetCenter = Vec3.atBottomCenterOf(landFeet);
        if (isTeleportPadHazardAt(feetCenter)
                || (isTerrainModeledUnderPlayer() && isCliffOrVoid(feetCenter, 8))) {
            return null;
        }
        if (bossMode && hasActiveOrb() && bossDeepBelowOutsideOrbTicks < 50
                && orbDist3D(feetCenter) > orbHardRadius()) {
            return null;
        }
        if (bossMode && (segmentNearLethalLaserBeam(
                        feetCenter.x, feetCenter.y, feetCenter.z, feetCenter.x, feetCenter.z, liveLaserBeams, 1.8)
                || segmentNearLethalLaserBeam(
                        feetCenter.x, feetCenter.y, feetCenter.z, feetCenter.x, feetCenter.z, foreignLaserBeams, 1.8))) {
            return null;
        }
        Vec3 cand = new Vec3(floorPos.getX() + 0.5, floorPos.getY() + 0.94, floorPos.getZ() + 0.5);
        double dist = sneakEye.distanceTo(cand);
        if (dist < 3.2 || dist > 54.0) return null;
        var hit = level.clip(new ClipContext(
                sneakEye, cand, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit instanceof BlockHitResult bh && hit.getType() != HitResult.Type.MISS
                && bh.getBlockPos().equals(floorPos)) {
            return new ElevationWarpTarget(cand, floorPos);
        }
        return null;
    }

    private ElevationWarpTarget tryAimEtherwarpFloor(Vec3 sneakEye, BlockPos floorPos, int minLandY, boolean bossMode) {
        BlockPos landFeet = floorPos.above();
        if (landFeet.getY() < minLandY) return null;
        if (!isEtherwarpLandableBlock(floorPos) || LocalGridPathfinder.isThinPerchBlock(level, floorPos)) {
            return null;
        }
        Vec3 feetCenter = Vec3.atBottomCenterOf(landFeet);
        if (isTeleportPadHazardAt(feetCenter)
                || (isTerrainModeledUnderPlayer() && isCliffOrVoid(feetCenter, 6))) {
            return null;
        }
        if (bossMode && hasActiveOrb() && bossDeepBelowOutsideOrbTicks < 50
                && orbDist3D(feetCenter) > orbHardRadius()) {
            return null;
        }
        if (bossMode && (segmentNearLethalLaserBeam(
                        feetCenter.x, feetCenter.y, feetCenter.z, feetCenter.x, feetCenter.z, liveLaserBeams, 1.8)
                || segmentNearLethalLaserBeam(
                        feetCenter.x, feetCenter.y, feetCenter.z, feetCenter.x, feetCenter.z, foreignLaserBeams, 1.8))) {
            return null;
        }
        double fx = floorPos.getX() + 0.5;
        double fy = floorPos.getY();
        double fz = floorPos.getZ() + 0.5;
        double hx = fx - sneakEye.x;
        double hz = fz - sneakEye.z;
        double hLen = Math.hypot(hx, hz);
        double dirX = hLen > 1e-4 ? hx / hLen : 0.0;
        double dirZ = hLen > 1e-4 ? hz / hLen : 1.0;
        Vec3[] aimCandidates = {
                new Vec3(fx - dirX * 0.36, fy + 0.88, fz - dirZ * 0.36),
                new Vec3(fx - dirX * 0.48, fy + 0.60, fz - dirZ * 0.48)
        };
        for (Vec3 cand : aimCandidates) {
            double dist = sneakEye.distanceTo(cand);
            if (dist < 2.8 || dist > 54.0) continue;
            var hit = level.clip(new ClipContext(
                    sneakEye, cand, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit instanceof BlockHitResult bh && hit.getType() != HitResult.Type.MISS
                    && bh.getBlockPos().equals(floorPos)) {
                return new ElevationWarpTarget(cand, floorPos);
            }
        }
        return null;
    }

    private Vec3 findUpwardInstantTransmissionTarget(Vec3 dest, boolean bossMode) {
        if (dest == null || level == null || player == null || dest.y - player.getY() < 1.8) return null;
        if (player.position().distanceTo(dest) > 28.0) return null;
        if (lastActionBarManaTick >= 0 && tick - lastActionBarManaTick <= 40
                && actionBarMaxMana > 0 && usableActionBarMana() < 45) {
            return null;
        }
        double[] tSamples = { 1.0, 0.75, 0.55 };
        double[] yBoosts = { 1.8, 2.6, 3.4, 1.4 };
        for (double t : tSamples) {
            Vec3 base = t >= 0.999
                    ? dest
                    : new Vec3(
                            player.getX() + (dest.x - player.getX()) * t,
                            dest.y,
                            player.getZ() + (dest.z - player.getZ()) * t);
            double groundTop = findSolidFloorTopBelow(new Vec3(base.x, dest.y + 1.0, base.z), 3);
            if (Double.isNaN(groundTop) || Math.abs(groundTop - dest.y) > 1.8) continue;
            for (double yBoost : yBoosts) {
                Vec3 cand = new Vec3(base.x, groundTop + yBoost, base.z);
                if (isSafeUpwardTeleportRay(cand, dest, bossMode, false)) {
                    return cand;
                }
            }
        }
        return null;
    }

    private boolean isSafeUpwardTeleportRay(Vec3 targetPoint, Vec3 dest, boolean bossMode, boolean checkLiveView) {
        if (targetPoint == null || dest == null || level == null || player == null) return false;
        Vec3 eye = player.getEyePosition();
        Vec3 delta = targetPoint.subtract(eye);
        double dist = delta.length();
        if (dist < 2.8) return false;
        Vec3 targetDir = delta.scale(1.0 / dist);
        Vec3 castDir = targetDir;
        if (checkLiveView) {
            Vec3 view = player.getViewVector(1.0F);
            double viewLen = view.length();
            if (viewLen < 1e-6) return false;
            view = view.scale(1.0 / viewLen);
            if (view.dot(targetDir) < Math.cos(Math.toRadians(15.0))) return false;
            castDir = view;
        }
        double maxWarp = 10.5;
        Vec3 rayEnd = eye.add(castDir.scale(maxWarp));
        var clip = level.clip(new ClipContext(eye, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 landing;
        if (clip != null && clip.getType() != HitResult.Type.MISS) {
            double hitDist = clip.getLocation().distanceTo(eye);
            if (hitDist < 3.0) return false;
            landing = eye.add(castDir.scale(Math.max(1.5, hitDist - 0.85)));
        } else {
            landing = eye.add(castDir.scale(Math.min(8.5, dist)));
        }
        if (landing.y <= player.getY() + 1.1) return false;
        if (landing.y < 2.0 || isTeleportPadHazardAt(landing)) return false;
        BlockPos feet = BlockPos.containing(landing.x, landing.y - 1.35, landing.z);
        BlockPos head = feet.above();
        if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                || !level.getBlockState(head).getCollisionShape(level, head).isEmpty()) {
            return false;
        }
        double floorTop = findSolidFloorTopBelow(landing, 8);
        if (Double.isNaN(floorTop) || Math.abs(floorTop - dest.y) > 2.2) return false;
        if (landing.distanceTo(dest) >= player.position().distanceTo(dest) - 1.0
                && Math.abs(landing.y - dest.y) >= Math.abs(player.getY() - dest.y) - 1.0) {
            return false;
        }
        if (bossMode && (segmentNearLethalLaserBeam(
                        landing.x, floorTop, landing.z, landing.x, landing.z, liveLaserBeams, 1.8)
                || segmentNearLethalLaserBeam(
                        landing.x, floorTop, landing.z, landing.x, landing.z, foreignLaserBeams, 1.8))) {
            return false;
        }
        return true;
    }

    private boolean canElevationWarpTo(Vec3 dest, boolean bossMode) {
        return ModConfig.getInstance().useAote
                && hasHotbarRole(TELEPORT)
                && (findElevationEtherwarpTarget(dest, bossMode) != null
                        || findUpwardInstantTransmissionTarget(dest, bossMode) != null);
    }

    private static boolean isKatanaSoulcryVisualActive(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.is(Items.GOLDEN_SWORD)) return true;
        var itemModel = stack.get(DataComponents.ITEM_MODEL);
        return itemModel != null && itemModel.toString().toLowerCase(Locale.ROOT).contains("golden_sword");
    }

    private void syncSoulcryState(long combatTick) {
        ItemStack katanaStack = findHotbarKatanaStack();
        boolean isGoldenNow = isKatanaSoulcryVisualActive(katanaStack);
        if (isGoldenNow) {
            katanaEverSeenGolden = true;
        }
        if (katanaStack != null && !isGoldenNow) {
            katanaEverSeenNonGolden = true;
        }
        if (katanaEverSeenNonGolden) {
            if (!katanaWasGolden && isGoldenNow) {
                soulcryConfirmedUntilCombatTick = combatTick + 78L;
                lastServerSoulcryCooldownUntilCombatTick = -1000L;
                pendingSoulcryAttemptTick = -1000L;
                consecutiveUnconfirmedSoulcries = 0;
                combat.rescheduleSoulcry(combatTick + 80L);
            } else if (katanaWasGolden && !isGoldenNow) {
                soulcryConfirmedUntilCombatTick = -1000L;
                pendingSoulcryAttemptTick = -1000L;
                consecutiveUnconfirmedSoulcries = 0;
                combat.rescheduleSoulcry(Math.max(combatTick, lastServerSoulcryCooldownUntilCombatTick));
            }
        }
        katanaWasGolden = isGoldenNow;
        long confirmTimeout = katanaEverSeenGolden ? 6L : 10L;
        if (pendingSoulcryAttemptTick >= 0 && tick - pendingSoulcryAttemptTick >= confirmTimeout) {
            if (silentSoulcryServer && !katanaEverSeenGolden && !soulcryActionBarEverSeen) {
                pendingSoulcryAttemptTick = -1000L;
                return;
            }
            boolean hasLiveSignal = katanaEverSeenGolden || soulcryActionBarEverSeen
                    || lastActionBarManaTick >= 0 || lastActionBarHpTick >= 0 || lastActionBarVitalityTick >= 0;
            if (hasLiveSignal && combatTick > soulcryConfirmedUntilCombatTick) {
                pendingSoulcryAttemptTick = -1000L;
                consecutiveUnconfirmedSoulcries++;
                if (consecutiveUnconfirmedSoulcries <= 2) {
                    combat.rescheduleSoulcry(combatTick + 1L);
                } else {
                    // Assume Soulcry landed on servers whose custom resource/bar omits (Soulcry) or golden model.
                    AutoFarmMod.LOGGER.info("autoVoidgloom: Soulcry unconfirmed x3 -> assuming active (70t cd)");
                    combat.rescheduleSoulcry(combatTick + 70L);
                    consecutiveUnconfirmedSoulcries = 0;
                }
            } else if (!hasLiveSignal) {
                pendingSoulcryAttemptTick = -1000L;
            }
        }
    }

    private void noteDrainHit() {
        if (tick - lastDrainProcTick < 5L) return;
        lastDrainProcTick = tick;
        if (tick < vitalityDepletedUntilTick) {
            drainProcsSinceDepletion++;
            if (!hasFreshVitality() && drainProcsSinceDepletion >= 10) {
                vitalityDepletedUntilTick = tick;
            }
        }
    }

    private boolean scanForeignLaserThreat(Entity ownBoss) {
        if (level == null || !isFiniteEntity(player)) {
            foreignLaserBeams = List.of();
            foreignLaserCloseForRagnarock = false;
            return false;
        }
        List<Entity> mountedOthers = null;
        for (Entity e : level.entitiesForRendering()) {
            if (e instanceof EnderMan && e != ownBoss && e.isAlive() && isFiniteEntity(e)
                    && e.getVehicle() instanceof ArmorStand
                    && e.position().distanceToSqr(player.position()) <= 26.0 * 26.0) {
                if (mountedOthers == null) mountedOthers = new ArrayList<>(2);
                mountedOthers.add(e);
            }
        }
        if (mountedOthers == null) {
            foreignLaserBeams = List.of();
            foreignLaserCloseForRagnarock = false;
            return false;
        }
        List<LaserDodgeCalculator.BeamSegment> beams = null;
        boolean threatAtAltitude = false;
        boolean closeForRag = false;
        double py = Double.isNaN(lastGroundedPlayerY) ? player.getY() : lastGroundedPlayerY;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof Guardian guardian) || !e.isAlive() || !isFiniteEntity(e)) continue;
            try {
                if (!guardian.hasActiveAttackTarget()) continue;
                Entity beamTarget = guardian.getActiveAttackTarget();
                if (!isFiniteEntity(beamTarget)) continue;
                Position gEye = lerpEyePosition(guardian);
                Position tEye = lerpEyePosition(beamTarget);
                boolean nearForeignBoss = false;
                for (Entity foreign : mountedOthers) {
                    if (Math.abs(gEye.y() - foreign.getY()) > 6.5 || Math.abs(tEye.y() - foreign.getY()) > 6.5) continue;
                    double abx = tEye.x() - gEye.x();
                    double abz = tEye.z() - gEye.z();
                    double abLenSq = abx * abx + abz * abz;
                    double proj = abLenSq < 1e-4 ? 0.0
                            : Math.clamp(((foreign.getX() - gEye.x()) * abx + (foreign.getZ() - gEye.z()) * abz) / abLenSq, 0.0, 1.0);
                    double segSq = Math.pow(foreign.getX() - (gEye.x() + abx * proj), 2)
                            + Math.pow(foreign.getZ() - (gEye.z() + abz * proj), 2);
                    if (segSq <= 4.0 * 4.0) {
                        nearForeignBoss = true;
                        break;
                    }
                }
                if (!nearForeignBoss) continue;
                var seg = new LaserDodgeCalculator.BeamSegment(guardian.getUUID(), gEye, tEye);
                if (beams == null) beams = new ArrayList<>(4);
                beams.add(seg);
                double abx = tEye.x() - gEye.x();
                double aby = tEye.y() - gEye.y();
                double abz = tEye.z() - gEye.z();
                double abLenSq = abx * abx + abz * abz;
                double pProj = abLenSq < 1e-4 ? 0.0
                        : Math.clamp(((player.getX() - gEye.x()) * abx + (player.getZ() - gEye.z()) * abz) / abLenSq, 0.0, 1.0);
                double beamY = gEye.y() + aby * pProj;
                double pDistSq = Math.pow(player.getX() - (gEye.x() + abx * pProj), 2)
                        + Math.pow(player.getZ() - (gEye.z() + abz * pProj), 2);
                if (pDistSq <= 2.6 * 2.6 && beamY >= py - 0.65 && beamY <= py + 2.15) {
                    threatAtAltitude = true;
                }
                if (pDistSq <= 7.0 * 7.0 && beamY >= py - 2.0 && beamY <= py + 3.5) {
                    closeForRag = true;
                }
            } catch (Throwable ignored) { }
        }
        foreignLaserBeams = beams == null ? List.of() : List.copyOf(beams);
        foreignLaserCloseForRagnarock = closeForRag;
        return threatAtAltitude;
    }

    private LaserHazard scanLaserHazard(Entity boss) {
        if (!isFiniteEntity(boss) || !isFiniteEntity(player)) {
            liveLaserBeams = List.of();
            lastLaserMinTicksToImpact = Double.POSITIVE_INFINITY;
            laserCalculator.reset();
            return new LaserHazard(false, 1);
        }
        Entity basis = boss.getVehicle() instanceof ArmorStand v ? v : boss;
        double relativeYaw = HumanAimEngine.wrap(
                Math.toDegrees(Math.atan2(player.getZ() - boss.getZ(), player.getX() - boss.getX())) - 90 - basis.getYRot());
        double beamAngle = Math.abs(relativeYaw - 90 * Math.rint(relativeYaw / 90));
        double yawRate = Objects.equals(lastBoss, boss.getUUID()) ? HumanAimEngine.wrap(basis.getYRot() - lastBossYaw) : 0.0;
        lastBoss = boss.getUUID();
        lastBossYaw = basis.getYRot();
        boolean mounted = boss.getVehicle() instanceof ArmorStand;
        if (!mounted) {
            liveLaserBeams = List.of();
            lastLaserMinTicksToImpact = Double.POSITIVE_INFINITY;
            laserCalculator.reset();
            return new LaserHazard(false, 1);
        }

        List<Entity> mountedOthers = new ArrayList<>(2);
        for (Entity e : level.entitiesForRendering()) {
            if (e instanceof EnderMan && e != boss && e.isAlive() && isFiniteEntity(e)
                    && e.getVehicle() instanceof ArmorStand) {
                mountedOthers.add(e);
            }
        }
        List<LaserDodgeCalculator.BeamSegment> beams = new ArrayList<>();
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof Guardian guardian) || !e.isAlive() || !isFiniteEntity(e)) continue;
            double guardianDistSq = e.position().distanceToSqr(boss.position());
            if (!Double.isFinite(guardianDistSq) || guardianDistSq > 24.0 * 24.0) continue;
            try {
                if (!guardian.hasActiveAttackTarget()) continue;
                Entity beamTarget = guardian.getActiveAttackTarget();
                if (!isFiniteEntity(beamTarget)) continue;
                Position gEye = lerpEyePosition(guardian);
                Position tEye = lerpEyePosition(beamTarget);
                if (Math.abs(gEye.y() - boss.getY()) > 6.5 || Math.abs(tEye.y() - boss.getY()) > 6.5) continue;
                double abx = tEye.x() - gEye.x();
                double abz = tEye.z() - gEye.z();
                double abLenSq = abx * abx + abz * abz;
                double tProj = abLenSq < 1e-4
                        ? 0.0
                        : Math.clamp(((boss.getX() - gEye.x()) * abx + (boss.getZ() - gEye.z()) * abz) / abLenSq, 0.0, 1.0);
                double segDistSq = Math.pow(boss.getX() - (gEye.x() + abx * tProj), 2)
                        + Math.pow(boss.getZ() - (gEye.z() + abz * tProj), 2);
                if (segDistSq > 4.0 * 4.0) continue;
                boolean belongsToOtherBoss = false;
                for (Entity other : mountedOthers) {
                    double oProj = abLenSq < 1e-4
                            ? 0.0
                            : Math.clamp(((other.getX() - gEye.x()) * abx + (other.getZ() - gEye.z()) * abz) / abLenSq, 0.0, 1.0);
                    double oDistSq = Math.pow(other.getX() - (gEye.x() + abx * oProj), 2)
                            + Math.pow(other.getZ() - (gEye.z() + abz * oProj), 2);
                    if (oDistSq + 0.75 < segDistSq) {
                        belongsToOtherBoss = true;
                        break;
                    }
                }
                if (belongsToOtherBoss) continue;
                beams.add(new LaserDodgeCalculator.BeamSegment(guardian.getUUID(), gEye, tEye));
            } catch (Throwable ignored) { }
        }
        liveLaserBeams = beams.isEmpty() ? List.of() : List.copyOf(beams);

        if (player.onGround() || Double.isNaN(lastGroundedPlayerY) || Math.abs(player.getY() - lastGroundedPlayerY) > 4.5) {
            if (trackingLaserJumpPeak && !player.verticalCollision && jumpMaxDeltaY >= 1.0) {
                measuredJumpPeakDeltaY = Double.isFinite(measuredJumpPeakDeltaY)
                        ? 0.5 * measuredJumpPeakDeltaY + 0.5 * jumpMaxDeltaY
                        : jumpMaxDeltaY;
            }
            lastGroundedPlayerY = player.getY();
            jumpStartY = player.getY();
            jumpMaxDeltaY = 0.0;
            trackingLaserJumpPeak = false;
        } else if (!Double.isNaN(jumpStartY)) {
            trackingLaserJumpPeak = true;
            if (player.verticalCollision && player.getDeltaMovement().y <= 0.05) {
                trackingLaserJumpPeak = false;
            } else {
                jumpMaxDeltaY = Math.max(jumpMaxDeltaY, player.getY() - jumpStartY);
            }
        }
        Position evalPlayerPos = new Position(player.getX(), lastGroundedPlayerY, player.getZ());
        var jumpEffect = player.getEffect(MobEffects.JUMP_BOOST);
        // Hypixel Skyblock God Potions often grant Jump Boost IV without a vanilla client MobEffectInstance.
        int jumpBoostAmp;
        if (jumpEffect != null) {
            jumpBoostAmp = Math.max(2, jumpEffect.getAmplifier());
        } else if (Double.isFinite(measuredJumpPeakDeltaY)) {
            jumpBoostAmp = measuredJumpPeakDeltaY < 2.1 ? -1 : (measuredJumpPeakDeltaY < 3.1 ? 1 : 3);
        } else {
            jumpBoostAmp = 3;
        }
        LaserDodgeCalculator.Result calc = laserCalculator.evaluate(
                evalPlayerPos,
                position(boss.position()),
                jumpBoostAmp,
                ModConfig.getInstance().laserOffsetTicks,
                yawRate,
                beams);
        if (calc.hasLiveBeams()) {
            lastLaserMinTicksToImpact = calc.minTicksToImpact();
            return new LaserHazard(calc.shouldJump(), calc.sweepDirection());
        }
        lastLaserMinTicksToImpact = Double.POSITIVE_INFINITY;
        if (Math.abs(yawRate) < 0.4) {
            return new LaserHazard(false, calc.sweepDirection());
        }
        double leadDeg = Math.clamp(Math.abs(yawRate) * 6.5, 16.0, 34.0);
        boolean fallbackThreat = Math.abs(player.getY() - boss.getY()) < 2.2 && beamAngle < leadDeg;
        return new LaserHazard(fallbackThreat, calc.sweepDirection());
    }

    private static boolean hasCaptchaItem(net.minecraft.world.entity.player.Inventory inv) {
        if (inv == null) return false;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack == null || stack.isEmpty()) continue;
            String name = ChatFormatting.stripFormatting(stack.getHoverName().getString());
            if (name == null) continue;
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.contains("captcha") || lower.contains("verify") || lower.contains("macro check")) {
                return true;
            }
        }
        return false;
    }

    private boolean isCrimsonMeleeMode() {
        return liveArmorProfile == SkyblockItemResolver.ArmorProfile.CRIMSON_WARDEN
                || liveArmorProfile == SkyblockItemResolver.ArmorProfile.CRIMSON;
    }

    private boolean isWardenSlowMode() {
        return liveArmorProfile == SkyblockItemResolver.ArmorProfile.CRIMSON_WARDEN
                || liveArmorProfile == SkyblockItemResolver.ArmorProfile.WARDEN_SLOW;
    }

    private boolean isNoCombatShiftArmor() {
        return isCrimsonMeleeMode() || isWardenSlowMode();
    }

    private boolean isRagnarockChannelingNow() {
        return ragnarockChannelUntilTick >= 0 && tick <= ragnarockChannelUntilTick && hasHotbarRole(RAGNAROCK);
    }

    private static boolean shouldHoldFinalDestinationSneak(ModConfig cfg, boolean wearingFd) {
        if (cfg.finalDestinationShift == null) return false;
        return switch (cfg.finalDestinationShift) {
            case AUTO_WHEN_WEARING -> wearingFd;
            case ALWAYS_IN_COMBAT -> true;
            case OFF -> false;
        };
    }

    private List<WatchdogDetector.Sample> safetySamples(UUID bossId) {
        List<Entity> entities = new ArrayList<>();
        List<Entity> ownLabels = new ArrayList<>();
        if (!isFiniteEntity(player)) return List.of();
        String name = player.getGameProfile().name().toLowerCase(Locale.ROOT);
        for (Entity entity : level.entitiesForRendering()) {
            if (entity == player || !entity.isAlive() || !isFiniteEntity(entity)) continue;
            double distSq = player.distanceToSqr(entity);
            if (!Double.isFinite(distSq) || distSq > 32 * 32) continue;
            entities.add(entity);
            if (entity instanceof ArmorStand && ownedName(entity, name)) ownLabels.add(entity);
        }
        Set<UUID> summons = new HashSet<>();
        for (Entity entity : entities) {
            if (entity instanceof OwnableEntity ownable && ownable.getOwnerReference() != null
                    && player.getUUID().equals(ownable.getOwnerReference().getUUID()) || ownedName(entity, name)) {
                summons.add(entity.getUUID());
            } else if (!(entity instanceof ArmorStand) && ownLabels.stream().anyMatch(label ->
                    Math.hypot(label.getX() - entity.getX(), label.getZ() - entity.getZ()) < 0.8
                            && label.getY() >= entity.getY() && label.getY() - entity.getY() < 3)) {
                summons.add(entity.getUUID());
            }
        }
        List<WatchdogDetector.Sample> result = new ArrayList<>();
        boolean modelTerrain = isTerrainModeledUnderPlayer();
        for (Entity entity : entities) {
            // Hypixel Watchdog bots and Staff spectators are Player entities; exclude NPC mobs/pets/projectiles
            // AND ordinary visible/grounded Skyblock players fighting in Void Sepulture so they never freeze combat.
            boolean nonPlayer = !(entity instanceof Player);
            boolean visibleNonSpectatorPlayer = entity instanceof Player && !entity.isInvisible() && !entity.isSpectator();
            boolean groundedOnSolidFloor = modelTerrain && !entity.isSpectator() && hasRawSolidFloorBelow(entity.position(), 3);
            boolean excluded = nonPlayer || entity instanceof ArmorStand || entity.getUUID().equals(bossId)
                    || summons.contains(entity.getUUID()) || visibleNonSpectatorPlayer || groundedOnSolidFloor;
            result.add(new WatchdogDetector.Sample(entity.getUUID(), position(entity.position()), position(entity.getEyePosition()),
                    position(entity.getViewVector(1)), entity.isSpectator(), entity.isInvisible(), excluded));
        }
        return result;
    }

    private static boolean ownedName(Entity entity, String playerName) {
        if (entity.getCustomName() == null) return false;
        String text = ChatFormatting.stripFormatting(entity.getCustomName().getString()).toLowerCase(Locale.ROOT);
        return text.contains(playerName + "'s ") || text.contains("summoned by: " + playerName);
    }

    private boolean isBlacklistedFarmTarget(UUID id) {
        Long until = farmBlacklistUntil.get(id);
        if (until == null) return false;
        if (tick >= until) {
            farmBlacklistUntil.remove(id);
            return false;
        }
        return true;
    }

    private boolean hasSlayerBossLabelNearby(Entity enderman) {
        return hasNearbyStandLabel(enderman, 2.2, "voidgloom seraph", "slayer boss", "spawned by:");
    }

    private boolean hasMinibossLabelNearby(Entity enderman) {
        return hasNearbyStandLabel(enderman, 2.6, "voidling devotee", "voidling radical", "voidcrazed maniac");
    }

    private Entity findNearbyMinibossEntity(Observation observation, double radius) {
        if (level == null || !isFiniteEntity(player)) return null;
        double maxSq = radius * radius;
        Entity best = null;
        double bestSq = maxSq;
        if (observation != null && observation.farmTargets() != null) {
            for (var entry : observation.farmTargets().entrySet()) {
                if (entry.getValue() != FarmTarget.TIER_FOUR_MINIBOSS || isBlacklistedFarmTarget(entry.getKey())) continue;
                Entity e = level.getEntity(entry.getKey());
                if (!(e instanceof EnderMan) || !isFiniteEntity(e) || isEffectivelyDeadFarmMob(e) || e.isInvisible()) continue;
                if (Math.abs(e.getY() - player.getY()) > 4.5) continue;
                double dSq = player.distanceToSqr(e);
                if (Double.isFinite(dSq) && dSq <= bestSq) {
                    bestSq = dSq;
                    best = e;
                }
            }
        }
        if (best != null) return best;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof EnderMan) || !isFiniteEntity(e) || isEffectivelyDeadFarmMob(e) || e.isInvisible()) continue;
            if (isBlacklistedFarmTarget(e.getUUID())) continue;
            if (Math.abs(e.getY() - player.getY()) > 4.5) continue;
            double dSq = player.distanceToSqr(e);
            if (!Double.isFinite(dSq) || dSq > bestSq) continue;
            if (hasMinibossLabelNearby(e)) {
                bestSq = dSq;
                best = e;
            }
        }
        return best;
    }

    private boolean hasNearbyStandLabel(Entity entity, double maxHorizDist, String... tokens) {
        if (!isFiniteEntity(entity) || level == null) return false;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || !stand.isAlive() || !isFiniteEntity(stand)) continue;
            if (Math.hypot(stand.getX() - entity.getX(), stand.getZ() - entity.getZ()) > maxHorizDist) continue;
            double dy = stand.getY() - entity.getY();
            if (dy < -0.5 || dy > 5.8) continue;
            Component custom = stand.getCustomName();
            if (custom == null) continue;
            String text = ChatFormatting.stripFormatting(custom.getString());
            if (text == null) continue;
            String lower = text.toLowerCase(Locale.ROOT);
            for (String token : tokens) {
                if (lower.contains(token)) return true;
            }
        }
        return false;
    }

    private boolean hasForeignOwnerLabelNearby(Entity entity, String selfName) {
        if (!isFiniteEntity(entity) || level == null) return false;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || !stand.isAlive() || !isFiniteEntity(stand)) continue;
            if (Math.hypot(stand.getX() - entity.getX(), stand.getZ() - entity.getZ()) > 2.4) continue;
            double dy = stand.getY() - entity.getY();
            if (dy < -3.5 || dy > 5.8) continue;
            Component custom = stand.getCustomName();
            if (custom == null) continue;
            String text = ChatFormatting.stripFormatting(custom.getString());
            if (text == null) continue;
            String lower = text.toLowerCase(Locale.ROOT);
            int spawnedIdx = lower.indexOf("spawned by:");
            if (spawnedIdx >= 0) {
                String tail = lower.substring(spawnedIdx + "spawned by:".length()).strip();
                if (!tail.isEmpty() && !selfName.isEmpty() && !tail.equals(selfName) && !tail.startsWith(selfName + " ")) {
                    return true;
                }
            }
            int slayerIdx = lower.indexOf("'s slayer");
            if (slayerIdx > 0 && !selfName.isEmpty()) {
                String ownerToken = lower.substring(0, slayerIdx).strip();
                if (!ownerToken.equals(selfName) && !ownerToken.endsWith(" " + selfName)) {
                    return true;
                }
            }
        }
        return false;
    }

    private Entity findNearbySpawningSeraphEntity(double maxHorizDist) {
        if (level == null || !isFiniteEntity(player)) return null;
        ArmorStand ownStand = findNearbySeraphStand(maxHorizDist);
        if (ownStand == null) return null;
        String selfName = player.getGameProfile() != null && player.getGameProfile().name() != null
                ? player.getGameProfile().name().toLowerCase(Locale.ROOT)
                : "";
        Entity best = null;
        double bestSq = 2.2 * 2.2;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof EnderMan) || !e.isAlive() || !isFiniteEntity(e)) continue;
            double horiz = Math.hypot(e.getX() - ownStand.getX(), e.getZ() - ownStand.getZ());
            double dy = Math.abs(ownStand.getY() - e.getY());
            if (horiz > 2.2 || dy > 6.0) continue;
            double distSq = horiz * horiz;
            if (distSq < bestSq && !hasForeignOwnerLabelNearby(e, selfName)) {
                bestSq = distSq;
                best = e;
            }
        }
        return best;
    }

    private void recordNearbyDyingEndermanForSpawn() {
        if (level == null || !isFiniteEntity(player)) return;
        double bestDistSq = 6.5 * 6.5;
        Vec3 found = null;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof EnderMan) || e.isRemoved() || !isFiniteEntity(e)) continue;
            double dSq = player.distanceToSqr(e);
            if (!Double.isFinite(dSq) || dSq > bestDistSq) continue;
            if (hasSlayerBossLabelNearby(e)) continue;
            boolean dying = (e instanceof net.minecraft.world.entity.LivingEntity living
                    && (living.deathTime > 0 || living.getHealth() <= 0.0f))
                    || !e.isAlive()
                    || readMobLabelHp(e) == 0L;
            if (dying) {
                bestDistSq = dSq;
                found = e.position();
            }
        }
        if (found != null && isFiniteVec(found)) {
            lastKilledOrHitFarmPos = found;
            lastKilledOrHitFarmTick = tick;
        }
    }

    private ArmorStand findNearbySeraphStand(double maxHorizDist) {
        if (level == null || !isFiniteEntity(player)) return null;
        String selfName = player.getGameProfile() != null && player.getGameProfile().name() != null
                ? player.getGameProfile().name().toLowerCase(Locale.ROOT)
                : "";
        if (selfName.isEmpty()) return null;
        ArmorStand ownedMatch = null;
        double ownedBest = maxHorizDist * maxHorizDist;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || !stand.isAlive() || !isFiniteEntity(stand)) continue;
            double distSq = player.distanceToSqr(stand);
            if (!Double.isFinite(distSq) || distSq > ownedBest) continue;
            Component custom = stand.getCustomName();
            if (custom == null) continue;
            String text = ChatFormatting.stripFormatting(custom.getString());
            if (text == null) continue;
            String lower = text.toLowerCase(Locale.ROOT);
            if (lower.contains("spawned by: " + selfName) || lower.contains(selfName + "'s slayer")) {
                ownedBest = distSq;
                ownedMatch = stand;
            }
        }
        return ownedMatch;
    }

    private Vec3 findSpawningBossLookPoint(Observation observation, double radius) {
        if (level == null || !isFiniteEntity(player)) return null;
        ArmorStand seraphStand = findNearbySeraphStand(radius);
        if (seraphStand != null && isFiniteEntity(seraphStand)) {
            return seraphStand.position().add(0, -1.65, 0);
        }
        UUID obsBoss = (observation != null && observation.view() != null) ? observation.view().boss() : null;
        if (obsBoss != null) {
            Entity bossEntity = level.getEntity(obsBoss);
            if (isFiniteEntity(bossEntity) && bossEntity.isAlive()) {
                return aimPoint(bossEntity);
            }
        }
        if (lastKilledOrHitFarmPos != null && isFiniteVec(lastKilledOrHitFarmPos)
                && tick - lastKilledOrHitFarmTick <= 160
                && player.position().distanceToSqr(lastKilledOrHitFarmPos) <= radius * radius) {
            return lastKilledOrHitFarmPos.add(0, 1.25, 0);
        }
        if (lastEngagedFarmPos != null && isFiniteVec(lastEngagedFarmPos)
                && player.position().distanceToSqr(lastEngagedFarmPos) <= radius * radius) {
            return lastEngagedFarmPos.add(0, 1.25, 0);
        }
        return null;
    }

    private long readMobLabelHp(Entity entity) {
        if (!isFiniteEntity(entity) || level == null) return -1L;
        double bestHoriz = 1.65;
        long bestHp = -1L;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || !stand.isAlive() || !isFiniteEntity(stand)) continue;
            double horiz = Math.hypot(stand.getX() - entity.getX(), stand.getZ() - entity.getZ());
            if (!Double.isFinite(horiz) || horiz > bestHoriz) continue;
            double dy = stand.getY() - entity.getY();
            if (dy < -0.3 || dy > 4.6) continue;
            Component custom = stand.getCustomName();
            if (custom == null) continue;
            String stripped = ChatFormatting.stripFormatting(custom.getString());
            if (stripped == null || stripped.isBlank()) continue;
            Matcher m = MOB_LABEL_HP_PATTERN.matcher(stripped);
            if (!m.find()) continue;
            try {
                double base = Double.parseDouble(m.group(1).replace(",", ""));
                String suffix = m.group(2) == null ? "" : m.group(2).toLowerCase(Locale.ROOT);
                long mult = switch (suffix) {
                    case "b" -> 1_000_000_000L;
                    case "m" -> 1_000_000L;
                    case "k" -> 1_000L;
                    default -> 1L;
                };
                bestHoriz = horiz;
                bestHp = Math.round(base * mult);
            } catch (NumberFormatException ignored) { }
        }
        return bestHp;
    }

    private boolean isEffectivelyDeadFarmMob(Entity entity) {
        if (entity == null || !entity.isAlive() || entity.isRemoved()) return true;
        if (entity instanceof net.minecraft.world.entity.LivingEntity living
                && (living.deathTime > 0 || living.getHealth() <= 0.0f)) {
            return true;
        }
        return readMobLabelHp(entity) == 0L;
    }

    private Entity selectFarmTarget(Observation observation) {
        ModConfig cfg = ModConfig.getInstance();
        boolean allowMinibosses = cfg.targetMinibosses;
        double maxRangeSq = (double) cfg.maxTargetRange * cfg.maxTargetRange;

        boolean checkTerrain = isTerrainModeledUnderPlayer();
        // Commit to the current target ONLY while it stays valid and reachable.
        if (farmTarget != null && !isBlacklistedFarmTarget(farmTarget)) {
            Entity current = level.getEntity(farmTarget);
            double maxCommitRange = Math.max(cfg.maxTargetRange + 8.0, farmTargetOnOtherFloor ? 64.0 : 0.0);
            double commitRangeSq = maxCommitRange * maxCommitRange;
            if (current instanceof EnderMan && isFiniteEntity(current) && !isEffectivelyDeadFarmMob(current) && !current.isInvisible()
                    && Double.isFinite(player.distanceToSqr(current))
                    && player.distanceToSqr(current) <= commitRangeSq
                    && !hasSlayerBossLabelNearby(current)) {
                double currentDy = Math.abs(current.getY() - player.getY());
                FarmTarget previous = observation.farmTargets().get(farmTarget);
                if (previous != null) {
                    farmTargetMissingLabelTicks = 0;
                } else {
                    farmTargetMissingLabelTicks++;
                }
                boolean currentIsMini = farmTargetKind == FarmTarget.TIER_FOUR_MINIBOSS || hasMinibossLabelNearby(current);
                if (farmTargetOnOtherFloor && currentDy <= MAX_FARM_VERTICAL_DY) {
                    farmTargetOnOtherFloor = false;
                    homeAnchor = player.position();
                }
                double allowedDy = farmTargetOnOtherFloor ? MAX_CROSS_FLOOR_VERTICAL_DY : MAX_FARM_VERTICAL_DY;
                if (currentDy > allowedDy) {
                    // Player or target changed floors: drop immediately and re-acquire locally.
                    farmBlacklistUntil.put(farmTarget, tick + 100);
                    farmTarget = null;
                    farmTargetKind = null;
                    farmTargetOnOtherFloor = false;
                    route = List.of();
                    routeGoal = null;
                } else if (checkTerrain && !currentIsMini && isNearCliffOrVoid(current.position(), 2.0, 6)) {
                    farmBlacklistUntil.put(farmTarget, tick + 120);
                    farmTarget = null;
                    farmTargetKind = null;
                    farmTargetOnOtherFloor = false;
                    route = List.of();
                    routeGoal = null;
                } else {
                    boolean currentVisible = clearFarmSight(current);
                    if (checkTerrain && !farmTargetOnOtherFloor && !currentVisible && !farmTargetMultiHit && farmTargetFirstAttackTick < 0
                            && tick % 12L == 0L) {
                        var currentProbe = LocalGridPathfinder.findPath(
                                level, player.blockPosition(), current.blockPosition(), 2, 360, false);
                        if (currentProbe.isEmpty()) {
                            farmBlacklistUntil.put(farmTarget, tick + 180);
                            farmTarget = null;
                            farmTargetKind = null;
                            route = List.of();
                            routeGoal = null;
                            current = null;
                        }
                    }
                    boolean allowOpportunisticSwitch = farmTargetOnOtherFloor
                            || (tick - farmEngagedSinceTick >= 12 && !currentVisible && !farmTargetMultiHit && farmTargetFirstAttackTick < 0);
                    if (current != null && allowOpportunisticSwitch) {
                        double currentDistSq = player.distanceToSqr(current);
                        for (var entry : observation.farmTargets().entrySet()) {
                            if (Objects.equals(entry.getKey(), farmTarget) || isBlacklistedFarmTarget(entry.getKey())) continue;
                            if (!allowMinibosses && entry.getValue() == FarmTarget.TIER_FOUR_MINIBOSS) continue;
                            if (!matchesSpawnArea(cfg.spawnAreaMode, entry.getValue())) continue;
                            Entity visibleCand = level.getEntity(entry.getKey());
                            if (!(visibleCand instanceof EnderMan) || !isFiniteEntity(visibleCand) || isEffectivelyDeadFarmMob(visibleCand) || visibleCand.isInvisible()) continue;
                            if (Math.abs(visibleCand.getY() - player.getY()) > MAX_FARM_VERTICAL_DY) continue;
                            if (checkTerrain && entry.getValue() != FarmTarget.TIER_FOUR_MINIBOSS
                                    && (visibleCand.getY() <= VOID_STOP_Y + 6
                                            || isCliffOrVoid(visibleCand.position(), 8)
                                            || isNearCliffOrVoid(visibleCand.position(), 2.2, 6))) {
                                continue;
                            }
                            double vcDistSq = player.distanceToSqr(visibleCand);
                            boolean significantlyCloser = farmTargetOnOtherFloor || vcDistSq + 2.5 * 2.5 < currentDistSq;
                            if (Double.isFinite(vcDistSq) && vcDistSq <= 16.0 * 16.0
                                    && significantlyCloser
                                    && (clearFarmSight(visibleCand) || (farmTargetOnOtherFloor && !isFootPathBlocked(visibleCand.position())))
                                    && (!checkTerrain || !isFootPathBlocked(visibleCand.position()))) {
                                if (!farmTargetOnOtherFloor) {
                                    farmBlacklistUntil.put(farmTarget, tick + 60);
                                }
                                farmTargetOnOtherFloor = false;
                                return visibleCand;
                            }
                        }
                    }
                    if (current != null && !currentIsMini && allowMinibosses && !farmTargetMultiHit && farmTargetFirstAttackTick < 0
                            && player.distanceToSqr(current) > 25.0) {
                        Entity nearbyMini = null;
                        double bestMiniSq = 14.0 * 14.0;
                        for (var entry : observation.farmTargets().entrySet()) {
                            if (entry.getValue() != FarmTarget.TIER_FOUR_MINIBOSS || isBlacklistedFarmTarget(entry.getKey())) continue;
                            Entity cand = level.getEntity(entry.getKey());
                            if (!(cand instanceof EnderMan) || !isFiniteEntity(cand) || isEffectivelyDeadFarmMob(cand) || cand.isInvisible()) continue;
                            if (Math.abs(cand.getY() - player.getY()) > 3.5) continue;
                            double dSq = player.distanceToSqr(cand);
                            if (Double.isFinite(dSq) && dSq <= bestMiniSq && clearSight(aimPoint(cand)) && !isFootPathBlocked(cand.position())) {
                                bestMiniSq = dSq;
                                nearbyMini = cand;
                            }
                        }
                        if (nearbyMini != null) {
                            farmTargetOnOtherFloor = false;
                            return nearbyMini;
                        }
                    }
                    if (current != null) {
                        return current;
                    }
                }
            }
        }

        Entity best = null;
        int bestTierGroup = -1;
        int bestSightGroup = -1;
        double bestScore = Double.POSITIVE_INFINITY;
        Vec3 eye = player.getEyePosition();
        float playerYaw = player.getYRot();
        int wallProbesUsed = 0;
        for (var entry : observation.farmTargets().entrySet()) {
            if (!allowMinibosses && entry.getValue() == FarmTarget.TIER_FOUR_MINIBOSS) continue;
            if (!matchesSpawnArea(cfg.spawnAreaMode, entry.getValue())) continue;
            if (isBlacklistedFarmTarget(entry.getKey())) continue;
            Entity entity = level.getEntity(entry.getKey());
            if (!(entity instanceof EnderMan) || !isFiniteEntity(entity) || isEffectivelyDeadFarmMob(entity) || entity.isInvisible()) continue;
            if (checkTerrain && (entity.getY() <= VOID_STOP_Y + 6
                    || isCliffOrVoid(entity.position(), 8)
                    || (entry.getValue() != FarmTarget.TIER_FOUR_MINIBOSS && isNearCliffOrVoid(entity.position(), 2.2, 6)))) {
                continue;
            }
            double distance = player.distanceToSqr(entity);
            if (!Double.isFinite(distance) || distance > maxRangeSq) continue;
            double dy = Math.abs(entity.getY() - player.getY());
            if (dy > MAX_FARM_VERTICAL_DY) continue;
            boolean sight = clearFarmSight(entity);
            if (!sight && distance > 24.0 * 24.0) continue;
            if (checkTerrain && !sight) {
                Long blockedUntil = recentUnreachableWallMobUntil.get(entry.getKey());
                if (blockedUntil != null && tick < blockedUntil) continue;
                if (wallProbesUsed >= 3) continue;
                wallProbesUsed++;
                if (!isReachableBehindWall(entity, distance)) {
                    recentUnreachableWallMobUntil.put(entry.getKey(), tick + 25L);
                    continue;
                }
            }
            boolean pathBlocked = !sight || isFootPathBlocked(entity.position());
            double cliffPenalty = (checkTerrain && isNearCliffOrVoid(entity.position(), 3.0, 6)) ? 2500.0 : 0.0;
            int tierGroup = 0;
            if (entry.getValue() == FarmTarget.SPECIAL_ZEALOT) {
                tierGroup = 2;
            } else if (entry.getValue() == FarmTarget.TIER_FOUR_MINIBOSS
                    && sight && !pathBlocked && distance <= 14.0 * 14.0 && dy <= 3.5) {
                tierGroup = 1;
            }
            int sightGroup = sight ? 1 : 0;
            Vec3 toMob = entity.position().subtract(eye);
            float mobYaw = (float) Math.toDegrees(Math.atan2(toMob.z, toMob.x)) - 90.0f;
            double yawDiff = Math.abs(HumanAimEngine.wrap(mobYaw - playerYaw));
            double score = Math.sqrt(distance) + yawDiff * 0.035 + dy * 1.5 + (pathBlocked ? 8.0 : 0.0) + cliffPenalty;
            if (tierGroup < bestTierGroup) continue;
            if (tierGroup == bestTierGroup && sightGroup < bestSightGroup) continue;
            if (tierGroup == bestTierGroup && sightGroup == bestSightGroup && score > bestScore) continue;
            if (best != null && tierGroup == bestTierGroup && sightGroup == bestSightGroup && score == bestScore
                    && entity.getUUID().compareTo(best.getUUID()) >= 0) continue;
            best = entity;
            bestTierGroup = tierGroup;
            bestSightGroup = sightGroup;
            bestScore = score;
        }

        // Fallback: if Hypixel armor stand labels lagged/overlapped, still target live same-floor non-boss Endermen within range.
        if (best == null) {
            int fallbackSightGroup = -1;
            double fallbackBestScore = Double.POSITIVE_INFINITY;
            for (Entity entity : level.entitiesForRendering()) {
                if (!(entity instanceof EnderMan) || !isFiniteEntity(entity) || isEffectivelyDeadFarmMob(entity) || entity.isInvisible()) continue;
                if (isBlacklistedFarmTarget(entity.getUUID())) continue;
                if (checkTerrain && (entity.getY() <= VOID_STOP_Y + 6
                        || isCliffOrVoid(entity.position(), 8)
                        || isNearCliffOrVoid(entity.position(), 2.2, 6))) {
                    continue;
                }
                double distance = player.distanceToSqr(entity);
                if (!Double.isFinite(distance) || distance > maxRangeSq) continue;
                double dy = Math.abs(entity.getY() - player.getY());
                if (dy > MAX_FARM_VERTICAL_DY) continue;
                if (hasSlayerBossLabelNearby(entity)) continue;
                boolean sight = clearFarmSight(entity);
                if (!sight && distance > 24.0 * 24.0) continue;
                if (checkTerrain && !sight) {
                    Long blockedUntil = recentUnreachableWallMobUntil.get(entity.getUUID());
                    if (blockedUntil != null && tick < blockedUntil) continue;
                    if (wallProbesUsed >= 3) continue;
                    wallProbesUsed++;
                    if (!isReachableBehindWall(entity, distance)) {
                        recentUnreachableWallMobUntil.put(entity.getUUID(), tick + 25L);
                        continue;
                    }
                }
                boolean pathBlocked = !sight || isFootPathBlocked(entity.position());
                int sightGroup = sight ? 1 : 0;
                double cliffPenalty = (checkTerrain && isNearCliffOrVoid(entity.position(), 3.0, 6)) ? 2500.0 : 0.0;
                Vec3 toMob = entity.position().subtract(eye);
                float mobYaw = (float) Math.toDegrees(Math.atan2(toMob.z, toMob.x)) - 90.0f;
                double yawDiff = Math.abs(HumanAimEngine.wrap(mobYaw - playerYaw));
                double score = Math.sqrt(distance) + yawDiff * 0.035 + dy * 1.5 + (pathBlocked ? 8.0 : 0.0) + cliffPenalty;
                if (sightGroup > fallbackSightGroup || (sightGroup == fallbackSightGroup && score < fallbackBestScore)) {
                    fallbackSightGroup = sightGroup;
                    fallbackBestScore = score;
                    best = entity;
                }
            }
        }
        if (best != null) {
            farmTargetOnOtherFloor = false;
            return best;
        }

        // Tier 2: Search distant occluded (up to 64m) & cross-floor targets before falling back to empty patrol.
        Entity crossFloor = selectCrossFloorFarmTarget(observation, cfg, allowMinibosses, checkTerrain, eye, playerYaw);
        farmTargetOnOtherFloor = crossFloor != null && Math.abs(crossFloor.getY() - player.getY()) > MAX_FARM_VERTICAL_DY;
        return crossFloor;
    }

    private Entity selectCrossFloorFarmTarget(Observation observation, ModConfig cfg, boolean allowMinibosses,
                                              boolean checkTerrain, Vec3 eye, float playerYaw) {
        double crossRange = Math.max(cfg.maxTargetRange, 64);
        double crossRangeSq = crossRange * crossRange;
        record FloorCandidate(Entity entity, double score, double signedDy, boolean sight) { }
        List<FloorCandidate> candidates = new ArrayList<>();
        Set<UUID> seenIds = new HashSet<>();

        for (var entry : observation.farmTargets().entrySet()) {
            if (!allowMinibosses && entry.getValue() == FarmTarget.TIER_FOUR_MINIBOSS) continue;
            if (!matchesSpawnArea(cfg.spawnAreaMode, entry.getValue())) continue;
            if (isBlacklistedFarmTarget(entry.getKey())) continue;
            Entity entity = level.getEntity(entry.getKey());
            if (!(entity instanceof EnderMan) || !isFiniteEntity(entity) || isEffectivelyDeadFarmMob(entity) || entity.isInvisible()) continue;
            seenIds.add(entity.getUUID());
            double signedDy = entity.getY() - player.getY();
            double absDy = Math.abs(signedDy);
            if (absDy > MAX_CROSS_FLOOR_VERTICAL_DY) continue;
            double horiz = Math.hypot(entity.getX() - player.getX(), entity.getZ() - player.getZ());
            if (!Double.isFinite(horiz) || horiz * horiz > crossRangeSq) continue;
            if (checkTerrain && (entity.getY() <= VOID_STOP_Y + 6
                    || isCliffOrVoid(entity.position(), 8)
                    || (entry.getValue() != FarmTarget.TIER_FOUR_MINIBOSS && isNearCliffOrVoid(entity.position(), 2.2, 6)))) {
                continue;
            }
            boolean sight = clearFarmSight(entity);
            Vec3 toMob = entity.position().subtract(eye);
            float mobYaw = (float) Math.toDegrees(Math.atan2(toMob.z, toMob.x)) - 90.0f;
            double yawDiff = Math.abs(HumanAimEngine.wrap(mobYaw - playerYaw));
            double sameBandBonus = absDy <= 12.0 ? -16.0 : 0.0;
            double sightBonus = sight ? -12.0 : 0.0;
            double dirBonus = (signedDy * roamVerticalDir > 0) ? -10.0 : 0.0;
            double score = horiz + yawDiff * 0.03 + absDy * 0.8 + sameBandBonus + sightBonus + dirBonus;
            candidates.add(new FloorCandidate(entity, score, signedDy, sight));
        }
        if (candidates.isEmpty()) {
            for (Entity entity : level.entitiesForRendering()) {
                if (!(entity instanceof EnderMan) || !isFiniteEntity(entity) || isEffectivelyDeadFarmMob(entity) || entity.isInvisible()) continue;
                UUID id = entity.getUUID();
                if (seenIds.contains(id) || isBlacklistedFarmTarget(id)) continue;
                if (hasSlayerBossLabelNearby(entity)) continue;
                double signedDy = entity.getY() - player.getY();
                double absDy = Math.abs(signedDy);
                if (absDy > MAX_CROSS_FLOOR_VERTICAL_DY) continue;
                double horiz = Math.hypot(entity.getX() - player.getX(), entity.getZ() - player.getZ());
                if (!Double.isFinite(horiz) || horiz * horiz > crossRangeSq) continue;
                if (checkTerrain && (entity.getY() <= VOID_STOP_Y + 6
                        || isCliffOrVoid(entity.position(), 8)
                        || isNearCliffOrVoid(entity.position(), 2.2, 6))) continue;
                boolean sight = clearFarmSight(entity);
                Vec3 toMob = entity.position().subtract(eye);
                float mobYaw = (float) Math.toDegrees(Math.atan2(toMob.z, toMob.x)) - 90.0f;
                double yawDiff = Math.abs(HumanAimEngine.wrap(mobYaw - playerYaw));
                double sameBandBonus = absDy <= 12.0 ? -16.0 : 0.0;
                double sightBonus = sight ? -12.0 : 0.0;
                double dirBonus = (signedDy * roamVerticalDir > 0) ? -10.0 : 0.0;
                double score = horiz + yawDiff * 0.03 + absDy * 0.8 + sameBandBonus + sightBonus + dirBonus;
                candidates.add(new FloorCandidate(entity, score, signedDy, sight));
            }
        }
        if (candidates.isEmpty()) return null;
        candidates.sort(Comparator.comparingDouble(FloorCandidate::score)
                .thenComparing(c -> c.entity().getUUID()));

        // Visible same-band directly reachable target can be acquired immediately without A* scan throttling;
        // distant cross-floor or across-gap visible mobs fall through to reachability verification below.
        for (FloorCandidate cand : candidates) {
            if (cand.sight() && (!checkTerrain
                    || (Math.abs(cand.signedDy()) <= MAX_FARM_VERTICAL_DY
                            && !isFootPathBlocked(cand.entity().position())))) {
                roamVerticalDir = cand.signedDy() >= 0 ? 1 : -1;
                return cand.entity();
            }
        }
        if (checkTerrain && tick < nextCrossFloorScanTick && lastCrossFloorScanPos != null
                && player.position().distanceToSqr(lastCrossFloorScanPos) < 3.0 * 3.0) {
            return null;
        }
        int checked = 0;
        for (FloorCandidate cand : candidates) {
            if (checked++ >= 3) break;
            if (!checkTerrain) {
                roamVerticalDir = cand.signedDy() >= 0 ? 1 : -1;
                return cand.entity();
            }
            if (cand.signedDy() >= 1.8 && canElevationWarpTo(cand.entity().position(), false)) {
                roamVerticalDir = 1;
                nextCrossFloorScanTick = -100L;
                return cand.entity();
            }
            if (cand.signedDy() <= -3.0 && findDownwardEtherwarpTarget(cand.entity().position()) != null) {
                roamVerticalDir = -1;
                nextCrossFloorScanTick = -100L;
                return cand.entity();
            }
            List<BlockPos> probe = LocalGridPathfinder.findPath(
                    level, player.blockPosition(), cand.entity().blockPosition(), 3, 900, true);
            if (!probe.isEmpty()) {
                BlockPos end = probe.getLast();
                int dir = cand.signedDy() >= 0 ? 1 : -1;
                boolean climbedTowardFloor = Math.abs(cand.signedDy()) > MAX_FARM_VERTICAL_DY
                        && (end.getY() - player.blockPosition().getY()) * dir >= 2;
                boolean nearGoal = end.distSqr(cand.entity().blockPosition()) <= 20;
                boolean advancesToward = probe.size() >= 4
                        && Vec3.atBottomCenterOf(end).distanceTo(cand.entity().position())
                        <= player.position().distanceTo(cand.entity().position()) - 4.0;
                if (nearGoal || climbedTowardFloor || advancesToward) {
                    roamVerticalDir = dir;
                    nextCrossFloorScanTick = -100L;
                    return cand.entity();
                }
            }
        }
        if (checkTerrain) {
            nextCrossFloorScanTick = tick + 15L;
            lastCrossFloorScanPos = player.position();
        }
        return null;
    }

    private boolean isReachableBehindWall(Entity entity, double distSq) {
        if (entity == null || level == null || player == null) return true;
        if (distSq > 24.0 * 24.0) return false;
        List<BlockPos> probe = LocalGridPathfinder.findPath(
                level, player.blockPosition(), entity.blockPosition(), 2, 260, false);
        if (probe.isEmpty()) return false;
        return probe.size() <= Math.sqrt(distSq) * 2.2 + 8.0;
    }

    private static boolean matchesSpawnArea(ModConfig.SpawnAreaMode mode, FarmTarget kind) {
        if (mode == null || mode == ModConfig.SpawnAreaMode.ALL_END_MOBS || kind == null) return true;
        return switch (mode) {
            case ALL_END_MOBS -> true;
            case VOID_SEPULTURE -> kind == FarmTarget.VOIDLING_FANATIC
                    || kind == FarmTarget.VOIDLING_EXTREMIST
                    || kind == FarmTarget.TIER_FOUR_MINIBOSS;
            case BRUISER_HIDEOUT -> kind == FarmTarget.ZEALOT_BRUISER
                    || kind == FarmTarget.SPECIAL_ZEALOT
                    || kind == FarmTarget.TIER_FOUR_MINIBOSS;
            case DRAGONS_NEST -> kind == FarmTarget.ZEALOT
                    || kind == FarmTarget.SPECIAL_ZEALOT
                    || kind == FarmTarget.ENDERMAN;
        };
    }

    private record PatrolPlan(BlockPos goal, List<BlockPos> path) { }

    private void patrolAroundAnchor(Minecraft client, Adapter adapter) {
        if (!roamExploreAngleInitialized && player != null) {
            double yawRad = Math.toRadians(player.getYRot());
            roamExploreAngle = Math.atan2(Math.cos(yawRad), -Math.sin(yawRad));
            roamExploreAngleInitialized = true;
        }
        double goalHorizDistSq = Double.POSITIVE_INFINITY;
        double goalDistSq = Double.POSITIVE_INFINITY;
        boolean arrived = false;
        if (patrolGoal != null) {
            double gx = (patrolGoal.getX() + 0.5) - player.getX();
            double gz = (patrolGoal.getZ() + 0.5) - player.getZ();
            double gy = Math.abs(patrolGoal.getY() - player.getY());
            goalHorizDistSq = gx * gx + gz * gz;
            goalDistSq = goalHorizDistSq + gy * gy;
            arrived = goalDistSq < 5.5 || (goalHorizDistSq <= 2.35 * 2.35 && gy <= 2.5);
        }
        boolean timedOut = patrolGoal != null && tick - patrolGoalSetTick > 140L;
        if (patrolGoal != null) {
            boolean movedFromLast = lastPatrolProgressPos != null
                    && player.position().distanceToSqr(lastPatrolProgressPos) >= 0.55 * 0.55;
            boolean closerToGoal = !Double.isFinite(lastPatrolBestGoalDistSq)
                    || goalDistSq <= lastPatrolBestGoalDistSq - 0.35;
            if (movedFromLast && closerToGoal) {
                patrolStuckTicks = 0;
                lastPatrolProgressPos = player.position();
                lastPatrolBestGoalDistSq = Math.min(lastPatrolBestGoalDistSq, goalDistSq);
            } else {
                if (lastPatrolProgressPos == null) lastPatrolProgressPos = player.position();
                if (!Double.isFinite(lastPatrolBestGoalDistSq)) lastPatrolBestGoalDistSq = goalDistSq;
                patrolStuckTicks++;
            }
        } else {
            patrolStuckTicks = 0;
            lastPatrolProgressPos = player.position();
            lastPatrolBestGoalDistSq = Double.POSITIVE_INFINITY;
        }
        boolean stuck = patrolGoal != null && (wallPushTicks >= 8 || patrolStuckTicks >= 24);
        if (patrolGoal == null && tick < nextPatrolSearchTick && lastPatrolSearchPos != null
                && player.position().distanceToSqr(lastPatrolSearchPos) < 3.0 * 3.0) {
            route = List.of();
            routeGoal = null;
            suspend(client);
            return;
        }
        if (patrolGoal == null || arrived || timedOut || stuck) {
            if (arrived && patrolGoal != null) {
                if (lastPatrolSuccessPos == null
                        || player.position().distanceToSqr(lastPatrolSuccessPos) >= 4.0 * 4.0) {
                    consecutivePatrolFailures = 0;
                    lastPatrolSuccessPos = player.position();
                }
            }
            if ((stuck || timedOut) && patrolGoal != null) {
                recordFailedPatrolGoal(patrolGoal);
                consecutivePatrolFailures++;
                roamExploreAngle = (roamExploreAngle + Math.PI * 0.45 + random.nextDouble() * 0.25) % (Math.PI * 2.0);
                if (consecutivePatrolFailures >= 3 && isTerrainModeledUnderPlayer()) {
                    patrolGoal = null;
                    route = List.of();
                    routeGoal = null;
                    patrolStuckTicks = 0;
                    wallPushTicks = 0;
                    lastPatrolBestGoalDistSq = Double.POSITIVE_INFINITY;
                    nextPatrolSearchTick = tick + 35L;
                    lastPatrolSearchPos = player.position();
                    consecutivePatrolFailures = 0;
                    suspend(client);
                    return;
                }
            }
            recordRoamSpot(player.position());
            homeAnchor = player.position();
            boolean terrainModeled = isTerrainModeledUnderPlayer();
            PatrolPlan plan = findVerifiedPatrolPlan(terrainModeled);
            patrolGoal = plan != null ? plan.goal() : null;
            patrolGoalSetTick = tick;
            lastPatrolProgressPos = player.position();
            lastPatrolBestGoalDistSq = patrolGoal != null
                    ? player.position().distanceToSqr(Vec3.atBottomCenterOf(patrolGoal))
                    : Double.POSITIVE_INFINITY;
            patrolStuckTicks = 0;
            nextRoute = 0;
            wallPushTicks = 0;
            if (patrolGoal != null) {
                double dx = (patrolGoal.getX() + 0.5) - player.getX();
                double dz = (patrolGoal.getZ() + 0.5) - player.getZ();
                if (dx * dx + dz * dz >= 4.0) {
                    roamExploreAngle = Math.atan2(dz, dx);
                }
            }
            if (plan == null && terrainModeled) {
                nextPatrolSearchTick = tick + 30L;
                lastPatrolSearchPos = player.position();
            } else {
                nextPatrolSearchTick = -100L;
                lastPatrolSearchPos = player.position();
            }
            if (plan != null && plan.path().size() >= 2) {
                route = plan.path();
                routeGoal = plan.goal();
                routeIndex = Math.min(1, route.size());
                lastLookaheadRouteIdx = -1;
                lastLookaheadRouteRef = null;
                nextRoute = tick + 45L;
            } else {
                route = List.of();
                routeGoal = null;
                lastLookaheadRouteIdx = -1;
                lastLookaheadRouteRef = null;
            }
        }
        if (patrolGoal == null) {
            route = List.of();
            routeGoal = null;
            suspend(client);
            return;
        }
        adapter.pathToNear(new Position(patrolGoal.getX() + 0.5, patrolGoal.getY(), patrolGoal.getZ() + 0.5), 2, false, false);
    }

    private void recordFailedPatrolGoal(BlockPos goal) {
        if (goal == null) return;
        BlockPos imm = goal.immutable();
        recentFailedPatrolGoals.remove(imm);
        recentFailedPatrolGoals.addLast(imm);
        while (recentFailedPatrolGoals.size() > 12) {
            recentFailedPatrolGoals.removeFirst();
        }
    }

    private boolean isFarFromFailedPatrolGoals(BlockPos cand, double minHorizDist) {
        if (cand == null) return false;
        double minSq = minHorizDist * minHorizDist;
        for (BlockPos failed : recentFailedPatrolGoals) {
            double dx = (cand.getX() + 0.5) - (failed.getX() + 0.5);
            double dz = (cand.getZ() + 0.5) - (failed.getZ() + 0.5);
            if (dx * dx + dz * dz < minSq && Math.abs(cand.getY() - failed.getY()) <= 3.5) {
                return false;
            }
        }
        return true;
    }

    private void recordRoamSpot(Vec3 pos) {
        if (pos == null) return;
        Vec3 last = recentRoamSpots.peekLast();
        if (last != null && last.distanceToSqr(pos) < 4.0 * 4.0) return;
        recentRoamSpots.addLast(pos);
        while (recentRoamSpots.size() > 8) {
            recentRoamSpots.removeFirst();
        }
    }

    private boolean isFarFromRecentRoamSpots(BlockPos cand, double minHorizDist) {
        double minSq = minHorizDist * minHorizDist;
        for (Vec3 spot : recentRoamSpots) {
            double dx = (cand.getX() + 0.5) - spot.x;
            double dz = (cand.getZ() + 0.5) - spot.z;
            if (dx * dx + dz * dz < minSq && Math.abs(cand.getY() - spot.y) <= 3.5) {
                return false;
            }
        }
        return true;
    }

    private boolean isStandableRoamBlock(BlockPos feet) {
        if (feet == null || level == null) return false;
        if (LocalGridPathfinder.isTeleportPadColumn(level, feet)
                || isTeleportPadHazardAt(Vec3.atBottomCenterOf(feet))) {
            return false;
        }
        BlockPos floor = feet.below();
        var floorState = level.getBlockState(floor);
        if (floorState == null || floorState.isAir() || floorState.getCollisionShape(level, floor).isEmpty()) {
            return false;
        }
        var feetShape = level.getBlockState(feet).getCollisionShape(level, feet);
        if (feetShape != null && !feetShape.isEmpty() && feetShape.max(Direction.Axis.Y) > 0.55) {
            return false;
        }
        var headShape = level.getBlockState(feet.above()).getCollisionShape(level, feet.above());
        return (headShape == null || headShape.isEmpty())
                && feet.getY() > (int) VOID_STOP_Y + 6
                && !isNearCliffOrVoid(Vec3.atBottomCenterOf(feet), 1.5, 7);
    }

    private PatrolPlan findVerifiedPatrolPlan(boolean checkTerrain) {
        BlockPos pBlock = player.blockPosition();
        if (checkTerrain) {
            PatrolPlan activeExplore = searchFlatPatrolPlan(pBlock, 10, 28, true);
            if (activeExplore != null) return activeExplore;
            int firstDir = roamVerticalDir < 0 ? -1 : 1;
            if (pBlock.getY() >= 8) {
                firstDir = -1; // Prefer descending off high empty ledges down to main farm grounds.
            }
            for (int dirTry = 0; dirTry < 2; dirTry++) {
                int dir = dirTry == 0 ? firstDir : -firstDir;
                PatrolPlan floorPlan = searchVerticalFloorPlan(pBlock, dir);
                if (floorPlan != null) {
                    roamVerticalDir = dir;
                    return floorPlan;
                }
            }
            int pruneCount = recentFailedPatrolGoals.size() / 2;
            for (int i = 0; i < pruneCount && !recentFailedPatrolGoals.isEmpty(); i++) {
                recentFailedPatrolGoals.removeFirst();
            }
            return searchFlatPatrolPlan(pBlock, 5, 14, false);
        }
        Vec3 anchor = homeAnchor != null ? homeAnchor : player.position();
        BlockPos anchorBlock = BlockPos.containing(anchor.x, anchor.y, anchor.z);
        for (int attempt = 0; attempt < 8; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double radius = 6.0 + random.nextDouble() * 8.0;
            int x = (int) Math.round(anchorBlock.getX() + Math.cos(angle) * radius);
            int z = (int) Math.round(anchorBlock.getZ() + Math.sin(angle) * radius);
            for (int dy = 2; dy >= -2; dy--) {
                BlockPos feet = new BlockPos(x, anchorBlock.getY() + dy, z);
                if (isStandableRoamBlock(feet)) {
                    return new PatrolPlan(feet, List.of());
                }
            }
        }
        for (int r = 4; r <= 10; r += 2) {
            for (int step = 0; step < 12; step++) {
                double ang = step * (Math.PI / 6.0);
                int x = (int) Math.round(pBlock.getX() + Math.cos(ang) * r);
                int z = (int) Math.round(pBlock.getZ() + Math.sin(ang) * r);
                for (int dy = 2; dy >= -2; dy--) {
                    BlockPos feet = new BlockPos(x, pBlock.getY() + dy, z);
                    if (isStandableRoamBlock(feet)) {
                        return new PatrolPlan(feet, List.of());
                    }
                }
            }
        }
        return null;
    }

    private PatrolPlan searchFlatPatrolPlan(BlockPos pBlock, int rMin, int rMax, boolean strictHistory) {
        record FlatSpot(BlockPos pos, double score) { }
        List<FlatSpot> flatCandidates = new ArrayList<>();
        int rStep = (rMax - rMin) <= 9 ? 2 : 4;
        int dyRange = strictHistory ? 5 : 2;
        for (int r = rMin; r <= rMax; r += rStep) {
            for (int step = 0; step < 12; step++) {
                double ang = step * (Math.PI / 6.0) + random.nextDouble() * 0.2;
                int x = (int) Math.round(pBlock.getX() + Math.cos(ang) * r);
                int z = (int) Math.round(pBlock.getZ() + Math.sin(ang) * r);
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                for (int dy = dyRange; dy >= -dyRange; dy--) {
                    BlockPos feet = new BlockPos(x, pBlock.getY() + dy, z);
                    if (!isStandableRoamBlock(feet)) continue;
                    if (!isFarFromFailedPatrolGoals(feet, strictHistory ? 5.0 : 3.0)) break;
                    double recentPenalty = isFarFromRecentRoamSpots(feet, strictHistory ? 8.5 : 4.5) ? 0.0 : 120.0;
                    double angDiff = Math.abs(Math.atan2(Math.sin(ang - roamExploreAngle), Math.cos(ang - roamExploreAngle)));
                    double dirPenalty = angDiff * (strictHistory ? 5.0 : 4.0);
                    double idealR = strictHistory ? 20.0 : 9.0;
                    flatCandidates.add(new FlatSpot(feet, Math.abs(r - idealR) + recentPenalty + dirPenalty));
                    break;
                }
            }
        }
        flatCandidates.sort(Comparator.comparingDouble(FlatSpot::score));
        int checked = Math.min(6, flatCandidates.size());
        for (int i = 0; i < checked; i++) {
            BlockPos cand = flatCandidates.get(i).pos();
            List<BlockPos> path = LocalGridPathfinder.findPath(level, pBlock, cand, 0, 420, false);
            if (path.size() >= 3) {
                return new PatrolPlan(cand, path);
            }
        }
        return null;
    }

    private PatrolPlan searchVerticalFloorPlan(BlockPos pBlock, int dir) {
        record Spot(BlockPos pos, double score) { }
        List<Spot> spots = new ArrayList<>();
        int dyStart = dir > 0 ? 4 : -4;
        int dyEnd = dir > 0 ? 12 : -18;
        for (int r = 5; r <= 27; r += 3) {
            for (int step = 0; step < 12; step++) {
                double ang = step * (Math.PI / 6.0);
                int x = (int) Math.round(pBlock.getX() + Math.cos(ang) * r);
                int z = (int) Math.round(pBlock.getZ() + Math.sin(ang) * r);
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                for (int dy = dyStart; dir > 0 ? dy <= dyEnd : dy >= dyEnd; dy += dir) {
                    BlockPos feet = new BlockPos(x, pBlock.getY() + dy, z);
                    if (isStandableRoamBlock(feet) && isFarFromFailedPatrolGoals(feet, 5.0)) {
                        double horiz = Math.hypot(x - pBlock.getX(), z - pBlock.getZ());
                        double recentPenalty = isFarFromRecentRoamSpots(feet, 7.0) ? 0.0 : 120.0;
                        double score = Math.abs(horiz - 13.0) + Math.abs(Math.abs(dy) - 6.0) * 0.6 + recentPenalty;
                        spots.add(new Spot(feet, score));
                        break;
                    }
                }
            }
        }
        if (spots.isEmpty()) return null;
        spots.sort(Comparator.comparingDouble(Spot::score));
        int checks = Math.min(5, spots.size());
        for (int i = 0; i < checks; i++) {
            BlockPos cand = spots.get(i).pos();
            List<BlockPos> fullPath = LocalGridPathfinder.findPath(level, pBlock, cand, 0, 700, false);
            if (fullPath.size() >= 2) {
                return new PatrolPlan(cand, fullPath);
            }
        }
        for (int i = 0; i < Math.min(3, checks); i++) {
            BlockPos cand = spots.get(i).pos();
            List<BlockPos> partialPath = LocalGridPathfinder.findPath(level, pBlock, cand, 2, 700, true);
            if (partialPath.size() >= 2) {
                BlockPos end = partialPath.getLast();
                boolean climbedEnough = (end.getY() - pBlock.getY()) * dir >= 3;
                if (climbedEnough && isStandableRoamBlock(end) && isFarFromFailedPatrolGoals(end, 5.0)) {
                    return new PatrolPlan(end, partialPath);
                }
            }
        }
        if (dir < 0) {
            for (int i = 0; i < Math.min(3, checks); i++) {
                BlockPos cand = spots.get(i).pos();
                ElevationWarpTarget ew = findDownwardEtherwarpTarget(Vec3.atBottomCenterOf(cand));
                if (ew != null) {
                    return new PatrolPlan(ew.floorBlock().above(), List.of());
                }
            }
        }
        return null;
    }

    private void engageFarm(Minecraft client, Adapter adapter) {
        UUID tid = target.getUUID();
        Vec3 prevFarmPos = lastEngagedFarmPos;
        recordNearbyDyingEndermanForSpawn();
        boolean consecutiveFarmTick = tick == lastFarmSeenTick + 1;
        lastFarmSeenTick = tick;
        reactTo(tid);

        ModConfig cfg = ModConfig.getInstance();
        boolean isMiniboss = farmTargetKind == FarmTarget.TIER_FOUR_MINIBOSS || hasMinibossLabelNearby(target);
        if (isMiniboss) {
            farmTargetKind = FarmTarget.TIER_FOUR_MINIBOSS;
        }
        double distSq = player.distanceToSqr(target);
        double distance = Math.sqrt(distSq);
        boolean sight = clearFarmSight(target);
        boolean inReachableMelee = distance <= 3.3 && sight && Math.abs(target.getY() - player.getY()) <= 2.2;
        long mobLabelHp = readMobLabelHp(target);
        boolean hurtIncreased = false;
        boolean hpDropped = false;
        if (!Objects.equals(lastEngagedFarmId, tid)) {
            if (consecutiveFarmTick && prevFarmPos != null && yawErrorTo(target.position()) > 32.0) {
                preSwitchFarmLookPoint = prevFarmPos.add(0, 1.35, 0);
                farmTurnReactUntilTick = tick + 2;
            }
            lastEngagedFarmId = tid;
            farmEngagedSinceTick = tick;
            farmClosestDistSq = distSq;
            farmWarpsForTarget = 0;
            farmDistBeforeWarp = Double.POSITIVE_INFINITY;
            lastFarmWarpTick = -100;
            lastFarmProgressTick = tick;
            lastFarmProgressDist = distance;
            lastFarmMovePos = player.position();
            farmTargetHurtBefore = target instanceof net.minecraft.world.entity.LivingEntity living ? living.hurtTime : 0;
            farmTargetFirstAttackTick = -1;
            farmTargetMultiHit = false;
            minibossShiftSinceTick = -1;
            wallPushTicks = 0;
            farmWhiffTicks = 0;
            farmLastConfirmedHitTick = tick;
            farmTargetLastHp = mobLabelHp > 0 ? mobLabelHp : -1L;
            lastFarmZeroMovePos = player.position();
            farmZeroMoveTicks = 0;
        } else {
            if (distance > 3.2 && !inReachableMelee) {
                if (lastFarmZeroMovePos == null
                        || player.position().subtract(lastFarmZeroMovePos).horizontalDistanceSqr() >= 0.14 * 0.14) {
                    lastFarmZeroMovePos = player.position();
                    farmZeroMoveTicks = 0;
                } else {
                    farmZeroMoveTicks++;
                }
            } else {
                lastFarmZeroMovePos = player.position();
                farmZeroMoveTicks = 0;
            }
            if (target instanceof net.minecraft.world.entity.LivingEntity living) {
                hurtIncreased = living.hurtTime > farmTargetHurtBefore;
                if (hurtIncreased || (farmTargetFirstAttackTick >= 0 && tick - farmTargetFirstAttackTick >= 4)) {
                    farmTargetMultiHit = true;
                }
                farmTargetHurtBefore = living.hurtTime;
            }
            hpDropped = mobLabelHp > 0 && farmTargetLastHp > 0 && mobLabelHp < farmTargetLastHp;
            if (mobLabelHp > 0) {
                farmTargetLastHp = mobLabelHp;
            }
            if (hurtIncreased || hpDropped) {
                farmWhiffTicks = 0;
                farmLastConfirmedHitTick = tick;
            } else if (inReachableMelee && tick - farmEngagedSinceTick >= 4
                    && (farmTargetFirstAttackTick >= 0 || tick - lastFarmProgressTick >= 6)
                    && tick - farmLastConfirmedHitTick >= 2) {
                farmWhiffTicks++;
            }
            if (distSq < farmClosestDistSq) {
                farmClosestDistSq = distSq;
            }
            boolean movedSinceCheck = lastFarmMovePos != null
                    && player.position().distanceToSqr(lastFarmMovePos) >= 0.45 * 0.45;
            boolean progressMade = hurtIncreased || hpDropped
                    || distance < lastFarmProgressDist - 0.8
                    || (movedSinceCheck && distance > 4.0);
            if (progressMade) {
                lastFarmProgressDist = Math.min(lastFarmProgressDist, distance);
                lastFarmProgressTick = tick;
                if (movedSinceCheck) {
                    lastFarmMovePos = player.position();
                }
            }
            if (lastFarmWarpTick > 0 && tick - lastFarmWarpTick >= 2 && tick - lastFarmWarpTick <= 4) {
                if (distance > farmDistBeforeWarp - 2.5) {
                    farmWarpsForTarget = 99; // Disable AOTV on this target if warp failed or overshot
                }
                lastFarmWarpTick = -100;
            }
            long stallLimit = isMiniboss ? 180 : (farmTargetOnOtherFloor ? 110 : 45);
            long banDuration = isMiniboss ? 120 : 200;
            int whiffLimit = isMiniboss ? 60 : 34;
            if (lastGlobalFarmCheckPos == null
                    || player.position().distanceToSqr(lastGlobalFarmCheckPos) >= 0.55 * 0.55
                    || hurtIncreased || hpDropped || inReachableMelee) {
                lastGlobalFarmCheckPos = player.position();
                lastGlobalFarmMoveTick = tick;
            }
            boolean globalFarmStalled = !inReachableMelee && !isMiniboss && distance > 3.3
                    && lastGlobalFarmCheckPos != null && tick - lastGlobalFarmMoveTick >= 40L;
            if ((!inReachableMelee && tick - lastFarmProgressTick >= stallLimit)
                    || tick - lastFarmProgressTick >= Math.max(stallLimit, 55L)
                    || farmWhiffTicks >= whiffLimit
                    || globalFarmStalled) {
                farmBlacklistUntil.put(tid, tick + banDuration);
                lastEngagedFarmId = null;
                farmTarget = null;
                farmTargetKind = null;
                farmTargetMultiHit = false;
                farmTargetFirstAttackTick = -1;
                minibossShiftSinceTick = -1;
                farmWhiffTicks = 0;
                farmTurnReactUntilTick = -1;
                preSwitchFarmLookPoint = null;
                lastGlobalFarmCheckPos = null;
                lastGlobalFarmMoveTick = tick;
                adapter.cancelPath();
                movement.clear(client);
                return;
            }
        }
        if (isFiniteEntity(target) && (lastEngagedFarmPos == null || distance <= 4.8 || hurtIncreased || hpDropped)) {
            lastEngagedFarmPos = target.position();
        }
        if (isFiniteEntity(target) && (distance <= 4.5 || hurtIncreased || hpDropped)) {
            lastKilledOrHitFarmPos = target.position();
            lastKilledOrHitFarmTick = tick;
            if (Math.abs(target.getY() - player.getY()) <= MAX_FARM_VERTICAL_DY
                    && (homeAnchor == null || Math.abs(player.getY() - homeAnchor.y) >= 3.5)) {
                homeAnchor = player.position();
            }
        }

        boolean isExplicitOneShotMob = !isMiniboss
                && (farmTargetKind == FarmTarget.VOIDLING_FANATIC
                        || farmTargetKind == FarmTarget.ZEALOT
                        || farmTargetKind == FarmTarget.ZEALOT_BRUISER
                        || farmTargetKind == FarmTarget.SPECIAL_ZEALOT
                        || farmTargetKind == FarmTarget.ENDERMAN
                        || (mobLabelHp > 0 && mobLabelHp < 2_000_000L));
        boolean isToughTarget = !isExplicitOneShotMob && (isMiniboss
                || farmTargetKind == FarmTarget.VOIDLING_EXTREMIST
                || mobLabelHp >= 2_000_000L);
        double toughShiftRange = isMiniboss ? 6.5 : 5.5;
        boolean keepToughShift = isToughTarget
                && distance <= toughShiftRange
                && (!isNoCombatShiftArmor() || cfg.finalDestinationShift == ModConfig.FinalDestinationShiftMode.ALWAYS_IN_COMBAT)
                && (cfg.finalDestinationShift != ModConfig.FinalDestinationShiftMode.OFF);
        fdSneaking = (keepToughShift && tick > aotvUnsneakUntilTick)
                || tick <= elevationShiftPrimedTick + 1
                || tick <= elevationWarpArmUntilTick;
        if (fdSneaking) {
            if (minibossShiftSinceTick < 0) minibossShiftSinceTick = tick;
        } else {
            minibossShiftSinceTick = -1;
        }
        movement.key(client, client.options.keyShift, fdSneaking);

        boolean usedAbilityThisTick = false;
        boolean soulcryAllowed = cfg.useSoulcry && (!isMiniboss || cfg.soulcryOnMiniboss) && hasHotbarRole(KATANA);
        double soulcryRange = isMiniboss ? 6.5 : 5.5;
        if (isToughTarget && soulcryAllowed && distance <= soulcryRange
                && lastUseTick != tick
                && tick >= nextMinibossSoulcry
                && adapter.use(Item.KATANA)) {
            nextMinibossSoulcry = tick + 84L + random.nextInt(5);
            lastSoulcryCastTick = tick;
            usedAbilityThisTick = true;
        }
        if (distance > 3.4 || !sight || Math.abs(target.getY() - player.getY()) > 2.2) {
            adapter.pathToNear(position(target.position()), 2, sight, isMiniboss);
            return;
        }

        BlockPos fromBp = player.blockPosition() != null ? player.blockPosition() : BlockPos.containing(player.position());
        BlockPos toBp = target.blockPosition() != null ? target.blockPosition() : BlockPos.containing(target.position());
        route = List.of(fromBp, toBp);
        routeIndex = 1;
        routeGoal = toBp;
        boolean whiffRecovering = farmWhiffTicks >= 6;
        Vec3 aimTargetPoint = whiffRecovering
                ? target.position().add(0, target.getBbHeight() * 0.45, 0)
                : aimPoint(target);
        double angle;
        if (tick <= farmTurnReactUntilTick && preSwitchFarmLookPoint != null && !whiffRecovering) {
            lookAt(client, preSwitchFarmLookPoint);
            angle = angleErrorTo(aimTargetPoint);
        } else {
            angle = lookAt(client, aimTargetPoint);
        }
        boolean readyToSwing = inputs.ready(nowMs);
        if (whiffRecovering) {
            boolean tooCloseBack = distance < 1.45 && !obstacleAhead(false, true, false, false)
                    && (!isTerrainModeledUnderPlayer() || !cliffAhead(false, true, false, false));
            boolean stepCloser = !tooCloseBack && distance > 2.85 && angle < 45;
            adapter.move(stepCloser, tooCloseBack, false, false);
        } else if (isMiniboss) {
            double miniEngage = Math.clamp(cfg.bossCombatDistance, 2.2, 3.5);
            double miniBackDist = Math.max(1.85, miniEngage - 0.55);
            double horizDist = Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ());
            boolean miniAdvance = !player.isWithinEntityInteractionRange(target, 0) && angle < 45;
            boolean miniRetreat = !miniAdvance && cfg.meleeBackpedal && horizDist < miniBackDist
                    && !obstacleAhead(false, true, false, false) && withinOrbTetherIfStepBack();
            boolean miniOrbit = cfg.orbitInCombat
                    && ((horizDist < miniBackDist && !miniRetreat) || player.horizontalCollision || wallPushTicks >= 1);
            if (horizDist < miniBackDist && !miniRetreat && orbAnchorPos != null && tick < orbActiveUntilTick) {
                orbitDirection = orbReturnOrbitDirection();
            }
            adapter.move(miniAdvance, miniRetreat, miniOrbit, false);
        } else if (isToughTarget) {
            // Voidling Extremist (8M HP): advance into comfortable melee pocket and hold stable aim without circular orbiting.
            double horizDist = Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ());
            adapter.move((horizDist > 2.25 || !player.isWithinEntityInteractionRange(target, 0)) && angle < 45, false, false, false);
        } else {
            // Tighten close-range approach on one-shot mobs while ensuring 3.0m interaction reach is always entered.
            boolean advanceOneShot = distance > 2.55
                    ? (angle < 45)
                    : ((angle < 28 && distance > 1.85) || (!player.isWithinEntityInteractionRange(target, 0) && angle < 35));
            boolean backOffOneShot = !advanceOneShot && distance < 1.35 && angle > 20
                    && !obstacleAhead(false, true, false, false)
                    && (!isTerrainModeledUnderPlayer() || !cliffAhead(false, true, false, false));
            adapter.move(advanceOneShot, backOffOneShot, false, false);
        }
        if (!readyToSwing) return;
        boolean waitSoulcryBeforeHit = isToughTarget && soulcryAllowed && usedAbilityThisTick;
        boolean waitShiftBeforeHit = isToughTarget && fdSneaking && minibossShiftSinceTick == tick;
        if (!waitSoulcryBeforeHit && !waitShiftBeforeHit) {
            adapter.attack(false);
        }
    }

    private boolean isRareLootEntity(ItemEntity item) {
        if (item == null) return false;
        ItemStack stack = item.getItem();
        if (SkyblockItemResolver.isCommonSlayerDrop(stack)) return false;
        if (SkyblockItemResolver.isRareSlayerDrop(stack)) return true;
        return recentRareDropChatTick >= 0 && tick - recentRareDropChatTick <= 120L;
    }

    private boolean pickupLoot(Minecraft client, Adapter adapter) {
        ModConfig cfg = ModConfig.getInstance();
        if (!cfg.autoLoot) {
            movement.clear(client);
            return true;
        }
        ItemEntity bestItem = null;
        boolean bestIsRare = false;
        double bestDistSq = (double) cfg.lootRadius * cfg.lootRadius;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof ItemEntity item) || !e.isAlive() || !isFiniteEntity(item)) continue;
            if (ignoredLootIds.contains(e.getUUID())) continue;
            if (Math.abs(e.getY() - player.getY()) > 3.5) continue;
            double horizDistSq = Math.pow(e.getX() - player.getX(), 2) + Math.pow(e.getZ() - player.getZ(), 2);
            if (!Double.isFinite(horizDistSq) || horizDistSq > bestDistSq) continue;
            if (!clearSight(e.position().add(0, 0.3, 0))) continue;
            boolean itemRare = isRareLootEntity(item);
            if (bestItem == null || (itemRare && !bestIsRare)
                    || (itemRare == bestIsRare && horizDistSq < bestDistSq)) {
                bestItem = item;
                bestIsRare = itemRare;
                bestDistSq = horizDistSq;
            }
        }
        if (bestItem == null) {
            movement.clear(client);
            activeLootItemId = null;
            lootApproachStartTick = -100L;
            lootStandStartTick = -100L;
            return true;
        }
        if (bestIsRare) {
            quest.noteRareLootActive();
        }
        if (!Objects.equals(activeLootItemId, bestItem.getUUID())) {
            activeLootItemId = bestItem.getUUID();
            lootApproachStartTick = tick;
            lootStandStartTick = -100L;
        }
        double horizDist = Math.hypot(player.getX() - bestItem.getX(), player.getZ() - bestItem.getZ());
        double dy = Math.abs(bestItem.getY() - player.getY());
        if (horizDist <= 1.35 && dy <= 2.2) {
            movement.clear(client);
            Vec3 itemLook = bestItem.position().add(0, 0.2, 0);
            if (angleErrorTo(itemLook) > 16.0) {
                lookAt(client, itemLook);
            }
            if (lootStandStartTick < 0) {
                lootStandStartTick = tick;
            }
            long maxStand = bestIsRare ? 90L : 22L;
            if (tick - lootStandStartTick >= maxStand) {
                ignoredLootIds.add(bestItem.getUUID());
                activeLootItemId = null;
                lootApproachStartTick = -100L;
                lootStandStartTick = -100L;
                if (bestIsRare) {
                    adapter.notifyUser("autoVoidgloom: rare drop remained on ground (inventory full?).");
                }
            }
            return false;
        }
        long maxApproach = bestIsRare ? 70L : 28L;
        if (tick - lootApproachStartTick >= maxApproach) {
            ignoredLootIds.add(bestItem.getUUID());
            activeLootItemId = null;
            lootApproachStartTick = -100L;
            lootStandStartTick = -100L;
            movement.clear(client);
            return false;
        }
        double angle = lookAt(client, bestItem.position().add(0, 0.25, 0));
        int lootCliffDepth = isStandingOnThinPerch() ? 12 : 3;
        boolean cliffBlock = isTerrainModeledUnderPlayer() && cliffAhead(true, false, false, false, lootCliffDepth);
        boolean moveFwd = angle < 45.0 && !cliffBlock;
        boolean stepJump = moveFwd && isClimbableStepAhead(true, false, false, false);
        boolean allowSprint = moveFwd && horizDist > 2.8;
        movement.apply(client, new StochasticInputEngine.Motion(moveFwd, false, false, false, stepJump, allowSprint), false);
        return false;
    }

    private boolean tryDispatchSlayer(Minecraft client, Adapter adapter, ModConfig cfg) {
        if (!cfg.autoQuest || client.player == null || client.player.connection == null) return false;
        if (client.isPaused() || client.gui.screen() != null || !isClientRunnableWhenUnfocused(client)) return false;
        QuestController.SidebarStatus liveStatus = QuestController.parseSidebar(readSidebarLines(client), cfg.slayerTier);
        if (liveStatus == QuestController.SidebarStatus.FARMING_VOIDGLOOM_IV
                || liveStatus == QuestController.SidebarStatus.BOSS_READY) {
            quest.markActiveFromMenu(tick);
            return false;
        }
        Connection current = client.getConnection() == null ? null : client.getConnection().getConnection();
        if (current == null || !current.isConnected()) return false;
        long minIntervalMs = Math.clamp(cfg.slayerCommandCooldownTicks, 100, 1200) * 50L;
        if (lastSlayerConnection == current && nowMs - lastSlayerDispatchMs < minIntervalMs) {
            return false;
        }
        int abiphoneHotbarSlot = -1;
        int batphoneHotbarSlot = -1;
        if (player != null) {
            var inv = player.getInventory();
            for (int slot = 0; slot < 9; slot++) {
                ItemStack stack = inv.getItem(slot);
                if (abiphoneHotbarSlot < 0 && SkyblockItemResolver.isAbiphone(stack)) abiphoneHotbarSlot = slot;
                if (batphoneHotbarSlot < 0 && BATPHONE.matches(stack)) batphoneHotbarSlot = slot;
            }
        }
        ModConfig.QuestMethod method = cfg.questMethod == null ? ModConfig.QuestMethod.ABIPHONE_GUI : cfg.questMethod;
        boolean dispatched = switch (method) {
            case ABIPHONE_GUI -> {
                if (abiphoneHotbarSlot >= 0) yield useHotbarQuestItem(client, current, abiphoneHotbarSlot);
                if (quest.needsBatphone() && batphoneHotbarSlot >= 0) yield useHotbarQuestItem(client, current, batphoneHotbarSlot);
                yield dispatchQuestCommand(adapter, current, "call slayer");
            }
            case CALL_MADDOX_CMD -> dispatchQuestCommand(adapter, current, "call maddox");
            case SLAYER_COMMAND_ONLY -> dispatchQuestCommand(adapter, current, "call slayer");
            case BATPHONE_ONLY -> batphoneHotbarSlot >= 0 && useHotbarQuestItem(client, current, batphoneHotbarSlot);
            case AUTO_COOKIE_OR_BATPHONE -> {
                if (!quest.needsBatphone()) {
                    if (abiphoneHotbarSlot >= 0) yield useHotbarQuestItem(client, current, abiphoneHotbarSlot);
                    yield dispatchQuestCommand(adapter, current, "call slayer");
                }
                if (batphoneHotbarSlot >= 0) yield useHotbarQuestItem(client, current, batphoneHotbarSlot);
                yield dispatchQuestCommand(adapter, current, "call slayer");
            }
        };
        if (dispatched) {
            route = List.of();
            routeGoal = null;
            fdSneaking = false;
            movement.clear(client);
        }
        return dispatched;
    }

    private boolean useHotbarQuestItem(Minecraft client, Connection current, int slot) {
        if (player == null) return false;
        player.getInventory().setSelectedSlot(slot);
        if (client.gameMode != null) {
            client.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            player.swing(InteractionHand.MAIN_HAND);
        }
        slayerMenu.arm(nowMs, 15_000L);
        lastSlayerConnection = current;
        lastSlayerDispatchMs = nowMs;
        return true;
    }

    private boolean dispatchQuestCommand(Adapter adapter, Connection current, String command) {
        slayerMenu.arm(nowMs, 15_000L);
        adapter.command(command);
        lastSlayerConnection = current;
        lastSlayerDispatchMs = nowMs;
        return true;
    }

    private void notifyQuestRetryCap(Adapter adapter) {
        if (quest.isRetryCapReached()) {
            if (!retryCapNotified) {
                retryCapNotified = true;
                adapter.notifyUser("autoVoidgloom: Maddox quest retry limit reached; check Abiphone/quest state.");
            }
        } else {
            retryCapNotified = false;
        }
    }

    private int resolveWeaponSlot(Entity entity, int slot) {
        if (slot != 0 || player == null) return slot;
        var inventory = player.getInventory();
        ModConfig cfg = ModConfig.getInstance();
        if (farmTarget == null && cfg.useMagicFindSwap) {
            long tierMaxHp = local.voidgloom.core.FightTracker.maxHpForTier(cfg.slayerTier);
            boolean lowHp = lastBossHp != null && lastBossHp > 0 && lastBossHp < tierMaxHp * 0.05;
            if (!lowHp && entity instanceof EnderMan && entity instanceof net.minecraft.world.entity.LivingEntity living) {
                double hpRatio = living.getHealth() / Math.max(1.0, living.getMaxHealth());
                lowHp = hpRatio < 0.05;
            }
            if (lowHp) { // Boss HP < 5%: Magic Find Swap
                for (int index = 0; index < 9; index++) {
                    if (DAEDALUS.matches(inventory.getItem(index))) {
                        return index + 1;
                    }
                }
            }
        }
        int fallbackSlot = 0;
        for (int index = 0; index < 9; index++) {
            ItemStack stack = inventory.getItem(index);
            if (KATANA.matches(stack)) {
                return index + 1;
            }
            if (fallbackSlot == 0 && SkyblockItemResolver.isMeleeFallbackWeapon(stack)) {
                fallbackSlot = index + 1;
            }
        }
        return fallbackSlot;
    }

    private void attack(Minecraft client, Entity entity, int slot) {
        var inventory = player.getInventory();
        slot = resolveWeaponSlot(entity, slot);
        if (slot != 0) {
            if (inventory.getItem(slot - 1).isEmpty()) return;
            inventory.setSelectedSlot(slot - 1);
        }
        // Trigger a real native left-click via Minecraft's bound key so handleKeybinds -> startAttack() performs the swing.
        boolean nativeGameMode = client.gameMode != null && client.gameMode.getClass() == MultiPlayerGameMode.class;
        KeyMapping attackKey = client.options != null ? client.options.keyAttack : null;
        boolean useNativeClick = attackKey != null && !attackKey.isUnbound();
        if (useNativeClick) {
            KeyMapping.click(InputConstants.getKey(attackKey.saveString()));
            lastAttackQueuedTick = tick;
        }
        boolean directTargetHit = client.hitResult instanceof EntityHitResult hit && hit.getEntity() == entity;
        if (!useNativeClick || (!nativeGameMode && directTargetHit)) {
            client.gameMode.attack(player, entity);
            player.swing(InteractionHand.MAIN_HAND);
            lastAttackQueuedTick = tick;
        }
        if (farmTarget != null && Objects.equals(entity.getUUID(), farmTarget) && farmTargetFirstAttackTick < 0) {
            farmTargetFirstAttackTick = tick;
        }
        attackTimes.addLast(monotonicMs());
        while (!attackTimes.isEmpty() && monotonicMs() - attackTimes.getFirst() >= 1000) attackTimes.removeFirst();
    }

    private boolean tryUse(Minecraft client, HotbarRole role) {
        if (lastUseTick == tick) return false;
        if (isRagnarockChannelingNow() && role != RAGNAROCK && role != FLORID
                && role != END_STONE && role != CLOAK && role != TELEPORT) {
            return false;
        }
        var inventory = player.getInventory();
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!role.matches(stack)) continue;
            inventory.setSelectedSlot(slot);
            boolean nativeGameMode = client.gameMode != null && client.gameMode.getClass() == MultiPlayerGameMode.class;
            KeyMapping useKey = client.options != null ? client.options.keyUse : null;
            boolean useNativeRight = role == SOUL_WHIP && useKey != null && !useKey.isUnbound();
            if (useNativeRight) {
                KeyMapping.click(InputConstants.getKey(useKey.saveString()));
                player.swing(InteractionHand.MAIN_HAND);
            }
            if (!useNativeRight || !nativeGameMode) {
                var result = client.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                // Release shortbow / usable items immediately so vanilla draw state never stalls movement or melee attacks.
                if (player.isUsingItem()) {
                    client.gameMode.releaseUsingItem(player);
                    if (player.isUsingItem()) {
                        player.stopUsingItem();
                    }
                }
                if (result.consumesAction() || role == TERMINATOR || role == SOUL_WHIP || role == POWER_ORB) {
                    player.swing(InteractionHand.MAIN_HAND);
                }
            }
            lastUseTick = tick; // Server abilities may report PASS locally; this is an attempt, not confirmation.
            return true;
        }
        return false;
    }

    private boolean isEtherwarpLandableBlock(BlockPos hitBlock) {
        if (hitBlock == null || level == null) return false;
        var state = level.getBlockState(hitBlock);
        if (state == null || state.isAir()) return false;
        var shape = state.getCollisionShape(level, hitBlock);
        if (shape == null || shape.isEmpty()) return false;
        if (LocalGridPathfinder.isTeleportPadBlock(level, hitBlock)) return false;
        BlockPos feet = hitBlock.above();
        BlockPos head = hitBlock.above(2);
        if (LocalGridPathfinder.isTeleportPadColumn(level, feet)) return false;
        var feetShape = level.getBlockState(feet).getCollisionShape(level, feet);
        var headShape = level.getBlockState(head).getCollisionShape(level, head);
        return (feetShape == null || feetShape.isEmpty())
                && (headShape == null || headShape.isEmpty());
    }

    private boolean clearSight(Vec3 point) {
        var context = new ClipContext(player.getEyePosition(), point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player);
        var hit = level.clip(context);
        if (hit == null || hit.getType() == HitResult.Type.MISS) return true;
        if (hit instanceof BlockHitResult blockHit) {
            BlockPos targetBlock = BlockPos.containing(point.x, point.y, point.z);
            if (level.getBlockState(blockHit.getBlockPos()).is(Blocks.BEACON)
                    && blockHit.getBlockPos().distSqr(targetBlock) <= 1) {
                return true;
            }
        }
        return false;
    }

    public static void onRenderFrame(Minecraft client) {
        onRenderFrame(client, 1.0f);
    }

    public static void onRenderFrame(Minecraft client, float partialTick) {
        ZealotFarmController current = run;
        if (current == null || client == null || client.player != current.player || client.isPaused()) {
            return;
        }
        if (current.renderInterpActive && current.renderTurnStartNs > 0L) {
            if (Math.abs(current.player.getYRot() - current.renderLastAppliedYaw) > 0.01f
                    || Math.abs(current.player.getXRot() - current.renderLastAppliedPitch) > 0.01f) {
                current.renderInterpActive = false;
                return;
            }
            long nowNs = System.nanoTime();
            double alpha = Math.clamp((nowNs - current.renderTurnStartNs) / (double) current.renderTurnSpanNs, 0.0, 1.0);
            double smooth = alpha * alpha * (3.0 - 2.0 * alpha);
            float frameYaw = (float) (current.renderBaseYaw + (current.renderTargetYaw - current.renderBaseYaw) * smooth);
            float framePitch = Math.clamp(
                    (float) (current.renderBasePitch + (current.renderTargetPitch - current.renderBasePitch) * smooth),
                    -90.0f, 90.0f);
            current.player.setYRot(frameYaw);
            current.player.setXRot(framePitch);
            current.renderLastAppliedYaw = frameYaw;
            current.renderLastAppliedPitch = framePitch;
            if (alpha >= 1.0) {
                current.renderInterpActive = false;
            }
            return;
        }
        if (!isClientRunnableWhenUnfocused(client) || (client.gui != null && client.gui.screen() != null)) {
            current.lastRenderFrameNs = 0L;
            current.frameVelYaw = 0.0;
            current.frameVelPitch = 0.0;
            return;
        }
        long nowNs = System.nanoTime();
        if (current.lastRenderFrameNs > 0L && nowNs - current.lastRenderFrameNs < 900_000L) {
            return;
        }
        double dtSec = current.lastRenderFrameNs <= 0L
                ? 0.008
                : Math.clamp((nowNs - current.lastRenderFrameNs) * 1e-9, 0.001, 0.05);
        current.lastRenderFrameNs = nowNs;
        current.renderedSinceLastStep = true;
        current.liveRenderFrames = Math.min(10, current.liveRenderFrames + 1);

        float curYaw = current.player.getYRot();
        float curPitch = current.player.getXRot();
        if (current.hasRenderExpected) {
            double extYaw = Math.abs(HumanAimEngine.wrap(curYaw - current.renderExpectedYaw));
            double extPitch = Math.abs(curPitch - current.renderExpectedPitch);
            if (extYaw > 6.0 || extPitch > 6.0) {
                if (Math.hypot(extYaw, extPitch) > 70.0 && dtSec < 0.045 && current.tick - current.lastTeleportTick > 25) {
                    current.externalSnapTicks.addLast(current.tick);
                    while (!current.externalSnapTicks.isEmpty()
                            && current.tick - current.externalSnapTicks.getFirst() > 60) {
                        current.externalSnapTicks.removeFirst();
                    }
                    if (current.externalSnapTicks.size() >= 3 && !current.externalHaltRequested) {
                        current.externalHaltReason = "autoVoidgloom: repeated sudden camera snaps detected, stopped safely.";
                        current.externalHaltRequested = true;
                    }
                }
                if (current.farmTarget == null && current.target != null) {
                    current.frameVelYaw *= 0.35;
                    current.frameVelPitch *= 0.35;
                    current.gcdRemYaw = 0.0;
                    current.gcdRemPitch = 0.0;
                    current.renderExpectedYaw = curYaw;
                    current.renderExpectedPitch = curPitch;
                } else {
                    current.manualMouseYieldUntilMs = monotonicMs() + 350L;
                    current.frameVelYaw = 0.0;
                    current.frameVelPitch = 0.0;
                    current.gcdRemYaw = 0.0;
                    current.gcdRemPitch = 0.0;
                    current.renderExpectedYaw = curYaw;
                    current.renderExpectedPitch = curPitch;
                    return;
                }
            }
        }
        if ((monotonicMs() < current.manualMouseYieldUntilMs && !(current.farmTarget == null && current.target != null))
                || !current.renderAimActive
                || nowNs > current.renderAimExpireNs) {
            double decay = Math.exp(-12.0 * dtSec);
            current.frameVelYaw *= decay;
            current.frameVelPitch *= decay;
            current.renderExpectedYaw = curYaw;
            current.renderExpectedPitch = curPitch;
            current.hasRenderExpected = true;
            return;
        }
        Vec3 targetPt = current.renderAimStaticPoint;
        if (current.renderAimEntity != null && current.renderAimEntity.isAlive() && !current.renderAimEntity.isRemoved()) {
            targetPt = safeEntityPos(current.renderAimEntity, partialTick).add(current.renderAimOffset);
        }
        if (targetPt == null) {
            return;
        }
        Vec3 eye = safeEntityEye(current.player, partialTick);
        Vec3 diff = targetPt.subtract(eye);
        double horiz = diff.horizontalDistance();
        float targetYaw = horiz < 0.04
                ? curYaw
                : (float) (Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90.0);
        float targetPitch = (float) Math.clamp(
                -Math.toDegrees(Math.atan2(diff.y, Math.max(horiz, 0.45))),
                -90.0, 90.0);

        double errYaw = HumanAimEngine.wrap(targetYaw - curYaw);
        if (Math.abs(errYaw) > 155.0 && Math.abs(current.frameVelYaw) > 45.0
                && Math.signum(errYaw) != Math.signum(current.frameVelYaw)) {
            if (Math.abs(errYaw) >= 168.0) {
                errYaw = errYaw > 0.0 ? errYaw - 360.0 : errYaw + 360.0;
            } else {
                current.frameVelYaw *= 0.2;
            }
        }
        double errPitch = targetPitch - curPitch;
        double totalErr = Math.hypot(errYaw, errPitch);
        boolean activeBossTracking = current.farmTarget == null && current.target != null;
        if (totalErr > 28.0 && Math.hypot(current.frameVelYaw, current.frameVelPitch) < 15.0) {
            if (totalErr > 32.0) {
                current.renderArcSign = current.random.nextBoolean() ? 1.0 : -1.0;
            }
            current.renderSweepSpeedScale = 0.90 + current.random.nextDouble() * 0.22;
        }
        if (Math.abs(errYaw) > 25.0 && (activeBossTracking || current.route.isEmpty())) {
            errPitch += Math.sin(Math.clamp(errYaw / 180.0, -1.0, 1.0) * Math.PI) * current.renderArcSign * 1.1;
        }
        double cfgMult = ModConfig.getInstance().aimSpeedMultiplier;
        double mult = cfgMult <= 0.0 ? 1.0 : Math.clamp(cfgMult, 0.4, 2.5);
        boolean inGlyphEvasion = current.farmTarget == null
                && current.combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION;
        boolean urgentWarpAim = inGlyphEvasion
                || (current.farmTarget == null && current.hitshieldWarpTarget != null);
        boolean patrolRoamMode = current.farmTarget == null && current.target == null;
        double sweepScale = urgentWarpAim
                ? Math.max(1.0, current.renderSweepSpeedScale)
                : current.renderSweepSpeedScale;
        double omega = (urgentWarpAim
                ? 25.0
                : (activeBossTracking
                        ? (totalErr > 18.0 ? 18.5 : (13.0 + 4.5 * (totalErr / 18.0)))
                        : (patrolRoamMode
                                ? (totalErr > 18.0 ? 11.2 : (7.6 + 2.8 * (totalErr / 18.0)))
                                : (totalErr > 18.0 ? 13.5 : (9.2 + 3.2 * (totalErr / 18.0))))))
                * Math.sqrt(mult) * sweepScale;
        double exp = Math.exp(-omega * dtSec);

        double cYaw = omega * errYaw - current.frameVelYaw;
        double nextErrYaw = (errYaw + cYaw * dtSec) * exp;
        double stepYaw = errYaw - nextErrYaw;
        double nextVelYaw = (current.frameVelYaw + omega * cYaw * dtSec) * exp;

        double cPitch = omega * errPitch - current.frameVelPitch;
        double nextErrPitch = (errPitch + cPitch * dtSec) * exp;
        double stepPitch = errPitch - nextErrPitch;
        double nextVelPitch = (current.frameVelPitch + omega * cPitch * dtSec) * exp;

        double maxYawRate = (urgentWarpAim ? 760.0 : (activeBossTracking ? 560.0 : (patrolRoamMode ? 275.0 : 390.0))) * mult;
        double maxStepYaw = maxYawRate * dtSec;
        if (Math.abs(stepYaw) > maxStepYaw) {
            stepYaw = Math.copySign(maxStepYaw, stepYaw);
            nextVelYaw = Math.copySign(Math.min(Math.abs(nextVelYaw), maxYawRate), stepYaw);
        }
        double maxPitchRate = (urgentWarpAim ? 520.0 : (activeBossTracking ? 360.0 : (patrolRoamMode ? 180.0 : 270.0))) * mult;
        double maxStepPitch = maxPitchRate * dtSec;
        if (Math.abs(stepPitch) > maxStepPitch) {
            stepPitch = Math.copySign(maxStepPitch, stepPitch);
            nextVelPitch = Math.copySign(Math.min(Math.abs(nextVelPitch), maxPitchRate), stepPitch);
        }
        current.frameVelYaw = nextVelYaw;
        current.frameVelPitch = nextVelPitch;

        double sens = 0.5;
        if (client.options != null && client.options.sensitivity() != null
                && client.options.sensitivity().get() != null) {
            sens = client.options.sensitivity().get();
        }
        float gcd = HumanAimEngine.sensitivityGcd(sens);
        current.gcdRemYaw += stepYaw;
        current.gcdRemPitch += stepPitch;
        float appliedYaw = Math.round(current.gcdRemYaw / gcd) * gcd;
        float appliedPitch = Math.round(current.gcdRemPitch / gcd) * gcd;
        current.gcdRemYaw = Math.clamp(current.gcdRemYaw - appliedYaw, -gcd, gcd);
        current.gcdRemPitch = Math.clamp(current.gcdRemPitch - appliedPitch, -gcd, gcd);

        if (curPitch + appliedPitch > 90.0f) {
            appliedPitch = (float) Math.floor((90.0f - curPitch) / gcd) * gcd;
            current.frameVelPitch = 0.0;
            current.gcdRemPitch = 0.0;
        } else if (curPitch + appliedPitch < -90.0f) {
            appliedPitch = (float) Math.ceil((-90.0f - curPitch) / gcd) * gcd;
            current.frameVelPitch = 0.0;
            current.gcdRemPitch = 0.0;
        }
        float nextYaw = curYaw + appliedYaw;
        float nextPitch = Math.clamp(curPitch + appliedPitch, -90.0f, 90.0f);
        current.player.setYRot(nextYaw);
        current.player.setXRot(nextPitch);
        current.player.yRotO = nextYaw;
        current.player.xRotO = nextPitch;
        current.renderExpectedYaw = nextYaw;
        current.renderExpectedPitch = nextPitch;
        current.hasRenderExpected = true;
    }

    private static Vec3 safeEntityPos(Entity entity, float partialTick) {
        if (!isFiniteEntity(entity)) return Vec3.ZERO;
        Vec3 cur = entity.position();
        if (partialTick >= 0.999f || entity.tickCount <= 1) return cur;
        try {
            Vec3 lerped = entity.getPosition(partialTick);
            if (isFiniteVec(lerped) && lerped.distanceToSqr(cur) <= 16.0) {
                return lerped;
            }
        } catch (Throwable ignored) { }
        return cur;
    }

    private static Vec3 safeEntityEye(Entity entity, float partialTick) {
        if (!isFiniteEntity(entity)) return Vec3.ZERO;
        Vec3 cur = entity.getEyePosition();
        if (!isFiniteVec(cur)) return Vec3.ZERO;
        if (partialTick >= 0.999f || entity.tickCount <= 1) return cur;
        try {
            Vec3 lerped = entity.getEyePosition(partialTick);
            if (isFiniteVec(lerped) && lerped.distanceToSqr(cur) <= 16.0) {
                return lerped;
            }
        } catch (Throwable ignored) { }
        return cur;
    }

    private double lookAt(Minecraft client, Vec3 point) {
        if (!isFiniteVec(point) || player == null || !isFiniteVec(player.getEyePosition())) {
            return 0.0;
        }
        if (renderInterpActive
                && Math.abs(player.getYRot() - renderLastAppliedYaw) < 0.01f
                && Math.abs(player.getXRot() - renderLastAppliedPitch) < 0.01f) {
            player.setYRot(renderTargetYaw);
            player.setXRot(renderTargetPitch);
        }
        Vec3 eye = player.getEyePosition();
        Vec3 aimTarget = point;
        boolean inActiveBossFight = farmTarget == null && target instanceof EnderMan && target.isAlive();
        if (idle == FailsafeController.Idle.LOOK && nowMs < idleUntil && defensiveLook != null && !inActiveBossFight) {
            Vec3 rawDiff = aimTarget.subtract(eye);
            double rawHoriz = rawDiff.horizontalDistance();
            float rawYaw = rawHoriz < 0.04 ? player.getYRot() : (float) Math.toDegrees(Math.atan2(rawDiff.z, rawDiff.x)) - 90;
            float rawPitch = (float) -Math.toDegrees(Math.atan2(rawDiff.y, Math.max(rawHoriz, 0.45)));
            Vec3 glanceDiff = point(defensiveLook).subtract(eye);
            float glanceYaw = (float) Math.toDegrees(Math.atan2(glanceDiff.z, glanceDiff.x)) - 90;
            float glancePitch = (float) -Math.toDegrees(Math.atan2(glanceDiff.y, Math.max(glanceDiff.horizontalDistance(), 0.45)));
            float yawOffset = (float) Math.clamp(HumanAimEngine.wrap(glanceYaw - rawYaw), -1.5, 1.5);
            float pitchOffset = Math.clamp(glancePitch - rawPitch, -1.0f, 1.0f);
            double len = Math.max(1.0, rawDiff.length());
            double ry = Math.toRadians(rawYaw + yawOffset);
            double rp = Math.toRadians(Math.clamp(rawPitch + pitchOffset, -89.0f, 89.0f));
            aimTarget = eye.add(-Math.sin(ry) * Math.cos(rp) * len, -Math.sin(rp) * len, Math.cos(ry) * Math.cos(rp) * len);
        }
        Vec3 difference = aimTarget.subtract(eye);
        double horiz = difference.horizontalDistance();
        float yaw = horiz < 0.04 ? player.getYRot() : (float) Math.toDegrees(Math.atan2(difference.z, difference.x)) - 90;
        float pitch = (float) -Math.toDegrees(Math.atan2(difference.y, Math.max(horiz, 0.45)));

        long nowNs = System.nanoTime();
        boolean liveRenderActive = liveRenderFrames >= 2 && (nowNs - lastRenderFrameNs) < 120_000_000L;
        if (liveRenderActive) {
            renderAimActive = true;
            renderAimExpireNs = nowNs + 180_000_000L;
            renderAimStaticPoint = aimTarget;
            boolean usingDelayedPoint = (farmTarget == null && tick <= bossTeleportReactUntilTick)
                    || (farmTarget != null && tick <= farmTurnReactUntilTick)
                    || (farmTarget == null && tick <= stateTurnReactUntilTick)
                    || (idle == FailsafeController.Idle.LOOK && nowMs < idleUntil);
            boolean gazingHead = farmTarget == null
                    && combat.state() == VoidgloomStateMachine.State.NUKEKUBI_GAZE
                    && combat.selectedHead() != null
                    && target != null
                    && point.distanceToSqr(aimPoint(target)) > 0.35;
            if (!usingDelayedPoint && !gazingHead && target != null && target.isAlive() && !target.isRemoved()
                    && point.distanceToSqr(target.position().add(0, target.getBbHeight() * 0.5, 0)) <= 4.0) {
                renderAimEntity = target;
                renderAimOffset = aimTarget.subtract(target.position());
            } else {
                renderAimEntity = null;
                renderAimOffset = Vec3.ZERO;
            }
            renderInterpActive = false;
            renderTurnStartNs = 0L;
            lastAimDeltaDeg = stepMeasuredRotDeltaDeg;
            lastAppliedLookPoint = point;
            return Math.max(Math.abs(HumanAimEngine.wrap(yaw - player.getYRot())), Math.abs(pitch - player.getXRot()));
        }

        renderAimActive = false;
        renderAimEntity = null;
        float currentYaw = player.getYRot();
        float currentPitch = player.getXRot();
        float wrappedCurrentYaw = (float) Math.IEEEremainder(currentYaw, 360.0);
        var rotation = aim.smoothLook(wrappedCurrentYaw, currentPitch, yaw, pitch,
                client.options.sensitivity().get(), ModConfig.getInstance().aimSpeedMultiplier);
        float deltaYaw = (float) HumanAimEngine.wrap(rotation.yaw() - wrappedCurrentYaw);
        float deltaPitch = rotation.pitch() - currentPitch;
        float nextYaw = currentYaw + deltaYaw;
        float nextPitch = Math.clamp(currentPitch + deltaPitch, -90.0f, 90.0f);
        if (!Float.isFinite(nextYaw) || !Float.isFinite(nextPitch)) {
            return 0.0;
        }
        lastAimDeltaDeg = Math.hypot(deltaYaw, deltaPitch);
        player.yRotO = currentYaw;
        player.xRotO = currentPitch;
        player.setYRot(nextYaw);
        player.setXRot(nextPitch);
        renderExpectedYaw = nextYaw;
        renderExpectedPitch = nextPitch;
        hasRenderExpected = true;
        renderBaseYaw = currentYaw;
        renderBasePitch = currentPitch;
        renderTargetYaw = nextYaw;
        renderTargetPitch = nextPitch;
        renderLastAppliedYaw = nextYaw;
        renderLastAppliedPitch = nextPitch;
        renderTurnStartNs = 0L;
        renderInterpActive = Math.abs(deltaYaw) > 1e-4f || Math.abs(deltaPitch) > 1e-4f;
        lastAppliedLookPoint = point;
        return Math.max(Math.abs(HumanAimEngine.wrap(yaw - player.getYRot())), Math.abs(pitch - player.getXRot()));
    }

    private double yawErrorTo(Vec3 point) {
        Vec3 diff = point.subtract(player.getEyePosition());
        if (diff.horizontalDistance() < 0.04) return 0.0;
        float yaw = (float) Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90;
        return Math.abs(HumanAimEngine.wrap(yaw - player.getYRot()));
    }

    private double angleErrorTo(Vec3 point) {
        Vec3 diff = point.subtract(player.getEyePosition());
        double horiz = diff.horizontalDistance();
        float yaw = horiz < 0.04 ? player.getYRot() : (float) Math.toDegrees(Math.atan2(diff.z, diff.x)) - 90;
        float pitch = (float) -Math.toDegrees(Math.atan2(diff.y, Math.max(horiz, 0.45)));
        return Math.max(Math.abs(HumanAimEngine.wrap(yaw - player.getYRot())), Math.abs(pitch - player.getXRot()));
    }

    private boolean isWalkableStepFrom(double refY, BlockPos hitPos) {
        if (level == null || hitPos == null) return false;
        VoxelShape shape = level.getBlockState(hitPos).getCollisionShape(level, hitPos);
        if (shape == null || shape.isEmpty()) return false;
        double topY = hitPos.getY() + shape.max(Direction.Axis.Y);
        if (topY > refY + 1.15) return false;
        var head1 = level.getBlockState(hitPos.above()).getCollisionShape(level, hitPos.above());
        var head2 = level.getBlockState(hitPos.above(2)).getCollisionShape(level, hitPos.above(2));
        return (head1 == null || head1.isEmpty()) && (head2 == null || head2.isEmpty());
    }

    private boolean isWalkableStairSlopeTo(Vec3 dest) {
        if (dest == null || level == null || player == null) return false;
        Vec3 origin = player.position();
        double horiz = Math.hypot(dest.x - origin.x, dest.z - origin.z);
        double dy = Math.abs(dest.y - origin.y);
        if (horiz > 7.5 || dy > 4.5) return false;
        int steps = Math.max(2, Math.min(8, (int) Math.ceil(horiz * 1.5)));
        double prevFloorY = origin.y;
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            double sx = origin.x + (dest.x - origin.x) * t;
            double sz = origin.z + (dest.z - origin.z) * t;
            double slopeY = origin.y + (dest.y - origin.y) * t;
            int bx = (int) Math.floor(sx);
            int bz = (int) Math.floor(sz);
            double foundTop = Double.NaN;
            for (int cy = (int) Math.ceil(slopeY + 1.0); cy >= (int) Math.floor(slopeY - 2.0); cy--) {
                BlockPos check = new BlockPos(bx, cy, bz);
                VoxelShape shape = level.getBlockState(check).getCollisionShape(level, check);
                if (shape != null && !shape.isEmpty()) {
                    foundTop = cy + shape.max(Direction.Axis.Y);
                    break;
                }
            }
            if (Double.isNaN(foundTop) || Math.abs(foundTop - prevFloorY) > 1.35) {
                return false;
            }
            if (!hasClearVerticalBand(new Vec3(sx, foundTop, sz), 1.05, 1.85)) {
                return false;
            }
            BlockPos aboveStep = BlockPos.containing(sx, foundTop + 0.25, sz);
            var feetCheck = level.getBlockState(aboveStep).getCollisionShape(level, aboveStep);
            if (feetCheck != null && !feetCheck.isEmpty()
                    && aboveStep.getY() + feetCheck.max(Direction.Axis.Y) > foundTop + 0.15) {
                return false;
            }
            prevFloorY = foundTop;
        }
        return true;
    }

    private boolean isOpenOrStairClip(Vec3 from, Vec3 to, int cliffDepth) {
        if (from == null || to == null || level == null) return true;
        Vec3 horizDiff = new Vec3(to.x - from.x, 0, to.z - from.z);
        double totalHoriz = horizDiff.length();
        if (totalHoriz < 1e-4) return true;
        Vec3 unit = horizDiff.scale(1.0 / totalHoriz);
        double curX = from.x;
        double curY = from.y;
        double curZ = from.z;
        for (int hop = 0; hop < 3; hop++) {
            Vec3 start = new Vec3(curX, curY + 0.70, curZ);
            Vec3 end = new Vec3(to.x, curY + 0.70, to.z);
            var hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit == null || hit.getType() == HitResult.Type.MISS) {
                return cliffDepth <= 0 || !isCliffOrVoid(new Vec3(to.x, curY, to.z), cliffDepth);
            }
            if (!(hit instanceof BlockHitResult blockHit)) return false;
            BlockPos hitPos = blockHit.getBlockPos();
            if (!isWalkableStepFrom(curY, hitPos)) return false;
            VoxelShape shape = level.getBlockState(hitPos).getCollisionShape(level, hitPos);
            double topY = hitPos.getY() + shape.max(Direction.Axis.Y);
            Vec3 hitLoc = hit.getLocation();
            curX = hitLoc.x + unit.x * 0.15;
            curZ = hitLoc.z + unit.z * 0.15;
            curY = topY;
            double rem = (to.x - curX) * unit.x + (to.z - curZ) * unit.z;
            if (rem <= 0.1) {
                return cliffDepth <= 0 || !isCliffOrVoid(new Vec3(to.x, curY, to.z), cliffDepth);
            }
        }
        return false;
    }

    private boolean obstacleAhead(boolean forward, boolean retreat, boolean orbit, boolean left) {
        Vec3 heading = player.getViewVector(1).multiply(1, 0, 1);
        if (heading.lengthSqr() < 1e-6) return false;
        heading = heading.normalize();
        Vec3 direction = heading.scale(retreat ? -1 : forward ? 1 : 0);
        if (orbit) direction = direction.add(heading.z * (left ? 1 : -1), 0, heading.x * (left ? -1 : 1));
        if (direction.lengthSqr() < 1e-6) return false;
        Vec3 unit = direction.normalize();
        Vec3 end = player.position().add(unit.scale(2.0));
        return !isOpenOrStairClip(player.position(), end, 0);
    }

    private boolean isClimbableStepAhead(boolean forward, boolean retreat, boolean orbit, boolean left) {
        if (!forward && !retreat && !orbit) return false;
        boolean allowProactiveStairStep = !player.horizontalCollision
                && farmTarget == null && target != null && player.onGround();
        if (!player.horizontalCollision && !allowProactiveStairStep) return false;
        Vec3 heading = player.getViewVector(1).multiply(1, 0, 1);
        if (heading.lengthSqr() < 1e-6) return false;
        heading = heading.normalize();
        Vec3 direction = heading.scale(retreat ? -1 : forward ? 1 : 0);
        if (orbit) direction = direction.add(heading.z * (left ? 1 : -1), 0, heading.x * (left ? -1 : 1));
        if (direction.lengthSqr() < 1e-6) return false;
        double probeDist = player.horizontalCollision ? 0.85 : 0.62;
        direction = direction.normalize().scale(probeDist);
        Vec3 shinStart = player.position().add(0, 0.35, 0);
        var shinHit = level.clip(new ClipContext(shinStart, shinStart.add(direction), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (!(shinHit instanceof BlockHitResult blockHit) || blockHit.getType() == HitResult.Type.MISS) return false;
        BlockPos hitPos = blockHit.getBlockPos();
        var hitState = level.getBlockState(hitPos);
        if (hitState.is(Blocks.BEACON)) return false;
        if (combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION) {
            if (tick < glyphJumpSuppressUntilTick || hasLowHardCeiling(player.position())) {
                return false;
            }
            if (routeGoal != null
                    && Math.hypot(player.getX() - (routeGoal.getX() + 0.5), player.getZ() - (routeGoal.getZ() + 0.5)) <= 2.4
                    && routeGoal.getY() <= player.getY() + 0.5) {
                return false;
            }
        }
        VoxelShape shape = hitState.getCollisionShape(level, hitPos);
        if (shape.isEmpty()) return false;
        double stepHeight = (hitPos.getY() + shape.max(Direction.Axis.Y)) - player.getY();
        if (stepHeight <= 0.62 || stepHeight > 1.15) return false;
        Vec3 headStart = player.position().add(0, 1.65, 0);
        Vec3 clearanceStart = player.position().add(0, 2.35, 0);
        var headHit = level.clip(new ClipContext(headStart, headStart.add(direction), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        var upperHit = level.clip(new ClipContext(clearanceStart, clearanceStart.add(direction), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return (headHit == null || headHit.getType() == HitResult.Type.MISS)
                && (upperHit == null || upperHit.getType() == HitResult.Type.MISS);
    }

    private boolean isDestinationBeaconHit(Vec3 dest, HitResult hit) {
        if (!(hit instanceof BlockHitResult blockHit) || hit.getType() == HitResult.Type.MISS) return false;
        BlockPos targetBlock = BlockPos.containing(dest.x, dest.y, dest.z);
        return level.getBlockState(blockHit.getBlockPos()).is(Blocks.BEACON)
                && blockHit.getBlockPos().distSqr(targetBlock) <= 1;
    }

    private boolean isDirectDropToTargetClear(Vec3 targetPos) {
        if (targetPos == null || player == null || level == null) return false;
        Vec3 edgeHoriz = new Vec3(targetPos.x, player.getY(), targetPos.z);
        if (!isOpenClip(player.position(), edgeHoriz)) return false;
        Vec3 headStart = player.position().add(0, 1.55, 0);
        Vec3 headEnd = edgeHoriz.add(0, 1.55, 0);
        var headHit = level.clip(new ClipContext(headStart, headEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (headHit != null && headHit.getType() != HitResult.Type.MISS) return false;
        int dropDepth = Math.clamp((int) Math.ceil(player.getY() - targetPos.y) + 3, 4, 18);
        return hasSolidFloorBelow(edgeHoriz, dropDepth);
    }

    private boolean isFootPathBlocked(Vec3 dest) {
        if (dest == null) return false;
        double horiz = Math.hypot(dest.x - player.getX(), dest.z - player.getZ());
        if (Math.abs(dest.y - player.getY()) > 1.25 && horiz > 2.8) return true;
        Vec3 start = player.position().add(0, 0.65, 0);
        Vec3 end = dest.add(0, 0.65, 0);
        var hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit != null && hit.getType() != HitResult.Type.MISS && !isDestinationBeaconHit(dest, hit)) {
            return true;
        }
        Vec3 headStart = player.position().add(0, 1.55, 0);
        Vec3 headEnd = dest.add(0, 1.55, 0);
        var headHit = level.clip(new ClipContext(headStart, headEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (headHit != null && headHit.getType() != HitResult.Type.MISS && !isDestinationBeaconHit(dest, headHit)) {
            return true;
        }
        if (isTerrainModeledUnderPlayer() && horiz > 1.6) {
            int steps = Math.max(2, Math.min(16, (int) Math.ceil(horiz / 0.85)));
            for (int i = 1; i < steps; i++) {
                Vec3 sample = player.position().lerp(dest, i / (double) steps);
                if (!hasSolidFloorBelow(sample, 4)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isWideFootPathClear(Vec3 dest) {
        if (isFootPathBlocked(dest)) return false;
        if (dest == null) return true;
        Vec3 diff = dest.subtract(player.position());
        double horiz = Math.hypot(diff.x, diff.z);
        if (horiz < 1e-4) return true;
        double px = (-diff.z / horiz) * 0.36;
        double pz = (diff.x / horiz) * 0.36;
        for (double yOff : new double[] { 0.65, 1.55 }) {
            Vec3 baseStart = player.position().add(0, yOff, 0);
            Vec3 baseEnd = dest.add(0, yOff, 0);
            var leftHit = level.clip(new ClipContext(
                    baseStart.add(px, 0, pz), baseEnd.add(px, 0, pz),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (leftHit != null && leftHit.getType() != HitResult.Type.MISS && !isDestinationBeaconHit(dest, leftHit)) return false;
            var rightHit = level.clip(new ClipContext(
                    baseStart.add(-px, 0, -pz), baseEnd.add(-px, 0, -pz),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (rightHit != null && rightHit.getType() != HitResult.Type.MISS && !isDestinationBeaconHit(dest, rightHit)) return false;
        }
        return true;
    }

    private void refreshLiveTeleportPadStands() {
        if (level == null || level.entitiesForRendering() == null) {
            liveTeleportPadStands = List.of();
            return;
        }
        List<Vec3> stands = null;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || !stand.isAlive() || !isFiniteEntity(stand)) continue;
            Component custom = stand.getCustomName();
            if (custom == null) continue;
            String stripped = ChatFormatting.stripFormatting(custom.getString());
            if (stripped == null || stripped.isBlank()) continue;
            if (stripped.toLowerCase(Locale.ROOT).contains("warp to")) {
                if (stands == null) stands = new ArrayList<>(4);
                stands.add(stand.position());
            }
        }
        liveTeleportPadStands = stands == null ? List.of() : List.copyOf(stands);
    }

    private boolean isTeleportPadHazardAt(Vec3 pos) {
        if (pos == null || level == null) return false;
        BlockPos feet = BlockPos.containing(pos.x, pos.y, pos.z);
        if (LocalGridPathfinder.isTeleportPadColumn(level, feet)) {
            return true;
        }
        if (liveTeleportPadStands != null && !liveTeleportPadStands.isEmpty()) {
            for (Vec3 padPos : liveTeleportPadStands) {
                double dx = pos.x - padPos.x;
                double dz = pos.z - padPos.z;
                if (dx * dx + dz * dz <= 1.65 * 1.65 && Math.abs(pos.y - padPos.y) <= 3.8) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasRawSolidFloorBelow(Vec3 pos, int maxDepth) {
        if (pos == null || level == null) return false;
        int bx = (int) Math.floor(pos.x);
        int bz = (int) Math.floor(pos.z);
        int startY = (int) Math.floor(pos.y);
        for (int dy = 0; dy <= maxDepth; dy++) {
            BlockPos check = new BlockPos(bx, startY - dy, bz);
            var state = level.getBlockState(check);
            if (state != null && !state.isAir() && !state.getCollisionShape(level, check).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private double findSolidFloorTopBelow(Vec3 pos, int maxDepth) {
        if (pos == null || level == null || pos.y < VOID_STOP_Y + 2 || isTeleportPadHazardAt(pos)) {
            return Double.NaN;
        }
        int bx = (int) Math.floor(pos.x);
        int bz = (int) Math.floor(pos.z);
        int startY = (int) Math.floor(pos.y);
        for (int dy = 0; dy <= maxDepth; dy++) {
            BlockPos check = new BlockPos(bx, startY - dy, bz);
            if (LocalGridPathfinder.isTeleportPadBlock(level, check)) {
                return Double.NaN;
            }
            var state = level.getBlockState(check);
            if (state != null && !state.isAir()) {
                var shape = state.getCollisionShape(level, check);
                if (shape != null && !shape.isEmpty()) {
                    return check.getY() + shape.max(Direction.Axis.Y);
                }
            }
        }
        return Double.NaN;
    }

    private boolean hasSolidFloorBelow(Vec3 pos, int maxDepth) {
        if (pos == null || level == null || isTeleportPadHazardAt(pos)) return false;
        int bx = (int) Math.floor(pos.x);
        int bz = (int) Math.floor(pos.z);
        int startY = (int) Math.floor(pos.y);
        for (int dy = 0; dy <= maxDepth; dy++) {
            BlockPos check = new BlockPos(bx, startY - dy, bz);
            if (LocalGridPathfinder.isTeleportPadBlock(level, check)) {
                return false;
            }
            var state = level.getBlockState(check);
            if (state != null && !state.isAir() && !state.getCollisionShape(level, check).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private boolean isTerrainModeledUnderPlayer() {
        return player != null && hasRawSolidFloorBelow(player.position(), 5);
    }

    private boolean isStandingOnThinPerch() {
        if (player == null || level == null || !player.onGround()) return false;
        double[][] footprint = {
                { 0.0, 0.0 },
                { 0.28, 0.28 },
                { 0.28, -0.28 },
                { -0.28, 0.28 },
                { -0.28, -0.28 }
        };
        boolean hasThin = false;
        boolean hasFullSolid = false;
        double probeY = player.getY() - 0.15;
        for (double[] off : footprint) {
            BlockPos bp = BlockPos.containing(player.getX() + off[0], probeY, player.getZ() + off[1]);
            var state = level.getBlockState(bp);
            if (state == null || state.isAir()) continue;
            var shape = state.getCollisionShape(level, bp);
            if (shape == null || shape.isEmpty()) continue;
            if (LocalGridPathfinder.isThinPerchBlock(level, bp)) {
                hasThin = true;
            } else {
                hasFullSolid = true;
            }
        }
        return hasThin && !hasFullSolid;
    }

    private boolean isStandingOnElevatedPerch() {
        if (player == null || level == null || !player.onGround() || player.getY() <= VOID_STOP_Y + 2) {
            return false;
        }
        Vec3 origin = player.position();
        int sameLevelOpen = 0;
        int safeDropOpen = 0;
        for (int i = 0; i < 8; i++) {
            double ang = i * (Math.PI / 4.0);
            Vec3 p = origin.add(Math.cos(ang) * 1.25, 0, Math.sin(ang) * 1.25);
            if (!isOpenClip(origin, p) || isTeleportPadHazardAt(p)) continue;
            double top = findSolidFloorTopBelow(p, 2);
            if (Double.isFinite(top)) {
                sameLevelOpen++;
            } else if (nonThinFloorDropDepth(p, 10) >= 1) {
                safeDropOpen++;
            }
        }
        if (safeDropOpen >= 1 && sameLevelOpen <= 1) {
            return true;
        }
        return farmTarget != null && farmZeroMoveTicks >= 8 && safeDropOpen >= 1
                && target != null && player.getY() > target.getY() + 0.45;
    }

    private int nonThinFloorDropDepth(Vec3 pos, int maxDepth) {
        if (pos == null || level == null) return -1;
        int bx = (int) Math.floor(pos.x);
        int bz = (int) Math.floor(pos.z);
        int startY = (int) Math.floor(pos.y);
        for (int dy = 0; dy <= maxDepth; dy++) {
            int y = startY - dy;
            if (y <= (int) VOID_STOP_Y + 2) return -1;
            BlockPos check = new BlockPos(bx, y, bz);
            var state = level.getBlockState(check);
            if (state == null || state.isAir()) continue;
            var shape = state.getCollisionShape(level, check);
            if (shape == null || shape.isEmpty()) continue;
            if (!LocalGridPathfinder.isThinPerchBlock(level, check)) {
                return dy;
            }
        }
        return -1;
    }

    private Vec3 findThinPerchExitDirection(Vec3 preferredTarget) {
        if (player == null || level == null) return Vec3.ZERO;
        Vec3 origin = player.position();
        Vec3 prefDir = Vec3.ZERO;
        if (preferredTarget != null) {
            Vec3 diff = preferredTarget.subtract(origin).multiply(1, 0, 1);
            if (diff.lengthSqr() > 1e-6) {
                prefDir = diff.normalize();
            }
        }
        Vec3 bestDir = Vec3.ZERO;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < 8; i++) {
            double ang = i * (Math.PI / 4.0);
            Vec3 dir = new Vec3(Math.cos(ang), 0, Math.sin(ang));
            Vec3 p1 = origin.add(dir.scale(1.05));
            if (!isOpenClip(origin, p1) || isTeleportPadHazardAt(p1)) continue;
            int drop1 = nonThinFloorDropDepth(p1, 12);
            if (drop1 < 0) continue;
            Vec3 p2 = origin.add(dir.scale(1.85));
            int drop2 = (isOpenClip(origin, p2) && !isTeleportPadHazardAt(p2)) ? nonThinFloorDropDepth(p2, 12) : -1;
            BlockPos p1Under = BlockPos.containing(p1.x, origin.y - 0.15, p1.z);
            double thinPenalty = LocalGridPathfinder.isThinPerchBlock(level, p1Under) ? 3.0 : 0.0;
            double score = (drop2 >= 0 ? 4.0 : 0.0) - drop1 * 0.35 - thinPenalty;
            if (prefDir.lengthSqr() > 1e-6) {
                score += dir.dot(prefDir) * 2.5;
            }
            if (score > bestScore) {
                bestScore = score;
                bestDir = dir;
            }
        }
        return bestDir;
    }

    private boolean isCliffOrVoid(Vec3 pos, int maxDrop) {
        if (pos == null || pos.y < VOID_STOP_Y + 2) return true;
        return !hasSolidFloorBelow(pos, maxDrop);
    }

    private boolean isNearCliffOrVoid(Vec3 pos, double margin, int maxDrop) {
        if (isCliffOrVoid(pos, maxDrop)) return true;
        int dropEdges = 0;
        double[][] offsets = { { margin, 0 }, { -margin, 0 }, { 0, margin }, { 0, -margin } };
        for (double[] off : offsets) {
            Vec3 probe = pos.add(off[0], 0, off[1]);
            if (!hasSolidFloorBelow(probe, maxDrop)) {
                dropEdges++;
                if (!hasSolidFloorBelow(probe, maxDrop + 2) || dropEdges >= 2) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isOpenClip(Vec3 from, Vec3 to) {
        var hit = level.clip(new ClipContext(
                from.add(0, 0.75, 0),
                to.add(0, 0.75, 0),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                player));
        return hit == null || hit.getType() == HitResult.Type.MISS;
    }

    private Vec3 movementVector(boolean forward, boolean retreat, boolean orbit, boolean left) {
        Vec3 heading = player.getViewVector(1).multiply(1, 0, 1);
        if (heading.lengthSqr() < 1e-6) return Vec3.ZERO;
        heading = heading.normalize();
        Vec3 direction = heading.scale(retreat ? -1 : forward ? 1 : 0);
        if (orbit) direction = direction.add(heading.z * (left ? 1 : -1), 0, heading.x * (left ? -1 : 1));
        if (direction.lengthSqr() < 1e-6) return Vec3.ZERO;
        return direction.normalize();
    }

    private boolean cliffAhead(boolean forward, boolean retreat, boolean orbit, boolean left) {
        return cliffAhead(forward, retreat, orbit, left, 3);
    }

    private boolean cliffAhead(boolean forward, boolean retreat, boolean orbit, boolean left, int maxDrop) {
        if (obstacleAhead(forward, retreat, orbit, left)) return false;
        Vec3 direction = movementVector(forward, retreat, orbit, left);
        if (direction.lengthSqr() < 1e-6) return false;
        double[] dists = { 1.15, 2.05, 2.95 };
        double refY = player.getY();
        for (double dist : dists) {
            Vec3 probeFlat = player.position().add(direction.scale(dist));
            if (!isOpenClip(player.position(), probeFlat)) return false;
            Vec3 probeAtRef = new Vec3(probeFlat.x, refY, probeFlat.z);
            double floorTop = findSolidFloorTopBelow(probeAtRef, maxDrop);
            if (Double.isNaN(floorTop)) return true;
            refY = Math.min(refY, floorTop);
        }
        return false;
    }

    private boolean hasClearJumpHeadroom(Vec3 pos) {
        return hasClearVerticalBand(pos, 1.80, 3.85);
    }

    private boolean hasLowHardCeiling(Vec3 pos) {
        return !hasClearVerticalBand(pos, 1.80, 2.85);
    }

    private boolean hasWideJumpHeadroom(Vec3 pos) {
        if (!hasClearJumpHeadroom(pos)) return false;
        double[][] ring = { { 0.65, 0.0 }, { -0.65, 0.0 }, { 0.0, 0.65 }, { 0.0, -0.65 } };
        for (double[] off : ring) {
            if (!hasClearVerticalBand(pos.add(off[0], 0.0, off[1]), 1.80, 3.70)) {
                return false;
            }
        }
        return true;
    }

    private boolean hasClearVerticalBand(Vec3 pos, double relMinY, double relMaxY) {
        if (pos == null || level == null) return true;
        double minY = pos.y + relMinY;
        double maxY = pos.y + relMaxY;
        int byMin = (int) Math.floor(minY);
        int byMax = (int) Math.floor(maxY - 1e-4);
        double[][] footprint = { { 0.0, 0.0 }, { 0.31, 0.31 }, { 0.31, -0.31 }, { -0.31, 0.31 }, { -0.31, -0.31 } };
        for (int by = byMin; by <= byMax; by++) {
            for (double[] off : footprint) {
                BlockPos bp = BlockPos.containing(pos.x + off[0], by, pos.z + off[1]);
                var state = level.getBlockState(bp);
                if (state == null || state.isAir()) continue;
                var shape = state.getCollisionShape(level, bp);
                if (shape == null || shape.isEmpty()) continue;
                double sMin = bp.getY() + shape.min(Direction.Axis.Y);
                double sMax = bp.getY() + shape.max(Direction.Axis.Y);
                if (sMin < maxY && sMax > minY) {
                    return false;
                }
            }
        }
        return true;
    }

    private int countOpenRadialDirections(Vec3 origin, int cliffDepth) {
        if (origin == null || level == null) return 8;
        int openCount = 0;
        for (int i = 0; i < 8; i++) {
            double ang = i * (Math.PI / 4.0);
            double dx = Math.cos(ang);
            double dz = Math.sin(ang);
            Vec3 p1 = origin.add(dx * 1.15, 0, dz * 1.15);
            Vec3 p2 = origin.add(dx * 2.15, 0, dz * 2.15);
            if (isOpenOrStairClip(origin, p1, cliffDepth) && isOpenOrStairClip(origin, p2, cliffDepth)) {
                openCount++;
            }
        }
        return openCount;
    }

    private static double horizontalSegmentDistSq(double ax, double az, double bx, double bz, double px, double pz) {
        double dx = bx - ax;
        double dz = bz - az;
        double lenSq = dx * dx + dz * dz;
        if (lenSq < 1e-6) return (px - ax) * (px - ax) + (pz - az) * (pz - az);
        double t = Math.clamp(((px - ax) * dx + (pz - az) * dz) / lenSq, 0.0, 1.0);
        double cx = ax + dx * t;
        double cz = az + dz * t;
        return (px - cx) * (px - cx) + (pz - cz) * (pz - cz);
    }

    private static boolean segmentNearLethalLaserBeam(
            double px, double py, double pz, double dx, double dz,
            List<LaserDodgeCalculator.BeamSegment> beams, double threshold) {
        if (beams == null || beams.isEmpty()) return false;
        double threshSq = threshold * threshold;
        for (var seg : beams) {
            if (seg == null || seg.a() == null || seg.b() == null) continue;
            double minY = Math.min(seg.a().y(), seg.b().y());
            double maxY = Math.max(seg.a().y(), seg.b().y());
            if (maxY < py - 0.85 || minY > py + 2.45) continue;
            if (segmentsIntersectXZ(px, pz, dx, dz, seg.a().x(), seg.a().z(), seg.b().x(), seg.b().z())) {
                return true;
            }
            double d1 = horizontalSegmentDistSq(seg.a().x(), seg.a().z(), seg.b().x(), seg.b().z(), px, pz);
            double d2 = horizontalSegmentDistSq(seg.a().x(), seg.a().z(), seg.b().x(), seg.b().z(), dx, dz);
            double d3 = horizontalSegmentDistSq(px, pz, dx, dz, seg.a().x(), seg.a().z());
            double d4 = horizontalSegmentDistSq(px, pz, dx, dz, seg.b().x(), seg.b().z());
            if (Math.min(Math.min(d1, d2), Math.min(d3, d4)) < threshSq) {
                return true;
            }
        }
        return false;
    }

    private static boolean segmentsIntersectXZ(
            double ax, double az, double bx, double bz,
            double cx, double cz, double dx, double dz) {
        if (Math.max(ax, bx) < Math.min(cx, dx) - 1e-6 || Math.max(cx, dx) < Math.min(ax, bx) - 1e-6
                || Math.max(az, bz) < Math.min(cz, dz) - 1e-6 || Math.max(cz, dz) < Math.min(az, bz) - 1e-6) {
            return false;
        }
        double o1 = orientXZ(ax, az, bx, bz, cx, cz);
        double o2 = orientXZ(ax, az, bx, bz, dx, dz);
        double o3 = orientXZ(cx, cz, dx, dz, ax, az);
        double o4 = orientXZ(cx, cz, dx, dz, bx, bz);
        return ((o1 > 0 && o2 < 0) || (o1 < 0 && o2 > 0))
                && ((o3 > 0 && o4 < 0) || (o3 < 0 && o4 > 0));
    }

    private static double orientXZ(double ax, double az, double bx, double bz, double px, double pz) {
        return (bx - ax) * (pz - az) - (bz - az) * (px - ax);
    }

    private Vec3 findOpenArenaEscapeSpot(boolean requireHeadroom, boolean terminatorMode, int cliffDepth) {
        if (player == null || level == null) return null;
        Vec3 origin = player.position();
        BlockPos pBlock = player.blockPosition();
        double safeMin = Math.clamp(ModConfig.getInstance().terminatorSafeDistance, 2.2, 9.5);
        double curBossDist = target == null ? 0.0 : Math.hypot(origin.x - target.getX(), origin.z - target.getZ());
        boolean hasOrb = orbAnchorPos != null && tick < orbActiveUntilTick;
        double orbMaxR = hasOrb ? orbSoftRadius() : 0.0;
        double orbHardR = hasOrb ? orbHardRadius() : 0.0;
        double curOrbDist = hasOrb ? orbDist3D(origin) : 0.0;
        Position bossPos = target == null ? null : position(target.position());
        boolean originOnStairs = isOnOrNearStairs(origin);
        int maxR = originOnStairs ? 9 : 7;
        double maxHoriz = originOnStairs ? 9.2 : 7.2;
        int[] searchDys = originOnStairs ? new int[] { 0, 1, -1, 2, -2 } : new int[] { 0, 1, -1 };

        Vec3 bestSpot = null;
        double bestScore = -1e9;
        for (int dx = -maxR; dx <= maxR; dx++) {
            for (int dz = -maxR; dz <= maxR; dz++) {
                double horizOffset = Math.hypot(dx, dz);
                if (horizOffset < 1.8 || horizOffset > maxHoriz) continue;
                BlockPos chosen = null;
                for (int dy : searchDys) {
                    BlockPos cand = pBlock.offset(dx, dy, dz);
                    if (isWalkableGoalBlock(cand)) {
                        chosen = cand;
                        break;
                    }
                }
                if (chosen == null) continue;
                Vec3 center = new Vec3(chosen.getX() + 0.5, chosen.getY(), chosen.getZ() + 0.5);
                if (isCliffOrVoid(center, cliffDepth)) continue;
                if (requireHeadroom && !hasClearJumpHeadroom(center)) continue;

                int openDirs = countOpenRadialDirections(center, cliffDepth);
                if (openDirs <= 2 && !requireHeadroom) continue;
                double distFromPlayer = origin.distanceTo(center);
                boolean directClear = !isFootPathBlocked(center);
                double score = openDirs * 2.5 - Math.abs(distFromPlayer - 3.5) * 0.45 + (directClear ? 3.5 : -1.5);
                if (openDirs >= 6) score += 5.0;
                if (openDirs >= 7) score += 3.0;
                score += !isNearCliffOrVoid(center, 3.0, 5) ? 6.0 : -4.0;
                if (isOnOrNearStairs(center)) {
                    score -= originOnStairs ? 35.0 : 22.0;
                } else if (countNearbyStairBlocks(center, 2) == 0 && countNearbySlopeSteps(center, 2) <= 1) {
                    score += originOnStairs ? 14.0 : 7.0;
                }
                if (hasWideJumpHeadroom(center)) {
                    score += requireHeadroom ? 8.0 : 4.0;
                } else if (hasClearJumpHeadroom(center)) {
                    score += requireHeadroom ? 2.0 : 0.5;
                }
                if (hasOrb) {
                    double orbDist = orbDist3D(center);
                    if (curOrbDist <= orbHardR) {
                        if (orbDist > orbHardR) continue;
                    } else if (orbDist >= curOrbDist - 0.5) {
                        continue;
                    }
                    if (orbDist <= orbMaxR - 1.0) {
                        score += 10.0;
                    } else if (orbDist <= orbMaxR) {
                        score += 4.0;
                    } else {
                        score -= 14.0 + (orbDist - orbMaxR) * 4.0;
                    }
                }
                if (target != null) {
                    double bossDistCand = Math.hypot(center.x - target.getX(), center.z - target.getZ());
                    if (terminatorMode) {
                        if (bossDistCand >= safeMin && bossDistCand <= safeMin + 4.5) {
                            score += 12.0;
                        } else if (bossDistCand > curBossDist) {
                            score += (bossDistCand - curBossDist) * 3.0;
                        } else {
                            score -= (curBossDist - bossDistCand) * 2.5;
                        }
                        if (ZealotFarmController.this.clearSight(center.add(0, 1.5, 0))) {
                            score += 2.0;
                        }
                    } else if (requireHeadroom) {
                        if (bossDistCand >= 5.2 && bossDistCand <= 9.0) {
                            score += 10.0;
                        } else if (bossDistCand >= 4.6 && bossDistCand <= 10.5) {
                            score += 3.5;
                        } else if (bossDistCand < 4.6) {
                            score -= 14.0;
                        }
                        if (bossPos != null && laserCalculator.isPositionLaserSafe(
                                position(center), bossPos, 4.5, liveLaserBeams)) {
                            score += 5.0;
                        }
                    } else {
                        if (bossDistCand >= 2.2 && bossDistCand <= 6.0) {
                            score += 2.5;
                        }
                    }
                    double passBossDistSq = horizontalSegmentDistSq(
                            origin.x, origin.z, center.x, center.z, target.getX(), target.getZ());
                    if (passBossDistSq < 1.25 * 1.25 && bossDistCand > 1.5) {
                        score -= 6.0;
                    }
                }
                if (score > bestScore) {
                    bestScore = score;
                    bestSpot = center;
                }
            }
        }
        return bestSpot;
    }

    private Vec3 findHitshieldAotvRetreatTarget(double safeMin, double warpBlocks) {
        if (player == null || level == null || target == null) return null;
        Vec3 origin = player.position();
        Vec3 eye = player.getEyePosition();
        Vec3 bossPos = target.position();
        Vec3 bossAim = aimPoint(target);
        double dx = origin.x - bossPos.x;
        double dz = origin.z - bossPos.z;
        double len = Math.hypot(dx, dz);
        Vec3 away;
        if (len > 1e-4) {
            away = new Vec3(dx / len, 0.0, dz / len);
        } else {
            Vec3 v = player.getViewVector(1.0F).multiply(-1.0, 0.0, -1.0);
            double vLen = v.horizontalDistance();
            away = vLen > 1e-4 ? v.scale(1.0 / vLen) : new Vec3(0.0, 0.0, -1.0);
        }
        double curBossDist = Math.hypot(dx, dz);
        boolean hasOrb = hasActiveOrb();
        double orbSoft = hasOrb ? orbSoftRadius() : 0.0;
        double orbHard = hasOrb ? orbHardRadius() : 0.0;
        double curOrbDist = hasOrb ? orbDist3D(origin) : 0.0;
        boolean terrainModeled = isTerrainModeledUnderPlayer();
        boolean originOnStairs = terrainModeled && isOnOrNearStairs(origin);
        double pitchY = originOnStairs ? 0.08 : 0.04;
        Vec3 chestEye = eye.subtract(0, 0.5, 0);
        Vec3 curView = player.getViewVector(1.0F).multiply(1.0, 0.0, 1.0);
        double curViewLen = curView.horizontalDistance();
        Vec3 curViewDir = curViewLen > 1e-4 ? curView.scale(1.0 / curViewLen) : null;
        double idealDist = Math.clamp(safeMin + 2.5, 7.5, 11.0);
        double maxBossLandDist = Math.max(13.5, warpBlocks + 4.5);

        Vec3 bestAim = null;
        double bestScore = -1e9;
        double[] degOffsets = { 0.0, -30.0, 30.0, -60.0, 60.0, -90.0, 90.0, -120.0, 120.0 };
        for (double deg : degOffsets) {
            double rad = Math.toRadians(deg);
            double cos = Math.cos(rad);
            double sin = Math.sin(rad);
            Vec3 dir = new Vec3(away.x * cos - away.z * sin, pitchY, away.x * sin + away.z * cos).normalize();
            Vec3 rayEnd = eye.add(dir.scale(warpBlocks + 0.5));
            Vec3 chestRayEnd = chestEye.add(dir.scale(warpBlocks + 0.5));
            var clip = level.clip(new ClipContext(eye, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            var chestClip = level.clip(new ClipContext(chestEye, chestRayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            double minHitDist = Double.POSITIVE_INFINITY;
            if (clip != null && clip.getType() != HitResult.Type.MISS) {
                minHitDist = Math.min(minHitDist, clip.getLocation().distanceTo(eye));
            }
            if (chestClip != null && chestClip.getType() != HitResult.Type.MISS) {
                minHitDist = Math.min(minHitDist, chestClip.getLocation().distanceTo(chestEye));
            }
            Vec3 landing;
            if (Double.isFinite(minHitDist)) {
                if (minHitDist < 4.5) continue;
                landing = eye.add(dir.scale(Math.max(3.6, minHitDist - 0.9)));
            } else {
                landing = eye.add(dir.scale(warpBlocks));
            }
            if (landing.y < VOID_STOP_Y + 2.5 || isTeleportPadHazardAt(landing)) continue;
            double floorTop = terrainModeled ? findSolidFloorTopBelow(landing, 4) : origin.y;
            double maxFloorDelta = originOnStairs ? 2.2 : 1.25;
            if (Double.isNaN(floorTop) || Math.abs(floorTop - origin.y) > maxFloorDelta) continue;
            Vec3 landFeet = new Vec3(landing.x, floorTop, landing.z);
            if (terrainModeled) {
                BlockPos feetBlock = BlockPos.containing(landFeet.x, landFeet.y + 0.1, landFeet.z);
                if (!level.getBlockState(feetBlock).getCollisionShape(level, feetBlock).isEmpty()
                        || !level.getBlockState(feetBlock.above()).getCollisionShape(level, feetBlock.above()).isEmpty()) {
                    continue;
                }
                if (isCliffOrVoid(landFeet, 6) || isTeleportPadHazardAt(landFeet) || isOnOrNearStairs(landFeet)) continue;
            }
            double landBossDist = Math.hypot(landFeet.x - bossPos.x, landFeet.z - bossPos.z);
            if (landBossDist < Math.max(5.5, curBossDist + 2.0) || landBossDist > maxBossLandDist) continue;
            double landOrbDist = 0.0;
            if (hasOrb) {
                landOrbDist = orbDist3D(landFeet);
                if (curOrbDist <= orbHard && landOrbDist > orbHard) continue;
                if (curOrbDist > orbHard && landOrbDist > curOrbDist) continue;
            }
            if (segmentNearLethalLaserBeam(landFeet.x, landFeet.y, landFeet.z, landFeet.x, landFeet.z, liveLaserBeams, 1.8)
                    || segmentNearLethalLaserBeam(landFeet.x, landFeet.y, landFeet.z, landFeet.x, landFeet.z, foreignLaserBeams, 1.8)) {
                continue;
            }
            Vec3 landEye = new Vec3(landFeet.x, landFeet.y + 1.62, landFeet.z);
            var losClip = level.clip(new ClipContext(landEye, bossAim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            boolean hasLos = losClip == null || losClip.getType() == HitResult.Type.MISS;
            Vec3 horizDir = new Vec3(dir.x, 0.0, dir.z).normalize();
            double turnDeg = curViewDir != null
                    ? Math.toDegrees(Math.acos(Math.clamp(curViewDir.dot(horizDir), -1.0, 1.0)))
                    : 0.0;
            double score = 20.0 - Math.abs(landBossDist - idealDist) * 2.5 - turnDeg * 0.12 - Math.abs(deg) * 0.02;
            score += hasLos ? 10.0 : -12.0;
            if (hasOrb) {
                score += (landOrbDist <= orbSoft) ? 8.0 : -6.0;
            }
            if (terrainModeled && countNearbyStairBlocks(landFeet, 2) == 0 && countNearbySlopeSteps(landFeet, 2) <= 1) {
                score += 8.0;
            }
            score += countOpenRadialDirections(landFeet, 5) * 1.5;
            if (score > bestScore) {
                bestScore = score;
                bestAim = eye.add(dir.scale(warpBlocks));
            }
        }
        return bestAim;
    }

    private double nearestHorizontalLaserDist(Vec3 pos) {
        if (pos == null || liveLaserBeams.isEmpty()) return Double.POSITIVE_INFINITY;
        double bestSq = Double.POSITIVE_INFINITY;
        for (LaserDodgeCalculator.BeamSegment seg : liveLaserBeams) {
            if (seg == null || seg.a() == null || seg.b() == null) continue;
            double dSq = horizontalSegmentDistSq(seg.a().x(), seg.a().z(), seg.b().x(), seg.b().z(), pos.x, pos.z);
            if (dSq < bestSq) bestSq = dSq;
        }
        return Double.isFinite(bestSq) ? Math.sqrt(bestSq) : Double.POSITIVE_INFINITY;
    }

    private boolean isSafeHitshieldTeleportRay(Vec3 aimTarget, double warpBlocks) {
        if (aimTarget == null || player == null || level == null || target == null) return false;
        Vec3 eye = player.getEyePosition();
        Vec3 chestEye = eye.subtract(0, 0.5, 0);
        Vec3 delta = aimTarget.subtract(eye);
        double dist = delta.length();
        if (dist < 4.0) return false;
        Vec3 targetDir = delta.scale(1.0 / dist);
        Vec3 view = player.getViewVector(1.0F);
        double viewLen = view.length();
        if (viewLen < 1e-6) return false;
        view = view.scale(1.0 / viewLen);
        if (view.dot(targetDir) < Math.cos(Math.toRadians(24.0))) return false;
        var clip = level.clip(new ClipContext(
                eye, eye.add(view.scale(warpBlocks + 0.5)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        var chestClip = level.clip(new ClipContext(
                chestEye, chestEye.add(view.scale(warpBlocks + 0.5)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double minHitDist = Double.POSITIVE_INFINITY;
        if (clip != null && clip.getType() != HitResult.Type.MISS) {
            minHitDist = Math.min(minHitDist, clip.getLocation().distanceTo(eye));
        }
        if (chestClip != null && chestClip.getType() != HitResult.Type.MISS) {
            minHitDist = Math.min(minHitDist, chestClip.getLocation().distanceTo(chestEye));
        }
        Vec3 landing;
        if (Double.isFinite(minHitDist)) {
            if (minHitDist < 4.2) return false;
            landing = eye.add(view.scale(Math.max(3.4, minHitDist - 0.9)));
        } else {
            landing = eye.add(view.scale(warpBlocks));
        }
        if (landing.y < VOID_STOP_Y + 2.5 || isTeleportPadHazardAt(landing)) return false;
        boolean terrainModeled = isTerrainModeledUnderPlayer();
        boolean originOnStairs = terrainModeled && isOnOrNearStairs(player.position());
        double floorTop = terrainModeled ? findSolidFloorTopBelow(landing, 4) : player.getY();
        double maxFloorDelta = originOnStairs ? 2.2 : 1.25;
        if (Double.isNaN(floorTop) || Math.abs(floorTop - player.getY()) > maxFloorDelta) return false;
        if (terrainModeled && isOnOrNearStairs(new Vec3(landing.x, floorTop, landing.z))) return false;
        double curBossDist = Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ());
        double landBossDist = Math.hypot(landing.x - target.getX(), landing.z - target.getZ());
        return landBossDist >= curBossDist + 1.5;
    }

    private Vec3 sneakEyePosition() {
        if (player == null) return Vec3.ZERO;
        if (player.isCrouching()) return player.getEyePosition();
        double sneakH = player.getEyeHeight(Pose.CROUCHING);
        if (sneakH <= 0.1 || sneakH >= player.getEyeHeight()) sneakH = 1.27;
        return player.position().add(0, sneakH, 0);
    }

    private Vec3 computeOpenArenaVector(double maxRadius, boolean requireJumpHeadroom) {
        Vec3 origin = player.position();
        if (origin == null || level == null) return Vec3.ZERO;
        boolean needHeadroom = requireJumpHeadroom && !hasClearJumpHeadroom(origin);
        int openCardinals = 0;
        double[][] cardinals = { { 1.5, 0 }, { -1.5, 0 }, { 0, 1.5 }, { 0, -1.5 } };
        for (double[] c : cardinals) {
            Vec3 probe = origin.add(c[0], 0, c[1]);
            if (isOpenOrStairClip(origin, probe, 4)) {
                openCardinals++;
            }
        }
        if (!needHeadroom && openCardinals >= 3 && wallPushTicks < 2) {
            return Vec3.ZERO;
        }
        double bestScore = -1e9;
        Vec3 bestDir = Vec3.ZERO;
        double[] sampleRadii = { 0.95, 1.65, 2.6, Math.max(3.0, maxRadius) };
        double awayX = 0.0;
        double awayZ = 0.0;
        if (requireJumpHeadroom && target != null) {
            double tx = origin.x - target.getX();
            double tz = origin.z - target.getZ();
            double tLen = Math.hypot(tx, tz);
            if (tLen > 0.25) {
                awayX = tx / tLen;
                awayZ = tz / tLen;
            }
        }
        for (int i = 0; i < 8; i++) {
            double ang = i * (Math.PI / 4.0);
            double dx = Math.cos(ang);
            double dz = Math.sin(ang);
            double score = (dx * awayX + dz * awayZ) * 0.5;
            boolean nearBlocked = false;
            for (double r : sampleRadii) {
                Vec3 probe = origin.add(dx * r, 0, dz * r);
                if (!isOpenOrStairClip(origin, probe, 0)) {
                    score -= 3.5;
                    if (r <= 1.7) {
                        nearBlocked = true;
                    }
                    break;
                }
                if (isCliffOrVoid(probe, 4)) {
                    score -= 10.0;
                    break;
                }
                score += 1.0;
                if (requireJumpHeadroom && !hasClearJumpHeadroom(probe)) {
                    score -= 6.0;
                } else if (requireJumpHeadroom) {
                    score += 2.5;
                }
            }
            if (!nearBlocked && score > bestScore && score > 0.5) {
                bestScore = score;
                bestDir = new Vec3(dx, 0, dz);
            }
        }
        return bestDir;
    }

    private boolean isSafeStepDownAhead(boolean forward, boolean retreat, boolean orbit, boolean left) {
        Vec3 direction = movementVector(forward, retreat, orbit, left);
        if (direction.lengthSqr() < 1e-6) return false;
        Vec3 origin = player.position();
        Vec3 pNear = origin.add(direction.scale(0.75));
        Vec3 pMid = origin.add(direction.scale(1.45));
        Vec3 pFar = origin.add(direction.scale(2.25));
        if (!isOpenClip(origin, pNear)) return false;
        boolean dropsAtNear = !hasSolidFloorBelow(pNear.subtract(0, 0.05, 0), 0);
        boolean dropsAtMid = isOpenClip(origin, pMid) && !hasSolidFloorBelow(pMid.subtract(0, 0.05, 0), 0);
        if (!dropsAtNear && !dropsAtMid) return false;
        return hasSolidFloorBelow(pNear.subtract(0, 0.05, 0), 3)
                && hasSolidFloorBelow(pMid.subtract(0, 0.05, 0), 3)
                && hasSolidFloorBelow(pFar.subtract(0, 0.05, 0), 3);
    }

    private Vec3 computeInlandVector(Vec3 origin, double maxRadius) {
        if (origin == null || origin.y < VOID_STOP_Y + 2) return Vec3.ZERO;
        double sumX = 0.0;
        double sumZ = 0.0;
        double[] radii = maxRadius <= 1.8
                ? new double[] { 1.05, 1.45, maxRadius }
                : new double[] { 1.35, 2.25, maxRadius };
        for (int i = 0; i < 8; i++) {
            double ang = i * (Math.PI / 4.0);
            double dx = Math.cos(ang);
            double dz = Math.sin(ang);
            double refY = origin.y;
            for (int rIdx = 0; rIdx < radii.length; rIdx++) {
                Vec3 probeFlat = origin.add(dx * radii[rIdx], 0, dz * radii[rIdx]);
                if (!isOpenOrStairClip(origin, probeFlat, 0)) break;
                Vec3 probeAtRef = new Vec3(probeFlat.x, refY, probeFlat.z);
                double floorTop = findSolidFloorTopBelow(probeAtRef, 6);
                if (Double.isNaN(floorTop)) {
                    double weight = (radii.length - rIdx) * 1.0;
                    sumX -= dx * weight;
                    sumZ -= dz * weight;
                    break;
                }
                refY = Math.min(refY, floorTop);
            }
        }
        Vec3 inland = new Vec3(sumX, 0, sumZ);
        return inland.lengthSqr() > 1e-4 ? inland.normalize() : Vec3.ZERO;
    }

    private boolean isSafeTeleportRay(Vec3 targetPoint) {
        if (targetPoint == null) return false;
        Vec3 eye = player.getEyePosition();
        Vec3 delta = targetPoint.subtract(eye);
        double dist = delta.length();
        if (dist < 4.5) return false;
        Vec3 targetDir = delta.scale(1.0 / dist);
        Vec3 view = player.getViewVector(1.0F);
        double viewLen = view.length();
        if (viewLen < 1e-6) return false;
        view = view.scale(1.0 / viewLen);
        if (view.dot(targetDir) < Math.cos(Math.toRadians(15.0))) return false;
        double maxWarp = 10.5;
        Vec3 rayEnd = eye.add(view.scale(maxWarp));
        var clip = level.clip(new ClipContext(eye, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 landing;
        if (clip != null && clip.getType() != HitResult.Type.MISS) {
            double hitDist = clip.getLocation().distanceTo(eye);
            if (hitDist < 6.5) return false;
            landing = eye.add(view.scale(Math.max(1.0, hitDist - 0.85)));
        } else {
            landing = eye.add(view.scale(9.0));
        }
        double currentDist = player.position().distanceTo(targetPoint);
        double landingDist = landing.distanceTo(targetPoint);
        if (landingDist > currentDist - 2.0 || landingDist > Math.max(4.5, currentDist * 0.70)) return false;
        if (landing.y < 2.0 || isTeleportPadHazardAt(landing)) return false;
        BlockPos feet = BlockPos.containing(landing.x, landing.y - 1.5, landing.z);
        BlockPos head = feet.above();
        if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                || !level.getBlockState(head).getCollisionShape(level, head).isEmpty()) {
            return false;
        }
        return hasSolidFloorBelow(landing, 6);
    }

    private void defensiveStep(Minecraft client) {
        lastPosition = player.position();
        releaseBinding(client.options.keyAttack);
        releaseBinding(client.options.keyUse);
        if (client.isPaused() || client.gui.screen() != null || !isClientRunnableWhenUnfocused(client)) {
            movement.clear(client);
            return;
        }
        if (defensiveLook != null) lookAt(client, point(defensiveLook));
        boolean activeIdle = idle != null && nowMs < idleUntil;
        movement.apply(client, new StochasticInputEngine.Motion(false, false,
                activeIdle && idle == FailsafeController.Idle.STRAFE_LEFT,
                activeIdle && idle == FailsafeController.Idle.STRAFE_RIGHT, false, false),
                activeIdle && idle == FailsafeController.Idle.SNEAK);
    }

    private double nukekubiEyeYCompensation() {
        if (player == null) return 0.0;
        double localEyeH = player.getEyeY() - player.getY();
        if (localEyeH < 0.5 || !Double.isFinite(localEyeH)) return 0.0;
        double serverEyeH = (fdSneaking || player.isShiftKeyDown() || localEyeH < 1.45) ? 1.54 : 1.62;
        return (localEyeH - serverEyeH) - 0.10;
    }

    private Vec3 aimPoint(Entity entity) {
        double width = 0.6;
        double height = 2.9;
        try {
            double w = entity.getBbWidth();
            double h = entity.getBbHeight();
            if (Double.isFinite(w) && w > 0.0) width = w;
            if (Double.isFinite(h) && h > 0.0) height = h;
        } catch (Throwable ignored) {
        }
        var offset = aim.organicOffset(entity.getUUID(), nowMs, width, height);
        double dx = offset.dx();
        double dy = offset.dy();
        double dz = offset.dz();
        if (height >= 2.4) {
            // NebulaClient aims at the mid-to-lower torso of tall Endermen (Fanatic, Extremist, Radical, Voidgloom)
            // rather than pulling the camera upward toward the head.
            dy = Math.clamp(dy * 0.76, height * 0.38, height * 0.52);
            if (farmTarget != null && level != null && player != null && entity.getY() < player.getY() - 0.25) {
                Vec3 basePoint = entity.position().add(dx, dy, dz);
                Vec3 upperPoint = entity.position().add(dx, height * 0.74, dz);
                if (!clearSight(basePoint) && clearSight(upperPoint)) {
                    dy = height * 0.74;
                }
            }
        }
        if (player != null && player.position() != null && entity.position() != null) {
            double horizDist = Math.hypot(entity.getX() - player.getX(), entity.getZ() - player.getZ());
            Vec3 vel = entity.getDeltaMovement();
            if (horizDist <= 1.2) {
                double taper = Math.clamp((horizDist - 0.35) / 0.85, 0.0, 0.35);
                dx *= taper;
                dz *= taper;
            } else if (horizDist <= 3.5 && (vel == null || vel.horizontalDistanceSqr() < 0.008)) {
                // Keep camera tracking calm when fighting a stationary/wall-pinned target at close range.
                dx *= 0.35;
                dz *= 0.35;
            }
            if (height >= 2.4 && horizDist < 3.4 && Math.abs(entity.getY() - player.getY()) <= 1.35) {
                double baseEyeY = player.getEyeY() > player.getY() + 0.5 ? player.getEyeY() : player.getY() + 1.62;
                double effectiveEyeY = fdSneaking ? Math.min(baseEyeY, player.getY() + 1.27) : baseEyeY;
                double maxCloseY = Math.max(entity.getY() + height * 0.36, effectiveEyeY - 0.08);
                double desiredY = Math.min(entity.getY() + dy, maxCloseY);
                dy = Math.clamp(desiredY - entity.getY(), height * 0.35, height * 0.52);
            }
        }
        return entity.position().add(dx, dy, dz);
    }

    private boolean strictViewRayHitsTarget(Entity entity) {
        Vec3 eye = player.getEyePosition();
        Vec3 view = player.getViewVector(1.0F);
        double reach = Math.min(2.95, player.entityInteractionRange());
        Vec3 end = eye.add(view.scale(reach));
        var blockHit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (blockHit != null && blockHit.getType() != HitResult.Type.MISS) {
            end = blockHit.getLocation();
        }
        return entity.getBoundingBox().clip(eye, end).isPresent();
    }
    private static boolean isFiniteVec(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static boolean isFiniteEntity(Entity e) {
        return e != null && isFiniteVec(e.position())
                && Double.isFinite(e.getX()) && Double.isFinite(e.getY()) && Double.isFinite(e.getZ());
    }

    private static Vec3 point(Position position) { return new Vec3(position.x(), position.y(), position.z()); }

    private static Position position(Vec3 point) {
        if (!isFiniteVec(point)) return new Position(0.0, 64.0, 0.0);
        return new Position(point.x, point.y, point.z);
    }

    private boolean hasHotbarRole(HotbarRole role) {
        if (player == null) return false;
        var inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            if (role.matches(inv.getItem(i))) return true;
        }
        return false;
    }

    private static void releaseBinding(KeyMapping mapping) {
        if (mapping == null) return;
        mapping.setDown(false);
        while (mapping.consumeClick()) { /* Drain queued vanilla input. */ }
    }

    private int resolveCommittedStrafe(int preferredDir, boolean modelTerrain, int cliffDepth) {
        if (committedStrafeDir != 0 && tick < committedStrafeUntilTick) {
            boolean dirBlocked = obstacleAhead(false, false, true, committedStrafeDir < 0)
                    || (modelTerrain && cliffAhead(false, false, true, committedStrafeDir < 0, cliffDepth));
            if (!dirBlocked) {
                return committedStrafeDir;
            }
        }
        int dir = preferredDir != 0 ? preferredDir : (inputs.strafingLeft(nowMs) ? -1 : 1);
        boolean dirBlocked = obstacleAhead(false, false, true, dir < 0)
                || (modelTerrain && cliffAhead(false, false, true, dir < 0, cliffDepth));
        boolean oppBlocked = obstacleAhead(false, false, true, dir > 0)
                || (modelTerrain && cliffAhead(false, false, true, dir > 0, cliffDepth));
        if (dirBlocked && !oppBlocked) {
            dir = -dir;
        }
        committedStrafeDir = dir;
        committedStrafeUntilTick = tick + 14 + random.nextInt(9);
        return dir;
    }

    private boolean clearFarmSight(Entity entity) {
        if (entity == null || level == null || player == null) return false;
        if (clearSight(aimPoint(entity))) return true;
        return entity.getY() < player.getY() - 0.25
                && clearSight(entity.position().add(0, entity.getBbHeight() * 0.74, 0));
    }

    private int findSightRecoveryStrafeDirection(Entity boss, boolean modelTerrain, int cliffDepth) {
        if (boss == null || player == null || level == null) return orbReturnOrbitDirection();
        Vec3 heading = player.getViewVector(1.0F).multiply(1, 0, 1);
        if (heading.lengthSqr() < 1e-6) return orbReturnOrbitDirection();
        heading = heading.normalize();
        Vec3 leftVec = new Vec3(heading.z, 0, -heading.x);
        Vec3 eye = player.getEyePosition();
        Vec3 bossAim = aimPoint(boss);
        double leftScore = 0.0;
        double rightScore = 0.0;
        boolean leftOpen = !obstacleAhead(false, false, true, true)
                && (!modelTerrain || !cliffAhead(false, false, true, true, cliffDepth));
        boolean rightOpen = !obstacleAhead(false, false, true, false)
                && (!modelTerrain || !cliffAhead(false, false, true, false, cliffDepth));
        for (double dist : new double[] { 1.0, 2.0, 3.2 }) {
            if (leftOpen) {
                Vec3 probeEye = eye.add(leftVec.scale(dist));
                Vec3 probePos = player.position().add(leftVec.scale(dist));
                if (isOpenClip(player.position(), probePos)
                        && (!modelTerrain || !isCliffOrVoid(probePos, cliffDepth))) {
                    var hit = level.clip(new ClipContext(
                            probeEye, bossAim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                    if (hit == null || hit.getType() == HitResult.Type.MISS) {
                        leftScore += 4.5 - dist;
                    } else {
                        leftScore += 0.25;
                    }
                }
            }
            if (rightOpen) {
                Vec3 probeEye = eye.add(leftVec.scale(-dist));
                Vec3 probePos = player.position().add(leftVec.scale(-dist));
                if (isOpenClip(player.position(), probePos)
                        && (!modelTerrain || !isCliffOrVoid(probePos, cliffDepth))) {
                    var hit = level.clip(new ClipContext(
                            probeEye, bossAim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                    if (hit == null || hit.getType() == HitResult.Type.MISS) {
                        rightScore += 4.5 - dist;
                    } else {
                        rightScore += 0.25;
                    }
                }
            }
        }
        if (leftScore > rightScore + 0.1) return -1;
        if (rightScore > leftScore + 0.1) return 1;
        return orbReturnOrbitDirection();
    }

    private boolean isWalkableGoalBlock(BlockPos feet) {
        if (feet == null || level == null) return false;
        if (LocalGridPathfinder.isTeleportPadColumn(level, feet)
                || isTeleportPadHazardAt(Vec3.atBottomCenterOf(feet))) {
            return false;
        }
        var feetShape = level.getBlockState(feet).getCollisionShape(level, feet);
        if (feetShape != null && !feetShape.isEmpty() && feetShape.max(Direction.Axis.Y) > 0.55) {
            return false;
        }
        var headShape = level.getBlockState(feet.above()).getCollisionShape(level, feet.above());
        return (headShape == null || headShape.isEmpty())
                && (!isTerrainModeledUnderPlayer()
                        || LocalGridPathfinder.hasFloorWithin(level, feet.getX(), feet.getY() - 1, feet.getZ(), 3));
    }

    private boolean allowsCombatOrActiveBoss() {
        if (failsafe.locked()) return false;
        if (failsafe.allowsCombat(nowMs)) return true;
        return farmTarget == null && target instanceof EnderMan && target.isAlive();
    }

    private final class Adapter implements VoidgloomStateMachine.Actions, FailsafeController.Actions {
        private final Minecraft client;
        private Adapter(Minecraft client) { this.client = client; }

        @Override public boolean use(Item item) {
            if (lastUseTick == tick) return false;
            if (item == Item.POWER_ORB) {
                int orbVitCost = resolveVitalityCost(POWER_ORB, 0);
                boolean orbMissing = orbAnchorPos == null || tick >= orbActiveUntilTick;
                double minOrbHp = orbMissing ? 0.35 : 0.60;
                if (healthRatio() < minOrbHp || !hasEnoughMana(0, 0.50)
                        || (orbVitCost > 0 && !hasEnoughVitality(orbVitCost))) {
                    return false;
                }
            }
            if (item == Item.FIRE_VEIL && (healthRatio() < 0.60 || !hasEnoughMana(500, 0.38))) return false;
            if (item == Item.FLORID) {
                int floridCost = resolveVitalityCost(FLORID, 25);
                if (!hasEnoughVitality(floridCost)) return false;
                if (isCrimsonMeleeMode()
                        && healthRatio() >= 0.38
                        && hasHotbarRole(WAND)
                        && ModConfig.getInstance().useWand
                        && hasFreshVitality()
                        && combatClockTick() >= survival.wandReadyAt() - 10L) {
                    int wandCost = resolveVitalityCost(WAND, 25);
                    if (effectiveVitality() < floridCost + wandCost) {
                        return false;
                    }
                }
            }
            if (item == Item.KATANA) {
                if (katanaEverSeenNonGolden && katanaWasGolden) return false;
                if (tick < soulflowEmptyUntilTick) {
                    if (farmTarget == null && target != null && tick - lastSoulcryBlockLogTick >= 40L) {
                        lastSoulcryBlockLogTick = tick;
                        AutoFarmMod.LOGGER.info("autoVoidgloom: Soulcry blocked (soulflowEmptyUntil={} curTick={})",
                                soulflowEmptyUntilTick, tick);
                    }
                    return false;
                }
                int katanaCost = resolveManaCost(KATANA, 180);
                if (lastActionBarManaTick >= 0 && tick - lastActionBarManaTick <= 40
                        && actionBarMaxMana > 0 && usableActionBarMana() < katanaCost) {
                    if (farmTarget == null && target != null && tick - lastSoulcryBlockLogTick >= 40L) {
                        lastSoulcryBlockLogTick = tick;
                        AutoFarmMod.LOGGER.info("autoVoidgloom: Soulcry blocked by mana (mana={}+{}={} < cost={})",
                                actionBarMana, actionBarOverflowMana, usableActionBarMana(), katanaCost);
                    }
                    return false;
                }
            }
            if (item == Item.WAND) {
                int wandCost = resolveVitalityCost(WAND, 25);
                if (!hasEnoughVitality(wandCost)) return false;
                if (!isCrimsonMeleeMode() && hasFreshVitality() && healthRatio() >= 0.85
                        && effectiveVitality() < wandCost + resolveVitalityCost(FLORID, 25)) {
                    return false;
                }
            }
            if (item == Item.RAGNAROCK) {
                if (!ModConfig.getInstance().useRagnarock
                        || !hasEnoughMana(resolveManaCost(RAGNAROCK, 300), 0.0)
                        || healthRatio() < 0.42) {
                    return false;
                }
            }
            if (item == Item.BAD_HEALTH) {
                double badHealthMinHp = hasHotbarRole(FLORID)
                        ? 0.55
                        : (combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE ? 0.56 : 0.62);
                if (!ModConfig.getInstance().useSwordOfBadHealth || isRagnarockChannelingNow()
                        || healthRatio() < badHealthMinHp) {
                    return false;
                }
            }
            if (item == Item.WEIRD_TUBA) {
                if (!ModConfig.getInstance().useWeirdTuba || isRagnarockChannelingNow()
                        || healthRatio() < 0.45
                        || !hasEnoughMana(resolveManaCost(WEIRD_TUBA, 150), 0.0)) {
                    return false;
                }
            }
            if (isRagnarockChannelingNow() && item != Item.RAGNAROCK && item != Item.WITHER_CLOAK
                    && item != Item.TELEPORT && item != Item.FLORID && item != Item.END_STONE) {
                return false;
            }
            if (failsafe.locked() || client.gameMode == null || client.player != player) return false;
            boolean emergency = (item == Item.WITHER_CLOAK || item == Item.WAND || item == Item.FLORID || item == Item.END_STONE);
            if (!emergency && !allowsCombatOrActiveBoss()) return false;
            ModConfig cfg = ModConfig.getInstance();
            if (item == Item.TELEPORT && !cfg.useAote
                    || item == Item.KATANA && !cfg.useSoulcry
                    || item == Item.SUMMON && !cfg.useSummons
                    || item == Item.WAND && !cfg.useWand
                    || item == Item.FLORID && !cfg.useFlorid
                    || item == Item.END_STONE && !cfg.useEndStone
                    || item == Item.WITHER_CLOAK && !cfg.useWitherCloak
                    || item == Item.POWER_ORB && !cfg.usePowerOrb
                    || item == Item.FIRE_VEIL && !cfg.useFireVeil
                    || item == Item.SOUL_WHIP && !cfg.useSoulWhipInLaser) return false;
            movement.key(client, client.options.keyAttack, false);
            if (item == Item.TELEPORT && hasHotbarRole(TELEPORT)) {
                if (elevationEtherwarpRequest) {
                    aotvUnsneakUntilTick = -1;
                    fdSneaking = true;
                    boolean shiftAlreadyHeld = client.options != null && client.options.keyShift != null
                            && client.options.keyShift.isDown();
                    movement.key(client, client.options.keyShift, true);
                    if (!shiftAlreadyHeld) {
                        selectHotbarRole(TELEPORT);
                        elevationShiftPrimedTick = tick;
                        elevationWarpArmUntilTick = tick + 2;
                        return false;
                    }
                } else if (elevationInstantWarpRequest || hitshieldInstantWarpRequest) {
                    aotvUnsneakUntilTick = tick + 2;
                    fdSneaking = false;
                    movement.key(client, client.options.keyShift, false);
                    if (hitshieldInstantWarpRequest) {
                        releaseBinding(client.options.keyShift);
                    }
                } else if (farmTarget == null && target != null) {
                    if (combat.state() != VoidgloomStateMachine.State.GLYPH_EVASION) {
                        return false;
                    }
                    // R5: Yang Glyph uses true shift + right click (Etherwarp), never unsneaking.
                    aotvUnsneakUntilTick = -1;
                    fdSneaking = true;
                    boolean shiftAlreadyHeld = client.options != null && client.options.keyShift != null
                            && client.options.keyShift.isDown();
                    movement.key(client, client.options.keyShift, true);
                    if (!shiftAlreadyHeld) {
                        selectHotbarRole(TELEPORT);
                        glyphShiftPrimedTick = tick;
                        return false;
                    }
                } else {
                    // Release sneak briefly while farming so AOTV performs Instant Transmission.
                    aotvUnsneakUntilTick = tick + 1;
                    fdSneaking = false;
                    movement.key(client, client.options.keyShift, false);
                }
            }
            if (item == Item.SOUL_WHIP) {
                if (farmTarget == null && target != null && !ZealotFarmController.this.clearSight(aimPoint(target))) {
                    return false;
                }
                if (!inputs.rightClick(nowMs, true).press()) {
                    return false;
                }
            }
            boolean usedItem = tryUse(client, switch (item) {
                case KATANA -> KATANA;
                case SUMMON -> SUMMON;
                case TELEPORT -> TELEPORT;
                case WAND -> WAND;
                case FLORID -> FLORID;
                case END_STONE -> END_STONE;
                case WITHER_CLOAK -> CLOAK;
                case POWER_ORB -> POWER_ORB;
                case MAGIC_FIND -> DAEDALUS;
                case TERMINATOR -> TERMINATOR;
                case FIRE_VEIL -> FIRE_VEIL;
                case SOUL_WHIP -> SOUL_WHIP;
                case RAGNAROCK -> RAGNAROCK;
                case BAD_HEALTH -> BAD_HEALTH;
                case WEIRD_TUBA -> WEIRD_TUBA;
            });
            if (usedItem) {
                lastAbilityAttemptItem = item;
                lastAbilityAttemptMs = monotonicMs();
                boolean pauseAfterSkill = (item == Item.POWER_ORB || item == Item.FIRE_VEIL
                        || (item == Item.KATANA && !isCrimsonMeleeMode()));
                if (healthRatio() >= 0.60 && pauseAfterSkill) {
                    nextHumanPostAbilityAttackTick = tick + 1;
                }
            }
            if (usedItem && item == Item.RAGNAROCK) {
                ragnarockCastStartTick = tick;
                ragnarockChannelUntilTick = tick + 76L;
                ragnarockLastHurtTime = player.hurtTime;
                AutoFarmMod.LOGGER.info("autoVoidgloom: Ragnarock cast started (manaCost={}, mana={}+{}={}/{})",
                        resolveManaCost(RAGNAROCK, 300), actionBarMana, actionBarOverflowMana,
                        usableActionBarMana(), actionBarMaxMana);
            }
            if (usedItem && item == Item.KATANA) {
                lastSoulcryCastTick = tick;
                lastKatanaCastMs = monotonicMs();
                if (farmTarget == null) {
                    pendingSoulcryAttemptTick = tick;
                    nextMinibossSoulcry = Math.max(nextMinibossSoulcry, tick + 84L);
                    if (target != null) {
                        AutoFarmMod.LOGGER.info("autoVoidgloom: Soulcry cast attempted (mana={}+{}={}, cost={})",
                                actionBarMana, actionBarOverflowMana, usableActionBarMana(),
                                resolveManaCost(KATANA, 180));
                    }
                }
            } else if (usedItem && item == Item.TELEPORT) {
                lastTeleportTick = tick;
                glyphShiftPrimedTick = -100;
                glyphWarpArmUntilTick = -100;
                if (elevationEtherwarpRequest) {
                    elevationShiftPrimedTick = -100L;
                    elevationWarpArmUntilTick = -100L;
                }
                if (farmTarget == null && combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION) {
                    lastGlyphWarpSentTick = tick;
                    lastGlyphWarpSentOrigin = player.position();
                    nextTeleport = tick + 7;
                } else if (hitshieldInstantWarpRequest) {
                    nextTeleport = tick + 10;
                } else {
                    nextTeleport = tick + ((farmTarget != null && isWardenSlowMode()) ? 7 : 18);
                }
            } else if (usedItem && item == Item.FLORID) {
                recordVitalitySpend(resolveVitalityCost(FLORID, 25));
            } else if (usedItem && item == Item.WAND) {
                recordVitalitySpend(resolveVitalityCost(WAND, 25));
            } else if (usedItem && item == Item.SOUL_WHIP) {
                if (farmTarget == null && target != null) {
                    noteDrainHit();
                }
            } else if (usedItem && item == Item.POWER_ORB) {
                int orbVitCost = resolveVitalityCost(POWER_ORB, 0);
                if (orbVitCost > 0) {
                    recordVitalitySpend(orbVitCost);
                }
                snapshotExistingWorldOrbsAsForeign();
                ownOrbEntityId = null;
                orbAnchorPos = player.position();
                preOrbArenaTarget = null;
                preOrbArenaRelocateStartTick = -1L;
                outOfOrbAuraTicks = 0;
                orbActiveUntilTick = tick + resolvePowerOrbDurationTicks();
                lastOrbPlacedTick = tick;
                worldOrbStandSeen = false;
                orbStandMissingTicks = 0;
                orbDistanceSuppressedUntilTick = -1000L;
            }
            return usedItem;
        }
        @Override public boolean isGlyphBlockStillPresent(Position blockPos) {
            if (level == null || blockPos == null) return false;
            return level.getBlockState(BlockPos.containing(blockPos.x(), blockPos.y(), blockPos.z())).is(Blocks.BEACON);
        }
        @Override public boolean glyphDirectWalkClear(Position destination) {
            if (isFootPathBlocked(point(destination))) return false;
            if ((!liveLaserBeams.isEmpty() || !foreignLaserBeams.isEmpty()) && destination != null) {
                if (target != null) {
                    double destBossDistSq = Math.pow(destination.x() - target.getX(), 2)
                            + Math.pow(destination.z() - target.getZ(), 2);
                    if (destBossDistSq > 4.2 * 4.2) {
                        double segDistSq = horizontalSegmentDistSq(
                                player.getX(), player.getZ(), destination.x(), destination.z(), target.getX(), target.getZ());
                        if (segDistSq < 4.2 * 4.2) {
                            return false;
                        }
                    }
                }
                double horizToDest = Math.hypot(destination.x() - player.getX(), destination.z() - player.getZ());
                if (activeGlyphTicksRemaining >= 20L && horizToDest > 3.2) {
                    if (segmentNearLethalLaserBeam(player.getX(), player.getY(), player.getZ(),
                            destination.x(), destination.z(), liveLaserBeams, 1.25)
                            || segmentNearLethalLaserBeam(player.getX(), player.getY(), player.getZ(),
                                    destination.x(), destination.z(), foreignLaserBeams, 1.25)) {
                        return false;
                    }
                }
            }
            return true;
        }
        @Override public boolean canTeleportToGlyph(Position destination) {
            if (destination == null) return false;
            Vec3 destVec = point(destination);
            if (isTerrainModeledUnderPlayer() && isCliffOrVoid(destVec, 4)) return false;
            if (activeGlyphTicksRemaining < 24L) return true;
            Position bossPos = (farmTarget == null && target != null) ? position(target.position()) : null;
            if (!liveLaserBeams.isEmpty()
                    && !laserCalculator.isPositionLaserSafe(destination, bossPos, 2.5, liveLaserBeams)) {
                return false;
            }
            if (!foreignLaserBeams.isEmpty()
                    && !laserCalculator.isPositionLaserSafe(destination, null, 2.5, foreignLaserBeams)) {
                return false;
            }
            return true;
        }
        @Override public boolean shouldHoldForLaserSafeWarp(Position destination, long ticksRemaining) {
            return farmTarget == null
                    && (!liveLaserBeams.isEmpty() || !foreignLaserBeams.isEmpty())
                    && ModConfig.getInstance().useAote
                    && hasHotbarRole(TELEPORT)
                    && ticksRemaining >= 36L
                    && destination != null
                    && (!isTerrainModeledUnderPlayer() || !isCliffOrVoid(point(destination), 4));
        }
        @Override public boolean shouldBackOutOfLaserHub() {
            return farmTarget == null && target != null && !liveLaserBeams.isEmpty()
                    && Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ()) < 3.8;
        }
        @Override public boolean isGlyphShiftPrimed() {
            return combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION
                    && tick == glyphShiftPrimedTick + 1;
        }
        @Override public Position resolveGlyphWarpTarget(Position destination) {
            if (destination == null || player == null || level == null) return null;
            if (tick < glyphWarpFailSuppressUntilTick && lastFailedGlyphWarpOrigin != null
                    && player.position().distanceToSqr(lastFailedGlyphWarpOrigin) < 2.2 * 2.2) {
                return null;
            }
            Vec3 base = point(destination);
            BlockPos beaconPos = BlockPos.containing(base.x, base.y, base.z);
            boolean realBeaconLoaded = level.getBlockState(beaconPos).is(Blocks.BEACON);
            if (!realBeaconLoaded) {
                Position sight = new Position(destination.x(), destination.y() + 0.4, destination.z());
                return (ZealotFarmController.this.clearSight(point(sight))
                        && ZealotFarmController.this.clearSight(base))
                        ? destination : null;
            }
            Vec3 sneakEye = sneakEyePosition();
            boolean highAirborneJump = !player.onGround()
                    && !Double.isNaN(lastGroundedPlayerY)
                    && player.getY() - lastGroundedPlayerY > 1.0;
            boolean groundedSightClear = true;
            if (highAirborneJump) {
                Vec3 groundEye = new Vec3(player.getX(), lastGroundedPlayerY + 1.27, player.getZ());
                Vec3 beaconCenter = new Vec3(beaconPos.getX() + 0.5, beaconPos.getY() + 0.5, beaconPos.getZ() + 0.5);
                var gHit = level.clip(new ClipContext(
                        groundEye, beaconCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                groundedSightClear = gHit == null || gHit.getType() == HitResult.Type.MISS
                        || (gHit instanceof BlockHitResult gbh && gbh.getBlockPos().equals(beaconPos));
            }
            double bx = beaconPos.getX() + 0.5;
            double by = beaconPos.getY();
            double bz = beaconPos.getZ() + 0.5;
            if (isEtherwarpLandableBlock(beaconPos)) {
                double[] candYs = { by + 0.38, by + 0.68, by + 0.90, by + 0.50 };
                for (double cy : candYs) {
                    Vec3 cand = new Vec3(bx, cy, bz);
                    if (!ZealotFarmController.this.clearSight(cand)) continue;
                    var hit = level.clip(new ClipContext(
                            sneakEye, cand, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                    if (hit == null || hit.getType() == HitResult.Type.MISS
                            || (hit instanceof BlockHitResult bh && bh.getBlockPos().equals(beaconPos))) {
                        if (!groundedSightClear && (tick < nextTeleport || angleErrorTo(cand) > 24.0)) {
                            return null;
                        }
                        return new Position(bx, cy, bz);
                    }
                }
            }
            record BypassOffset(int ox, int oz, int distSq) { }
            List<BypassOffset> offsets = new ArrayList<>(20);
            for (int ox = -2; ox <= 2; ox++) {
                for (int oz = -2; oz <= 2; oz++) {
                    int dSq = ox * ox + oz * oz;
                    if (dSq >= 1 && dSq <= 5) {
                        offsets.add(new BypassOffset(ox, oz, dSq));
                    }
                }
            }
            offsets.sort(Comparator.comparingInt(BypassOffset::distSq));
            Position fallbackBypass = null;
            for (BypassOffset off : offsets) {
                for (int oy : new int[] { 0, -1, 1 }) {
                    BlockPos landFeet = beaconPos.offset(off.ox(), oy, off.oz());
                    BlockPos floorPos = landFeet.below();
                    if (!isEtherwarpLandableBlock(floorPos) || LocalGridPathfinder.isThinPerchBlock(level, floorPos)) {
                        continue;
                    }
                    Vec3 feetCenter = Vec3.atBottomCenterOf(landFeet);
                    if (isTeleportPadHazardAt(feetCenter)
                            || (isTerrainModeledUnderPlayer() && isCliffOrVoid(feetCenter, 4))) {
                        continue;
                    }
                    Vec3 fromLand = new Vec3(landFeet.getX() + 0.5, landFeet.getY() + 0.65, landFeet.getZ() + 0.5);
                    Vec3 toBeacon = new Vec3(bx, by + 0.5, bz);
                    var sideHit = level.clip(new ClipContext(
                            fromLand, toBeacon, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                    if (sideHit != null && sideHit.getType() != HitResult.Type.MISS
                            && (!(sideHit instanceof BlockHitResult sbh) || !sbh.getBlockPos().equals(beaconPos))) {
                        continue;
                    }
                    Vec3 cand = new Vec3(floorPos.getX() + 0.5, floorPos.getY() + 0.92, floorPos.getZ() + 0.5);
                    if (player.position().distanceTo(cand) < 2.8) continue;
                    var hit = level.clip(new ClipContext(
                            sneakEye, cand, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                    if (!(hit instanceof BlockHitResult bh) || hit.getType() == HitResult.Type.MISS
                            || !bh.getBlockPos().equals(floorPos)) {
                        continue;
                    }
                    if (highAirborneJump) {
                        Vec3 groundEye = new Vec3(player.getX(), lastGroundedPlayerY + 1.27, player.getZ());
                        var gCandHit = level.clip(new ClipContext(
                                groundEye, cand, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                        boolean gFloorClear = gCandHit instanceof BlockHitResult gcbh
                                && gCandHit.getType() != HitResult.Type.MISS
                                && gcbh.getBlockPos().equals(floorPos);
                        if (!gFloorClear && (tick < nextTeleport || angleErrorTo(cand) > 24.0)) {
                            continue;
                        }
                    }
                    Position bypassPos = new Position(cand.x, cand.y, cand.z);
                    Position standCheck = new Position(landFeet.getX() + 0.5, landFeet.getY() + 0.5, landFeet.getZ() + 0.5);
                    if (canTeleportToGlyph(standCheck)) {
                        return bypassPos;
                    }
                    if (fallbackBypass == null) {
                        fallbackBypass = bypassPos;
                    }
                }
            }
            return fallbackBypass;
        }
        @Override public void prepareGlyphWarp(Position destination) {
            if (player == null || failsafe.locked() || client.gameMode == null || client.player != player) return;
            ModConfig cfg = ModConfig.getInstance();
            if (!cfg.useAote || !hasHotbarRole(TELEPORT)) return;
            if (lastUseTick != tick) {
                selectHotbarRole(TELEPORT);
            }
            if (!glyphPathLaserJump && combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION) {
                aotvUnsneakUntilTick = -1;
                fdSneaking = true;
                boolean shiftAlreadyHeld = client.options != null && client.options.keyShift != null
                        && client.options.keyShift.isDown();
                movement.key(client, client.options.keyShift, true);
                glyphWarpArmUntilTick = tick + 2;
                if (!shiftAlreadyHeld) {
                    glyphShiftPrimedTick = tick;
                }
            }
        }
        @Override public boolean isGlyphWarpInFlight(long currentTick) {
            if (lastGlyphWarpSentTick < 0 || lastGlyphWarpSentOrigin == null || player == null) {
                return false;
            }
            if (player.position().distanceToSqr(lastGlyphWarpSentOrigin) > 1.8 * 1.8) {
                lastGlyphWarpSentTick = -100;
                lastGlyphWarpSentOrigin = null;
                consecutiveFailedGlyphWarps = 0;
                glyphWarpFailSuppressUntilTick = -100L;
                lastFailedGlyphWarpOrigin = null;
                nextTeleport = Math.min(nextTeleport, currentTick);
                return false;
            }
            if (currentTick < lastGlyphWarpSentTick || currentTick - lastGlyphWarpSentTick >= 4L) {
                Vec3 nowPos = player.position();
                if (lastFailedGlyphWarpOrigin != null && nowPos.distanceToSqr(lastFailedGlyphWarpOrigin) < 2.2 * 2.2) {
                    consecutiveFailedGlyphWarps++;
                } else {
                    consecutiveFailedGlyphWarps = 1;
                }
                lastFailedGlyphWarpOrigin = nowPos;
                if (consecutiveFailedGlyphWarps >= 2) {
                    glyphWarpFailSuppressUntilTick = Math.max(glyphWarpFailSuppressUntilTick, currentTick + 14L);
                }
                lastGlyphWarpSentTick = -100;
                lastGlyphWarpSentOrigin = null;
                return false;
            }
            return true;
        }
        @Override public boolean allowEarlyGlyphRewarp(long currentTick) {
            return combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION
                    && !isGlyphWarpInFlight(currentTick)
                    && currentTick >= nextTeleport;
        }
        @Override public boolean glyphWarpAimReady(Position destination, double angleDeg) {
            if (destination == null || player == null) return false;
            double horiz = Math.hypot(player.getX() - destination.x(), player.getZ() - destination.z());
            Vec3 dest = point(destination);
            BlockPos targetBlock = BlockPos.containing(dest.x, dest.y, dest.z);
            boolean targetSolidLoaded = level != null
                    && !level.getBlockState(targetBlock).getCollisionShape(level, targetBlock).isEmpty();
            if (level != null) {
                Vec3 eye = sneakEyePosition();
                Vec3 view = player.getViewVector(1.0F);
                double len = view.length();
                if (len > 1e-6) {
                    double maxRange = Math.min(56.0, eye.distanceTo(dest) + 3.0);
                    Vec3 rayEnd = eye.add(view.scale(maxRange / len));
                    var hit = level.clip(new ClipContext(
                            eye, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                    if (hit instanceof BlockHitResult blockHit && hit.getType() != HitResult.Type.MISS) {
                        BlockPos hitPos = blockHit.getBlockPos();
                        if (!isEtherwarpLandableBlock(hitPos)) {
                            return false;
                        }
                        if (hitPos.equals(targetBlock)) {
                            return true;
                        }
                        if (hitPos.distSqr(targetBlock) <= 2 && blockHit.getLocation().distanceTo(dest) <= 1.65) {
                            Vec3 landHead = new Vec3(hitPos.getX() + 0.5, hitPos.getY() + 1.5, hitPos.getZ() + 0.5);
                            var postHit = level.clip(new ClipContext(
                                    landHead, dest, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                            if (postHit == null || postHit.getType() == HitResult.Type.MISS
                                    || (postHit instanceof BlockHitResult pbh && pbh.getBlockPos().equals(targetBlock))) {
                                return true;
                            }
                        }
                        if (targetSolidLoaded) {
                            return false;
                        }
                    }
                }
            }
            if (targetSolidLoaded) {
                return false;
            }
            double angleLimit = isTerrainModeledUnderPlayer()
                    ? (horiz > 5.0 ? 3.5 : 7.5)
                    : (horiz > 5.0 ? 6.0 : 10.0);
            return angleDeg <= angleLimit;
        }
        @Override public void pathToGlyph(Position destination, boolean laserJump) {
            glyphPathLaserJump = laserJump;
            try {
                pathTo(destination);
            } finally {
                glyphPathLaserJump = false;
            }
        }
        @Override public long soulcryCooldownTicks() {
            return 81L + random.nextInt(4);
        }
        @Override public boolean isWallTrapped() {
            if (farmTarget != null || target == null || !isTerrainModeledUnderPlayer()) return false;
            return arenaEscapeMode == 2
                    || arenaEscapeMode == 3
                    || obstacleAhead(false, true, false, false)
                    || countOpenRadialDirections(player.position(), 6) <= 3;
        }
        @Override public boolean needsDrainVitality() {
            int floridCost = resolveVitalityCost(FLORID, 25);
            if (tick < vitalityDepletedUntilTick) return true;
            if (hasFreshVitality()) {
                return effectiveVitality() < Math.max(floridCost * 2, (int) Math.round(actionBarMaxVitality * 0.35));
            }
            return false;
        }
        @Override public boolean canAffordFlorid() {
            return hasHotbarRole(FLORID) && ModConfig.getInstance().useFlorid
                    && hasEnoughVitality(resolveVitalityCost(FLORID, 25));
        }
        @Override public boolean canJumpNow() {
            if (player == null || !player.onGround()) return false;
            if (arenaEscapeMode == 1 && hasLowHardCeiling(player.position())) return false;
            return !(combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION && tick <= glyphShiftPrimedTick + 1);
        }
        @Override public boolean useTerminatorForShield() {
            return activeShieldStrategy == ModConfig.HitshieldStrategy.TERMINATOR_AND_SUMMONS
                    || activeShieldStrategy == ModConfig.HitshieldStrategy.TERMINATOR_ONLY;
        }
        @Override public boolean useSummonsForShield() {
            return activeShieldStrategy == ModConfig.HitshieldStrategy.TERMINATOR_AND_SUMMONS
                    || activeShieldStrategy == ModConfig.HitshieldStrategy.SUMMONS_ONLY;
        }
        @Override public boolean standAndJumpRadiation() {
            return ModConfig.getInstance().radiationDodgeMode == ModConfig.RadiationDodgeMode.STAND_AND_JUMP;
        }
        @Override public boolean bossPathBlocked(Position value) {
            if (target != null) {
                double horiz = Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ());
                double verticalAboveBoss = player.getY() - target.getY();
                double verticalBelowBoss = target.getY() - player.getY();
                double dy = Math.abs(verticalAboveBoss);
                boolean sight = ZealotFarmController.this.clearSight(point(value));
                boolean feetSight = ZealotFarmController.this.clearSight(target.position().add(0, 0.45, 0));
                double safeMin = Math.clamp(ModConfig.getInstance().terminatorSafeDistance, 2.2, 9.5);
                if (combat.state() == VoidgloomStateMachine.State.HITSHIELD_BURST
                        && useTerminatorForShield() && horiz <= 11.0 && sight) {
                    boolean needDescendOffLedge = verticalAboveBoss >= 2.0
                            && (!feetSight || horiz < safeMin || countOpenRadialDirections(player.position(), 3) <= 4);
                    if (!needDescendOffLedge) {
                        return false;
                    }
                }
                if (!sight) {
                    bossPathActiveUntilTick = tick + 14;
                    return true;
                }
                boolean stairSlopeClear = isWalkableStairSlopeTo(target.position());
                if (stairSlopeClear && bossStuckTicks < 16) {
                    bossPathActiveUntilTick = -100L;
                    return false;
                }
                if (verticalBelowBoss >= 2.0 && !stairSlopeClear) {
                    bossPathActiveUntilTick = tick + 14;
                    return true;
                }
                if (verticalAboveBoss >= 1.8 && !stairSlopeClear) {
                    boolean safeDropUnderBoss = hasSolidFloorBelow(target.position(), 2) && target.getY() > VOID_STOP_Y + 2;
                    boolean directEdgeClear = horiz <= 3.2 && isDirectDropToTargetClear(target.position());
                    if (safeDropUnderBoss && directEdgeClear && bossStuckTicks < 4) {
                        bossPathActiveUntilTick = -100L;
                        return false;
                    }
                    bossPathActiveUntilTick = Math.max(bossPathActiveUntilTick, tick + 20);
                    return true;
                }
                if (tick < bossPathActiveUntilTick) {
                    if (ZealotFarmController.this.clearSight(aimPoint(target))
                            && (isWideFootPathClear(target.position())
                                    || (horiz <= 3.0 && dy <= 1.25 && !isFootPathBlocked(target.position())))) {
                        bossPathActiveUntilTick = -100L;
                    } else {
                        return true;
                    }
                }
                if (horiz <= 3.8 && dy > 1.4 && isFootPathBlocked(target.position()) && bossStuckTicks >= 2) {
                    bossPathActiveUntilTick = tick + 14;
                    return true;
                }
                if ((horiz <= 3.8 && dy <= 2.2 && isFootPathBlocked(target.position()) && bossStuckTicks >= 5)
                        || (horiz > 4.2 && !isWideFootPathClear(target.position()))) {
                    bossPathActiveUntilTick = tick + 14;
                    return true;
                }
                return bossStuckTicks >= 16;
            }
            return !ZealotFarmController.this.clearSight(point(value)) || bossStuckTicks >= 16;
        }
        @Override public boolean canJumpForTerminatorSpacing() { return false; }
        @Override public boolean terminatorHasExplosiveArrows() { return liveHasExplosiveArrows; }
        @Override public boolean canBackpedalInMelee() {
            ModConfig cfg = ModConfig.getInstance();
            return cfg.meleeBackpedal
                    && !obstacleAhead(false, true, false, false)
                    && (!isTerrainModeledUnderPlayer() || !cliffAhead(false, true, false, false))
                    && withinOrbTetherIfStepBack();
        }
        @Override public boolean useFireVeilDps() {
            return ModConfig.getInstance().useFireVeil && hasHotbarRole(FIRE_VEIL) && hasEnoughMana(500, 0.38);
        }
        @Override public boolean useSoulWhipInLaser() {
            return ModConfig.getInstance().useSoulWhipInLaser && hasHotbarRole(SOUL_WHIP);
        }
        @Override public boolean delegatesClickTiming() {
            KeyMapping attackKey = client.options != null ? client.options.keyAttack : null;
            return attackKey != null && !attackKey.isUnbound();
        }
        @Override public double bossAotvMinDistance() {
            ModConfig cfg = ModConfig.getInstance();
            return cfg.useAote ? Math.max(5.0, cfg.aotvWarpDistance) : Double.POSITIVE_INFINITY;
        }
        @Override public void clearHitshieldAotvRetreat() {
            hitshieldWarpTarget = null;
            hitshieldWarpUntilTick = -100L;
        }
        @Override public boolean stepHitshieldAotvRetreat(double bossDist, double safeMin, boolean wallTrapped, double healthRatio) {
            ModConfig cfg = ModConfig.getInstance();
            if (!cfg.useAote || !hasHotbarRole(TELEPORT) || isRagnarockChannelingNow()
                    || target == null || player == null || level == null) {
                clearHitshieldAotvRetreat();
                return false;
            }
            int tpCost = resolveManaCost(TELEPORT, 50);
            int reserve = (katanaEverSeenNonGolden && katanaWasGolden) ? 80 : resolveManaCost(KATANA, 180);
            if (!hasEnoughMana(tpCost + reserve, 0.0)) {
                clearHitshieldAotvRetreat();
                return false;
            }
            double warpBlocks = resolveAotvWarpDistance();
            if (hitshieldWarpTarget != null) {
                if (tick > hitshieldWarpUntilTick || bossDist >= safeMin + 0.8) {
                    clearHitshieldAotvRetreat();
                    return false;
                }
                double targetBossDist = Math.hypot(hitshieldWarpTarget.x - target.getX(), hitshieldWarpTarget.z - target.getZ());
                if (targetBossDist < bossDist + 0.5) {
                    clearHitshieldAotvRetreat();
                    return false;
                }
                aotvUnsneakUntilTick = tick + 2;
                fdSneaking = false;
                movement.key(client, client.options.keyShift, false);
                selectHotbarRole(TELEPORT);
                double aimErr = lookAt(client, hitshieldWarpTarget);
                boolean jump = lastLaserAtAltitude && tick - lastRadiationJumpTick >= 10 && canJumpNow();
                moveWhileTurningAwayFromBoss(jump);
                if (aimErr <= 22.0 && isSafeHitshieldTeleportRay(hitshieldWarpTarget, warpBlocks)) {
                    hitshieldInstantWarpRequest = true;
                    boolean fired;
                    try {
                        fired = use(Item.TELEPORT);
                    } finally {
                        hitshieldInstantWarpRequest = false;
                    }
                    clearHitshieldAotvRetreat();
                    if (fired) {
                        nextHitshieldWarpTick = tick + (bossDist < 3.0 ? 18L : 24L);
                        return true;
                    }
                    nextHitshieldWarpTick = tick + 10L;
                    return false;
                }
                return true;
            }
            if (tick < nextTeleport || tick < nextHitshieldWarpTick) {
                return false;
            }
            boolean slowMode = isWardenSlowMode();
            boolean urgentClose = slowMode
                    ? (bossDist < Math.min(4.6, safeMin - 0.5)
                            || (bossDist < safeMin - 0.15 && (healthRatio < 0.72 || wallTrapped)))
                    : (bossDist < 3.4 && (healthRatio < 0.55 || wallTrapped));
            if (!urgentClose) {
                return false;
            }
            Vec3 escapeAim = findHitshieldAotvRetreatTarget(safeMin, warpBlocks);
            if (escapeAim == null) {
                nextHitshieldWarpTick = tick + 6L;
                return false;
            }
            hitshieldWarpTarget = escapeAim;
            hitshieldWarpUntilTick = tick + 8L;
            aotvUnsneakUntilTick = tick + 2;
            fdSneaking = false;
            movement.key(client, client.options.keyShift, false);
            selectHotbarRole(TELEPORT);
            double aimErr = lookAt(client, escapeAim);
            moveWhileTurningAwayFromBoss(false);
            if (aimErr <= 22.0 && isSafeHitshieldTeleportRay(escapeAim, warpBlocks)) {
                hitshieldInstantWarpRequest = true;
                boolean fired;
                try {
                    fired = use(Item.TELEPORT);
                } finally {
                    hitshieldInstantWarpRequest = false;
                }
                clearHitshieldAotvRetreat();
                if (fired) {
                    nextHitshieldWarpTick = tick + (bossDist < 3.0 ? 18L : 24L);
                } else {
                    nextHitshieldWarpTick = tick + 10L;
                }
            }
            return true;
        }
        private void moveWhileTurningAwayFromBoss(boolean jump) {
            if (player == null || target == null) {
                move(false, false, false, jump);
                return;
            }
            Vec3 viewXZ = player.getViewVector(1.0F).multiply(1, 0, 1);
            Vec3 awayXZ = player.position().subtract(target.position()).multiply(1, 0, 1);
            if (viewXZ.lengthSqr() > 1e-6 && awayXZ.lengthSqr() > 1e-6) {
                double dotAway = viewXZ.normalize().dot(awayXZ.normalize());
                move(dotAway > 0.45, dotAway < -0.45, Math.abs(dotAway) <= 0.45, jump);
            } else {
                move(false, false, false, jump);
            }
        }
        @Override public void holdTerminator() {
            if (isRagnarockChannelingNow() || orbEquipTick >= 0 || tick <= orbHoldUntilTick || lastUseTick == tick || player == null) return;
            selectHotbarRole(TERMINATOR);
        }
        @Override public boolean crimsonMeleeMode() {
            return isCrimsonMeleeMode();
        }
        @Override public boolean useRagnarockInLaser() {
            return ModConfig.getInstance().useRagnarock
                    && hasHotbarRole(RAGNAROCK)
                    && hasEnoughMana(resolveManaCost(RAGNAROCK, 300), 0.0);
        }
        @Override public boolean useSwordOfBadHealth() {
            return ModConfig.getInstance().useSwordOfBadHealth && hasHotbarRole(BAD_HEALTH)
                    && !isRagnarockChannelingNow();
        }
        @Override public boolean useWeirdTuba() {
            return ModConfig.getInstance().useWeirdTuba && hasHotbarRole(WEIRD_TUBA)
                    && !isRagnarockChannelingNow()
                    && hasEnoughMana(resolveManaCost(WEIRD_TUBA, 150), 0.0);
        }
        @Override public boolean hasForeignLaserNearby() {
            return foreignLaserCloseForRagnarock;
        }
        @Override public long ragnarockChannelRemainingTicks() {
            return isRagnarockChannelingNow() ? Math.max(1L, ragnarockChannelUntilTick - tick) : 0L;
        }
        @Override public boolean isRagnarockChanneling() {
            return isRagnarockChannelingNow();
        }
        @Override public boolean isRagnarockBuffActive() {
            return tick <= ragnarockBuffUntilTick;
        }
        @Override public void holdRagnarock() {
            if (isRagnarockChannelingNow()) {
                selectHotbarRole(RAGNAROCK);
                movement.key(client, client.options.keyAttack, false);
            }
        }
        @Override public void holdKatana() {
            if (isRagnarockChannelingNow() || orbEquipTick >= 0 || tick <= orbHoldUntilTick || lastUseTick == tick || player == null) return;
            selectHotbarRole(KATANA);
        }
        @Override public void cancelRagnarockChannel() {
            ragnarockChannelUntilTick = -100L;
            ragnarockCastStartTick = -100L;
        }
        @Override public boolean recentlyDamaged() {
            return lastPlayerHurtTick >= 0 && tick - lastPlayerHurtTick < 10L;
        }
        @Override public boolean safeToStartRagnarockLaser() {
            if (player == null) return false;
            if (liveLaserBeams.isEmpty()) return true;
            if (lastLaserMinTicksToImpact < 10.0) return false;
            double nearLaser = nearestHorizontalLaserDist(player.position());
            if (nearLaser < 3.0) return false;
            if (!player.onGround() && player.getDeltaMovement().y < -0.02) {
                return false;
            }
            return true;
        }
        @Override public boolean shouldStrafeToBreakLaserPhaseLock() {
            return player != null && !liveLaserBeams.isEmpty() && lastLaserMinTicksToImpact <= 6.5;
        }
        @Override public boolean isHoldingTeleport() {
            return player != null && TELEPORT.matches(player.getMainHandItem());
        }
        @Override public Position bossFeet(Position bossAimPoint) {
            return target != null
                    ? new Position(target.getX(), target.getY() + 0.25, target.getZ())
                    : new Position(bossAimPoint.x(), Math.max(0.0, bossAimPoint.y() - 1.8), bossAimPoint.z());
        }
        @Override public boolean despawnSummons() {
            if (lastUseTick == tick || failsafe.locked() || client.gameMode == null || client.player != player) return false;
            var inv = player.getInventory();
            for (int slot = 0; slot < 9; slot++) {
                if (SUMMON.matches(inv.getItem(slot))) {
                    movement.key(client, client.options.keyShift, true);
                    return tryUse(client, SUMMON);
                }
            }
            return false;
        }
        @Override public double aim(Position value) {
            Vec3 desired = point(value);
            if (farmTarget == null) {
                var currentState = combat.state();
                if (currentState != VoidgloomStateMachine.State.GLYPH_EVASION
                        && currentState != VoidgloomStateMachine.State.NUKEKUBI_GAZE
                        && tick <= bossTeleportReactUntilTick
                        && preTeleportBossAimPoint != null) {
                    desired = preTeleportBossAimPoint;
                } else if (currentState == VoidgloomStateMachine.State.NUKEKUBI_GAZE
                        && combat.selectedHead() != null
                        && (target == null || desired.distanceToSqr(target.position().add(0, 1.35, 0)) > 0.35)) {
                    var headDrift = aim.organicOffset(combat.selectedHead(), nowMs, 0.75, 0.75);
                    double ox = Math.clamp(headDrift.dx() * 0.35, -0.05, 0.05);
                    double oy = Math.clamp((headDrift.dy() / 0.75 - 0.60) * 0.5, -0.04, 0.04) + nukekubiEyeYCompensation();
                    double oz = Math.clamp(headDrift.dz() * 0.35, -0.05, 0.05);
                    desired = desired.add(ox, oy, oz);
                }
            }
            return lookAt(client, desired);
        }
        @Override public boolean clearSight(Position value) { return ZealotFarmController.this.clearSight(point(value)); }
        @Override public void attack(boolean shield) {
            if (isRagnarockChannelingNow()) {
                holdRagnarock();
                return;
            }
            if (!allowsCombatOrActiveBoss() || lastUseTick == tick || lastAttackSwapTick == tick
                    || tick < nextHumanPostAbilityAttackTick
                    || tick <= orbHoldUntilTick
                    || target == null || !target.isAlive() || !inputs.ready(nowMs) || player.isUsingItem()) {
                return;
            }
            KeyMapping attackKey = client.options != null ? client.options.keyAttack : null;
            boolean useNativeClick = attackKey != null && !attackKey.isUnbound();
            boolean inReach = useNativeClick
                    ? (player.distanceToSqr(target) <= 4.5 * 4.5 || player.isWithinEntityInteractionRange(target, 1.5))
                    : player.isWithinEntityInteractionRange(target, 0);
            if (!inReach || !ZealotFarmController.this.clearSight(aimPoint(target))) {
                return;
            }
            // In unbound test fallback, gate strictly on settled EntityHitResult; in live native-click mode,
            // spam naturally once aligned instead of swinging blindly during wide turns or whiffs.
            if (lastAimDeltaDeg > (useNativeClick ? 55.0 : 6.0)) return;
            boolean directTargetRay = client.hitResult instanceof EntityHitResult hit && hit.getEntity() == target;
            if (useNativeClick && !directTargetRay) {
                double maxClickErr = farmTarget != null ? 22.0 : 34.0;
                if (angleErrorTo(aimPoint(target)) > maxClickErr) return;
            }
            if (!useNativeClick) {
                boolean directHit = client.hitResult instanceof EntityHitResult hit && hit.getEntity() == target;
                if (!directHit) return;
                if (!strictViewRayHitsTarget(target)) {
                    var blockCheck = level.clip(new ClipContext(
                            player.getEyePosition(),
                            ((EntityHitResult) client.hitResult).getLocation(),
                            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                    if (blockCheck != null && blockCheck.getType() != HitResult.Type.MISS) return;
                }
            }
            ModConfig cfg = ModConfig.getInstance();
            int resolvedSlot = resolveWeaponSlot(target, farmTarget == null ? cfg.bossWeaponSlot : cfg.farmWeaponSlot);
            var inv = player.getInventory();
            if (resolvedSlot > 0 && inv.getSelectedSlot() != resolvedSlot - 1 && !inv.getItem(resolvedSlot - 1).isEmpty()) {
                // Human 1-tick (50ms) settle between switching hotbar weapon and attacking.
                inv.setSelectedSlot(resolvedSlot - 1);
                lastAttackSwapTick = tick;
                return;
            }
            var click = useNativeClick
                    ? inputs.combatClick(nowMs, true, shield)
                    : inputs.click(nowMs, true, shield);
            if (click.press() || (!useNativeClick && shield)) {
                ZealotFarmController.this.attack(client, target, resolvedSlot);
                if (farmTarget == null && target != null) {
                    noteDrainHit();
                }
                if (farmTarget != null && isFiniteEntity(target)) {
                    lastKilledOrHitFarmPos = target.position();
                    lastKilledOrHitFarmTick = tick;
                }
                // A server-confirmed hurt transition, rather than the attack attempt, triggers W-tapping.
            }
        }
        @Override public void orbitDirection(int direction) { orbitDirection = direction; }
        @Override public void move(boolean forward, boolean retreat, boolean orbit, boolean jump) {
            lastMoveAppliedTick = tick;
            if (target instanceof net.minecraft.world.entity.LivingEntity living) {
                if (Objects.equals(hurtTarget, living.getUUID()) && living.hurtTime > lastHurtTime) inputs.onHit(nowMs);
                hurtTarget = living.getUUID();
                lastHurtTime = living.hurtTime;
            }
            boolean patrolMode = farmTarget == null && target == null;
            boolean inBossFight = farmTarget == null && target instanceof EnderMan;
            boolean inMinibossFight = farmTarget != null
                    && farmTargetKind == FarmTarget.TIER_FOUR_MINIBOSS
                    && target instanceof EnderMan;
            boolean terminatorBurst = combat.state() == VoidgloomStateMachine.State.HITSHIELD_BURST
                    && useTerminatorForShield();
            boolean inLaserPhase = inBossFight
                    && (combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE || !liveLaserBeams.isEmpty());
            boolean dangerEscapeRetreat = inBossFight && (combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE
                    || terminatorBurst);
            boolean meleeState = (inBossFight && !dangerEscapeRetreat) || inMinibossFight;
            boolean modelTerrain = isTerrainModeledUnderPlayer();
            boolean onThinPerch = modelTerrain && isStandingOnThinPerch();
            boolean onElevatedPerch = modelTerrain && !onThinPerch && isStandingOnElevatedPerch();
            boolean bossBelow = inBossFight && target != null && player.getY() - target.getY() >= 1.8;
            boolean inLaserHold = inBossFight && combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE;
            boolean safeDescentToBoss = bossBelow && !inLaserHold
                    && hasSolidFloorBelow(target.position(), 2)
                    && target.getY() > VOID_STOP_Y + 2;
            boolean safeDescentToFarm = farmTarget != null && target != null
                    && player.getY() - target.getY() >= 2.0
                    && hasSolidFloorBelow(target.position(), 2)
                    && target.getY() > VOID_STOP_Y + 2;
            boolean safeDescentToPatrol = farmTarget == null && target == null && patrolGoal != null
                    && player.getY() - patrolGoal.getY() >= 2.0
                    && hasSolidFloorBelow(Vec3.atBottomCenterOf(patrolGoal), 2)
                    && patrolGoal.getY() > VOID_STOP_Y + 2;
            int cliffDepth = inBossFight ? 6 : 3;
            int descentBossDepth = safeDescentToBoss
                    ? Math.clamp((int) Math.ceil(player.getY() - target.getY()) + 3, 6, 16)
                    : cliffDepth;
            int descentFarmDepth = safeDescentToFarm
                    ? Math.clamp((int) Math.ceil(player.getY() - target.getY()) + 4, 6, 22)
                    : (safeDescentToPatrol
                            ? Math.clamp((int) Math.ceil(player.getY() - patrolGoal.getY()) + 4, 6, 22)
                            : cliffDepth);
            if (onThinPerch || onElevatedPerch) {
                cliffDepth = Math.max(cliffDepth, 12);
                descentBossDepth = Math.max(descentBossDepth, 12);
                descentFarmDepth = Math.max(descentFarmDepth, 12);
            }
            boolean standLaserMode = inBossFight
                    && combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE
                    && standAndJumpRadiation();
            boolean phaseLockBreakStrafe = standLaserMode && orbit && !liveLaserBeams.isEmpty()
                    && lastLaserMinTicksToImpact <= 6.5;
            boolean forbidLateralStrafe = terminatorBurst || (standLaserMode && !phaseLockBreakStrafe);
            boolean requestedRetreat = retreat;
            boolean orbPullActive = false;

            if (!inBossFight || !modelTerrain || combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION) {
                arenaEscapeMode = 0;
                arenaEscapeTarget = null;
                arenaEscapeSideDir = 0;
                arenaEscapeUntilTick = -100L;
            } else {
                boolean onStairsNow = isOnOrNearStairs(player.position());
                if (arenaEscapeMode != 0) {
                    boolean finished = tick > arenaEscapeUntilTick;
                    if (!finished && arenaEscapeMode == 1) {
                        finished = !inLaserPhase || (hasWideJumpHeadroom(player.position())
                                && tick > headBonkEscapeUntilTick
                                && (target == null || Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ()) >= 4.8));
                    } else if (!finished && arenaEscapeMode == 2) {
                        double safeMin = Math.clamp(ModConfig.getInstance().terminatorSafeDistance, 2.2, 9.5);
                        double horizT = target == null ? Double.POSITIVE_INFINITY
                                : Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ());
                        finished = !terminatorBurst || target == null
                                || (!onStairsNow && horizT >= safeMin + 0.4 && !obstacleAhead(false, true, false, false));
                    } else if (!finished && arenaEscapeMode == 3) {
                        finished = !(meleeState || inLaserPhase) || safeDescentToBoss || isRagnarockChannelingNow()
                                || (!onStairsNow && countOpenRadialDirections(player.position(), cliffDepth) >= 5 && wallPushTicks == 0);
                    } else if (!finished && arenaEscapeMode == 4) {
                        finished = hasActiveOrb() || preOrbArenaTarget == null
                                || player.position().distanceTo(preOrbArenaTarget) <= 2.0
                                || !isBadArenaSpot(player.position(), cliffDepth)
                                || (preOrbArenaRelocateStartTick >= 0 && tick - preOrbArenaRelocateStartTick >= 50L)
                                || healthRatio() < 0.65;
                    }
                    if (finished) {
                        arenaEscapeMode = 0;
                        arenaEscapeTarget = null;
                        arenaEscapeSideDir = 0;
                        arenaEscapeUntilTick = -100L;
                    }
                }
                int desiredEscape = 0;
                double safeMin = Math.clamp(ModConfig.getInstance().terminatorSafeDistance, 2.2, 9.5);
                double horizBoss = target == null ? Double.POSITIVE_INFINITY
                        : Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ());
                boolean stairEscapeNeeded = onStairsNow && !safeDescentToBoss && !isRagnarockChannelingNow()
                        && (meleeState || terminatorBurst || (inLaserPhase && target != null && horizBoss >= 4.2));
                boolean laserTooCloseTrapped = inLaserPhase && target != null && horizBoss < 4.8
                        && (obstacleAhead(false, true, false, false)
                                || cliffAhead(false, true, false, false, cliffDepth)
                                || countOpenRadialDirections(player.position(), cliffDepth) <= 3
                                || wallPushTicks >= 1);
                boolean headroomNeeded = (inLaserPhase
                        && (!hasClearJumpHeadroom(player.position()) || tick <= headBonkEscapeUntilTick))
                        || laserTooCloseTrapped;
                boolean termWallNeeded = terminatorBurst && target != null && horizBoss < safeMin
                        && (obstacleAhead(false, true, false, false)
                                || cliffAhead(false, true, false, false, cliffDepth)
                                || countOpenRadialDirections(player.position(), cliffDepth) <= 3
                                || wallPushTicks >= 2);
                int openDirsHere = countOpenRadialDirections(player.position(), cliffDepth);
                boolean crampedTerrain = openDirsHere <= 3
                        || (openDirsHere <= 4 && !hasWideJumpHeadroom(player.position()))
                        || wallPushTicks >= 2;
                boolean cornerNeeded = meleeState && !safeDescentToBoss && target != null && horizBoss <= 6.5 && crampedTerrain;
                if (headroomNeeded) {
                    desiredEscape = 1;
                } else if (termWallNeeded || (terminatorBurst && stairEscapeNeeded)) {
                    desiredEscape = 2;
                } else if (!hasActiveOrb() && preOrbArenaTarget != null && !inLaserPhase) {
                    desiredEscape = 4;
                } else if (cornerNeeded || stairEscapeNeeded) {
                    desiredEscape = 3;
                }
                if (desiredEscape != 0 && (arenaEscapeMode != desiredEscape
                        || (arenaEscapeTarget != null && player.position().distanceToSqr(arenaEscapeTarget) < 0.75 * 0.75))) {
                    arenaEscapeMode = desiredEscape;
                    arenaEscapeUntilTick = tick + (desiredEscape == 1 ? 26L : 20L);
                    Vec3 spot = desiredEscape == 4
                            ? preOrbArenaTarget
                            : findOpenArenaEscapeSpot(desiredEscape == 1, desiredEscape == 2, cliffDepth);
                    if (spot == null) {
                        Vec3 openVec = computeOpenArenaVector(4.0, desiredEscape == 1);
                        if (openVec.lengthSqr() > 1e-4) {
                            spot = player.position().add(openVec.scale(3.0));
                        }
                    }
                    if (spot != null && hasActiveOrb() && orbDist3D(spot) > orbHardRadius()) {
                        spot = orbAnchorPos;
                    }
                    arenaEscapeTarget = spot;
                    arenaEscapeSideDir = 0;
                    Vec3 heading = player.getViewVector(1.0F).multiply(1, 0, 1);
                    if (heading.lengthSqr() < 1e-6) heading = new Vec3(0, 0, 1);
                    else heading = heading.normalize();
                    Vec3 leftVec = new Vec3(heading.z, 0, -heading.x);
                    if (spot != null) {
                        Vec3 toSpot = spot.subtract(player.position()).multiply(1, 0, 1);
                        if (toSpot.lengthSqr() > 1e-6) {
                            double leftDot = toSpot.normalize().dot(leftVec);
                            if (Math.abs(leftDot) > 0.22) {
                                arenaEscapeSideDir = leftDot > 0 ? -1 : 1;
                            }
                        }
                    }
                    if (arenaEscapeSideDir == 0 && (desiredEscape == 2 || desiredEscape == 3)) {
                        boolean leftOpen = !obstacleAhead(false, false, true, true)
                                && !cliffAhead(false, false, true, true, cliffDepth);
                        boolean rightOpen = !obstacleAhead(false, false, true, false)
                                && !cliffAhead(false, false, true, false, cliffDepth);
                        if (leftOpen) arenaEscapeSideDir = -1;
                        else if (rightOpen) arenaEscapeSideDir = 1;
                    }
                }
            }
            boolean escapeActive = arenaEscapeMode != 0;
            boolean headroomEscaping = arenaEscapeMode == 1;
            boolean terminatorWallEscape = arenaEscapeMode == 2;
            boolean cliffRepositioning = false;

            if (escapeActive) {
                orbReturning = false;
                Vec3 steerTarget = arenaEscapeTarget;
                if (steerTarget != null && !isOpenClip(player.position(), steerTarget)) {
                    BlockPos escGoal = BlockPos.containing(steerTarget.x, steerTarget.y, steerTarget.z);
                    List<BlockPos> detour = LocalGridPathfinder.findPath(
                            level, player.blockPosition(), escGoal, 1, 220, true);
                    if (detour.size() >= 2) {
                        BlockPos hop = detour.get(1);
                        steerTarget = new Vec3(hop.getX() + 0.5, hop.getY(), hop.getZ() + 0.5);
                    }
                }
                Vec3 heading = player.getViewVector(1.0F).multiply(1, 0, 1);
                if (heading.lengthSqr() < 1e-6) heading = new Vec3(0, 0, 1);
                else heading = heading.normalize();
                Vec3 leftVec = new Vec3(heading.z, 0, -heading.x);
                Vec3 dir = Vec3.ZERO;
                if (steerTarget != null) {
                    Vec3 diff = steerTarget.subtract(player.position()).multiply(1, 0, 1);
                    if (diff.lengthSqr() > 1e-6) {
                        dir = diff.normalize();
                    }
                }
                double fwdDot = dir.lengthSqr() > 1e-6 ? dir.dot(heading) : 0.0;
                double leftDot = dir.lengthSqr() > 1e-6 ? dir.dot(leftVec) : 0.0;
                forward = fwdDot > 0.22 && !obstacleAhead(true, false, false, false)
                        && !cliffAhead(true, false, false, false, cliffDepth);
                retreat = !forward && fwdDot < -0.22 && !obstacleAhead(false, true, false, false)
                        && !cliffAhead(false, true, false, false, cliffDepth);
                int chosenSide = arenaEscapeSideDir;
                if (chosenSide == 0 && (Math.abs(leftDot) > 0.22 || (!forward && !retreat))) {
                    chosenSide = leftDot != 0 ? (leftDot > 0 ? -1 : 1) : -1;
                    arenaEscapeSideDir = chosenSide;
                }
                if (chosenSide != 0 && (Math.abs(leftDot) > 0.22 || (!forward && !retreat))) {
                    boolean wantLeft = chosenSide < 0;
                    if (!obstacleAhead(false, false, true, wantLeft)
                            && !cliffAhead(false, false, true, wantLeft, cliffDepth)) {
                        orbit = true;
                        orbitDirection = chosenSide;
                    } else if (!forward && !retreat) {
                        int altSide = -chosenSide;
                        boolean altLeft = altSide < 0;
                        if (!obstacleAhead(false, false, true, altLeft)
                                && !cliffAhead(false, false, true, altLeft, cliffDepth)) {
                            arenaEscapeSideDir = altSide;
                            orbit = true;
                            orbitDirection = altSide;
                        } else {
                            orbit = false;
                            orbitDirection = 0;
                        }
                    } else {
                        orbit = false;
                        orbitDirection = 0;
                    }
                } else {
                    orbit = false;
                    orbitDirection = 0;
                }
                if (headroomEscaping && hasLowHardCeiling(player.position()) && (forward || retreat || orbit)) {
                    jump = false;
                } else if (terminatorWallEscape && !forward && !retreat && !orbit) {
                    boolean leftOpen = !obstacleAhead(false, false, true, true)
                            && !cliffAhead(false, false, true, true, cliffDepth);
                    boolean rightOpen = !obstacleAhead(false, false, true, false)
                            && !cliffAhead(false, false, true, false, cliffDepth);
                    if (leftOpen || rightOpen) {
                        orbit = true;
                        orbitDirection = leftOpen ? -1 : 1;
                        arenaEscapeSideDir = orbitDirection;
                    }
                }
            }
            boolean orbOuterEscapeClamp = false;
            if (!escapeActive) {
                if (inBossFight && combat.state() != VoidgloomStateMachine.State.GLYPH_EVASION
                        && orbAnchorPos != null && tick < orbActiveUntilTick && !dangerEscapeRetreat) {
                    double maxR = orbSoftRadius();
                    double hardR = orbHardRadius();
                    double playerOrbDist = orbDist3D(player.position());
                    double bossOrbDist = target != null ? orbDist3D(target.position()) : 0.0;
                    boolean suppressLaserOrbPull = standLaserMode && !liveLaserBeams.isEmpty()
                            && (!player.onGround() || lastLaserMinTicksToImpact <= 12.0)
                            && playerOrbDist <= hardR;
                    if (suppressLaserOrbPull) {
                        orbReturning = false;
                    } else {
                    double bossHorizHere = target == null ? 0.0
                            : Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ());
                    boolean bossDeepDropRelocate = target != null && player.getY() - target.getY() >= 4.0
                            && bossOrbDist > hardR + 0.5 && bossDeepBelowOutsideOrbTicks >= 50;
                    boolean bossAllowAdvanceInsideHardCap = target != null && !bossDeepDropRelocate
                            && bossHorizHere > 4.2
                            && (bossOrbDist > maxR + 1.5 || healthRatio() < 0.45)
                            && playerOrbDist <= hardR - 0.4;
                    boolean descendFree = target != null && safeDescentToBoss && playerOrbDist <= hardR
                            && (bossOrbDist <= hardR + 1.0 || bossDeepDropRelocate);
                    boolean bossOutOfReachOutsideOrb = bossDeepDropRelocate || bossAllowAdvanceInsideHardCap
                            || descendFree;
                    if (bossOutOfReachOutsideOrb) {
                        orbReturning = false;
                        if (forward && !bossDeepDropRelocate) {
                            Vec3 fwdStepVec = movementVector(true, false, false, false);
                            if (fwdStepVec.lengthSqr() > 1e-6) {
                                double nextFwdDist = orbDist3D(player.position().add(fwdStepVec.scale(1.2)));
                                if (nextFwdDist > hardR - 0.4 && nextFwdDist > playerOrbDist) {
                                    forward = false;
                                }
                            }
                        }
                    } else {
                        if (forward && !withinOrbTetherIfStepForward()) {
                            forward = false;
                        }
                        if (playerOrbDist > maxR - 1.2 || (target != null && bossOrbDist > maxR + 2.0 && playerOrbDist > maxR * 0.72)) {
                            orbReturning = true;
                        } else if (playerOrbDist <= maxR * 0.58 || (playerOrbDist <= maxR - 2.2 && (target == null || bossOrbDist <= maxR))) {
                            orbReturning = false;
                        }
                        if (tick <= postGlyphOrbReturnUntilTick) {
                            if (playerOrbDist <= maxR - 1.0) {
                                postGlyphOrbReturnUntilTick = -100L;
                            } else {
                                orbReturning = true;
                            }
                        }
                        if (orbReturning || playerOrbDist > maxR - 1.2) {
                            orbPullActive = true;
                            Vec3 pullGoal = orbAnchorPos;
                            if (modelTerrain && !isOpenClip(player.position(), orbAnchorPos)) {
                                List<BlockPos> pullPath = LocalGridPathfinder.findPath(
                                        level, player.blockPosition(),
                                        BlockPos.containing(orbAnchorPos.x, orbAnchorPos.y, orbAnchorPos.z),
                                        1, 220, true);
                                if (pullPath.size() >= 2) {
                                    BlockPos pullHop = pullPath.get(1);
                                    pullGoal = new Vec3(pullHop.getX() + 0.5, pullHop.getY(), pullHop.getZ() + 0.5);
                                }
                            }
                            Vec3 toOrb = new Vec3(pullGoal.x - player.getX(), 0, pullGoal.z - player.getZ());
                            Vec3 heading = player.getViewVector(1.0F).multiply(1, 0, 1);
                            double bossHoriz = target == null ? Double.POSITIVE_INFINITY
                                    : Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ());
                            if (toOrb.lengthSqr() > 1e-6 && heading.lengthSqr() > 1e-6) {
                                Vec3 toOrbDir = toOrb.normalize();
                                heading = heading.normalize();
                                double dot = toOrbDir.dot(heading);
                                if (dot < -0.15 && !obstacleAhead(false, true, false, false)
                                        && (!modelTerrain || !cliffAhead(false, true, false, false, cliffDepth))) {
                                    forward = false;
                                    retreat = true;
                                } else if (dot > 0.20 && playerOrbDist > 1.5 && bossHoriz > 2.45
                                        && !obstacleAhead(true, false, false, false)
                                        && (!modelTerrain || !cliffAhead(true, false, false, false, cliffDepth))) {
                                    forward = true;
                                    retreat = false;
                                } else {
                                    forward = false;
                                    retreat = false;
                                }
                                if (!forbidLateralStrafe && ((!forward && !retreat) || requestedRetreat || bossHoriz <= 2.45)) {
                                    orbit = true;
                                    orbitDirection = resolveCommittedStrafe(orbReturnOrbitDirection(), modelTerrain, cliffDepth);
                                }
                            } else {
                                forward = false;
                                retreat = false;
                                if (!forbidLateralStrafe) {
                                    orbit = true;
                                    orbitDirection = resolveCommittedStrafe(orbReturnOrbitDirection(), modelTerrain, cliffDepth);
                                }
                            }
                        }
                    }
                    }
                } else {
                    orbReturning = false;
                }
                if (inBossFight && dangerEscapeRetreat && hasActiveOrb()) {
                    double maxR = orbSoftRadius();
                    double outerCap = Math.min(15.5, maxR + 2.5);
                    double playerOrbDist = orbDist3D(player.position());
                    if (playerOrbDist > outerCap) {
                        Vec3 moveVec = movementVector(forward, retreat, false, false);
                        if (moveVec.lengthSqr() > 1e-6) {
                            Vec3 nextPos = player.position().add(moveVec.scale(1.2));
                            double nextOrbDist = orbDist3D(nextPos);
                            if (nextOrbDist > playerOrbDist) {
                                forward = false;
                                retreat = false;
                                orbOuterEscapeClamp = true;
                                if (!standLaserMode) {
                                    orbit = true;
                                    orbitDirection = resolveCommittedStrafe(orbReturnOrbitDirection(), modelTerrain, cliffDepth);
                                }
                            }
                        }
                        if (orbit) {
                            Vec3 outVec = movementVector(false, false, true, orbitDirection < 0);
                            if (outVec.lengthSqr() > 1e-6
                                    && orbDist3D(player.position().add(outVec.scale(1.2))) > playerOrbDist + 0.12) {
                                int inward = resolveCommittedStrafe(orbReturnOrbitDirection(), modelTerrain, cliffDepth);
                                Vec3 inVec = movementVector(false, false, true, inward < 0);
                                if (!standLaserMode && inVec.lengthSqr() > 1e-6
                                        && orbDist3D(player.position().add(inVec.scale(1.2))) <= playerOrbDist + 0.12) {
                                    orbitDirection = inward;
                                } else {
                                    orbit = false;
                                    orbitDirection = 0;
                                }
                            }
                        }
                        if (playerOrbDist > orbHardRadius() && !standLaserMode) {
                            Vec3 toOrbHard = new Vec3(orbAnchorPos.x - player.getX(), 0, orbAnchorPos.z - player.getZ());
                            Vec3 headHard = player.getViewVector(1.0F).multiply(1, 0, 1);
                            if (toOrbHard.lengthSqr() > 1e-6 && headHard.lengthSqr() > 1e-6) {
                                double dotHard = toOrbHard.normalize().dot(headHard.normalize());
                                double bossHorizHard = target == null ? Double.POSITIVE_INFINITY
                                        : Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ());
                                double safeMinHard = Math.clamp(ModConfig.getInstance().terminatorSafeDistance, 2.2, 9.5);
                                if (dotHard < -0.15 && !obstacleAhead(false, true, false, false)
                                        && (!modelTerrain || !cliffAhead(false, true, false, false, cliffDepth))) {
                                    forward = false;
                                    retreat = true;
                                } else if (dotHard > 0.20 && bossHorizHard > safeMinHard
                                        && !obstacleAhead(true, false, false, false)
                                        && (!modelTerrain || !cliffAhead(true, false, false, false, cliffDepth))) {
                                    forward = true;
                                    retreat = false;
                                }
                            }
                        }
                    }
                }
                if (modelTerrain && !patrolMode && !onThinPerch && !onElevatedPerch && !safeDescentToFarm && !safeDescentToPatrol && !safeDescentToBoss
                        && combat.state() != VoidgloomStateMachine.State.GLYPH_EVASION) {
                    double inlandRadius = inBossFight ? 2.8 : 2.2;
                    boolean followingRoute = !route.isEmpty() && routeIndex < route.size();
                    boolean descendingRoute = followingRoute && (bossBelow || !inBossFight);
                    boolean checkInland = !descendingRoute && (!standLaserMode || !hasSolidFloorBelow(player.position(), 2));
                    Vec3 playerInland = checkInland ? computeInlandVector(player.position(), inlandRadius) : Vec3.ZERO;
                    Vec3 bossInland = (checkInland && playerInland.lengthSqr() > 1e-4 && target != null && player.distanceToSqr(target) <= 8.5 * 8.5)
                            ? computeInlandVector(target.position(), 2.4)
                            : Vec3.ZERO;
                    Vec3 combinedInland = playerInland.add(bossInland.scale(0.85));
                    if (combinedInland.lengthSqr() > 1e-4) {
                        cliffRepositioning = true;
                        Vec3 inland = combinedInland.normalize();
                        Vec3 heading = player.getViewVector(1).multiply(1, 0, 1);
                        if (heading.lengthSqr() >= 1e-6) {
                            heading = heading.normalize();
                            Vec3 leftVec = new Vec3(heading.z, 0, -heading.x);
                            double fwdDot = inland.dot(heading);
                            double leftDot = inland.dot(leftVec);
                            if (fwdDot < -0.20) {
                                forward = false;
                                if (!obstacleAhead(false, true, false, false) && !cliffAhead(false, true, false, false, cliffDepth)) {
                                    retreat = true;
                                }
                            } else if (fwdDot > 0.20) {
                                retreat = false;
                                double hTargetDist = target == null ? Double.POSITIVE_INFINITY
                                        : Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ());
                                double minAdvanceFloor = terminatorBurst
                                        ? Math.clamp(ModConfig.getInstance().terminatorSafeDistance, 2.2, 9.5)
                                        : 1.85;
                                if (hTargetDist > minAdvanceFloor
                                        && !obstacleAhead(true, false, false, false)
                                        && !cliffAhead(true, false, false, false, cliffDepth)) {
                                    forward = true;
                                }
                            }
                            if (!forbidLateralStrafe && Math.abs(leftDot) > 0.22) {
                                boolean inlandLeft = leftDot > 0;
                                if (!obstacleAhead(false, false, true, inlandLeft)
                                        && !cliffAhead(false, false, true, inlandLeft, cliffDepth)) {
                                    orbit = true;
                                    orbitDirection = resolveCommittedStrafe(inlandLeft ? -1 : 1, modelTerrain, cliffDepth);
                                }
                            }
                        }
                    }
                }
            }
            if (inBossFight && combat.state() != VoidgloomStateMachine.State.GLYPH_EVASION && hasActiveOrb()
                    && !(target != null && player.getY() - target.getY() >= 4.0
                            && bossDeepBelowOutsideOrbTicks >= 50)) {
                double hardR = orbHardRadius();
                double curOrbDist = orbDist3D(player.position());
                Vec3 stepVec = movementVector(forward, retreat, orbit, orbitDirection < 0);
                if (stepVec.lengthSqr() > 1e-6) {
                    double nextOrbDist = orbDist3D(player.position().add(stepVec.scale(1.2)));
                    if (nextOrbDist > hardR && nextOrbDist > curOrbDist + 0.12) {
                        Vec3 frVec = movementVector(forward, retreat, false, false);
                        if (frVec.lengthSqr() > 1e-6
                                && orbDist3D(player.position().add(frVec.scale(1.2))) > curOrbDist) {
                            forward = false;
                            retreat = false;
                        }
                        if (orbit) {
                            Vec3 outVec = movementVector(false, false, true, orbitDirection < 0);
                            if (outVec.lengthSqr() > 1e-6
                                    && orbDist3D(player.position().add(outVec.scale(1.2))) > Math.max(hardR, curOrbDist) + 0.12) {
                                int inwardDir = resolveCommittedStrafe(orbReturnOrbitDirection(), modelTerrain, cliffDepth);
                                Vec3 inVec = movementVector(false, false, true, inwardDir < 0);
                                if (!forbidLateralStrafe && inVec.lengthSqr() > 1e-6
                                        && orbDist3D(player.position().add(inVec.scale(1.2)))
                                                <= Math.max(hardR, curOrbDist) + 0.12) {
                                    orbitDirection = inwardDir;
                                } else {
                                    orbit = false;
                                    orbitDirection = 0;
                                }
                            }
                        } else if (!forward && !retreat && !forbidLateralStrafe) {
                            int inwardDir = resolveCommittedStrafe(orbReturnOrbitDirection(), modelTerrain, cliffDepth);
                            Vec3 inVec = movementVector(false, false, true, inwardDir < 0);
                            if (inVec.lengthSqr() > 1e-6
                                    && orbDist3D(player.position().add(inVec.scale(1.2))) <= Math.max(hardR, curOrbDist) + 0.12) {
                                orbit = true;
                                orbitDirection = inwardDir;
                            }
                        }
                    }
                }
            }
            int forwardCliffDepth = cliffDepth;
            Vec3 lowerDescentGoal = null;
            int lowerDescentAllowance = cliffDepth;
            if (safeDescentToBoss && target != null) {
                lowerDescentGoal = target.position();
                lowerDescentAllowance = descentBossDepth;
            } else if (safeDescentToFarm && target != null) {
                lowerDescentGoal = target.position();
                lowerDescentAllowance = descentFarmDepth;
            } else if (safeDescentToPatrol && patrolGoal != null) {
                lowerDescentGoal = Vec3.atBottomCenterOf(patrolGoal);
                lowerDescentAllowance = descentFarmDepth;
            }
            if (lowerDescentGoal != null) {
                boolean onRouteNow = !route.isEmpty() && routeIndex < route.size();
                boolean movingTowardGoal = false;
                Vec3 fwdVec = movementVector(true, false, false, false);
                Vec3 toGoalHoriz = new Vec3(lowerDescentGoal.x - player.getX(), 0, lowerDescentGoal.z - player.getZ());
                if (fwdVec.lengthSqr() > 1e-6 && toGoalHoriz.lengthSqr() > 1e-6) {
                    movingTowardGoal = fwdVec.dot(toGoalHoriz.normalize()) > 0.15;
                }
                if (onRouteNow || movingTowardGoal) {
                    forwardCliffDepth = lowerDescentAllowance;
                }
            }
            if (patrolMode && !route.isEmpty() && routeIndex < route.size()) {
                forwardCliffDepth = Math.max(forwardCliffDepth, 4);
            }
            if (modelTerrain && forward) {
                if (combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION) {
                    Vec3 fwdVec = movementVector(true, false, false, false);
                    if (fwdVec.lengthSqr() > 1e-6) {
                        int glyphCliffDepth = onThinPerch ? 12 : 6;
                        for (double probeDist : new double[] { 1.15, 2.05 }) {
                            Vec3 stepProbe = player.position().add(fwdVec.scale(probeDist));
                            if (!isOpenClip(player.position(), stepProbe)) break;
                            if (isCliffOrVoid(stepProbe, glyphCliffDepth)) {
                                forward = false;
                                break;
                            }
                        }
                    }
                } else if (cliffAhead(true, false, false, false, forwardCliffDepth)) {
                    forward = false;
                }
            }
            boolean nearOrbEdge = orbAnchorPos != null && tick < orbActiveUntilTick && !withinOrbTetherIfStepBack();
            boolean wantsMeleeSpace = retreat || (nearOrbEdge && inBossFight && meleeState
                    && ModConfig.getInstance().meleeBackpedal && !forward && target != null
                    && Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ())
                            < (isCrimsonMeleeMode()
                                    ? 2.65
                                    : Math.max(2.05, Math.clamp(ModConfig.getInstance().bossCombatDistance, 2.2, 3.5) - 0.45)));
            boolean wallBehind = !escapeActive && retreat && obstacleAhead(false, true, false, false);
            boolean cliffBehind = !escapeActive && modelTerrain && retreat && cliffAhead(false, true, false, false, cliffDepth);
            boolean leavingOrb = !escapeActive && wantsMeleeSpace && meleeState && !withinOrbTetherIfStepBack()
                    && !cliffRepositioning && !orbPullActive;
            boolean laserWallOrbit = false;
            if (wallBehind || cliffBehind || leavingOrb) {
                if (forbidLateralStrafe) {
                    if ((terminatorBurst || (inLaserPhase && target != null
                            && Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ()) < 4.8))
                            && (wallBehind || cliffBehind)) {
                        retreat = false;
                        orbit = true;
                        orbitDirection = resolveCommittedStrafe(orbReturnOrbitDirection(), modelTerrain, cliffDepth);
                        laserWallOrbit = true;
                    } else {
                        retreat = false;
                        orbit = false;
                        orbitDirection = 0;
                    }
                } else if (meleeState) {
                    retreat = false;
                    if (leavingOrb || (target != null && Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ()) < 1.35)) {
                        orbit = true;
                        orbitDirection = resolveCommittedStrafe(orbReturnOrbitDirection(), modelTerrain, cliffDepth);
                    }
                } else if (combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE) {
                    retreat = false;
                    orbit = true;
                    orbitDirection = resolveCommittedStrafe(orbReturnOrbitDirection(), modelTerrain, cliffDepth);
                } else if (cliffBehind) {
                    retreat = false;
                }
            }
            boolean allowAmbientDpsStrafe = inBossFight
                    && combat.state() == VoidgloomStateMachine.State.DPS_ENGAGE
                    && fdSneaking
                    && !forbidLateralStrafe;
            boolean laserSightBlocked = inLaserPhase && target != null
                    && (useSoulWhipInLaser() || terminatorBurst)
                    && !ZealotFarmController.this.clearSight(aimPoint(target));
            if (!escapeActive && laserSightBlocked) {
                orbit = true;
                orbitDirection = resolveCommittedStrafe(
                        findSightRecoveryStrafeDirection(target, modelTerrain, cliffDepth), modelTerrain, cliffDepth);
                laserWallOrbit = true;
            }
            boolean followingBossRoute = inBossFight && !route.isEmpty() && routeIndex < route.size();
            if (forbidLateralStrafe && !escapeActive && !onThinPerch && !onElevatedPerch && !orbOuterEscapeClamp && !laserWallOrbit && !followingBossRoute) {
                orbit = false;
                orbitDirection = 0;
            }
            boolean tacticAllowsLateral = escapeActive || onThinPerch || onElevatedPerch || orbPullActive || orbOuterEscapeClamp
                    || laserWallOrbit || cliffRepositioning || followingBossRoute || phaseLockBreakStrafe
                    || wallBehind || cliffBehind || leavingOrb || allowAmbientDpsStrafe
                    || (inBossFight && combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE && !standAndJumpRadiation());
            if (inBossFight && !tacticAllowsLateral) {
                orbit = false;
                orbitDirection = 0;
            }
            boolean bossNoRandomJump = (inBossFight
                    && (combat.state() == VoidgloomStateMachine.State.DPS_ENGAGE
                            || combat.state() == VoidgloomStateMachine.State.NUKEKUBI_GAZE
                            || combat.state() == VoidgloomStateMachine.State.HITSHIELD_BURST))
                    || (inMinibossFight && target != null && ZealotFarmController.this.clearSight(aimPoint(target))
                            && player.position().distanceTo(target.position()) <= 4.2);
            boolean radiationStandStill = inBossFight
                    && combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE
                    && ModConfig.getInstance().radiationDodgeMode == ModConfig.RadiationDodgeMode.STAND_AND_JUMP
                    && !headroomEscaping
                    && !cliffRepositioning
                    && !laserWallOrbit
                    && !phaseLockBreakStrafe;
            if (!orbit && tick >= committedStrafeUntilTick) {
                committedStrafeDir = 0;
            }
            boolean left = orbitDirection == 0 ? inputs.strafingLeft(nowMs) : orbitDirection < 0;
            int lateralCliffDepth = (safeDescentToBoss && followingBossRoute) ? descentBossDepth : cliffDepth;
            boolean orbitLeftHazard = orbit && (obstacleAhead(false, false, true, left)
                    || (modelTerrain && cliffAhead(false, false, true, left, lateralCliffDepth)));
            if (orbitLeftHazard && !escapeActive) {
                boolean orbitRightHazard = obstacleAhead(false, false, true, !left)
                        || (modelTerrain && cliffAhead(false, false, true, !left, lateralCliffDepth));
                if (!orbitRightHazard) {
                    orbitDirection = resolveCommittedStrafe(left ? 1 : -1, modelTerrain, lateralCliffDepth);
                    left = orbitDirection < 0;
                } else {
                    orbit = false;
                    orbitDirection = 0;
                }
            }
            boolean canStepClimb = !radiationStandStill || forward || retreat || orbit;
            boolean stepJump = canStepClimb && isClimbableStepAhead(forward, retreat, orbit, left);
            if ((forward || retreat || orbit) && player.horizontalCollision && !stepJump && (!radiationStandStill || forward || retreat || orbit)) {
                wallPushTicks++;
            } else if (!player.horizontalCollision) {
                wallPushTicks = 0;
            }
            if (wallPushTicks >= 4 && (!radiationStandStill || forward || retreat || orbit)) {
                nextRoute = 0;
                if (!forbidLateralStrafe && !orbit && !patrolMode) {
                    boolean leftOpen = !obstacleAhead(false, false, true, true)
                            && (!modelTerrain || !cliffAhead(false, false, true, true, lateralCliffDepth));
                    boolean rightOpen = !obstacleAhead(false, false, true, false)
                            && (!modelTerrain || !cliffAhead(false, false, true, false, lateralCliffDepth));
                    if (leftOpen || rightOpen) {
                        orbit = true;
                        orbitDirection = resolveCommittedStrafe(leftOpen ? -1 : 1, modelTerrain, lateralCliffDepth);
                    }
                }
            }
            if (patrolMode && !onThinPerch && !onElevatedPerch) {
                orbit = false;
                orbitDirection = 0;
                retreat = false;
            }
            if ((forbidLateralStrafe && !escapeActive && !onThinPerch && !onElevatedPerch && !orbOuterEscapeClamp && !laserWallOrbit && !followingBossRoute)
                    || (inBossFight && !escapeActive && !onThinPerch && !onElevatedPerch && !orbPullActive && !orbOuterEscapeClamp
                            && !laserWallOrbit && !cliffRepositioning && !followingBossRoute && !phaseLockBreakStrafe
                            && !wallBehind && !cliffBehind && !leavingOrb && !allowAmbientDpsStrafe
                            && wallPushTicks < 4
                            && !(combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE && !standAndJumpRadiation()))) {
                orbit = false;
                orbitDirection = 0;
            }
            if ((onThinPerch || onElevatedPerch) && !forward && !retreat && (!orbit || orbitDirection == 0)) {
                Vec3 preferred = target != null
                        ? target.position()
                        : (routeIndex < route.size() ? Vec3.atBottomCenterOf(route.get(routeIndex)) : null);
                Vec3 exitDir = findThinPerchExitDirection(preferred);
                if (exitDir.lengthSqr() > 1e-6) {
                    Vec3 heading = player.getViewVector(1.0F).multiply(1, 0, 1);
                    if (heading.lengthSqr() < 1e-6) heading = new Vec3(0, 0, 1);
                    else heading = heading.normalize();
                    Vec3 leftVec = new Vec3(heading.z, 0, -heading.x);
                    double fwdDot = exitDir.dot(heading);
                    double leftDot = exitDir.dot(leftVec);
                    if (fwdDot > 0.25) {
                        forward = true;
                    } else if (fwdDot < -0.25) {
                        retreat = true;
                    }
                    if (Math.abs(leftDot) > 0.25 || (!forward && !retreat)) {
                        orbit = true;
                        orbitDirection = leftDot >= 0 ? -1 : 1;
                    } else {
                        orbit = false;
                        orbitDirection = 0;
                    }
                }
            }
            boolean elevatedAboveTarget = player.onGround() && target != null
                    && player.getY() >= target.getY() + 1.15
                    && (!modelTerrain || !cliffRepositioning);
            boolean stepDownLedge = modelTerrain && player.onGround()
                    && (forward || retreat || orbit)
                    && isSafeStepDownAhead(forward, retreat, orbit, left);
            boolean releaseShiftForTerrain = escapeActive || onThinPerch || onElevatedPerch
                    || safeDescentToFarm || safeDescentToPatrol
                    || (safeDescentToBoss && (!terminatorBurst || forward
                            || (!route.isEmpty() && routeIndex < route.size())
                            || !ZealotFarmController.this.clearSight(target.position().add(0, 0.45, 0))))
                    || (stepDownLedge && (!meleeState || forward || elevatedAboveTarget))
                    || stepJump || wallPushTicks >= 2
                    || (elevatedAboveTarget && (stepDownLedge || forward || bossStuckTicks >= 2));
            boolean desiredJump = !bossNoRandomJump && jump;
            boolean forcedOrbit = escapeActive || onThinPerch || onElevatedPerch || cliffRepositioning || headroomEscaping || orbPullActive
                    || orbOuterEscapeClamp || laserWallOrbit || followingBossRoute || phaseLockBreakStrafe
                    || wallBehind || cliffBehind || leavingOrb || terminatorWallEscape || wallPushTicks >= 4;
            boolean useShiftedCadence = fdSneaking && (meleeState || terminatorBurst)
                    && combat.state() != VoidgloomStateMachine.State.NUKEKUBI_GAZE
                    && !cliffRepositioning && !releaseShiftForTerrain
                    && !leavingOrb && !wallBehind && !cliffBehind && !terminatorWallEscape && wallPushTicks < 2;
            var motion = useShiftedCadence
                    ? inputs.shiftedMovement(nowMs, forward, retreat, orbit && (orbitDirection == 0 || !forcedOrbit), stepJump, player.onGround(), desiredJump)
                    : inputs.movement(nowMs, forward, retreat, orbit, stepJump, player.onGround(), desiredJump);
            if (inBossFight && meleeState && retreat && !forward && target != null
                    && Math.hypot(player.getX() - target.getX(), player.getZ() - target.getZ()) < 1.95) {
                motion = new StochasticInputEngine.Motion(false, true,
                        motion.left(), motion.right(), motion.jump(), false);
            }
            if (orbitDirection != 0 && orbit && (!useShiftedCadence || forcedOrbit || motion.left() || motion.right())) {
                motion = new StochasticInputEngine.Motion(motion.forward(), motion.backward(),
                        orbitDirection < 0, orbitDirection > 0, motion.jump(), motion.sprint());
            }
            if ((forbidLateralStrafe && !escapeActive && !onThinPerch && !onElevatedPerch && !orbOuterEscapeClamp && !laserWallOrbit && !followingBossRoute
                    && (motion.left() || motion.right()))
                    || (!orbit && (motion.left() || motion.right()))) {
                motion = new StochasticInputEngine.Motion(motion.forward(), motion.backward(),
                        false, false, motion.jump(), motion.sprint());
            }
            boolean glyphShiftLocked = combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION
                    && (tick <= glyphShiftPrimedTick + 1
                            || (tick <= glyphWarpArmUntilTick && !motion.jump() && !glyphPathLaserJump)
                            || lastTeleportTick == tick);
            boolean elevationShiftLocked = tick <= elevationShiftPrimedTick + 1 || tick <= elevationWarpArmUntilTick;
            boolean shiftWarpLocked = glyphShiftLocked || elevationShiftLocked;
            if (glyphShiftLocked && motion.jump() && liveLaserBeams.isEmpty()) {
                motion = new StochasticInputEngine.Motion(motion.forward(), motion.backward(),
                        motion.left(), motion.right(), false, motion.sprint());
            }
            boolean sneakForTick = shiftWarpLocked || fdSneaking;
            if (!shiftWarpLocked && releaseShiftForTerrain) {
                terrainUnsneakTick = tick + (stepJump || wallPushTicks >= 2 ? 6 : 12);
                sneakForTick = false;
                fdSneaking = false;
            }
            if (!shiftWarpLocked && (radiationStandStill || inLaserPhase) && player.onGround() && motion.jump()) {
                // Temporarily release sneak on laser jump tick so full jump height clears beam
                lastRadiationJumpTick = tick;
                sneakForTick = false;
                fdSneaking = false;
            }
            if (sneakForTick != lastAppliedSneak) {
                lastAppliedSneak = sneakForTick;
                lastShiftChangeTick = tick;
            }
            movement.apply(client, motion, sneakForTick);
            orbitDirection = 0;
        }
        @Override public void pathTo(Position value) {
            boolean glyphPathing = combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION;
            boolean bossBelow = farmTarget == null && !glyphPathing && target != null
                    && player.getY() - target.getY() >= 1.8;
            boolean bossAbove = farmTarget == null && !glyphPathing && target != null
                    && target.getY() - player.getY() >= 1.8;
            boolean bossVertical = bossBelow || bossAbove;
            if (farmTarget == null && !glyphPathing
                    && hasActiveOrb()
                    && !(bossVertical && bossDeepBelowOutsideOrbTicks >= 50)) {
                double maxR = (target != null && orbDist3D(target.position()) <= orbSoftRadius() + 1.0)
                        ? Math.max(4.0, orbSoftRadius() - 0.5)
                        : Math.max(4.0, orbHardRadius() - 0.5);
                double dx = value.x() - orbAnchorPos.x;
                double dz = value.z() - orbAnchorPos.z;
                double dyOrb = value.y() - orbAnchorPos.y;
                double hAllow = Math.sqrt(Math.max(maxR * maxR - dyOrb * dyOrb, 1.0));
                double dist = Math.hypot(dx, dz);
                if (dist > hAllow && dist > 1e-6) {
                    double scale = hAllow / dist;
                    Position clamped = new Position(orbAnchorPos.x + dx * scale, value.y(), orbAnchorPos.z + dz * scale);
                    BlockPos clampedPos = BlockPos.containing(clamped.x(), clamped.y(), clamped.z());
                    if (isWalkableGoalBlock(clampedPos)) {
                        value = clamped;
                    } else {
                        BlockPos bestWalkable = null;
                        double bestGoalSq = Double.POSITIVE_INFINITY;
                        for (int ox = -2; ox <= 2; ox++) {
                            for (int oz = -2; oz <= 2; oz++) {
                                for (int oy = -1; oy <= 1; oy++) {
                                    BlockPos cand = clampedPos.offset(ox, oy, oz);
                                    if (!isWalkableGoalBlock(cand)) continue;
                                    double cdx = (cand.getX() + 0.5) - value.x();
                                    double cdz = (cand.getZ() + 0.5) - value.z();
                                    double cSq = cdx * cdx + cdz * cdz + oy * oy;
                                    if (cSq < bestGoalSq) {
                                        bestGoalSq = cSq;
                                        bestWalkable = cand;
                                    }
                                }
                            }
                        }
                        if (bestWalkable != null) {
                            value = new Position(bestWalkable.getX() + 0.5, bestWalkable.getY(), bestWalkable.getZ() + 0.5);
                        }
                    }
                }
            }
            BlockPos goal = BlockPos.containing(value.x(), value.y(), value.z());
            if (glyphPathing) {
                double distGoal = player.position().distanceTo(point(value));
                if (distGoal > 1.6) {
                    if (lastGlyphProgressPos == null
                            || player.position().subtract(lastGlyphProgressPos).horizontalDistanceSqr() >= 0.45 * 0.45) {
                        lastGlyphProgressPos = player.position();
                        glyphStuckTicks = 0;
                    } else if (++glyphStuckTicks >= 10) {
                        nextRoute = 0;
                        glyphJumpSuppressUntilTick = tick + 16L;
                        glyphStuckTicks = 0;
                    }
                } else {
                    lastGlyphProgressPos = player.position();
                    glyphStuckTicks = 0;
                }
            }
            if (bossStuckTicks >= 18) {
                nextRoute = 0;
                bossStuckTicks = 0;
                if (bossVertical) {
                    bossPathActiveUntilTick = Math.max(bossPathActiveUntilTick, tick + 20);
                }
            }
            if (routeGoal == null || goal.distSqr(routeGoal) > 4 || tick >= nextRoute || route.isEmpty()) {
                routeGoal = goal;
                nextRoute = tick + (glyphPathing ? 8 : 16);
                boolean hasAnyBeams = !liveLaserBeams.isEmpty() || !foreignLaserBeams.isEmpty();
                BlockPos avoidBoss = (glyphPathing && hasAnyBeams && target != null && activeGlyphTicksRemaining >= 24L)
                        ? target.blockPosition()
                        : null;
                int pathBudget = glyphPathing ? 750 : (bossVertical ? 2400 : 600);
                List<BlockPos> plainPositions = LocalGridPathfinder.findPath(
                        level, player.blockPosition(), goal, 1, pathBudget, false,
                        avoidBoss, avoidBoss != null ? 3.6 : 0.0, avoidBoss != null ? 8.0 : 0.0,
                        List.of());
                List<BlockPos> plannedPositions = plainPositions;
                Vec3 destVec = point(value);
                if (glyphPathing && hasAnyBeams
                        && activeGlyphTicksRemaining > 45L
                        && player.position().distanceTo(destVec) > 8.5) {
                    List<LaserDodgeCalculator.BeamSegment> activeAvoidBeams;
                    if (liveLaserBeams.isEmpty()) {
                        activeAvoidBeams = foreignLaserBeams;
                    } else if (foreignLaserBeams.isEmpty()) {
                        activeAvoidBeams = liveLaserBeams;
                    } else {
                        activeAvoidBeams = new ArrayList<>(liveLaserBeams.size() + foreignLaserBeams.size());
                        activeAvoidBeams.addAll(liveLaserBeams);
                        activeAvoidBeams.addAll(foreignLaserBeams);
                    }
                    List<BlockPos> beamPositions = LocalGridPathfinder.findPath(
                            level, player.blockPosition(), goal, 1, pathBudget, false,
                            avoidBoss, avoidBoss != null ? 3.6 : 0.0, avoidBoss != null ? 8.0 : 0.0,
                            activeAvoidBeams);
                    if (beamPositions.size() >= 2 && (plainPositions.size() < 2 || beamPositions.size() <= plainPositions.size() + 4)) {
                        BlockPos probeWp = beamPositions.get(Math.min(beamPositions.size() - 1, 2));
                        double vx = (probeWp.getX() + 0.5) - player.getX();
                        double vz = (probeWp.getZ() + 0.5) - player.getZ();
                        double gx = destVec.x - player.getX();
                        double gz = destVec.z - player.getZ();
                        double vLen = Math.hypot(vx, vz);
                        double gLen = Math.hypot(gx, gz);
                        if (vLen < 1e-4 || gLen < 1e-4 || ((vx * gx + vz * gz) / (vLen * gLen)) >= -0.15) {
                            plannedPositions = beamPositions;
                        }
                    }
                }
                boolean baritoneCooldownActive = !glyphPathing
                        && target != null
                        && tick < nextBaritoneFallbackTick
                        && Objects.equals(goal, lastFailedBaritoneGoal);
                if (plannedPositions.size() < 2 && player.onGround() && !baritoneCooldownActive
                        && FabricLoader.getInstance().isModLoaded("baritone")) {
                    var planned = BaritonePreview.preview(client, goal, glyphPathing);
                    if (planned == null) {
                        planned = BaritonePreview.previewToward(client, goal, glyphPathing ? 2 : 1);
                    }
                    if (planned != null && !planned.positions().isEmpty()) {
                        plannedPositions = planned.positions();
                        if (!glyphPathing) {
                            lastFailedBaritoneGoal = null;
                        }
                    } else if (!glyphPathing && target != null) {
                        lastFailedBaritoneGoal = goal;
                        nextBaritoneFallbackTick = tick + 20L;
                    }
                }
                if (plannedPositions.size() < 2) {
                    int fallbackRadius = glyphPathing ? 2 : 1;
                    int fallbackBudget = glyphPathing ? 750 : pathBudget;
                    plannedPositions = LocalGridPathfinder.findPath(
                            level, player.blockPosition(), goal, fallbackRadius, fallbackBudget, true,
                            avoidBoss, avoidBoss != null ? 3.6 : 0.0, avoidBoss != null ? 8.0 : 0.0,
                            List.of());
                    if (plannedPositions.size() < 2 && level != null) {
                        BlockPos snappedGoal = LocalGridPathfinder.nearestStandableGoal(level, goal, 3);
                        if (!snappedGoal.equals(goal)) {
                            plannedPositions = LocalGridPathfinder.findPath(
                                    level, player.blockPosition(), snappedGoal, fallbackRadius, fallbackBudget, true,
                                    avoidBoss, avoidBoss != null ? 3.6 : 0.0, avoidBoss != null ? 8.0 : 0.0,
                                    List.of());
                        }
                    }
                }
                if (plannedPositions.isEmpty()) {
                    plannedPositions = clippedOpenBreadcrumbs(player.blockPosition(), goal);
                }
                route = plannedPositions;
                routeIndex = Math.min(1, route.size());
            }
            advanceRouteIndex();
            boolean bossDownwardWarpNeeded = bossBelow && (isStandingOnThinPerch()
                    || isStandingOnElevatedPerch()
                    || bossStuckTicks >= 5
                    || route.size() < 2
                    || route.size() >= 9);
            if ((bossAbove || bossDownwardWarpNeeded) && target != null
                    && tryElevationAotvWarp(target.position(), true, 16, 3)) {
                return;
            }
            if (routeIndex >= route.size()) {
                nextRoute = 0;
                if (glyphPathing) {
                    double angle = lookAt(client, point(value));
                    move(angle < 65, false, false, glyphPathLaserJump);
                } else if (farmTarget == null && target != null && !ZealotFarmController.this.clearSight(aimPoint(target))) {
                    boolean modelT = isTerrainModeledUnderPlayer();
                    int recDepth = bossBelow
                            ? Math.clamp((int) Math.ceil(player.getY() - target.getY()) + 3, 6, 16)
                            : 6;
                    orbitDirection = resolveCommittedStrafe(
                            findSightRecoveryStrafeDirection(target, modelT, recDepth), modelT, recDepth);
                    lookAt(client, aimPoint(target));
                    move(false, false, true, false);
                    return;
                }
                return;
            }
            if (farmTarget == null) {
                terrainUnsneakTick = tick + 10;
                fdSneaking = false;
            }
            ModConfig cfg = ModConfig.getInstance();
            if (glyphPathing && tryGlyphRouteEtherwarp(cfg)) {
                return;
            }
            Vec3 lookTarget = (!glyphPathing && !bossVertical && target != null
                    && ZealotFarmController.this.clearSight(aimPoint(target))
                    && isWideFootPathClear(target.position())
                    && player.distanceToSqr(target) <= 20.25)
                    ? aimPoint(target)
                    : routeLookTarget(point(value));
            double angle = lookAt(client, lookTarget);
            double warpMin = Math.max(5.0, cfg.aotvWarpDistance);
            boolean wardenFastRouteWarp = farmTarget != null && isWardenSlowMode() && hasEnoughMana(120, 0.20);
            double routeWarpMin = wardenFastRouteWarp ? Math.min(warpMin, 4.8) : warpMin;
            int minRouteHop = wardenFastRouteWarp ? 2 : 3;
            int hopAdvance = wardenFastRouteWarp ? 4 : 5;
            if (farmTarget != null && cfg.useAote && routeIndex + minRouteHop < route.size()
                    && tick >= nextTeleport && hasHotbarRole(TELEPORT)) {
                BlockPos hopWp = route.get(Math.min(route.size() - 1, routeIndex + hopAdvance));
                Vec3 hopTarget = new Vec3(hopWp.getX() + 0.5, hopWp.getY() + 1.2, hopWp.getZ() + 0.5);
                if (player.position().distanceTo(hopTarget) >= routeWarpMin
                        && ZealotFarmController.this.clearSight(hopTarget)) {
                    double hopAngle = lookAt(client, hopTarget);
                    if (hopAngle < (wardenFastRouteWarp ? 20.0 : 14.0) && isSafeTeleportRay(hopTarget) && use(Item.TELEPORT)) {
                        nextTeleport = tick + (wardenFastRouteWarp ? 8 : 20);
                        route = List.of();
                        routeGoal = null;
                        return;
                    }
                }
            }
            boolean left = orbitDirection == 0 ? inputs.strafingLeft(nowMs) : orbitDirection < 0;
            boolean stepJumpAllowed = !glyphPathing || tick >= glyphJumpSuppressUntilTick;
            boolean jump = (stepJumpAllowed && ((player.horizontalCollision
                    && route.get(routeIndex).getY() - player.getY() > 0.75)
                    || isClimbableStepAhead(true, false, false, left)))
                    || (glyphPathing && glyphPathLaserJump);
            int strafeCliffDepth = bossBelow && target != null
                    ? Math.clamp((int) Math.ceil(player.getY() - target.getY()) + 3, 6, 16)
                    : 4;
            steerAlongActiveRoute(angle, jump, glyphPathing ? 65.0 : 45.0, strafeCliffDepth);
        }

        private boolean tryGlyphRouteEtherwarp(ModConfig cfg) {
            if (!cfg.useAote || glyphPathLaserJump || tick < nextTeleport || !hasHotbarRole(TELEPORT)
                    || isGlyphWarpInFlight(tick) || routeIndex + 2 >= route.size()) {
                return false;
            }
            if (tick < glyphWarpFailSuppressUntilTick && lastFailedGlyphWarpOrigin != null
                    && player.position().distanceToSqr(lastFailedGlyphWarpOrigin) < 2.2 * 2.2) {
                return false;
            }
            Vec3 sneakEye = sneakEyePosition();
            boolean terrainModeled = isTerrainModeledUnderPlayer();
            for (int idx = route.size() - 1; idx >= routeIndex + 2; idx--) {
                BlockPos hopWp = route.get(idx);
                if (LocalGridPathfinder.isTeleportPadColumn(level, hopWp)) continue;
                BlockPos floorPos = hopWp.below();
                if (!isEtherwarpLandableBlock(floorPos) || LocalGridPathfinder.isThinPerchBlock(level, floorPos)) {
                    continue;
                }
                Vec3 hopTarget = new Vec3(floorPos.getX() + 0.5, floorPos.getY() + 0.92, floorPos.getZ() + 0.5);
                double dist = player.position().distanceTo(hopTarget);
                if (dist < 3.2 || dist > 54.0) continue;
                Position hopCenter = new Position(hopWp.getX() + 0.5, hopWp.getY() + 0.5, hopWp.getZ() + 0.5);
                if (!canTeleportToGlyph(hopCenter)
                        || isTeleportPadHazardAt(new Vec3(hopWp.getX() + 0.5, hopWp.getY(), hopWp.getZ() + 0.5))) {
                    continue;
                }
                var hit = level.clip(new ClipContext(
                        sneakEye, hopTarget, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                boolean clearToFloor = false;
                if (hit instanceof BlockHitResult bh && hit.getType() != HitResult.Type.MISS) {
                    BlockPos hp = bh.getBlockPos();
                    if (hp.equals(floorPos)
                            || (hp.getY() == floorPos.getY() && hp.distSqr(floorPos) <= 1 && isEtherwarpLandableBlock(hp))
                            || (level.getBlockState(hopWp).is(Blocks.BEACON) && hp.equals(hopWp))) {
                        clearToFloor = true;
                    }
                }
                if (!clearToFloor) continue;
                double hopAngle = lookAt(client, hopTarget);
                boolean viewRayOnTargetFloor = !terrainModeled && hopAngle <= 4.5;
                if (!viewRayOnTargetFloor && level != null) {
                    Vec3 view = player.getViewVector(1.0F);
                    double len = view.length();
                    if (len > 1e-6) {
                        double maxRange = Math.min(56.0, sneakEye.distanceTo(hopTarget) + 3.0);
                        Vec3 rayEnd = sneakEye.add(view.scale(maxRange / len));
                        var viewHit = level.clip(new ClipContext(
                                sneakEye, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                        if (viewHit instanceof BlockHitResult vbh && viewHit.getType() != HitResult.Type.MISS) {
                            BlockPos vbp = vbh.getBlockPos();
                            if (isEtherwarpLandableBlock(vbp)) {
                                if (vbp.distSqr(floorPos) <= 2) {
                                    viewRayOnTargetFloor = true;
                                } else {
                                    for (int k = routeIndex + 2; k < route.size(); k++) {
                                        if (vbp.distSqr(route.get(k).below()) <= 1) {
                                            viewRayOnTargetFloor = true;
                                            break;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (viewRayOnTargetFloor || (!terrainModeled && hopAngle <= 2.4)) {
                    if (use(Item.TELEPORT)) {
                        route = List.of();
                        routeGoal = null;
                        return true;
                    }
                    if (glyphShiftPrimedTick == tick) {
                        glyphWarpArmUntilTick = tick + 2;
                        move(false, false, false, false);
                        return true;
                    }
                    move(false, false, false, false);
                    return true;
                }
                if (hopAngle <= 18.0) {
                    prepareGlyphWarp(hopCenter);
                } else {
                    terrainUnsneakTick = tick + 2;
                    fdSneaking = false;
                }
                move(hopAngle < 55, false, false, false);
                return true;
            }
            return false;
        }

        private void prepareElevationEtherwarp() {
            if (player == null || failsafe.locked() || client.gameMode == null || client.player != player) return;
            if (lastUseTick != tick) {
                selectHotbarRole(TELEPORT);
            }
            aotvUnsneakUntilTick = -1;
            fdSneaking = true;
            boolean shiftAlreadyHeld = client.options != null && client.options.keyShift != null
                    && client.options.keyShift.isDown();
            movement.key(client, client.options.keyShift, true);
            elevationWarpArmUntilTick = tick + 2;
            if (!shiftAlreadyHeld) {
                elevationShiftPrimedTick = tick;
            }
        }

        private boolean tryElevationAotvWarp(Vec3 dest, boolean bossMode, int warpCooldown, int maxWarps) {
            ModConfig cfg = ModConfig.getInstance();
            if (!cfg.useAote || !hasHotbarRole(TELEPORT) || tick < nextTeleport || dest == null) {
                return false;
            }
            boolean upward = dest.y - player.getY() >= 1.8;
            boolean downward = player.getY() - dest.y >= 3.0;
            if (!upward && !downward) return false;
            if (!bossMode && farmTarget != null && farmWarpsForTarget >= maxWarps) return false;
            if (bossMode && (combat.state() == VoidgloomStateMachine.State.GLYPH_EVASION
                    || combat.state() == VoidgloomStateMachine.State.RADIATION_DEFENSE
                    || !liveLaserBeams.isEmpty())) {
                return false;
            }
            if (isElevationEtherwarpInFlight()) {
                move(false, false, false, false);
                return true;
            }
            boolean sameScanSpot = tick < nextElevationWarpScanTick
                    && lastElevationWarpScanPlayerPos != null
                    && lastElevationWarpScanDest != null
                    && player.position().distanceToSqr(lastElevationWarpScanPlayerPos) < 1.5 * 1.5
                    && dest.distanceToSqr(lastElevationWarpScanDest) < 2.0 * 2.0
                    && tick > elevationWarpArmUntilTick
                    && tick != elevationShiftPrimedTick
                    && tick != elevationShiftPrimedTick + 1;
            if (sameScanSpot) {
                return false;
            }
            ElevationWarpTarget ew = upward
                    ? findElevationEtherwarpTarget(dest, bossMode)
                    : findDownwardEtherwarpTarget(dest, bossMode);
            if (ew != null) {
                double ewAngle = lookAt(client, ew.aimPoint());
                Vec3 sneakEye = sneakEyePosition();
                boolean terrainModeled = isTerrainModeledUnderPlayer();
                boolean viewRayOnTargetFloor = !terrainModeled && ewAngle <= 4.0;
                if (!viewRayOnTargetFloor && level != null) {
                    Vec3 view = player.getViewVector(1.0F);
                    double len = view.length();
                    if (len > 1e-6) {
                        double maxRange = Math.min(56.0, sneakEye.distanceTo(ew.aimPoint()) + 3.0);
                        Vec3 rayEnd = sneakEye.add(view.scale(maxRange / len));
                        var viewHit = level.clip(new ClipContext(
                                sneakEye, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                        if (viewHit instanceof BlockHitResult vbh && viewHit.getType() != HitResult.Type.MISS) {
                            BlockPos vbp = vbh.getBlockPos();
                            if (vbp.equals(ew.floorBlock())
                                    || (vbp.distSqr(ew.floorBlock()) <= 2 && isEtherwarpLandableBlock(vbp))) {
                                viewRayOnTargetFloor = true;
                            }
                        }
                    }
                }
                if (viewRayOnTargetFloor || ewAngle <= 3.5) {
                    elevationEtherwarpRequest = true;
                    boolean fired;
                    try {
                        fired = use(Item.TELEPORT);
                    } finally {
                        elevationEtherwarpRequest = false;
                    }
                    if (fired) {
                        lastElevationWarpSentTick = tick;
                        lastElevationWarpSentOrigin = player.position();
                        nextTeleport = tick + warpCooldown;
                        route = List.of();
                        routeGoal = null;
                        if (!bossMode && farmTarget != null) {
                            farmWarpsForTarget++;
                            farmDistBeforeWarp = player.position().distanceTo(dest);
                            lastFarmWarpTick = tick;
                        }
                        return true;
                    }
                    if (elevationShiftPrimedTick == tick) {
                        elevationWarpArmUntilTick = tick + 2;
                        move(false, false, false, false);
                        return true;
                    }
                }
                if (ewAngle <= 18.0) {
                    prepareElevationEtherwarp();
                }
                move(false, false, false, false);
                return true;
            }
            if (upward) {
                Vec3 itTarget = findUpwardInstantTransmissionTarget(dest, bossMode);
                if (itTarget != null) {
                    double itAngle = lookAt(client, itTarget);
                    if (itAngle < 14.0 && isSafeUpwardTeleportRay(itTarget, dest, bossMode, true)) {
                        elevationInstantWarpRequest = true;
                        boolean fired;
                        try {
                            fired = use(Item.TELEPORT);
                        } finally {
                            elevationInstantWarpRequest = false;
                        }
                        if (fired) {
                            nextTeleport = tick + warpCooldown;
                            route = List.of();
                            routeGoal = null;
                            if (!bossMode && farmTarget != null) {
                                farmWarpsForTarget++;
                                farmDistBeforeWarp = player.position().distanceTo(dest);
                                lastFarmWarpTick = tick;
                            }
                            return true;
                        }
                    }
                    move(false, false, false, false);
                    return true;
                }
            }
            nextElevationWarpScanTick = tick + 6L;
            lastElevationWarpScanPlayerPos = player.position();
            lastElevationWarpScanDest = dest;
            return false;
        }

        private boolean canAttemptRouteTeleport(Vec3 targetPoint) {
            if (targetPoint == null || player == null || level == null) return false;
            Vec3 eye = player.getEyePosition();
            Vec3 delta = targetPoint.subtract(eye);
            double dist = delta.length();
            if (dist < 4.5) return false;
            Vec3 dir = delta.scale(1.0 / dist);
            double maxWarp = 10.5;
            Vec3 rayEnd = eye.add(dir.scale(maxWarp));
            var clip = level.clip(new ClipContext(eye, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            Vec3 landing;
            if (clip != null && clip.getType() != HitResult.Type.MISS) {
                double hitDist = clip.getLocation().distanceTo(eye);
                if (hitDist < 6.5) return false;
                landing = eye.add(dir.scale(Math.max(1.0, hitDist - 0.85)));
            } else {
                landing = eye.add(dir.scale(9.0));
            }
            if (landing.y < 2.0 || isTeleportPadHazardAt(landing)) return false;
            BlockPos feet = BlockPos.containing(landing.x, landing.y - 1.5, landing.z);
            BlockPos head = feet.above();
            if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                    || !level.getBlockState(head).getCollisionShape(level, head).isEmpty()) {
                return false;
            }
            return hasSolidFloorBelow(landing, 6);
        }

        void pathToNear(Position value, int range, boolean sight) {
            pathToNear(value, range, sight, false);
        }

        void pathToNear(Position value, int range, boolean sight, boolean isMiniboss) {
            BlockPos goal = BlockPos.containing(value.x(), value.y(), value.z());
            boolean patrolMode = target == null && farmTarget == null;
            Vec3 fallbackPoint = target != null ? aimPoint(target) : Vec3.atBottomCenterOf(goal).add(0, player.getEyeHeight() * 0.85, 0);
            Vec3 footCheckTarget = target != null ? target.position() : Vec3.atBottomCenterOf(goal);
            boolean directFootClear = sight && isWideFootPathClear(footCheckTarget);
            boolean multiFloorRoute = farmTargetOnOtherFloor || Math.abs(goal.getY() - player.blockPosition().getY()) >= 2;
            int pathBudget = multiFloorRoute ? 2400 : 600;
            if (!directFootClear) {
                boolean baritoneLoaded = FabricLoader.getInstance().isModLoaded("baritone");
                boolean onCurrentRoute = !route.isEmpty()
                        && routeIndex < route.size()
                        && routeGoal != null
                        && goal.distSqr(routeGoal) <= (patrolMode ? 4 : 9)
                        && wallPushTicks < 4
                        && isNearActiveRouteWaypoint(2.6);
                boolean minorTargetShift = !patrolMode && tick >= nextRoute
                        && (routeGoal == null || goal.distSqr(routeGoal) > 2);
                if ((!onCurrentRoute && (routeGoal == null
                        || goal.distSqr(routeGoal) > (patrolMode ? 4 : 9)
                        || tick >= nextRoute
                        || route.isEmpty())) || minorTargetShift) {
                    routeGoal = goal;
                    nextRoute = tick + (patrolMode ? 45 : 24);
                    List<BlockPos> plannedPositions = LocalGridPathfinder.findPath(
                            level, player.blockPosition(), goal, Math.max(1, range), pathBudget, false);
                    if (plannedPositions.size() < 2 && baritoneLoaded && player.onGround()) {
                        var planned = BaritonePreview.previewToward(client, goal, range);
                        if (planned != null && planned.positions().size() >= 2) {
                            plannedPositions = planned.positions();
                        }
                    }
                    if (plannedPositions.size() < 2 && level != null) {
                        BlockPos snappedGoal = LocalGridPathfinder.nearestStandableGoal(level, goal, 3);
                        if (!snappedGoal.equals(goal)) {
                            plannedPositions = LocalGridPathfinder.findPath(
                                    level, player.blockPosition(), snappedGoal, Math.max(1, range), pathBudget, false);
                        }
                    }
                    if (plannedPositions.size() < 2) {
                        if (patrolMode && isTerrainModeledUnderPlayer()) {
                            recordFailedPatrolGoal(goal);
                            patrolGoal = null;
                            route = List.of();
                            routeGoal = null;
                            lastLookaheadRouteIdx = -1;
                            lastLookaheadRouteRef = null;
                            nextPatrolSearchTick = tick + 20L;
                            lastPatrolSearchPos = player.position();
                            movement.clear(client);
                            return;
                        }
                        if (farmTarget != null && target != null
                                && Math.abs(goal.getY() - player.blockPosition().getY()) >= 2
                                && isTerrainModeledUnderPlayer()) {
                            boolean climbUp = goal.getY() > player.blockPosition().getY();
                            if ((climbUp || player.getY() - target.getY() >= 3.0)
                                    && tryElevationAotvWarp(target.position(), false, isMiniboss ? 20 : 12, isMiniboss ? 2 : 3)) {
                                return;
                            }
                            List<BlockPos> vertPartial = LocalGridPathfinder.findPath(
                                    level, player.blockPosition(), goal, Math.max(1, range), pathBudget, true);
                            boolean vertProgress = !vertPartial.isEmpty() && (climbUp
                                    ? vertPartial.getLast().getY() >= player.blockPosition().getY() + 2
                                    : vertPartial.getLast().getY() <= player.blockPosition().getY() - 2);
                            if (vertProgress) {
                                plannedPositions = vertPartial;
                            } else {
                                farmBlacklistUntil.put(farmTarget, tick + 200);
                                farmTarget = null;
                                farmTargetKind = null;
                                farmTargetOnOtherFloor = false;
                                lastEngagedFarmId = null;
                                route = List.of();
                                routeGoal = null;
                                movement.clear(client);
                                return;
                            }
                        } else if (farmTarget != null && isTerrainModeledUnderPlayer() && !sight) {
                            if (wallPushTicks < (multiFloorRoute ? 12 : 6)) {
                                plannedPositions = LocalGridPathfinder.findPath(
                                        level, player.blockPosition(), goal, Math.max(1, range), pathBudget, true);
                            }
                            if (plannedPositions.isEmpty()) {
                                farmBlacklistUntil.put(farmTarget, tick + 200);
                                farmTarget = null;
                                farmTargetKind = null;
                                farmTargetOnOtherFloor = false;
                                lastEngagedFarmId = null;
                                route = List.of();
                                routeGoal = null;
                                movement.clear(client);
                                return;
                            }
                        } else {
                            plannedPositions = LocalGridPathfinder.findPath(
                                    level, player.blockPosition(), goal, Math.max(1, range), pathBudget, true);
                        }
                    }
                    if (plannedPositions.isEmpty()) {
                        plannedPositions = clippedOpenBreadcrumbs(player.blockPosition(), goal);
                    }
                    if (plannedPositions.size() < 2
                            && !goal.equals(player.blockPosition())
                            && isTerrainModeledUnderPlayer()) {
                        if (farmTarget != null) {
                            farmBlacklistUntil.put(farmTarget, tick + 200);
                            farmTarget = null;
                            farmTargetKind = null;
                            farmTargetOnOtherFloor = false;
                            lastEngagedFarmId = null;
                            route = List.of();
                            routeGoal = null;
                            movement.clear(client);
                            return;
                        }
                        if (patrolMode) {
                            recordFailedPatrolGoal(goal);
                            patrolGoal = null;
                            route = List.of();
                            routeGoal = null;
                            lastLookaheadRouteIdx = -1;
                            lastLookaheadRouteRef = null;
                            nextPatrolSearchTick = tick + 20L;
                            lastPatrolSearchPos = player.position();
                            movement.clear(client);
                            return;
                        }
                    }
                    route = plannedPositions;
                    routeIndex = Math.min(1, route.size());
                    lastLookaheadRouteIdx = -1;
                    lastLookaheadRouteRef = null;
                }
                advanceRouteIndex();
                if (routeIndex >= route.size()) {
                    nextRoute = 0;
                }
            } else {
                route = List.of();
                routeGoal = null;
            }
            boolean farmReacting = farmTarget != null && tick <= farmTurnReactUntilTick && preSwitchFarmLookPoint != null;
            boolean followRouteWaypoints = !directFootClear && !route.isEmpty() && routeIndex < route.size();
            double distance = Math.sqrt(player.position().distanceToSqr(value.x(), value.y(), value.z()));
            ModConfig cfg = ModConfig.getInstance();
            double warpMin = Math.max(5.0, cfg.aotvWarpDistance);
            boolean wardenFastWarp = isWardenSlowMode() && hasEnoughMana(120, 0.20);
            double effectiveWarpMin = isMiniboss
                    ? (wardenFastWarp ? Math.min(warpMin, 7.0) : Math.max(11.0, warpMin + 3.0))
                    : (wardenFastWarp ? Math.min(warpMin, 4.8) : warpMin);
            double patrolWarpMin = wardenFastWarp ? 7.5 : 12.0;
            int maxWarps = isMiniboss ? (wardenFastWarp ? 2 : 1) : (wardenFastWarp ? 6 : 3);
            int warpCooldown = isMiniboss ? (wardenFastWarp ? 12 : 22) : (wardenFastWarp ? 6 : 12);
            int patrolCooldown = wardenFastWarp ? 10 : 22;
            boolean sameLevelWarpOk = !multiFloorRoute && Math.abs(value.y() - player.getY()) <= (patrolMode ? 3.0 : 2.2);
            if (!farmReacting && target != null && (target.getY() - player.getY() >= 1.8 || player.getY() - target.getY() >= 3.0)) {
                if (tryElevationAotvWarp(target.position(), false, warpCooldown, isMiniboss ? 2 : 3)) {
                    return;
                }
            } else if (patrolMode && patrolGoal != null && player.getY() - patrolGoal.getY() >= 4.0) {
                if (tryElevationAotvWarp(Vec3.atBottomCenterOf(patrolGoal), false, 18, 99)) {
                    return;
                }
            }
            boolean canCheckWarp = !farmReacting && sameLevelWarpOk && cfg.useAote && tick >= nextTeleport
                    && hasHotbarRole(TELEPORT)
                    && ((!patrolMode && distance >= effectiveWarpMin && farmWarpsForTarget < maxWarps)
                            || (patrolMode && distance >= patrolWarpMin));
            Vec3 routeLook = followRouteWaypoints ? routeLookTarget(fallbackPoint) : (sight ? fallbackPoint : routeLookTarget(fallbackPoint));
            Vec3 routeHopTarget = null;
            int minHopRouteLen = wardenFastWarp ? 5 : 8;
            int hopLookahead = wardenFastWarp ? 4 : 6;
            if (canCheckWarp && (!sight || patrolMode) && !isMiniboss
                    && route.size() >= minHopRouteLen && routeIndex + hopLookahead < route.size()) {
                BlockPos hopWp = route.get(Math.min(route.size() - 1, routeIndex + hopLookahead + 1));
                Vec3 hopVec = Vec3.atBottomCenterOf(hopWp).add(0, 1.2, 0);
                boolean hopAlignedWithRoute = true;
                if (patrolMode && routeLook != null) {
                    Vec3 toLook = routeLook.subtract(player.getEyePosition()).multiply(1, 0, 1);
                    Vec3 toHop = hopVec.subtract(player.getEyePosition()).multiply(1, 0, 1);
                    if (toLook.lengthSqr() > 1e-4 && toHop.lengthSqr() > 1e-4) {
                        hopAlignedWithRoute = toLook.normalize().dot(toHop.normalize()) >= 0.88;
                    }
                }
                if (hopAlignedWithRoute
                        && player.position().distanceTo(hopVec) >= (patrolMode ? patrolWarpMin : effectiveWarpMin)
                        && ZealotFarmController.this.clearSight(hopVec)
                        && canAttemptRouteTeleport(hopVec)) {
                    routeHopTarget = hopVec;
                }
            }
            Vec3 lookTarget = farmReacting
                    ? preSwitchFarmLookPoint
                    : (routeHopTarget != null ? routeHopTarget : routeLook);
            lookAt(client, lookTarget);
            double angle = angleErrorTo(lookTarget);
            if (canCheckWarp) {
                Vec3 warpVec = (patrolMode || !sight) ? routeHopTarget : fallbackPoint;
                if (warpVec != null && angle < (wardenFastWarp ? 20.0 : 14.0) && isSafeTeleportRay(warpVec) && use(Item.TELEPORT)) {
                    if (!patrolMode) {
                        farmWarpsForTarget++;
                        farmDistBeforeWarp = distance;
                        lastFarmWarpTick = tick;
                    }
                    nextTeleport = tick + (patrolMode ? patrolCooldown : warpCooldown);
                    route = List.of();
                    routeGoal = null;
                    return;
                }
            }
            boolean left = orbitDirection == 0 ? inputs.strafingLeft(nowMs) : orbitDirection < 0;
            boolean jump = (!directFootClear && routeIndex < route.size()
                    && player.horizontalCollision
                    && route.get(routeIndex).getY() - player.getY() > 0.75)
                    || isClimbableStepAhead(true, false, false, left);
            if (followRouteWaypoints) {
                int nearCliffDepth = multiFloorRoute && target != null && player.getY() > target.getY()
                        ? Math.clamp((int) Math.ceil(player.getY() - target.getY()) + 4, 6, 22)
                        : 4;
                steerAlongActiveRoute(angle, jump, 55.0, nearCliffDepth);
            } else {
                move(angle < 55, false, false, jump);
            }
        }

        private boolean isNearActiveRouteWaypoint(double maxDist) {
            if (route.isEmpty() || routeIndex < 0 || routeIndex >= route.size()) return false;
            BlockPos curWp = route.get(routeIndex);
            double curHoriz = Math.hypot((curWp.getX() + 0.5) - player.getX(), (curWp.getZ() + 0.5) - player.getZ());
            if (curHoriz <= maxDist && Math.abs(curWp.getY() - player.getY()) <= 2.4) {
                return true;
            }
            if (routeIndex > 0) {
                BlockPos prevWp = route.get(routeIndex - 1);
                double prevHoriz = Math.hypot((prevWp.getX() + 0.5) - player.getX(), (prevWp.getZ() + 0.5) - player.getZ());
                return prevHoriz <= maxDist && Math.abs(prevWp.getY() - player.getY()) <= 2.4;
            }
            return false;
        }

        private boolean isChestClearTo(BlockPos bp) {
            if (bp == null || player == null || level == null) return false;
            Vec3 chestStart = player.position().add(0, 1.15, 0);
            Vec3 chestEnd = Vec3.atBottomCenterOf(bp).add(0, 1.15, 0);
            var hit = level.clip(new ClipContext(chestStart, chestEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            return hit == null || hit.getType() == HitResult.Type.MISS || isDestinationBeaconHit(chestEnd, hit);
        }

        private boolean isCorridorClearForLook(BlockPos candidate, int fromIdx, int toIdx) {
            if (!isChestClearTo(candidate)) return false;
            if (Math.abs(candidate.getY() - player.getY()) <= 1.25
                    && !isWideFootPathClear(Vec3.atBottomCenterOf(candidate))) {
                return false;
            }
            Vec3 eyeEnd = Vec3.atBottomCenterOf(candidate).add(0, 1.50, 0);
            if (!ZealotFarmController.this.clearSight(eyeEnd)) return false;
            if (isTerrainModeledUnderPlayer() && Math.abs(candidate.getY() - player.getY()) <= 1.25) {
                Vec3 mid = player.position().lerp(Vec3.atBottomCenterOf(candidate), 0.5);
                if (!hasSolidFloorBelow(mid, 3)) return false;
            }
            double ax = player.getX();
            double az = player.getZ();
            double bx = candidate.getX() + 0.5;
            double bz = candidate.getZ() + 0.5;
            double abx = bx - ax;
            double abz = bz - az;
            double abLenSq = abx * abx + abz * abz;
            if (abLenSq < 1e-4) return true;
            for (int k = fromIdx; k < toIdx && k < route.size(); k++) {
                BlockPos midWp = route.get(k);
                double mx = midWp.getX() + 0.5;
                double mz = midWp.getZ() + 0.5;
                double t = Math.clamp(((mx - ax) * abx + (mz - az) * abz) / abLenSq, 0.0, 1.0);
                double px = ax + abx * t;
                double pz = az + abz * t;
                if (Math.hypot(mx - px, mz - pz) > 0.55) {
                    return false;
                }
            }
            return true;
        }

        private void advanceRouteIndex() {
            while (routeIndex < route.size()) {
                BlockPos wp = route.get(routeIndex);
                double dx = (wp.getX() + 0.5) - player.getX();
                double dz = (wp.getZ() + 0.5) - player.getZ();
                double dy = wp.getY() - player.getY();
                double distSq = dx * dx + dz * dz;
                boolean canCornerCut = routeIndex + 1 < route.size()
                        && distSq < 0.85 * 0.85
                        && Math.abs(dy) < 1.5
                        && isWideFootPathClear(Vec3.atBottomCenterOf(route.get(routeIndex + 1)));
                boolean passedAhead = false;
                if (!canCornerCut && routeIndex + 1 < route.size()) {
                    BlockPos nextWp = route.get(routeIndex + 1);
                    double segX = nextWp.getX() - wp.getX();
                    double segZ = nextWp.getZ() - wp.getZ();
                    double relX = player.getX() - (wp.getX() + 0.5);
                    double relZ = player.getZ() - (wp.getZ() + 0.5);
                    double segLenSq = segX * segX + segZ * segZ;
                    double nextDistSq = Math.pow((nextWp.getX() + 0.5) - player.getX(), 2)
                            + Math.pow((nextWp.getZ() + 0.5) - player.getZ(), 2);
                    boolean nextClear = Math.abs(nextWp.getY() - player.getY()) > 0.85
                            ? isChestClearTo(nextWp)
                            : isWideFootPathClear(Vec3.atBottomCenterOf(nextWp));
                    passedAhead = segLenSq > 1e-4
                            && (relX * segX + relZ * segZ) > 0.20 * segLenSq
                            && nextDistSq < distSq
                            && Math.abs(nextWp.getY() - player.getY()) <= 1.8
                            && nextClear;
                }
                if ((distSq < 0.72 * 0.72 && Math.abs(dy) < 2.0) || canCornerCut || passedAhead) {
                    routeIndex++;
                } else {
                    break;
                }
            }
        }

        private Vec3 routeLookTarget(Vec3 fallback) {
            if (routeIndex < route.size()) {
                int baseLook = Math.clamp(ModConfig.getInstance().pathLookaheadBlocks, 2, 5);
                BlockPos nextCheck = route.get(Math.min(route.size() - 1, routeIndex + 1));
                int lookahead = Math.abs(nextCheck.getY() - player.getY()) >= 0.75
                        ? Math.max(baseLook, 3) : baseLook;
                int maxIdx = Math.min(route.size() - 1, routeIndex + lookahead);
                int chosenIdx = routeIndex;
                for (int idx = maxIdx; idx >= routeIndex; idx--) {
                    BlockPos candidate = route.get(idx);
                    if (isWideFootPathClear(Vec3.atBottomCenterOf(candidate))
                            || isCorridorClearForLook(candidate, routeIndex, idx)) {
                        chosenIdx = idx;
                        break;
                    }
                }
                BlockPos chosen = route.get(chosenIdx);
                double chosenHoriz = Math.hypot((chosen.getX() + 0.5) - player.getX(), (chosen.getZ() + 0.5) - player.getZ());
                if (chosenHoriz < 1.35 && routeIndex + 1 < route.size()) {
                    BlockPos ahead = route.get(routeIndex + 1);
                    boolean aheadClear = Math.abs(ahead.getY() - player.getY()) > 0.85
                            ? isChestClearTo(ahead)
                            : isWideFootPathClear(Vec3.atBottomCenterOf(ahead));
                    if (aheadClear && chosenIdx < routeIndex + 1) {
                        chosenIdx = routeIndex + 1;
                        chosen = ahead;
                    }
                }
                if (lastLookaheadRouteRef == route && !player.horizontalCollision
                        && lastLookaheadRouteIdx > chosenIdx
                        && lastLookaheadRouteIdx >= routeIndex
                        && lastLookaheadRouteIdx <= maxIdx
                        && isChestClearTo(route.get(lastLookaheadRouteIdx))) {
                    chosenIdx = lastLookaheadRouteIdx;
                    chosen = route.get(chosenIdx);
                }
                lastLookaheadRouteRef = route;
                lastLookaheadRouteIdx = chosenIdx;
                double lookY = player.getEyeY() - 0.10 + Math.clamp(chosen.getY() - player.getY(), -1.8, 2.0) * 0.30;
                return new Vec3(chosen.getX() + 0.5, lookY, chosen.getZ() + 0.5);
            }
            return fallback;
        }

        private void steerAlongActiveRoute(double lookAngle, boolean jump, double maxFwdAngle, int strafeCliffDepth) {
            boolean patrolMode = target == null && farmTarget == null;
            if (patrolMode) {
                move(lookAngle < Math.min(maxFwdAngle, 42.0), false, false, jump);
                return;
            }
            if (!route.isEmpty() && routeIndex < route.size()) {
                BlockPos wp = route.get(routeIndex);
                Vec3 toWp = new Vec3((wp.getX() + 0.5) - player.getX(), 0, (wp.getZ() + 0.5) - player.getZ());
                Vec3 heading = player.getViewVector(1.0F).multiply(1, 0, 1);
                if (toWp.lengthSqr() > 1e-6 && heading.lengthSqr() > 1e-6) {
                    Vec3 dir = toWp.normalize();
                    heading = heading.normalize();
                    Vec3 leftVec = new Vec3(heading.z, 0, -heading.x);
                    double fwdDot = dir.dot(heading);
                    double leftDot = dir.dot(leftVec);
                    boolean modeled = isTerrainModeledUnderPlayer();
                    if (player.horizontalCollision && wallPushTicks >= 2 && Math.abs(leftDot) > 0.18 && lookAngle < maxFwdAngle) {
                        int wantDir = leftDot > 0 ? -1 : 1;
                        boolean blocked = obstacleAhead(false, false, true, wantDir < 0)
                                || (modeled && cliffAhead(false, false, true, wantDir < 0, strafeCliffDepth));
                        if (!blocked) {
                            orbitDirection = wantDir;
                            move(fwdDot > 0.35 && lookAngle < maxFwdAngle, false, true, jump);
                            return;
                        }
                    }
                    if (Math.abs(leftDot) > 0.45 && fwdDot > 0.25 && lookAngle < maxFwdAngle) {
                        int wantDir = leftDot > 0 ? -1 : 1;
                        boolean blocked = obstacleAhead(false, false, true, wantDir < 0)
                                || (modeled && cliffAhead(false, false, true, wantDir < 0, strafeCliffDepth));
                        if (!blocked) {
                            orbitDirection = wantDir;
                            move(true, false, true, jump);
                            return;
                        }
                    }
                }
            }
            move(lookAngle < maxFwdAngle, false, false, jump);
        }

        private List<BlockPos> clippedOpenBreadcrumbs(BlockPos start, BlockPos end) {
            if (start.equals(end)) {
                return List.of(start);
            }
            int dx = end.getX() - start.getX();
            int dy = end.getY() - start.getY();
            int dz = end.getZ() - start.getZ();
            int steps = Math.max(1, Math.min(48, (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz))));
            List<BlockPos> points = new ArrayList<>(steps + 1);
            BlockPos prev = start;
            points.add(start);
            boolean modeled = isTerrainModeledUnderPlayer();
            int floorCheckDepth = Math.max(4, Math.max(0, start.getY() - end.getY()) + 3);
            Vec3 endVec = Vec3.atBottomCenterOf(end);
            for (int i = 1; i <= steps; i++) {
                double t = i / (double) steps;
                BlockPos bp = new BlockPos(
                        (int) Math.round(start.getX() + dx * t),
                        (int) Math.round(start.getY() + dy * t),
                        (int) Math.round(start.getZ() + dz * t));
                if (bp.equals(prev)) {
                    continue;
                }
                if (level != null) {
                    Vec3 segStart = Vec3.atBottomCenterOf(prev);
                    Vec3 segEnd = Vec3.atBottomCenterOf(bp);
                    Vec3 segDiff = segEnd.subtract(segStart);
                    double horiz = Math.hypot(segDiff.x, segDiff.z);
                    double px = horiz > 1e-4 ? (-segDiff.z / horiz) * 0.32 : 0.0;
                    double pz = horiz > 1e-4 ? (segDiff.x / horiz) * 0.32 : 0.0;
                    boolean blocked = false;
                    for (double yOff : new double[] { 0.65, 1.55 }) {
                        var midHit = level.clip(new ClipContext(
                                segStart.add(0, yOff, 0), segEnd.add(0, yOff, 0),
                                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                        if (midHit != null && midHit.getType() != HitResult.Type.MISS
                                && !isDestinationBeaconHit(endVec, midHit)) {
                            blocked = true;
                            break;
                        }
                        if (horiz > 1e-4) {
                            var leftHit = level.clip(new ClipContext(
                                    segStart.add(px, yOff, pz), segEnd.add(px, yOff, pz),
                                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                            if (leftHit != null && leftHit.getType() != HitResult.Type.MISS
                                    && !isDestinationBeaconHit(endVec, leftHit)) {
                                blocked = true;
                                break;
                            }
                            var rightHit = level.clip(new ClipContext(
                                    segStart.add(-px, yOff, -pz), segEnd.add(-px, yOff, -pz),
                                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                            if (rightHit != null && rightHit.getType() != HitResult.Type.MISS
                                    && !isDestinationBeaconHit(endVec, rightHit)) {
                                blocked = true;
                                break;
                            }
                        }
                    }
                    if (blocked) {
                        break;
                    }
                    if (modeled && !hasSolidFloorBelow(segEnd, floorCheckDepth)) {
                        break;
                    }
                }
                points.add(bp);
                prev = bp;
            }
            return points.size() <= 1 ? List.of() : List.copyOf(points);
        }
        @Override public void cancelPath() { route = List.of(); routeGoal = null; }
        @Override public void halt() {
            suspend(client);
            if (client.getConnection() != null) abortConnection = client.getConnection().getConnection();
        }
        @Override public void clearInputs() {
            movement.clear(client);
            // releaseAll also drains queued mouse clicks and resets toggle mappings.
            KeyMapping.releaseAll();
            KeyMapping.resetToggleKeys();
            inputs.reset();
            if (client.gameMode != null && client.player != null) {
                client.gameMode.stopDestroyBlock();
                if (client.player.isUsingItem()) client.gameMode.releaseUsingItem(client.player);
                client.player.setSprinting(false);
            }
        }
        @Override public void deflect(UUID entity, double degrees) {
            Entity threat = entity == null ? null : level.getEntity(entity);
            double yaw = threat == null ? player.getYRot() : Math.toDegrees(Math.atan2(threat.getZ() - player.getZ(), threat.getX() - player.getX())) - 90;
            double radians = Math.toRadians(yaw + degrees);
            defensiveLook = position(player.getEyePosition().add(-Math.sin(radians) * 8, 0, Math.cos(radians) * 8));
            aim.reset();
        }
        @Override public void idle(FailsafeController.Idle behavior, long durationMs) {
            idle = behavior;
            idleUntil = nowMs + durationMs;
            if (behavior == FailsafeController.Idle.LOOK) {
                double glanceYaw = Math.toRadians(player.getYRot() + (random.nextBoolean() ? 1 : -1) * (15 + random.nextDouble() * 10));
                double glancePitch = Math.toRadians(Math.clamp(player.getXRot() + (random.nextDouble() - 0.5) * 10, -80, 80));
                defensiveLook = position(player.getEyePosition().add(
                        -Math.sin(glanceYaw) * Math.cos(glancePitch) * 6,
                        -Math.sin(glancePitch) * 6,
                        Math.cos(glanceYaw) * Math.cos(glancePitch) * 6));
                aim.reset();
            }
        }
        @Override public void command(String command) {
            String lower = command == null ? "" : command.strip().toLowerCase(Locale.ROOT);
            if (("slayer".equals(lower) || lower.equals("call") || lower.startsWith("call ") || lower.startsWith("cb "))
                    && !ModConfig.getInstance().autoQuest) {
                return;
            }
            if (client.player != null && client.player.connection != null) {
                if (abortConnection == null || connected()) client.player.connection.sendCommand(command);
            }
        }
        @Override public boolean connected() {
            return abortConnection != null && abortConnection.isConnected() && client.getConnection() != null
                    && client.getConnection().getConnection() == abortConnection;
        }
        @Override public void disconnect() {
            if (connected()) client.getConnection().getConnection().disconnect(Component.literal("autoVoidgloom emergency abort"));
        }
        @Override public void notifyUser(String message) {
            if (client.player != null) client.player.sendOverlayMessage(Component.literal(message));
            if (message != null && !message.isBlank()) {
                ModNotificationHud.Level lvl = message.toLowerCase(Locale.ROOT).contains("abort")
                        ? ModNotificationHud.Level.CRITICAL
                        : ModNotificationHud.Level.WARNING;
                ModNotificationHud.pushToast(lvl, "Failsafe Notice", message);
            }
        }
    }

    record Settings(boolean farmZealots, boolean targetMinibosses, boolean useAote, boolean useSoulcry,
                    boolean useSummons, int farmWeaponSlot, int bossWeaponSlot) {
        static Settings load(Path path) throws IOException {
            ModConfig cfg = ModConfig.getInstance();
            Path jsonConfigPath = ModConfig.configPath();
            if (!Files.exists(jsonConfigPath) && path != null && Files.exists(path)) {
                Properties properties = new Properties();
                try (Reader reader = Files.newBufferedReader(path)) {
                    properties.load(reader);
                    cfg.farmZealots = enabled(properties, "farmZealots", cfg.farmZealots);
                    cfg.targetMinibosses = enabled(properties, "targetMinibosses", cfg.targetMinibosses);
                    cfg.useAote = enabled(properties, "useAote", cfg.useAote);
                    cfg.useSoulcry = enabled(properties, "useSoulcry", cfg.useSoulcry);
                    cfg.useSummons = enabled(properties, "useSummons", cfg.useSummons);
                    cfg.farmWeaponSlot = slot(properties, "farmWeaponSlot", cfg.farmWeaponSlot);
                    cfg.bossWeaponSlot = slot(properties, "bossWeaponSlot", cfg.bossWeaponSlot);
                    cfg.save();
                } catch (NoSuchFileException ignored) {
                } catch (IllegalArgumentException exception) {
                    throw new IOException("Invalid properties file", exception);
                }
            }
            return new Settings(cfg.farmZealots, cfg.targetMinibosses, cfg.useAote,
                    cfg.useSoulcry, cfg.useSummons, cfg.farmWeaponSlot, cfg.bossWeaponSlot);
        }

        private static boolean enabled(Properties properties, String key, boolean fallback) throws IOException {
            String prop = properties.getProperty(key);
            if (prop == null) return fallback;
            return switch (prop.strip().toLowerCase(Locale.ROOT)) {
                case "true" -> true;
                case "false" -> false;
                default -> throw new IOException(key + " must be true or false");
            };
        }

        private static int slot(Properties properties, String key, int fallback) throws IOException {
            String value = properties.getProperty(key);
            if (value == null) return fallback;
            value = value.strip();
            if (value.length() != 1 || value.charAt(0) < '0' || value.charAt(0) > '9') {
                throw new IOException(key + " must be 0 through 9");
            }
            return value.charAt(0) - '0';
        }
    }

    private record HotbarRole(Set<String> ids, Set<String> names) {
        private boolean matches(ItemStack stack) {
            return SkyblockItemResolver.matches(stack, ids, names);
        }
    }

    /** Tracks ownership so ordinary shutdown preserves keys already held by the user. */
    private static final class Movement {
        private final Map<KeyMapping, Boolean> owned = new IdentityHashMap<>();

        private void update(Minecraft client, boolean advance, boolean leap) {
            key(client, client.options.keyUp, advance);
            key(client, client.options.keyJump, leap);
            key(client, client.options.keySprint, advance && !client.options.toggleSprint().get());
        }
        private void apply(Minecraft client, StochasticInputEngine.Motion motion, boolean sneak) {
            boolean allowSprint = motion.sprint() && motion.forward() && !motion.backward() && !sneak;
            key(client, client.options.keyUp, motion.forward());
            key(client, client.options.keyJump, motion.jump());
            key(client, client.options.keyDown, motion.backward());
            key(client, client.options.keyLeft, motion.left());
            key(client, client.options.keyRight, motion.right());
            key(client, client.options.keySprint, allowSprint && !client.options.toggleSprint().get());
            key(client, client.options.keyShift, sneak);
        }
        private void key(Minecraft client, KeyMapping mapping, boolean desired) {
            if (mapping == null) return;
            if (desired) {
                if (!mapping.isDown()) {
                    mapping.setDown(true);
                    owned.put(mapping, true);
                }
            } else if (owned.remove(mapping) != null) {
                var key = InputConstants.getKey(mapping.saveString());
                boolean pressed = client.isWindowActive() && (client.gui == null || client.gui.screen() == null) && !mapping.isUnbound()
                        && (key.getType() == InputConstants.Type.MOUSE
                        ? GLFW.glfwGetMouseButton(client.getWindow().handle(), key.getValue()) == GLFW.GLFW_PRESS
                        : key.getType() == InputConstants.Type.KEYSYM && InputConstants.isKeyDown(client.getWindow(), key.getValue()));
                if (mapping == client.options.keySprint && client.options.toggleSprint().get()) {
                    if (mapping.isDown() && !pressed) mapping.setDown(true);
                } else mapping.setDown(pressed);
            }
        }
        private void clear(Minecraft client) {
            for (KeyMapping mapping : List.copyOf(owned.keySet())) key(client, mapping, false);
        }
    }
}
