package local.voidgloom.fabric;

import com.google.gson.JsonParser;
import local.voidgloom.engine.AutoFarmMod;
import local.voidgloom.engine.KeyInputHandler;
import local.voidgloom.engine.ZealotFarmController;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.world.entity.Entity;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarFile;

/** Checks the packaged mod, including class resolution when legacy Auto Farm is loaded first. */
public final class LaunchCompatibilityChecks {
    private LaunchCompatibilityChecks() { }

    public static void main(String[] args) throws Exception {
        Path artifact = Path.of(args[0]).toRealPath();
        try (JarFile jar = new JarFile(artifact.toFile())) {
            require(jar.stream().noneMatch(entry -> entry.getName().startsWith("net/autofarm/")),
                    "The mod must not package classes owned by legacy Auto Farm");
            var metadata = JsonParser.parseString(new String(
                    jar.getInputStream(jar.getJarEntry("fabric.mod.json")).readAllBytes(),
                    StandardCharsets.UTF_8)).getAsJsonObject();
            require(metadata.getAsJsonObject("depends").get("baritone").getAsString().equals("1.19.0"),
                    "Fabric checks the required Baritone version before client initialization");
            var entrypoints = metadata.getAsJsonObject("entrypoints").getAsJsonArray("client");
            boolean engineEntrypoint = false;
            for (var entrypoint : entrypoints) {
                String name = entrypoint.getAsString();
                require(name.startsWith("local.voidgloom."), "Entrypoints must use the mod's namespace");
                Class<?> type = Class.forName(name, false, LaunchCompatibilityChecks.class.getClassLoader());
                require(ClientModInitializer.class.isAssignableFrom(type), "Client entrypoint implements Fabric API");
                require(jar.getJarEntry(name.replace('.', '/') + ".class") != null,
                        "Client entrypoint is present in the artifact");
                engineEntrypoint |= name.equals(AutoFarmMod.class.getName());
            }
            require(engineEntrypoint, "Metadata points to the relocated engine entrypoint");
            byte[] keyHandler = jar.getInputStream(jar.getJarEntry(
                    KeyInputHandler.class.getName().replace('.', '/') + ".class")).readAllBytes();
            String constants = new String(keyHandler, StandardCharsets.ISO_8859_1);
            require(!constants.contains("key.autofarm."), "Key mapping IDs do not reuse legacy Auto Farm IDs");
        }

        for (Class<?> type : List.of(AutoFarmMod.class, KeyInputHandler.class, ZealotFarmController.class)) {
            Path loadedFrom = Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
            require(Files.isSameFile(loadedFrom, artifact), "Engine resolves from the packaged mod: " + type.getName());
        }
        require(ZealotFarmController.class.getMethod("visualTarget").getReturnType() == Entity.class,
                "Renderer callback resolves to the engine API");
        ZealotFarmController.class.getMethod("visualRoute");
        ZealotFarmController.class.getMethod("visualDestination");
        require(ZealotFarmController.visualTarget() == null, "Renderer callback is callable before engine activation");
        require(ZealotFarmController.visualRoute().isEmpty(), "Route callback is callable before engine activation");
        require(ZealotFarmController.visualDestination() == null, "Destination callback is callable before engine activation");

        if (args.length > 1) {
            Class<?> legacy = Class.forName("net.autofarm.mod.ZealotFarmController", false,
                    LaunchCompatibilityChecks.class.getClassLoader());
            require(legacy != ZealotFarmController.class, "Legacy and new controllers remain distinct");
            Path loadedFrom = Path.of(legacy.getProtectionDomain().getCodeSource().getLocation().toURI());
            require(Files.isSameFile(loadedFrom, Path.of(args[1])), "Legacy controller loads from the supplied legacy JAR");
            System.out.println("PASS packaged engine and renderer callbacks coexist with legacy Auto Farm loaded first");
        }
        System.out.println("PASS packaged client entrypoints, isolated engine classes, key mapping namespace and required Baritone dependency");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
