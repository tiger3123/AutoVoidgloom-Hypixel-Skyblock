package local.voidgloom.fabric;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import local.voidgloom.core.FightTracker;
import local.voidgloom.core.Frame;
import local.voidgloom.core.Frame.Body;
import local.voidgloom.core.Frame.Label;
import local.voidgloom.core.Frame.LabelSource;
import local.voidgloom.core.Frame.Position;
import local.voidgloom.core.Frame.Signal;
import local.voidgloom.core.Frame.SignalKind;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display.TextDisplay;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

final class ClientSampler {
    private static final int RANGE = 64;
    private static final int RELEASE_WINDOW = 20;
    private static final int LOCAL_LANDING_WINDOW = 40;
    private static final Pattern HEAD_TEXTURE = Pattern.compile(
            "\"url\"\\s*:\\s*\"https?://textures\\.minecraft\\.net/texture/eb07594e2df273921a77c101d0bfdfa1115abed5b9b2029eb496ceba9bdbb4b3\"");

    private record Release(long tick, Position position) { }
    private record Flight(UUID id, long started, Position lastPosition, Map<BlockPos, Boolean> previousBlocks, long missingSince) { }
    private record Landing(BlockPos block, long expires) { }
    private record Marker(Position position, long firstSeen) { }
    private record ActiveBeam(Position origin, Position target) { }
    private record HeadTrack(Position lastPos, int settledTicks, boolean emitted, boolean foreignRejected) { }

    private UUID observedBoss;
    private Map<UUID, Body> previousBodies = Map.of();
    private final Map<UUID, Release> releases = new LinkedHashMap<>();
    private Map<UUID, Marker> previousMarkers = Map.of();
    private Map<UUID, HeadTrack> seenHeads = Map.of();
    private final Map<UUID, Landing> landings = new LinkedHashMap<>();
    private final Set<BlockPos> baselineBeacons = new HashSet<>();
    private boolean baselineCaptured;
    private Flight flight;
    private boolean guardianLasersActive;
    private long lastOwnBeaconActivityTick = -100L;
    private long lastBossBodySeenTick = -100L;

    Frame sample(ClientLevel level, LocalPlayer player, UUID session, long tick, UUID boss) {
        if (level == null || player == null || (player.position() != null && !isFiniteEntity(player))) {
            String safeName = (player != null && player.getGameProfile() != null && player.getGameProfile().name() != null)
                    ? player.getGameProfile().name()
                    : "Player";
            return new Frame(Frame.VERSION, session, tick, safeName, List.of(), List.of(), List.of());
        }
        if (!Objects.equals(boss, observedBoss)) {
            observedBoss = boss;
            seenHeads = Map.of();
            flight = null;
            landings.clear();
            baselineBeacons.clear();
            baselineCaptured = false;
            guardianLasersActive = false;
            lastOwnBeaconActivityTick = -100L;
            lastBossBodySeenTick = -100L;
        }

        Map<UUID, Body> bodies = new LinkedHashMap<>();
        List<Label> labels = new ArrayList<>();
        Map<UUID, Marker> flying = new LinkedHashMap<>();
        Map<UUID, Position> heads = new LinkedHashMap<>();
        List<ActiveBeam> activeBeams = List.of();
        for (Entity entity : level.entitiesForRendering()) {
            boolean isGuardian = entity instanceof Guardian;
            if (!(entity instanceof EnderMan || entity instanceof ArmorStand || entity instanceof TextDisplay || isGuardian)) continue;
            if (!entity.isAlive() || !isFiniteEntity(entity)) continue;
            double distSq = entity.distanceToSqr(player);
            if (!Double.isFinite(distSq) || distSq > RANGE * RANGE) continue;
            Position position = position(entity);
            if (isGuardian) {
                Guardian guardian = (Guardian) entity;
                try {
                    if (guardian.hasActiveAttackTarget()) {
                        Entity beamTarget = guardian.getActiveAttackTarget();
                        if (beamTarget != null && isFiniteEntity(beamTarget)
                                && Double.isFinite(guardian.getEyeY()) && Double.isFinite(beamTarget.getEyeY())) {
                            if (activeBeams.isEmpty()) activeBeams = new ArrayList<>(4);
                            activeBeams.add(new ActiveBeam(
                                    new Position(guardian.getX(), guardian.getEyeY(), guardian.getZ()),
                                    new Position(beamTarget.getX(), beamTarget.getEyeY(), beamTarget.getZ())));
                        }
                    }
                } catch (Throwable ignored) { }
                continue;
            }
            UUID id = entity.getUUID();
            if (entity instanceof EnderMan enderman) {
                BlockState held = enderman.getCarriedBlock();
                bodies.put(id, new Body(id, position, held != null && held.is(Blocks.BEACON),
                        enderman.getVehicle() instanceof ArmorStand));
                addLabel(labels, id, id, position, LabelSource.ENTITY, enderman.getCustomName());
            } else if (entity instanceof ArmorStand stand) {
                addLabel(labels, id, null, position, LabelSource.ARMOR_STAND, stand.getCustomName());
                ItemStack helmet = stand.getItemBySlot(EquipmentSlot.HEAD);
                if (helmet.is(Items.BEACON)) {
                    Marker previous = previousMarkers.get(id);
                    flying.put(id, new Marker(position, previous == null ? tick : previous.firstSeen()));
                }
                if (isNukekubi(helmet) && (stand.isMarker() || stand.isInvisible())) {
                    Position headPos = headPosition(stand);
                    if (headPos != null) heads.put(id, headPos);
                }
            } else if (entity instanceof TextDisplay display) {
                var state = display.textRenderState();
                addLabel(labels, id, null, position, LabelSource.TEXT_DISPLAY,
                        state == null ? display.getCustomName() : state.text());
            }
        }

        String name = player.getGameProfile().name();
        List<Body> bodyList = List.copyOf(bodies.values());
        Frame observed = new Frame(Frame.VERSION, session, tick, name, bodyList, labels, List.of());
        releases.entrySet().removeIf(entry -> tick - entry.getValue().tick() > RELEASE_WINDOW
                || !bodies.containsKey(entry.getKey()) || bodies.get(entry.getKey()).holdingBeacon());
        bodies.forEach((id, body) -> {
            Body previous = previousBodies.get(id);
            if (previous != null && previous.holdingBeacon() && !body.holdingBeacon()) {
                releases.put(id, new Release(tick, previous.feet()));
            }
        });
        previousBodies = bodies;
        previousMarkers = flying;
        if (boss == null || (!bodies.containsKey(boss) && (lastBossBodySeenTick < 0 || tick - lastBossBodySeenTick > 40))) {
            releases.remove(boss);
            seenHeads = Map.of();
            flight = null;
            landings.clear();
            baselineBeacons.clear();
            baselineCaptured = false;
            guardianLasersActive = false;
            lastOwnBeaconActivityTick = -100L;
            lastBossBodySeenTick = -100L;
            return observed;
        }
        if (!bodies.containsKey(boss)) {
            return observed;
        }
        lastBossBodySeenTick = tick;

        Body bossBody = bodies.get(boss);
        if (!baselineCaptured) {
            baselineBeacons.addAll(scanWorldBeacons(level, bossBody.feet(), true));
            if (player != null && player.position() != null) {
                Position pPos = position(player);
                if (pPos.horizontalDistance(bossBody.feet()) > 6.0) {
                    baselineBeacons.addAll(scanWorldBeacons(level, pPos, true));
                }
            }
            baselineCaptured = true;
        }
        Set<UUID> namedSeraphs = FightTracker.namedSeraphs(observed);
        List<Signal> signals = new ArrayList<>();
        trackGlyph(level, boss, bossBody.feet(), bodies, namedSeraphs, player, tick, flying, signals);
        if (!heads.isEmpty() || !seenHeads.isEmpty()) {
            trackHeads(bodies, namedSeraphs, boss, heads, signals);
        }
        boolean ownLaserBeams = bossBody.mounted() && !activeBeams.isEmpty()
                && activeBeams.stream().anyMatch(beam -> beamBelongsToBoss(beam, boss, bossBody.feet(), bodies, namedSeraphs));
        if (ownLaserBeams && !guardianLasersActive) {
            signals.add(new Signal(SignalKind.RADIATION_STARTED, boss, null, null));
            guardianLasersActive = true;
        } else if (!bossBody.mounted() && guardianLasersActive) {
            signals.add(new Signal(SignalKind.RADIATION_ENDED, boss, null, null));
            guardianLasersActive = false;
        }
        return new Frame(Frame.VERSION, session, tick, name, bodyList, labels, signals);
    }

    private void trackGlyph(ClientLevel level, UUID boss, Position bossFeet, Map<UUID, Body> bodies,
                            Set<UUID> namedSeraphs, LocalPlayer player, long tick,
                            Map<UUID, Marker> flying, List<Signal> signals) {
        baselineBeacons.removeIf(pos -> !beaconAt(level, pos));
        Body ownBody = bodies.get(boss);
        if ((ownBody != null && ownBody.holdingBeacon()) || releases.containsKey(boss) || flight != null) {
            lastOwnBeaconActivityTick = tick;
        }
        landings.entrySet().removeIf(entry -> {
            Landing landing = entry.getValue();
            if (tick >= landing.expires()) {
                if (beaconAt(level, landing.block())) {
                    baselineBeacons.add(landing.block());
                }
                return true;
            }
            if (beaconAt(level, landing.block())) return false;
            BlockPos playerPos = player == null ? null : player.blockPosition();
            boolean resolvedNearby = playerPos != null && playerPos.distSqr(landing.block()) <= 20;
            signals.add(new Signal(resolvedNearby ? SignalKind.GLYPH_RESOLVED : SignalKind.GLYPH_MISSING, boss, entry.getKey(), null));
            return true;
        });

        boolean activeBeaconWatch = flight != null || releases.containsKey(boss);
        boolean periodicScan = activeBeaconWatch || (tick % 2 == 0);
        Set<BlockPos> discovered = new LinkedHashSet<>(scanWorldBeacons(level, bossFeet, periodicScan, activeBeaconWatch));
        if (player != null && player.position() != null && periodicScan) {
            Position pPos = position(player);
            if (pPos.horizontalDistance(bossFeet) > 4.0) {
                discovered.addAll(scanWorldBeacons(level, pPos, true, activeBeaconWatch));
            }
        }
        if (flight != null) {
            flight.previousBlocks().entrySet().stream()
                    .filter(entry -> !entry.getValue() && beaconAt(level, entry.getKey()))
                    .map(Map.Entry::getKey)
                    .forEach(discovered::add);
            Position lastFlight = flight.lastPosition();
            if (lastFlight != null) {
                BlockPos center = BlockPos.containing(lastFlight.x(), lastFlight.y(), lastFlight.z());
                for (BlockPos block : BlockPos.betweenClosed(center.offset(-6, -4, -6), center.offset(6, 3, 6))) {
                    if (beaconAt(level, block)) {
                        discovered.add(block.immutable());
                    }
                }
            }
        }

        List<BlockPos> unseenBeacons = new ArrayList<>();
        for (BlockPos block : discovered) {
            if (baselineBeacons.contains(block)) continue;
            if (landings.values().stream().anyMatch(l -> l.block().equals(block))) continue;
            if (!beaconAt(level, block)) continue;
            Position bPos = new Position(block.getX() + 0.5, block.getY() + 0.5, block.getZ() + 0.5);
            double bossDist = bossFeet.distance(bPos);
            boolean matchesOwnFlight = flight != null && flight.lastPosition() != null
                    && flight.lastPosition().distance(bPos) <= 6.5;
            boolean ownBossActive = matchesOwnFlight
                    || flight != null
                    || releases.containsKey(boss)
                    || (ownBody != null && ownBody.holdingBeacon())
                    || (lastOwnBeaconActivityTick >= 0 && tick - lastOwnBeaconActivityTick <= 35);
            boolean noOwnCarryOrFlight = !ownBossActive;
            boolean otherCloserSeraph = !matchesOwnFlight && namedSeraphs.stream().anyMatch(other -> {
                if (other.equals(boss) || !bodies.containsKey(other)) return false;
                Body otherBody = bodies.get(other);
                double otherDist = otherBody.feet().distance(bPos);
                boolean otherThrew = releases.containsKey(other) || otherBody.holdingBeacon();
                if (ownBossActive) {
                    return otherThrew && otherDist <= 18.0 && otherDist + 1.5 < bossDist;
                }
                if (otherDist <= 18.0 && otherDist + 1.0 < bossDist) return true;
                return otherThrew || otherDist < bossDist;
            });
            boolean orphanFarBeacon = noOwnCarryOrFlight && bossDist > 22.0;
            if (!otherCloserSeraph && !orphanFarBeacon) {
                unseenBeacons.add(block);
            }
        }

        UUID timedOutFlightId = null;
        if (flight != null) {
            Marker current = flying.get(flight.id());
            Position lastPos = current != null ? current.position() : flight.lastPosition();
            long missingSince = current != null ? -1 : flight.missingSince() < 0 ? tick : flight.missingSince();
            if (unseenBeacons.size() == 1) {
                BlockPos block = unseenBeacons.getFirst();
                landings.put(flight.id(), new Landing(block, tick + 165));
                signals.add(new Signal(SignalKind.GLYPH_LANDED, boss, flight.id(),
                        new Position(block.getX(), block.getY(), block.getZ())));
                releases.remove(boss);
                flight = null;
                return;
            }
            if (unseenBeacons.isEmpty() && current != null) {
                if (tick - flight.started() > 36) {
                    timedOutFlightId = flight.id();
                    signals.add(new Signal(SignalKind.GLYPH_MISSING, boss, flight.id(), null));
                    flight = null;
                } else {
                    var blocks = nearbyBlocks(level, current.position());
                    flight = new Flight(flight.id(), flight.started(), lastPos, blocks, missingSince);
                    return;
                }
            } else if (unseenBeacons.isEmpty()) {
                if (tick - flight.started() > LOCAL_LANDING_WINDOW || (missingSince >= 0 && tick - missingSince >= 6)) {
                    signals.add(new Signal(SignalKind.GLYPH_MISSING, boss, flight.id(), null));
                    flight = null;
                } else {
                    flight = new Flight(flight.id(), flight.started(), lastPos, flight.previousBlocks(), missingSince);
                }
                return;
            } else {
                // Beacon landed before the flying armor stand finished despawning: register directly and clear flight.
                signals.add(new Signal(SignalKind.GLYPH_MISSING, boss, flight.id(), null));
                flight = null;
            }
        }

        if (!unseenBeacons.isEmpty()) {
            for (BlockPos block : unseenBeacons) {
                UUID glyphId = UUID.nameUUIDFromBytes(
                        ("glyph:" + boss + ":" + block.getX() + "," + block.getY() + "," + block.getZ() + ":" + tick)
                                .getBytes(StandardCharsets.UTF_8));
                Position landingPos = new Position(block.getX(), block.getY(), block.getZ());
                landings.put(glyphId, new Landing(block, tick + 165));
                signals.add(new Signal(SignalKind.GLYPH_FLYING, boss, glyphId, landingPos));
                signals.add(new Signal(SignalKind.GLYPH_LANDED, boss, glyphId, landingPos));
            }
            releases.remove(boss);
            return;
        }

        Release release = releases.get(boss);
        List<Map.Entry<UUID, Marker>> candidates = new ArrayList<>();
        if (release != null) {
            for (var entry : flying.entrySet()) {
                if (Objects.equals(entry.getKey(), timedOutFlightId)) continue;
                if (entry.getValue().firstSeen() >= release.tick() - 12
                        && entry.getValue().position().distance(release.position()) <= 6.5) {
                    candidates.add(entry);
                }
            }
        } else {
            for (var entry : flying.entrySet()) {
                if (Objects.equals(entry.getKey(), timedOutFlightId)) continue;
                if (entry.getValue().firstSeen() >= tick - 6
                        && entry.getValue().position().distance(bossFeet) <= 15.0) {
                    boolean otherSeraphClose = namedSeraphs.stream().anyMatch(other -> {
                        if (other.equals(boss) || !bodies.containsKey(other)) return false;
                        if (releases.containsKey(other)) return true;
                        double otherDist = bodies.get(other).feet().distance(entry.getValue().position());
                        double bossMarkerDist = entry.getValue().position().distance(bossFeet);
                        return otherDist <= 14.0 && otherDist + 1.5 < bossMarkerDist;
                    });
                    if (!otherSeraphClose) {
                        candidates.add(entry);
                    }
                }
            }
        }
        if (candidates.isEmpty()) return;
        Position anchor = release != null ? release.position() : bossFeet;
        candidates.sort(Comparator.comparingDouble(e -> e.getValue().position().distance(anchor)));
        var marker = candidates.getFirst();
        if (releases.entrySet().stream().anyMatch(entry -> !entry.getKey().equals(boss)
                && entry.getValue().position().distance(marker.getValue().position()) <= 5)) return;
        flight = new Flight(marker.getKey(), tick, marker.getValue().position(), nearbyBlocks(level, marker.getValue().position()), -1);
        signals.add(new Signal(SignalKind.GLYPH_FLYING, boss, flight.id(), marker.getValue().position()));
    }

    private static Set<BlockPos> scanWorldBeacons(ClientLevel level, Position centerPos, boolean includeBlockScan) {
        return scanWorldBeacons(level, centerPos, includeBlockScan, false);
    }

    private static Set<BlockPos> scanWorldBeacons(ClientLevel level, Position centerPos,
                                                  boolean includeBlockScan, boolean expandedScan) {
        Set<BlockPos> found = new LinkedHashSet<>();
        if (level == null || centerPos == null) return found;
        BlockPos center = BlockPos.containing(centerPos.x(), centerPos.y(), centerPos.z());
        boolean chunkScanWorked = false;
        try {
            var chunkSource = level.getChunkSource();
            if (chunkSource != null) {
                int minCx = (center.getX() - 24) >> 4;
                int maxCx = (center.getX() + 24) >> 4;
                int minCz = (center.getZ() - 24) >> 4;
                int maxCz = (center.getZ() + 24) >> 4;
                for (int cx = minCx; cx <= maxCx; cx++) {
                    for (int cz = minCz; cz <= maxCz; cz++) {
                        if (!level.hasChunk(cx, cz)) continue;
                        var accessed = chunkSource.getChunk(cx, cz, ChunkStatus.FULL, false);
                        if (!(accessed instanceof LevelChunk chunk)) continue;
                        chunkScanWorked = true;
                        for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet()) {
                            BlockPos pos = entry.getKey();
                            if (Math.abs(pos.getX() - center.getX()) > 24
                                    || Math.abs(pos.getZ() - center.getZ()) > 24
                                    || pos.getY() < center.getY() - 8
                                    || pos.getY() > center.getY() + 10) {
                                continue;
                            }
                            if (entry.getValue() instanceof BeaconBlockEntity || beaconAt(level, pos)) {
                                found.add(pos.immutable());
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
            chunkScanWorked = false;
        }
        if (!chunkScanWorked || includeBlockScan) {
            int rXZ = expandedScan ? 20 : 18;
            int minY = expandedScan ? -6 : -5;
            int maxY = expandedScan ? 8 : 6;
            for (BlockPos block : BlockPos.betweenClosed(center.offset(-rXZ, minY, -rXZ), center.offset(rXZ, maxY, rXZ))) {
                if (beaconAt(level, block)) {
                    found.add(block.immutable());
                }
            }
        }
        return found;
    }

    private void trackHeads(Map<UUID, Body> bodies, Set<UUID> named, UUID boss, Map<UUID, Position> heads,
                            List<Signal> signals) {
        Map<UUID, HeadTrack> current = new LinkedHashMap<>();
        Position ownBossFeet = bodies.get(boss).feet();
        heads.forEach((id, position) -> {
            HeadTrack prev = seenHeads.get(id);
            if (prev != null && prev.foreignRejected()) {
                current.put(id, new HeadTrack(position, 0, false, true));
                return;
            }
            double ownDist = ownBossFeet.distance(position);
            boolean nearForeignSeraph = named.stream().anyMatch(other -> {
                if (other.equals(boss) || !bodies.containsKey(other)) return false;
                double otherDist = bodies.get(other).feet().distance(position);
                return otherDist <= 14.0 && (otherDist < ownDist + 1.5 || ownDist > 7.5);
            });
            boolean spawnedAtOtherEnderman = prev == null && ownDist > 5.5 && bodies.values().stream().anyMatch(other ->
                    !other.id().equals(boss) && other.feet().distance(position) <= 5.0);
            if (nearForeignSeraph || spawnedAtOtherEnderman) {
                current.put(id, new HeadTrack(position, 0, false, true));
                return;
            }
            if (ownDist > 11.0) return;
            boolean stationary = prev != null
                    && prev.lastPos().horizontalDistance(position) <= 0.06
                    && Math.abs(position.y() - prev.lastPos().y()) <= 0.14;
            int settled = stationary ? prev.settledTicks() + 1 : 0;
            boolean insideBossCore = ownBossFeet.horizontalDistance(position) < 1.15 && settled < 8;
            boolean nowEmitted = (prev != null && prev.emitted()) || (!insideBossCore && settled >= 5);
            current.put(id, new HeadTrack(position, settled, nowEmitted, false));
            if (nowEmitted && (prev == null || !prev.emitted() || prev.lastPos().distance(position) > 0.25)) {
                signals.add(new Signal(SignalKind.HEAD_PRESENT, boss, id, position));
            }
        });
        seenHeads.forEach((id, prev) -> {
            if (prev.emitted() && !current.containsKey(id)) {
                signals.add(new Signal(SignalKind.HEAD_MISSING, boss, id, null));
            }
        });
        seenHeads = current;
    }

    private static Map<BlockPos, Boolean> nearbyBlocks(ClientLevel level, Position position) {
        BlockPos center = BlockPos.containing(position.x(), position.y(), position.z());
        Map<BlockPos, Boolean> blocks = new LinkedHashMap<>();
        for (BlockPos block : BlockPos.betweenClosed(center.offset(-4, -4, -4), center.offset(4, 3, 4))) {
            if (level.hasChunk(block.getX() >> 4, block.getZ() >> 4)) blocks.put(block.immutable(), beaconAt(level, block));
        }
        return blocks;
    }

    private static boolean beaconAt(ClientLevel level, BlockPos block) {
        return level.hasChunk(block.getX() >> 4, block.getZ() >> 4) && level.getBlockState(block).is(Blocks.BEACON);
    }

    private static boolean isNukekubi(ItemStack helmet) {
        if (!helmet.is(Items.PLAYER_HEAD)) return false;
        var profile = helmet.get(DataComponents.PROFILE);
        if (profile == null) return false;
        for (var property : profile.partialProfile().properties().get("textures")) {
            if (property.value().length() > 4096) continue;
            try {
                String metadata = new String(Base64.getDecoder().decode(property.value()), StandardCharsets.UTF_8);
                if (HEAD_TEXTURE.matcher(metadata).find()) return true;
            } catch (IllegalArgumentException ignored) { }
        }
        return false;
    }

    private static boolean beamBelongsToBoss(ActiveBeam beam, UUID bossId, Position bossFeet,
                                             Map<UUID, Body> bodies, Set<UUID> namedSeraphs) {
        if (Math.abs(beam.origin().y() - bossFeet.y()) > 6.5
                || Math.abs(beam.target().y() - bossFeet.y()) > 6.5) {
            return false;
        }
        if (beam.origin().horizontalDistance(bossFeet) > 24.0
                && beam.target().horizontalDistance(bossFeet) > 24.0) {
            return false;
        }
        double ownDistSq = horizontalSegmentDistSq(beam.origin(), beam.target(), bossFeet);
        if (ownDistSq > 4.0 * 4.0) {
            return false;
        }
        for (UUID other : namedSeraphs) {
            if (other.equals(bossId)) continue;
            Body otherBody = bodies.get(other);
            if (otherBody == null) continue;
            double otherDistSq = horizontalSegmentDistSq(beam.origin(), beam.target(), otherBody.feet());
            if (otherDistSq + 0.75 < ownDistSq || (otherBody.mounted() && otherDistSq <= ownDistSq)) {
                return false;
            }
        }
        return true;
    }

    private static double horizontalSegmentDistSq(Position a, Position b, Position p) {
        double abx = b.x() - a.x();
        double abz = b.z() - a.z();
        double abLenSq = abx * abx + abz * abz;
        double t = abLenSq < 1e-6
                ? 0.0
                : Math.clamp(((p.x() - a.x()) * abx + (p.z() - a.z()) * abz) / abLenSq, 0.0, 1.0);
        double dx = p.x() - (a.x() + abx * t);
        double dz = p.z() - (a.z() + abz * t);
        return dx * dx + dz * dz;
    }

    private static boolean isFiniteEntity(Entity entity) {
        if (entity == null || entity.position() == null) return false;
        var pos = entity.position();
        return Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z)
                && Double.isFinite(entity.getX())
                && Double.isFinite(entity.getY())
                && Double.isFinite(entity.getZ());
    }

    private static Position position(Entity entity) {
        if (!isFiniteEntity(entity)) return new Position(0.0, 64.0, 0.0);
        return new Position(entity.getX(), entity.getY(), entity.getZ());
    }

    private static Position headPosition(ArmorStand stand) {
        if (!isFiniteEntity(stand)) return null;
        boolean small = false;
        try {
            small = stand.isSmall();
        } catch (Throwable ignored) { }
        double y = stand.getY() + (small ? 0.85 : 1.70);
        if (!Double.isFinite(y)) return null;
        return new Position(stand.getX(), y, stand.getZ());
    }

    private static void addLabel(List<Label> labels, UUID id, UUID subject, Position position, LabelSource source,
                                 Component component) {
        if (component == null) return;
        String text = component.getString();
        if (text.length() <= 256 && !text.isBlank()) labels.add(new Label(id, subject, position, source, text));
    }
}
