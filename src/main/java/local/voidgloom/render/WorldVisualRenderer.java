package local.voidgloom.render;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.pathing.path.IPathExecutor;
import baritone.api.utils.interfaces.IGoalRenderPos;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import local.voidgloom.config.ModConfig;
import local.voidgloom.core.FightTracker;
import local.voidgloom.core.FightTracker.Glyph;
import local.voidgloom.core.FightTracker.GlyphStage;
import local.voidgloom.core.FightTracker.Radiation;
import local.voidgloom.core.FightTracker.Status;
import local.voidgloom.engine.ZealotFarmController;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4fc;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

public final class WorldVisualRenderer {
    private static final int CYAN = 0xCC00F5D4;
    private static final int DEST_FILL = 0x3400F5D4;
    private static final int DEST_RETICLE = 0xEE99FFF0;
    private static final int GLYPH_YELLOW_FILL = 0x40FFD166;
    private static final int GLYPH_YELLOW_OUTLINE = 0xEEFFD166;
    private static final int GLYPH_RED_FILL = 0x55FF536F;
    private static final int GLYPH_RED_OUTLINE = 0xFFFF536F;
    private static final int LASER_RED = 0xEEFF536F;

    private record TargetPalette(int fill, int outline, int chevron) { }

    private static TargetPalette paletteFor(ZealotFarmController.TargetRole role) {
        if (role == null) role = ZealotFarmController.TargetRole.BOSS_DPS;
        return switch (role) {
            case BOSS_SHIELD -> new TargetPalette(0x3CFFCD4A, 0xEEFFD166, 0xFFFFE69A);
            case BOSS_LASER -> new TargetPalette(0x42FF536F, 0xFFFF536F, 0xFFFF96A8);
            case BOSS_GLYPH -> new TargetPalette(0x3800F5D4, 0xFF00F5D4, 0xFF9EFFEF);
            case MINIBOSS -> new TargetPalette(0x3AFF7B54, 0xEEFF7B54, 0xFFFFB89E);
            case SPAWN_MOB -> new TargetPalette(0x3268DEAD, 0xEE68DEAD, 0xFFA6F2D1);
            case NONE, BOSS_DPS -> new TargetPalette(0x38BF91FF, 0xEEBF91FF, 0xFFE6C8FF);
        };
    }

    private static final int[][] FACES = {
            {0, 1, 5, 4},
            {2, 6, 7, 3},
            {0, 2, 3, 1},
            {4, 5, 7, 6},
            {0, 4, 6, 2},
            {1, 3, 7, 5}
    };

    private static final RenderStateDataKey<Frame> FRAME_KEY =
            RenderStateDataKey.create(() -> "autovoidgloom:world_visuals");

    private static final Frame EMPTY = new Frame(List.of(), null, null, 0, 0, List.of(), List.of());

    private static boolean registered;
    private static StagedVertexBuffer buffer;

    public record ColoredBox(AABB box, int fillColor, int outlineColor) { }

    public record LineSegment(Vec3 from, Vec3 to, int color) { }

    /** Immutable geometry only; no live Entity or ClientLevel references. */
    private record Frame(
            List<Vec3> path,
            AABB destination,
            AABB target,
            int targetFillColor,
            int targetOutlineColor,
            List<ColoredBox> boxes,
            List<LineSegment> lines) {
        boolean isEmpty() {
            return path.size() < 2 && destination == null && target == null
                    && boxes.isEmpty() && lines.isEmpty();
        }
    }

    private WorldVisualRenderer() { }

    /**
     * Call once during client initialization.
     * The supplier runs during extraction and may return null.
     */
    public static synchronized void register(Supplier<? extends Entity> targetSupplier) {
        register(targetSupplier, level -> null);
    }

    public static synchronized void register(
            Supplier<? extends Entity> targetSupplier,
            Function<ClientLevel, FightTracker.View> viewSupplier) {
        Objects.requireNonNull(targetSupplier, "targetSupplier");
        Objects.requireNonNull(viewSupplier, "viewSupplier");

        if (registered) {
            return;
        }

        registered = true;

        LevelExtractionEvents.END_EXTRACTION.register(context -> extract(context, targetSupplier, viewSupplier));
        LevelRenderEvents.END_MAIN.register(WorldVisualRenderer::draw);

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            if (buffer != null) {
                buffer.close();
                buffer = null;
            }
        });
    }

    public static ColoredBox buildGlyphBox(BlockPos pos, boolean urgent) {
        AABB box = new AABB(pos).inflate(0.02);
        return urgent
                ? new ColoredBox(box, GLYPH_RED_FILL, GLYPH_RED_OUTLINE)
                : new ColoredBox(box, GLYPH_YELLOW_FILL, GLYPH_YELLOW_OUTLINE);
    }

    public static LineSegment buildGlyphPillar(BlockPos pos, double height, boolean urgent) {
        Vec3 base = new Vec3(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
        Vec3 top = new Vec3(pos.getX() + 0.5, pos.getY() + 1.0 + height, pos.getZ() + 0.5);
        return new LineSegment(base, top, urgent ? GLYPH_RED_OUTLINE : GLYPH_YELLOW_OUTLINE);
    }

    public static List<LineSegment> buildLaserSegments(
            Vec3 origin, float yawDegrees, double length, double yOffset, int color) {
        Vec3 start = origin.add(0.0, yOffset, 0.0);
        List<LineSegment> segments = new ArrayList<>(4);
        for (int k = 0; k < 4; k++) {
            double radians = Math.toRadians(yawDegrees + k * 90.0);
            Vec3 direction = new Vec3(-Math.sin(radians), 0.0, Math.cos(radians));
            segments.add(new LineSegment(start, start.add(direction.scale(length)), color));
        }
        return List.copyOf(segments);
    }

    public static List<LineSegment> buildTargetChevron(AABB targetBox, int color) {
        double cx = (targetBox.minX + targetBox.maxX) * 0.5;
        double cz = (targetBox.minZ + targetBox.maxZ) * 0.5;
        double baseY = targetBox.maxY + 0.25;
        double midY = baseY + 0.18;
        double topY = baseY + 0.36;
        double r = 0.22;
        Vec3 bottom = new Vec3(cx, baseY, cz);
        Vec3 top = new Vec3(cx, topY, cz);
        Vec3 n = new Vec3(cx, midY, cz - r);
        Vec3 s = new Vec3(cx, midY, cz + r);
        Vec3 w = new Vec3(cx - r, midY, cz);
        Vec3 e = new Vec3(cx + r, midY, cz);
        return List.of(
                new LineSegment(bottom, n, color),
                new LineSegment(bottom, s, color),
                new LineSegment(bottom, w, color),
                new LineSegment(bottom, e, color),
                new LineSegment(top, n, color),
                new LineSegment(top, s, color),
                new LineSegment(top, w, color),
                new LineSegment(top, e, color)
        );
    }

    /**
     * Resolves a feet/goal BlockPos down onto the actual floor collision box to step onto,
     * fixing the +1 air block offset while preserving solid goal blocks such as Beacons.
     */
    public static AABB resolveDestinationGroundBox(BlockGetter level, BlockPos dest) {
        if (dest == null) return null;
        if (level != null) {
            AABB atDest = shapeBox(level, dest);
            if (atDest != null) return atDest;
            AABB below = shapeBox(level, dest.below());
            if (below != null) return below;
            AABB twoBelow = shapeBox(level, dest.below(2));
            if (twoBelow != null) return twoBelow;
        }
        return new AABB(dest.below());
    }

    private static AABB shapeBox(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state == null || state.isAir()) return null;
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape == null || shape.isEmpty()) return null;
        return new AABB(
                pos.getX() + shape.min(Direction.Axis.X),
                pos.getY() + shape.min(Direction.Axis.Y),
                pos.getZ() + shape.min(Direction.Axis.Z),
                pos.getX() + shape.max(Direction.Axis.X),
                pos.getY() + shape.max(Direction.Axis.Y),
                pos.getZ() + shape.max(Direction.Axis.Z));
    }

    public static double resolveBreadcrumbSurfaceY(BlockGetter level, BlockPos feetPos) {
        if (feetPos == null) return 0.06;
        if (level != null) {
            BlockState feetState = level.getBlockState(feetPos);
            if (feetState != null && !feetState.isAir()) {
                VoxelShape feetShape = feetState.getCollisionShape(level, feetPos);
                if (feetShape != null && !feetShape.isEmpty() && feetShape.max(Direction.Axis.Y) <= 0.65) {
                    return feetPos.getY() + feetShape.max(Direction.Axis.Y) + 0.06;
                }
            }
            BlockPos below = feetPos.below();
            BlockState belowState = level.getBlockState(below);
            if (belowState != null && !belowState.isAir()) {
                VoxelShape belowShape = belowState.getCollisionShape(level, below);
                if (belowShape != null && !belowShape.isEmpty()) {
                    return below.getY() + belowShape.max(Direction.Axis.Y) + 0.06;
                }
            }
        }
        return feetPos.getY() + 0.06;
    }

    public static List<LineSegment> buildDestinationPadSegments(AABB groundBox, int color) {
        if (groundBox == null) return List.of();
        double y = groundBox.maxY + 0.015;
        double spanX = groundBox.maxX - groundBox.minX;
        double spanZ = groundBox.maxZ - groundBox.minZ;
        double pad = Math.min(0.18, Math.min(spanX, spanZ) * 0.25);
        double minX = groundBox.minX + pad;
        double maxX = groundBox.maxX - pad;
        double minZ = groundBox.minZ + pad;
        double maxZ = groundBox.maxZ - pad;
        Vec3 nw = new Vec3(minX, y, minZ);
        Vec3 ne = new Vec3(maxX, y, minZ);
        Vec3 se = new Vec3(maxX, y, maxZ);
        Vec3 sw = new Vec3(minX, y, maxZ);
        double tickLen = Math.min(0.16, Math.min(spanX, spanZ) * 0.22);
        return List.of(
                new LineSegment(nw, ne, color),
                new LineSegment(ne, se, color),
                new LineSegment(se, sw, color),
                new LineSegment(sw, nw, color),
                new LineSegment(new Vec3(groundBox.minX, y, groundBox.minZ),
                        new Vec3(groundBox.minX + tickLen, y, groundBox.minZ + tickLen), color),
                new LineSegment(new Vec3(groundBox.maxX, y, groundBox.minZ),
                        new Vec3(groundBox.maxX - tickLen, y, groundBox.minZ + tickLen), color),
                new LineSegment(new Vec3(groundBox.maxX, y, groundBox.maxZ),
                        new Vec3(groundBox.maxX - tickLen, y, groundBox.maxZ - tickLen), color),
                new LineSegment(new Vec3(groundBox.minX, y, groundBox.maxZ),
                        new Vec3(groundBox.minX + tickLen, y, groundBox.maxZ - tickLen), color)
        );
    }

    public static List<LineSegment> buildTargetCornerBrackets(AABB box, int color) {
        if (box == null) return List.of();
        double lx = Math.min(0.28, (box.maxX - box.minX) * 0.32);
        double ly = Math.min(0.28, (box.maxY - box.minY) * 0.32);
        double lz = Math.min(0.28, (box.maxZ - box.minZ) * 0.32);
        List<LineSegment> segments = new ArrayList<>(24);
        for (int ix = 0; ix <= 1; ix++) {
            double x = ix == 0 ? box.minX : box.maxX;
            double sx = ix == 0 ? lx : -lx;
            for (int iy = 0; iy <= 1; iy++) {
                double y = iy == 0 ? box.minY : box.maxY;
                double sy = iy == 0 ? ly : -ly;
                for (int iz = 0; iz <= 1; iz++) {
                    double z = iz == 0 ? box.minZ : box.maxZ;
                    double sz = iz == 0 ? lz : -lz;
                    Vec3 c = new Vec3(x, y, z);
                    segments.add(new LineSegment(c, new Vec3(x + sx, y, z), color));
                    segments.add(new LineSegment(c, new Vec3(x, y + sy, z), color));
                    segments.add(new LineSegment(c, new Vec3(x, y, z + sz), color));
                }
            }
        }
        return List.copyOf(segments);
    }

    public static List<LineSegment> buildTargetGroundRing(AABB box, int color) {
        if (box == null) return List.of();
        double cx = (box.minX + box.maxX) * 0.5;
        double cz = (box.minZ + box.maxZ) * 0.5;
        double y = box.minY + 0.03;
        double rx = (box.maxX - box.minX) * 0.64;
        double rz = (box.maxZ - box.minZ) * 0.64;
        List<LineSegment> segments = new ArrayList<>(8);
        Vec3 prev = null;
        Vec3 first = null;
        for (int i = 0; i < 8; i++) {
            double ang = i * (Math.PI / 4.0);
            Vec3 pt = new Vec3(cx + Math.cos(ang) * rx, y, cz + Math.sin(ang) * rz);
            if (prev != null) {
                segments.add(new LineSegment(prev, pt, color));
            } else {
                first = pt;
            }
            prev = pt;
        }
        if (prev != null && first != null) {
            segments.add(new LineSegment(prev, first, color));
        }
        return List.copyOf(segments);
    }

    private static void extract(
            LevelExtractionContext context,
            Supplier<? extends Entity> targetSupplier,
            Function<ClientLevel, FightTracker.View> viewSupplier) {
        FabricRenderState state = (FabricRenderState) context.levelState();
        state.setData(FRAME_KEY, EMPTY);

        try {
            Minecraft client = Minecraft.getInstance();
            float framePartialTick = 1.0f;
            try {
                framePartialTick = context.deltaTracker().getGameTimeDeltaPartialTick(false);
            } catch (Throwable ignored) { }
            ZealotFarmController.onRenderFrame(client, framePartialTick);
            ModConfig config = ModConfig.getInstance();

            if (!config.espEnabled || client.player == null || context.level() != client.level) {
                return;
            }

            List<Vec3> path = List.of();
            BlockPos destination = null;

            if (config.renderBreadcrumbs || config.renderDestinationBox) {
                try {
                    IBaritone baritone = BaritoneAPI.getProvider().getPrimaryBaritone();

                    if (baritone != null
                            && baritone.getPlayerContext().player() == client.player
                            && baritone.getPlayerContext().world() == context.level()) {
                        var behavior = baritone.getPathingBehavior();
                        IPathExecutor executor = behavior.getCurrent();

                        if (executor != null) {
                            var currentPath = executor.getPath();
                            destination = currentPath.getDest();

                            if (config.renderBreadcrumbs) {
                                var positions = currentPath.positions();
                                int start = Math.clamp(executor.getPosition() - 1, 0, positions.size());
                                int end = Math.min(positions.size(), start + 4096);
                                List<Vec3> points = new ArrayList<>(end - start);

                                for (int index = start; index < end; index++) {
                                    BlockPos position = positions.get(index);
                                    points.add(new Vec3(
                                            position.getX() + 0.5,
                                            resolveBreadcrumbSurfaceY(context.level(), position),
                                            position.getZ() + 0.5));
                                }

                                path = List.copyOf(points);
                            }
                        }

                        if (behavior.getGoal() instanceof IGoalRenderPos goal) {
                            destination = goal.getGoalPos();
                        }
                    }
                } catch (Throwable ignored) {
                    // Baritone may not be running in headless tests
                }
            }

            if (path.isEmpty() && config.renderBreadcrumbs) {
                List<BlockPos> controllerRoute = ZealotFarmController.visualRoute();
                if (!controllerRoute.isEmpty()) {
                    List<Vec3> points = new ArrayList<>(controllerRoute.size() + 1);
                    BlockPos firstWp = controllerRoute.getFirst();
                    Vec3 firstPoint = new Vec3(
                            firstWp.getX() + 0.5,
                            resolveBreadcrumbSurfaceY(context.level(), firstWp),
                            firstWp.getZ() + 0.5);
                    Vec3 playerPos = client.player.position().add(0, 0.06, 0);
                    if (playerPos.distanceToSqr(firstPoint) > 0.25) {
                        points.add(playerPos);
                    }
                    for (BlockPos position : controllerRoute) {
                        points.add(new Vec3(
                                position.getX() + 0.5,
                                resolveBreadcrumbSurfaceY(context.level(), position),
                                position.getZ() + 0.5));
                    }
                    path = List.copyOf(points);
                }
            }

            if (destination == null && config.renderDestinationBox) {
                destination = ZealotFarmController.visualDestination();
            }

            AABB targetBox = null;
            int targetFillColor = 0;
            int targetOutlineColor = 0;
            float partialTick = context.deltaTracker().getGameTimeDeltaPartialTick(false);
            List<ColoredBox> extraBoxes = new ArrayList<>();
            List<LineSegment> extraLines = new ArrayList<>();

            AABB destinationBox = null;
            if (config.renderDestinationBox && destination != null) {
                destinationBox = resolveDestinationGroundBox(context.level(), destination);
                if (destinationBox != null) {
                    extraLines.addAll(buildDestinationPadSegments(destinationBox, DEST_RETICLE));
                }
            }

            if (config.renderTargetHitbox) {
                Entity target = targetSupplier.get();

                if (target != null
                        && target.level() == context.level()
                        && target.isAlive()
                        && !target.isRemoved()) {
                    Vec3 offset = target.getPosition(partialTick).subtract(target.position());
                    TargetPalette pal = paletteFor(ZealotFarmController.visualTargetRole());
                    targetBox = target.getBoundingBox().inflate(0.05).move(offset);
                    targetFillColor = pal.fill();
                    targetOutlineColor = (pal.outline() & 0x00FFFFFF) | 0x48000000;
                    extraLines.addAll(buildTargetCornerBrackets(targetBox, pal.outline()));
                    extraLines.addAll(buildTargetGroundRing(targetBox, pal.outline()));
                    double bob = Math.sin((System.nanoTime() / 1_000_000L) * 0.0045) * 0.06;
                    extraLines.addAll(buildTargetChevron(targetBox.move(0.0, bob, 0.0), pal.chevron()));
                }
            }

            FightTracker.View view = context.level() instanceof ClientLevel cl ? viewSupplier.apply(cl) : null;
            if (view != null && view.status() == Status.TRACKING) {
                if (config.renderGlyphEsp) {
                    for (Glyph glyph : view.glyphs()) {
                        if (glyph.stage() != GlyphStage.LANDED || glyph.position() == null) continue;
                        var p = glyph.position();
                        if (!Double.isFinite(p.x()) || !Double.isFinite(p.y()) || !Double.isFinite(p.z())) continue;
                        BlockPos bp = BlockPos.containing(p.x(), p.y(), p.z());
                        boolean urgent = glyph.deadline() != null && (glyph.deadline() - view.tick()) < 20;
                        extraBoxes.add(buildGlyphBox(bp, urgent));
                        extraLines.add(buildGlyphPillar(bp, 2.5, urgent));
                    }
                }

                if (config.renderLaserEsp
                        && (view.radiation() == Radiation.ACTIVE || view.radiation() == Radiation.ESTIMATED_ACTIVE)
                        && view.boss() != null) {
                    var liveBeams = ZealotFarmController.visualLaserBeams();
                    if (!liveBeams.isEmpty()) {
                        for (var beam : liveBeams) {
                            extraLines.add(new LineSegment(
                                    new Vec3(beam.a().x(), beam.a().y(), beam.a().z()),
                                    new Vec3(beam.b().x(), beam.b().y(), beam.b().z()),
                                    LASER_RED));
                        }
                    } else {
                        Entity boss = context.level().getEntity(view.boss());
                        if (boss != null
                                && boss.level() == context.level()
                                && boss.isAlive()
                                && !boss.isRemoved()) {
                            extraLines.addAll(buildLaserSegments(
                                    boss.getPosition(partialTick),
                                    boss.getYRot(partialTick),
                                    10.0,
                                    0.12,
                                    LASER_RED));
                        }
                    }
                }
            }

            state.setData(
                    FRAME_KEY,
                    new Frame(
                            path,
                            destinationBox,
                            targetBox,
                            targetFillColor,
                            targetOutlineColor,
                            List.copyOf(extraBoxes),
                            List.copyOf(extraLines)));
        } catch (Throwable ignored) { }
    }

    private static void draw(LevelRenderContext context) {
        try {
            Frame frame = ((FabricRenderState) context.levelState()).getDataOrDefault(FRAME_KEY, EMPTY);

            if (frame.isEmpty()) {
                return;
            }

            var camera = context.levelState().cameraRenderState;

            if (camera == null || !camera.initialized) {
                return;
            }

            RenderSystem.assertOnRenderThread();

            if (buffer == null) {
                buffer = new StagedVertexBuffer(() -> "autoVoidgloom world visuals", 256 * 1024);
            }

            RenderType fills = RenderTypes.debugFilledBox();
            RenderType lines = RenderTypes.linesTranslucent();
            Vec3 invCam = camera.pos.scale(-1);

            boolean hasFills = frame.destination() != null || frame.target() != null || !frame.boxes().isEmpty();
            boolean hasLines = frame.path().size() >= 2 || frame.destination() != null || frame.target() != null
                    || !frame.boxes().isEmpty() || !frame.lines().isEmpty();

            try {
                StagedVertexBuffer.Draw fillDraw = null;
                if (hasFills) {
                    fillDraw = buffer.appendDraw(
                            fills.format(),
                            fills.primitiveTopology(),
                            VertexSorting.DISTANCE_TO_ORIGIN);

                    VertexConsumer fillVertices = buffer.getVertexBuilder(fillDraw);

                    if (frame.destination() != null) {
                        fillBox(
                                fillVertices,
                                frame.destination().move(invCam),
                                DEST_FILL);
                    }

                    if (frame.target() != null) {
                        fillBox(
                                fillVertices,
                                frame.target().move(invCam),
                                frame.targetFillColor());
                    }

                    for (ColoredBox box : frame.boxes()) {
                        fillBox(fillVertices, box.box().move(invCam), box.fillColor());
                    }
                }

                StagedVertexBuffer.Draw lineDraw = null;
                if (hasLines) {
                    lineDraw = buffer.appendDraw(
                            lines.format(),
                            lines.primitiveTopology());

                    VertexConsumer lineVertices = buffer.getVertexBuilder(lineDraw);

                    for (int index = 1; index < frame.path().size(); index++) {
                        line(
                                lineVertices,
                                frame.path().get(index - 1).subtract(camera.pos),
                                frame.path().get(index).subtract(camera.pos),
                                camera.viewRotationMatrix,
                                CYAN);
                    }

                    if (frame.destination() != null) {
                        outline(
                                lineVertices,
                                frame.destination().move(invCam),
                                camera.viewRotationMatrix,
                                CYAN);
                    }

                    if (frame.target() != null) {
                        outline(
                                lineVertices,
                                frame.target().move(invCam),
                                camera.viewRotationMatrix,
                                frame.targetOutlineColor());
                    }

                    for (ColoredBox box : frame.boxes()) {
                        outline(
                                lineVertices,
                                box.box().move(invCam),
                                camera.viewRotationMatrix,
                                box.outlineColor());
                    }

                    for (LineSegment segment : frame.lines()) {
                        line(
                                lineVertices,
                                segment.from().subtract(camera.pos),
                                segment.to().subtract(camera.pos),
                                camera.viewRotationMatrix,
                                segment.color());
                    }
                }

                if (fillDraw != null || lineDraw != null) {
                    buffer.upload();
                    if (fillDraw != null) execute(fills, fillDraw);
                    if (lineDraw != null) execute(lines, lineDraw);
                }
            } finally {
                buffer.endFrame();
            }
        } catch (Throwable ignored) { }
    }

    private static void execute(RenderType type, StagedVertexBuffer.Draw draw) {
        StagedVertexBuffer.ExecuteInfo info = buffer.getExecuteInfo(draw);

        if (info != null) {
            type.prepare().drawFromBuffer(info);
        }
    }

    private static Vec3 corner(AABB box, int index) {
        return new Vec3(
                (index & 1) == 0 ? box.minX : box.maxX,
                (index & 2) == 0 ? box.minY : box.maxY,
                (index & 4) == 0 ? box.minZ : box.maxZ);
    }

    private static void fillBox(VertexConsumer vertices, AABB box, int color) {
        for (int[] face : FACES) {
            for (int index : face) {
                Vec3 point = corner(box, index);
                vertices.addVertex(
                                (float) point.x,
                                (float) point.y,
                                (float) point.z)
                        .setColor(color);
            }
        }
    }

    private static void outline(VertexConsumer vertices, AABB box, Matrix4fc view, int color) {
        for (int index = 0; index < 8; index++) {
            for (int bit = 1; bit <= 4; bit <<= 1) {
                if ((index & bit) == 0) {
                    line(
                            vertices,
                            corner(box, index),
                            corner(box, index | bit),
                            view,
                            color);
                }
            }
        }
    }

    /** Clip before the line shader expands the segment. */
    private static void line(VertexConsumer vertices, Vec3 from, Vec3 to, Matrix4fc view, int color) {
        double fromZ = view.m02() * from.x + view.m12() * from.y + view.m22() * from.z + view.m32();
        double toZ = view.m02() * to.x + view.m12() * to.y + view.m22() * to.z + view.m32();
        double near = -0.05;

        if (fromZ > near && toZ > near) {
            return;
        }

        if ((fromZ > near) != (toZ > near)) {
            Vec3 clipped = from.lerp(to, (near - fromZ) / (toZ - fromZ));
            if (fromZ > near) {
                from = clipped;
            } else {
                to = clipped;
            }
        }

        Vec3 direction = to.subtract(from);

        if (direction.lengthSqr() < 1.0E-12) {
            return;
        }

        direction = direction.normalize();

        lineVertex(vertices, from, direction, color);
        lineVertex(vertices, to, direction, color);
    }

    private static void lineVertex(VertexConsumer vertices, Vec3 point, Vec3 direction, int color) {
        vertices.addVertex(
                        (float) point.x,
                        (float) point.y,
                        (float) point.z)
                .setColor(color)
                .setNormal(
                        (float) direction.x,
                        (float) direction.y,
                        (float) direction.z)
                .setLineWidth(2.0F);
    }
}
