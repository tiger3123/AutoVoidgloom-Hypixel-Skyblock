package local.voidgloom.combat;

import local.voidgloom.core.FightTracker.Glyph;
import local.voidgloom.core.Frame.Position;
import local.voidgloom.combat.SurvivalController.Item;

/** Beacon coordinates come from confirmed landing block changes in ClientSampler. */
public final class YangGlyphNavigator {
    public interface Actions extends SurvivalController.Actions {
        double aim(Position position);
        boolean clearSight(Position position);
        void move(boolean forward, boolean retreat, boolean orbit, boolean jump);
        void pathTo(Position position);
        void cancelPath();
        default boolean canTeleportToGlyph(Position destination) { return true; }
        default boolean glyphDirectWalkClear(Position destination) { return true; }
        default boolean shouldHoldForLaserSafeWarp(Position destination, long ticksRemaining) { return false; }
        default boolean shouldBackOutOfLaserHub() { return false; }
        default boolean isGlyphShiftPrimed() { return false; }
        default Position resolveGlyphWarpTarget(Position destination) {
            Position sight = new Position(destination.x(), destination.y() + 0.4, destination.z());
            return (clearSight(sight) && clearSight(destination)) ? destination : null;
        }
        default void prepareGlyphWarp(Position destination) { }
        default boolean isGlyphWarpInFlight(long tick) { return false; }
        default boolean allowEarlyGlyphRewarp(long tick) { return false; }
        default boolean isGlyphBlockStillPresent(Position blockPos) { return false; }
        default boolean glyphWarpAimReady(Position destination, double angleDeg) { return angleDeg < 14.0; }
        default void pathToGlyph(Position destination, boolean laserJump) {
            move(false, false, false, laserJump);
            pathTo(destination);
        }
    }
    private long nextWarp;
    private java.util.UUID lastGlyphId;
    private int warpAimStallTicks;
    private int holdSafeWarpTicks;

    public void reset() {
        nextWarp = 0;
        lastGlyphId = null;
        warpAimStallTicks = 0;
        holdSafeWarpTicks = 0;
    }

    public static Position center(Glyph glyph) {
        Position p = glyph.position();
        return new Position(p.x() + 0.5, p.y() + 0.5, p.z() + 0.5);
    }

    public boolean emergency(Glyph glyph, Position player, long tick) {
        int deadline = local.voidgloom.config.ModConfig.getInstance().cloakDeadlineTicks;
        return glyph.deadline() != null && glyph.deadline() - tick < deadline && player.distance(center(glyph)) > 2;
    }

    public void update(Glyph glyph, Position player, long tick, Actions actions) {
        update(glyph, player, tick, true, true, false, actions);
    }

    public void update(Glyph glyph, Position player, long tick, boolean allowWarp, Actions actions) {
        update(glyph, player, tick, allowWarp, true, false, actions);
    }

    public void update(Glyph glyph, Position player, long tick, boolean allowWarp, boolean hasCloak, Actions actions) {
        update(glyph, player, tick, allowWarp, hasCloak, false, actions);
    }

    public void update(Glyph glyph, Position player, long tick, boolean allowWarp, boolean hasCloak,
                       boolean laserJump, Actions actions) {
        if (!java.util.Objects.equals(lastGlyphId, glyph.id())) {
            lastGlyphId = glyph.id();
            warpAimStallTicks = 0;
            holdSafeWarpTicks = 0;
        }
        Position destination = center(glyph);
        double horiz = player.horizontalDistance(destination);
        double dy = Math.abs(destination.y() - (player.y() + 0.5));
        boolean liveBeacon = actions.isGlyphBlockStillPresent(glyph.position());
        boolean elevatedBeacon = glyph.position().y() >= player.y() + 0.65;
        boolean closeTouchArrival = (horiz <= 0.55 && dy <= 0.85)
                || (liveBeacon && horiz <= 1.25 && Math.abs(glyph.position().y() - player.y()) <= 1.15);
        Position warpTarget = (horiz > 2.6 || (elevatedBeacon && horiz > 1.15))
                ? actions.resolveGlyphWarpTarget(destination)
                : destination;
        Position lookTarget = horiz <= 2.6
                ? new Position(destination.x(), glyph.position().y() + 0.15, destination.z())
                : (warpTarget != null ? warpTarget : destination);
        if (closeTouchArrival) {
            warpAimStallTicks = 0;
            holdSafeWarpTicks = 0;
            actions.cancelPath();
            actions.aim(lookTarget);
            actions.move(false, false, false, laserJump);
            return;
        }
        if (actions.isGlyphWarpInFlight(tick)) {
            actions.cancelPath();
            actions.aim(lookTarget);
            actions.move(false, false, false, laserJump);
            return;
        }
        long ticksRemaining = glyph.deadline() != null ? (glyph.deadline() - tick) : 80L;
        boolean directSight = warpTarget != null;
        if (!directSight) {
            actions.pathToGlyph(destination, laserJump);
            return;
        }
        double warpDist = (elevatedBeacon && warpTarget != null) ? 1.15 : (hasCloak ? 3.5 : 2.5);
        boolean inWarpRange = player.distance(destination) > warpDist
                && (tick >= nextWarp || actions.allowEarlyGlyphRewarp(tick));
        boolean canWarpRange = allowWarp && inWarpRange;
        boolean tpAllowedNow = canWarpRange && actions.canTeleportToGlyph(destination);
        boolean holdForSafeWarp = inWarpRange
                && (!allowWarp || !actions.canTeleportToGlyph(destination))
                && actions.shouldHoldForLaserSafeWarp(destination, ticksRemaining)
                && (!allowWarp || holdSafeWarpTicks < 8);
        if (holdForSafeWarp) {
            if (allowWarp) {
                holdSafeWarpTicks++;
                if (!laserJump) {
                    actions.prepareGlyphWarp(lookTarget);
                }
            }
            actions.cancelPath();
            actions.aim(lookTarget);
            boolean backOutHub = actions.shouldBackOutOfLaserHub();
            actions.move(false, backOutHub, false, laserJump);
            return;
        }
        if (!tpAllowedNow && horiz > 1.8 && !actions.glyphDirectWalkClear(destination)) {
            actions.pathToGlyph(destination, laserJump);
            return;
        }
        boolean urgentWarpPriority = tpAllowedNow && ticksRemaining <= 65 && horiz > 3.5;
        boolean suppressJumpForWarp = laserJump && urgentWarpPriority && !actions.isGlyphShiftPrimed();
        boolean effectiveLaserJump = laserJump && !urgentWarpPriority;
        actions.cancelPath();
        double angle = actions.aim(lookTarget);
        boolean teleported = false;
        boolean warpReadyThisTick = !laserJump || actions.isGlyphShiftPrimed() || urgentWarpPriority;
        if (tpAllowedNow && warpReadyThisTick && actions.glyphWarpAimReady(warpTarget, angle) && actions.use(Item.TELEPORT)) {
            nextWarp = tick + 20;
            warpAimStallTicks = 0;
            teleported = true;
        }
        if (tpAllowedNow && !teleported && (!laserJump || urgentWarpPriority)
                && horiz > (elevatedBeacon ? 1.5 : 3.2) && ticksRemaining >= 24 && ++warpAimStallTicks <= 5) {
            actions.prepareGlyphWarp(lookTarget);
            actions.move(false, false, false, false);
            return;
        }
        if (tpAllowedNow && !teleported && warpAimStallTicks > 5 && horiz > 1.8 && !actions.glyphDirectWalkClear(destination)) {
            actions.pathToGlyph(destination, effectiveLaserJump);
            return;
        }
        if (tpAllowedNow && !teleported && (!laserJump || urgentWarpPriority || suppressJumpForWarp) && angle <= 18.0) {
            actions.prepareGlyphWarp(lookTarget);
        }
        boolean waitingForWarp = liveBeacon && elevatedBeacon && warpTarget != null && ticksRemaining >= 12;
        boolean stepUp = elevatedBeacon && horiz <= 1.75 && (!liveBeacon || (!tpAllowedNow && !waitingForWarp));
        actions.move(angle < 65 || horiz <= 2.6, false, false, effectiveLaserJump || stepUp);
    }
}
