package local.voidgloom.fabric;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

import local.voidgloom.core.FightTracker;
import local.voidgloom.core.Frame;
import local.voidgloom.core.Replay;
import local.voidgloom.engine.KeyInputHandler;
import local.voidgloom.engine.ZealotFarmController;
import local.voidgloom.gui.ModNotificationHud;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ObserverClient implements ClientModInitializer {
    static final String ID = "voidgloom_observer";
    private static final Logger LOGGER = LoggerFactory.getLogger(ID);

    private KeyMapping toggle;
    private KeyMapping replayKey;
    private KeyMapping recordKey;
    private KeyMapping routeKey;
    private boolean enabled;
    private Path directory;
    private ClientLevel level;
    private LocalPlayer player;
    private UUID session;
    private long tick;
    private int liveTrackerTier = 4;
    private FightTracker liveTracker;
    private FightTracker.Observation live;
    private ClientSampler sampler;
    private final List<Frame.Signal> pendingOutcomes = new ArrayList<>(2);
    private FutureTask<List<Frame>> replayLoad;
    private FightTracker replayTracker;
    private List<Frame> replay = List.of();
    private int cursor;
    private Replay.Recorder recorder;
    private String notice;
    private String route;
    private HudSampler hudSampler = new HudSampler();
    private HudTelemetry hudTelemetry = HudTelemetry.unavailable(null);
    private static volatile FightTracker.View liveVisualView;
    private static volatile ClientLevel liveVisualLevel;
    private long lastErrorWarnTick = -1000L;
    private Component lastEarlyOverlay;

    public static FightTracker.View liveVisualView(ClientLevel expectedLevel) {
        return expectedLevel != null && liveVisualLevel == expectedLevel ? liveVisualView : null;
    }

    private void warnThrottled(String context, Throwable error) {
        if (tick - lastErrorWarnTick >= 100 || lastErrorWarnTick > tick) {
            lastErrorWarnTick = tick;
            LOGGER.warn("autoVoidgloom recovered from {} error", context, error);
        }
    }

    @Override
    public void onInitializeClient() {
        directory = FabricLoader.getInstance().getConfigDir().resolve("voidgloom-observer");
        local.voidgloom.config.ModConfig.getInstance();
        local.voidgloom.render.WorldVisualRenderer.register(
                local.voidgloom.engine.ZealotFarmController::visualTarget,
                ObserverClient::liveVisualView);
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ID, "controls"));
        toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.voidgloom_observer.toggle", GLFW.GLFW_KEY_F8, category));
        replayKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.voidgloom_observer.replay", GLFW.GLFW_KEY_F9, category));
        recordKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.voidgloom_observer.record", GLFW.GLFW_KEY_F10, category));
        routeKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.voidgloom_observer.route", GLFW.GLFW_KEY_F7, category));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            try {
                onTick(client);
                KeyInputHandler.tick(client, replayTracker == null && replayLoad == null);
                ZealotFarmController.tick(client, live);
                FightTracker tracker = replayTracker == null ? liveTracker : replayTracker;
                if (tracker != null && isEligibleWorld(client)) {
                    hudTelemetry = replayTracker == null ? hudSampler.sample(client, tracker)
                            : HudTelemetry.unavailable(tracker.radiationWindupTicks());
                }
            } catch (Throwable t) {
                warnThrottled("client tick", t);
            }
        });
        Identifier earlyActionBar = Identifier.fromNamespaceAndPath(ID, "early_action_bar");
        ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(earlyActionBar, Event.DEFAULT_PHASE);
        ClientReceiveMessageEvents.ALLOW_GAME.register(earlyActionBar, (message, overlay) -> {
            try {
                if (overlay) {
                    lastEarlyOverlay = message;
                    hudSampler.actionBar(message);
                    ZealotFarmController.onActionBar(message);
                }
            } catch (Throwable t) {
                warnThrottled("action bar", t);
            }
            return true;
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            try {
                if (overlay) {
                    if (message != lastEarlyOverlay) {
                        hudSampler.actionBar(message);
                        ZealotFarmController.onActionBar(message);
                    }
                } else {
                    String stripped = ChatFormatting.stripFormatting(message.getString());
                    String safeText = stripped == null ? "" : stripped;
                    ZealotFarmController.onChatMessage(safeText);
                    String batphoneCmd = extractBatphoneCommand(message);
                    if (batphoneCmd != null) {
                        ZealotFarmController.onBatphoneMenuCommand(batphoneCmd);
                    }
                    observeOutcome(Minecraft.getInstance(), safeText);
                }
            } catch (Throwable t) {
                warnThrottled("chat message", t);
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            clearWorld();
            ZealotFarmController.stop(client);
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ID, "fight"), (graphics, delta) -> {
            try {
                Minecraft client = Minecraft.getInstance();
                float framePartialTick = 1.0f;
                try {
                    framePartialTick = delta.getGameTimeDeltaPartialTick(false);
                } catch (Throwable ignored) { }
                ZealotFarmController.onRenderFrame(client, framePartialTick);
                var cfg = local.voidgloom.config.ModConfig.getInstance();
                boolean hudVisible = enabled || (ZealotFarmController.isActive() && cfg.autoShowHudWhenActive);
                if (!hudVisible || !isEligibleWorld(client) || client.gui.hud.isHidden() || !cfg.renderObserverHud) return;
                FightTracker tracker = replayTracker == null ? liveTracker : replayTracker;
                String hudNotice = notice != null ? notice : ZealotFarmController.gearNotice();
                if (tracker != null) ObserverHud.draw(graphics, client.font, tracker.view(), hudTelemetry, mode(), hudNotice, route);
            } catch (Throwable t) {
                warnThrottled("HUD render", t);
            }
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ID, "notifications"), (graphics, delta) -> {
            try {
                Minecraft client = Minecraft.getInstance();
                if (client.player == null || (client.gui != null && client.gui.hud != null && client.gui.hud.isHidden())) {
                    return;
                }
                ModNotificationHud.draw(graphics, client.font);
            } catch (Throwable t) {
                warnThrottled("notification HUD render", t);
            }
        });
        LOGGER.info("autoVoidgloom encounter observer initialized");
    }

    private void onTick(Minecraft client) {
        boolean togglePressed = pressed(toggle);
        boolean replayPressed = pressed(replayKey);
        boolean recordPressed = pressed(recordKey);
        boolean routePressed = pressed(routeKey);
        live = null;
        if (!isEligibleWorld(client) || client.player.isDeadOrDying()) {
            if (client.level == level && client.player == player && !pendingOutcomes.isEmpty() && recorder != null) {
                record(new Frame(Frame.VERSION, session, tick, player.getGameProfile().name(),
                        List.of(), List.of(), pendingOutcomes));
            }
            if (level != null) clearWorld();
            return;
        }
        if (level != client.level || player != client.player) {
            clearWorld();
            level = client.level;
            player = client.player;
        }
        if (togglePressed) {
            enabled = !enabled;
            if (!enabled) {
                clearReplay();
                closeRecorder();
                route = null;
            }
            ModNotificationHud.pushToast(
                    enabled ? ModNotificationHud.Level.INFO : ModNotificationHud.Level.WARNING,
                    "Observer HUD",
                    enabled ? "Telemetry overlay active" : "Telemetry overlay hidden");
        }
        if (replayPressed) {
            if (replayTracker == null && replayLoad == null) {
                enabled = true;
                route = null;
                closeRecorder();
                ZealotFarmController.stop(client);
                openReplay();
                ModNotificationHud.pushToast(ModNotificationHud.Level.INFO, "Replay Loader", "Loading encounter replay");
            } else {
                clearReplay();
                ModNotificationHud.pushToast(ModNotificationHud.Level.INFO, "Replay Stopped", "Returned to live observer");
            }
        }
        if (client.isPaused()) return;
        finishReplayLoad();
        if (replayTracker != null) {
            if (cursor < replay.size()) replayTracker.accept(replay.get(cursor++));
            return;
        }
        if (!enabled && !ZealotFarmController.isActive()) {
            clearLive();
            return;
        }
        int desiredTier = Math.clamp(local.voidgloom.config.ModConfig.getInstance().slayerTier, 1, 4);
        if (sampler == null) {
            session = UUID.randomUUID();
            tick = 0;
            liveTrackerTier = desiredTier;
            liveTracker = new FightTracker(session, client.player.getGameProfile().name(), liveTrackerTier);
            sampler = new ClientSampler();
        } else if (liveTracker != null && liveTracker.trackedBoss() == null && liveTrackerTier != desiredTier) {
            session = UUID.randomUUID();
            tick = 0;
            liveTrackerTier = desiredTier;
            liveTracker = new FightTracker(session, client.player.getGameProfile().name(), liveTrackerTier);
        }
        if (recordPressed && enabled && replayLoad == null) {
            if (recorder == null) {
                openRecorder();
                if (recorder != null) {
                    ModNotificationHud.pushToast(ModNotificationHud.Level.SUCCESS, "Recording Started", notice);
                } else {
                    ModNotificationHud.pushToast(ModNotificationHud.Level.CRITICAL, "Recording Failed", notice);
                }
            } else {
                closeRecorder();
                ModNotificationHud.pushToast(ModNotificationHud.Level.INFO, "Recording Saved", "Capture finalized");
            }
        }
        Frame frame = sampler.sample(level, client.player, session, tick++, liveTracker.trackedBoss());
        if (!pendingOutcomes.isEmpty()) {
            var signals = new ArrayList<>(frame.signals());
            signals.addAll(pendingOutcomes);
            frame = new Frame(frame.version(), frame.session(), frame.tick(), frame.player(), frame.bodies(), frame.labels(), signals);
            pendingOutcomes.clear();
        }
        var observation = liveTracker.acceptLive(frame, ZealotFarmController.isActive());
        // Replay loading still permits a live HUD, with the controller suspended until replay exits.
        if (replayLoad == null) {
            live = observation;
            liveVisualLevel = level;
            liveVisualView = observation.view();
        }
        if (recorder != null) record(frame);
        if (routePressed && enabled) {
            route = previewRoute(client, observation.view());
            ModNotificationHud.pushToast(ModNotificationHud.Level.INFO, "Route Preview", route);
        }
    }

    private static String previewRoute(Minecraft client, FightTracker.View view) {
        boolean available = FabricLoader.getInstance().getModContainer("baritone")
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString().equals("1.19.0"))
                .orElse(false);
        if (!available) return "Baritone preview requires 1.19.0 (unoptimized Fabric)";

        var glyph = view.glyphs().stream().filter(value -> value.stage() == FightTracker.GlyphStage.LANDED)
                .min(Comparator.comparing(FightTracker.Glyph::deadline)).orElse(null);
        BlockPos target;
        if (glyph != null) {
            var position = glyph.position();
            target = BlockPos.containing(position.x(), position.y(), position.z());
        } else if (client.player.pick(24, 1.0f, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            target = hit.getBlockPos().above();
        } else {
            return "Baritone  |  look at a destination block";
        }
        if (!client.level.hasChunk(target.getX() >> 4, target.getZ() >> 4)
                || target.distSqr(client.player.blockPosition()) > 32 * 32) {
            return "Baritone  |  destination outside the local preview area";
        }

        try {
            BaritonePreview.Route route = BaritonePreview.preview(client, target, glyph != null);
            if (route == null) return "Baritone  |  complete route unavailable";
            int steps = route.positions().size() - 1;
            if (steps == 0) return "Baritone  |  already at the destination";
            BlockPos first = route.positions().get(1);
            return String.format(Locale.ROOT, "Baritone  |  %d steps  ~%.1fs  |  next %d %d %d", steps,
                    route.ticks() / 20, first.getX(), first.getY(), first.getZ());
        } catch (RuntimeException | LinkageError exception) {
            LOGGER.warn("Cannot calculate a local route with Baritone", exception);
            return "Baritone  |  preview error, see latest.log";
        }
    }

    static boolean isEligibleWorld(Minecraft client) {
        return client != null && client.level != null && client.player != null;
    }

    static boolean isPrivateWorld(Minecraft client) {
        if (!isEligibleWorld(client)) return false;
        var integratedServer = client.getSingleplayerServer();
        return client.isLocalServer() && integratedServer != null && !integratedServer.isPublished();
    }

    private static boolean pressed(KeyMapping binding) {
        boolean pressed = false;
        while (binding.consumeClick()) pressed = true;
        return pressed;
    }

    private String mode() {
        if (replayLoad != null) return "Loading replay";
        if (replayTracker != null) {
            return cursor == replay.size() ? "Replay complete" : "Replay  " + cursor + "/" + replay.size();
        }
        if (recorder != null) return "Recording";
        if (ZealotFarmController.isActive()) return "Engine on";
        Minecraft client = Minecraft.getInstance();
        return isPrivateWorld(client) ? "Private world" : "autoVoidgloom";
    }

    private void openReplay() {
        Path input = directory.resolve("replay.jsonl");
        notice = null;
        replayLoad = new FutureTask<>(() -> {
            try {
                return Replay.read(input);
            } catch (java.nio.file.NoSuchFileException absent) {
                try (InputStream demo = ObserverClient.class.getResourceAsStream("/demo/voidgloom-t4.jsonl")) {
                    if (demo == null) throw new IOException("Bundled replay is missing");
                    return Replay.read(new InputStreamReader(demo, StandardCharsets.UTF_8));
                }
            }
        });
        Thread.ofVirtual().name("autoVoidgloom replay loader").start(replayLoad);
    }

    private void finishReplayLoad() {
        if (replayLoad == null || !replayLoad.isDone()) return;
        try {
            replay = replayLoad.get();
            Frame first = replay.getFirst();
            replayTracker = new FightTracker(first.session(), first.player());
            cursor = 0;
            clearLive();
            liveVisualView = null;
            liveVisualLevel = null;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException exception) {
            notice = "Replay error. See latest.log.";
            ModNotificationHud.pushToast(ModNotificationHud.Level.CRITICAL, "Replay Load Error", notice);
            LOGGER.warn("Cannot load the local Voidgloom replay", exception.getCause());
        } finally {
            replayLoad = null;
        }
    }

    private void clearReplay() {
        if (replayLoad != null) replayLoad.cancel(true);
        if (replayTracker != null || replayLoad != null) notice = null;
        replayLoad = null;
        replayTracker = null;
        replay = List.of();
        cursor = 0;
    }

    private void observeOutcome(Minecraft client, String text) {
        if (liveTracker == null || level != client.level || player != client.player) return;
        UUID boss = liveTracker.trackedBoss();
        Frame.SignalKind kind = outcomeKind(text);
        if (boss == null || kind == null) return;
        Frame.Signal signal = new Frame.Signal(kind, boss, null, null);
        if (!pendingOutcomes.contains(signal)) pendingOutcomes.add(signal);
    }

    static String extractBatphoneCommand(Component message) {
        if (message == null) return null;
        ClickEvent event = message.getStyle().getClickEvent();
        if (event instanceof ClickEvent.RunCommand runCmd) {
            String cmd = runCmd.command();
            if (cmd != null) {
                String trimmed = cmd.strip();
                if (trimmed.startsWith("/")) trimmed = trimmed.substring(1).strip();
                if (trimmed.toLowerCase(Locale.ROOT).startsWith("cb ")) {
                    return trimmed;
                }
            }
        }
        for (Component sibling : message.getSiblings()) {
            String found = extractBatphoneCommand(sibling);
            if (found != null) return found;
        }
        return null;
    }

    static Frame.SignalKind outcomeKind(String text) {
        String message = ChatFormatting.stripFormatting(text).strip().lines().findFirst().orElse("").strip();
        return switch (message) {
            case "SLAYER QUEST COMPLETE!", "NICE! SLAYER BOSS SLAIN!" -> Frame.SignalKind.SUCCESS;
            case "SLAYER QUEST FAILED!", "YOU DIED! SLAYER QUEST FAILED!", "Your Slayer Quest has been cancelled!" -> Frame.SignalKind.FAILED;
            default -> null;
        };
    }

    private void openRecorder() {
        try {
            String filename = "capture-" + UUID.randomUUID() + ".jsonl";
            recorder = new Replay.Recorder(directory.resolve(filename));
            notice = filename;
        } catch (IOException exception) {
            notice = "Cannot start recording. See latest.log.";
            LOGGER.warn("Cannot create a local Voidgloom recording", exception);
        }
    }

    private void record(Frame frame) {
        try {
            if (!recorder.append(frame)) {
                closeRecorder();
                notice = "Recording limit reached. Capture saved.";
            }
        } catch (IOException exception) {
            closeRecorder();
            notice = "Recording error. See latest.log.";
            LOGGER.warn("Cannot write the local Voidgloom recording", exception);
        }
    }

    private void closeRecorder() {
        if (recorder == null) return;
        try {
            recorder.close();
        } catch (IOException exception) {
            notice = "Cannot close recording. See latest.log.";
            LOGGER.warn("Cannot close the local Voidgloom recording", exception);
        } finally {
            recorder = null;
        }
    }

    private void clearLive() {
        hudSampler = new HudSampler();
        hudTelemetry = HudTelemetry.unavailable(null);
        lastEarlyOverlay = null;
        liveTracker = null;
        sampler = null;
        live = null;
        liveVisualView = null;
        liveVisualLevel = null;
        pendingOutcomes.clear();
    }

    private void clearWorld() {
        closeRecorder();
        clearReplay();
        clearLive();
        level = null;
        player = null;
        notice = null;
        route = null;
    }
}
