package local.voidgloom.engine;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Optional runtime bridge to coexist cleanly with standalone AutoFarm (`autofarm`) without
 * compile-time coupling. When Auto Voidgloom starts, any active external AutoZealotFarm /
 * AutoCropFarm loop is cleanly paused; conversely, if the user explicitly enables AutoFarm later,
 * Auto Voidgloom steps aside instead of fighting for player controls.
 */
final class AutoFarmBridge {
    private AutoFarmBridge() { }

    static boolean isExternalAutoFarmActive() {
        try {
            var loader = FabricLoader.getInstance();
            if (loader == null || !loader.isModLoaded("autofarm")) return false;
            return isControllerActive("net.autofarm.mod.ZealotFarmController")
                    || isControllerActive("net.autofarm.mod.AutoFarmController");
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean disableExternalAutoFarm() {
        try {
            var loader = FabricLoader.getInstance();
            if (loader == null || !loader.isModLoaded("autofarm")) return false;
            boolean disabled = false;
            if (isControllerActive("net.autofarm.mod.ZealotFarmController")) {
                toggleController("net.autofarm.mod.ZealotFarmController");
                disabled = true;
            }
            if (isControllerActive("net.autofarm.mod.AutoFarmController")) {
                toggleController("net.autofarm.mod.AutoFarmController");
                disabled = true;
            }
            return disabled;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isControllerActive(String className) throws ReflectiveOperationException {
        Class<?> clazz = Class.forName(className, false, AutoFarmBridge.class.getClassLoader());
        return Boolean.TRUE.equals(clazz.getMethod("isActive").invoke(null));
    }

    private static void toggleController(String className) throws ReflectiveOperationException {
        Class<?> clazz = Class.forName(className, false, AutoFarmBridge.class.getClassLoader());
        clazz.getMethod("toggleActive").invoke(null);
    }
}
