package local.voidgloom.combat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import local.voidgloom.core.Frame.Position;

/**
 * Per-beam Guardian laser detector and exact-tick jump-timing calculator.
 * Filters beams to player-body altitude, clusters stacked vertical beams into spokes
 * rotating around the boss, measures signed angular velocity per spoke, and requests
 * a jump strictly when an approaching spoke enters the calibrated lead window.
 */
public final class LaserDodgeCalculator {
    public record BeamSegment(UUID id, Position a, Position b) { }

    public record Result(
            boolean shouldJump,
            boolean hasLiveBeams,
            int sweepDirection,
            double minTicksToImpact,
            int spokeCount) { }

    private record SpokeRay(
            String key,
            double angleDeg,
            double reach,
            boolean lethalAltitude,
            double hDist,
            double omegaDegPerTick,
            boolean hasOmega) { }

    private static final class SpokeCluster {
        final double anchorAngle;
        double sinSum;
        double cosSum;
        double maxReach;
        double minHDist = Double.POSITIVE_INFINITY;
        boolean lethal;
        double omegaSum;
        int omegaCount;

        SpokeCluster(SpokeRay first) {
            this.anchorAngle = first.angleDeg();
            add(first);
        }

        void add(SpokeRay ray) {
            double rad = Math.toRadians(ray.angleDeg());
            sinSum += Math.sin(rad);
            cosSum += Math.cos(rad);
            maxReach = Math.max(maxReach, ray.reach());
            minHDist = Math.min(minHDist, ray.hDist());
            lethal |= ray.lethalAltitude();
            if (ray.hasOmega()) {
                omegaSum += ray.omegaDegPerTick();
                omegaCount++;
            }
        }

        double meanAngle() {
            return Math.toDegrees(Math.atan2(sinSum, cosSum));
        }

        double meanOmega(double fallbackOmega) {
            return omegaCount > 0 ? (omegaSum / omegaCount) : fallbackOmega;
        }
    }

    private record SpokeHistory(double angle, long evalTick, double lastValidOmega) { }
    private final Map<String, SpokeHistory> previousSpokeAngles = new HashMap<>();
    private long evalCounter;
    private double smoothedOmega;
    private int emptyEvalStreak;

    public void reset() {
        previousSpokeAngles.clear();
        evalCounter = 0;
        smoothedOmega = 0.0;
        emptyEvalStreak = 0;
    }

    public Result evaluate(
            Position playerPos,
            Position bossPos,
            int jumpBoostAmplifier,
            double laserOffsetTicks,
            double fallbackBossYawRate,
            List<BeamSegment> beams) {
        evalCounter++;
        int fallbackDir = fallbackBossYawRate < 0 ? -1 : 1;
        if (playerPos == null || bossPos == null || beams == null || beams.isEmpty()) {
            emptyEvalStreak++;
            if (emptyEvalStreak > 6) {
                previousSpokeAngles.clear();
                smoothedOmega = 0.0;
            }
            return new Result(false, false, fallbackDir, Double.POSITIVE_INFINITY, 0);
        }
        emptyEvalStreak = 0;

        double playerHorizDist = Math.hypot(playerPos.x() - bossPos.x(), playerPos.z() - bossPos.z());
        List<SpokeRay> rays = new ArrayList<>(beams.size() * 2);
        Set<String> seenKeys = new HashSet<>();
        double globalOmegaSum = 0.0;
        int globalOmegaCount = 0;

        for (BeamSegment seg : beams) {
            if (seg == null || seg.id() == null || seg.a() == null || seg.b() == null) continue;
            Position a = seg.a();
            Position b = seg.b();
            double abx = b.x() - a.x();
            double abz = b.z() - a.z();
            double abLenSq = abx * abx + abz * abz;
            double t = abLenSq < 1e-4
                    ? 0.0
                    : Math.clamp(((playerPos.x() - a.x()) * abx + (playerPos.z() - a.z()) * abz) / abLenSq, 0.0, 1.0);
            double cx = a.x() + abx * t;
            double cy = a.y() + (b.y() - a.y()) * t;
            double cz = a.z() + abz * t;
            double hDist = Math.hypot(playerPos.x() - cx, playerPos.z() - cz);
            double rA = Math.hypot(a.x() - bossPos.x(), a.z() - bossPos.z());
            double rB = Math.hypot(b.x() - bossPos.x(), b.z() - bossPos.z());
            double radialS = Math.abs(rB - rA) < 1e-3
                    ? 0.5
                    : Math.clamp((playerHorizDist - rA) / (rB - rA), 0.0, 1.0);
            double radialCy = a.y() + (b.y() - a.y()) * radialS;
            boolean lethal = (cy >= playerPos.y() - 0.55 && cy <= playerPos.y() + 2.25)
                    || (radialCy >= playerPos.y() - 0.55 && radialCy <= playerPos.y() + 2.25);

            for (int end = 0; end < 2; end++) {
                Position p = end == 0 ? a : b;
                double r = Math.hypot(p.x() - bossPos.x(), p.z() - bossPos.z());
                if (r <= 1.2) continue;
                double angle = Math.toDegrees(Math.atan2(p.z() - bossPos.z(), p.x() - bossPos.x()));
                String key = seg.id() + (end == 0 ? ":a" : ":b");
                seenKeys.add(key);
                SpokeHistory prev = previousSpokeAngles.get(key);
                double omega = 0.0;
                boolean hasOmega = false;
                if (prev == null) {
                    previousSpokeAngles.put(key, new SpokeHistory(angle, evalCounter, 0.0));
                } else {
                    double rawDelta = wrapDeg(angle - prev.angle());
                    long dt = Math.max(1L, evalCounter - prev.evalTick());
                    double perTick = rawDelta / dt;
                    if (Math.abs(rawDelta) >= 0.20 && Math.abs(perTick) >= 0.20 && Math.abs(perTick) <= 18.0) {
                        omega = perTick;
                        hasOmega = true;
                        globalOmegaSum += perTick;
                        globalOmegaCount++;
                        previousSpokeAngles.put(key, new SpokeHistory(angle, evalCounter, perTick));
                    } else if (Math.abs(rawDelta) < 0.20 && Math.abs(prev.lastValidOmega()) >= 0.20) {
                        // Preserve measured angular velocity across duplicate client ticks between server packets.
                        omega = prev.lastValidOmega();
                        hasOmega = true;
                        globalOmegaSum += omega;
                        globalOmegaCount++;
                    } else {
                        previousSpokeAngles.put(key, new SpokeHistory(angle, evalCounter, prev.lastValidOmega()));
                    }
                }
                rays.add(new SpokeRay(key, angle, r, lethal, hDist, omega, hasOmega));
            }
        }

        previousSpokeAngles.keySet().retainAll(seenKeys);
        if (rays.isEmpty()) {
            return new Result(false, true, fallbackDir, Double.POSITIVE_INFINITY, 0);
        }

        if (globalOmegaCount > 0) {
            double observedMean = globalOmegaSum / globalOmegaCount;
            smoothedOmega = Math.abs(smoothedOmega) < 1e-4 ? observedMean : (0.65 * smoothedOmega + 0.35 * observedMean);
        }
        double fallbackOmega = Math.abs(smoothedOmega) >= 0.25
                ? smoothedOmega
                : (Math.abs(fallbackBossYawRate) >= 0.25 ? fallbackBossYawRate : 0.0);

        List<SpokeCluster> clusters = new ArrayList<>(4);
        for (SpokeRay ray : rays) {
            SpokeCluster match = null;
            for (SpokeCluster cluster : clusters) {
                if (Math.abs(wrapDeg(ray.angleDeg() - cluster.anchorAngle)) <= 10.0) {
                    match = cluster;
                    break;
                }
            }
            if (match == null) {
                clusters.add(new SpokeCluster(ray));
            } else {
                match.add(ray);
            }
        }

        double playerBearing = Math.toDegrees(Math.atan2(playerPos.z() - bossPos.z(), playerPos.x() - bossPos.x()));
        double hitboxHalfDeg = playerHorizDist < 5.2
                ? Math.toDegrees(Math.atan2(0.42, Math.max(1.2, playerHorizDist)))
                : 0.0;
        double baseLead = jumpBoostAmplifier >= 2 ? 13.5 : (jumpBoostAmplifier >= 0 ? 11.0 : 6.0);
        double leadTicks = Math.clamp(baseLead + laserOffsetTicks, 2.0, 20.0);

        boolean shouldJump = false;
        double minTicksToImpact = Double.POSITIVE_INFINITY;
        for (SpokeCluster cluster : clusters) {
            if (!cluster.lethal || cluster.maxReach < playerHorizDist - 0.8) {
                continue;
            }
            double signedDiff = wrapDeg(playerBearing - cluster.meanAngle());
            double omega = cluster.meanOmega(fallbackOmega);

            if (cluster.minHDist < 0.95 && Math.abs(signedDiff) <= Math.max(3.5, hitboxHalfDeg + 1.5)) {
                // Direct contact: jump immediately unless clearly moving away past the center.
                if (Math.abs(omega) < 0.25 || signedDiff * omega >= 0 || Math.abs(signedDiff) <= 1.5) {
                    shouldJump = true;
                    minTicksToImpact = Math.min(minTicksToImpact, 0.0);
                    continue;
                }
            }

            if (Math.abs(omega) >= 0.25) {
                // Ignore spokes that already swept past the player.
                if (signedDiff * omega < 0 && Math.abs(signedDiff) > 2.2) {
                    continue;
                }
                if (signedDiff * omega >= 0 && Math.abs(signedDiff) <= Math.max(56.0, 56.0 + hitboxHalfDeg)) {
                    double effectiveOmega = Math.max(Math.abs(omega), 3.2);
                    double edgeDiff = Math.max(0.0, Math.abs(signedDiff) - hitboxHalfDeg);
                    double ticksToImpact = edgeDiff / effectiveOmega;
                    minTicksToImpact = Math.min(minTicksToImpact, ticksToImpact);
                    if (ticksToImpact <= leadTicks) {
                        shouldJump = true;
                    }
                }
            } else if (cluster.minHDist < 1.35 || Math.abs(signedDiff) <= 14.0) {
                shouldJump = true;
                minTicksToImpact = Math.min(minTicksToImpact, 0.0);
            }
        }

        int sweepDir = Math.abs(fallbackOmega) >= 0.25 ? (fallbackOmega < 0 ? -1 : 1) : fallbackDir;
        return new Result(shouldJump, true, sweepDir, minTicksToImpact, clusters.size());
    }

    /**
     * Checks whether a candidate landing position (such as a Yang Glyph beacon) is clear of
     * active Guardian laser beams and won't be swept within {@code horizonTicks}.
     */
    public boolean isPositionLaserSafe(
            Position targetPos,
            Position bossPos,
            double horizonTicks,
            List<BeamSegment> beams) {
        if (targetPos == null) return false;
        if (beams == null || beams.isEmpty()) return true;
        double targetDist = bossPos == null ? 0.0 : Math.hypot(targetPos.x() - bossPos.x(), targetPos.z() - bossPos.z());
        double targetBearing = bossPos == null ? 0.0 : Math.toDegrees(Math.atan2(targetPos.z() - bossPos.z(), targetPos.x() - bossPos.x()));
        double lookaheadTicks = Math.max(2.5, horizonTicks);
        for (BeamSegment seg : beams) {
            if (seg == null || seg.a() == null || seg.b() == null) continue;
            Position a = seg.a();
            Position b = seg.b();
            double abx = b.x() - a.x();
            double abz = b.z() - a.z();
            double abLenSq = abx * abx + abz * abz;
            double t = abLenSq < 1e-4
                    ? 0.0
                    : Math.clamp(((targetPos.x() - a.x()) * abx + (targetPos.z() - a.z()) * abz) / abLenSq, 0.0, 1.0);
            double cx = a.x() + abx * t;
            double cy = a.y() + (b.y() - a.y()) * t;
            double cz = a.z() + abz * t;
            double hDist = Math.hypot(targetPos.x() - cx, targetPos.z() - cz);
            boolean lethalAlt = cy >= targetPos.y() - 0.90 && cy <= targetPos.y() + 2.50;
            if (!lethalAlt) continue;
            if (hDist < 1.15) return false;
            if (bossPos != null) {
                for (int end = 0; end < 2; end++) {
                    Position p = end == 0 ? a : b;
                    double r = Math.hypot(p.x() - bossPos.x(), p.z() - bossPos.z());
                    if (r <= 1.2 || r + 0.8 < targetDist) continue;
                    double angle = Math.toDegrees(Math.atan2(p.z() - bossPos.z(), p.x() - bossPos.x()));
                    double diff = wrapDeg(targetBearing - angle);
                    SpokeHistory prev = seg.id() == null ? null : previousSpokeAngles.get(seg.id() + (end == 0 ? ":a" : ":b"));
                    double omega = prev == null ? smoothedOmega
                            : (Math.abs(prev.lastValidOmega()) >= 0.25 ? prev.lastValidOmega() : smoothedOmega);
                    if (Math.abs(omega) >= 0.25) {
                        if (diff * omega < 0 && Math.abs(diff) > 3.0) {
                            continue;
                        }
                        if (Math.abs(diff) <= 8.0
                                || (diff * omega >= 0 && Math.abs(diff) / Math.max(Math.abs(omega), 3.0) <= lookaheadTicks)) {
                            return false;
                        }
                    } else if (Math.abs(diff) <= 9.0) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static double wrapDeg(double deg) {
        double wrapped = Math.IEEEremainder(deg, 360.0);
        if (wrapped <= -180.0) wrapped += 360.0;
        if (wrapped > 180.0) wrapped -= 360.0;
        return wrapped;
    }
}
