package local.voidgloom.combat;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;

import local.voidgloom.core.FightTracker.Glyph;
import local.voidgloom.core.FightTracker.GlyphStage;
import local.voidgloom.core.FightTracker.Head;
import local.voidgloom.core.FightTracker.HeadStage;
import local.voidgloom.core.FightTracker.Observation;
import local.voidgloom.core.FightTracker.Radiation;
import local.voidgloom.core.FightTracker.Shield;
import local.voidgloom.core.FightTracker.Status;
import local.voidgloom.core.Frame.Position;
import local.voidgloom.combat.SurvivalController.Item;

/** Encounter decisions remain independent of Minecraft inputs and can be replayed deterministically. */
public final class VoidgloomStateMachine {
    public enum State { GLYPH_EVASION, RADIATION_DEFENSE, NUKEKUBI_GAZE, HITSHIELD_BURST, DPS_ENGAGE, WAIT }
    public record Context(Position player, Position eye, Position boss, float yaw, float pitch,
                          double healthRatio, boolean laserAtPlayerAltitude, int laserDirection) { }
    public interface Actions extends YangGlyphNavigator.Actions {
        void attack(boolean shield);
        void orbitDirection(int direction);
        default boolean useTerminatorForShield() { return false; }
        default boolean useSummonsForShield() { return true; }
        default boolean despawnSummons() { return false; }
        default boolean standAndJumpRadiation() { return false; }
        default boolean bossPathBlocked(Position boss) { return !clearSight(boss); }
        default boolean canJumpForTerminatorSpacing() { return false; }
        default boolean terminatorHasExplosiveArrows() { return true; }
        default boolean canBackpedalInMelee() { return false; }
        default boolean useFireVeilDps() { return false; }
        default boolean useSoulWhipInLaser() { return false; }
        default boolean delegatesClickTiming() { return false; }
        default long soulcryCooldownTicks() { return 80L; }
        default boolean isWallTrapped() { return false; }
        default boolean needsDrainVitality() { return false; }
        default boolean canAffordFlorid() { return true; }
        default boolean canJumpNow() { return true; }
        default double bossAotvMinDistance() { return Double.POSITIVE_INFINITY; }
        default boolean stepHitshieldAotvRetreat(double bossDist, double safeMin, boolean wallTrapped, double healthRatio) { return false; }
        default void clearHitshieldAotvRetreat() { }
        default void holdTerminator() { }
        default boolean crimsonMeleeMode() { return false; }
        default boolean useRagnarockInLaser() { return false; }
        default boolean useSwordOfBadHealth() { return false; }
        default boolean useWeirdTuba() { return false; }
        default boolean hasForeignLaserNearby() { return false; }
        default long ragnarockChannelRemainingTicks() { return 0L; }
        default boolean isRagnarockChanneling() { return false; }
        default boolean isRagnarockBuffActive() { return false; }
        default void holdRagnarock() { }
        default void holdKatana() { }
        default void cancelRagnarockChannel() { }
        default boolean recentlyDamaged() { return false; }
        default boolean safeToStartRagnarockLaser() { return true; }
        default boolean shouldStrafeToBreakLaserPhaseLock() { return false; }
        default boolean isHoldingTeleport() { return false; }
        default Position bossFeet(Position bossAimPoint) {
            return new Position(bossAimPoint.x(), Math.max(0.0, bossAimPoint.y() - 1.8), bossAimPoint.z());
        }
    }
    private final Random random;
    private final SurvivalController survival;
    private final YangGlyphNavigator navigator = new YangGlyphNavigator();
    private State state = State.WAIT;
    private UUID boss;
    private long nextSoulcry;
    private long nextFireVeil;
    private long nextSoulWhip;
    private long nextRagnarock;
    private long nextBadHealth;
    private long nextWeirdTuba;
    private int summonsRound = -1;
    private int shieldRound = -1;
    private long nextShieldAttack;
    private long nextTerminatorShot;
    private boolean summonsDeployedThisFight;
    private Long lastObservedHp;
    private int stalledExpectedShieldTicks;
    private int closeTerminatorTicks;
    private UUID head;
    private long headSince;
    private int gazeDuration;
    private int continuousGazeTicks;
    private long headAcquiredTick;
    private long protectionRetainUntil = -1;
    private long radiationSince = -1;
    private int radiationRound = -1;
    private long radiationPhaseStartTick = -1L;
    private long radiationActiveSince = -1L;
    private boolean sawPreparingThisRound;
    private Long lastRadPrepHp;
    private int radPrepNoDamageTicks;
    private boolean preLaserMeleeDoneThisRound;
    private long lastJump = Long.MIN_VALUE / 2;
    private long lastTick = Long.MIN_VALUE;
    private boolean terminatorActive;
    private boolean wasInHitshield;
    private boolean postShieldMeleePending;
    private long preDeployedSummonsTick = -10_000L;
    private boolean preDeployedSummonsPending;
    private long preCastSoulcryTick = -10_000L;
    private long preCastSoulcryCooldown = 80L;
    private long preCastWeirdTubaTick = -10_000L;
    private long lastGazeMeleeTick = -100L;
    private long gazeMeleeBurstUntilTick = -100L;
    private boolean holdingOffForRagnarock;
    private int termObstructedTicks;
    private boolean lowHpDpsRecovering;
    private long lowHpDpsRecoverUntilTick = -100L;

    public VoidgloomStateMachine(SurvivalController survival) { this(survival, new Random()); }
    public VoidgloomStateMachine(SurvivalController survival, Random random) {
        this.survival = survival;
        this.random = random;
    }
    public void notePreDeployedSummons(long tick) {
        this.preDeployedSummonsTick = tick;
        this.preDeployedSummonsPending = true;
    }
    public void notePreCastSoulcry(long tick) {
        notePreCastSoulcry(tick, 80L);
    }
    public void notePreCastSoulcry(long castTick, long cooldownTicks) {
        long safeCd = Math.max(20L, cooldownTicks);
        this.preCastSoulcryTick = castTick;
        this.preCastSoulcryCooldown = safeCd;
        this.nextSoulcry = Math.max(this.nextSoulcry, castTick + safeCd);
    }
    public void rescheduleSoulcry(long readyAtTick) {
        this.nextSoulcry = Math.max(0L, readyAtTick);
    }
    public void rescheduleRagnarock(long readyAtTick) {
        this.nextRagnarock = Math.max(0L, readyAtTick);
    }
    public void rescheduleBadHealth(long readyAtTick) {
        this.nextBadHealth = Math.max(0L, readyAtTick);
    }
    public void rescheduleWeirdTuba(long readyAtTick) {
        this.nextWeirdTuba = Math.max(0L, readyAtTick);
    }
    public void notePreCastWeirdTuba(long castTick) {
        this.preCastWeirdTubaTick = castTick;
        this.nextWeirdTuba = Math.max(this.nextWeirdTuba, castTick + 402L);
    }
    public State state() { return state; }
    public boolean isTerminatorActive() { return terminatorActive; }
    public UUID selectedHead() { return head; }
    public int gazeDuration() { return gazeDuration; }
    public int continuousGazeTicks() { return continuousGazeTicks; }
    public boolean isHoldingOffForRagnarock() { return holdingOffForRagnarock; }

    public void update(Observation observation, Context context, Actions actions) {
        var view = observation.view();
        if (observation.pendingBoss() || view.status() != Status.TRACKING || context.boss() == null) {
            state = State.WAIT;
            closeTerminatorTicks = 0;
            termObstructedTicks = 0;
            holdingOffForRagnarock = false;
            terminatorActive = false;
            wasInHitshield = false;
            postShieldMeleePending = false;
            lowHpDpsRecovering = false;
            lowHpDpsRecoverUntilTick = -100L;
            actions.cancelPath();
            actions.clearHitshieldAotvRetreat();
            actions.move(false, false, false, false);
            return;
        }
        if (Objects.equals(boss, view.boss()) && view.tick() <= lastTick) return;
        lastTick = view.tick();
        terminatorActive = false;
        holdingOffForRagnarock = false;
        long tick = view.tick();
        long soulcryCd = Math.max(20L, actions.soulcryCooldownTicks());
        if (!Objects.equals(boss, view.boss())) {
            boss = view.boss();
            long preCd = preCastSoulcryCooldown > 0 ? preCastSoulcryCooldown : soulcryCd;
            nextSoulcry = (tick >= preCastSoulcryTick && tick - preCastSoulcryTick <= preCd)
                    ? preCastSoulcryTick + preCd
                    : 0;
            if (!preDeployedSummonsPending || tick < preDeployedSummonsTick || tick - preDeployedSummonsTick > 160) {
                preDeployedSummonsPending = false;
            }
            nextFireVeil = 0;
            nextSoulWhip = 0;
            nextRagnarock = 0;
            nextBadHealth = 0;
            nextWeirdTuba = (tick >= preCastWeirdTubaTick && tick - preCastWeirdTubaTick <= 402L)
                    ? preCastWeirdTubaTick + 402L
                    : 0;
            shieldRound = -1;
            summonsRound = -1;
            nextShieldAttack = 0;
            nextTerminatorShot = 0;
            summonsDeployedThisFight = false;
            lastObservedHp = null;
            stalledExpectedShieldTicks = 0;
            closeTerminatorTicks = 0;
            termObstructedTicks = 0;
            holdingOffForRagnarock = false;
            head = null;
            continuousGazeTicks = 0;
            headAcquiredTick = 0;
            protectionRetainUntil = -1;
            radiationSince = -1;
            radiationRound = -1;
            radiationPhaseStartTick = -1L;
            radiationActiveSince = -1L;
            sawPreparingThisRound = false;
            lastRadPrepHp = null;
            radPrepNoDamageTicks = 0;
            preLaserMeleeDoneThisRound = false;
            lastJump = Long.MIN_VALUE / 2;
            wasInHitshield = false;
            postShieldMeleePending = false;
            lastGazeMeleeTick = tick;
            gazeMeleeBurstUntilTick = -100L;
            lowHpDpsRecovering = false;
            lowHpDpsRecoverUntilTick = -100L;
            survival.resetHealthHistory();
            navigator.reset();
        }
        boolean radiation = view.radiation() == Radiation.PREPARING || view.radiation() == Radiation.ACTIVE
                || view.radiation() == Radiation.ESTIMATED_ACTIVE;
        boolean activeLaserNow = view.radiation() == Radiation.ACTIVE || view.radiation() == Radiation.ESTIMATED_ACTIVE;
        if (radiation) {
            if (radiationPhaseStartTick < 0) {
                radiationPhaseStartTick = tick;
                sawPreparingThisRound = view.radiation() == Radiation.PREPARING;
                radiationActiveSince = activeLaserNow ? tick : -1L;
                lastRadPrepHp = view.hp();
                radPrepNoDamageTicks = 0;
                preLaserMeleeDoneThisRound = false;
            } else if (activeLaserNow && radiationActiveSince < 0) {
                radiationActiveSince = tick;
            }
            // Track windup even while the higher-priority glyph handler owns movement.
            if (radiationSince < 0 || radiationRound != view.radiationRounds()) {
                radiationSince = tick;
                radiationRound = view.radiationRounds();
            }
        } else {
            radiationSince = -1;
            radiationPhaseStartTick = -1L;
            radiationActiveSince = -1L;
            sawPreparingThisRound = false;
            lastRadPrepHp = null;
            radPrepNoDamageTicks = 0;
            preLaserMeleeDoneThisRound = false;
        }
        Glyph glyph = view.glyphs().stream().filter(value -> value.position() != null && value.deadline() != null
                        && ((value.stage() == GlyphStage.LANDED && tick < value.deadline())
                                || (value.stage() == GlyphStage.WINDOW_ELAPSED && tick < value.deadline() + 65
                                        && actions.isGlyphBlockStillPresent(value.position()))))
                .min(Comparator.comparing(Glyph::deadline).thenComparing(Glyph::id)).orElse(null);
        List<Head> heads = !view.headsEligible() ? List.of()
                : view.heads().stream().filter(value -> value.stage() == HeadStage.PRESENT && value.position() != null)
                        .sorted(Comparator
                                .comparingInt((Head value) -> actions.clearSight(value.position()) ? 0 : 1)
                                .thenComparingDouble((Head value) -> angularDistance(context, value.position()))
                                .thenComparing(Head::id))
                        .toList();
        if (view.shield() == Shield.EXPECTED && !radiation && glyph == null && heads.isEmpty()
                && view.hp() != null && Objects.equals(view.hp(), lastObservedHp)) {
            stalledExpectedShieldTicks++;
        } else {
            stalledExpectedShieldTicks = 0;
        }
        lastObservedHp = view.hp();
        boolean shieldActive = view.shield() == Shield.ACTIVE
                || (view.shield() == Shield.EXPECTED
                        && (view.shieldRounds() == 0 ? stalledExpectedShieldTicks >= 1 : stalledExpectedShieldTicks >= 2));

        // Protection Obligation (Gate G3 / R03): retains Wither Cloak through deadline + 10 grace
        boolean emergencyGlyph = view.glyphs().stream().anyMatch(value -> value.position() != null && value.deadline() != null
                && (value.stage() == GlyphStage.LANDED || value.stage() == GlyphStage.WINDOW_ELAPSED)
                && tick < value.deadline() + 10 && navigator.emergency(value, context.player(), tick));
        if (emergencyGlyph) {
            for (Glyph value : view.glyphs()) {
                if (value.deadline() != null && (value.stage() == GlyphStage.LANDED || value.stage() == GlyphStage.WINDOW_ELAPSED)) {
                    protectionRetainUntil = Math.max(protectionRetainUntil, value.deadline() + 10);
                }
            }
        }
        if (view.glyphs().stream().anyMatch(value -> value.stage() == GlyphStage.RESOLVED)) {
            protectionRetainUntil = Math.min(protectionRetainUntil, tick);
        }
        boolean standAndJump = actions.standAndJumpRadiation();
        boolean activeLaser = view.radiation() == Radiation.ACTIVE || view.radiation() == Radiation.ESTIMATED_ACTIVE;
        boolean crimson = actions.crimsonMeleeMode();
        boolean radShieldOverlap = crimson && view.shield() == Shield.ACTIVE;
        if (radiation && radShieldOverlap) {
            preLaserMeleeDoneThisRound = true;
        }
        boolean ragChanneling = actions.isRagnarockChanneling();
        long preRadPhaseElapsed = radiationPhaseStartTick >= 0 ? Math.max(0L, tick - radiationPhaseStartTick) : 0L;
        long preActiveElapsed = radiationActiveSince >= 0 ? Math.max(0L, tick - radiationActiveSince) : 0L;

        boolean deferGlyphForRagnarock = false;
        if (glyph != null && glyph.deadline() != null && !emergencyGlyph) {
            long glyphRem = glyph.deadline() - tick;
            long glyphNeed = estimateGlyphResolveTicks(glyph, context, actions);
            if (ragChanneling) {
                long ragRem = Math.max(1L, actions.ragnarockChannelRemainingTicks());
                if (context.healthRatio() >= 0.44 && ragRem + glyphNeed <= glyphRem) {
                    deferGlyphForRagnarock = true;
                } else {
                    actions.cancelRagnarockChannel();
                    ragChanneling = false;
                }
            } else if (radiation && activeLaser && crimson
                    && actions.useRagnarockInLaser()
                    && tick >= nextRagnarock
                    && !actions.hasForeignLaserNearby()
                    && !actions.recentlyDamaged()
                    && actions.safeToStartRagnarockLaser()
                    && context.healthRatio() >= 0.52
                    && !context.laserAtPlayerAltitude()
                    && context.player().horizontalDistance(context.boss()) >= 4.8
                    && context.player().horizontalDistance(context.boss()) <= 10.5
                    && (preLaserMeleeDoneThisRound || preActiveElapsed >= 2L)
                    && (!sawPreparingThisRound || preActiveElapsed <= 58L)) {
                if (66L + glyphNeed <= glyphRem) {
                    deferGlyphForRagnarock = true;
                }
            }
        }

        state = (glyph != null && !deferGlyphForRagnarock) ? State.GLYPH_EVASION : radiation ? State.RADIATION_DEFENSE
                : !heads.isEmpty() ? State.NUKEKUBI_GAZE : shieldActive ? State.HITSHIELD_BURST : State.DPS_ENGAGE;

        boolean justExitedHitshield = wasInHitshield && state == State.DPS_ENGAGE;
        if (state == State.HITSHIELD_BURST) {
            wasInHitshield = true;
            postShieldMeleePending = true;
        } else if (state != State.DPS_ENGAGE) {
            wasInHitshield = false;
            postShieldMeleePending = false;
            lowHpDpsRecovering = false;
            lowHpDpsRecoverUntilTick = -100L;
        } else {
            wasInHitshield = false;
        }

        boolean laserDanger = activeLaser && (standAndJump ? context.laserAtPlayerAltitude()
                : (context.player().distance(context.boss()) < 6.0 || context.laserAtPlayerAltitude()));
        boolean cloakDanger = (tick < protectionRetainUntil) || laserDanger;

        if (ragChanneling && (context.healthRatio() < 0.38 || (state == State.GLYPH_EVASION && !deferGlyphForRagnarock))) {
            actions.cancelRagnarockChannel();
            ragChanneling = false;
        }
        var cfg = local.voidgloom.config.ModConfig.getInstance();
        boolean termShieldActive = state == State.HITSHIELD_BURST
                && actions.useTerminatorForShield()
                && view.shield() == Shield.ACTIVE;
        boolean termShieldSoulcryReady = termShieldActive
                && tick >= nextSoulcry
                && cfg.useSoulcry
                && (view.hitsLeft() == null || crimson || view.hitsLeft() > 15);
        double safeDeferHp = crimson ? Math.max(0.50, cfg.floridHpThreshold) : Math.max(0.65, cfg.floridHpThreshold + 0.12);
        boolean deferHealthyTermWand = !crimson
                && termShieldActive
                && context.healthRatio() >= 0.78
                && !cloakDanger
                && !survival.cloakActive();
        boolean reupDpsSoulcry = state == State.DPS_ENGAGE
                && cfg.useSoulcry
                && nextSoulcry > 0
                && tick >= nextSoulcry
                && context.healthRatio() >= safeDeferHp
                && !survival.cloakActive();
        boolean reupPreLaserSoulcry = state == State.RADIATION_DEFENSE
                && crimson
                && !ragChanneling
                && !preLaserMeleeDoneThisRound
                && view.shield() != Shield.ACTIVE
                && (!activeLaser || preRadPhaseElapsed < 44)
                && cfg.useSoulcry
                && tick >= nextSoulcry
                && context.healthRatio() >= safeDeferHp
                && !survival.cloakActive();
        boolean wandOverdue = crimson && tick >= survival.wandReadyAt() + 8;
        boolean prioritizePostShieldSoulcry = !wandOverdue
                && (((justExitedHitshield || postShieldMeleePending) && state == State.DPS_ENGAGE)
                        || termShieldSoulcryReady
                        || reupDpsSoulcry
                        || reupPreLaserSoulcry)
                && context.healthRatio() >= safeDeferHp
                && !cloakDanger;
        boolean deferGlyphRoutineWand = state == State.GLYPH_EVASION
                && glyph != null
                && glyph.deadline() != null
                && glyph.deadline() - tick <= 26
                && context.player().distance(YangGlyphNavigator.center(glyph)) > 2.6
                && context.healthRatio() >= Math.max(0.48, cfg.floridHpThreshold);
        boolean preRagInWindow = (!sawPreparingThisRound
                        ? ((preLaserMeleeDoneThisRound || (activeLaser && preRadPhaseElapsed >= 24))
                                && preRadPhaseElapsed >= (radShieldOverlap ? 5L : 18L)
                                && preRadPhaseElapsed <= 96)
                        : (activeLaser && preLaserMeleeDoneThisRound && preActiveElapsed <= 58L));
        boolean deferRoutineWandForRag = state == State.RADIATION_DEFENSE
                && !ragChanneling
                && !actions.hasForeignLaserNearby()
                && actions.useRagnarockInLaser()
                && tick >= nextRagnarock
                && preRagInWindow
                && !context.laserAtPlayerAltitude()
                && !actions.recentlyDamaged()
                && context.healthRatio() >= 0.58
                && !cloakDanger;
        boolean used = ragChanneling
                ? true
                : ((prioritizePostShieldSoulcry || deferHealthyTermWand)
                        ? false
                        : survival.update(tick, context.healthRatio(), !(deferGlyphRoutineWand || deferRoutineWandForRag), cloakDanger, crimson, actions));
        boolean bossObstructed = (state == State.HITSHIELD_BURST || state == State.DPS_ENGAGE)
                && actions.bossPathBlocked(context.boss());
        if (state != State.GLYPH_EVASION && !bossObstructed) actions.cancelPath();
        if (state != State.NUKEKUBI_GAZE) {
            head = null;
            continuousGazeTicks = 0;
        }
        if (state != State.HITSHIELD_BURST) {
            closeTerminatorTicks = 0;
            termObstructedTicks = 0;
            actions.clearHitshieldAotvRetreat();
        }
        if (deferGlyphForRagnarock && !radiation && ragChanneling) {
            actions.aim(YangGlyphNavigator.center(glyph));
            boolean jump = (tick - lastJump >= 10) && context.laserAtPlayerAltitude() && actions.canJumpNow();
            if (jump) lastJump = tick;
            actions.move(false, false, false, jump);
            actions.holdRagnarock();
            return;
        }
        double engageDist = Math.clamp(cfg.bossCombatDistance, 2.2, 3.5);
        boolean orbit = cfg.orbitInCombat;
        switch (state) {
            case GLYPH_EVASION -> {
                long glyphRem = (glyph != null && glyph.deadline() != null) ? (glyph.deadline() - tick) : 80L;
                double glyphHoriz = glyph != null
                        ? context.player().horizontalDistance(YangGlyphNavigator.center(glyph))
                        : 0.0;
                boolean urgentAirWarpReady = glyph != null
                        && !used
                        && glyphRem <= 65
                        && glyphHoriz > 3.5
                        && actions.canTeleportToGlyph(YangGlyphNavigator.center(glyph))
                        && actions.resolveGlyphWarpTarget(YangGlyphNavigator.center(glyph)) != null;
                boolean glyphLaserJump = (tick - lastJump >= 10)
                        && context.laserAtPlayerAltitude()
                        && !urgentAirWarpReady;
                if (glyphLaserJump && actions.canJumpNow()) lastJump = tick;
                navigator.update(glyph, context.player(), tick, !used, cfg.useWitherCloak, glyphLaserJump, actions);
            }
            case RADIATION_DEFENSE -> {
                boolean jumpReady = tick - lastJump >= 10;
                boolean bossVisible = actions.clearSight(context.boss());
                long radPhaseElapsed = radiationPhaseStartTick >= 0 ? Math.max(0L, tick - radiationPhaseStartTick) : 0L;
                long activeElapsed = radiationActiveSince >= 0 ? Math.max(0L, tick - radiationActiveSince) : 0L;
                double horizDist = context.player().horizontalDistance(context.boss());
                int flatExitThreshold = sawPreparingThisRound ? 2 : 7;
                if (radPhaseElapsed < 56) {
                    if (view.hp() != null && lastRadPrepHp != null) {
                        if (view.hp() < lastRadPrepHp) {
                            radPrepNoDamageTicks = 0;
                        } else if (activeLaser && (sawPreparingThisRound || radPhaseElapsed >= 10)) {
                            radPrepNoDamageTicks++;
                        }
                        lastRadPrepHp = view.hp();
                    } else if (view.hp() != null) {
                        lastRadPrepHp = view.hp();
                    }
                }
                boolean preLaserMeleeWindow = crimson
                        && !preLaserMeleeDoneThisRound
                        && !ragChanneling
                        && bossVisible
                        && view.shield() != Shield.ACTIVE
                        && horizDist <= 5.8
                        && ((!activeLaser && radPhaseElapsed < 48)
                                || (activeLaser
                                        && (!sawPreparingThisRound ? (radPhaseElapsed < 46 && radPrepNoDamageTicks < 7)
                                                : (activeElapsed < 6 && radPrepNoDamageTicks < flatExitThreshold))
                                        && (!context.laserAtPlayerAltitude() || (!sawPreparingThisRound && context.healthRatio() >= 0.65))));
                if (!preLaserMeleeWindow && ((activeLaser && (radPrepNoDamageTicks >= flatExitThreshold
                                || (sawPreparingThisRound ? activeElapsed >= 6 : radPhaseElapsed >= 42)
                                || (sawPreparingThisRound && context.laserAtPlayerAltitude())))
                        || radPhaseElapsed >= 48
                        || (crimson && activeLaser && horizDist > 5.8))) {
                    preLaserMeleeDoneThisRound = true;
                }
                if (preLaserMeleeWindow) {
                    double radAngle = actions.aim(context.boss());
                    double preEngage = (!activeLaser && radPhaseElapsed >= 24)
                            ? Math.clamp(engageDist + 0.55, 3.35, 3.75)
                            : Math.clamp(engageDist + 0.35, 3.15, 3.65);
                    double preBack = Math.max(2.55, preEngage - 0.65);
                    boolean adv = horizDist > preEngage + 0.15 && radAngle < 45;
                    boolean ret = !adv && actions.canBackpedalInMelee() && horizDist < preBack;
                    boolean preJump = jumpReady && activeLaser && context.laserAtPlayerAltitude();
                    actions.move(adv, ret, orbit || (horizDist < 2.05 && !actions.canBackpedalInMelee()), preJump);
                    if (preJump && actions.canJumpNow()) lastJump = tick;
                    if (!used) {
                        if (cfg.useSoulcry && tick >= nextSoulcry && actions.use(Item.KATANA)) {
                            nextSoulcry = tick + soulcryCd;
                        } else {
                            actions.attack(false);
                            lastGazeMeleeTick = tick;
                        }
                    }
                    return;
                }
                boolean ragReadyThisLaser = !ragChanneling
                        && !actions.hasForeignLaserNearby()
                        && actions.useRagnarockInLaser()
                        && tick >= nextRagnarock
                        && context.healthRatio() >= 0.42;
                boolean inRagWindow = !sawPreparingThisRound
                        ? ((preLaserMeleeDoneThisRound || (activeLaser && radPhaseElapsed >= 24))
                                && radPhaseElapsed >= (radShieldOverlap ? 5L : 18L)
                                && radPhaseElapsed <= 96)
                        : (activeLaser && preLaserMeleeDoneThisRound && activeElapsed <= 58L);
                boolean nearRagWindow = !sawPreparingThisRound
                        ? ((preLaserMeleeDoneThisRound || (activeLaser && radPhaseElapsed >= 18))
                                && radPhaseElapsed >= (radShieldOverlap ? 0L : 14L)
                                && radPhaseElapsed <= 96)
                        : (activeLaser && preLaserMeleeDoneThisRound && activeElapsed <= 58L);
                boolean postRagPrepWindow = !ragChanneling
                        && (crimson || actions.useRagnarockInLaser())
                        && ((activeLaser && sawPreparingThisRound) ? activeElapsed >= 95L : radPhaseElapsed >= (radShieldOverlap ? 114L : 118L));
                double ragMinDist = (activeLaser && sawPreparingThisRound) ? 4.8 : 5.0;
                boolean safeRagSpacing = !context.laserAtPlayerAltitude()
                        && !actions.recentlyDamaged()
                        && actions.safeToStartRagnarockLaser()
                        && horizDist <= 10.5
                        && horizDist >= ragMinDist;
                boolean wantRagnarockStart = ragReadyThisLaser && inRagWindow && safeRagSpacing;
                boolean holdOffForRagnarock = ragReadyThisLaser && nearRagWindow;
                holdingOffForRagnarock = holdOffForRagnarock;
                boolean allowLaserTerminator = !holdOffForRagnarock
                        && (!crimson || !activeLaser
                                || (sawPreparingThisRound ? activeElapsed >= 112L : radPhaseElapsed >= 114L));
                if (standAndJump) {
                    double radAngle = actions.aim(context.boss());
                    boolean windup = view.radiation() == Radiation.PREPARING && radPhaseElapsed < 40;
                    boolean closePrepEnd = crimson && !ragChanneling && radPhaseElapsed >= 134;
                    boolean tooInsideBoss = closePrepEnd
                            ? horizDist < 3.4
                            : horizDist < (ragReadyThisLaser ? 5.2 : 5.0);
                    boolean tooFarOutside = closePrepEnd
                            ? horizDist > 4.5
                            : horizDist > (ragReadyThisLaser ? 8.2 : (crimson ? 7.8 : 10.0));
                    boolean jump = jumpReady && (activeLaser || !windup) && context.laserAtPlayerAltitude();
                    boolean wantsRangedInLaser = !ragChanneling && !postRagPrepWindow
                            && (actions.useSoulWhipInLaser()
                                    || (allowLaserTerminator && view.shield() == Shield.ACTIVE && actions.useTerminatorForShield()));
                    boolean breakPhaseLockStrafe = activeLaser && jump && actions.shouldStrafeToBreakLaserPhaseLock();
                    if (breakPhaseLockStrafe) {
                        actions.orbitDirection(context.laserDirection());
                    }
                    actions.move(tooFarOutside && radAngle < 45, tooInsideBoss,
                            (!bossVisible && wantsRangedInLaser) || breakPhaseLockStrafe, jump);
                    if (jump) {
                        if (actions.canJumpNow()) lastJump = tick;
                    }
                    if (ragChanneling) {
                        actions.holdRagnarock();
                    } else if (!jump && !used && wantRagnarockStart) {
                        if (actions.use(Item.RAGNAROCK)) {
                            nextRagnarock = tick + 400L;
                        }
                    } else if (postRagPrepWindow) {
                        if (!jump && !used && actions.useWeirdTuba() && tick >= nextWeirdTuba
                                && context.healthRatio() >= 0.48 && actions.use(Item.WEIRD_TUBA)) {
                            nextWeirdTuba = tick + 402L;
                        } else if (!jump && !used && actions.useSwordOfBadHealth() && tick >= nextBadHealth
                                && context.healthRatio() >= 0.55 && actions.use(Item.BAD_HEALTH)) {
                            nextBadHealth = tick + 102L;
                        } else if (!jump && !used && cfg.useSoulcry && tick >= nextSoulcry
                                && actions.use(Item.KATANA)) {
                            nextSoulcry = tick + soulcryCd;
                        } else if (!jump && !used) {
                            if (view.shield() == Shield.ACTIVE && actions.useTerminatorForShield()
                                    && (view.hitsLeft() == null || view.hitsLeft() > 22)) {
                                actions.holdTerminator();
                            } else if (crimson) {
                                actions.holdKatana();
                            }
                        }
                    } else if (!jump && !used && allowLaserTerminator
                            && bossVisible && view.shield() == Shield.ACTIVE && actions.useTerminatorForShield()) {
                        if (horizDist >= 3.0 && horizDist <= 13.5 && tick >= nextTerminatorShot) {
                            if (tick >= nextSoulcry && actions.use(Item.KATANA)) {
                                nextSoulcry = tick + soulcryCd;
                                nextTerminatorShot = tick + 1;
                            } else if (actions.use(Item.TERMINATOR)) {
                                nextTerminatorShot = tick + 5 + (random.nextInt(5) == 0 ? 1 : 0);
                            }
                        }
                    } else if (!jump && !used && !holdOffForRagnarock
                            && bossVisible && actions.useSoulWhipInLaser() && horizDist <= 11.5) {
                        if (cfg.useSoulcry && tick >= nextSoulcry && actions.use(Item.KATANA)) {
                            nextSoulcry = tick + soulcryCd;
                            nextSoulWhip = Math.max(nextSoulWhip, tick + 1);
                        } else if (tick >= nextSoulWhip && actions.use(Item.SOUL_WHIP)) {
                            nextSoulWhip = tick + (actions.delegatesClickTiming() ? 1 : (2 + (random.nextInt(10) < 7 ? 1 : 0)));
                        }
                    } else if (!jump && !used && actions.isHoldingTeleport()) {
                        if (view.shield() == Shield.ACTIVE && actions.useTerminatorForShield()) {
                            actions.holdTerminator();
                        } else if (crimson) {
                            actions.holdKatana();
                        }
                    }
                } else {
                    actions.aim(context.boss());
                    boolean windup = view.radiation() == Radiation.PREPARING && radPhaseElapsed < 40;
                    boolean retreat = horizDist < 14;
                    actions.orbitDirection(-context.laserDirection());
                    boolean jump = jumpReady && !windup && context.laserAtPlayerAltitude();
                    actions.move(false, retreat, !windup || !retreat, jump);
                    if (jump) {
                        if (actions.canJumpNow()) lastJump = tick;
                    }
                    if (ragChanneling) {
                        actions.holdRagnarock();
                    } else if (!jump && !used && wantRagnarockStart) {
                        if (actions.use(Item.RAGNAROCK)) {
                            nextRagnarock = tick + 400L;
                        }
                    } else if (postRagPrepWindow) {
                        if (!jump && !used && actions.useWeirdTuba() && tick >= nextWeirdTuba
                                && context.healthRatio() >= 0.48 && actions.use(Item.WEIRD_TUBA)) {
                            nextWeirdTuba = tick + 402L;
                        } else if (!jump && !used && actions.useSwordOfBadHealth() && tick >= nextBadHealth
                                && context.healthRatio() >= 0.55 && actions.use(Item.BAD_HEALTH)) {
                            nextBadHealth = tick + 102L;
                        } else if (!jump && !used && cfg.useSoulcry && tick >= nextSoulcry
                                && actions.use(Item.KATANA)) {
                            nextSoulcry = tick + soulcryCd;
                        } else if (!jump && !used) {
                            if (view.shield() == Shield.ACTIVE && actions.useTerminatorForShield()
                                    && (view.hitsLeft() == null || view.hitsLeft() > 22)) {
                                actions.holdTerminator();
                            } else if (crimson) {
                                actions.holdKatana();
                            }
                        }
                    } else if (!jump && !used && allowLaserTerminator
                            && !windup && bossVisible && view.shield() == Shield.ACTIVE && actions.useTerminatorForShield()) {
                        if (horizDist >= 3.0 && horizDist <= 14.5 && tick >= nextTerminatorShot) {
                            if (tick >= nextSoulcry && actions.use(Item.KATANA)) {
                                nextSoulcry = tick + soulcryCd;
                                nextTerminatorShot = tick + 1;
                            } else if (actions.use(Item.TERMINATOR)) {
                                nextTerminatorShot = tick + 5 + (random.nextInt(5) == 0 ? 1 : 0);
                            }
                        }
                    } else if (!jump && !used && !holdOffForRagnarock
                            && !windup && bossVisible && actions.useSoulWhipInLaser() && horizDist <= 14.5) {
                        if (cfg.useSoulcry && tick >= nextSoulcry && actions.use(Item.KATANA)) {
                            nextSoulcry = tick + soulcryCd;
                            nextSoulWhip = Math.max(nextSoulWhip, tick + 1);
                        } else if (tick >= nextSoulWhip && actions.use(Item.SOUL_WHIP)) {
                            nextSoulWhip = tick + (actions.delegatesClickTiming() ? 1 : (2 + (random.nextInt(10) < 7 ? 1 : 0)));
                        }
                    } else if (!jump && !used && actions.isHoldingTeleport()) {
                        if (view.shield() == Shield.ACTIVE && actions.useTerminatorForShield()) {
                            actions.holdTerminator();
                        } else if (crimson) {
                            actions.holdKatana();
                        }
                    }
                }
            }
            case NUKEKUBI_GAZE -> {
                int gazeTargetTicks = cfg.gazeFocusTicks;
                Head selected = heads.stream().filter(value -> value.id().equals(head)).findFirst().orElse(null);
                boolean currentOccludedWithClearAlt = selected != null
                        && !actions.clearSight(selected.position())
                        && heads.stream().anyMatch(h -> !h.id().equals(head) && actions.clearSight(h.position()));
                boolean completedGaze = continuousGazeTicks >= Math.max(gazeTargetTicks, gazeDuration);
                boolean occludedTimeout = tick - headAcquiredTick >= 42 && continuousGazeTicks < 4;
                boolean switchedAfterFinish = (head != null && selected == null) || completedGaze;
                if (selected == null || currentOccludedWithClearAlt || completedGaze || occludedTimeout) {
                    UUID previous = head;
                    selected = heads.stream().filter(value -> !value.id().equals(previous)).findFirst().orElse(heads.getFirst());
                    head = selected.id();
                    headSince = tick;
                    headAcquiredTick = tick;
                    gazeDuration = 12 + random.nextInt(5);
                    continuousGazeTicks = 0;
                }
                double bossDist = context.player().horizontalDistance(context.boss());
                Position bossTorso = bossTorsoPosition(context);
                double bossHeadAngleDeg = angleBetweenRaysDeg(context.eye(), bossTorso, selected.position());
                double horizBossHeadDeg = horizontalAngleBetweenRaysDeg(context.eye(), bossTorso, selected.position());
                boolean bossAligned = bossDist <= 4.5
                        && (bossHeadAngleDeg <= 38.0 || (horizBossHeadDeg <= 32.0 && bossHeadAngleDeg <= 55.0));
                boolean lowVit = actions.needsDrainVitality();
                boolean floridReady = actions.canAffordFlorid();
                boolean emergencyDrain = !bossAligned && bossDist <= 4.2
                        && (lowVit || !floridReady) && context.healthRatio() < 0.50;
                boolean criticalDrain = !bossAligned && bossDist <= 4.5
                        && (lowVit || !floridReady) && context.healthRatio() < 0.34 && heads.size() < 3;
                boolean finishLowBoss = !bossAligned && bossDist <= 4.5
                        && view.hp() != null && view.hp() <= 8_000_000L
                        && view.shield() != Shield.ACTIVE && heads.size() < 3;
                boolean betweenHeadDrain = switchedAfterFinish && !bossAligned && bossDist <= 4.2
                        && (lowVit || context.healthRatio() < (crimson ? 0.94 : 0.88)
                                || tick - lastGazeMeleeTick >= (crimson ? 8 : 12));
                boolean preLockDrain = continuousGazeTicks == 0 && !bossAligned && bossDist <= 4.2
                        && (lowVit || !floridReady || (crimson && context.healthRatio() < 0.90))
                        && tick - lastGazeMeleeTick >= (crimson ? 8 : 10);
                if ((emergencyDrain || betweenHeadDrain || preLockDrain) && tick > gazeMeleeBurstUntilTick) {
                    gazeMeleeBurstUntilTick = tick + (emergencyDrain || betweenHeadDrain ? 7 : 6);
                }
                boolean weavingMeleeNow = !bossAligned && bossDist <= 4.5
                        && (criticalDrain || finishLowBoss || (bossDist <= 4.2 && tick <= gazeMeleeBurstUntilTick));
                actions.aim(weavingMeleeNow ? context.boss() : selected.position());
                double hx = selected.position().x() - context.player().x();
                double hz = selected.position().z() - context.player().z();
                double hLen = Math.hypot(hx, hz);
                double bhx = context.boss().x() - selected.position().x();
                double bhz = context.boss().z() - selected.position().z();
                double bhLen = Math.hypot(bhx, bhz);
                boolean gazeOrbitAlign = false;
                if (hLen > 0.5 && bhLen > 0.5) {
                    double ux = hx / hLen;
                    double uz = hz / hLen;
                    double lx = uz;
                    double lz = -ux;
                    double idealX = context.boss().x() + (bhx / bhLen) * 2.6;
                    double idealZ = context.boss().z() + (bhz / bhLen) * 2.6;
                    double needLeft = (idealX - context.player().x()) * lx + (idealZ - context.player().z()) * lz;
                    if (Math.abs(needLeft) > 0.85) {
                        actions.orbitDirection(needLeft > 0 ? -1 : 1);
                        gazeOrbitAlign = true;
                    }
                }
                boolean stepFwd = bossDist > (crimson ? 3.85 : 3.6) && horizBossHeadDeg < 55.0;
                boolean stepBack = !stepFwd && bossDist < (crimson ? 2.65 : 2.25)
                        && Math.abs(context.player().y() - context.boss().y()) < 1.8
                        && actions.canBackpedalInMelee();
                boolean foreignLaserJump = context.laserAtPlayerAltitude() && tick - lastJump >= 10 && actions.canJumpNow();
                if (foreignLaserJump) lastJump = tick;
                actions.move(stepFwd, stepBack, orbit || gazeOrbitAlign, foreignLaserJump);
                double angleDeg = Math.toDegrees(angularDistance(context, selected.position()));
                boolean clearSight = actions.clearSight(selected.position());
                if (angleDeg < 8.0 && clearSight) {
                    continuousGazeTicks++;
                } else if (!clearSight) {
                    continuousGazeTicks = 0;
                } else if (angleDeg > 10.0) {
                    continuousGazeTicks = Math.max(0, continuousGazeTicks - 2);
                }
                boolean canHitBossInGaze = bossAligned || weavingMeleeNow || (bossDist <= 3.5 && horizBossHeadDeg <= 45.0);
                if (!used) {
                    if (view.shield() != Shield.ACTIVE) {
                        if ((canHitBossInGaze || bossDist <= (crimson ? 6.5 : 5.5)) && tick >= nextSoulcry && actions.use(Item.KATANA)) {
                            nextSoulcry = tick + soulcryCd;
                        } else if (actions.useFireVeilDps() && context.healthRatio() >= 0.60
                                && !(crimson && actions.isRagnarockBuffActive())
                                && tick >= nextFireVeil && bossDist <= 4.5
                                && actions.use(Item.FIRE_VEIL)) {
                            nextFireVeil = tick + 102 + random.nextInt(9);
                        } else if (canHitBossInGaze) {
                            actions.attack(false);
                            lastGazeMeleeTick = tick;
                        }
                    } else if (canHitBossInGaze && shieldRound == view.shieldRounds() && tick >= nextShieldAttack) {
                        actions.attack(true);
                        lastGazeMeleeTick = tick;
                        nextShieldAttack = tick + (actions.delegatesClickTiming() ? 1 : 2);
                    }
                } else if (ragChanneling) {
                    actions.holdRagnarock();
                }
            }
            case HITSHIELD_BURST -> {
                if (shieldRound != view.shieldRounds()) {
                    shieldRound = view.shieldRounds();
                    nextShieldAttack = tick;
                    nextTerminatorShot = tick;
                    closeTerminatorTicks = 0;
                }
                boolean earlyCrimsonKatanaFinish = crimson
                        && view.shield() == Shield.ACTIVE
                        && context.healthRatio() >= 0.55
                        && view.hitsLeft() != null
                        && view.hitsLeft() <= (actions.terminatorHasExplosiveArrows() ? 16 : 22)
                        && (actions.isRagnarockBuffActive() || view.shieldRounds() >= 2);
                boolean termMode = actions.useTerminatorForShield()
                        && view.shield() == Shield.ACTIVE
                        && !earlyCrimsonKatanaFinish;
                terminatorActive = termMode;
                boolean useSummon = actions.useSummonsForShield();
                if (termMode) {
                    double safeMin = Math.clamp(cfg.terminatorSafeDistance, 2.2, 9.5);
                    boolean explosive = actions.terminatorHasExplosiveArrows();
                    double fireMin = explosive ? Math.max(2.0, safeMin - 0.65) : 0.0;
                    double safeMax = safeMin + 3.0;
                    double dist = context.player().horizontalDistance(context.boss());
                    boolean wallTrapped = actions.isWallTrapped();
                    if (!used && !ragChanneling && (view.hitsLeft() == null || view.hitsLeft() > 14)) {
                        if (actions.stepHitshieldAotvRetreat(dist, safeMin, wallTrapped, context.healthRatio())) {
                            closeTerminatorTicks = 0;
                            return;
                        }
                    } else {
                        actions.clearHitshieldAotvRetreat();
                    }
                    Position termTarget = cfg.terminatorAimFeet ? actions.bossFeet(context.boss()) : context.boss();
                    if (bossObstructed) {
                        termObstructedTicks++;
                    } else {
                        termObstructedTicks = 0;
                    }
                    boolean deferObstructedPath = bossObstructed
                            && crimson
                            && context.healthRatio() < 0.45
                            && dist <= 10.5
                            && termObstructedTicks < 8;
                    if (bossObstructed && !deferObstructedPath) {
                        actions.pathTo(context.boss());
                        closeTerminatorTicks = 0;
                    } else {
                        if (bossObstructed) {
                            actions.cancelPath();
                        }
                        double angle = actions.aim(termTarget);
                        boolean tooClose = explosive ? (dist < safeMin) : (dist < 2.5);
                        boolean tooFar = !deferObstructedPath && dist > safeMax;
                        boolean foreignLaserJump = context.laserAtPlayerAltitude() && tick - lastJump >= 10 && actions.canJumpNow();
                        if (foreignLaserJump) lastJump = tick;
                        actions.move(tooFar && angle < 45, tooClose, deferObstructedPath, foreignLaserJump);
                        boolean inDeadPocket = !deferObstructedPath && explosive && dist < fireMin
                                && ((crimson && context.healthRatio() < 0.42)
                                        ? (wallTrapped && dist <= 2.2)
                                        : (dist <= 3.1 || (wallTrapped && dist <= 3.9)));
                        if (inDeadPocket) {
                            closeTerminatorTicks++;
                        } else {
                            closeTerminatorTicks = 0;
                        }
                        if (used) {
                            if (ragChanneling) actions.holdRagnarock();
                            return;
                        }
                        if (tick >= nextSoulcry && (view.hitsLeft() == null || crimson || view.hitsLeft() > 15)
                                && actions.use(Item.KATANA)) {
                            nextSoulcry = tick + soulcryCd;
                            return;
                        }
                        if (!ragChanneling && actions.useWeirdTuba() && tick >= nextWeirdTuba
                                && context.healthRatio() >= 0.48 && actions.use(Item.WEIRD_TUBA)) {
                            nextWeirdTuba = tick + 402L;
                            return;
                        }
                        if (!ragChanneling && actions.useSwordOfBadHealth() && tick >= nextBadHealth
                                && context.healthRatio() >= 0.58
                                && (view.hitsLeft() == null || view.hitsLeft() <= 22)
                                && actions.use(Item.BAD_HEALTH)) {
                            nextBadHealth = tick + 102L;
                            return;
                        }
                        if (useSummon && summonsRound != shieldRound) {
                            if (preDeployedSummonsPending && tick - preDeployedSummonsTick <= 160 && view.shieldRounds() <= 1) {
                                summonsRound = shieldRound;
                                summonsDeployedThisFight = true;
                                preDeployedSummonsPending = false;
                            } else if (actions.use(Item.SUMMON)) {
                                summonsRound = shieldRound;
                                summonsDeployedThisFight = true;
                                return;
                            }
                        }
                        int pocketDelay = (dist <= 1.6 || context.healthRatio() < (crimson ? 0.60 : 0.40) || actions.needsDrainVitality()) ? 1
                                : ((dist <= 2.2 || context.healthRatio() < 0.55) ? 2 : 6);
                        // Fire Explosive Arrows smoothly from >= fireMin without twitching slots;
                        // weave Katana immediately when point-blank/low-HP or wall-trapped inside dead pocket.
                        if (inDeadPocket && closeTerminatorTicks >= pocketDelay && tick >= nextShieldAttack) {
                            actions.aim(context.boss());
                            actions.attack(true);
                            lastGazeMeleeTick = tick;
                            nextShieldAttack = tick + (actions.delegatesClickTiming() ? 1 : (2 + (random.nextInt(10) < 7 ? 1 : 0)));
                        } else {
                            actions.holdTerminator();
                            if (dist >= fireMin && angle < 28.0 && tick >= nextTerminatorShot) {
                                if (actions.use(Item.TERMINATOR)) {
                                    nextTerminatorShot = tick + 5 + (random.nextInt(5) == 0 ? 1 : 0);
                                }
                            }
                        }
                    }
                    return;
                }
                actions.clearHitshieldAotvRetreat();
                if (bossObstructed) {
                    actions.pathTo(context.boss());
                } else {
                    double angle = actions.aim(context.boss());
                    double bossDist = context.player().horizontalDistance(context.boss());
                    double verticalAboveBoss = context.player().y() - context.boss().y();
                    double dy = Math.abs(verticalAboveBoss);
                    boolean noFloridCrimson = crimson && !actions.canAffordFlorid();
                    if (!noFloridCrimson || context.healthRatio() >= 0.32
                            || (view.hp() != null && view.hp() <= 15_000_000L)
                            || (lowHpDpsRecovering && tick >= lowHpDpsRecoverUntilTick)) {
                        lowHpDpsRecovering = false;
                    } else if (!lowHpDpsRecovering && context.healthRatio() < 0.22) {
                        lowHpDpsRecovering = true;
                        lowHpDpsRecoverUntilTick = tick + 26L;
                    }
                    double effectiveEngage = crimson ? Math.clamp(engageDist + 0.35, 3.15, 3.65) : engageDist;
                    double backpedalDist = crimson ? Math.max(2.55, effectiveEngage - 0.65) : Math.max(2.05, effectiveEngage - 0.45);
                    if (noFloridCrimson && context.healthRatio() < 0.30) {
                        effectiveEngage = Math.max(effectiveEngage, 3.75);
                        backpedalDist = Math.max(backpedalDist, 3.25);
                    }
                    boolean canBack = actions.canBackpedalInMelee();
                    boolean elevatedAbove = verticalAboveBoss >= 1.8;
                    boolean advance = !lowHpDpsRecovering && (elevatedAbove
                            ? (bossDist > 0.65 && angle < 55)
                            : ((bossDist > effectiveEngage + 0.20 || (bossDist > effectiveEngage - 0.15 && dy > 2.4)) && angle < 45));
                    boolean retreat = lowHpDpsRecovering
                            ? (!elevatedAbove && dy < 2.2 && canBack && bossDist < 4.5)
                            : (!advance && !elevatedAbove && dy < 2.2
                                    && ((canBack && bossDist < backpedalDist) || bossDist < 0.75));
                    boolean forcedCloseStrafe = (lowHpDpsRecovering && !retreat && !elevatedAbove && dy < 2.2 && bossDist < 4.2)
                            || (crimson && !elevatedAbove && dy < 2.2 && bossDist < 2.05 && !canBack);
                    boolean foreignLaserJump = context.laserAtPlayerAltitude() && tick - lastJump >= 10 && actions.canJumpNow();
                    if (foreignLaserJump) lastJump = tick;
                    actions.move(advance, retreat, elevatedAbove ? false : (orbit || forcedCloseStrafe), foreignLaserJump);
                }
                if (used) {
                    if (ragChanneling) actions.holdRagnarock();
                    return;
                }
                if (tick >= nextSoulcry && actions.use(Item.KATANA)) {
                    nextSoulcry = tick + soulcryCd;
                    return;
                }
                if (!ragChanneling && actions.useWeirdTuba() && tick >= nextWeirdTuba
                        && context.healthRatio() >= 0.48 && actions.use(Item.WEIRD_TUBA)) {
                    nextWeirdTuba = tick + 402L;
                    return;
                }
                if (!ragChanneling && actions.useSwordOfBadHealth() && tick >= nextBadHealth
                        && context.healthRatio() >= 0.58
                        && (view.hitsLeft() == null || view.hitsLeft() <= 22)
                        && actions.use(Item.BAD_HEALTH)) {
                    nextBadHealth = tick + 102L;
                    return;
                }
                if (useSummon && summonsRound != shieldRound) {
                    if (preDeployedSummonsPending && tick - preDeployedSummonsTick <= 160 && view.shieldRounds() <= 1) {
                        summonsRound = shieldRound;
                        summonsDeployedThisFight = true;
                        preDeployedSummonsPending = false;
                    } else if (actions.use(Item.SUMMON)) {
                        summonsRound = shieldRound;
                        summonsDeployedThisFight = true;
                        return;
                    }
                }
                if (!bossObstructed && tick >= nextShieldAttack) {
                    actions.attack(true);
                    lastGazeMeleeTick = tick;
                    nextShieldAttack = tick + (actions.delegatesClickTiming() ? 1 : (2 + (random.nextInt(10) < 7 ? 1 : 0)));
                }
            }
            case DPS_ENGAGE -> {
                if (!justExitedHitshield && !postShieldMeleePending
                        && cfg.despawnSummonsAfterShield && summonsDeployedThisFight
                        && view.shield() == Shield.CLEARED && !used && actions.despawnSummons()) {
                    summonsDeployedThisFight = false;
                    return;
                }
                if (bossObstructed) {
                    actions.pathTo(context.boss());
                    if (!used && tick >= nextSoulcry && actions.use(Item.KATANA)) nextSoulcry = tick + soulcryCd;
                } else {
                    double angle = actions.aim(context.boss());
                    double bossDist = context.player().horizontalDistance(context.boss());
                    double verticalAboveBoss = context.player().y() - context.boss().y();
                    double dy = Math.abs(verticalAboveBoss);
                    boolean noFloridCrimson = crimson && !actions.canAffordFlorid();
                    if (!noFloridCrimson || context.healthRatio() >= 0.32
                            || (view.hp() != null && view.hp() <= 15_000_000L)
                            || (lowHpDpsRecovering && tick >= lowHpDpsRecoverUntilTick)) {
                        lowHpDpsRecovering = false;
                    } else if (!lowHpDpsRecovering && context.healthRatio() < 0.22) {
                        lowHpDpsRecovering = true;
                        lowHpDpsRecoverUntilTick = tick + 26L;
                    }
                    double effectiveEngage = crimson ? Math.clamp(engageDist + 0.35, 3.15, 3.65) : engageDist;
                    double backpedalDist = crimson ? Math.max(2.55, effectiveEngage - 0.65) : Math.max(2.05, effectiveEngage - 0.45);
                    if (noFloridCrimson && context.healthRatio() < 0.30) {
                        effectiveEngage = Math.max(effectiveEngage, 3.75);
                        backpedalDist = Math.max(backpedalDist, 3.25);
                    }
                    boolean canBack = actions.canBackpedalInMelee();
                    boolean elevatedAbove = verticalAboveBoss >= 1.8;
                    boolean advance = !lowHpDpsRecovering && (elevatedAbove
                            ? (bossDist > 0.65 && angle < 55)
                            : ((bossDist > effectiveEngage + 0.20 || (bossDist > effectiveEngage - 0.15 && dy > 2.4)) && angle < 45));
                    boolean retreat = lowHpDpsRecovering
                            ? (!elevatedAbove && dy < 2.2 && canBack && bossDist < 4.5)
                            : (!advance && !elevatedAbove && dy < 2.2
                                    && ((canBack && bossDist < backpedalDist) || bossDist < 0.75));
                    boolean forcedCloseStrafe = (lowHpDpsRecovering && !retreat && !elevatedAbove && dy < 2.2 && bossDist < 4.2)
                            || (crimson && !elevatedAbove && dy < 2.2 && bossDist < 2.05 && !canBack);
                    boolean foreignLaserJump = context.laserAtPlayerAltitude() && tick - lastJump >= 10 && actions.canJumpNow();
                    if (foreignLaserJump) lastJump = tick;
                    actions.move(advance, retreat, elevatedAbove ? false : (orbit || forcedCloseStrafe), foreignLaserJump);
                    if (ragChanneling) {
                        actions.holdRagnarock();
                    } else {
                        boolean castSoulcry = false;
                        if (!used && tick >= nextSoulcry && actions.use(Item.KATANA)) {
                            nextSoulcry = tick + soulcryCd;
                            castSoulcry = true;
                        }
                        boolean castWeirdTuba = false;
                        if (!used && !castSoulcry && !postShieldMeleePending && actions.useWeirdTuba()
                                && tick >= nextWeirdTuba && context.healthRatio() >= 0.48 && bossDist <= 6.5
                                && actions.use(Item.WEIRD_TUBA)) {
                            nextWeirdTuba = tick + 402L;
                            castWeirdTuba = true;
                        }
                        boolean castBadHealth = false;
                        if (!used && !castSoulcry && !castWeirdTuba && !postShieldMeleePending
                                && actions.useSwordOfBadHealth()
                                && tick >= nextBadHealth && context.healthRatio() >= 0.55 && bossDist <= 5.5
                                && actions.use(Item.BAD_HEALTH)) {
                            nextBadHealth = tick + 102L;
                            castBadHealth = true;
                        }
                        boolean skipVeilForPhaseSkip = postShieldMeleePending
                                || (crimson && (actions.isRagnarockBuffActive() || nearPhaseThreshold(view.hp())));
                        if (!used && !castSoulcry && !castWeirdTuba && !castBadHealth && !skipVeilForPhaseSkip
                                && actions.useFireVeilDps() && context.healthRatio() >= 0.60 && bossDist <= 4.5
                                && tick >= nextFireVeil && actions.use(Item.FIRE_VEIL)) {
                            nextFireVeil = tick + 102 + random.nextInt(9);
                        } else if (!used && !castWeirdTuba && !castBadHealth) {
                            actions.attack(false);
                            lastGazeMeleeTick = tick;
                            if (!castSoulcry) {
                                postShieldMeleePending = false;
                            }
                        }
                    }
                }
            }
            case WAIT -> { }
        }
    }

    private static long estimateGlyphResolveTicks(Glyph glyph, Context context, Actions actions) {
        Position center = YangGlyphNavigator.center(glyph);
        double horiz = context.player().horizontalDistance(center);
        if (actions.canTeleportToGlyph(center) && actions.resolveGlyphWarpTarget(center) != null) {
            return 28L;
        }
        return 26L + (long) Math.ceil(horiz / 0.22);
    }

    private static boolean nearPhaseThreshold(Long hp) {
        if (hp == null || hp <= 0L) return false;
        if (hp <= 45_000_000L) return true;
        long[] gates = { 175_000_000L, 140_000_000L, 105_000_000L, 70_000_000L, 35_000_000L };
        for (long gate : gates) {
            if (hp >= gate && hp <= gate + 35_000_000L) {
                return true;
            }
        }
        return false;
    }

    private static Position bossTorsoPosition(Context context) {
        double torsoY = context.boss().y() <= context.player().y() + 0.65
                ? context.boss().y() + 1.35
                : context.boss().y();
        return new Position(context.boss().x(), torsoY, context.boss().z());
    }

    private static double horizontalAngleBetweenRaysDeg(Position origin, Position a, Position b) {
        double ax = a.x() - origin.x(), az = a.z() - origin.z();
        double bx = b.x() - origin.x(), bz = b.z() - origin.z();
        double al = Math.hypot(ax, az), bl = Math.hypot(bx, bz);
        if (al < 1e-6 || bl < 1e-6) return 0.0;
        double dot = (ax * bx + az * bz) / (al * bl);
        return Math.toDegrees(Math.acos(Math.clamp(dot, -1.0, 1.0)));
    }

    private static double angleBetweenRaysDeg(Position origin, Position a, Position b) {
        double ax = a.x() - origin.x(), ay = a.y() - origin.y(), az = a.z() - origin.z();
        double bx = b.x() - origin.x(), by = b.y() - origin.y(), bz = b.z() - origin.z();
        double al = Math.sqrt(ax * ax + ay * ay + az * az);
        double bl = Math.sqrt(bx * bx + by * by + bz * bz);
        if (al < 1e-6 || bl < 1e-6) return 180.0;
        double dot = (ax * bx + ay * by + az * bz) / (al * bl);
        return Math.toDegrees(Math.acos(Math.clamp(dot, -1.0, 1.0)));
    }

    private static double angularDistance(Context context, Position target) {
        double dx = target.x() - context.eye().x(), dy = target.y() - context.eye().y(), dz = target.z() - context.eye().z();
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length == 0) return 0;
        double yaw = Math.toRadians(context.yaw()), pitch = Math.toRadians(context.pitch());
        double dot = (-Math.sin(yaw) * Math.cos(pitch) * dx - Math.sin(pitch) * dy + Math.cos(yaw) * Math.cos(pitch) * dz) / length;
        return Math.acos(Math.clamp(dot, -1, 1));
    }
}
