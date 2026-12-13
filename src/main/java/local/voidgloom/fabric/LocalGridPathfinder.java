package local.voidgloom.fabric;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

import local.voidgloom.combat.LaserDodgeCalculator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Lightweight 3D grid A* pathfinder over client chunk collision shapes.
 * Used for Void Sepulture obstacles whenever Baritone is absent or returns no path segment,
 * preventing straight-line wall grinding against blocks, pillars, and 1-block ledges.
 */
public final class LocalGridPathfinder {
    private static final int MAX_SEARCH_MARGIN = 24;
    private static final int[] DX = { 1, -1, 0, 0, 1, 1, -1, -1 };
    private static final int[] DZ = { 0, 0, 1, -1, 1, -1, 1, -1 };

    private LocalGridPathfinder() { }

    private record Node(BlockPos pos, double g, double f) { }

    public static BlockPos groundedStart(Level level, BlockPos rawStart) {
        if (level == null || rawStart == null) return rawStart;
        if (isStandable(level, rawStart)) return rawStart.immutable();
        if (hasSolidSupport(level, rawStart) && isStandable(level, rawStart.above())) {
            return rawStart.above().immutable();
        }
        for (int dy = -1; dy >= -6; dy--) {
            BlockPos cand = rawStart.offset(0, dy, 0);
            if (isStandable(level, cand)) return cand.immutable();
        }
        BlockPos above = rawStart.above();
        if (isStandable(level, above)) return above.immutable();
        int[] neighborDys = { 0, -1, -2, -3, -4, 1 };
        for (int dy : neighborDys) {
            for (int dir = 0; dir < 4; dir++) {
                BlockPos cand = rawStart.offset(DX[dir], dy, DZ[dir]);
                if (isStandable(level, cand)) return cand.immutable();
            }
        }
        return rawStart.immutable();
    }

    public static List<BlockPos> findPath(Level level, BlockPos start, BlockPos goal, int goalRadius, int maxExpansions) {
        return findPath(level, start, goal, goalRadius, maxExpansions, true);
    }

    public static List<BlockPos> findPath(Level level, BlockPos start, BlockPos goal, int goalRadius,
                                          int maxExpansions, boolean allowPartial) {
        return findPath(level, start, goal, goalRadius, maxExpansions, allowPartial, null, 0.0, 0.0);
    }

    public static List<BlockPos> findPath(Level level, BlockPos start, BlockPos goal, int goalRadius,
                                          int maxExpansions, boolean allowPartial,
                                          BlockPos avoidCenter, double avoidRadius, double avoidPenalty) {
        return findPath(level, start, goal, goalRadius, maxExpansions, allowPartial,
                avoidCenter, avoidRadius, avoidPenalty, List.of());
    }

    public static BlockPos nearestStandableGoal(Level level, BlockPos rawGoal, int searchRadius) {
        if (level == null || rawGoal == null) return rawGoal;
        if (isStandable(level, rawGoal)) return rawGoal.immutable();
        int r = Math.clamp(searchRadius, 1, 4);
        BlockPos best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        Vec3 rawCenter = Vec3.atBottomCenterOf(rawGoal).add(0, 1.0, 0);
        int[] dys = { 0, -1, 1, -2 };
        for (int ox = -r; ox <= r; ox++) {
            for (int oz = -r; oz <= r; oz++) {
                int hSq = ox * ox + oz * oz;
                if (hSq > r * r) continue;
                for (int dy : dys) {
                    BlockPos cand = rawGoal.offset(ox, dy, oz);
                    if (cand.getY() <= 1 || !isStandable(level, cand)) continue;
                    // Never snap a goal across a solid wall barrier.
                    if (hSq > 1 || Math.abs(dy) > 1) {
                        Vec3 candCenter = Vec3.atBottomCenterOf(cand).add(0, 1.0, 0);
                        var hit = level.clip(new ClipContext(
                                candCenter, rawCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
                        if (hit != null && hit.getType() != HitResult.Type.MISS) {
                            if (hit instanceof net.minecraft.world.phys.BlockHitResult bhr
                                    && !bhr.getBlockPos().equals(rawGoal)
                                    && !bhr.getBlockPos().equals(rawGoal.above())) {
                                continue;
                            }
                        }
                    }
                    double score = hSq + Math.abs(dy) * 1.8;
                    if (score < bestScore) {
                        bestScore = score;
                        best = cand.immutable();
                    }
                }
            }
        }
        return best != null ? best : rawGoal.immutable();
    }

    public static List<BlockPos> findPath(Level level, BlockPos start, BlockPos goal, int goalRadius,
                                          int maxExpansions, boolean allowPartial,
                                          BlockPos avoidCenter, double avoidRadius, double avoidPenalty,
                                          List<LaserDodgeCalculator.BeamSegment> avoidBeams) {
        if (level == null || start == null || goal == null) return List.of();
        BlockPos startNode = groundedStart(level, start);
        int radius = Math.max(1, goalRadius);
        int budget = Math.clamp(maxExpansions, 64, 4000);
        boolean goalIsBeacon = level.getBlockState(goal).is(Blocks.BEACON);
        BlockPos fallbackGoal = (goalIsBeacon || isStandable(level, goal))
                ? goal
                : nearestStandableGoal(level, goal, 3);
        boolean goalHasFloor = goal.getY() > 2 && (hasFloorWithin(level, goal.getX(), goal.getY(), goal.getZ(), 2)
                || (fallbackGoal != null && fallbackGoal.getY() > 2
                        && hasFloorWithin(level, fallbackGoal.getX(), fallbackGoal.getY(), fallbackGoal.getZ(), 2)));
        boolean strictVerticalArrival = goalHasFloor && Math.abs(startNode.getY() - goal.getY()) >= 2;
        int maxGoalDy = strictVerticalArrival ? 1 : 2;
        if (horizDist(startNode, goal) <= radius && Math.abs(startNode.getY() - goal.getY()) <= maxGoalDy) {
            return List.of(startNode, goal);
        }

        int minX = Math.min(startNode.getX(), goal.getX()) - MAX_SEARCH_MARGIN;
        int maxX = Math.max(startNode.getX(), goal.getX()) + MAX_SEARCH_MARGIN;
        int minZ = Math.min(startNode.getZ(), goal.getZ()) - MAX_SEARCH_MARGIN;
        int maxZ = Math.max(startNode.getZ(), goal.getZ()) + MAX_SEARCH_MARGIN;
        int minY = Math.min(startNode.getY(), goal.getY()) - 10;
        int maxY = Math.max(startNode.getY(), goal.getY()) + 10;

        Map<BlockPos, BlockPos> parent = new HashMap<>(budget);
        Map<BlockPos, Double> bestG = new HashMap<>(budget);
        Map<BlockPos, Boolean> standableCache = new HashMap<>(Math.min(budget * 2, 4096));
        Map<BlockPos, Boolean> cliffCache = new HashMap<>(Math.min(budget, 2048));
        Map<BlockPos, Boolean> padNearCache = new HashMap<>(Math.min(budget, 2048));
        PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(Node::f));

        bestG.put(startNode, 0.0);
        double startH = heuristic(startNode, goal);
        open.add(new Node(startNode, 0.0, startH));

        BlockPos closestNode = startNode;
        double closestH = startH;
        int expanded = 0;

        while (!open.isEmpty() && expanded < budget) {
            Node current = open.poll();
            double recordedG = bestG.getOrDefault(current.pos(), Double.POSITIVE_INFINITY);
            if (current.g() > recordedG + 1e-6) continue;
            expanded++;

            BlockPos cur = current.pos();
            if (horizDist(cur, goal) <= radius && Math.abs(cur.getY() - goal.getY()) <= maxGoalDy) {
                return reconstruct(parent, cur);
            }

            double curH = heuristic(cur, goal);
            if (curH < closestH) {
                closestH = curH;
                closestNode = cur;
            }

            double curSurfaceY = surfaceY(level, cur);
            boolean curHeadroom2 = isPassable(level, cur.above(2));
            boolean curOnThinPerch = isThinPerchBlock(level, cur.below());
            boolean startElevatedPerch = cur.getY() > 2
                    && ((cur.equals(startNode) && isIsolatedElevatedStart(level, cur, goal))
                            || (cur.getY() - goal.getY() >= 2
                                    && cur.getY() == startNode.getY()
                                    && horizDist(cur, startNode) <= 2.5));
            boolean descendingToLowerGoal = goalHasFloor && cur.getY() > 2
                    && (cur.getY() - goal.getY() >= 2
                            || (startNode.getY() - goal.getY() >= 2 && cur.getY() > goal.getY()));
            int dropAllowance = descendingToLowerGoal
                    ? Math.clamp(Math.max(cur.getY(), startNode.getY()) - goal.getY() + 3, 5, 20)
                    : 8;
            int minDy = (curOnThinPerch || startElevatedPerch || descendingToLowerGoal) ? -dropAllowance : -3;

            for (int dir = 0; dir < 8; dir++) {
                int dx = DX[dir];
                int dz = DZ[dir];
                boolean diagonal = (dx != 0 && dz != 0);
                int nx = cur.getX() + dx;
                int nz = cur.getZ() + dz;
                if (nx < minX || nx > maxX || nz < minZ || nz > maxZ) continue;

                boolean queuedUpperOrFlat = false;
                for (int dy = 1; dy >= minDy; dy--) {
                    if (diagonal && dy > 0) continue; // Climb ledges squarely along cardinal axis
                    int ny = cur.getY() + dy;
                    if (ny < minY || ny > maxY || (dy < -3 && ny <= 1)) continue;
                    if (descendingToLowerGoal && !curOnThinPerch && !startElevatedPerch
                            && dy < -3 && ny < goal.getY() - 2) {
                        continue;
                    }
                    if (queuedUpperOrFlat && (!descendingToLowerGoal || dy > -2 || ny < goal.getY() - 2)) {
                        continue;
                    }
                    BlockPos next = new BlockPos(nx, ny, nz);
                    if (!standableCache.computeIfAbsent(next, p -> isStandable(level, p))) continue;
                    if (dy == 1) {
                        if (!curHeadroom2 || !isPassable(level, next.above())) continue;
                        if (surfaceY(level, next) - curSurfaceY > 1.15) continue;
                    } else if (dy < 0) {
                        if (!isColumnClearForDrop(level, cur, next)) continue;
                    }
                    if (diagonal) {
                        int yLow = cur.getY();
                        int yHigh = Math.max(cur.getY(), ny) + 1;
                        boolean blockedDiagonal = false;
                        for (int sy = yLow; sy <= yHigh; sy++) {
                            BlockPos sideA = new BlockPos(cur.getX() + dx, sy, cur.getZ());
                            BlockPos sideB = new BlockPos(cur.getX(), sy, cur.getZ() + dz);
                            if (!isPassable(level, sideA) || !isPassable(level, sideB)) {
                                blockedDiagonal = true;
                                break;
                            }
                        }
                        if (blockedDiagonal) {
                            continue;
                        }
                    }

                    boolean allowEdgeDescent = descendingToLowerGoal
                            && next.getY() <= cur.getY()
                            && next.getY() >= goal.getY() - 2;
                    double cliffPenalty = (!allowEdgeDescent && horizDist(next, goal) > 1.5
                            && cliffCache.computeIfAbsent(next, p -> isNearCliffEdge(level, p, 3))) ? 2.2 : 0.0;
                    double thinPerchPenalty = (!next.equals(goal) && isThinPerchBlock(level, next.below())) ? 8.0 : 0.0;
                    double teleportPadPenalty = (horizDist(next, goal) > 1.5
                            && padNearCache.computeIfAbsent(next, p -> isNearTeleportPad(level, p))) ? 12.0 : 0.0;
                    double hazardPenalty = 0.0;
                    if (avoidCenter != null && avoidRadius > 0.0 && avoidPenalty > 0.0 && horizDist(next, goal) > 1.5) {
                        double dAvoid = horizDist(next, avoidCenter);
                        if (dAvoid <= avoidRadius) {
                            hazardPenalty = avoidPenalty * (1.0 - dAvoid / (avoidRadius + 0.5));
                        }
                    }
                    double beamPenalty = 0.0;
                    if (avoidBeams != null && !avoidBeams.isEmpty() && horizDist(next, goal) > 1.5) {
                        double px = next.getX() + 0.5;
                        double py = next.getY();
                        double pz = next.getZ() + 0.5;
                        for (LaserDodgeCalculator.BeamSegment seg : avoidBeams) {
                            if (seg == null || seg.a() == null || seg.b() == null) continue;
                            double abx = seg.b().x() - seg.a().x();
                            double abz = seg.b().z() - seg.a().z();
                            double abLenSq = abx * abx + abz * abz;
                            double t = abLenSq < 1e-4
                                    ? 0.0
                                    : Math.clamp(((px - seg.a().x()) * abx + (pz - seg.a().z()) * abz) / abLenSq, 0.0, 1.0);
                            double cy = seg.a().y() + (seg.b().y() - seg.a().y()) * t;
                            if (cy < py - 0.85 || cy > py + 2.45) continue;
                            double dBeam = Math.hypot(px - (seg.a().x() + abx * t), pz - (seg.a().z() + abz * t));
                            if (dBeam <= 1.5) {
                                beamPenalty = Math.max(beamPenalty, 12.0 * (1.0 - dBeam / 1.75));
                            }
                        }
                    }
                    double verticalCost;
                    if (dy > 0) {
                        verticalCost = 0.7;
                    } else if (dy < 0) {
                        verticalCost = (allowEdgeDescent || (descendingToLowerGoal && ny >= goal.getY() - 2))
                                ? 0.30 * -dy
                                : (dy < -3 ? 4.5 + 1.1 * -dy : 0.4 * -dy);
                    } else {
                        verticalCost = 0.0;
                    }
                    double stepCost = (diagonal ? 1.414 : 1.0) + verticalCost
                            + cliffPenalty + thinPerchPenalty + teleportPadPenalty + hazardPenalty + beamPenalty;
                    double nextG = current.g() + stepCost;
                    if (nextG + 1e-6 < bestG.getOrDefault(next, Double.POSITIVE_INFINITY)) {
                        bestG.put(next, nextG);
                        parent.put(next, cur);
                        open.add(new Node(next, nextG, nextG + heuristic(next, goal)));
                    }
                    if (!descendingToLowerGoal || dy <= -2) {
                        break; // One valid surface height per column (or one lower drop target)
                    }
                    queuedUpperOrFlat = true;
                }
            }
        }

        if (allowPartial && !closestNode.equals(startNode) && closestH + 0.45 < startH) {
            if (open.isEmpty()) {
                boolean nearGoal = horizDist(closestNode, goal) <= Math.max(radius + 2.0, 3.5)
                        && Math.abs(closestNode.getY() - goal.getY()) <= 3;
                if (!nearGoal) {
                    return List.of();
                }
                Vec3 from = Vec3.atBottomCenterOf(closestNode).add(0, 1.15, 0);
                Vec3 to = Vec3.atBottomCenterOf(goal).add(0, 0.85, 0);
                var hit = level.clip(new ClipContext(
                        from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
                boolean clearOrGoal = hit == null
                        || hit.getType() == HitResult.Type.MISS
                        || (hit instanceof BlockHitResult bhr && bhr.getBlockPos().equals(goal));
                if (!clearOrGoal) {
                    return List.of();
                }
            }
            return reconstruct(parent, closestNode);
        }
        return List.of();
    }

    private static boolean isIsolatedElevatedStart(Level level, BlockPos cur, BlockPos goal) {
        if (level == null || cur == null || cur.getY() <= 2) return false;
        int shallowStandable = 0;
        int flatOrDownStandable = 0;
        for (int dir = 0; dir < 4; dir++) {
            int nx = cur.getX() + DX[dir];
            int nz = cur.getZ() + DZ[dir];
            for (int dy = 1; dy >= -3; dy--) {
                BlockPos next = new BlockPos(nx, cur.getY() + dy, nz);
                if (!isStandable(level, next)) continue;
                shallowStandable++;
                if (dy <= 0) flatOrDownStandable++;
                break;
            }
        }
        return shallowStandable == 0 || (goal != null && cur.getY() - goal.getY() >= 2 && flatOrDownStandable <= 1);
    }

    private static List<BlockPos> reconstruct(Map<BlockPos, BlockPos> parent, BlockPos end) {
        List<BlockPos> path = new ArrayList<>();
        BlockPos cur = end;
        while (cur != null) {
            path.add(cur);
            cur = parent.get(cur);
        }
        Collections.reverse(path);
        return path.size() >= 2 ? List.copyOf(path) : List.of();
    }

    private static double horizDist(BlockPos a, BlockPos b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    private static double heuristic(BlockPos a, BlockPos b) {
        double dx = Math.abs(a.getX() - b.getX());
        double dz = Math.abs(a.getZ() - b.getZ());
        double dy = Math.abs(a.getY() - b.getY());
        double min = Math.min(dx, dz);
        double max = Math.max(dx, dz);
        return (1.414 * min + (max - min) + dy * 1.15) * 1.05;
    }

    private static boolean isColumnClearForDrop(Level level, BlockPos from, BlockPos to) {
        int topY = Math.max(from.getY() + 1, to.getY() + 1);
        for (int y = to.getY(); y <= topY; y++) {
            BlockPos check = new BlockPos(to.getX(), y, to.getZ());
            if (y == to.getY() ? !isFeetWalkable(level, check) : !isPassable(level, check)) {
                return false;
            }
        }
        return true;
    }

    public static boolean isTeleportPadBlock(Level level, BlockPos pos) {
        if (level == null || pos == null) return false;
        BlockState state = level.getBlockState(pos);
        if (state == null || state.isAir()) return false;
        return state.is(Blocks.END_PORTAL_FRAME) || state.is(Blocks.END_PORTAL) || state.is(Blocks.NETHER_PORTAL);
    }

    public static boolean isTeleportPadColumn(Level level, BlockPos feet) {
        if (level == null || feet == null) return false;
        return isTeleportPadBlock(level, feet)
                || isTeleportPadBlock(level, feet.below())
                || isTeleportPadBlock(level, feet.below(2));
    }

    public static boolean isNearTeleportPad(Level level, BlockPos feet) {
        if (level == null || feet == null) return false;
        if (isTeleportPadColumn(level, feet)) return true;
        for (int i = 0; i < 4; i++) {
            if (isTeleportPadColumn(level, feet.offset(DX[i], 0, DZ[i]))) return true;
        }
        return false;
    }

    public static boolean isThinPerchBlock(Level level, BlockPos pos) {
        if (level == null || pos == null) return false;
        BlockState state = level.getBlockState(pos);
        if (state == null || state.isAir()) return false;
        if (state.getBlock() instanceof CrossCollisionBlock || state.getBlock() instanceof WallBlock) {
            return true;
        }
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape == null || shape.isEmpty()) return false;
        double spanX = shape.max(Direction.Axis.X) - shape.min(Direction.Axis.X);
        double spanZ = shape.max(Direction.Axis.Z) - shape.min(Direction.Axis.Z);
        return spanX <= 0.45 || spanZ <= 0.45;
    }

    private static boolean isStandable(Level level, BlockPos feet) {
        if (isTeleportPadColumn(level, feet)) return false;
        if (!hasSolidSupport(level, feet.below())) return false;
        if (!isFeetWalkable(level, feet) || !isPassable(level, feet.above())) return false;
        if (surfaceY(level, feet) > feet.getY() + 0.20 && !isPassable(level, feet.above(2))) {
            return false;
        }
        return true;
    }

    public static boolean hasFloorWithin(Level level, int x, int startY, int z, int maxDrop) {
        if (level == null) return false;
        for (int dy = 0; dy <= maxDrop; dy++) {
            int y = startY - dy;
            if (y < 0) return false;
            if (hasSolidSupport(level, new BlockPos(x, y, z))) return true;
        }
        return false;
    }

    public static boolean isNearCliffEdge(Level level, BlockPos feet, int maxSafeDrop) {
        if (level == null || feet == null) return false;
        int y = feet.getY() - 1;
        for (int i = 0; i < 4; i++) {
            int nx = feet.getX() + DX[i];
            int nz = feet.getZ() + DZ[i];
            if (!hasFloorWithin(level, nx, y, nz, maxSafeDrop)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasSolidSupport(Level level, BlockPos floor) {
        if (isTeleportPadBlock(level, floor)) return false;
        BlockState state = level.getBlockState(floor);
        if (state == null || state.isAir()) return false;
        VoxelShape shape = state.getCollisionShape(level, floor);
        return shape != null && !shape.isEmpty();
    }

    private static boolean isFeetWalkable(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state == null || state.isAir()) return true;
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape == null || shape.isEmpty()) return true;
        return shape.max(Direction.Axis.Y) <= 0.55;
    }

    private static boolean isPassable(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state == null || state.isAir()) return true;
        VoxelShape shape = state.getCollisionShape(level, pos);
        return shape == null || shape.isEmpty();
    }

    private static double surfaceY(Level level, BlockPos feet) {
        BlockState feetState = level.getBlockState(feet);
        if (feetState != null && !feetState.isAir()) {
            VoxelShape feetShape = feetState.getCollisionShape(level, feet);
            if (feetShape != null && !feetShape.isEmpty()) {
                return feet.getY() + feetShape.max(Direction.Axis.Y);
            }
        }
        BlockPos below = feet.below();
        BlockState belowState = level.getBlockState(below);
        if (belowState != null && !belowState.isAir()) {
            VoxelShape belowShape = belowState.getCollisionShape(level, below);
            if (belowShape != null && !belowShape.isEmpty()) {
                return below.getY() + belowShape.max(Direction.Axis.Y);
            }
        }
        return feet.getY();
    }
}
