package local.voidgloom.engine;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Path;

import com.mojang.blaze3d.platform.InputConstants;
import local.voidgloom.config.ModConfig;
import local.voidgloom.gui.ModNotificationHud;
import local.voidgloom.gui.SkyblockerConfigBridge;
import local.voidgloom.gui.VoidgloomConfigScreen;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public final class KeyInputHandler {
    private static KeyMapping toggleKey;
    private static KeyMapping menuKey;
    private static KeyMapping abortKey;
    private static Path options;
    private static boolean lastAbortDown = false;
    private static WeakReference<Screen> activeConfigScreen = new WeakReference<>(null);

    private KeyInputHandler() { }

    static void register() {
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("autovoidgloom", "category"));
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.autovoidgloom.toggle",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_K,
                category
        ));
        menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.autovoidgloom.menu",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT,
                category
        ));
        abortKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.autovoidgloom.abort",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_U,
                category
        ));
        options = FabricLoader.getInstance().getConfigDir().resolve("voidgloom-observer").resolve("engine.properties");
    }

    public static KeyMapping abortKey() { return abortKey; }
    public static KeyMapping toggleKey() { return toggleKey; }
    public static KeyMapping menuKey() { return menuKey; }
    public static Path optionsPath() { return options; }

    public static Screen createConfigScreen(Screen parent) {
        ModConfig cfg = ModConfig.getInstance();
        Screen screen = null;
        if (cfg.uiBackend != ModConfig.UiBackend.BUILT_IN && FabricLoader.getInstance().isModLoaded("dandelion")) {
            try {
                screen = SkyblockerConfigBridge.createScreen(parent);
            } catch (Throwable error) {
                AutoFarmMod.LOGGER.warn("Falling back to built-in config screen after Dandelion UI failure", error);
            }
        }
        if (screen == null) {
            screen = new VoidgloomConfigScreen(parent);
        }
        activeConfigScreen = new WeakReference<>(screen);
        return screen;
    }

    public static void tick(Minecraft client, boolean liveMode) {
        // Emergency Abort executes even when a GUI screen is open or paused
        boolean abortTriggered = false;
        while (abortKey != null && abortKey.consumeClick()) {
            abortTriggered = true;
        }
        // Poll both keyboard and mouse bindings while screens consume vanilla input.
        if (abortKey != null && client != null && client.getWindow() != null) {
            InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(abortKey);
            boolean isDown = false;
            if (bound != null && bound != InputConstants.UNKNOWN) {
                if (bound.getType() == InputConstants.Type.KEYSYM) {
                    isDown = InputConstants.isKeyDown(client.getWindow(), bound.getValue());
                } else if (bound.getType() == InputConstants.Type.MOUSE) {
                    isDown = GLFW.glfwGetMouseButton(client.getWindow().handle(), bound.getValue()) == GLFW.GLFW_PRESS;
                }
            }
            if (isDown && !lastAbortDown) {
                boolean isCapturing = client.gui != null
                        && client.gui.screen() instanceof VoidgloomConfigScreen cs && cs.isCapturing();
                if (!isCapturing) {
                    abortTriggered = true;
                }
            }
            lastAbortDown = isDown;
        }
        if (abortTriggered && client != null) {
            ZealotFarmController.emergencyAbort(client);
        }

        while (menuKey != null && menuKey.consumeClick()) {
            if (client != null && client.gui != null) {
                Runnable openTask = () -> {
                    Screen current = client.gui.screen();
                    if (current != null && (current instanceof VoidgloomConfigScreen
                            || current == activeConfigScreen.get())) {
                        current.onClose();
                    } else {
                        client.gui.setScreen(createConfigScreen(current));
                    }
                };
                if (!client.isSameThread()) client.execute(openTask);
                else openTask.run();
            }
        }

        boolean pressed = false;
        if (toggleKey != null) {
            while (toggleKey.consumeClick()) pressed = true;
        }

        if (!pressed || client == null || client.player == null || (client.gui != null && client.gui.screen() != null) || client.isPaused() || !liveMode) return;
        try {
            boolean active = ZealotFarmController.toggle(client, options);
            String gearWarn = active ? ZealotFarmController.gearNotice() : null;
            String msg = "autoVoidgloom: " + (active ? "ON" : "OFF");
            if (gearWarn != null && !gearWarn.isBlank()) {
                msg += " (" + gearWarn + ")";
            }
            client.player.sendOverlayMessage(Component.literal(msg));
            String detail = (gearWarn != null && !gearWarn.isBlank())
                    ? gearWarn
                    : ("Tier " + ModConfig.getInstance().slayerTier + "  •  " + (active ? "Engaged" : "Disarmed"));
            ModNotificationHud.notifyActivation(active, false, detail);
        } catch (IOException exception) {
            AutoFarmMod.LOGGER.warn("Cannot read Slayer engine settings", exception);
            client.player.sendOverlayMessage(Component.literal("autoVoidgloom: " + exception.getMessage()));
            ModNotificationHud.pushToast(ModNotificationHud.Level.CRITICAL, "Engine Settings Error", exception.getMessage());
        }
    }
}
