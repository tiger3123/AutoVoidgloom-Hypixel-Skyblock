package local.voidgloom.fabric;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

import baritone.api.BaritoneAPI;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalNear;
import baritone.api.pathing.movement.ActionCosts;
import baritone.api.utils.BetterBlockPos;
import baritone.pathing.movement.CalculationContext;
import baritone.pathing.precompute.PrecomputedData;
import baritone.utils.BlockStateInterface;
import baritone.utils.pathing.BetterWorldBorder;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.Window;
import local.voidgloom.core.FightTracker;
import local.voidgloom.core.FightTracker.GlyphStage;
import local.voidgloom.core.FightTracker.Status;
import local.voidgloom.core.Frame.SignalKind;
import local.voidgloom.core.SkyblockItemResolver;
import local.voidgloom.combat.SurvivalController;
import local.voidgloom.config.ModConfig;
import local.voidgloom.fabric.kinematics.HumanAimEngine;
import local.voidgloom.fabric.kinematics.StochasticInputEngine;
import local.voidgloom.safety.FailsafeController;
import local.voidgloom.safety.WatchdogDetector;
import local.voidgloom.engine.QuestController;
import local.voidgloom.engine.SlayerMenuAutomator;
import local.voidgloom.engine.ZealotFarmController;
import net.minecraft.SharedConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer.MultiplayerScope;
import net.minecraft.util.thread.BlockableEventLoop;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

public final class FabricAdapterChecks {
    private static final String PLAYER = "LocalTester";

    private FabricAdapterChecks() { }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var client = fixture(Minecraft.class);
        var level = fixture(TestLevel.class);
        var player = fixture(TestPlayer.class);
        var server = fixture(IntegratedServer.class);
        client.player = player;
        client.level = level;
        field(Minecraft.class, "singleplayerServer").set(client, server);
        field(Minecraft.class, "isLocalServer").setBoolean(client, false);
        field(IntegratedServer.class, "multiplayerScope").set(server, MultiplayerScope.OFF);
        require(!ObserverClient.isPrivateWorld(client), "Joined server is not private singleplayer");
        require(ObserverClient.isEligibleWorld(client), "Joined remote server (Hypixel) is eligible in passive observer mode");
        field(Minecraft.class, "isLocalServer").setBoolean(client, true);
        field(IntegratedServer.class, "multiplayerScope").set(server, MultiplayerScope.LAN);
        require(!ObserverClient.isPrivateWorld(client), "Published LAN world is not private singleplayer");
        require(ObserverClient.isEligibleWorld(client), "LAN world is eligible in passive observer mode");
        field(IntegratedServer.class, "multiplayerScope").set(server, MultiplayerScope.OFF);
        require(ObserverClient.isPrivateWorld(client), "Private singleplayer is recognized");
        require(ObserverClient.isEligibleWorld(client), "Private singleplayer is eligible");
        client.player = null;
        require(!ObserverClient.isEligibleWorld(client), "Null player is rejected");
        client.player = player;
        client.level = null;
        require(!ObserverClient.isEligibleWorld(client), "Null level is rejected");
        client.level = level;
        require(ObserverClient.outcomeKind(" §aSLAYER QUEST COMPLETE!") == SignalKind.SUCCESS, "Formatted server success");
        require(ObserverClient.outcomeKind("  §aNICE! SLAYER BOSS SLAIN!") == SignalKind.SUCCESS, "Formatted slain banner success");
        require(ObserverClient.outcomeKind("YOU DIED! SLAYER QUEST FAILED!\nYou were killed by Voidgloom Seraph")
                == SignalKind.FAILED, "Multi-line server failure");
        require(ObserverClient.outcomeKind("OtherPlayer: SLAYER QUEST COMPLETE!") == null, "Player chat is not an outcome");
        System.out.println("PASS 26.2 client gate supports remote servers (Hypixel) and local worlds in passive mode");

        var boss = entity(TestBoss.class, 0, 64);
        var owner = entity(TestStand.class, 0, 67);
        owner.label = Component.literal(PLAYER + "'s SLAYER BOSS");
        var marker = entity(TestStand.class, 2, 66);
        var stackConstructor = ItemStack.class.getDeclaredConstructor(Holder.class, int.class, PatchedDataComponentMap.class);
        stackConstructor.setAccessible(true);
        marker.helmet = stackConstructor.newInstance(Holder.direct(Items.BEACON), 1,
                new PatchedDataComponentMap(DataComponentMap.EMPTY));
        var secondMarker = entity(TestStand.class, -2, 66);
        secondMarker.helmet = marker.helmet;
        var existing = new BlockPos(1, 64, 0);
        var target = new BlockPos(3, 64, 0);
        var secondTarget = new BlockPos(-3, 64, 0);
        level.blocks = new HashMap<>(Map.of(existing, Blocks.BEACON.defaultBlockState()));
        level.entities = List.of(boss, owner);

        var sampler = new ClientSampler();
        UUID session = UUID.randomUUID();
        var tracker = new FightTracker(session, PLAYER);
        for (int tick = 0; tick <= 9; tick++) {
            if (tick == 1) boss.held = Blocks.BEACON.defaultBlockState();
            if (tick == 2) {
                boss.held = null;
                level.entities = List.of(boss, owner, marker);
            }
            if (tick == 4) {
                level.entities = List.of(boss, owner);
                level.blocks.put(target, Blocks.BEACON.defaultBlockState());
            }
            if (tick == 5) boss.held = Blocks.BEACON.defaultBlockState();
            if (tick == 6) {
                boss.held = null;
                level.entities = List.of(boss, owner, secondMarker);
            }
            if (tick == 7) level.entities = List.of(boss, owner);
            if (tick == 8) level.blocks.put(secondTarget, Blocks.BEACON.defaultBlockState());
            if (tick == 9) level.blocks.remove(target);
            var view = tracker.accept(sampler.sample(level, player, session, tick, tracker.trackedBoss()));
            if (tick == 1) require(view.status() == Status.TRACKING && view.holdingBeacon(), "Owner and carry sampled");
            if (tick == 2 || tick == 3) require(view.glyphs().getFirst().stage() == GlyphStage.FLYING,
                    "Previously existing block cannot become landing");
            if (tick == 4) require(view.glyphs().getFirst().stage() == GlyphStage.LANDED
                    && view.glyphs().getFirst().position().x() == target.getX(), "New block confirms landing");
            if (tick == 7) require(view.glyphs().getLast().stage() == GlyphStage.FLYING,
                    "Marker despawn receives a short block synchronization grace period");
            if (tick == 8) require(view.glyphs().stream().allMatch(glyph -> glyph.stage() == GlyphStage.LANDED),
                    "Late block update can confirm a second landing while the first is present");
            if (tick == 9) require(view.glyphs().getFirst().stage() == GlyphStage.MISSING
                    && view.glyphs().getLast().stage() == GlyphStage.LANDED,
                    "Block disappearance changes only its own unresolved glyph");
        }
        System.out.println("PASS 26.2 entity sampling, carry-to-flight transition and local beacon block changes");
        verifyEngineShutdown(client, player);
        verifyBaritone(client, level);
        verifyBackendAdapter(client, player);
        verifyV3AbortModesAndAutoQuestGate(client, player);
        verifyV4LookAtSafetyAndPathfinding(client, level, player);
    }

    private static void verifyEngineShutdown(Minecraft client, TestPlayer player) throws Exception {
        client.gameMode = fixture(MultiPlayerGameMode.class);
        var options = fixture(Options.class);
        var category = KeyMapping.Category.MOVEMENT;
        var forward = new KeyMapping("key.autovoidgloom.test.forward", GLFW.GLFW_KEY_W, category);
        var jump = new KeyMapping("key.autovoidgloom.test.jump", GLFW.GLFW_KEY_SPACE, category);
        var sprint = new KeyMapping("key.autovoidgloom.test.sprint", GLFW.GLFW_KEY_LEFT_CONTROL, category);
        field(Options.class, "keyUp").set(options, forward);
        field(Options.class, "keyJump").set(options, jump);
        field(Options.class, "keySprint").set(options, sprint);
        field(Options.class, "toggleSprint").set(options, OptionInstance.createBoolean("autovoidgloom.test.sprint", false));
        var clientOptions = field(Minecraft.class, "options");
        clientOptions.set(client, options);
        var clientWindow = field(Minecraft.class, "window");
        clientWindow.set(client, fixture(Window.class)); // An unfocused client avoids native input in this fixture.
        var position = field(Entity.class, "position");
        var toggle = ZealotFarmController.class.getDeclaredMethod("toggle", Minecraft.class, Path.class);
        toggle.setAccessible(true);
        Path defaults = Path.of("absent-engine.properties");
        try {
            position.set(player, new Vec3(0, -0.01, 0));
            require(!(boolean) toggle.invoke(null, client, defaults), "Engine cannot start below Y=0");
            position.set(player, new Vec3(0, 0, 0));
            require((boolean) toggle.invoke(null, client, defaults), "Engine can start at Y=0");
            jump.setDown(true); // Already held by the player when the engine requests movement.
            holdEngineMovement(client);
            require(forward.isDown() && jump.isDown() && sprint.isDown(), "Fall fixture starts with movement held");
            position.set(player, new Vec3(0, -0.01, 0));
            ZealotFarmController.tick(client, null);
            require(!ZealotFarmController.isActive() && player.overlay.contains("Y=0"), "Falling below Y=0 stops the engine");
            require(!forward.isDown() && !sprint.isDown() && jump.isDown(), "Fall releases only engine-owned keys");
            jump.setDown(false);

            position.set(player, new Vec3(0, 64, 0));
            ZealotFarmController.tick(client, null);
            require(!ZealotFarmController.isActive(), "Moving above Y=0 cannot restart the engine");
            require((boolean) toggle.invoke(null, client, defaults), "Engine can restart manually after recovery");
            holdEngineMovement(client);
            require(forward.isDown() && jump.isDown() && sprint.isDown(), "Death fixture starts with movement held");
            player.dead = true;
            ZealotFarmController.tick(client, null);
            require(!ZealotFarmController.isActive(), "Death stops the engine");
            require(!forward.isDown() && !jump.isDown() && !sprint.isDown(), "Death releases all engine-held keys");
        } finally {
            ZealotFarmController.stop(client);
            player.dead = false;
            client.gameMode = null;
            clientOptions.set(client, null);
            clientWindow.set(client, null);
        }
        System.out.println("PASS fall/death shutdown releases engine-owned movement and requires manual reactivation");
    }

    private static void holdEngineMovement(Minecraft client) throws Exception {
        var controller = field(ZealotFarmController.class, "run").get(null);
        var movement = field(ZealotFarmController.class, "movement").get(controller);
        var update = movement.getClass().getDeclaredMethod("update", Minecraft.class, boolean.class, boolean.class);
        update.setAccessible(true);
        update.invoke(movement, client, true, true);
    }

    private static void verifyBackendAdapter(Minecraft client, TestPlayer player) throws Exception {
        var options = fixture(Options.class);
        for (String name : List.of("keyUp", "keyDown", "keyLeft", "keyRight", "keyJump", "keyShift", "keySprint", "keyAttack", "keyUse")) {
            field(Options.class, name).set(options, new KeyMapping("key.autovoidgloom.backend." + name, GLFW.GLFW_KEY_UNKNOWN, KeyMapping.Category.MOVEMENT));
        }
        field(Options.class, "toggleSprint").set(options, OptionInstance.createBoolean("autovoidgloom.backend.sprint", false));
        field(Minecraft.class, "options").set(client, options);
        field(Minecraft.class, "window").set(client, fixture(Window.class));
        var gameMode = fixture(TestGameMode.class);
        client.gameMode = gameMode;
        var network = fixture(TestConnection.class);
        network.online = true;
        var listener = fixture(TestListener.class);
        listener.network = network;
        field(LocalPlayer.class, "connection").set(player, listener);
        player.inventory = new Inventory(player, new EntityEquipment());
        ItemStack wand = new ItemStack(Items.STICK);
        wand.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Wand of Atonement"));
        ItemStack katana = new ItemStack(Items.DIAMOND_SWORD);
        katana.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Atomsplit Katana"));
        player.inventory.setItem(1, wand);
        player.inventory.setItem(3, katana);
        player.inventory.setSelectedSlot(6);
        var toggle = ZealotFarmController.class.getDeclaredMethod("toggle", Minecraft.class, Path.class);
        toggle.setAccessible(true);
        ClientLevel previousLevel = client.level;
        try {
            require((boolean) toggle.invoke(null, client, Path.of("absent-engine.properties")), "Adapter fixture activates manually");
            Object controller = field(ZealotFarmController.class, "run").get(null);
            field(ZealotFarmController.class, "nowMs").setLong(controller, 1000);
            Class<?> adapterClass = Class.forName("local.voidgloom.engine.ZealotFarmController$Adapter");
            var constructor = adapterClass.getDeclaredConstructor(ZealotFarmController.class, Minecraft.class);
            constructor.setAccessible(true);
            Object adapter = constructor.newInstance(controller, client);
            var items = (SurvivalController.Actions) adapter;
            require(items.use(SurvivalController.Item.WAND) && gameMode.useSlot == 1 && player.inventory.getSelectedSlot() == 1,
                    "Ability selects its matching hotbar item and retains slot across ticks to prevent 0-tick burst");
            require(!items.use(SurvivalController.Item.KATANA) && gameMode.uses == 1, "Adapter enforces one item use per tick");
            field(ZealotFarmController.class, "tick").setLong(controller, 1);
            require(items.use(SurvivalController.Item.KATANA) && gameMode.useSlot == 3, "Next tick can use Soulcry");
            var attack = ZealotFarmController.class.getDeclaredMethod("attack", Minecraft.class, Entity.class, int.class);
            attack.setAccessible(true);
            attack.invoke(controller, client, player, 0);
            require(gameMode.attackSlot == 3 && player.inventory.getSelectedSlot() == 3, "Default boss attacks select Katana and retain the slot");
            var hud = ZealotFarmController.hudTelemetry(1);
            require(hud.running() && hud.cps() == 1 && hud.safety() == FailsafeController.State.NORMAL,
                    "HUD CPS counts the dispatched attack and exposes the running safety state");
            options.keyUp.setDown(true);
            options.keyAttack.setDown(true);
            options.keyUse.setDown(true);
            var safety = (FailsafeController) field(ZealotFarmController.class, "failsafe").get(controller);
            var actions = (FailsafeController.Actions) adapter;
            safety.update(new WatchdogDetector.Threat(WatchdogDetector.ThreatLevel.CRITICAL, UUID.randomUUID(), null), 1, 1000, actions);
            require(!ZealotFarmController.isActive() && !options.keyUp.isDown() && !options.keyAttack.isDown() && !options.keyUse.isDown(),
                    "Emergency abort locks the live macro and clears movement, attack and use input");
            require(!items.use(SurvivalController.Item.WAND), "Emergency lock rejects utility actions");
            require(ZealotFarmController.hudTelemetry(1).safety() == FailsafeController.State.EMERGENCY_ABORT,
                    "HUD preserves emergency status while the engine is locked");
            safety.update(WatchdogDetector.Threat.none(), 4, 1150, actions);
            require(listener.commands == 1 && (listener.command.equals("lobby") || listener.command.equals("hub")), "Live adapter sends the slashless lobby/hub command");
            // A lobby warp can replace the level before the emergency disconnect timer expires.
            client.level = null;
            field(ZealotFarmController.class, "tick").setLong(controller, 23);
            ZealotFarmController.tick(client, null);
            require(network.disconnects == 1 && safety.locked(), "Disconnect deadline survives level replacement and absent observations");
            client.level = previousLevel;
            require((boolean) toggle.invoke(null, client, Path.of("absent-engine.properties")) && ZealotFarmController.isActive(),
                    "Only a manual toggle replaces the locked controller");
        } finally {
            ZealotFarmController.stop(client);
            client.level = previousLevel;
            client.gameMode = null;
            field(Minecraft.class, "options").set(client, null);
            field(Minecraft.class, "window").set(client, null);
            field(LocalPlayer.class, "connection").set(player, null);
        }
        System.out.println("PASS live hotbar use budget, Katana selection, emergency input cleanup, warp-surviving disconnect and manual unlock");
    }

    private static void verifyV3AbortModesAndAutoQuestGate(Minecraft client, TestPlayer player) throws Exception {
        var options = fixture(Options.class);
        for (String name : List.of("keyUp", "keyDown", "keyLeft", "keyRight", "keyJump", "keyShift", "keySprint", "keyAttack", "keyUse")) {
            field(Options.class, name).set(options, new KeyMapping("key.autovoidgloom.v3." + name, GLFW.GLFW_KEY_UNKNOWN, KeyMapping.Category.MOVEMENT));
        }
        field(Options.class, "toggleSprint").set(options, OptionInstance.createBoolean("autovoidgloom.v3.sprint", false));
        field(Minecraft.class, "options").set(client, options);
        field(Minecraft.class, "window").set(client, fixture(Window.class));
        client.gameMode = fixture(TestGameMode.class);
        ModConfig cfg = ModConfig.getInstance();
        ModConfig.FailsafeAction prevAction = cfg.failsafeAction;
        boolean prevAutoQuest = cfg.autoQuest;
        ClientLevel previousLevel = client.level;
        try {
            // 1. Verify LOBBY_AND_DISCONNECT survives macroEnabled=false after emergencyAbort(client)
            var net1 = fixture(TestConnection.class);
            net1.online = true;
            var lis1 = fixture(TestListener.class);
            lis1.network = net1;
            field(LocalPlayer.class, "connection").set(player, lis1);
            cfg.failsafeAction = ModConfig.FailsafeAction.LOBBY_AND_DISCONNECT;
            cfg.autoQuest = false;
            require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for abort action test");
            Object ctrl1 = field(ZealotFarmController.class, "run").get(null);
            var adapterCtor = Class.forName("local.voidgloom.engine.ZealotFarmController$Adapter")
                    .getDeclaredConstructor(ZealotFarmController.class, Minecraft.class);
            adapterCtor.setAccessible(true);
            Object adapter1 = adapterCtor.newInstance(ctrl1, client);
            ((FailsafeController.Actions) adapter1).command("slayer");
            require(lis1.commands == 0, "Adapter hard gate blocks /slayer when autoQuest=false");

            ZealotFarmController.emergencyAbort(client);
            require(!cfg.macroEnabled && !ZealotFarmController.isActive(), "emergencyAbort sets macroEnabled=false");
            var safety1 = (FailsafeController) field(ZealotFarmController.class, "failsafe").get(ctrl1);
            field(FailsafeController.class, "commandAt").setLong(safety1, (System.nanoTime() / 1_000_000) - 5);
            ZealotFarmController.tick(client, null);
            require(lis1.commands == 1 && (lis1.command.equals("lobby") || lis1.command.equals("hub")),
                    "LOBBY_AND_DISCONNECT command timer runs after emergencyAbort despite macroEnabled=false");
            for (int i = 0; i < 20; i++) ZealotFarmController.tick(client, null);
            require(net1.disconnects == 1, "LOBBY_AND_DISCONNECT disconnect timer runs after emergencyAbort");

            // 2. Verify LOBBY_ONLY never disconnects
            ZealotFarmController.stop(client);
            var net2 = fixture(TestConnection.class);
            net2.online = true;
            var lis2 = fixture(TestListener.class);
            lis2.network = net2;
            field(LocalPlayer.class, "connection").set(player, lis2);
            cfg.failsafeAction = ModConfig.FailsafeAction.LOBBY_ONLY;
            require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for LOBBY_ONLY");
            Object ctrl2 = field(ZealotFarmController.class, "run").get(null);
            ZealotFarmController.emergencyAbort(client);
            var safety2 = (FailsafeController) field(ZealotFarmController.class, "failsafe").get(ctrl2);
            field(FailsafeController.class, "commandAt").setLong(safety2, (System.nanoTime() / 1_000_000) - 5);
            for (int i = 0; i < 25; i++) ZealotFarmController.tick(client, null);
            require(lis2.commands == 1 && net2.disconnects == 0 && safety2.locked(),
                    "LOBBY_ONLY sends command once and never disconnects");

            // 3. Verify PAUSE_ONLY sends 0 commands and 0 disconnects
            ZealotFarmController.stop(client);
            var net3 = fixture(TestConnection.class);
            net3.online = true;
            var lis3 = fixture(TestListener.class);
            lis3.network = net3;
            field(LocalPlayer.class, "connection").set(player, lis3);
            cfg.failsafeAction = ModConfig.FailsafeAction.PAUSE_ONLY;
            require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for PAUSE_ONLY");
            Object ctrl3 = field(ZealotFarmController.class, "run").get(null);
            ZealotFarmController.emergencyAbort(client);
            var safety3 = (FailsafeController) field(ZealotFarmController.class, "failsafe").get(ctrl3);
            field(FailsafeController.class, "commandAt").setLong(safety3, (System.nanoTime() / 1_000_000) - 5);
            for (int i = 0; i < 25; i++) ZealotFarmController.tick(client, null);
            require(lis3.commands == 0 && net3.disconnects == 0 && safety3.locked(),
                    "PAUSE_ONLY freezes engine cleanly without sending commands or disconnecting");
        } finally {
            ZealotFarmController.stop(client);
            cfg.failsafeAction = prevAction;
            cfg.autoQuest = prevAutoQuest;
            client.level = previousLevel;
            client.gameMode = null;
            field(Minecraft.class, "options").set(client, null);
            field(Minecraft.class, "window").set(client, null);
            field(LocalPlayer.class, "connection").set(player, null);
        }
        System.out.println("PASS V3 emergencyAbort timer preservation across 3 actions and /slayer hard gate");
    }

    private static void verifyBaritone(Minecraft client, TestLevel level) throws Exception {
        field(Minecraft.class, "instance").set(null, client);
        field(Minecraft.class, "gameDirectory").set(client, new File("."));
        field(BlockableEventLoop.class, "pendingRunnables").set(client, new ConcurrentLinkedQueue<Runnable>());
        level.dimension = VanillaRegistries.createLookup().lookupOrThrow(Registries.DIMENSION_TYPE)
                .getOrThrow(BuiltinDimensionTypes.OVERWORLD).value();
        level.border = new WorldBorder();
        level.flatTerrain = true;
        level.blocks.clear();
        for (int z = -1; z <= 1; z++) {
            for (int y = 64; y <= 66; y++) level.blocks.put(new BlockPos(2, y, z), Blocks.STONE.defaultBlockState());
        }
        var state = fixture(TestBlockStates.class);
        state.level = level;
        // The full client normally binds item components when its resources load.
        BuiltInRegistries.ITEM.listElements().forEach(holder -> holder.bindComponents(DataComponentMap.EMPTY));
        var context = fixture(TestCalculation.class);
        field(CalculationContext.class, "world").set(context, level);
        field(CalculationContext.class, "bsi").set(context, state);
        field(CalculationContext.class, "baritone").set(context, BaritoneAPI.getProvider().getPrimaryBaritone());
        field(CalculationContext.class, "worldBorder").set(context, new BetterWorldBorder(level.border));
        field(CalculationContext.class, "precomputedData").set(context, new PrecomputedData());
        var start = new BetterBlockPos(0, 64, 0);
        var end = new BlockPos(5, 64, 0);
        // Warm the native pathfinder and movement classes before the short live calculation budget.
        BaritonePreview.calculate(start, new GoalBlock(end), context);
        var route = BaritonePreview.calculate(start, new GoalBlock(end), context);
        require(route != null && route.positions().getFirst().equals(start) && route.positions().getLast().equals(end),
                "Native Baritone A* finds the complete route");
        require(route.positions().stream().anyMatch(pos -> Math.abs(pos.getZ()) >= 2), "Route detours around the wall");
        require(route.ticks() > 0 && Double.isFinite(route.ticks()), "Valid Baritone cost estimate");
        var seg = BaritonePreview.calculateSegment(start, new GoalNear(new BlockPos(5, 64, 0), 2), context);
        require(seg != null && seg.positions().size() >= 2, "Baritone calculateSegment finds partial/goal-near route");
        level.blocks.put(end, Blocks.STONE.defaultBlockState());
        require(BaritonePreview.calculate(start, new GoalBlock(end), context) == null, "Partial or blocked route is rejected");
        level.blocks.clear();
        System.out.println("PASS Baritone 1.19.0 A* finds a detour and rejects a blocked goal");
    }

    private static void verifyV4LookAtSafetyAndPathfinding(Minecraft client, TestLevel level, TestPlayer player) throws Exception {
        var options = fixture(Options.class);
        for (String name : List.of("keyUp", "keyDown", "keyLeft", "keyRight", "keyJump", "keyShift", "keySprint", "keyAttack", "keyUse")) {
            field(Options.class, name).set(options, new KeyMapping("key.autovoidgloom.v4." + name, GLFW.GLFW_KEY_UNKNOWN, KeyMapping.Category.MOVEMENT));
        }
        field(Options.class, "toggleSprint").set(options, OptionInstance.createBoolean("autovoidgloom.v4.sprint", false));
        var sens = fixture(OptionInstance.class);
        field(OptionInstance.class, "value").set(sens, 0.5);
        field(Options.class, "sensitivity").set(options, sens);
        field(Minecraft.class, "options").set(client, options);
        field(Minecraft.class, "window").set(client, fixture(Window.class));
        client.gameMode = fixture(TestGameMode.class);
        List<Entity> prevEntities = level.entities;
        try {
            require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V4 lookAt & safety test");
            Object ctrl = field(ZealotFarmController.class, "run").get(null);
            field(ZealotFarmController.class, "nowMs").setLong(ctrl, 2000L);
            field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
            player.setYRot(720.0f);
            player.setXRot(0.0f);
            var lookAt = ZealotFarmController.class.getDeclaredMethod("lookAt", Minecraft.class, Vec3.class);
            lookAt.setAccessible(true);
            lookAt.invoke(ctrl, client, new Vec3(10, 65.6, 10));
            require(Math.abs(player.getYRot() - 720.0f) < 40.0f,
                    "lookAt preserves continuous Minecraft yaw across 720 deg without 360-deg camera whips: yaw=" + player.getYRot());

            var mob = entity(TestBoss.class, 3, 64);
            mob.invisible = true;
            level.entities = List.of(mob);
            var safetySamples = ZealotFarmController.class.getDeclaredMethod("safetySamples", UUID.class);
            safetySamples.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<WatchdogDetector.Sample> samples = (List<WatchdogDetector.Sample>) safetySamples.invoke(ctrl, new Object[] {null});
            require(!samples.isEmpty() && samples.stream().allMatch(WatchdogDetector.Sample::excluded),
                    "Non-player invisible entities are excluded from Watchdog/Spectator threat detection");

            player.inventory = new Inventory(player, new EntityEquipment());
            ItemStack wand = new ItemStack(Items.STICK);
            wand.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Wand of Atonement"));
            ItemStack katana = new ItemStack(Items.DIAMOND_SWORD);
            katana.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Atomsplit Katana"));
            player.inventory.setItem(1, wand);
            player.inventory.setItem(3, katana);
            player.inventory.setSelectedSlot(1);
            field(ZealotFarmController.class, "farmTarget").set(ctrl, mob.getUUID());
            var attackMethod = ZealotFarmController.class.getDeclaredMethod("attack", Minecraft.class, Entity.class, int.class);
            attackMethod.setAccessible(true);
            attackMethod.invoke(ctrl, client, mob, 0);
            require(player.inventory.getSelectedSlot() == 3,
                    "Farming and miniboss attacks switch back from utility Wand slot to Katana slot");

            ItemStack fallbackSword = new ItemStack(Items.NETHERITE_SWORD);
            fallbackSword.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Hyperion"));
            player.inventory.setItem(3, fallbackSword);
            player.inventory.setSelectedSlot(1);
            attackMethod.invoke(ctrl, client, mob, 0);
            require(player.inventory.getSelectedSlot() == 3,
                    "Players without Katana automatically use melee fallback weapon instead of utility Wand");

            ZealotFarmController.stop(client);
            ModConfig cfg = ModConfig.getInstance();
            ModConfig.MissingItemPolicy prevPolicy = cfg.missingItemPolicy;
            player.inventory.clearContent();
            try {
                cfg.missingItemPolicy = ModConfig.MissingItemPolicy.STRICT_ABORT_MISSING_CORE;
                require(!ZealotFarmController.start(client, Path.of("absent-engine.properties")),
                        "STRICT_ABORT_MISSING_CORE blocks start when core weapon/healing items are missing");
                cfg.missingItemPolicy = ModConfig.MissingItemPolicy.ADAPT_AND_WARN;
                require(ZealotFarmController.start(client, Path.of("absent-engine.properties"))
                                && ZealotFarmController.gearNotice() != null && !ZealotFarmController.gearNotice().isEmpty(),
                        "ADAPT_AND_WARN permits start with missing gear and exposes HUD warning notice");
            } finally {
                cfg.missingItemPolicy = prevPolicy;
            }

            // V6: Final Destination 4/4 armor detection, GCD-quantized void rescue, and Anti-Watchdog no sneak+sprint
            EntityEquipment fdEq = new EntityEquipment();
            field(LivingEntity.class, "equipment").set(player, fdEq);
            ItemStack fdHead = new ItemStack(Items.LEATHER_HELMET);
            fdHead.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Ancient Final Destination Helmet"));
            ItemStack fdChest = new ItemStack(Items.LEATHER_CHESTPLATE);
            fdChest.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Final Destination Chestplate"));
            ItemStack fdLegs = new ItemStack(Items.LEATHER_LEGGINGS);
            fdLegs.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Final Destination Leggings"));
            ItemStack fdBoots = new ItemStack(Items.LEATHER_BOOTS);
            fdBoots.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Final Destination Boots"));
            fdEq.set(EquipmentSlot.HEAD, fdHead);
            fdEq.set(EquipmentSlot.CHEST, fdChest);
            fdEq.set(EquipmentSlot.LEGS, fdLegs);
            require(!SkyblockItemResolver.isWearingFullFinalDestination(player), "3/4 Final Destination does not trigger 4/4 sneak");
            fdEq.set(EquipmentSlot.FEET, fdBoots);
            require(SkyblockItemResolver.isWearingFullFinalDestination(player), "4/4 Final Destination armor is auto-detected");

            Object v6Ctrl = field(ZealotFarmController.class, "run").get(null);
            player.setXRot(0.0f);
            var rescueMethod = ZealotFarmController.class.getDeclaredMethod("rescueFromVoid", Minecraft.class);
            rescueMethod.setAccessible(true);
            rescueMethod.invoke(v6Ctrl, client);
            float voidGcd = HumanAimEngine.sensitivityGcd(0.5);
            require(player.getXRot() <= -80.0f && Math.abs(player.getXRot() / voidGcd - Math.rint(player.getXRot() / voidGcd)) < 0.002,
                    "Void rescue pitch is GCD-quantized instead of raw snap: pitch=" + player.getXRot());

            Object mv = field(ZealotFarmController.class, "movement").get(v6Ctrl);
            var applyMv = mv.getClass().getDeclaredMethod("apply", Minecraft.class, StochasticInputEngine.Motion.class, boolean.class);
            applyMv.setAccessible(true);
            applyMv.invoke(mv, client, new StochasticInputEngine.Motion(true, false, false, false, false, true), true);
            require(options.keyShift.isDown() && !options.keySprint.isDown(),
                    "Final Destination sneak suppresses simultaneous sprint for Anti-Watchdog compliance");

            // V7: Anti-Ghost-Hit attack gate, Boss-Only Wand upkeep, and DPS continuous shift without jump
            var v7GameMode = fixture(TestGameMode.class);
            client.gameMode = v7GameMode;
            var v7Boss = entity(TestBoss.class, 0, 64);
            field(Entity.class, "position").set(v7Boss, new Vec3(0, 64, 2.0));
            field(Entity.class, "dimensions").set(v7Boss, EntityDimensions.scalable(0.8f, 2.9f));
            v7Boss.setBoundingBox(new AABB(-0.4, 64, 1.6, 0.4, 66.9, 2.4));
            var v7OwnerStand = entity(TestStand.class, 0, 67.2);
            v7OwnerStand.label = Component.literal("Spawned by: " + PLAYER);
            var v7NameStand = entity(TestStand.class, 0, 67.5);
            v7NameStand.label = Component.literal("☠ Voidgloom Seraph 100 Hits");
            level.entities = List.of(v7Boss, v7OwnerStand, v7NameStand);
            field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
            field(Entity.class, "eyeHeight").setFloat(player, 1.62f);
            field(Entity.class, "dimensions").set(player, EntityDimensions.scalable(0.6f, 1.8f).withEyeHeight(1.62f));
            player.setYRot(0.0f);
            player.setXRot(0.0f);
            player.inventory.setItem(1, wand);
            player.inventory.setItem(3, katana);
            player.inventory.setSelectedSlot(3);
            player.healthOverride = 100.0f;

            var adapterCtor = Class.forName("local.voidgloom.engine.ZealotFarmController$Adapter")
                    .getDeclaredConstructor(ZealotFarmController.class, Minecraft.class);
            adapterCtor.setAccessible(true);
            Object v7Adapter = adapterCtor.newInstance(v6Ctrl, client);
            var v7CombatActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v7Adapter;
            field(ZealotFarmController.class, "target").set(v6Ctrl, v7Boss);
            field(ZealotFarmController.class, "farmTarget").set(v6Ctrl, null);
            field(ZealotFarmController.class, "lastUseTick").setLong(v6Ctrl, -10);
            field(ZealotFarmController.class, "lastAttackSwapTick").setLong(v6Ctrl, -10);
            field(ZealotFarmController.class, "nowMs").setLong(v6Ctrl, 10_000L);
            field(ZealotFarmController.class, "tick").setLong(v6Ctrl, 5);

            // 1. Null / MISS hitResult MUST NOT ghost-hit
            client.hitResult = null;
            field(ZealotFarmController.class, "lastAimDeltaDeg").setDouble(v6Ctrl, 0.5);
            v7CombatActions.attack(true);
            require(v7GameMode.attackSlot == 0 && !options.keyAttack.isDown(),
                    "Null hitResult rejects ghost hit");
            client.hitResult = BlockHitResult.miss(new Vec3(0, 65.6, 2.0), Direction.UP, new BlockPos(0, 65, 2));
            v7CombatActions.attack(true);
            require(v7GameMode.attackSlot == 0, "MISS hitResult rejects ghost hit");

            // 2. Direct EntityHitResult with large camera delta (> 6 deg) defers 1 tick until synced
            client.hitResult = new EntityHitResult(v7Boss, new Vec3(0, 65.6, 1.8));
            field(ZealotFarmController.class, "lastAimDeltaDeg").setDouble(v6Ctrl, 12.0);
            v7CombatActions.attack(true);
            require(v7GameMode.attackSlot == 0, "Large rotation delta waits 1 tick to prevent ghost hit");

            // 3. Direct EntityHitResult with settled aim dispatches real hit
            field(ZealotFarmController.class, "lastAimDeltaDeg").setDouble(v6Ctrl, 1.0);
            v7CombatActions.attack(true);
            require(v7GameMode.attackSlot == 3, "Synced direct EntityHitResult dispatches Katana attack");

            // 4. Steady DPS_ENGAGE keeps FD Sneak and never jumps even while grounded and jump=true passed
            Object v7Combat = field(ZealotFarmController.class, "combat").get(v6Ctrl);
            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                    .set(v7Combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
            field(ZealotFarmController.class, "fdSneaking").setBoolean(v6Ctrl, true);
            if (player.getUUID() == null) player.setUUID(new UUID(0, 99));
            player.setBoundingBox(new AABB(-0.3, 64, -0.3, 0.3, 65.8, 0.3));
            field(Entity.class, "onGround").setBoolean(player, true);
            options.keyJump.setDown(false);
            v7CombatActions.move(true, false, true, true);
            require(options.keyShift.isDown() && !options.keyJump.isDown() && !options.keySprint.isDown(),
                    "Boss melee holds Final Destination Shift cleanly without random jumping");

            // 5. Boss-Only Wand upkeep skips healthy Zealot farm but heals on emergency low HP
            ZealotFarmController.stop(client);
            boolean prevBossOnlyWand = cfg.bossOnlyWandUpkeep;
            double prevFarmHealHp = cfg.farmHealHpThreshold;
            try {
                cfg.bossOnlyWandUpkeep = true;
                cfg.farmHealHpThreshold = 0.55;
                field(Window.class, "focused").setBoolean(client.getWindow(), true);
                require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for Boss-Only Wand test");
                var farmMob = entity(TestBoss.class, 3, 64);
                farmMob.customName = Component.literal("Zealot Bruiser");
                field(Entity.class, "dimensions").set(farmMob, EntityDimensions.scalable(0.6f, 2.9f));
                field(Entity.class, "blockPosition").set(farmMob, new BlockPos(3, 64, 0));
                farmMob.setBoundingBox(new AABB(2.7, 64, -0.3, 3.3, 66.9, 0.3));
                var farmLabel = entity(TestStand.class, 3, 67);
                field(Entity.class, "dimensions").set(farmLabel, EntityDimensions.scalable(0.5f, 1.975f));
                farmLabel.label = Component.literal("[Lv100] Zealot Bruiser 65K❤");
                level.entities = List.of(farmMob, farmLabel);
                field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                player.healthOverride = 100.0f;
                UUID farmSession = UUID.randomUUID();
                var ft = new FightTracker(farmSession, PLAYER, 4);
                var cs = new ClientSampler();
                for (int t = 1; t <= 2; t++) {
                    var obs = ft.acceptLive(cs.sample(level, player, farmSession, t, null), true);
                    ZealotFarmController.tick(client, obs);
                }
                require(v7GameMode.uses == 0, "Boss-Only Wand skips healthy Zealot farm Wand upkeep");
                player.healthOverride = 40.0f; // 40% < 55% emergency farm heal threshold
                UUID lowSession = UUID.randomUUID();
                var ft2 = new FightTracker(lowSession, PLAYER, 4);
                var cs2 = new ClientSampler();
                var lowObs = ft2.acceptLive(cs2.sample(level, player, lowSession, 1, null), true);
                ZealotFarmController.tick(client, lowObs);
                require(v7GameMode.uses >= 1, "Boss-Only Wand still heals if Zealot farm drops below emergency threshold");
            } finally {
                if (client.getWindow() != null) {
                    field(Window.class, "focused").setBoolean(client.getWindow(), false);
                }
                cfg.bossOnlyWandUpkeep = prevBossOnlyWand;
                cfg.farmHealHpThreshold = prevFarmHealHp;
            }

            // V8: Fire Veil Wand item resolution + Adapter DPS cast, Overflux tether + Shift-melee backpedal,
            // and Anti-Teleport-Loop on nearby Miniboss
            ZealotFarmController.stop(client);
            boolean prevUseVeil = cfg.useFireVeil;
            boolean prevBackpedal = cfg.meleeBackpedal;
            double prevTether = cfg.overfluxTetherRadius;
            boolean prevUseAote = cfg.useAote;
            try {
                cfg.useFireVeil = true;
                cfg.meleeBackpedal = true;
                cfg.overfluxTetherRadius = 11.5;
                cfg.useAote = true;

                ItemStack fireVeil = new ItemStack(Items.BLAZE_ROD);
                fireVeil.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Heroic Fire Veil Wand"));
                ItemStack overflux = new ItemStack(Items.PLAYER_HEAD);
                overflux.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Overflux Power Orb"));
                ItemStack aotv = new ItemStack(Items.DIAMOND_SHOVEL);
                aotv.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Aspect of the Void"));
                require(SkyblockItemResolver.isFireVeil(fireVeil) && !SkyblockItemResolver.isMeleeFallbackWeapon(fireVeil),
                        "Fire Veil Wand is recognized by resolver and excluded from melee fallback weapons");

                player.inventory.setItem(4, overflux);
                player.inventory.setItem(5, fireVeil);
                player.inventory.setItem(6, aotv);
                player.inventory.setSelectedSlot(3);
                player.healthOverride = 100.0f;
                field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                field(Window.class, "focused").setBoolean(client.getWindow(), true);

                require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V8 adapter checks");
                Object v8Ctrl = field(ZealotFarmController.class, "run").get(null);
                var v8AdapterCtor = Class.forName("local.voidgloom.engine.ZealotFarmController$Adapter")
                        .getDeclaredConstructor(ZealotFarmController.class, Minecraft.class);
                v8AdapterCtor.setAccessible(true);
                Object v8AdapterObj = v8AdapterCtor.newInstance(v8Ctrl, client);
                var v8Items = (SurvivalController.Actions) v8AdapterObj;
                var v8CombatActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v8AdapterObj;
                var v8GameMode = fixture(TestGameMode.class);
                client.gameMode = v8GameMode;
                field(ZealotFarmController.class, "nowMs").setLong(v8Ctrl, 20_000L);
                field(ZealotFarmController.class, "tick").setLong(v8Ctrl, 10);

                // 1. Fire Veil use via Adapter + disabled/low-HP guard
                require(v8Items.use(SurvivalController.Item.FIRE_VEIL) && v8GameMode.useSlot == 5,
                        "Adapter selects Fire Veil Wand slot cleanly");
                field(ZealotFarmController.class, "tick").setLong(v8Ctrl, 11);
                player.healthOverride = 20.0f; // 20% < 35% -> save cooldown/mana for healing instead
                require(!v8Items.use(SurvivalController.Item.FIRE_VEIL), "Adapter skips Fire Veil below 35% HP");
                player.healthOverride = 100.0f;

                // 2. Overflux deployment anchors heal radius + Shift-melee backpedal stays tethered inside 11.5m
                require(v8Items.use(SurvivalController.Item.POWER_ORB) && v8GameMode.useSlot == 4,
                        "Adapter deploys Overflux Power Orb and records anchor");
                field(ZealotFarmController.class, "target").set(v8Ctrl, v7Boss);
                field(ZealotFarmController.class, "farmTarget").set(v8Ctrl, null);
                field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                player.setYRot(0.0f);
                require(v8CombatActions.canBackpedalInMelee(),
                        "Player centered at Overflux anchor is allowed to Shift-melee backpedal");

                // Near edge of 11.5m Overflux radius facing -Z (yaw=180): stepping back would push z to 12.9 > 11.5
                field(Entity.class, "position").set(player, new Vec3(0, 64, 11.4));
                player.setYRot(180.0f);
                require(!v8CombatActions.canBackpedalInMelee(),
                        "Overflux tether forbids backpedaling outside heal radius");
                options.keyDown.setDown(false);
                v8CombatActions.move(false, true, false, false);
                require(!options.keyDown.isDown() && (options.keyLeft.isDown() || options.keyRight.isDown()),
                        "Attempting to backpedal outside Overflux radius smoothly curves via orbit instead");

                // 3. Nearby Miniboss (<14m) never spams AOTV teleport
                field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                player.setYRot(0.0f);
                var miniMob = entity(TestBoss.class, 0, 64);
                field(Entity.class, "position").set(miniMob, new Vec3(0, 64, 7.5));
                field(Entity.class, "blockPosition").set(miniMob, new BlockPos(0, 64, 7));
                field(Entity.class, "dimensions").set(miniMob, EntityDimensions.scalable(0.6f, 2.9f));
                miniMob.setBoundingBox(new AABB(-0.3, 64, 7.2, 0.3, 66.9, 7.8));
                var miniStand = entity(TestStand.class, 0, 67.2);
                field(Entity.class, "position").set(miniStand, new Vec3(0, 67.2, 7.5));
                field(Entity.class, "dimensions").set(miniStand, EntityDimensions.scalable(0.5f, 1.975f));
                miniStand.label = Component.literal("☠ Voidling Devotee 8M❤");
                level.entities = List.of(miniMob, miniStand);
                int usesBeforeMini = v8GameMode.uses;
                UUID miniSession = UUID.randomUUID();
                var miniTracker = new FightTracker(miniSession, PLAYER, 4);
                var miniSampler = new ClientSampler();
                for (int t = 1; t <= 3; t++) {
                    var obs = miniTracker.acceptLive(miniSampler.sample(level, player, miniSession, t, null), true);
                    ZealotFarmController.tick(client, obs);
                }
                require(v8GameMode.uses == usesBeforeMini || v8GameMode.useSlot != 6,
                        "Miniboss approach under 14m never fires chaotic AOTV warps");

                // V9: Abiphone resolver & Batphone [OPEN MENU] command extractor, Miniboss Soulcry+Shift at 4.2m,
                // Terminator standoff unaffected by Overflux edge tether, and Farm 3.6m blocked-mob anti-hang
                ItemStack abiphoneByName = new ItemStack(Items.PLAYER_HEAD);
                abiphoneByName.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Abiphone XIV Enormous"));
                ItemStack abiphoneByTag = new ItemStack(Items.PLAYER_HEAD);
                CompoundTag abiTag = new CompoundTag();
                abiTag.putString("id", "ABIPHONE_XIII_PRO");
                abiphoneByTag.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, CustomData.of(abiTag));
                require(SkyblockItemResolver.isAbiphone(abiphoneByName)
                                && SkyblockItemResolver.isAbiphone(abiphoneByTag)
                                && !SkyblockItemResolver.isMeleeFallbackWeapon(abiphoneByTag),
                        "Abiphone variants recognized by ID/name and excluded from melee weapons");

                Component batphoneChat = Component.literal("✆ Maddox the Slayer: ")
                        .append(Component.literal("[OPEN MENU]").withStyle(s -> s.withClickEvent(new ClickEvent.RunCommand("/cb 1234-5678"))));
                require("cb 1234-5678".equals(ObserverClient.extractBatphoneCommand(batphoneChat)),
                        "ObserverClient extracts Batphone [OPEN MENU] RunCommand callback");

                // Miniboss at 4.2m holds Final Destination Shift AND activates Katana Soulcry
                boolean prevPowerOrb = cfg.usePowerOrb;
                boolean prevSoulcry = cfg.useSoulcry;
                boolean prevSoulcryMini = cfg.soulcryOnMiniboss;
                try {
                    cfg.usePowerOrb = false;
                    cfg.useSoulcry = true;
                    cfg.soulcryOnMiniboss = true;
                    ZealotFarmController.stop(client);
                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V9 miniboss test");
                    field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                    player.setYRot(0.0f);
                    field(Entity.class, "position").set(miniMob, new Vec3(0, 64, 4.2));
                    field(Entity.class, "blockPosition").set(miniMob, new BlockPos(0, 64, 4));
                    miniMob.setBoundingBox(new AABB(-0.3, 64, 3.9, 0.3, 66.9, 4.5));
                    field(Entity.class, "position").set(miniStand, new Vec3(0, 67.2, 4.2));
                    level.entities = List.of(miniMob, miniStand);
                    options.keyShift.setDown(false);
                    v8GameMode.uses = 0;
                    v8GameMode.useSlot = 0;
                    UUID v9MiniSession = UUID.randomUUID();
                    var v9MiniTracker = new FightTracker(v9MiniSession, PLAYER, 4);
                    var v9MiniSampler = new ClientSampler();
                    var v9Obs = v9MiniTracker.acceptLive(v9MiniSampler.sample(level, player, v9MiniSession, 1, null), true);
                    ZealotFarmController.tick(client, v9Obs);
                    require(options.keyShift.isDown() && v8GameMode.uses >= 1 && v8GameMode.useSlot == 3,
                            "Miniboss at 4.2m holds Shift cleanly and activates Katana Soulcry");

                    // Terminator Hitshield retreat at Overflux edge must NOT be blocked by melee orb tether
                    Object v9Ctrl = field(ZealotFarmController.class, "run").get(null);
                    Object v9AdapterObj = v8AdapterCtor.newInstance(v9Ctrl, client);
                    var v9CombatActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v9AdapterObj;
                    Object v9Combat = field(ZealotFarmController.class, "combat").get(v9Ctrl);
                    field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                            .set(v9Combat, local.voidgloom.combat.VoidgloomStateMachine.State.HITSHIELD_BURST);
                    field(ZealotFarmController.class, "activeShieldStrategy")
                            .set(v9Ctrl, ModConfig.HitshieldStrategy.TERMINATOR_ONLY);
                    field(ZealotFarmController.class, "orbAnchorPos").set(v9Ctrl, new Vec3(0, 64, 0));
                    field(ZealotFarmController.class, "orbActiveUntilTick").setLong(v9Ctrl, 10_000L);
                    field(ZealotFarmController.class, "tick").setLong(v9Ctrl, 20L);
                    field(ZealotFarmController.class, "nowMs").setLong(v9Ctrl, 30_000L);
                    ((StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(v9Ctrl)).reset();
                    field(ZealotFarmController.class, "target").set(v9Ctrl, v7Boss);
                    field(ZealotFarmController.class, "farmTarget").set(v9Ctrl, null);
                    field(Entity.class, "position").set(player, new Vec3(0, 64, 11.4));
                    player.setYRot(180.0f);
                    options.keyDown.setDown(false);
                    v9CombatActions.move(false, true, false, false);
                    require(options.keyDown.isDown(),
                            "Terminator Hitshield retreat at Overflux edge is never suppressed by melee tether");

                    // V10 checks:
                    // 1) Miniboss with usePowerOrb=true NEVER deploys Power Orb / Overflux
                    // 2) Terminator bow tryUse immediately calls releaseUsingItem so bow draw never stalls movement/attacks
                    // 3) attack() queues a real KeyMapping click when keyAttack is bound AND rejects ArmorStand crosshair hits
                    // 4) bossPathBlocked returns false when clear sight holds in melee or Terminator range despite shin-height ledges
                    ZealotFarmController.stop(client);
                    cfg.usePowerOrb = true;
                    cfg.useSoulcry = true;
                    cfg.soulcryOnMiniboss = true;
                    ItemStack termBow = new ItemStack(Items.BOW);
                    termBow.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Terminator"));
                    player.inventory.setItem(7, termBow);
                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V10 adapter checks");
                    Object v10Ctrl = field(ZealotFarmController.class, "run").get(null);
                    Object v10AdapterObj = v8AdapterCtor.newInstance(v10Ctrl, client);
                    var v10Items = (SurvivalController.Actions) v10AdapterObj;
                    var v10CombatActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v10AdapterObj;
                    var v10GameMode = fixture(TestGameMode.class);
                    client.gameMode = v10GameMode;

                    field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                    player.setYRot(0.0f);
                    field(Entity.class, "position").set(miniMob, new Vec3(0, 64, 4.2));
                    field(Entity.class, "blockPosition").set(miniMob, new BlockPos(0, 64, 4));
                    miniMob.setBoundingBox(new AABB(-0.3, 64, 3.9, 0.3, 66.9, 4.5));
                    field(Entity.class, "position").set(miniStand, new Vec3(0, 67.2, 4.2));
                    level.entities = List.of(miniMob, miniStand);
                    UUID v10MiniSession = UUID.randomUUID();
                    var v10MiniTracker = new FightTracker(v10MiniSession, PLAYER, 4);
                    var v10MiniSampler = new ClientSampler();
                    for (int t = 1; t <= 4; t++) {
                        var obs = v10MiniTracker.acceptLive(v10MiniSampler.sample(level, player, v10MiniSession, t, null), true);
                        ZealotFarmController.tick(client, obs);
                        require(v10GameMode.useSlot != 4, "Miniboss NEVER deploys Overflux Power Orb (usePowerOrb=true): tick=" + t);
                    }

                    // Bow draw release on Terminator
                    field(ZealotFarmController.class, "tick").setLong(v10Ctrl, 30L);
                    field(ZealotFarmController.class, "nowMs").setLong(v10Ctrl, 40_000L);
                    field(ZealotFarmController.class, "lastUseTick").setLong(v10Ctrl, -1);
                    player.usingItem = true;
                    v10GameMode.releasedUseItem = false;
                    require(v10Items.use(SurvivalController.Item.TERMINATOR) && v10GameMode.useSlot == 7
                                    && v10GameMode.releasedUseItem && !player.isUsingItem(),
                            "Terminator useItem immediately calls releaseUsingItem so bow draw never freezes player");

                    // Real KeyMapping.click attack dispatch + ArmorStand rejection
                    KeyMapping prevAttackKey = options.keyAttack;
                    KeyMapping boundAttackKey = new KeyMapping(
                            "key.autovoidgloom.v10.attack",
                            com.mojang.blaze3d.platform.InputConstants.Type.MOUSE,
                            GLFW.GLFW_MOUSE_BUTTON_LEFT,
                            KeyMapping.Category.MOVEMENT);
                    field(Options.class, "keyAttack").set(options, boundAttackKey);
                    try {
                        field(ZealotFarmController.class, "target").set(v10Ctrl, v7Boss);
                        field(ZealotFarmController.class, "farmTarget").set(v10Ctrl, null);
                        field(ZealotFarmController.class, "tick").setLong(v10Ctrl, 31L);
                        field(ZealotFarmController.class, "lastUseTick").setLong(v10Ctrl, -1);
                        field(ZealotFarmController.class, "lastAttackSwapTick").setLong(v10Ctrl, -1);
                        field(ZealotFarmController.class, "lastAimDeltaDeg").setDouble(v10Ctrl, 0.5);
                        player.inventory.setSelectedSlot(3);
                        ((StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(v10Ctrl)).reset();
                        client.hitResult = new EntityHitResult(v7OwnerStand, new Vec3(0, 65.6, 1.8));
                        v10GameMode.attackSlot = 0;
                        v10CombatActions.attack(true);
                        require(boundAttackKey.consumeClick() && v10GameMode.attackSlot == 0,
                                "R7 native keyAttack clicks like a human while raw packet attack still skips ArmorStand");
                        ((StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(v10Ctrl)).reset();
                        client.hitResult = new EntityHitResult(v7Boss, new Vec3(0, 65.6, 1.8));
                        v10CombatActions.attack(true);
                        require(boundAttackKey.consumeClick() && v10GameMode.attackSlot == 3,
                                "Real bound attack key queues genuine Minecraft KeyMapping.click on sword attack");
                    } finally {
                        field(Options.class, "keyAttack").set(options, prevAttackKey);
                        player.inventory.setItem(7, ItemStack.EMPTY);
                        client.gameMode = v8GameMode;
                    }

                    // Clear-sight bossPathBlocked check ignores shin-level 1-block ledges in range
                    ZealotFarmController.stop(client);
                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V10 bossPathBlocked test");
                    Object bpCtrl = field(ZealotFarmController.class, "run").get(null);
                    Object bpAdapterObj = v8AdapterCtor.newInstance(bpCtrl, client);
                    var bpActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) bpAdapterObj;
                    field(ZealotFarmController.class, "target").set(bpCtrl, v7Boss);
                    field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                    field(Entity.class, "position").set(v7Boss, new Vec3(0, 64, 2.8));
                    require(!bpActions.bossPathBlocked(new local.voidgloom.core.Frame.Position(0, 65.6, 2.8)),
                            "Clear-sight melee boss at 2.8m is never flagged blocked");
                    field(ZealotFarmController.class, "activeShieldStrategy")
                            .set(bpCtrl, ModConfig.HitshieldStrategy.TERMINATOR_AND_SUMMONS);
                    Object bpCombat = field(ZealotFarmController.class, "combat").get(bpCtrl);
                    field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                            .set(bpCombat, local.voidgloom.combat.VoidgloomStateMachine.State.HITSHIELD_BURST);
                    field(Entity.class, "position").set(v7Boss, new Vec3(0, 64, 8.0));
                    require(bpActions.bossPathBlocked(new local.voidgloom.core.Frame.Position(0, 65.6, 8.0)) == false,
                            "Clear-sight Terminator Hitshield boss at 8.0m is never flagged blocked");
                    field(Entity.class, "position").set(v7Boss, new Vec3(0, 64, 2.0));

                    // Quiver/Explosive-Arrow safety defaults to true when Quiver is hidden on Skyblock menu slot
                    player.inventory.setItem(8, ItemStack.EMPTY);
                    require(local.voidgloom.engine.BossGearInspector.usesExplosiveArrowSafety(player),
                            "Hidden Quiver safely keeps Explosive Arrow spacing enabled");
                    var quiverExplosive = new ItemStack(Items.PLAYER_HEAD);
                    quiverExplosive.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Quiver"));
                    quiverExplosive.set(net.minecraft.core.component.DataComponents.LORE,
                            new net.minecraft.world.item.component.ItemLore(List.of(Component.literal("Active Arrow: Explosive Arrow"))));
                    player.inventory.setItem(8, quiverExplosive);
                    require(SkyblockItemResolver.isExplosiveArrowItem(quiverExplosive)
                                    && !SkyblockItemResolver.isConfirmedNonExplosiveArrow(quiverExplosive)
                                    && local.voidgloom.engine.BossGearInspector.usesExplosiveArrowSafety(player),
                            "Quiver lore with Active Arrow: Explosive Arrow preserves standoff safety");
                    var quiverIcy = new ItemStack(Items.PLAYER_HEAD);
                    quiverIcy.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Quiver"));
                    quiverIcy.set(net.minecraft.core.component.DataComponents.LORE,
                            new net.minecraft.world.item.component.ItemLore(List.of(Component.literal("Active Arrow: Icy Arrow"))));
                    player.inventory.setItem(8, quiverIcy);
                    require(!SkyblockItemResolver.isExplosiveArrowItem(quiverIcy)
                                    && SkyblockItemResolver.isConfirmedNonExplosiveArrow(quiverIcy)
                                    && !local.voidgloom.engine.BossGearInspector.usesExplosiveArrowSafety(player),
                            "Confirmed non-explosive Quiver arrow relaxes standoff requirement cleanly");
                    player.inventory.setItem(8, ItemStack.EMPTY);

                    // Farm 3.6m obstructed mob gets blacklisted after 45 ticks (no infinite ledge hang)
                    ZealotFarmController.stop(client);
                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V9 ledge anti-hang test");
                    Object hangCtrl = field(ZealotFarmController.class, "run").get(null);
                    var stuckMob = entity(TestBoss.class, 0, 64);
                    field(Entity.class, "position").set(stuckMob, new Vec3(0, 64, 3.6));
                    field(Entity.class, "blockPosition").set(stuckMob, new BlockPos(0, 64, 3));
                    field(Entity.class, "dimensions").set(stuckMob, EntityDimensions.scalable(0.6f, 2.9f));
                    stuckMob.setBoundingBox(new AABB(-0.3, 64, 3.3, 0.3, 66.9, 3.9));
                    var stuckStand = entity(TestStand.class, 0, 67.2);
                    field(Entity.class, "position").set(stuckStand, new Vec3(0, 67.2, 3.6));
                    field(Entity.class, "dimensions").set(stuckStand, EntityDimensions.scalable(0.5f, 1.975f));
                    stuckStand.label = Component.literal("[Lv100] Zealot Bruiser 65K❤");
                    level.entities = List.of(stuckMob, stuckStand);
                    field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                    level.forceBlockClip = true;
                    UUID hangSession = UUID.randomUUID();
                    var hangTracker = new FightTracker(hangSession, PLAYER, 4);
                    var hangSampler = new ClientSampler();
                    for (int t = 1; t <= 48; t++) {
                        var obs = hangTracker.acceptLive(hangSampler.sample(level, player, hangSession, t, null), true);
                        ZealotFarmController.tick(client, obs);
                    }
                    require(field(ZealotFarmController.class, "farmBlacklistUntil").get(hangCtrl) instanceof Map<?, ?> bl
                                    && bl.containsKey(stuckMob.getUUID()),
                            "Obstructed 3.6m farm target is blacklisted after stall limit without hanging forever");
                    level.forceBlockClip = false;

                    // V12-1: Abiphone / Quest Menu armed state stands completely still without chasing mobs
                    ZealotFarmController.stop(client);
                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V12 Abiphone test");
                    Object v12Ctrl = field(ZealotFarmController.class, "run").get(null);
                    var abiMob = entity(TestBoss.class, 0, 64);
                    field(Entity.class, "position").set(abiMob, new Vec3(0, 64, 6.0));
                    field(Entity.class, "blockPosition").set(abiMob, new BlockPos(0, 64, 6));
                    field(Entity.class, "dimensions").set(abiMob, EntityDimensions.scalable(0.6f, 2.9f));
                    abiMob.setBoundingBox(new AABB(-0.3, 64, 5.7, 0.3, 66.9, 6.3));
                    var abiStand = entity(TestStand.class, 0, 67.2);
                    field(Entity.class, "position").set(abiStand, new Vec3(0, 67.2, 6.0));
                    field(Entity.class, "dimensions").set(abiStand, EntityDimensions.scalable(0.5f, 1.975f));
                    abiStand.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                    level.entities = List.of(abiMob, abiStand);
                    field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                    player.setYRot(0.0f);
                    var monoMethod = ZealotFarmController.class.getDeclaredMethod("monotonicMs");
                    monoMethod.setAccessible(true);
                    long monoNow = (long) monoMethod.invoke(null);
                    StochasticInputEngine v12Inputs = (StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(v12Ctrl);
                    SlayerMenuAutomator v12Menu = (SlayerMenuAutomator) field(ZealotFarmController.class, "slayerMenu").get(v12Ctrl);
                    v12Menu.arm(monoNow, 15_000L);
                    options.keyUp.setDown(false);
                    options.keySprint.setDown(false);
                    options.keyShift.setDown(false);
                    UUID abiSession = UUID.randomUUID();
                    var abiTracker = new FightTracker(abiSession, PLAYER, 4);
                    var abiSampler = new ClientSampler();
                    for (int t = 1; t <= 3; t++) {
                        v12Inputs.reset();
                        var obs = abiTracker.acceptLive(abiSampler.sample(level, player, abiSession, t, null), true);
                        ZealotFarmController.tick(client, obs);
                        require(!options.keyUp.isDown() && !options.keySprint.isDown(),
                                "Player stands completely still while Abiphone/Maddox menu is pending: tick=" + t);
                    }
                    v12Menu.disarm();
                    var abiResumeObs1 = abiTracker.acceptLive(abiSampler.sample(level, player, abiSession, 4, null), true);
                    ZealotFarmController.tick(client, abiResumeObs1);
                    v12Inputs.reset();
                    var abiResumeObs2 = abiTracker.acceptLive(abiSampler.sample(level, player, abiSession, 5, null), true);
                    ZealotFarmController.tick(client, abiResumeObs2);
                    require(options.keyUp.isDown(), "Farming movement resumes promptly once Slayer menu disarms");

                    // V12-2: Boss spawning hold (SPAWN_PENDING) stays calm and does not run off to farm mobs
                    QuestController v12Quest = (QuestController) field(ZealotFarmController.class, "quest").get(v12Ctrl);
                    v12Quest.onSidebar(QuestController.SidebarStatus.BOSS_READY, 5L);
                    options.keyUp.setDown(false);
                    options.keySprint.setDown(false);
                    v12Inputs.reset();
                    var spawnHoldObs = abiTracker.acceptLive(abiSampler.sample(level, player, abiSession, 6, null), true);
                    ZealotFarmController.tick(client, spawnHoldObs);
                    require(!options.keyUp.isDown() && !options.keySprint.isDown(),
                            "Boss spawn transition (SPAWN_PENDING) holds position instead of chasing random farm mobs");

                    // V12-3: Strict farm target commitment across label flicker and closer distracted mob
                    ZealotFarmController.stop(client);
                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V12 target commitment");
                    Object commitCtrl = field(ZealotFarmController.class, "run").get(null);
                    var mobA = entity(TestBoss.class, 0, 64);
                    field(Entity.class, "position").set(mobA, new Vec3(0, 64, 5.0));
                    field(Entity.class, "blockPosition").set(mobA, new BlockPos(0, 64, 5));
                    field(Entity.class, "dimensions").set(mobA, EntityDimensions.scalable(0.6f, 2.9f));
                    mobA.setBoundingBox(new AABB(-0.3, 64, 4.7, 0.3, 66.9, 5.3));
                    var standA = entity(TestStand.class, 0, 67.2);
                    field(Entity.class, "position").set(standA, new Vec3(0, 67.2, 5.0));
                    standA.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                    var mobB = entity(TestBoss.class, 0, 64);
                    field(Entity.class, "position").set(mobB, new Vec3(0, 64, 8.0));
                    field(Entity.class, "blockPosition").set(mobB, new BlockPos(0, 64, 8));
                    field(Entity.class, "dimensions").set(mobB, EntityDimensions.scalable(0.6f, 2.9f));
                    mobB.setBoundingBox(new AABB(-0.3, 64, 7.7, 0.3, 66.9, 8.3));
                    var standB = entity(TestStand.class, 0, 67.2);
                    field(Entity.class, "position").set(standB, new Vec3(0, 67.2, 8.0));
                    standB.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                    level.entities = List.of(mobA, standA, mobB, standB);
                    field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                    player.setYRot(0.0f);
                    UUID commitSession = UUID.randomUUID();
                    var commitTracker = new FightTracker(commitSession, PLAYER, 4);
                    var commitSampler = new ClientSampler();
                    var lockObs = commitTracker.acceptLive(commitSampler.sample(level, player, commitSession, 1, null), true);
                    ZealotFarmController.tick(client, lockObs);
                    require(mobA.getUUID().equals(field(ZealotFarmController.class, "farmTarget").get(commitCtrl)),
                            "Locks onto initial closer target mobA");
                    field(Entity.class, "position").set(mobB, new Vec3(0, 64, 4.0));
                    field(Entity.class, "position").set(standB, new Vec3(0, 67.2, 4.0));
                    level.entities = List.of(mobA, mobB, standB); // standA flickers off for 12 ticks
                    for (int t = 2; t <= 13; t++) {
                        var obs = commitTracker.acceptLive(commitSampler.sample(level, player, commitSession, t, null), true);
                        ZealotFarmController.tick(client, obs);
                        require(mobA.getUUID().equals(field(ZealotFarmController.class, "farmTarget").get(commitCtrl)),
                                "Stays committed to mobA across 12 ticks of label flicker and closer mobB: tick=" + t);
                    }

                    // V12-4: Tough mob (Voidling Extremist 8M❤) in melee range activates Katana Soulcry BEFORE attacking
                    ZealotFarmController.stop(client);
                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V12 Soulcry-first test");
                    var extMob = entity(TestBoss.class, 0, 64);
                    field(Entity.class, "position").set(extMob, new Vec3(0, 64, 2.4));
                    field(Entity.class, "blockPosition").set(extMob, new BlockPos(0, 64, 2));
                    field(Entity.class, "dimensions").set(extMob, EntityDimensions.scalable(0.6f, 2.9f));
                    extMob.setBoundingBox(new AABB(-0.3, 64, 2.1, 0.3, 66.9, 2.7));
                    var extStand = entity(TestStand.class, 0, 67.2);
                    field(Entity.class, "position").set(extStand, new Vec3(0, 67.2, 2.4));
                    extStand.label = Component.literal("[Lv100] Voidling Extremist 8M❤");
                    level.entities = List.of(extMob, extStand);
                    field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                    player.setYRot(0.0f);
                    player.inventory.setSelectedSlot(0);
                    client.hitResult = new EntityHitResult(extMob, new Vec3(0, 65.5, 2.4));
                    v8GameMode.uses = 0;
                    v8GameMode.useSlot = -1;
                    v8GameMode.attackSlot = -1;
                    UUID extSession = UUID.randomUUID();
                    var extTracker = new FightTracker(extSession, PLAYER, 4);
                    var extSampler = new ClientSampler();
                    var extObs = extTracker.acceptLive(extSampler.sample(level, player, extSession, 1, null), true);
                    ZealotFarmController.tick(client, extObs);
                    require(v8GameMode.uses == 1 && v8GameMode.useSlot == 3 && v8GameMode.attackSlot == -1,
                            "Tough multi-hit mob activates Katana Soulcry BEFORE firing melee swing");
                    Object extCtrl = field(ZealotFarmController.class, "run").get(null);
                    ((StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(extCtrl)).reset();
                    client.hitResult = new EntityHitResult(extMob, new Vec3(0, 65.68, 2.4));
                    var extObs2 = extTracker.acceptLive(extSampler.sample(level, player, extSession, 2, null), true);
                    ZealotFarmController.tick(client, extObs2);
                    require(v8GameMode.attackSlot == 3,
                            "After Soulcry casts on tick 1, melee attack executes cleanly on tick 2 with Katana");

                    // V12-5: LocalGridPathfinder 3D A* finds detour around solid wall without Baritone
                    Map<BlockPos, BlockState> prevBlocks = level.blocks;
                    boolean prevFlat = level.flatTerrain;
                    try {
                        Map<BlockPos, BlockState> wallBlocks = new HashMap<>(prevBlocks != null ? prevBlocks : Map.of());
                        for (int wx = -2; wx <= 2; wx++) {
                            for (int wy = 64; wy <= 66; wy++) {
                                wallBlocks.put(new BlockPos(wx, wy, 3), Blocks.STONE.defaultBlockState());
                            }
                        }
                        level.blocks = wallBlocks;
                        level.flatTerrain = true;
                        List<BlockPos> detour = LocalGridPathfinder.findPath(
                                level, new BlockPos(0, 64, 0), new BlockPos(0, 64, 6), 1, 480);
                        require(!detour.isEmpty() && detour.getLast().distManhattan(new BlockPos(0, 64, 6)) <= 2,
                                "LocalGridPathfinder reaches goal around 5-wide solid wall");
                        boolean hitsWall = detour.stream().anyMatch(bp ->
                                bp.getZ() == 3 && bp.getX() >= -2 && bp.getX() <= 2 && bp.getY() >= 64 && bp.getY() <= 66);
                        require(!hitsWall, "LocalGridPathfinder path never intersects solid stone wall");
                    } finally {
                        level.blocks = prevBlocks;
                        level.flatTerrain = prevFlat;
                    }

                    // V13-A..E: Adapter-level verification of R1, R3, R5, R6, R7, R8
                    ZealotFarmController.stop(client);
                    ItemStack v13Aotv = new ItemStack(Items.DIAMOND_SHOVEL);
                    v13Aotv.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Aspect of the Void"));
                    ItemStack v13Whip = new ItemStack(Items.FISHING_ROD);
                    v13Whip.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Soul Whip"));
                    player.inventory.setItem(6, v13Aotv);
                    player.inventory.setItem(8, v13Whip);
                    player.inventory.setSelectedSlot(3);
                    KeyMapping prevAttackKey13 = options.keyAttack;
                    KeyMapping prevUseKey13 = options.keyUse;
                    KeyMapping boundAttack13 = new KeyMapping(
                            "key.autovoidgloom.v13.attack",
                            com.mojang.blaze3d.platform.InputConstants.Type.MOUSE,
                            GLFW.GLFW_MOUSE_BUTTON_LEFT,
                            KeyMapping.Category.MOVEMENT);
                    KeyMapping boundUse13 = new KeyMapping(
                            "key.autovoidgloom.v13.use",
                            com.mojang.blaze3d.platform.InputConstants.Type.MOUSE,
                            GLFW.GLFW_MOUSE_BUTTON_RIGHT,
                            KeyMapping.Category.MOVEMENT);
                    field(Options.class, "keyAttack").set(options, boundAttack13);
                    field(Options.class, "keyUse").set(options, boundUse13);
                    try {
                        require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V13 adapter checks");
                        Object v13Ctrl = field(ZealotFarmController.class, "run").get(null);
                        Object v13AdapterObj = v8AdapterCtor.newInstance(v13Ctrl, client);
                        var v13Items = (SurvivalController.Actions) v13AdapterObj;
                        var v13Actions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v13AdapterObj;
                        Object v13Combat = field(ZealotFarmController.class, "combat").get(v13Ctrl);
                        StochasticInputEngine v13Inputs = (StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(v13Ctrl);
                        field(ZealotFarmController.class, "target").set(v13Ctrl, v7Boss);
                        field(ZealotFarmController.class, "farmTarget").set(v13Ctrl, null);
                        field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                        field(Entity.class, "position").set(v7Boss, new Vec3(0, 64, 2.2));
                        player.setYRot(0.0f);
                        field(Entity.class, "onGround").setBoolean(player, true);

                        // V13-A (R1): Shifted boss melee uses tap-and-release S and minimal lateral taps
                        field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                .set(v13Combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
                        field(ZealotFarmController.class, "fdSneaking").setBoolean(v13Ctrl, true);
                        v13Inputs.reset();
                        int downPressed = 0;
                        int downReleased = 0;
                        int lateralTicks = 0;
                        for (int t = 0; t < 30; t++) {
                            field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 10 + t);
                            field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 50_000L + t * 50L);
                            v13Actions.move(false, true, true, false);
                            require(options.keyShift.isDown(), "V13-A holds Shift continuously on tick=" + t);
                            if (options.keyDown.isDown()) downPressed++;
                            else downReleased++;
                            if (options.keyLeft.isDown() || options.keyRight.isDown()) lateralTicks++;
                        }
                        require(downPressed > 0 && downReleased > 0 && lateralTicks / 30.0 < 0.40,
                                "V13-A shifted boss melee uses tap-and-release backpedal and sparse lateral taps");

                        // V13-B (R3): Overflux blocks forward step past maxR and keeps orbAnchorPos when displaced outside
                        field(ZealotFarmController.class, "orbAnchorPos").set(v13Ctrl, new Vec3(0, 64, 0));
                        field(ZealotFarmController.class, "orbActiveUntilTick").setLong(v13Ctrl, 10_000L);
                        field(ZealotFarmController.class, "fdSneaking").setBoolean(v13Ctrl, true);
                        field(Entity.class, "position").set(player, new Vec3(0, 64, 11.4));
                        player.setYRot(0.0f); // Facing +Z: stepping forward pushes z to 12.6 > 11.5
                        v13Inputs.reset();
                        options.keyUp.setDown(false);
                        field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 50L);
                        field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 60_000L);
                        v13Actions.move(true, false, false, false);
                        require(!options.keyUp.isDown(), "V13-B Overflux blocks forward chase outside 11.5m tether");
                        field(Entity.class, "position").set(player, new Vec3(0, 64, 15.0));
                        var invOrb = ZealotFarmController.class.getDeclaredMethod("invalidateFarOrb", ModConfig.class);
                        invOrb.setAccessible(true);
                        invOrb.invoke(v13Ctrl, cfg);
                        require(field(ZealotFarmController.class, "orbAnchorPos").get(v13Ctrl) != null,
                                "V13-B Temporary displacement outside maxR+2.5 preserves Overflux anchor");

                        // V13-C (R5): Boss teleport blocked outside GLYPH_EVASION; GLYPH_EVASION enforces laser safety & 2-tick shift+right-click AOTV
                        field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                        field(Entity.class, "position").set(v7Boss, new Vec3(0, 64, 12.0));
                        field(ZealotFarmController.class, "lastUseTick").setLong(v13Ctrl, -1L);
                        field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                .set(v13Combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
                        require(!v13Items.use(SurvivalController.Item.TELEPORT),
                                "V13-C Non-glyph boss state strictly blocks AOTV teleport");
                        field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                .set(v13Combat, local.voidgloom.combat.VoidgloomStateMachine.State.GLYPH_EVASION);
                        field(ZealotFarmController.class, "fdSneaking").setBoolean(v13Ctrl, false);
                        options.keyShift.setDown(false);
                        field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 51L);
                        boolean primed = v13Items.use(SurvivalController.Item.TELEPORT);
                        require(!primed && options.keyShift.isDown(),
                                "V13-C GLYPH_EVASION tick 1 primes keyShift before firing shift+right-click AOTV");
                        field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 52L);
                        boolean executed = v13Items.use(SurvivalController.Item.TELEPORT);
                        require(executed && options.keyShift.isDown() && v8GameMode.useSlot == 6,
                                "V13-C GLYPH_EVASION tick 2 fires shift+right-click AOTV with Shift held");
                        var gGlyphActions = (local.voidgloom.combat.YangGlyphNavigator.Actions) v13AdapterObj;
                        @SuppressWarnings("unchecked")
                        List<local.voidgloom.combat.LaserDodgeCalculator.BeamSegment> beamList = List.of(
                                new local.voidgloom.combat.LaserDodgeCalculator.BeamSegment(
                                        UUID.randomUUID(),
                                        new local.voidgloom.core.Frame.Position(0, 65.0, 12.0),
                                        new local.voidgloom.core.Frame.Position(10, 65.0, 0.0)));
                        field(ZealotFarmController.class, "liveLaserBeams").set(null, beamList);
                        require(!gGlyphActions.canTeleportToGlyph(new local.voidgloom.core.Frame.Position(5.0, 64.5, 6.0)),
                                "V13-C canTeleportToGlyph rejects glyph destination intersecting active Guardian laser");
                        field(ZealotFarmController.class, "liveLaserBeams").set(null, List.of());

                        // V13-D (R6): Cliff and void avoidance prevents walking off drop-off into void
                        Map<BlockPos, BlockState> prevCliffBlocks = level.blocks;
                        boolean prevCliffFlat = level.flatTerrain;
                        try {
                            Map<BlockPos, BlockState> cliffBlocks = new HashMap<>();
                            for (int cx = -2; cx <= 2; cx++) {
                                for (int cz = -3; cz <= 1; cz++) {
                                    cliffBlocks.put(new BlockPos(cx, 63, cz), Blocks.STONE.defaultBlockState());
                                }
                            }
                            level.blocks = cliffBlocks;
                            level.flatTerrain = false;
                            field(Entity.class, "position").set(player, new Vec3(0, 64, 0.8));
                            player.setYRot(0.0f); // +Z leads into void at z >= 2
                            field(ZealotFarmController.class, "orbAnchorPos").set(v13Ctrl, null);
                            options.keyUp.setDown(false);
                            field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 55L);
                            v13Actions.move(true, false, false, false);
                            require(!options.keyUp.isDown(),
                                    "V13-D cliffAhead prevents stepping forward off a ledge into the void");
                        } finally {
                            level.blocks = prevCliffBlocks;
                            level.flatTerrain = prevCliffFlat;
                        }

                        // V13-E (R7 & R8): Un-gated left-click & Soul Whip right-click spam + organic non-center aim drift
                        field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                        field(Entity.class, "position").set(v7Boss, new Vec3(0, 64, 2.5));
                        player.setYRot(0.0f);
                        client.hitResult = null;
                        player.inventory.setSelectedSlot(3);
                        v13Inputs.reset();
                        while (boundAttack13.consumeClick()) { }
                        while (boundUse13.consumeClick()) { }
                        int ungatedClicks = 0;
                        int soulWhipRightClicks = 0;
                        for (int t = 0; t < 20; t++) {
                            field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 100L + t);
                            field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 70_000L + t * 50L);
                            field(ZealotFarmController.class, "lastUseTick").setLong(v13Ctrl, -1L);
                            v13Inputs.releaseExpired(70_000L + t * 50L);
                            v13Inputs.releaseExpiredRight(70_000L + t * 50L);
                            v13Actions.attack(false);
                            if (boundAttack13.consumeClick()) ungatedClicks++;
                            if (v13Items.use(SurvivalController.Item.SOUL_WHIP) && boundUse13.consumeClick()) {
                                soulWhipRightClicks++;
                            }
                        }
                        require(ungatedClicks >= 6 && ungatedClicks <= 9
                                        && soulWhipRightClicks >= 6 && soulWhipRightClicks <= 9,
                                "V13-E Melee keyAttack and Soul Whip keyUse spam within 6-9 CPS without hitbox lock: left="
                                        + ungatedClicks + ", right=" + soulWhipRightClicks);

                        var aimPtMethod = ZealotFarmController.class.getDeclaredMethod("aimPoint", Entity.class);
                        aimPtMethod.setAccessible(true);
                        field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 80_000L);
                        Vec3 a1 = (Vec3) aimPtMethod.invoke(v13Ctrl, v7Boss);
                        field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 80_250L);
                        Vec3 a2 = (Vec3) aimPtMethod.invoke(v13Ctrl, v7Boss);
                        require(!a1.equals(a2) && Math.hypot(a1.x - v7Boss.getX(), a1.z - v7Boss.getZ()) > 1e-4,
                                "V13-E aimPoint wanders organically instead of locking statically on center");

                        // V14-A & V14-B (Issues 1 & 2): Active inland pull away from cliff edge & un-shift on higher block
                        Map<BlockPos, BlockState> prevV14Blocks = level.blocks;
                        boolean prevV14Flat = level.flatTerrain;
                        try {
                            // 1) Cliff edge inland pull: solid floor only at z <= 1, void at z >= 2
                            Map<BlockPos, BlockState> pullBlocks = new HashMap<>();
                            for (int cx = -4; cx <= 4; cx++) {
                                for (int cz = -4; cz <= 1; cz++) {
                                    pullBlocks.put(new BlockPos(cx, 63, cz), Blocks.STONE.defaultBlockState());
                                }
                            }
                            level.blocks = pullBlocks;
                            level.flatTerrain = false;
                            field(ZealotFarmController.class, "orbAnchorPos").set(v13Ctrl, null);
                            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                    .set(v13Combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
                            field(Entity.class, "position").set(player, new Vec3(0, 64, 0.6));
                            field(Entity.class, "position").set(v7Boss, new Vec3(0, 64, 1.4));
                            player.setYRot(0.0f); // Facing +Z cliff edge
                            options.keyUp.setDown(false);
                            options.keyDown.setDown(false);
                            field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 230L);
                            field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 85_000L);
                            v13Actions.move(false, false, false, false);
                            require(!options.keyUp.isDown() && options.keyDown.isDown(),
                                    "V14-A Player near cliff actively backs inland to pull both player and boss away from void");

                            // 2) Higher-block un-shift: player standing on raised block (0, 64, 0) while boss is at y=64
                            Map<BlockPos, BlockState> ledgeBlocks = new HashMap<>();
                            for (int cx = -4; cx <= 4; cx++) {
                                for (int cz = -4; cz <= 5; cz++) {
                                    ledgeBlocks.put(new BlockPos(cx, 63, cz), Blocks.STONE.defaultBlockState());
                                }
                            }
                            ledgeBlocks.put(new BlockPos(0, 64, 0), Blocks.STONE.defaultBlockState());
                            level.blocks = ledgeBlocks;
                            level.flatTerrain = false;
                            field(Entity.class, "position").set(player, new Vec3(0.5, 65.0, 0.5));
                            field(Entity.class, "onGround").setBoolean(player, true);
                            field(Entity.class, "position").set(v7Boss, new Vec3(0.5, 64.0, 3.0));
                            player.setYRot(0.0f);
                            field(ZealotFarmController.class, "fdSneaking").setBoolean(v13Ctrl, true);
                            options.keyShift.setDown(true);
                            options.keyUp.setDown(false);
                            field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 231L);
                            v13Actions.move(true, false, false, false);
                            require(!options.keyShift.isDown() && options.keyUp.isDown(),
                                    "V14-B Standing shifted on a raised block releases Shift automatically to step down smoothly");

                            // V15-A: Miniboss & non-one-shot Enderman use Shift + Soulcry + Melee ONLY (never Fire Veil Wand)
                            List<Entity> prevV15Entities = level.entities;
                            boolean prevV15UseOrb = cfg.usePowerOrb;
                            boolean prevV15UseVeil = cfg.useFireVeil;
                            boolean prevV15UseSoulcry = cfg.useSoulcry;
                            boolean prevV15MiniSoulcry = cfg.soulcryOnMiniboss;
                            var prevV15Shift = cfg.finalDestinationShift;
                            try {
                                cfg.usePowerOrb = false;
                                cfg.useFireVeil = true;
                                cfg.useSoulcry = true;
                                cfg.soulcryOnMiniboss = true;
                                cfg.finalDestinationShift = ModConfig.FinalDestinationShiftMode.AUTO_WHEN_WEARING;
                                level.flatTerrain = true;
                                level.blocks = new HashMap<>();

                                var v15Ext = entity(TestBoss.class, 0, 64);
                                field(Entity.class, "position").set(v15Ext, new Vec3(0, 64, 2.5));
                                field(Entity.class, "blockPosition").set(v15Ext, new BlockPos(0, 64, 2));
                                field(Entity.class, "dimensions").set(v15Ext, EntityDimensions.scalable(0.6f, 2.9f));
                                v15Ext.setBoundingBox(new AABB(-0.3, 64, 2.2, 0.3, 66.9, 2.8));
                                v15Ext.customName = Component.literal("[Lv100] Voidling Extremist 8M❤");
                                var v15ExtStand = entity(TestStand.class, 0, 67.2);
                                field(Entity.class, "position").set(v15ExtStand, new Vec3(0, 67.2, 2.5));
                                v15ExtStand.label = Component.literal("[Lv100] Voidling Extremist 8M❤");
                                level.entities = List.of(v15Ext, v15ExtStand);
                                field(ZealotFarmController.class, "nextMinibossSoulcry").setLong(v13Ctrl, 0L);
                                field(ZealotFarmController.class, "farmTarget").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "lastEngagedFarmId").set(v13Ctrl, null);
                                field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                                field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                player.setYRot(0.0f);
                                client.hitResult = new EntityHitResult(v15Ext, new Vec3(0, 65.5, 2.5));
                                while (boundAttack13.consumeClick()) { }
                                options.keyShift.setDown(false);
                                v8GameMode.uses = 0;
                                v8GameMode.useSlot = -1;
                                v8GameMode.attackSlot = -1;
                                UUID v15ExtSess = UUID.randomUUID();
                                var v15Tracker = new FightTracker(v15ExtSess, PLAYER, 4);
                                var v15Sampler = new ClientSampler();
                                for (int t = 1; t <= 4; t++) {
                                    field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 300L + t);
                                    field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 90_000L + t * 50L);
                                    v13Inputs.reset();
                                    ZealotFarmController.tick(client,
                                            v15Tracker.acceptLive(v15Sampler.sample(level, player, v15ExtSess, t, null), true));
                                    require(v8GameMode.useSlot != 5,
                                            "V15-A Non-one-shot Extremist NEVER activates Fire Veil Wand on tick=" + t);
                                }
                                require(options.keyShift.isDown() && v8GameMode.attackSlot == 3,
                                        "V15-A Non-one-shot Extremist holds Shift + uses Soulcry + melees cleanly");
                                client.hitResult = null;

                                // Miniboss with Fire Veil in slot 5 also never uses Fire Veil Wand
                                var v15Mini = entity(TestBoss.class, 0, 64);
                                field(Entity.class, "position").set(v15Mini, new Vec3(0, 64, 2.6));
                                field(Entity.class, "blockPosition").set(v15Mini, new BlockPos(0, 64, 2));
                                field(Entity.class, "dimensions").set(v15Mini, EntityDimensions.scalable(0.6f, 2.9f));
                                v15Mini.setBoundingBox(new AABB(-0.3, 64, 2.3, 0.3, 66.9, 2.9));
                                var v15MiniStand = entity(TestStand.class, 0, 67.2);
                                field(Entity.class, "position").set(v15MiniStand, new Vec3(0, 67.2, 2.6));
                                v15MiniStand.label = Component.literal("☠ Voidling Radical 25M❤");
                                level.entities = List.of(v15Mini, v15MiniStand);
                                field(ZealotFarmController.class, "nextMinibossSoulcry").setLong(v13Ctrl, 0L);
                                field(ZealotFarmController.class, "farmTarget").set(v13Ctrl, null);
                                v8GameMode.uses = 0;
                                v8GameMode.useSlot = -1;
                                for (int t = 1; t <= 4; t++) {
                                    field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 310L + t);
                                    field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 95_000L + t * 50L);
                                    v13Inputs.reset();
                                    ZealotFarmController.tick(client,
                                            v15Tracker.acceptLive(v15Sampler.sample(level, player, v15ExtSess, 10 + t, null), true));
                                    require(v8GameMode.useSlot != 5,
                                            "V15-A Miniboss NEVER activates Fire Veil Wand on tick=" + t);
                                }
                                require(options.keyShift.isDown() && v8GameMode.uses >= 1,
                                        "V15-A Miniboss uses Shift + Soulcry + Melee only");

                                // V15-B: Immediate look at spawning boss during pendingBoss hold
                                var spawnStand = entity(TestStand.class, 8.0, 66.5);
                                field(Entity.class, "position").set(spawnStand, new Vec3(8.0, 66.5, 0.0));
                                spawnStand.label = Component.literal("☠ Voidgloom Seraph IV Spawned by: " + PLAYER);
                                level.entities = List.of(spawnStand);
                                field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                                player.setYRot(0.0f); // Facing +Z while spawning boss is toward +X (yaw ~ -90)
                                float yawBeforeSpawnLook = player.getYRot();
                                var v15Aim = (HumanAimEngine) field(ZealotFarmController.class, "aim").get(v13Ctrl);
                                v15Aim.reset();
                                var pendingObs = new FightTracker.Observation(
                                        new FightTracker.View(Status.WAITING, null, 400L, null, 0,
                                                FightTracker.Shield.UNKNOWN, 0, 0, false,
                                                FightTracker.Radiation.UNKNOWN, 0, false, false, false, true, true, List.of(), List.of()),
                                        Map.of(), true);
                                ZealotFarmController.tick(client, pendingObs);
                                long aimStart = field(HumanAimEngine.class, "started").getLong(v15Aim);
                                field(HumanAimEngine.class, "started").setLong(v15Aim, aimStart - 180L);
                                ZealotFarmController.tick(client, pendingObs);
                                require(Math.abs(HumanAimEngine.wrap(player.getYRot() - yawBeforeSpawnLook)) > 5.0,
                                        "V15-B Spawning boss pending hold smoothly rotates camera toward spawning Seraph: yaw=" + player.getYRot());

                                // V15-C: Overflux expiry triggers fresh deploy AND strict Overflux pull when boss leaves tether
                                cfg.usePowerOrb = true;
                                field(ZealotFarmController.class, "target").set(v13Ctrl, v7Boss);
                                field(ZealotFarmController.class, "farmTarget").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "orbAnchorPos").set(v13Ctrl, new Vec3(0, 64, 0));
                                field(ZealotFarmController.class, "orbActiveUntilTick").setLong(v13Ctrl, 330L);
                                field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 331L);
                                field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 105_000L);
                                field(ZealotFarmController.class, "lastUseTick").setLong(v13Ctrl, -1L);
                                field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                                field(Entity.class, "position").set(v7Boss, new Vec3(0, 64, 2.5));
                                var invOrbMethod = ZealotFarmController.class.getDeclaredMethod("invalidateFarOrb", ModConfig.class);
                                invOrbMethod.setAccessible(true);
                                invOrbMethod.invoke(v13Ctrl, cfg);
                                require(field(ZealotFarmController.class, "orbAnchorPos").get(v13Ctrl) == null,
                                        "V15-C Expired Overflux invalidates cleanly once tick >= orbActiveUntilTick");
                                Object v15Surv = field(ZealotFarmController.class, "survival").get(v13Ctrl);
                                v8GameMode.useSlot = -1;
                                ((SurvivalController) v15Surv).deployOrb(331L, v13Items);
                                require(v8GameMode.useSlot == 4 && field(ZealotFarmController.class, "orbAnchorPos").get(v13Ctrl) != null,
                                        "V15-C Fresh Overflux deploys cleanly after expiry");

                                // Boss wandered outside Overflux tether pulls player inward toward orb
                                field(ZealotFarmController.class, "orbAnchorPos").set(v13Ctrl, new Vec3(0, 64, 0));
                                field(ZealotFarmController.class, "orbActiveUntilTick").setLong(v13Ctrl, 2000L);
                                field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 335L);
                                field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                        .set(v13Combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
                                field(Entity.class, "position").set(player, new Vec3(0, 64, 12.2)); // > 11.5m maxR
                                field(Entity.class, "position").set(v7Boss, new Vec3(0, 64, 14.5));
                                player.setYRot(0.0f); // Facing boss (+Z), orb behind (-Z)
                                options.keyUp.setDown(false);
                                options.keyDown.setDown(false);
                                v13Actions.move(true, false, false, false);
                                require(!options.keyUp.isDown() && options.keyDown.isDown(),
                                        "V15-C Outside Overflux tether actively pulls inward away from boss outside orb range");

                                // V15-D: Laser Phase overhead low-ceiling block escape toward open headroom
                                Map<BlockPos, BlockState> ceilBlocks = new HashMap<>();
                                for (int cx = -5; cx <= 5; cx++) {
                                    for (int cz = -5; cz <= 5; cz++) {
                                        ceilBlocks.put(new BlockPos(cx, 63, cz), Blocks.STONE.defaultBlockState());
                                    }
                                }
                                // Put low ceiling overhead at (0, 66, 0) and toward +Z, leave -Z open sky
                                for (int cx = -1; cx <= 1; cx++) {
                                    for (int cz = 0; cz <= 4; cz++) {
                                        ceilBlocks.put(new BlockPos(cx, 66, cz), Blocks.STONE.defaultBlockState());
                                    }
                                }
                                level.blocks = ceilBlocks;
                                level.flatTerrain = false;
                                field(ZealotFarmController.class, "orbAnchorPos").set(v13Ctrl, null);
                                field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                        .set(v13Combat, local.voidgloom.combat.VoidgloomStateMachine.State.RADIATION_DEFENSE);
                                field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                field(Entity.class, "position").set(v7Boss, new Vec3(0.5, 64.0, 4.0));
                                player.setYRot(0.0f); // Facing +Z under ceiling; open headroom is -Z (retreat)
                                options.keyDown.setDown(false);
                                field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 340L);
                                field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 110_000L);
                                v13Actions.move(false, false, false, false);
                                require(options.keyDown.isDown(),
                                        "V15-D Laser Phase detects overhead ceiling block and moves toward open jump headroom");

                                // V15-E: Sub-tick render frame interpolation runs smoothly between tick endpoints
                                var lookAtMethod = ZealotFarmController.class.getDeclaredMethod("lookAt", Minecraft.class, Vec3.class);
                                lookAtMethod.setAccessible(true);
                                player.setYRot(0.0f);
                                field(ZealotFarmController.class, "aim").get(v13Ctrl).getClass().getMethod("reset")
                                        .invoke(field(ZealotFarmController.class, "aim").get(v13Ctrl));
                                field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 111_000L);
                                lookAtMethod.invoke(v13Ctrl, client, new Vec3(6.0, 65.5, 0.0));
                                field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 111_120L);
                                lookAtMethod.invoke(v13Ctrl, client, new Vec3(6.0, 65.5, 0.0));
                                float tickEndYaw = player.getYRot();
                                float baseYaw = field(ZealotFarmController.class, "renderBaseYaw").getFloat(v13Ctrl);
                                field(ZealotFarmController.class, "renderTurnStartNs")
                                        .setLong(v13Ctrl, System.nanoTime() - 25_000_000L);
                                ZealotFarmController.onRenderFrame(client);
                                float midFrameYaw = player.getYRot();
                                require(Math.abs(tickEndYaw - baseYaw) > 0.5f
                                                && Math.abs(midFrameYaw - baseYaw) > 0.1f
                                                && Math.abs(midFrameYaw - baseYaw) < Math.abs(tickEndYaw - baseYaw) + 0.01f,
                                        "V15-E onRenderFrame smoothly interpolates camera mid-tick without overshoot: base="
                                                + baseYaw + ", mid=" + midFrameYaw + ", end=" + tickEndYaw);

                                // V16-A: One-shot Voidling Fanatic NEVER holds Shift or wastes Katana Soulcry
                                level.flatTerrain = true;
                                level.blocks = new HashMap<>();
                                var v16Fanatic = entity(TestBoss.class, 0, 64);
                                field(Entity.class, "position").set(v16Fanatic, new Vec3(0, 64, 2.5));
                                field(Entity.class, "blockPosition").set(v16Fanatic, new BlockPos(0, 64, 2));
                                field(Entity.class, "dimensions").set(v16Fanatic, EntityDimensions.scalable(0.6f, 2.9f));
                                v16Fanatic.setBoundingBox(new AABB(-0.3, 64, 2.2, 0.3, 66.9, 2.8));
                                v16Fanatic.customName = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                var v16FanaticStand = entity(TestStand.class, 0, 67.2);
                                field(Entity.class, "position").set(v16FanaticStand, new Vec3(0, 67.2, 2.5));
                                v16FanaticStand.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                level.entities = List.of(v16Fanatic, v16FanaticStand);
                                field(ZealotFarmController.class, "target").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "farmTarget").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "lastEngagedFarmId").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "fdSneaking").setBoolean(v13Ctrl, false);
                                field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                                field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                field(ZealotFarmController.class, "lastPosition").set(v13Ctrl, new Vec3(0, 64, 0));
                                player.setYRot(0.0f);
                                options.keyShift.setDown(false);
                                v8GameMode.uses = 0;
                                v8GameMode.useSlot = -1;
                                UUID v16Sess = UUID.randomUUID();
                                var v16Tracker = new FightTracker(v16Sess, PLAYER, 4);
                                var v16Sampler = new ClientSampler();
                                for (int t = 1; t <= 3; t++) {
                                    v13Inputs.reset();
                                    ZealotFarmController.tick(client,
                                            v16Tracker.acceptLive(v16Sampler.sample(level, player, v16Sess, t, null), true));
                                    require(!options.keyShift.isDown() && v8GameMode.uses == 0,
                                            "V16-A One-shot Voidling Fanatic NEVER holds Shift or activates Soulcry: tick=" + t);
                                }

                                // V16-B: Falling to Floor 1 drops Floor 3 Miniboss and targets nearby Floor 1 Fanatic
                                var v16MiniF3 = entity(TestBoss.class, 0, 74);
                                field(Entity.class, "position").set(v16MiniF3, new Vec3(0, 74, 6.0));
                                field(Entity.class, "blockPosition").set(v16MiniF3, new BlockPos(0, 74, 6));
                                field(Entity.class, "dimensions").set(v16MiniF3, EntityDimensions.scalable(0.6f, 2.9f));
                                v16MiniF3.setBoundingBox(new AABB(-0.3, 74, 5.7, 0.3, 76.9, 6.3));
                                var v16MiniF3Stand = entity(TestStand.class, 0, 77.2);
                                field(Entity.class, "position").set(v16MiniF3Stand, new Vec3(0, 77.2, 6.0));
                                v16MiniF3Stand.label = Component.literal("☠ Voidling Radical 25M❤");
                                field(Entity.class, "position").set(v16Fanatic, new Vec3(0, 64, 4.0));
                                field(Entity.class, "blockPosition").set(v16Fanatic, new BlockPos(0, 64, 4));
                                v16Fanatic.setBoundingBox(new AABB(-0.3, 64, 3.7, 0.3, 66.9, 4.3));
                                field(Entity.class, "position").set(v16FanaticStand, new Vec3(0, 67.2, 4.0));
                                level.entities = List.of(v16MiniF3, v16MiniF3Stand, v16Fanatic, v16FanaticStand);
                                field(Entity.class, "position").set(player, new Vec3(0, 74, 0));
                                field(Entity.class, "blockPosition").set(player, new BlockPos(0, 74, 0));
                                field(ZealotFarmController.class, "lastPosition").set(v13Ctrl, new Vec3(0, 74, 0));
                                field(ZealotFarmController.class, "farmTarget").set(v13Ctrl, null);
                                ZealotFarmController.tick(client,
                                        v16Tracker.acceptLive(v16Sampler.sample(level, player, v16Sess, 10, null), true));
                                require(v16MiniF3.getUUID().equals(field(ZealotFarmController.class, "farmTarget").get(v13Ctrl)),
                                        "V16-B On Floor 3 targets same-floor Miniboss");
                                // Drop player down to Floor 1 (y=64)
                                field(Entity.class, "position").set(player, new Vec3(0, 64, 0));
                                field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                field(ZealotFarmController.class, "lastPosition").set(v13Ctrl, new Vec3(0, 64, 0));
                                ZealotFarmController.tick(client,
                                        v16Tracker.acceptLive(v16Sampler.sample(level, player, v16Sess, 11, null), true));
                                require(v16Fanatic.getUUID().equals(field(ZealotFarmController.class, "farmTarget").get(v13Ctrl)),
                                        "V16-B After falling to Floor 1, drops Floor 3 Miniboss and targets Floor 1 mob immediately");

                                // V16-C: Boss melee steps up 1-block ledge (jump + multi-tick un-shift) when colliding horizontally
                                Map<BlockPos, BlockState> stepBlocks = new HashMap<>();
                                for (int cx = -4; cx <= 4; cx++) {
                                    for (int cz = -4; cz <= 5; cz++) {
                                        stepBlocks.put(new BlockPos(cx, 63, cz), Blocks.STONE.defaultBlockState());
                                    }
                                }
                                stepBlocks.put(new BlockPos(0, 64, 1), Blocks.STONE.defaultBlockState());
                                level.blocks = stepBlocks;
                                level.flatTerrain = false;
                                field(ZealotFarmController.class, "target").set(v13Ctrl, v7Boss);
                                field(ZealotFarmController.class, "farmTarget").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "orbAnchorPos").set(v13Ctrl, null);
                                field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                        .set(v13Combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
                                field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                field(Entity.class, "position").set(v7Boss, new Vec3(0.5, 64.0, 2.8));
                                player.setYRot(0.0f);
                                player.setXRot(0.0f);
                                field(Entity.class, "onGround").setBoolean(player, true);
                                player.horizontalCollision = false;
                                options.keyShift.setDown(false);
                                options.keyJump.setDown(false);
                                field(ZealotFarmController.class, "fdSneaking").setBoolean(v13Ctrl, true);
                                field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 499L);
                                field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 119_950L);
                                v13Inputs.reset();
                                v13Actions.move(false, false, false, false);
                                require(options.keyShift.isDown(),
                                        "V16-C Engine acquires Shift ownership before step collision");
                                player.horizontalCollision = true;
                                field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 500L);
                                field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 120_000L);
                                v13Actions.move(true, false, false, false);
                                long unsneakUntil = field(ZealotFarmController.class, "terrainUnsneakTick").getLong(v13Ctrl);
                                player.horizontalCollision = false;
                                require(options.keyJump.isDown() && !options.keyShift.isDown() && unsneakUntil > 500L,
                                        "V16-C Boss melee jumps 1-block step and releases Shift for multiple ticks");

                                // V17-A: Mid-lower torso aimPoint on tall Endermen at close range never pulls upward to head
                                field(Entity.class, "position").set(player, new Vec3(0.0, 64.0, 0.0));
                                field(Entity.class, "position").set(v7Boss, new Vec3(0.0, 64.0, 2.4));
                                field(Entity.class, "dimensions").set(v7Boss, EntityDimensions.scalable(0.6f, 2.9f));
                                field(ZealotFarmController.class, "fdSneaking").setBoolean(v13Ctrl, true);
                                field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 125_000L);
                                Vec3 v17CloseAim = (Vec3) aimPtMethod.invoke(v13Ctrl, v7Boss);
                                require(v17CloseAim.y >= 64.95 && v17CloseAim.y <= 65.25,
                                        "V17-A Close-range tall Enderman aimPoint targets mid-lower torso without pitching upward to head: y="
                                                + v17CloseAim.y);

                                // V17-B & V17-C: Fanatic run-through at 2.5m + early 0❤ death-label release + Extremist stationary melee pocket
                                level.flatTerrain = true;
                                level.blocks = new HashMap<>();
                                field(Entity.class, "position").set(player, new Vec3(0.0, 64.0, 0.0));
                                field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                field(ZealotFarmController.class, "lastPosition").set(v13Ctrl, new Vec3(0.0, 64.0, 0.0));
                                player.setYRot(0.0f);
                                field(Entity.class, "position").set(v16Fanatic, new Vec3(0.0, 64.0, 2.5));
                                field(Entity.class, "blockPosition").set(v16Fanatic, new BlockPos(0, 64, 2));
                                v16Fanatic.setBoundingBox(new AABB(-0.3, 64.0, 2.2, 0.3, 66.9, 2.8));
                                v16FanaticStand.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                field(Entity.class, "position").set(v16FanaticStand, new Vec3(0.0, 67.2, 2.5));
                                var v17NextFanatic = entity(TestBoss.class, 0, 64);
                                field(Entity.class, "position").set(v17NextFanatic, new Vec3(2.0, 64.0, 5.0));
                                field(Entity.class, "blockPosition").set(v17NextFanatic, new BlockPos(2, 64, 5));
                                field(Entity.class, "dimensions").set(v17NextFanatic, EntityDimensions.scalable(0.6f, 2.9f));
                                v17NextFanatic.setBoundingBox(new AABB(1.7, 64.0, 4.7, 2.3, 66.9, 5.3));
                                v17NextFanatic.customName = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                var v17NextStand = entity(TestStand.class, 2, 67.2);
                                field(Entity.class, "position").set(v17NextStand, new Vec3(2.0, 67.2, 5.0));
                                v17NextStand.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                level.entities = List.of(v16Fanatic, v16FanaticStand, v17NextFanatic, v17NextStand);
                                field(ZealotFarmController.class, "target").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "farmTarget").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "lastEngagedFarmId").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "fdSneaking").setBoolean(v13Ctrl, false);
                                options.keyUp.setDown(false);
                                v13Inputs.reset();
                                field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 520L);
                                field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 130_000L);
                                ZealotFarmController.tick(client,
                                        v16Tracker.acceptLive(v16Sampler.sample(level, player, v16Sess, 20, null), true));
                                require(v16Fanatic.getUUID().equals(field(ZealotFarmController.class, "farmTarget").get(v13Ctrl))
                                                && options.keyUp.isDown(),
                                        "V17-C Fanatic at 2.5m keeps moving forward (run-through) while swinging instead of braking at 3.0m");
                                // Mark v16Fanatic dying via 0❤ label while entity is still present in level
                                v16FanaticStand.label = Component.literal("[Lv85] Voidling Fanatic 0❤");
                                field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 521L);
                                field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 130_050L);
                                ZealotFarmController.tick(client,
                                        v16Tracker.acceptLive(v16Sampler.sample(level, player, v16Sess, 21, null), true));
                                require(v17NextFanatic.getUUID().equals(field(ZealotFarmController.class, "farmTarget").get(v13Ctrl)),
                                        "V17-B Dying Fanatic (0❤ label) is released immediately on tick 1 without waiting for corpse despawn");

                                // V18-A: Voidling Fanatic (750k HP) NEVER holds Shift even after multi-hit
                                v16FanaticStand.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                v16Fanatic.hurtTime = 8;
                                level.entities = List.of(v16Fanatic, v16FanaticStand);
                                field(ZealotFarmController.class, "target").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "farmTarget").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "lastEngagedFarmId").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "farmTargetMultiHit").setBoolean(v13Ctrl, true);
                                field(ZealotFarmController.class, "fdSneaking").setBoolean(v13Ctrl, false);
                                options.keyShift.setDown(false);
                                for (int t = 1; t <= 4; t++) {
                                    v16Fanatic.hurtTime = 9 - t;
                                    field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 529L + t);
                                    field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 132_000L + t * 50L);
                                    v13Inputs.reset();
                                    ZealotFarmController.tick(client,
                                            v16Tracker.acceptLive(v16Sampler.sample(level, player, v16Sess, 30 + t, null), true));
                                    require(!options.keyShift.isDown(),
                                            "V18-A Voidling Fanatic NEVER holds Shift even after multi-hit on tick=" + t);
                                }
                                v16Fanatic.hurtTime = 0;

                                // V18-B: Boss teleport reaction delay prevents same-tick instant snap-turn
                                boolean prevV18Orb = cfg.usePowerOrb;
                                try {
                                    cfg.usePowerOrb = false;
                                    level.entities = List.of(v7Boss, v7OwnerStand);
                                    field(Entity.class, "position").set(player, new Vec3(0.0, 64.0, 0.0));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    field(ZealotFarmController.class, "lastPosition").set(v13Ctrl, new Vec3(0.0, 64.0, 0.0));
                                    field(Entity.class, "position").set(v7Boss, new Vec3(0.0, 64.0, 2.5));
                                    field(Entity.class, "dimensions").set(v7Boss, EntityDimensions.scalable(0.6f, 2.9f));
                                    player.setYRot(0.0f);
                                    player.setXRot(0.0f);
                                    field(ZealotFarmController.class, "lastTrackedBossPos").set(v13Ctrl, null);
                                    field(ZealotFarmController.class, "bossTeleportReactUntilTick").setLong(v13Ctrl, -1L);
                                    field(ZealotFarmController.class, "lastBossSeenTick").setLong(v13Ctrl, -100L);
                                    field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 539L);
                                    var v18BossObs540 = new FightTracker.Observation(
                                            new FightTracker.View(Status.TRACKING, v7Boss.getUUID(), 540L, 180_000_000L, 200,
                                                    FightTracker.Shield.CLEARED, 0, 1, false,
                                                    FightTracker.Radiation.ENDED, 0, false, false, false, true, false, List.of(), List.of()),
                                            Map.of(), false);
                                    ZealotFarmController.tick(client, v18BossObs540);
                                    // Boss teleports behind player (-Z) on consecutive tick 541
                                    field(Entity.class, "position").set(v7Boss, new Vec3(0.0, 64.0, -4.0));
                                    var v18BossObs541 = new FightTracker.Observation(
                                            new FightTracker.View(Status.TRACKING, v7Boss.getUUID(), 541L, 180_000_000L, 200,
                                                    FightTracker.Shield.CLEARED, 0, 1, false,
                                                    FightTracker.Radiation.ENDED, 0, false, false, false, true, false, List.of(), List.of()),
                                            Map.of(), false);
                                    ZealotFarmController.tick(client, v18BossObs541);
                                    require(Math.abs(HumanAimEngine.wrap(player.getYRot())) < 10.0,
                                            "V18-B Boss teleport does NOT snap-turn on the very same tick: yaw=" + player.getYRot());
                                    for (long t = 542L; t <= 551L; t++) {
                                        var v18FollowObs = new FightTracker.Observation(
                                                new FightTracker.View(Status.TRACKING, v7Boss.getUUID(), t, 180_000_000L, 200,
                                                        FightTracker.Shield.CLEARED, 0, 1, false,
                                                        FightTracker.Radiation.ENDED, 0, false, false, false, true, false, List.of(), List.of()),
                                                Map.of(), false);
                                        ZealotFarmController.tick(client, v18FollowObs);
                                    }
                                    require(Math.abs(HumanAimEngine.wrap(player.getYRot() - 180.0)) < 65.0,
                                            "V18-B After reaction window, camera smoothly turns toward teleported boss: yaw=" + player.getYRot());
                                } finally {
                                    cfg.usePowerOrb = prevV18Orb;
                                    field(Entity.class, "position").set(v7Boss, new Vec3(0.0, 64.0, 2.5));
                                }

                                // V18-C: Spawning boss hold NEVER aims at another player's Voidgloom Seraph stand
                                var v18ForeignSeraph = entity(TestStand.class, 8.0, 66.5);
                                field(Entity.class, "position").set(v18ForeignSeraph, new Vec3(8.0, 66.5, 0.0));
                                v18ForeignSeraph.label = Component.literal("☠ Voidgloom Seraph IV 190M❤");
                                var v18ForeignOwner = entity(TestStand.class, 8.0, 66.0);
                                field(Entity.class, "position").set(v18ForeignOwner, new Vec3(8.0, 66.0, 0.0));
                                v18ForeignOwner.label = Component.literal("Spawned by: OtherPlayer");
                                level.entities = List.of(v18ForeignSeraph, v18ForeignOwner);
                                field(ZealotFarmController.class, "lastEngagedFarmPos").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "lastKilledOrHitFarmPos").set(v13Ctrl, null);
                                var findSpawnLookMethod = ZealotFarmController.class.getDeclaredMethod(
                                        "findSpawningBossLookPoint", FightTracker.Observation.class, double.class);
                                findSpawnLookMethod.setAccessible(true);
                                Vec3 v18ForeignLook = (Vec3) findSpawnLookMethod.invoke(v13Ctrl, pendingObs, 12.0);
                                require(v18ForeignLook == null,
                                        "V18-C findSpawningBossLookPoint NEVER falls back to another player's Seraph stand: " + v18ForeignLook);

                                // V18-D: Visible multi-tick Overflux hold in hand before & after placement + world orb stand sync
                                cfg.usePowerOrb = true;
                                level.entities = List.of(v7Boss, v7OwnerStand);
                                field(Entity.class, "position").set(player, new Vec3(0.0, 64.0, 0.0));
                                field(Entity.class, "position").set(v7Boss, new Vec3(0.0, 64.0, 2.5));
                                field(ZealotFarmController.class, "target").set(v13Ctrl, v7Boss);
                                field(ZealotFarmController.class, "farmTarget").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "orbAnchorPos").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "orbActiveUntilTick").setLong(v13Ctrl, -1L);
                                field(ZealotFarmController.class, "orbEquipTick").setLong(v13Ctrl, -100L);
                                field(ZealotFarmController.class, "orbHoldUntilTick").setLong(v13Ctrl, -100L);
                                field(ZealotFarmController.class, "worldOrbStandSeen").setBoolean(v13Ctrl, false);
                                player.inventory.setSelectedSlot(3);
                                v8GameMode.useSlot = -1;
                                var deployOrbMethod = ZealotFarmController.class.getDeclaredMethod(
                                        "updateBossPowerOrbDeployment",
                                        Minecraft.class,
                                        Class.forName("local.voidgloom.engine.ZealotFarmController$Adapter"),
                                        ModConfig.class,
                                        Class.forName("local.voidgloom.engine.ZealotFarmController$LaserHazard"));
                                deployOrbMethod.setAccessible(true);
                                var laserHazardCtor = Class.forName("local.voidgloom.engine.ZealotFarmController$LaserHazard")
                                        .getDeclaredConstructor(boolean.class, int.class);
                                laserHazardCtor.setAccessible(true);
                                Object noLaserHazard = laserHazardCtor.newInstance(false, 1);
                                for (int t = 0; t < 4; t++) {
                                    field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 560L + t);
                                    field(ZealotFarmController.class, "lastUseTick").setLong(v13Ctrl, -1L);
                                    deployOrbMethod.invoke(v13Ctrl, client, v13AdapterObj, cfg, noLaserHazard);
                                    require(player.inventory.getSelectedSlot() == 4 && v8GameMode.useSlot != 4,
                                            "V18-D Overflux held visibly in hand for 4 ticks before right-click on tick=" + t);
                                }
                                field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 564L);
                                field(ZealotFarmController.class, "lastUseTick").setLong(v13Ctrl, -1L);
                                deployOrbMethod.invoke(v13Ctrl, client, v13AdapterObj, cfg, noLaserHazard);
                                require(v8GameMode.useSlot == 4 && field(ZealotFarmController.class, "orbAnchorPos").get(v13Ctrl) != null,
                                        "V18-D Overflux places on tick 4 after visible hold");
                                for (int t = 5; t <= 7; t++) {
                                    field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 560L + t);
                                    field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 135_000L + t * 50L);
                                    v13Inputs.reset();
                                    deployOrbMethod.invoke(v13Ctrl, client, v13AdapterObj, cfg, noLaserHazard);
                                    v13Actions.attack(false);
                                    require(player.inventory.getSelectedSlot() == 4,
                                            "V18-D Overflux stays visibly held after placement without instant sword swap on tick=" + t);
                                }
                                // World Overflux stand timer sync
                                var v18WorldOrb = entity(TestStand.class, 3.0, 66.0);
                                field(Entity.class, "position").set(v18WorldOrb, new Vec3(3.0, 66.0, 0.0));
                                v18WorldOrb.label = Component.literal("§c§lOverflux §e25s");
                                level.entities = List.of(v7Boss, v7OwnerStand, v18WorldOrb);
                                field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 570L);
                                var syncOrbMethod = ZealotFarmController.class.getDeclaredMethod("syncWorldPowerOrb");
                                syncOrbMethod.setAccessible(true);
                                syncOrbMethod.invoke(v13Ctrl);
                                Vec3 syncedOrbPos = (Vec3) field(ZealotFarmController.class, "orbAnchorPos").get(v13Ctrl);
                                long syncedOrbUntil = field(ZealotFarmController.class, "orbActiveUntilTick").getLong(v13Ctrl);
                                require(syncedOrbPos != null && Math.abs(syncedOrbPos.x - 3.0) < 0.01 && syncedOrbUntil == 570L + 500L,
                                        "V18-D syncWorldPowerOrb anchors to world Overflux stand with parsed 25s timer");

                                // V18-E: clearSight sees through target Blocks.BEACON collider & GLYPH_EVASION pathTo aims at beacon (not boss)
                                Map<BlockPos, BlockState> glyphBlocks = new HashMap<>();
                                for (int cx = -6; cx <= 6; cx++) {
                                    for (int cz = -6; cz <= 6; cz++) {
                                        glyphBlocks.put(new BlockPos(cx, 63, cz), Blocks.STONE.defaultBlockState());
                                    }
                                }
                                glyphBlocks.put(new BlockPos(0, 64, 5), Blocks.BEACON.defaultBlockState());
                                level.blocks = glyphBlocks;
                                level.flatTerrain = false;
                                field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                var clearSightMethod = ZealotFarmController.class.getDeclaredMethod("clearSight", Vec3.class);
                                clearSightMethod.setAccessible(true);
                                boolean beaconSight = (boolean) clearSightMethod.invoke(v13Ctrl, new Vec3(0.5, 64.9, 5.5));
                                require(beaconSight,
                                        "V18-E clearSight returns true through target Blocks.BEACON collider");
                                field(Entity.class, "position").set(v7Boss, new Vec3(0.5, 64.0, 2.5));
                                field(ZealotFarmController.class, "target").set(v13Ctrl, v7Boss);
                                field(ZealotFarmController.class, "farmTarget").set(v13Ctrl, null);
                                field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                        .set(v13Combat, local.voidgloom.combat.VoidgloomStateMachine.State.GLYPH_EVASION);
                                player.setYRot(0.0f);
                                field(ZealotFarmController.class, "route").set(v13Ctrl, List.of());
                                field(ZealotFarmController.class, "routeGoal").set(v13Ctrl, null);
                                field(ZealotFarmController.class, "tick").setLong(v13Ctrl, 580L);
                                field(ZealotFarmController.class, "nowMs").setLong(v13Ctrl, 136_000L);
                                v13Actions.pathTo(new local.voidgloom.core.Frame.Position(-4.5, 64.5, 0.5));
                                require(HumanAimEngine.wrap(player.getYRot()) > 5.0,
                                        "V18-E GLYPH_EVASION pathTo turns camera toward beacon (-X, +yaw) instead of locking on nearby boss: yaw="
                                                + player.getYRot());

                                // V19-A: selectFarmTarget rejects a close mob 100% sealed behind a solid wall, picking reachable mob instead
                                Map<BlockPos, BlockState> prevV19Blocks = level.blocks;
                                boolean prevV19Flat = level.flatTerrain;
                                try {
                                    Map<BlockPos, BlockState> roomWallBlocks = new HashMap<>();
                                    // Sealed enclosure around (0, 64, 6) so LocalGridPathfinder cannot reach it
                                    for (int wx = -2; wx <= 2; wx++) {
                                        for (int wy = 64; wy <= 66; wy++) {
                                            roomWallBlocks.put(new BlockPos(wx, wy, 4), Blocks.STONE.defaultBlockState());
                                            roomWallBlocks.put(new BlockPos(wx, wy, 8), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    for (int wz = 4; wz <= 8; wz++) {
                                        for (int wy = 64; wy <= 66; wy++) {
                                            roomWallBlocks.put(new BlockPos(-2, wy, wz), Blocks.STONE.defaultBlockState());
                                            roomWallBlocks.put(new BlockPos(2, wy, wz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    level.blocks = roomWallBlocks;
                                    level.flatTerrain = true;
                                    var walledMob = entity(TestBoss.class, 0, 64);
                                    field(Entity.class, "position").set(walledMob, new Vec3(0.5, 64.0, 6.5));
                                    field(Entity.class, "blockPosition").set(walledMob, new BlockPos(0, 64, 6));
                                    field(Entity.class, "dimensions").set(walledMob, EntityDimensions.scalable(0.6f, 2.9f));
                                    walledMob.customName = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                    var walledStand = entity(TestStand.class, 0, 67.2);
                                    field(Entity.class, "position").set(walledStand, new Vec3(0.5, 67.2, 6.5));
                                    walledStand.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                    var openMob = entity(TestBoss.class, 0, 64);
                                    field(Entity.class, "position").set(openMob, new Vec3(0.5, 64.0, -9.5));
                                    field(Entity.class, "blockPosition").set(openMob, new BlockPos(0, 64, -10));
                                    field(Entity.class, "dimensions").set(openMob, EntityDimensions.scalable(0.6f, 2.9f));
                                    openMob.customName = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                    var openStand = entity(TestStand.class, 0, 67.2);
                                    field(Entity.class, "position").set(openStand, new Vec3(0.5, 67.2, -9.5));
                                    openStand.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                    level.entities = List.of(walledMob, walledStand, openMob, openStand);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    field(ZealotFarmController.class, "farmTarget").set(v13Ctrl, null);
                                    @SuppressWarnings("unchecked")
                                    Map<UUID, Long> v19Bl = (Map<UUID, Long>) field(ZealotFarmController.class, "farmBlacklistUntil").get(v13Ctrl);
                                    v19Bl.clear();
                                    UUID v19SelSess = UUID.randomUUID();
                                    var v19SelTracker = new FightTracker(v19SelSess, PLAYER, 4);
                                    var v19SelSampler = new ClientSampler();
                                    var v19SelObs = v19SelTracker.acceptLive(v19SelSampler.sample(level, player, v19SelSess, 1, null), true);
                                    var selectFarmMethod = ZealotFarmController.class.getDeclaredMethod(
                                            "selectFarmTarget", FightTracker.Observation.class);
                                    selectFarmMethod.setAccessible(true);
                                    Entity pickedFarm = (Entity) selectFarmMethod.invoke(v13Ctrl, v19SelObs);
                                    require(pickedFarm != null && openMob.getUUID().equals(pickedFarm.getUUID()),
                                            "V19-A selectFarmTarget skips closer wall-sealed mob and picks reachable openMob: picked="
                                                    + (pickedFarm == null ? "null" : pickedFarm.getUUID()));

                                    // V19-B: engageFarm anti-orbit whiff recovery stops forward/orbit at >=6 whiffs & blacklists at >=34
                                    ZealotFarmController.stop(client);
                                    level.blocks = new HashMap<>();
                                    level.flatTerrain = true;
                                    var whiffMob = entity(TestBoss.class, 0, 64);
                                    field(Entity.class, "position").set(whiffMob, new Vec3(0.5, 64.0, 2.6));
                                    field(Entity.class, "blockPosition").set(whiffMob, new BlockPos(0, 64, 2));
                                    field(Entity.class, "dimensions").set(whiffMob, EntityDimensions.scalable(0.6f, 2.9f));
                                    whiffMob.setBoundingBox(new AABB(0.2, 64.0, 2.3, 0.8, 66.9, 2.9));
                                    whiffMob.customName = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                    var whiffStand = entity(TestStand.class, 0, 67.2);
                                    field(Entity.class, "position").set(whiffStand, new Vec3(0.5, 67.2, 2.6));
                                    whiffStand.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                    level.entities = List.of(whiffMob, whiffStand);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    player.setYRot(0.0f);
                                    player.setXRot(0.0f);
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V19-B whiff recovery");
                                    Object whiffCtrl = field(ZealotFarmController.class, "run").get(null);
                                    StochasticInputEngine whiffInputs = (StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(whiffCtrl);
                                    @SuppressWarnings("unchecked")
                                    Map<UUID, Long> whiffBl = (Map<UUID, Long>) field(ZealotFarmController.class, "farmBlacklistUntil").get(whiffCtrl);
                                    field(ZealotFarmController.class, "lastPosition").set(whiffCtrl, new Vec3(0.5, 64.0, 0.5));
                                    UUID v19WhiffSess = UUID.randomUUID();
                                    var v19WhiffTracker = new FightTracker(v19WhiffSess, PLAYER, 4);
                                    var v19WhiffSampler = new ClientSampler();
                                    var whiffObs1 = v19WhiffTracker.acceptLive(v19WhiffSampler.sample(level, player, v19WhiffSess, 1, null), true);
                                    ZealotFarmController.tick(client, whiffObs1);
                                    whiffInputs.reset();
                                    field(ZealotFarmController.class, "farmTargetFirstAttackTick").setLong(whiffCtrl, 1L);
                                    boolean stabilizedAtWhiff6 = false;
                                    for (int t = 2; t <= 42; t++) {
                                        var obs = v19WhiffTracker.acceptLive(v19WhiffSampler.sample(level, player, v19WhiffSess, t, null), true);
                                        ZealotFarmController.tick(client, obs);
                                        if (field(ZealotFarmController.class, "farmWhiffTicks").getInt(whiffCtrl) >= 6
                                                && !options.keyUp.isDown() && !options.keyLeft.isDown() && !options.keyRight.isDown()) {
                                            stabilizedAtWhiff6 = true;
                                        }
                                    }
                                    require(stabilizedAtWhiff6 && whiffBl.containsKey(whiffMob.getUUID()),
                                            "V19-B engageFarm freezes movement on >=6 whiffs and blacklists un-hittable mob after >=34 whiffs");

                                    // V19-C: Boss-spawn Pre-Action pre-deploys Summoning Ring / casts Soulcry / prepares Terminator on BOSS_READY
                                    ZealotFarmController.stop(client);
                                    ItemStack v19Summon = new ItemStack(Items.PLAYER_HEAD);
                                    v19Summon.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Summoning Ring"));
                                    ItemStack v19Term = new ItemStack(Items.BOW);
                                    v19Term.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Terminator"));
                                    player.inventory.setItem(2, v19Summon);
                                    player.inventory.setItem(7, v19Term);
                                    var prevPreStrategy = cfg.hitshieldStrategy;
                                    try {
                                        cfg.hitshieldStrategy = ModConfig.HitshieldStrategy.AUTO;
                                        require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V19-C spawn pre-action");
                                        Object preCtrl = field(ZealotFarmController.class, "run").get(null);
                                        StochasticInputEngine preInputs = (StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(preCtrl);
                                        QuestController preQuest = (QuestController) field(ZealotFarmController.class, "quest").get(preCtrl);
                                        field(ZealotFarmController.class, "lastEngagedFarmPos").set(preCtrl, new Vec3(0.5, 64.0, 6.5));
                                        field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                        field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                        field(ZealotFarmController.class, "lastPosition").set(preCtrl, new Vec3(0.5, 64.0, 0.5));
                                        player.setYRot(0.0f);
                                        // Stray farm mob should NOT pull player away while BOSS_READY
                                        level.entities = List.of(openMob, openStand);
                                        preQuest.onSidebar(QuestController.SidebarStatus.BOSS_READY, 1L);
                                        v8GameMode.uses = 0;
                                        boolean deployedSummonInSpawn = false;
                                        boolean usedSoulcryInSpawn = false;
                                        boolean usedTermInSpawn = false;
                                        for (int t = 1; t <= 8; t++) {
                                            field(ZealotFarmController.class, "lastUseTick").setLong(preCtrl, -1L);
                                            preInputs.reset();
                                            var obs = new FightTracker.Observation(
                                                    new FightTracker.View(Status.WAITING, null, t, null, 0,
                                                            FightTracker.Shield.UNKNOWN, 0, 0, false,
                                                            FightTracker.Radiation.UNKNOWN, 0, false, false, false, true, true, List.of(), List.of()),
                                                    Map.of(openMob.getUUID(), FightTracker.FarmTarget.VOIDLING_FANATIC), false);
                                            ZealotFarmController.tick(client, obs);
                                            require(!options.keyUp.isDown() && !options.keySprint.isDown(),
                                                    "V19-C Boss spawn Pre-Action never chases farm mobs on tick=" + t);
                                            if (v8GameMode.useSlot == 2) deployedSummonInSpawn = true;
                                            if (v8GameMode.useSlot == 3) usedSoulcryInSpawn = true;
                                            if (v8GameMode.useSlot == 7) usedTermInSpawn = true;
                                        }
                                        require(deployedSummonInSpawn && usedSoulcryInSpawn && usedTermInSpawn,
                                                "V19-C Spawn Pre-Action deploys Summons + casts Soulcry + pre-fires Terminator: summon="
                                                        + deployedSummonInSpawn + ", soulcry=" + usedSoulcryInSpawn + ", term=" + usedTermInSpawn);
                                        // Boss materializes on tick 9 -> must NOT double-toggle Summoning Ring
                                        v8GameMode.useSlot = -1;
                                        level.entities = List.of(v7Boss, v7OwnerStand, v7NameStand);
                                        field(Entity.class, "position").set(v7Boss, new Vec3(0.5, 64.0, 6.5));
                                        var bossTickObs = new FightTracker.Observation(
                                                new FightTracker.View(Status.TRACKING, v7Boss.getUUID(), 9L, 210_000_000L, 200,
                                                        FightTracker.Shield.ACTIVE, 100, 1, false,
                                                        FightTracker.Radiation.ENDED, 0, false, false, false, true, false, List.of(), List.of()),
                                                Map.of(), false);
                                        field(ZealotFarmController.class, "lastUseTick").setLong(preCtrl, -1L);
                                        preInputs.reset();
                                        ZealotFarmController.tick(client, bossTickObs);
                                        require(v8GameMode.useSlot != 2,
                                                "V19-C Round 1 Hitshield skips duplicate Summoning Ring click after spawn pre-deploy");

                                        // V19-D: Overflux distance invalidation enforces 300-tick suppression & syncWorldPowerOrb keeps anchor >14m
                                        cfg.usePowerOrb = true;
                                        Object preCombat = field(ZealotFarmController.class, "combat").get(preCtrl);
                                        field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                                .set(preCombat, local.voidgloom.combat.VoidgloomStateMachine.State.GLYPH_EVASION);
                                        field(ZealotFarmController.class, "orbAnchorPos").set(preCtrl, new Vec3(0.5, 64.0, 0.5));
                                        field(ZealotFarmController.class, "orbActiveUntilTick").setLong(preCtrl, 2000L);
                                        field(ZealotFarmController.class, "worldOrbStandSeen").setBoolean(preCtrl, true);
                                        level.entities = List.of(v7Boss, v7OwnerStand); // Stand temporarily out of view
                                        field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 19.0)); // >14m away during glyph
                                        field(ZealotFarmController.class, "tick").setLong(preCtrl, 100L);
                                        var syncV19Orb = ZealotFarmController.class.getDeclaredMethod("syncWorldPowerOrb");
                                        syncV19Orb.setAccessible(true);
                                        syncV19Orb.invoke(preCtrl);
                                        require(field(ZealotFarmController.class, "orbAnchorPos").get(preCtrl) != null,
                                                "V19-D syncWorldPowerOrb retains Overflux anchor while temporarily >14m away during glyph");
                                        // Leaving >23.5m outside glyph sets 300-tick anti-spam cooldown
                                        field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                                .set(preCombat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
                                        field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 26.0));
                                        var invV19Orb = ZealotFarmController.class.getDeclaredMethod("invalidateFarOrb", ModConfig.class);
                                        invV19Orb.setAccessible(true);
                                        invV19Orb.invoke(preCtrl, cfg);
                                        require(field(ZealotFarmController.class, "orbAnchorPos").get(preCtrl) == null
                                                        && field(ZealotFarmController.class, "orbDistanceSuppressedUntilTick").getLong(preCtrl) >= 400L,
                                                "V19-D Far Overflux invalidation (>23.5m) enforces 300-tick recast suppression to stop orb spam");

                                        // V19-E: Obstructed Yang Glyph behind 3-wide pillar routes cleanly around obstacle with corner-safe lookahead
                                        Map<BlockPos, BlockState> pillarBlocks = new HashMap<>();
                                        for (int px = -6; px <= 6; px++) {
                                            for (int pz = -2; pz <= 8; pz++) {
                                                pillarBlocks.put(new BlockPos(px, 63, pz), Blocks.STONE.defaultBlockState());
                                            }
                                        }
                                        for (int px = -1; px <= 1; px++) {
                                            for (int py = 64; py <= 66; py++) {
                                                pillarBlocks.put(new BlockPos(px, py, 3), Blocks.STONE.defaultBlockState());
                                            }
                                        }
                                        pillarBlocks.put(new BlockPos(0, 64, 6), Blocks.BEACON.defaultBlockState());
                                        level.blocks = pillarBlocks;
                                        level.flatTerrain = false;
                                        field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                        field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                        field(ZealotFarmController.class, "orbAnchorPos").set(preCtrl, null);
                                        field(ZealotFarmController.class, "target").set(preCtrl, v7Boss);
                                        field(ZealotFarmController.class, "farmTarget").set(preCtrl, null);
                                        field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                                .set(preCombat, local.voidgloom.combat.VoidgloomStateMachine.State.GLYPH_EVASION);
                                        field(ZealotFarmController.class, "route").set(preCtrl, List.of());
                                        field(ZealotFarmController.class, "routeGoal").set(preCtrl, null);
                                        field(ZealotFarmController.class, "tick").setLong(preCtrl, 120L);
                                        field(ZealotFarmController.class, "nowMs").setLong(preCtrl, 140_000L);
                                        Object preAdapterObj = v8AdapterCtor.newInstance(preCtrl, client);
                                        var preActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) preAdapterObj;
                                        preActions.pathTo(new local.voidgloom.core.Frame.Position(0.5, 64.5, 6.5));
                                        @SuppressWarnings("unchecked")
                                        List<BlockPos> glyphRoute = (List<BlockPos>) field(ZealotFarmController.class, "route").get(preCtrl);
                                        boolean hitsPillar = glyphRoute.stream().anyMatch(bp ->
                                                bp.getZ() == 3 && bp.getX() >= -1 && bp.getX() <= 1 && bp.getY() >= 64);
                                        require(glyphRoute.size() >= 3 && !hitsPillar,
                                                "V19-E Obstructed Yang Glyph computes clean detour around 3-wide pillar: route=" + glyphRoute);

                                        // V19-F: 240Hz critically-damped per-render-frame camera advances smoothly in GCD steps and yields on external mouse
                                        ZealotFarmController.stop(client);
                                        require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V19-F render camera");
                                        Object rfCtrl = field(ZealotFarmController.class, "run").get(null);
                                        field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                        player.setYRot(0.0f);
                                        player.setXRot(0.0f);
                                        ZealotFarmController.onRenderFrame(client, 0.25f);
                                        field(ZealotFarmController.class, "lastRenderFrameNs").setLong(rfCtrl, System.nanoTime() - 8_000_000L);
                                        ZealotFarmController.onRenderFrame(client, 0.50f);
                                        var rfLookMethod = ZealotFarmController.class.getDeclaredMethod("lookAt", Minecraft.class, Vec3.class);
                                        rfLookMethod.setAccessible(true);
                                        rfLookMethod.invoke(rfCtrl, client, new Vec3(6.5, 65.62, 0.5));
                                        require(Math.abs(player.getYRot()) < 1e-4f
                                                        && field(ZealotFarmController.class, "renderAimActive").getBoolean(rfCtrl),
                                                "V19-F Live render loop delegates rotation from tick lookAt to per-frame spring");
                                        float rfGcd = HumanAimEngine.sensitivityGcd(0.5);
                                        float rfPrevYaw = player.getYRot();
                                        for (int f = 0; f < 10; f++) {
                                            field(ZealotFarmController.class, "lastRenderFrameNs")
                                                    .setLong(rfCtrl, System.nanoTime() - 8_000_000L);
                                            ZealotFarmController.onRenderFrame(client, (f % 4) * 0.25f);
                                            float rfNextYaw = player.getYRot();
                                            float step = rfNextYaw - rfPrevYaw;
                                            require(rfNextYaw <= rfPrevYaw && rfNextYaw >= -90.5f,
                                                    "V19-F Camera progresses monotonically toward -90 deg: prev=" + rfPrevYaw + ", next=" + rfNextYaw);
                                            require(Math.abs(step / rfGcd - Math.rint(step / rfGcd)) < 1e-3,
                                                    "V19-F Frame delta obeys exact mouse sensitivity GCD: step=" + step + ", gcd=" + rfGcd);
                                            rfPrevYaw = rfNextYaw;
                                        }
                                        require(rfPrevYaw < -15.0f && rfPrevYaw > -90.5f,
                                                "V19-F Ten 8ms frames produce silky smooth rotation progress: yaw=" + rfPrevYaw);
                                        // Simulate user moving mouse manually (>6 deg external jump) -> yields gracefully
                                        player.setYRot(rfPrevYaw + 20.0f);
                                        float userYaw = player.getYRot();
                                        field(ZealotFarmController.class, "lastRenderFrameNs")
                                                .setLong(rfCtrl, System.nanoTime() - 8_000_000L);
                                        ZealotFarmController.onRenderFrame(client, 0.75f);
                                        require(Math.abs(player.getYRot() - userYaw) < 1e-4f
                                                        && field(ZealotFarmController.class, "manualMouseYieldUntilMs").getLong(rfCtrl) > 0L,
                                                "V19-F Manual mouse movement yields smoothly without fighting user");

                                        // V20-A: ClientSampler isolates Laser Phase using boss mount + Guardian beam ownership
                                        ZealotFarmController.stop(client);
                                        var v20Sampler = new ClientSampler();
                                        UUID v20Sess = UUID.randomUUID();
                                        var v20Tracker = new FightTracker(v20Sess, PLAYER, 4);
                                        var v20OwnBoss = entity(TestBoss.class, 0.0, 64.0);
                                        field(Entity.class, "position").set(v20OwnBoss, new Vec3(0.0, 64.0, 0.0));
                                        var v20OwnOwner = entity(TestStand.class, 0.0, 67.0);
                                        v20OwnOwner.label = Component.literal("Spawned by: " + PLAYER);
                                        var v20OwnName = entity(TestStand.class, 0.0, 67.4);
                                        v20OwnName.label = Component.literal("☠ Voidgloom Seraph IV 175M❤");
                                        var v20ForeignBoss = entity(TestBoss.class, 10.0, 64.0);
                                        field(Entity.class, "position").set(v20ForeignBoss, new Vec3(10.0, 64.0, 0.0));
                                        var v20ForeignOwner = entity(TestStand.class, 10.0, 67.0);
                                        v20ForeignOwner.label = Component.literal("Spawned by: OtherPlayer");
                                        var v20ForeignName = entity(TestStand.class, 10.0, 67.4);
                                        v20ForeignName.label = Component.literal("☠ Voidgloom Seraph IV 105M❤");
                                        var v20ForeignMount = entity(TestStand.class, 10.0, 64.0);
                                        field(Entity.class, "vehicle").set(v20ForeignBoss, v20ForeignMount);
                                        var v20ForeignGuardian = fixture(TestGuardian.class);
                                        field(Entity.class, "position").set(v20ForeignGuardian, new Vec3(14.0, 65.5, 0.0));
                                        v20ForeignGuardian.attackTarget = v20ForeignBoss;
                                        field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                        level.entities = List.of(v20OwnBoss, v20OwnOwner, v20OwnName,
                                                v20ForeignBoss, v20ForeignOwner, v20ForeignName, v20ForeignMount, v20ForeignGuardian);
                                        level.blocks = new HashMap<>();
                                        level.flatTerrain = true;
                                        v20Tracker.accept(v20Sampler.sample(level, player, v20Sess, 1, null));
                                        var v20LockedView = v20Tracker.accept(v20Sampler.sample(level, player, v20Sess, 2, null));
                                        require(v20LockedView.status() == Status.TRACKING && v20OwnBoss.getUUID().equals(v20LockedView.boss()),
                                                "V20-A Locked onto own unmounted Seraph boss");
                                        var v20ForeignLaserFrame = v20Sampler.sample(level, player, v20Sess, 3, v20LockedView.boss());
                                        var v20ForeignLaserView = v20Tracker.accept(v20ForeignLaserFrame);
                                        require(v20ForeignLaserFrame.signals().stream().noneMatch(s -> s.kind() == SignalKind.RADIATION_STARTED)
                                                        && v20ForeignLaserView.radiation() != FightTracker.Radiation.ACTIVE,
                                                "V20-A Unmounted own boss NEVER triggers RADIATION_STARTED from another boss's active Guardian");
                                        // Mount own boss & shoot own Guardian beam across own boss -> emits RADIATION_STARTED; dismount -> ENDED
                                        var v20OwnMount = entity(TestStand.class, 0.0, 64.0);
                                        field(Entity.class, "vehicle").set(v20OwnBoss, v20OwnMount);
                                        var v20OwnGuardian = fixture(TestGuardian.class);
                                        field(Entity.class, "position").set(v20OwnGuardian, new Vec3(0.0, 65.5, -5.0));
                                        var v20OwnBeamEnd = entity(TestStand.class, 0.0, 65.5);
                                        field(Entity.class, "position").set(v20OwnBeamEnd, new Vec3(0.0, 65.5, 5.0));
                                        v20OwnGuardian.attackTarget = v20OwnBeamEnd;
                                        level.entities = List.of(v20OwnBoss, v20OwnOwner, v20OwnName, v20OwnMount, v20OwnGuardian, v20OwnBeamEnd,
                                                v20ForeignBoss, v20ForeignOwner, v20ForeignName, v20ForeignMount, v20ForeignGuardian);
                                        var v20OwnLaserFrame = v20Sampler.sample(level, player, v20Sess, 4, v20LockedView.boss());
                                        var v20OwnLaserView = v20Tracker.accept(v20OwnLaserFrame);
                                        require(v20OwnLaserFrame.signals().stream().anyMatch(s -> s.kind() == SignalKind.RADIATION_STARTED)
                                                        && v20OwnLaserView.radiation() == FightTracker.Radiation.ACTIVE,
                                                "V20-A Mounted own boss with active Guardian beam emits RADIATION_STARTED");
                                        field(Entity.class, "vehicle").set(v20OwnBoss, null);
                                        var v20DismountFrame = v20Sampler.sample(level, player, v20Sess, 5, v20LockedView.boss());
                                        var v20DismountView = v20Tracker.accept(v20DismountFrame);
                                        require(v20DismountFrame.signals().stream().anyMatch(s -> s.kind() == SignalKind.RADIATION_ENDED)
                                                        && v20DismountView.radiation() == FightTracker.Radiation.ENDED,
                                                "V20-A Dismounting own boss immediately emits RADIATION_ENDED");

                                        // V20-B: ZealotFarmController.scanLaserHazard returns no threat when boss is unmounted
                                        require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V20-B/C");
                                        Object v20Ctrl = field(ZealotFarmController.class, "run").get(null);
                                        var scanHazardMethod = ZealotFarmController.class.getDeclaredMethod("scanLaserHazard", Entity.class);
                                        scanHazardMethod.setAccessible(true);
                                        field(Entity.class, "position").set(player, new Vec3(0.0, 64.0, 1.5));
                                        field(Entity.class, "position").set(v20OwnBoss, new Vec3(0.0, 64.0, 0.0));
                                        field(Entity.class, "vehicle").set(v20OwnBoss, null);
                                        v20OwnGuardian.attackTarget = v20OwnBeamEnd;
                                        Object unmountedHazard = scanHazardMethod.invoke(v20Ctrl, v20OwnBoss);
                                        var beamAtAltMethod = unmountedHazard.getClass().getDeclaredMethod("beamAtAltitude");
                                        beamAtAltMethod.setAccessible(true);
                                        boolean unmountedBeamAtAlt = (boolean) beamAtAltMethod.invoke(unmountedHazard);
                                        @SuppressWarnings("unchecked")
                                        List<?> unmountedBeams = (List<?>) field(ZealotFarmController.class, "liveLaserBeams").get(null);
                                        require(!unmountedBeamAtAlt && unmountedBeams.isEmpty(),
                                                "V20-B scanLaserHazard reports zero beams and zero hazard when own boss is unmounted");

                                        // V20-C: Terminator Hit Phase holds slot 7 continuously with zero A/D on open ground,
                                        // and commits to a single strafe direction with zero A<->D flips when backed against a wall.
                                        StochasticInputEngine v20Inputs = (StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(v20Ctrl);
                                        cfg.hitshieldStrategy = ModConfig.HitshieldStrategy.TERMINATOR_ONLY;
                                        cfg.terminatorSafeDistance = 5.8;
                                        cfg.usePowerOrb = false;
                                        cfg.useSoulcry = true;
                                        cfg.orbitInCombat = true;
                                        level.entities = List.of(v20OwnBoss, v20OwnOwner, v20OwnName);
                                        field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                        field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                        field(ZealotFarmController.class, "lastPosition").set(v20Ctrl, new Vec3(0.5, 64.0, 0.5));
                                        field(Entity.class, "position").set(v20OwnBoss, new Vec3(0.5, 64.0, 6.5));
                                        field(Entity.class, "blockPosition").set(v20OwnBoss, new BlockPos(0, 64, 6));
                                        field(Entity.class, "dimensions").set(v20OwnBoss, EntityDimensions.scalable(0.6f, 2.9f));
                                        player.setYRot(0.0f);
                                        player.setXRot(0.0f);
                                        player.inventory.setSelectedSlot(3);
                                        int v20StrafeTicksOpen = 0;
                                        for (int t = 1; t <= 14; t++) {
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v20Ctrl, -1L);
                                            v20Inputs.reset();
                                            var hitObs = new FightTracker.Observation(
                                                    new FightTracker.View(Status.TRACKING, v20OwnBoss.getUUID(), t, null, 200,
                                                            FightTracker.Shield.ACTIVE, 80, 1, false,
                                                            FightTracker.Radiation.ENDED, 0, false, false, false, true, false, List.of(), List.of()),
                                                    Map.of(), false);
                                            ZealotFarmController.tick(client, hitObs);
                                            if (t >= 3) {
                                                require(player.inventory.getSelectedSlot() == 7,
                                                        "V20-C Open Terminator Hit Phase continuously holds Terminator (slot 7) on tick=" + t
                                                                + ", slot=" + player.inventory.getSelectedSlot());
                                                if (options.keyLeft.isDown() || options.keyRight.isDown()) v20StrafeTicksOpen++;
                                            }
                                        }
                                        require(v20StrafeTicksOpen == 0,
                                                "V20-C Open Terminator Hit Phase produces ZERO A/D strafe spam: ticks=" + v20StrafeTicksOpen);
                                        // Backed against wall at 4.0m (wants retreat < 5.8m) -> commits to ONE strafe direction without A<->D flipping
                                        Map<BlockPos, BlockState> wallBehindBlocks = new HashMap<>();
                                        for (int wx = -2; wx <= 2; wx++) {
                                            for (int wy = 64; wy <= 66; wy++) {
                                                wallBehindBlocks.put(new BlockPos(wx, wy, -1), Blocks.STONE.defaultBlockState());
                                            }
                                        }
                                        level.blocks = wallBehindBlocks;
                                        level.flatTerrain = true;
                                        field(Entity.class, "position").set(v20OwnBoss, new Vec3(0.5, 64.0, 4.5));
                                        boolean sawCommitLeft = false;
                                        boolean sawCommitRight = false;
                                        for (int t = 15; t <= 26; t++) {
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v20Ctrl, -1L);
                                            v20Inputs.reset();
                                            var hitObs = new FightTracker.Observation(
                                                    new FightTracker.View(Status.TRACKING, v20OwnBoss.getUUID(), t, null, 200,
                                                            FightTracker.Shield.ACTIVE, 60, 1, false,
                                                            FightTracker.Radiation.ENDED, 0, false, false, false, true, false, List.of(), List.of()),
                                                    Map.of(), false);
                                            ZealotFarmController.tick(client, hitObs);
                                            if (options.keyLeft.isDown()) sawCommitLeft = true;
                                            if (options.keyRight.isDown()) sawCommitRight = true;
                                        }
                                        require((sawCommitLeft ^ sawCommitRight),
                                                "V20-C Wall-backed Terminator commits to ONE escape direction with ZERO A<->D flip: left="
                                                        + sawCommitLeft + ", right=" + sawCommitRight);

                                        // V20-D: Unfocused operation works when options.pauseOnLostFocus==false (F3+P), suspends when true
                                        ZealotFarmController.stop(client);
                                        level.blocks = new HashMap<>();
                                        level.flatTerrain = true;
                                        boolean prevPauseLostFocus = options.pauseOnLostFocus;
                                        try {
                                            field(Window.class, "focused").setBoolean(client.getWindow(), false);
                                            options.pauseOnLostFocus = false;
                                            require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V20-D unfocused");
                                            Object ufCtrl = field(ZealotFarmController.class, "run").get(null);
                                            var ufMob = entity(TestBoss.class, 0.5, 64.0);
                                            field(Entity.class, "position").set(ufMob, new Vec3(3.0, 64.0, 3.0));
                                            field(Entity.class, "blockPosition").set(ufMob, new BlockPos(3, 64, 3));
                                            field(Entity.class, "dimensions").set(ufMob, EntityDimensions.scalable(0.6f, 2.9f));
                                            ufMob.customName = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                            var ufStand = entity(TestStand.class, 3.0, 67.2);
                                            ufStand.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                            level.entities = List.of(ufMob, ufStand);
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                            field(ZealotFarmController.class, "lastPosition").set(ufCtrl, new Vec3(0.5, 64.0, 0.5));
                                            player.setYRot(0.0f);
                                            player.setXRot(0.0f);
                                            ZealotFarmController.onRenderFrame(client, 0.25f);
                                            field(ZealotFarmController.class, "lastRenderFrameNs").setLong(ufCtrl, System.nanoTime() - 8_000_000L);
                                            ZealotFarmController.onRenderFrame(client, 0.50f);
                                            UUID ufSess = UUID.randomUUID();
                                            var ufTracker = new FightTracker(ufSess, PLAYER, 4);
                                            var ufSampler = new ClientSampler();
                                            var ufObs = ufTracker.acceptLive(ufSampler.sample(level, player, ufSess, 1, null), true);
                                            ZealotFarmController.tick(client, ufObs);
                                            for (int rf = 0; rf < 5; rf++) {
                                                field(ZealotFarmController.class, "lastRenderFrameNs").setLong(ufCtrl, System.nanoTime() - 16_000_000L);
                                                ZealotFarmController.onRenderFrame(client, 0.25f + rf * 0.15f);
                                            }
                                            require(ufMob.getUUID().equals(field(ZealotFarmController.class, "farmTarget").get(ufCtrl))
                                                            && Math.abs(player.getYRot()) > 1.0f,
                                                    "V20-D Unfocused client with pauseOnLostFocus=false continues targeting & rotating: yaw="
                                                            + player.getYRot());
                                            options.pauseOnLostFocus = true;
                                            ZealotFarmController.tick(client, ufObs);
                                            require(!field(ZealotFarmController.class, "renderAimActive").getBoolean(ufCtrl),
                                                    "V20-D Unfocused client with pauseOnLostFocus=true suspends safely");
                                        } finally {
                                            options.pauseOnLostFocus = prevPauseLostFocus;
                                            field(Window.class, "focused").setBoolean(client.getWindow(), true);
                                            ZealotFarmController.stop(client);
                                        }

                                        // V20-E: Nukekubi head settlement ignores flying launch, rejects foreign heads persistently, emits at +1.70
                                        var headSampler = new ClientSampler();
                                        UUID hSess = UUID.randomUUID();
                                        var hTracker = new FightTracker(hSess, PLAYER, 4);
                                        var hBoss = entity(TestBoss.class, 0.0, 64.0);
                                        field(Entity.class, "position").set(hBoss, new Vec3(0.0, 64.0, 0.0));
                                        var hOwner = entity(TestStand.class, 0.0, 67.0);
                                        hOwner.label = Component.literal("Spawned by: " + PLAYER);
                                        var hName = entity(TestStand.class, 0.0, 67.4);
                                        hName.label = Component.literal("☠ Voidgloom Seraph IV 55M❤");
                                        String headJson = "{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/eb07594e2df273921a77c101d0bfdfa1115abed5b9b2029eb496ceba9bdbb4b3\"}}}";
                                        String headB64 = java.util.Base64.getEncoder().encodeToString(headJson.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                                        var headProps = new com.mojang.authlib.properties.PropertyMap(
                                                com.google.common.collect.ImmutableMultimap.of("textures",
                                                        new com.mojang.authlib.properties.Property("textures", headB64)));
                                        var headProfile = net.minecraft.world.item.component.ResolvableProfile.createResolved(
                                                new GameProfile(UUID.randomUUID(), "Nukekubi", headProps));
                                        ItemStack nukekubiHelmet = new ItemStack(Items.PLAYER_HEAD);
                                        nukekubiHelmet.set(net.minecraft.core.component.DataComponents.PROFILE, headProfile);
                                        var flyingHeadStand = entity(TestStand.class, 0.0, 65.0);
                                        flyingHeadStand.helmet = nukekubiHelmet;
                                        flyingHeadStand.invisible = true;
                                        var foreignHeadBoss = entity(TestBoss.class, 12.0, 64.0);
                                        field(Entity.class, "position").set(foreignHeadBoss, new Vec3(12.0, 64.0, 0.0));
                                        var fHeadOwner = entity(TestStand.class, 12.0, 67.0);
                                        fHeadOwner.label = Component.literal("Spawned by: OtherPlayer");
                                        var fHeadName = entity(TestStand.class, 12.0, 67.4);
                                        fHeadName.label = Component.literal("☠ Voidgloom Seraph IV 45M❤");
                                        var foreignHeadStand = entity(TestStand.class, 11.5, 65.0);
                                        foreignHeadStand.helmet = nukekubiHelmet;
                                        foreignHeadStand.invisible = true;
                                        level.entities = List.of(hBoss, hOwner, hName, foreignHeadBoss, fHeadOwner, fHeadName, foreignHeadStand);
                                        hTracker.accept(headSampler.sample(level, player, hSess, 1, null));
                                        var hLocked = hTracker.accept(headSampler.sample(level, player, hSess, 2, null));
                                        level.entities = List.of(hBoss, hOwner, hName, flyingHeadStand, foreignHeadBoss, fHeadOwner, fHeadName, foreignHeadStand);
                                        for (int t = 3; t <= 7; t++) {
                                            field(Entity.class, "position").set(flyingHeadStand, new Vec3(0.0, 65.0, (t - 2) * 0.8));
                                            var flyingFrame = headSampler.sample(level, player, hSess, t, hLocked.boss());
                                            require(flyingFrame.signals().stream().noneMatch(s -> s.kind() == SignalKind.HEAD_PRESENT),
                                                    "V20-E Moving launching Nukekubi head never emits HEAD_PRESENT on tick=" + t);
                                        }
                                        // Move foreign Seraph far away & settle own head for 6 ticks
                                        field(Entity.class, "position").set(foreignHeadBoss, new Vec3(40.0, 64.0, 40.0));
                                        field(Entity.class, "position").set(foreignHeadStand, new Vec3(4.0, 65.0, 0.0));
                                        local.voidgloom.core.Frame.Position emittedHeadPos = null;
                                        boolean emittedForeignAfterMove = false;
                                        for (int t = 8; t <= 14; t++) {
                                            var settledFrame = headSampler.sample(level, player, hSess, t, hLocked.boss());
                                            for (var sig : settledFrame.signals()) {
                                                if (sig.kind() == SignalKind.HEAD_PRESENT) {
                                                    if (foreignHeadStand.getUUID().equals(sig.subject())) emittedForeignAfterMove = true;
                                                    if (flyingHeadStand.getUUID().equals(sig.subject())) emittedHeadPos = sig.position();
                                                }
                                            }
                                        }
                                        require(emittedHeadPos != null && !emittedForeignAfterMove
                                                        && Math.abs(emittedHeadPos.y() - 66.70) < 0.05,
                                                "V20-E Stationary Nukekubi head emits at +1.70 eye center while foreign head stays excluded: pos="
                                                        + emittedHeadPos);

                                        // V20-F: Terrain fixes (beacon walk clear, 4-block Sepulture drop calm, 4-block headroom ok) & Shift hysteresis
                                        require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V20-F");
                                        Object terCtrl = field(ZealotFarmController.class, "run").get(null);
                                        Object terAdapterObj = v8AdapterCtor.newInstance(terCtrl, client);
                                        var terGlyphActions = (local.voidgloom.combat.YangGlyphNavigator.Actions) terAdapterObj;
                                        Map<BlockPos, BlockState> v20TerBlocks = new HashMap<>();
                                        for (int tx = -6; tx <= 6; tx++) {
                                            for (int tz = -6; tz <= 6; tz++) {
                                                if (tz <= 1) v20TerBlocks.put(new BlockPos(tx, 63, tz), Blocks.STONE.defaultBlockState());
                                                else v20TerBlocks.put(new BlockPos(tx, 59, tz), Blocks.STONE.defaultBlockState()); // 4-block Sepulture drop
                                            }
                                        }
                                        v20TerBlocks.put(new BlockPos(0, 64, 5), Blocks.BEACON.defaultBlockState());
                                        v20TerBlocks.put(new BlockPos(0, 68, 0), Blocks.STONE.defaultBlockState()); // 4-block archway ceiling
                                        level.blocks = v20TerBlocks;
                                        level.flatTerrain = false;
                                        field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                        var headroomMethod = ZealotFarmController.class.getDeclaredMethod("hasClearJumpHeadroom", Vec3.class);
                                        headroomMethod.setAccessible(true);
                                        boolean h4Ok = (boolean) headroomMethod.invoke(terCtrl, new Vec3(0.5, 64.0, 0.5));
                                        var inlandMethod = ZealotFarmController.class.getDeclaredMethod("computeInlandVector", Vec3.class, double.class);
                                        inlandMethod.setAccessible(true);
                                        Vec3 shelfInland = (Vec3) inlandMethod.invoke(terCtrl, new Vec3(0.5, 64.0, 1.5), 2.5);
                                        v20TerBlocks.put(new BlockPos(0, 64, 1), Blocks.BEACON.defaultBlockState());
                                        level.blocks.clear();
                                        for (int tx = -6; tx <= 6; tx++) {
                                            for (int tz = -2; tz <= 6; tz++) {
                                                v20TerBlocks.put(new BlockPos(tx, 63, tz), Blocks.STONE.defaultBlockState());
                                            }
                                        }
                                        v20TerBlocks.put(new BlockPos(0, 64, 5), Blocks.BEACON.defaultBlockState());
                                        boolean beaconWalkClear = terGlyphActions.glyphDirectWalkClear(new local.voidgloom.core.Frame.Position(0.5, 64.5, 5.5));
                                        var shiftMethod = ZealotFarmController.class.getDeclaredMethod("computeBossFdSneak",
                                                ModConfig.class, boolean.class, Entity.class,
                                                Class.forName("local.voidgloom.engine.ZealotFarmController$Adapter"));
                                        shiftMethod.setAccessible(true);
                                        field(ZealotFarmController.class, "fdSneaking").setBoolean(terCtrl, true);
                                        field(ZealotFarmController.class, "lastShiftChangeTick").setLong(terCtrl, 100L);
                                        field(ZealotFarmController.class, "tick").setLong(terCtrl, 102L);
                                        boolean heldWithinHyst = (boolean) shiftMethod.invoke(terCtrl, cfg, false, null, terAdapterObj);
                                        require(h4Ok && shelfInland.lengthSqr() < 1e-6 && beaconWalkClear && heldWithinHyst,
                                                "V20-F 4-block ceiling, 4-block drop, destination BEACON walk clear, and Shift hysteresis all pass: h4="
                                                        + h4Ok + ", inland=" + shelfInland + ", beacon=" + beaconWalkClear + ", shift=" + heldWithinHyst);
                                        ZealotFarmController.stop(client);

                                        // V20-G: Foreign Yang Glyph closer to another Seraph is rejected by ClientSampler
                                        var glyphIsoSampler = new ClientSampler();
                                        UUID giSess = UUID.randomUUID();
                                        var giTracker = new FightTracker(giSess, PLAYER, 4);
                                        var giOwn = entity(TestBoss.class, 0.0, 64.0);
                                        field(Entity.class, "position").set(giOwn, new Vec3(0.0, 64.0, 0.0));
                                        var giOwnOwner = entity(TestStand.class, 0.0, 67.0);
                                        giOwnOwner.label = Component.literal("Spawned by: " + PLAYER);
                                        var giOwnName = entity(TestStand.class, 0.0, 67.4);
                                        giOwnName.label = Component.literal("☠ Voidgloom Seraph IV 120M❤");
                                        var giForeign = entity(TestBoss.class, 0.0, 64.0);
                                        field(Entity.class, "position").set(giForeign, new Vec3(0.0, 64.0, 21.0));
                                        var giForeignOwner = entity(TestStand.class, 0.0, 67.0);
                                        giForeignOwner.label = Component.literal("Spawned by: OtherPlayer");
                                        var giForeignName = entity(TestStand.class, 0.0, 67.4);
                                        giForeignName.label = Component.literal("☠ Voidgloom Seraph IV 120M❤");
                                        level.entities = List.of(giOwn, giOwnOwner, giOwnName, giForeign, giForeignOwner, giForeignName);
                                        level.blocks = new HashMap<>();
                                        level.flatTerrain = true;
                                        giTracker.accept(glyphIsoSampler.sample(level, player, giSess, 1, null));
                                        var giLocked = giTracker.accept(glyphIsoSampler.sample(level, player, giSess, 2, null));
                                        level.blocks.put(new BlockPos(0, 64, 12), Blocks.BEACON.defaultBlockState()); // 12m from own, 9m from foreign
                                        var giFrame3 = glyphIsoSampler.sample(level, player, giSess, 3, giLocked.boss());
                                        var giFrame4 = glyphIsoSampler.sample(level, player, giSess, 4, giLocked.boss());
                                        require(giFrame3.signals().stream().noneMatch(s -> s.kind() == SignalKind.GLYPH_LANDED)
                                                        && giFrame4.signals().stream().noneMatch(s -> s.kind() == SignalKind.GLYPH_LANDED),
                                                "V20-G Beacon closer to foreign Seraph (9m vs 12m) never triggers GLYPH_LANDED on own boss");
                                    } finally {
                                        cfg.hitshieldStrategy = prevPreStrategy;
                                        player.inventory.setItem(2, ItemStack.EMPTY);
                                        player.inventory.setItem(7, ItemStack.EMPTY);
                                        ZealotFarmController.stop(client);
                                    }

                                    // V21-A: Non-finite (NaN / Infinity) entity positions never crash ClientSampler or ZealotFarmController
                                    var nanStand = entity(TestStand.class, Double.NaN, 64.0);
                                    field(Entity.class, "position").set(nanStand, new Vec3(Double.NaN, 64.0, 0.0));
                                    nanStand.label = Component.literal("§eNaN Stand");
                                    var infBoss = entity(TestBoss.class, Double.POSITIVE_INFINITY, 64.0);
                                    field(Entity.class, "position").set(infBoss, new Vec3(Double.POSITIVE_INFINITY, 64.0, 0.0));
                                    var nanGuardian = fixture(TestGuardian.class);
                                    field(Entity.class, "position").set(nanGuardian, new Vec3(0.0, Double.NaN, Double.NEGATIVE_INFINITY));
                                    level.entities = List.of(nanStand, infBoss, nanGuardian);
                                    var v21Sampler = new ClientSampler();
                                    UUID v21Sess = UUID.randomUUID();
                                    var v21Frame = v21Sampler.sample(level, player, v21Sess, 1L, null);
                                    require(v21Frame.bodies().isEmpty() && v21Frame.labels().isEmpty(),
                                            "V21-A ClientSampler safely ignores NaN/Infinity entity positions");
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V21-A");
                                    ZealotFarmController.tick(client, new FightTracker(v21Sess, PLAYER, 4).acceptLive(v21Frame, true));
                                    ZealotFarmController.stop(client);

                                    // V21-B: Pre-Action faces the killed close mob's spawn location and clears target (never turns toward distant mob B)
                                    boolean prevV21Back = cfg.meleeBackpedal;
                                    boolean prevV21Aote = cfg.useAote;
                                    var prevV21Strategy = cfg.hitshieldStrategy;
                                    try {
                                        cfg.farmZealots = true;
                                        cfg.meleeBackpedal = false;
                                        cfg.useAote = false;
                                        cfg.hitshieldStrategy = ModConfig.HitshieldStrategy.AUTO;
                                        field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                        field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                        player.setYRot(0.0f);
                                        player.setXRot(0.0f);
                                        var v21MobA = entity(TestBoss.class, 0.5, 64.0);
                                        field(Entity.class, "position").set(v21MobA, new Vec3(0.5, 64.0, 3.2));
                                        field(Entity.class, "blockPosition").set(v21MobA, new BlockPos(0, 64, 3));
                                        field(Entity.class, "dimensions").set(v21MobA, EntityDimensions.scalable(0.6f, 2.9f));
                                        v21MobA.setBoundingBox(new AABB(0.2, 64.0, 2.9, 0.8, 66.9, 3.5));
                                        v21MobA.customName = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                        var v21StandA = entity(TestStand.class, 0.5, 67.2);
                                        field(Entity.class, "position").set(v21StandA, new Vec3(0.5, 67.2, 3.2));
                                        v21StandA.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                        var v21MobB = entity(TestBoss.class, 10.5, 64.0);
                                        field(Entity.class, "position").set(v21MobB, new Vec3(10.5, 64.0, 0.5));
                                        field(Entity.class, "blockPosition").set(v21MobB, new BlockPos(10, 64, 0));
                                        field(Entity.class, "dimensions").set(v21MobB, EntityDimensions.scalable(0.6f, 2.9f));
                                        v21MobB.setBoundingBox(new AABB(10.2, 64.0, 0.2, 10.8, 66.9, 0.8));
                                        v21MobB.customName = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                        var v21StandB = entity(TestStand.class, 10.5, 67.2);
                                        field(Entity.class, "position").set(v21StandB, new Vec3(10.5, 67.2, 0.5));
                                        v21StandB.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                        level.entities = List.of(v21MobA, v21StandA, v21MobB, v21StandB);
                                        require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V21-B");
                                        Object pre21Ctrl = field(ZealotFarmController.class, "run").get(null);
                                        QuestController pre21Quest = (QuestController) field(ZealotFarmController.class, "quest").get(pre21Ctrl);
                                        StochasticInputEngine pre21Inputs = (StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(pre21Ctrl);
                                        pre21Quest.onSidebar(QuestController.SidebarStatus.FARMING_VOIDGLOOM_IV, 1L);
                                        for (long t = 1; t <= 3; t++) {
                                            field(ZealotFarmController.class, "lastUseTick").setLong(pre21Ctrl, -1L);
                                            pre21Inputs.reset();
                                            var obsA = new FightTracker.Observation(
                                                    new FightTracker.View(Status.WAITING,
                                                            null, t, null, 0, FightTracker.Shield.UNKNOWN, 0, 0, false,
                                                            FightTracker.Radiation.UNKNOWN, 0, false, false, false, true, true, List.of(), List.of()),
                                                    Map.of(v21MobA.getUUID(), FightTracker.FarmTarget.VOIDLING_FANATIC,
                                                            v21MobB.getUUID(), FightTracker.FarmTarget.VOIDLING_FANATIC), false);
                                            ZealotFarmController.tick(client, obsA);
                                        }
                                        // Intermediate tick after Mob A dies: Mob B is 10m away (+X, yaw -90); Pre-Action must NOT adopt Mob B's coords
                                        level.entities = List.of(v21MobB, v21StandB);
                                        player.setYRot(-90.0f);
                                        var obsMobBOnly = new FightTracker.Observation(
                                                new FightTracker.View(Status.WAITING, null, 4L, null, 0,
                                                        FightTracker.Shield.UNKNOWN, 0, 0, false,
                                                        FightTracker.Radiation.UNKNOWN, 0, false, false, false, true, true, List.of(), List.of()),
                                                Map.of(v21MobB.getUUID(), FightTracker.FarmTarget.VOIDLING_FANATIC), false);
                                        ZealotFarmController.tick(client, obsMobBOnly);
                                        pre21Quest.onSidebar(QuestController.SidebarStatus.BOSS_READY, 5L);
                                        for (long t = 5; t <= 22; t++) {
                                            if (t == 6) {
                                                pre21Quest.onSidebar(QuestController.SidebarStatus.UNKNOWN, t);
                                            }
                                            field(ZealotFarmController.class, "lastUseTick").setLong(pre21Ctrl, -1L);
                                            pre21Inputs.reset();
                                            var obsPre = new FightTracker.Observation(
                                                    new FightTracker.View(Status.WAITING, null, t, null, 0,
                                                            FightTracker.Shield.UNKNOWN, 0, 0, false,
                                                            FightTracker.Radiation.UNKNOWN, 0, false, false, false, true, true, List.of(), List.of()),
                                                    Map.of(v21MobB.getUUID(), FightTracker.FarmTarget.VOIDLING_FANATIC), false);
                                            ZealotFarmController.tick(client, obsPre);
                                            require(field(ZealotFarmController.class, "target").get(pre21Ctrl) == null
                                                            && field(ZealotFarmController.class, "farmTarget").get(pre21Ctrl) == null,
                                                    "V21-B Pre-Action clears stale target & farmTarget on tick=" + t);
                                            require(field(ZealotFarmController.class, "spawnPreActionStartTick").getLong(pre21Ctrl) >= 0,
                                                    "V21-B Pre-Action stays latched across transient UNKNOWN sidebar tick=" + t);
                                            require(!options.keyUp.isDown() && !options.keySprint.isDown(),
                                                    "V21-B Pre-Action never chases distant Mob B on tick=" + t);
                                        }
                                        require(Math.abs(HumanAimEngine.wrap(player.getYRot())) < 15.0f,
                                                "V21-B Pre-Action rotates camera back toward killed Mob A (+Z, ~0 deg) instead of distant Mob B: yaw="
                                                        + player.getYRot());
                                    } finally {
                                        cfg.meleeBackpedal = prevV21Back;
                                        cfg.useAote = prevV21Aote;
                                        cfg.hitshieldStrategy = prevV21Strategy;
                                        ZealotFarmController.stop(client);
                                    }

                                    // V22-A: Nearby un-owned / foreign Seraph stand never triggers spawn Pre-Action while farming
                                    var v22UnownedSeraph = entity(TestBoss.class, 6.0, 64.0);
                                    field(Entity.class, "position").set(v22UnownedSeraph, new Vec3(6.0, 64.0, 0.0));
                                    field(Entity.class, "blockPosition").set(v22UnownedSeraph, new BlockPos(6, 64, 0));
                                    field(Entity.class, "dimensions").set(v22UnownedSeraph, EntityDimensions.scalable(0.6f, 2.9f));
                                    var v22UnownedName = entity(TestStand.class, 6.0, 67.2);
                                    field(Entity.class, "position").set(v22UnownedName, new Vec3(6.0, 67.2, 0.0));
                                    v22UnownedName.label = Component.literal("☠ Voidgloom Seraph IV 60 Hits");
                                    level.entities = List.of(v22UnownedSeraph, v22UnownedName);
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V22-A");
                                    Object v22Ctrl = field(ZealotFarmController.class, "run").get(null);
                                    QuestController v22Quest = (QuestController) field(ZealotFarmController.class, "quest").get(v22Ctrl);
                                    v22Quest.onSidebar(QuestController.SidebarStatus.FARMING_VOIDGLOOM_IV, 1L);
                                    ZealotFarmController.tick(client, new FightTracker.Observation(
                                            new FightTracker.View(Status.WAITING, null, 1L, null, 0,
                                                    FightTracker.Shield.UNKNOWN, 0, 0, false,
                                                    FightTracker.Radiation.UNKNOWN, 0, false, false, false, false, false, List.of(), List.of()),
                                            Map.of(), false));
                                    require(field(ZealotFarmController.class, "spawnPreActionStartTick").getLong(v22Ctrl) < 0,
                                            "V22-A Un-owned nearby Voidgloom Seraph never triggers spawn Pre-Action");
                                    ZealotFarmController.stop(client);

                                    // V22-B: Own boss throwing a Yang Glyph closer to a foreign boss still emits GLYPH_LANDED
                                    var v22GlyphSampler = new ClientSampler();
                                    UUID v22GSess = UUID.randomUUID();
                                    var v22GTracker = new FightTracker(v22GSess, PLAYER, 4);
                                    var v22Own = entity(TestBoss.class, 0.0, 64.0);
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.0, 64.0, 0.0));
                                    var v22OwnOwner = entity(TestStand.class, 0.0, 67.0);
                                    v22OwnOwner.label = Component.literal("Spawned by: " + PLAYER);
                                    var v22OwnName = entity(TestStand.class, 0.0, 67.4);
                                    v22OwnName.label = Component.literal("☠ Voidgloom Seraph IV 110M❤");
                                    var v22Foreign = entity(TestBoss.class, 0.0, 64.0);
                                    field(Entity.class, "position").set(v22Foreign, new Vec3(0.0, 64.0, 12.0));
                                    var v22ForeignOwner = entity(TestStand.class, 0.0, 67.0);
                                    field(Entity.class, "position").set(v22ForeignOwner, new Vec3(0.0, 67.0, 12.0));
                                    v22ForeignOwner.label = Component.literal("Spawned by: OtherPlayer");
                                    var v22ForeignName = entity(TestStand.class, 0.0, 67.4);
                                    field(Entity.class, "position").set(v22ForeignName, new Vec3(0.0, 67.4, 12.0));
                                    v22ForeignName.label = Component.literal("☠ Voidgloom Seraph IV 120M❤");
                                    level.entities = List.of(v22Own, v22OwnOwner, v22OwnName, v22Foreign, v22ForeignOwner, v22ForeignName);
                                    level.blocks = new HashMap<>();
                                    level.flatTerrain = true;
                                    v22GTracker.accept(v22GlyphSampler.sample(level, player, v22GSess, 1, null));
                                    var v22Locked = v22GTracker.accept(v22GlyphSampler.sample(level, player, v22GSess, 2, null));
                                    // Own boss holds beacon on tick 3, releases on tick 4, and beacon lands at z=8 (8m from own, 4m from foreign)
                                    v22Own.held = Blocks.BEACON.defaultBlockState();
                                    v22GlyphSampler.sample(level, player, v22GSess, 3, v22Locked.boss());
                                    v22Own.held = null;
                                    level.blocks.put(new BlockPos(0, 64, 8), Blocks.BEACON.defaultBlockState());
                                    var v22LandFrame = v22GlyphSampler.sample(level, player, v22GSess, 4, v22Locked.boss());
                                    require(v22LandFrame.signals().stream().anyMatch(s -> s.kind() == SignalKind.GLYPH_LANDED),
                                            "V22-B Own thrown Yang Glyph landing closer to a foreign Seraph still emits GLYPH_LANDED");

                                    // V22-C: GLYPH_EVASION Shift-prime is preserved across Adapter.move even when elevatedAboveTarget & inLaserPhase
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V22-C");
                                    Object v22GlyphCtrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v22GlyphCombat = field(ZealotFarmController.class, "combat").get(v22GlyphCtrl);
                                    Object v22GlyphAdapter = v8AdapterCtor.newInstance(v22GlyphCtrl, client);
                                    var v22GlyphActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v22GlyphAdapter;
                                    field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                            .set(v22GlyphCombat, local.voidgloom.combat.VoidgloomStateMachine.State.GLYPH_EVASION);
                                    field(ZealotFarmController.class, "target").set(v22GlyphCtrl, v22Own);
                                    field(ZealotFarmController.class, "farmTarget").set(v22GlyphCtrl, null);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 65.0, 0.5));
                                    field(Entity.class, "onGround").setBoolean(player, true);
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 3.0));
                                    options.keyShift.setDown(false);
                                    field(ZealotFarmController.class, "tick").setLong(v22GlyphCtrl, 100L);
                                    field(ZealotFarmController.class, "lastUseTick").setLong(v22GlyphCtrl, -1L);
                                    boolean v22TpPrime = v22GlyphActions.use(SurvivalController.Item.TELEPORT);
                                    v22GlyphActions.move(false, false, false, true); // elevatedAboveTarget + laser jump on tick 100
                                    require(!v22TpPrime && options.keyShift.isDown(),
                                            "V22-C GLYPH_EVASION Shift-prime stays held across Adapter.move despite elevation and laser jump");
                                    field(ZealotFarmController.class, "tick").setLong(v22GlyphCtrl, 101L);
                                    field(ZealotFarmController.class, "lastUseTick").setLong(v22GlyphCtrl, -1L);
                                    boolean v22TpFire = v22GlyphActions.use(SurvivalController.Item.TELEPORT);
                                    require(v22TpFire && options.keyShift.isDown(),
                                            "V22-C GLYPH_EVASION fires Etherwarp cleanly on tick 2 after Shift-prime");
                                    ZealotFarmController.stop(client);

                                    // V23-A: 90-deg corner trap in Terminator Hit Phase & Melee commits smoothly to ONE open escape direction
                                    Map<BlockPos, BlockState> v23CornerBlocks = new HashMap<>();
                                    for (int wx = -4; wx <= 6; wx++) {
                                        for (int wz = -4; wz <= 6; wz++) {
                                            v23CornerBlocks.put(new BlockPos(wx, 63, wz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    for (int wy = 64; wy <= 66; wy++) {
                                        for (int wx = -1; wx <= 2; wx++) {
                                            v23CornerBlocks.put(new BlockPos(wx, wy, -1), Blocks.STONE.defaultBlockState()); // Wall behind (-Z)
                                        }
                                        for (int wz = -1; wz <= 3; wz++) {
                                            v23CornerBlocks.put(new BlockPos(-1, wy, wz), Blocks.STONE.defaultBlockState()); // Wall on left/right side (-X)
                                        }
                                    }
                                    level.blocks = v23CornerBlocks;
                                    level.flatTerrain = false;
                                    level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    field(Entity.class, "onGround").setBoolean(player, true);
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 4.0));
                                    field(Entity.class, "blockPosition").set(v22Own, new BlockPos(0, 64, 4));
                                    player.setYRot(0.0f);
                                    cfg.hitshieldStrategy = ModConfig.HitshieldStrategy.TERMINATOR_ONLY;
                                    cfg.terminatorSafeDistance = 5.8;
                                    cfg.usePowerOrb = false;
                                    cfg.orbitInCombat = true;
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V23-A");
                                    Object v23Ctrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v23Combat = field(ZealotFarmController.class, "combat").get(v23Ctrl);
                                    StochasticInputEngine v23Inputs = (StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(v23Ctrl);
                                    Object v23Adapter = v8AdapterCtor.newInstance(v23Ctrl, client);
                                    var v23Actions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v23Adapter;
                                    field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                            .set(v23Combat, local.voidgloom.combat.VoidgloomStateMachine.State.HITSHIELD_BURST);
                                    field(ZealotFarmController.class, "target").set(v23Ctrl, v22Own);
                                    field(ZealotFarmController.class, "farmTarget").set(v23Ctrl, null);
                                    boolean v23SawLeft = false;
                                    boolean v23SawRight = false;
                                    boolean v23ShiftDropped = false;
                                    for (int t = 1; t <= 12; t++) {
                                        field(ZealotFarmController.class, "tick").setLong(v23Ctrl, t);
                                        field(ZealotFarmController.class, "nowMs").setLong(v23Ctrl, 70_000L + t * 50L);
                                        v23Inputs.reset();
                                        v23Actions.move(false, true, false, false);
                                        if (options.keyLeft.isDown()) v23SawLeft = true;
                                        if (options.keyRight.isDown()) v23SawRight = true;
                                        if (!options.keyShift.isDown()) v23ShiftDropped = true;
                                    }
                                    require((v23SawLeft ^ v23SawRight) && v23ShiftDropped,
                                            "V23-A Corner-trapped Terminator commits to ONE open escape direction (+X) with Shift released: left="
                                                    + v23SawLeft + ", right=" + v23SawRight + ", shiftDropped=" + v23ShiftDropped);
                                    ZealotFarmController.stop(client);

                                    // V23-B: Overhang touching player hitbox corner in STAND_AND_JUMP Laser Phase triggers lateral escape
                                    Map<BlockPos, BlockState> v23HeadBlocks = new HashMap<>();
                                    for (int wx = -4; wx <= 4; wx++) {
                                        for (int wz = -4; wz <= 4; wz++) {
                                            v23HeadBlocks.put(new BlockPos(wx, 63, wz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    // Put overhang block at x=-1, y=66 (center column x=0 is open air, but player at x=0.25 reaches x=-0.06 into x=-1)
                                    for (int wz = -2; wz <= 4; wz++) {
                                        v23HeadBlocks.put(new BlockPos(-1, 66, wz), Blocks.STONE.defaultBlockState());
                                        v23HeadBlocks.put(new BlockPos(-2, 66, wz), Blocks.STONE.defaultBlockState());
                                    }
                                    level.blocks = v23HeadBlocks;
                                    level.flatTerrain = false;
                                    field(Entity.class, "position").set(player, new Vec3(0.25, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 5.0));
                                    player.setYRot(0.0f);
                                    cfg.radiationDodgeMode = ModConfig.RadiationDodgeMode.STAND_AND_JUMP;
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V23-B");
                                    Object v23HCtrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v23HCombat = field(ZealotFarmController.class, "combat").get(v23HCtrl);
                                    StochasticInputEngine v23HInputs = (StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(v23HCtrl);
                                    Object v23HAdapter = v8AdapterCtor.newInstance(v23HCtrl, client);
                                    var v23HActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v23HAdapter;
                                    var v23HeadroomFn = ZealotFarmController.class.getDeclaredMethod("hasClearJumpHeadroom", Vec3.class);
                                    v23HeadroomFn.setAccessible(true);
                                    boolean cornerOverhangBlocked = !(boolean) v23HeadroomFn.invoke(v23HCtrl, new Vec3(0.25, 64.0, 0.5));
                                    field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                            .set(v23HCombat, local.voidgloom.combat.VoidgloomStateMachine.State.RADIATION_DEFENSE);
                                    field(ZealotFarmController.class, "target").set(v23HCtrl, v22Own);
                                    field(ZealotFarmController.class, "farmTarget").set(v23HCtrl, null);
                                    field(ZealotFarmController.class, "tick").setLong(v23HCtrl, 20L);
                                    field(ZealotFarmController.class, "nowMs").setLong(v23HCtrl, 80_000L);
                                    v23HInputs.reset();
                                    v23HActions.move(false, false, false, true);
                                    // For yaw=0 (+Z), open sky is toward +X (-1 = Left key)
                                    boolean movedOutFromOverhang = options.keyLeft.isDown() && !options.keyRight.isDown();
                                    require(cornerOverhangBlocked && movedOutFromOverhang,
                                            "V23-B Hitbox-corner overhang detected and STAND_AND_JUMP steps out to open sky: blocked="
                                                    + cornerOverhangBlocked + ", left=" + options.keyLeft.isDown()
                                                    + ", right=" + options.keyRight.isDown());
                                    ZealotFarmController.stop(client);

                                    // V23-C: Yang Glyph in Laser Phase holds + jumps until beam sweeps clear, then Etherwarps accurately
                                    level.blocks = new HashMap<>();
                                    level.flatTerrain = true;
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 5.0));
                                    field(ZealotFarmController.class, "liveLaserBeams").set(null, List.of(
                                            new local.voidgloom.combat.LaserDodgeCalculator.BeamSegment(
                                                    UUID.randomUUID(),
                                                    new local.voidgloom.core.Frame.Position(0.5, 65.0, 5.0),
                                                    new local.voidgloom.core.Frame.Position(10.5, 65.0, 5.0))));
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V23-C");
                                    Object v23GCtrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v23GCombat = field(ZealotFarmController.class, "combat").get(v23GCtrl);
                                    Object v23GAdapter = v8AdapterCtor.newInstance(v23GCtrl, client);
                                    var v23GActions = (local.voidgloom.combat.YangGlyphNavigator.Actions) v23GAdapter;
                                    field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                            .set(v23GCombat, local.voidgloom.combat.VoidgloomStateMachine.State.GLYPH_EVASION);
                                    field(ZealotFarmController.class, "target").set(v23GCtrl, v22Own);
                                    field(ZealotFarmController.class, "farmTarget").set(v23GCtrl, null);
                                    field(ZealotFarmController.class, "activeGlyphTicksRemaining").setLong(v23GCtrl, 60L);
                                    var v23Nav = new local.voidgloom.combat.YangGlyphNavigator();
                                    var v23Glyph = new local.voidgloom.core.FightTracker.Glyph(
                                            UUID.randomUUID(), FightTracker.GlyphStage.LANDED,
                                            new local.voidgloom.core.Frame.Position(8, 64, 5), 160L);
                                    player.setYRot(-60.0f);
                                    options.keyShift.setDown(false);
                                    options.keyUp.setDown(false);
                                    field(ZealotFarmController.class, "tick").setLong(v23GCtrl, 100L);
                                    field(ZealotFarmController.class, "nowMs").setLong(v23GCtrl, 90_000L);
                                    v8GameMode.uses = 0;
                                    v23Nav.update(v23Glyph, new local.voidgloom.core.Frame.Position(0.5, 64.0, 0.5),
                                            100L, true, false, true, v23GActions);
                                    require(!options.keyUp.isDown() && options.keyJump.isDown() && v8GameMode.uses == 0,
                                            "V23-C Yang Glyph holds position & laser-jumps instead of walking through beam while beam blocks warp");
                                    // Spoke sweeps clear -> tick 101 primes Shift (no crouch-jump), tick 102 aligns tightly & Etherwarps
                                    field(ZealotFarmController.class, "liveLaserBeams").set(null, List.of());
                                    player.setYRot(-61.0f); // aimed directly at beacon (8.5, 64.5, 5.5) from (0.5, 64, 0.5)
                                    player.setXRot(3.0f);
                                    field(ZealotFarmController.class, "tick").setLong(v23GCtrl, 101L);
                                    field(ZealotFarmController.class, "lastUseTick").setLong(v23GCtrl, -1L);
                                    v23Nav.update(v23Glyph, new local.voidgloom.core.Frame.Position(0.5, 64.0, 0.5),
                                            101L, true, false, false, v23GActions);
                                    require(options.keyShift.isDown() && v8GameMode.uses == 0,
                                            "V23-C Primes Shift cleanly once laser sweeps clear of beacon");
                                    player.setYRot(-58.0f);
                                    player.setXRot(3.0f);
                                    field(ZealotFarmController.class, "tick").setLong(v23GCtrl, 102L);
                                    field(ZealotFarmController.class, "lastUseTick").setLong(v23GCtrl, -1L);
                                    v23Nav.update(v23Glyph, new local.voidgloom.core.Frame.Position(0.5, 64.0, 0.5),
                                            102L, true, false, false, v23GActions);
                                    require(v8GameMode.uses == 1 && v8GameMode.useSlot == 6,
                                            "V23-C Fires Etherwarp cleanly onto Yang Glyph once aligned after laser clears");
                                    ZealotFarmController.stop(client);

                                    // V29: Real Blocks.BEACON Etherwarp ray-hit accuracy + combined Safe(2.5t)/Fast(<24t) gate
                                    Map<BlockPos, BlockState> v29Blocks = new HashMap<>();
                                    for (int vx = -2; vx <= 16; vx++) {
                                        for (int vz = -2; vz <= 2; vz++) {
                                            v29Blocks.put(new BlockPos(vx, 63, vz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    v29Blocks.put(new BlockPos(12, 64, 0), Blocks.BEACON.defaultBlockState());
                                    level.blocks = v29Blocks;
                                    level.flatTerrain = false;
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V29");
                                    Object v29Ctrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v29Combat = field(ZealotFarmController.class, "combat").get(v29Ctrl);
                                    Object v29Adapter = v8AdapterCtor.newInstance(v29Ctrl, client);
                                    var v29GlyphActions = (local.voidgloom.combat.YangGlyphNavigator.Actions) v29Adapter;
                                    field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                            .set(v29Combat, local.voidgloom.combat.VoidgloomStateMachine.State.GLYPH_EVASION);
                                    field(ZealotFarmController.class, "target").set(v29Ctrl, v22Own);
                                    field(ZealotFarmController.class, "farmTarget").set(v29Ctrl, null);
                                    var v29Target = new local.voidgloom.core.Frame.Position(12.5, 64.38, 0.5);
                                    // High pitch (1.0f -> 3.24 deg off, sails over beacon top) MUST be rejected on loaded beacon
                                    player.setYRot(-90.0f);
                                    player.setXRot(1.0f);
                                    field(ZealotFarmController.class, "activeGlyphTicksRemaining").setLong(v29Ctrl, 60L);
                                    require(!v29GlyphActions.glyphWarpAimReady(v29Target, 3.24),
                                            "V29 Rejects Etherwarp when pitch sails over real Blocks.BEACON despite <=3.5 deg");
                                    // True ray onto beacon (4.24f) MUST pass immediately
                                    player.setXRot(4.24f);
                                    require(v29GlyphActions.glyphWarpAimReady(v29Target, 0.1),
                                            "V29 Accepts Etherwarp once ray from sneak eye hits real Blocks.BEACON");
                                    // Emergency <24t overrides laser hold for Fast survival warp
                                    field(ZealotFarmController.class, "liveLaserBeams").set(null, List.of(
                                            new local.voidgloom.combat.LaserDodgeCalculator.BeamSegment(
                                                    UUID.randomUUID(),
                                                    new local.voidgloom.core.Frame.Position(12.5, 65.0, -3.0),
                                                    new local.voidgloom.core.Frame.Position(12.5, 65.0, 3.0))));
                                    field(ZealotFarmController.class, "activeGlyphTicksRemaining").setLong(v29Ctrl, 20L);
                                    require(v29GlyphActions.canTeleportToGlyph(v29Target)
                                                    && !v29GlyphActions.shouldHoldForLaserSafeWarp(v29Target, 20L),
                                            "V29 Fast emergency override (<24t) allows immediate Etherwarp instead of freezing");
                                    field(ZealotFarmController.class, "liveLaserBeams").set(null, List.of());
                                    level.blocks = new HashMap<>();
                                    level.flatTerrain = true;
                                    player.setYRot(0.0f);
                                    player.setXRot(0.0f);
                                    ZealotFarmController.stop(client);

                                    // V23-D: Soulcry sync from farm -> Spawn Pre-Action and chat cooldown 1s rapid retry
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V23-D");
                                    Object v23SCtrl = field(ZealotFarmController.class, "run").get(null);
                                    var v23SCombat = (local.voidgloom.combat.VoidgloomStateMachine) field(ZealotFarmController.class, "combat").get(v23SCtrl);
                                    Object v23SAdapter = v8AdapterCtor.newInstance(v23SCtrl, client);
                                    var v23SActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v23SAdapter;
                                    // 1.Simulate recent Katana Soulcry at tick 50 during farming -> Pre-Action on tick 65 must NOT recast on cooldown
                                    field(ZealotFarmController.class, "tick").setLong(v23SCtrl, 65L);
                                    field(ZealotFarmController.class, "lastUseTick").setLong(v23SCtrl, -1L);
                                    field(ZealotFarmController.class, "lastSoulcryCastTick").setLong(v23SCtrl, 50L);
                                    field(ZealotFarmController.class, "lastEngagedFarmPos").set(v23SCtrl, new Vec3(0.5, 64.0, 6.5));
                                    field(ZealotFarmController.class, "spawnPreActionStartTick").setLong(v23SCtrl, 60L);
                                    QuestController v23Quest = (QuestController) field(ZealotFarmController.class, "quest").get(v23SCtrl);
                                    v23Quest.onSidebar(QuestController.SidebarStatus.BOSS_READY, 60L);
                                    cfg.useSoulcry = true;
                                    cfg.hitshieldStrategy = ModConfig.HitshieldStrategy.MELEE_ONLY;
                                    v8GameMode.uses = 0;
                                    v8GameMode.useSlot = -1;
                                    var v23PreObs = new FightTracker.Observation(
                                            new FightTracker.View(Status.WAITING, null, 65L, null, 0,
                                                    FightTracker.Shield.UNKNOWN, 0, 0, false,
                                                    FightTracker.Radiation.UNKNOWN, 0, false, false, false, true, true, List.of(), List.of()),
                                            Map.of(), true);
                                    ZealotFarmController.tick(client, v23PreObs);
                                    require(v8GameMode.uses == 0,
                                            "V23-D Spawn Pre-Action respects recent farm Soulcry cast and avoids cooldown spam: uses=" + v8GameMode.uses);
                                    // 2. Chat cooldown message "This ability is on cooldown for 1s." right after KATANA reschedules Soulcry within <=20 ticks
                                    field(ZealotFarmController.class, "tick").setLong(v23SCtrl, 100L);
                                    field(ZealotFarmController.class, "lastUseTick").setLong(v23SCtrl, -1L);
                                    v23SActions.use(SurvivalController.Item.KATANA);
                                    ZealotFarmController.onChatMessage("This ability is on cooldown for 1s.");
                                    long nextScAfterChat = field(local.voidgloom.combat.VoidgloomStateMachine.class, "nextSoulcry")
                                            .getLong(v23SCombat);
                                    require(nextScAfterChat > 100L && nextScAfterChat <= 125L,
                                            "V23-D Chat cooldown message reschedules Soulcry rapidly instead of waiting 80 ticks: next="
                                                    + nextScAfterChat);
                                    ZealotFarmController.stop(client);

                                    // V23-E: Zero unprovoked A/D spam during DPS_ENGAGE & NUKEKUBI_GAZE even when orbitInCombat=true & fdSneaking=false
                                    cfg.orbitInCombat = true;
                                    level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 3.0));
                                    player.setYRot(0.0f);
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V23-E");
                                    Object v23ECtrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v23ECombat = field(ZealotFarmController.class, "combat").get(v23ECtrl);
                                    StochasticInputEngine v23EInputs = (StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(v23ECtrl);
                                    Object v23EAdapter = v8AdapterCtor.newInstance(v23ECtrl, client);
                                    var v23EActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v23EAdapter;
                                    field(ZealotFarmController.class, "target").set(v23ECtrl, v22Own);
                                    field(ZealotFarmController.class, "farmTarget").set(v23ECtrl, null);
                                    field(ZealotFarmController.class, "fdSneaking").setBoolean(v23ECtrl, false);
                                    int v23AmbientStrafe = 0;
                                    for (int t = 1; t <= 30; t++) {
                                        field(local.voidgloom.combat.VoidgloomStateMachine.class, "state").set(
                                                v23ECombat,
                                                t <= 15 ? local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE
                                                        : local.voidgloom.combat.VoidgloomStateMachine.State.NUKEKUBI_GAZE);
                                        field(ZealotFarmController.class, "tick").setLong(v23ECtrl, t);
                                        field(ZealotFarmController.class, "nowMs").setLong(v23ECtrl, 120_000L + t * 150L);
                                        v23EInputs.reset();
                                        v23EActions.move(false, false, true, false);
                                        if (options.keyLeft.isDown() || options.keyRight.isDown()) v23AmbientStrafe++;
                                    }
                                    require(v23AmbientStrafe == 0,
                                            "V23-E Unshifted open DPS_ENGAGE & NUKEKUBI_GAZE produce ZERO unprovoked A/D strafe: count="
                                                    + v23AmbientStrafe);
                                    ZealotFarmController.stop(client);

                                    // V24-A: Another player's Overflux nearby is NEVER adopted; own Overflux deploys and binds exclusively
                                    cfg.usePowerOrb = true;
                                    cfg.radiationDodgeMode = ModConfig.RadiationDodgeMode.STAND_AND_JUMP;
                                    var v24ForeignOrb = entity(TestStand.class, 2.5, 66.0);
                                    field(Entity.class, "position").set(v24ForeignOrb, new Vec3(2.5, 66.0, 0.5));
                                    v24ForeignOrb.label = Component.literal("§c§lOverflux §e55s");
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 3.0));
                                    level.entities = List.of(v22Own, v22OwnOwner, v22OwnName, v24ForeignOrb);
                                    player.inventory.setSelectedSlot(3);
                                    v8GameMode.useSlot = -1;
                                    v8GameMode.uses = 0;
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V24-A");
                                    Object v24Ctrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v24Adapter = v8AdapterCtor.newInstance(v24Ctrl, client);
                                    field(ZealotFarmController.class, "target").set(v24Ctrl, v22Own);
                                    field(ZealotFarmController.class, "farmTarget").set(v24Ctrl, null);
                                    var v24SyncOrb = ZealotFarmController.class.getDeclaredMethod("syncWorldPowerOrb");
                                    v24SyncOrb.setAccessible(true);
                                    field(ZealotFarmController.class, "tick").setLong(v24Ctrl, 10L);
                                    v24SyncOrb.invoke(v24Ctrl);
                                    require(field(ZealotFarmController.class, "orbAnchorPos").get(v24Ctrl) == null,
                                            "V24-A syncWorldPowerOrb NEVER adopts another player's Overflux when we have not deployed one");
                                    for (int t = 11; t <= 15; t++) {
                                        field(ZealotFarmController.class, "tick").setLong(v24Ctrl, t);
                                        field(ZealotFarmController.class, "lastUseTick").setLong(v24Ctrl, -1L);
                                        deployOrbMethod.invoke(v24Ctrl, client, v24Adapter, cfg, noLaserHazard);
                                    }
                                    require(v8GameMode.useSlot == 4
                                                    && field(ZealotFarmController.class, "orbAnchorPos").get(v24Ctrl) != null,
                                            "V24-A Places our own Overflux despite foreign Overflux 2.5m away");
                                    field(ZealotFarmController.class, "tick").setLong(v24Ctrl, 16L);
                                    v24SyncOrb.invoke(v24Ctrl);
                                    require(field(ZealotFarmController.class, "ownOrbEntityId").get(v24Ctrl) == null,
                                            "V24-A Foreign Overflux stand snapshot prevents binding ownOrbEntityId to foreign stand");
                                    var v24OwnOrb = entity(TestStand.class, 3.0, 66.0);
                                    field(Entity.class, "position").set(v24OwnOrb, new Vec3(0.5, 66.0, 3.5));
                                    v24OwnOrb.label = Component.literal("§c§lOverflux §e59s");
                                    level.entities = List.of(v22Own, v22OwnOwner, v22OwnName, v24ForeignOrb, v24OwnOrb);
                                    field(ZealotFarmController.class, "tick").setLong(v24Ctrl, 17L);
                                    v24SyncOrb.invoke(v24Ctrl);
                                    require(v24OwnOrb.getUUID().equals(field(ZealotFarmController.class, "ownOrbEntityId").get(v24Ctrl)),
                                            "V24-A Binds exclusively to newly spawned own Overflux stand UUID, ignoring foreign stand");

                                    // V24-B: Despawn chat resets own orb without adopting still-present foreign Overflux
                                    ZealotFarmController.onChatMessage("Your Overflux Power Orb despawned.");
                                    field(ZealotFarmController.class, "tick").setLong(v24Ctrl, 18L);
                                    v24SyncOrb.invoke(v24Ctrl);
                                    require(field(ZealotFarmController.class, "orbAnchorPos").get(v24Ctrl) == null
                                                    && field(ZealotFarmController.class, "ownOrbEntityId").get(v24Ctrl) == null,
                                            "V24-B Own orb despawn clears anchor and refuses to adopt lingering foreign Overflux");

                                    // V24-C: Failed Power Orb deploy from "Not enough mana!" clears anchor with short 40t retry
                                    field(ZealotFarmController.class, "tick").setLong(v24Ctrl, 50L);
                                    field(ZealotFarmController.class, "lastUseTick").setLong(v24Ctrl, -1L);
                                    var v24Items = (SurvivalController.Actions) v24Adapter;
                                    require(v24Items.use(SurvivalController.Item.POWER_ORB)
                                                    && field(ZealotFarmController.class, "orbAnchorPos").get(v24Ctrl) != null,
                                            "V24-C Setup Power Orb attempt");
                                    ZealotFarmController.onChatMessage("Not enough mana!");
                                    require(field(ZealotFarmController.class, "orbAnchorPos").get(v24Ctrl) == null
                                                    && field(ZealotFarmController.class, "orbDistanceSuppressedUntilTick").getLong(v24Ctrl) == 90L,
                                            "V24-C Not enough mana on Power Orb clears fake 60s anchor and schedules 40-tick retry");
                                    ZealotFarmController.stop(client);

                                    // V25-C: Action-bar HP/Mana parsing + Overflux 40t occlusion tolerance + <0.62 orb abort + airborne path recovery
                                    cfg.usePowerOrb = true;
                                    cfg.orbitInCombat = true;
                                    level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 3.0));
                                    player.healthOverride = 100.0f;
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V25-C");
                                    Object v25Ctrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v25Adapter = v8AdapterCtor.newInstance(v25Ctrl, client);
                                    field(ZealotFarmController.class, "tick").setLong(v25Ctrl, 20L);
                                    ZealotFarmController.onActionBar(Component.literal("§c1,200/3,000❤   §b400/2,000✎ Mana"));
                                    var healthRatioMethod = ZealotFarmController.class.getDeclaredMethod("healthRatio");
                                    healthRatioMethod.setAccessible(true);
                                    double sbHpRatio = (double) healthRatioMethod.invoke(v25Ctrl);
                                    require(Math.abs(sbHpRatio - 0.40) < 0.01,
                                            "V25-C Action bar lowers effective healthRatio to Skyblock HP: " + sbHpRatio);
                                    field(ZealotFarmController.class, "target").set(v25Ctrl, v22Own);
                                    field(ZealotFarmController.class, "farmTarget").set(v25Ctrl, null);
                                    // Low mana (20%) & HP=0.55 skip Overflux re-deploy instead of locking attacks
                                    deployOrbMethod.invoke(v25Ctrl, client, v25Adapter, cfg, noLaserHazard);
                                    require(field(ZealotFarmController.class, "orbEquipTick").getLong(v25Ctrl) < 0L,
                                            "V25-C Low HP/Mana safely aborts Overflux deployment without 8t lockout");
                                    // EntityCulling occlusion tolerance keeps orb anchor alive across 25 missing ticks
                                    field(ZealotFarmController.class, "orbAnchorPos").set(v25Ctrl, new Vec3(0.5, 64.0, 0.5));
                                    field(ZealotFarmController.class, "orbActiveUntilTick").setLong(v25Ctrl, 1000L);
                                    field(ZealotFarmController.class, "worldOrbStandSeen").setBoolean(v25Ctrl, true);
                                    field(ZealotFarmController.class, "ownOrbEntityId").set(v25Ctrl, v24OwnOrb.getUUID());
                                    level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                    for (int t = 21; t <= 45; t++) {
                                        field(ZealotFarmController.class, "tick").setLong(v25Ctrl, t);
                                        v24SyncOrb.invoke(v25Ctrl);
                                    }
                                    require(field(ZealotFarmController.class, "orbAnchorPos").get(v25Ctrl) != null,
                                            "V25-C Overflux anchor survives 25 ticks of EntityCulling occlusion");
                                    // Airborne start (y=67 above stone floor y=63 -> feet y=64) snaps cleanly to ground
                                    Map<BlockPos, BlockState> v25JumpBlocks = new HashMap<>();
                                    for (int jx = -2; jx <= 6; jx++) {
                                        for (int jz = -2; jz <= 6; jz++) {
                                            v25JumpBlocks.put(new BlockPos(jx, 63, jz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    level.blocks = v25JumpBlocks;
                                    level.flatTerrain = false;
                                    List<BlockPos> airRoute = LocalGridPathfinder.findPath(
                                            level, new BlockPos(0, 67, 0), new BlockPos(4, 64, 4), 1, 480, false);
                                    require(!airRoute.isEmpty() && airRoute.getLast().distSqr(new BlockPos(4, 64, 4)) <= 2,
                                            "V25-C Airborne Jump Boost IV start recovers path cleanly via groundedStart: route=" + airRoute);
                                    ZealotFarmController.stop(client);

                                    // V25-D: Multi-floor Void Sepulture farming (Floor 1 empty -> Floor 2 up stairs, patrol up/down)
                                    Map<BlockPos, BlockState> twoFloorBlocks = new HashMap<>();
                                    // Floor 1 (y=63 floor -> y=64 feet): x in -4..6, z in -4..6
                                    for (int fx = -4; fx <= 6; fx++) {
                                        for (int fz = -4; fz <= 6; fz++) {
                                            twoFloorBlocks.put(new BlockPos(fx, 63, fz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    // Stairs up along z = 7..12 at x = 0..2 from y=65 to y=70
                                    for (int step = 0; step < 6; step++) {
                                        for (int sx = 0; sx <= 2; sx++) {
                                            twoFloorBlocks.put(new BlockPos(sx, 64 + step, 7 + step), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    // Floor 2 (y=69 floor -> y=70 feet): x in -4..6, z in 13..22
                                    for (int fx = -4; fx <= 6; fx++) {
                                        for (int fz = 13; fz <= 22; fz++) {
                                            twoFloorBlocks.put(new BlockPos(fx, 69, fz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    level.blocks = twoFloorBlocks;
                                    level.flatTerrain = false;
                                    var f2Mob = entity(TestBoss.class, 1.5, 70.0);
                                    field(Entity.class, "position").set(f2Mob, new Vec3(1.5, 70.0, 16.5));
                                    field(Entity.class, "blockPosition").set(f2Mob, new BlockPos(1, 70, 16));
                                    field(Entity.class, "dimensions").set(f2Mob, EntityDimensions.scalable(0.6f, 2.9f));
                                    f2Mob.customName = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                    var f2Stand = entity(TestStand.class, 1.5, 73.2);
                                    field(Entity.class, "position").set(f2Stand, new Vec3(1.5, 73.2, 16.5));
                                    f2Stand.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                    level.entities = List.of(f2Mob, f2Stand);
                                    field(Entity.class, "position").set(player, new Vec3(1.5, 64.0, 1.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(1, 64, 1));
                                    player.setYRot(0.0f);
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V25-D");
                                    Object v25DCtrl = field(ZealotFarmController.class, "run").get(null);
                                    UUID v25DSess = UUID.randomUUID();
                                    var v25DTracker = new FightTracker(v25DSess, PLAYER, 4);
                                    var v25DSampler = new ClientSampler();
                                    var v25DObs = v25DTracker.acceptLive(v25DSampler.sample(level, player, v25DSess, 1, null), true);
                                    Entity crossPicked = (Entity) selectFarmMethod.invoke(v25DCtrl, v25DObs);
                                    require(crossPicked != null && f2Mob.getUUID().equals(crossPicked.getUUID()),
                                            "V25-D When Floor 1 is empty, selectFarmTarget picks reachable Floor 2 mob up stairs: "
                                                    + (crossPicked == null ? "null" : crossPicked.getY()));
                                    // When both floors empty: patrol climbs F1 -> F2, and from F2 reverses F2 -> F1
                                    level.entities = List.of();
                                    field(ZealotFarmController.class, "patrolGoal").set(v25DCtrl, null);
                                    field(ZealotFarmController.class, "roamVerticalDir").setInt(v25DCtrl, 1);
                                    Object v25DAdapter = v8AdapterCtor.newInstance(v25DCtrl, client);
                                    var patrolMethod = ZealotFarmController.class.getDeclaredMethod(
                                            "patrolAroundAnchor", Minecraft.class, Class.forName("local.voidgloom.engine.ZealotFarmController$Adapter"));
                                    patrolMethod.setAccessible(true);
                                    field(ZealotFarmController.class, "tick").setLong(v25DCtrl, 10L);
                                    patrolMethod.invoke(v25DCtrl, client, v25DAdapter);
                                    BlockPos upGoal = (BlockPos) field(ZealotFarmController.class, "patrolGoal").get(v25DCtrl);
                                    require(upGoal != null && upGoal.getY() >= 68,
                                            "V25-D Multi-floor patrol climbs from Floor 1 up toward Floor 2: goal=" + upGoal);
                                    field(Entity.class, "position").set(player, new Vec3(1.5, 70.0, 16.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(1, 70, 16));
                                    field(ZealotFarmController.class, "patrolGoal").set(v25DCtrl, null);
                                    field(ZealotFarmController.class, "roamVerticalDir").setInt(v25DCtrl, 1);
                                    field(ZealotFarmController.class, "tick").setLong(v25DCtrl, 20L);
                                    patrolMethod.invoke(v25DCtrl, client, v25DAdapter);
                                    BlockPos downGoal = (BlockPos) field(ZealotFarmController.class, "patrolGoal").get(v25DCtrl);
                                    require(downGoal != null && downGoal.getY() <= 66,
                                            "V25-D On top floor with no Floor 3 above, patrol reverses cleanly down to Floor 1: goal=" + downGoal);
                                    ZealotFarmController.stop(client);

                                    // V25-E: Smart non-circling loot pickup (stand still on arrival; patient for rare, brief for common)
                                    level.blocks = new HashMap<>();
                                    level.flatTerrain = true;
                                    ItemStack rareCore = new ItemStack(Items.PLAYER_HEAD);
                                    CompoundTag coreTag = new CompoundTag();
                                    coreTag.putString("id", "JUDGEMENT_CORE");
                                    rareCore.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, CustomData.of(coreTag));
                                    rareCore.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("§6Judgement Core"));
                                    ItemStack nullSphere = new ItemStack(Items.ENDER_PEARL);
                                    CompoundTag sphereTag = new CompoundTag();
                                    sphereTag.putString("id", "NULL_SPHERE");
                                    nullSphere.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, CustomData.of(sphereTag));
                                    nullSphere.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("§aNull Sphere"));
                                    require(SkyblockItemResolver.isRareSlayerDrop(rareCore) && !SkyblockItemResolver.isCommonSlayerDrop(rareCore),
                                            "V25-E Judgement Core classifies as rare slayer drop");
                                    require(SkyblockItemResolver.isCommonSlayerDrop(nullSphere) && !SkyblockItemResolver.isRareSlayerDrop(nullSphere),
                                            "V25-E Null Sphere classifies as common slayer drop");

                                    var rareItemEnt = entity(TestItemEntity.class, 0.5, 64.0);
                                    rareItemEnt.stack = rareCore;
                                    field(Entity.class, "position").set(rareItemEnt, new Vec3(0.5, 64.0, 3.5));
                                    level.entities = List.of(rareItemEnt);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    player.setYRot(0.0f);
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V25-E");
                                    Object v25ECtrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v25EAdapter = v8AdapterCtor.newInstance(v25ECtrl, client);
                                    QuestController v25EQuest = (QuestController) field(ZealotFarmController.class, "quest").get(v25ECtrl);
                                    v25EQuest.onChatMessage("SLAYER QUEST COMPLETE!", 1L);
                                    var pickupMethod = ZealotFarmController.class.getDeclaredMethod(
                                            "pickupLoot", Minecraft.class, Class.forName("local.voidgloom.engine.ZealotFarmController$Adapter"));
                                    pickupMethod.setAccessible(true);
                                    options.keyUp.setDown(false);
                                    field(ZealotFarmController.class, "tick").setLong(v25ECtrl, 1L);
                                    boolean approachDone = (boolean) pickupMethod.invoke(v25ECtrl, client, v25EAdapter);
                                    require(!approachDone && options.keyUp.isDown(),
                                            "V25-E Rare drop beyond 1.35m walks directly forward toward item");
                                    // Now arrive within 0.9m: engine must immediately release keyUp and stand completely still
                                    field(Entity.class, "position").set(rareItemEnt, new Vec3(0.5, 64.0, 1.4));
                                    boolean anyMoveWithinArrive = false;
                                    for (int t = 2; t <= 45; t++) {
                                        field(ZealotFarmController.class, "tick").setLong(v25ECtrl, t);
                                        boolean done = (boolean) pickupMethod.invoke(v25ECtrl, client, v25EAdapter);
                                        require(!done, "V25-E Rare drop holds loot state without abandoning early on tick=" + t);
                                        if (options.keyUp.isDown() || options.keyLeft.isDown() || options.keyRight.isDown()
                                                || options.keyDown.isDown()) {
                                            anyMoveWithinArrive = true;
                                        }
                                    }
                                    v25EQuest.update(65L, false, true, false, null,
                                            new QuestController.Options(false, 200, false));
                                    require(!anyMoveWithinArrive && v25EQuest.state() == QuestController.State.LOOT,
                                            "V25-E Rare drop stands completely still with ZERO circling and extends LOOT past 50t");

                                    // Common drop (Null Sphere) at 0.9m stands still and ignores after 22 ticks
                                    var commonItemEnt = entity(TestItemEntity.class, 0.5, 64.0);
                                    commonItemEnt.stack = nullSphere;
                                    field(Entity.class, "position").set(commonItemEnt, new Vec3(0.5, 64.0, 1.4));
                                    level.entities = List.of(commonItemEnt);
                                    boolean commonFinished = false;
                                    boolean movedDuringCommon = false;
                                    for (int t = 50; t <= 80; t++) {
                                        field(ZealotFarmController.class, "tick").setLong(v25ECtrl, t);
                                        boolean done = (boolean) pickupMethod.invoke(v25ECtrl, client, v25EAdapter);
                                        if (options.keyUp.isDown() || options.keyLeft.isDown() || options.keyRight.isDown()) {
                                            movedDuringCommon = true;
                                        }
                                        if (done) {
                                            commonFinished = true;
                                            break;
                                        }
                                    }
                                    require(commonFinished && !movedDuringCommon,
                                            "V25-E Common drop stands still briefly (~22t) with zero circling then skips if unpickupable");
                                    ZealotFarmController.stop(client);

                                    // V26-B: Active boss NEVER freezes during Status.LOST or DEFENSIVE_EVADE & grounded/visible players excluded
                                    level.blocks = new HashMap<>();
                                    level.flatTerrain = true;
                                    level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 3.0));
                                    player.setYRot(0.0f);
                                    player.setXRot(0.0f);
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V26-B");
                                    Object v26Ctrl = field(ZealotFarmController.class, "run").get(null);
                                    FailsafeController v26Safety = (FailsafeController) field(ZealotFarmController.class, "failsafe").get(v26Ctrl);
                                    StochasticInputEngine v26Inputs = (StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(v26Ctrl);
                                    field(ZealotFarmController.class, "lastPosition").set(v26Ctrl, new Vec3(0.5, 64.0, 0.5));
                                    field(ZealotFarmController.class, "target").set(v26Ctrl, v22Own);
                                    field(ZealotFarmController.class, "farmTarget").set(v26Ctrl, null);
                                    field(ZealotFarmController.class, "lastTrackedBossId").set(v26Ctrl, v22Own.getUUID());
                                    field(ZealotFarmController.class, "lastBossSeenTick").setLong(v26Ctrl, 1L);
                                    // Trigger DEFENSIVE_EVADE on failsafe while boss is actively tracked
                                    v26Safety.update(new WatchdogDetector.Threat(WatchdogDetector.ThreatLevel.ELEVATED, UUID.randomUUID(), null),
                                            1L, 1000L, (FailsafeController.Actions) v8AdapterCtor.newInstance(v26Ctrl, client));
                                    v8GameMode.useSlot = -1;
                                    v8GameMode.attackSlot = -1;
                                    client.hitResult = new EntityHitResult(v22Own, new Vec3(0.5, 65.5, 3.0));
                                    v26Inputs.reset();
                                    field(ZealotFarmController.class, "lastUseTick").setLong(v26Ctrl, -1L);
                                    // Pass Status.LOST while v22Own is alive in level and DEFENSIVE_EVADE is active -> boss fight MUST continue
                                    var lostWhileEvadeObs = new FightTracker.Observation(
                                            new FightTracker.View(Status.LOST, null, 2L, null, 200,
                                                    FightTracker.Shield.CLEARED, 0, 1, false,
                                                    FightTracker.Radiation.ACTIVE, 1, false, false, false, true, false, List.of(), List.of()),
                                            Map.of(), false);
                                    options.keyJump.setDown(false);
                                    ZealotFarmController.tick(client, lostWhileEvadeObs);
                                    require(v8GameMode.useSlot >= 0 || v8GameMode.attackSlot >= 0 || options.keyDown.isDown(),
                                            "V26-B Active boss continues fighting/abilities smoothly across Status.LOST + DEFENSIVE_EVADE without freezing: use="
                                                    + v8GameMode.useSlot + ", atk=" + v8GameMode.attackSlot);
                                    // Visible non-spectator Player entity in safetySamples is marked excluded=true
                                    var otherRealPlayer = entity(TestPlayer.class, 2.5, 64.0);
                                    level.entities = List.of(v22Own, otherRealPlayer);
                                    var v26SamplesMethod = ZealotFarmController.class.getDeclaredMethod("safetySamples", UUID.class);
                                    v26SamplesMethod.setAccessible(true);
                                    @SuppressWarnings("unchecked")
                                    List<WatchdogDetector.Sample> v26Samples = (List<WatchdogDetector.Sample>) v26SamplesMethod.invoke(v26Ctrl, v22Own.getUUID());
                                    require(v26Samples.stream().allMatch(WatchdogDetector.Sample::excluded),
                                            "V26-B Visible grounded Player entities in Void Sepulture are excluded from Watchdog false positives");
                                    ZealotFarmController.stop(client);

                                    // V26-C: Premature SPAWN_PENDING releases back to FARM while sidebar=FARMING_VOIDGLOOM_IV, and engageFarm never deadlocks
                                    QuestController v26Quest = new QuestController();
                                    v26Quest.onChatMessage("SLAYER QUEST STARTED!", 1L);
                                    v26Quest.onChatMessage("§cAutopet §eequipped your §7[Lvl 100] §6Ender Dragon§e! §a§lVIEW RULE", 30L);
                                    require(v26Quest.state() == QuestController.State.SPAWN_PENDING, "V26-C Premature Autopet enters SPAWN_PENDING");
                                    v26Quest.onSidebar(QuestController.SidebarStatus.FARMING_VOIDGLOOM_IV, 50L);
                                    require(v26Quest.state() == QuestController.State.FARM,
                                            "V26-C Live sidebar FARMING_VOIDGLOOM_IV releases stale SPAWN_PENDING back to FARM after 18t: state="
                                                    + v26Quest.state());
                                    // engageFarm reachable-melee deadlock test (farmTargetFirstAttackTick < 0 on unreachable hitbox) -> blacklists cleanly
                                    var v26StuckMob = entity(TestBoss.class, 0.5, 64.0);
                                    field(Entity.class, "position").set(v26StuckMob, new Vec3(0.5, 64.0, 2.9));
                                    field(Entity.class, "blockPosition").set(v26StuckMob, new BlockPos(0, 64, 2));
                                    field(Entity.class, "dimensions").set(v26StuckMob, EntityDimensions.scalable(0.6f, 2.9f));
                                    v26StuckMob.setBoundingBox(new AABB(0.2, 64.0, 2.6, 0.8, 66.9, 3.2));
                                    var v26StuckStand = entity(TestStand.class, 0.5, 67.2);
                                    v26StuckStand.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                    level.entities = List.of(v26StuckMob, v26StuckStand);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    player.setYRot(0.0f);
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V26-C");
                                    Object v26FarmCtrl = field(ZealotFarmController.class, "run").get(null);
                                    field(ZealotFarmController.class, "lastPosition").set(v26FarmCtrl, new Vec3(0.5, 64.0, 0.5));
                                    client.hitResult = null; // Unbound/non-direct EntityHitResult -> farmTargetFirstAttackTick stays -1
                                    var v26FarmSess = UUID.randomUUID();
                                    var v26FarmTracker = new FightTracker(v26FarmSess, PLAYER, 4);
                                    var v26FarmSampler = new ClientSampler();
                                    for (int t = 1; t <= 44; t++) {
                                        var obs = v26FarmTracker.acceptLive(v26FarmSampler.sample(level, player, v26FarmSess, t, null), true);
                                        ZealotFarmController.tick(client, obs);
                                    }
                                    require(field(ZealotFarmController.class, "farmBlacklistUntil").get(v26FarmCtrl) instanceof Map<?, ?> bl26
                                                    && bl26.containsKey(v26StuckMob.getUUID()),
                                            "V26-C engageFarm breaks reachable-melee deadlock even when farmTargetFirstAttackTick < 0");
                                    ZealotFarmController.stop(client);

                                    // V26-D: Continuous S backpedal < 2.35m & Overflux edge tangential orbit when canBackpedalInMelee=false
                                    cfg.usePowerOrb = true;
                                    cfg.meleeBackpedal = true;
                                    cfg.orbitInCombat = true;
                                    cfg.overfluxTetherRadius = 11.5;
                                    level.blocks = new HashMap<>();
                                    level.flatTerrain = true;
                                    level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V26-D");
                                    Object v26DCtrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v26DCombat = field(ZealotFarmController.class, "combat").get(v26DCtrl);
                                    StochasticInputEngine v26DInputs = (StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(v26DCtrl);
                                    var v26DActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v8AdapterCtor.newInstance(v26DCtrl, client);
                                    field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                            .set(v26DCombat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
                                    field(ZealotFarmController.class, "target").set(v26DCtrl, v22Own);
                                    field(ZealotFarmController.class, "farmTarget").set(v26DCtrl, null);
                                    field(ZealotFarmController.class, "fdSneaking").setBoolean(v26DCtrl, true);
                                    field(ZealotFarmController.class, "orbAnchorPos").set(v26DCtrl, new Vec3(0.5, 64.0, 0.5));
                                    field(ZealotFarmController.class, "orbActiveUntilTick").setLong(v26DCtrl, 10_000L);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 2.3)); // dist = 1.8 < 1.95
                                    player.setYRot(0.0f);
                                    int solidBackCount = 0;
                                    for (int t = 1; t <= 10; t++) {
                                        field(ZealotFarmController.class, "tick").setLong(v26DCtrl, t);
                                        field(ZealotFarmController.class, "nowMs").setLong(v26DCtrl, 90_000L + t * 50L);
                                        v26DActions.move(false, true, false, false);
                                        if (options.keyDown.isDown()) solidBackCount++;
                                    }
                                    require(solidBackCount == 10,
                                            "V26-D Shift-backpedal holds S solidly (10/10 ticks) inside 1.95m danger zone: held=" + solidBackCount);
                                    // Move player + boss near Overflux edge (z=11.8 facing 180 toward boss at z=9.8) -> orbits tangentially instead of crossing orb radius
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 11.8));
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 9.8));
                                    player.setYRot(180.0f);
                                    v26DInputs.reset();
                                    options.keyDown.setDown(false);
                                    options.keyLeft.setDown(false);
                                    options.keyRight.setDown(false);
                                    v26DActions.move(false, false, false, false);
                                    require(!options.keyDown.isDown() && (options.keyLeft.isDown() || options.keyRight.isDown()),
                                            "V26-D Near Overflux edge with advancing boss orbits tangentially inside Overflux instead of leaving it");
                                    ZealotFarmController.stop(client);

                                    // V26-E: Staircase boss combat does not false-trigger obstacleAhead, corner panic, or bossPathBlocked
                                    Map<BlockPos, BlockState> stairBlocks = new HashMap<>();
                                    for (int sx = -4; sx <= 4; sx++) {
                                        for (int sz = -4; sz <= 6; sz++) {
                                            int topBlockY = sz <= 0 ? 63 : Math.min(68, 63 + sz); // 1:1 rising staircase along +Z
                                            for (int sy = 62; sy <= topBlockY; sy++) {
                                                stairBlocks.put(new BlockPos(sx, sy, sz), Blocks.STONE.defaultBlockState());
                                            }
                                        }
                                    }
                                    level.blocks = stairBlocks;
                                    level.flatTerrain = false;
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 67.0, 3.5)); // 3 blocks up stairs
                                    field(Entity.class, "blockPosition").set(v22Own, new BlockPos(0, 67, 3));
                                    player.setYRot(0.0f);
                                    player.setXRot(-25.0f);
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V26-E");
                                    Object stairCtrl = field(ZealotFarmController.class, "run").get(null);
                                    var stairActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v8AdapterCtor.newInstance(stairCtrl, client);
                                    field(ZealotFarmController.class, "target").set(stairCtrl, v22Own);
                                    field(ZealotFarmController.class, "farmTarget").set(stairCtrl, null);
                                    var obsAheadMethod = ZealotFarmController.class.getDeclaredMethod(
                                            "obstacleAhead", boolean.class, boolean.class, boolean.class, boolean.class);
                                    obsAheadMethod.setAccessible(true);
                                    var openDirsMethod = ZealotFarmController.class.getDeclaredMethod(
                                            "countOpenRadialDirections", Vec3.class, int.class);
                                    openDirsMethod.setAccessible(true);
                                    boolean stairObs = (boolean) obsAheadMethod.invoke(stairCtrl, true, false, false, false);
                                    int stairOpenDirs = (int) openDirsMethod.invoke(stairCtrl, new Vec3(0.5, 64.0, 0.5), 6);
                                    boolean stairBlocked = stairActions.bossPathBlocked(new local.voidgloom.core.Frame.Position(0.5, 68.5, 3.5));
                                    require(!stairObs && stairOpenDirs >= 6 && !stairBlocked,
                                            "V26-E Staircase boss combat avoids false obstacle/corner/path-block: obs="
                                                    + stairObs + ", openDirs=" + stairOpenDirs + ", blocked=" + stairBlocked);
                                    ZealotFarmController.stop(client);

                                    // V27-B/C: Laser wall-pin escapes laterally/open instead of freezing, and glyphDirectWalkClear avoids spinning boss
                                    Map<BlockPos, BlockState> v27Blocks = new HashMap<>();
                                    for (int vx = -6; vx <= 8; vx++) {
                                        for (int vz = -4; vz <= 10; vz++) {
                                            v27Blocks.put(new BlockPos(vx, 63, vz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    for (int wx = -2; wx <= 2; wx++) {
                                        for (int wy = 64; wy <= 66; wy++) {
                                            v27Blocks.put(new BlockPos(wx, wy, -1), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    level.blocks = v27Blocks;
                                    level.flatTerrain = false;
                                    level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                    cfg.radiationDodgeMode = ModConfig.RadiationDodgeMode.STAND_AND_JUMP;
                                    field(ZealotFarmController.class, "liveLaserBeams").set(null, List.of(
                                            new local.voidgloom.combat.LaserDodgeCalculator.BeamSegment(
                                                    UUID.randomUUID(),
                                                    new local.voidgloom.core.Frame.Position(0.5, 65.0, 3.0),
                                                    new local.voidgloom.core.Frame.Position(0.5, 65.0, 9.0))));
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 3.0));
                                    player.setYRot(0.0f);
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V27-B/C");
                                    Object v27Ctrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v27Combat = field(ZealotFarmController.class, "combat").get(v27Ctrl);
                                    var v27Actions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v8AdapterCtor.newInstance(v27Ctrl, client);
                                    var v27GlyphActions = (local.voidgloom.combat.YangGlyphNavigator.Actions) v27Actions;
                                    field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                            .set(v27Combat, local.voidgloom.combat.VoidgloomStateMachine.State.RADIATION_DEFENSE);
                                    field(ZealotFarmController.class, "target").set(v27Ctrl, v22Own);
                                    field(ZealotFarmController.class, "farmTarget").set(v27Ctrl, null);
                                    options.keyLeft.setDown(false);
                                    options.keyRight.setDown(false);
                                    options.keyUp.setDown(false);
                                    v27Actions.move(false, true, false, false);
                                    require(options.keyLeft.isDown() || options.keyRight.isDown() || options.keyUp.isDown(),
                                            "V27-B Wall-backed player close to boss in STAND_AND_JUMP Laser Phase breaks out instead of freezing");
                                    // glyphDirectWalkClear rejects straight segment cutting right through laser-spinning boss at (0.5, 64, 3.0)
                                    boolean glyphCutThroughBossClear = v27GlyphActions.glyphDirectWalkClear(
                                            new local.voidgloom.core.Frame.Position(0.5, 64.5, 8.5));
                                    require(!glyphCutThroughBossClear,
                                            "V27-C glyphDirectWalkClear rejects walking straight through spinning laser boss hub");
                                    field(Entity.class, "position").set(v22Own, new Vec3(-4.5, 64.0, 0.5));
                                    var crossBeams = List.of(
                                            new local.voidgloom.combat.LaserDodgeCalculator.BeamSegment(
                                                    UUID.randomUUID(),
                                                    new local.voidgloom.core.Frame.Position(-2.0, 65.0, 4.5),
                                                    new local.voidgloom.core.Frame.Position(2.5, 65.0, 4.5)));
                                    field(ZealotFarmController.class, "liveLaserBeams").set(null, crossBeams);
                                    require(!v27GlyphActions.glyphDirectWalkClear(new local.voidgloom.core.Frame.Position(0.5, 64.5, 8.5)),
                                            "V28 glyphDirectWalkClear rejects straight walk cutting across lethal laser beam");
                                    List<BlockPos> beamDetour = LocalGridPathfinder.findPath(
                                            level, new BlockPos(0, 64, 0), new BlockPos(0, 64, 8),
                                            1, 480, false, null, 0.0, 0.0, crossBeams);
                                    boolean crossedBeamCenter = beamDetour.stream().anyMatch(bp -> bp.getX() == 0 && bp.getZ() == 4);
                                    require(!beamDetour.isEmpty() && !crossedBeamCenter,
                                            "V28 LocalGridPathfinder detours around active laser beam instead of walking straight through it: "
                                                    + beamDetour);
                                    field(ZealotFarmController.class, "liveLaserBeams").set(null, List.of());
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 3.0));

                                    // V27-D: Boss falls 6 blocks below onto solid stone -> pathTo uses 1400-node descent route (no upper-floor Overflux clamp)
                                    for (int vx = -4; vx <= 8; vx++) {
                                        for (int vz = -2; vz <= 10; vz++) {
                                            for (int vy = 57; vy <= 63; vy++) {
                                                v27Blocks.remove(new BlockPos(vx, vy, vz));
                                            }
                                            v27Blocks.put(new BlockPos(vx, 57, vz), Blocks.STONE.defaultBlockState()); // Lower floor y=58
                                        }
                                    }
                                    // Keep upper ledge at z <= 1 and stepped stairs down along x=3..4, z=1..7
                                    for (int vx = -4; vx <= 2; vx++) {
                                        for (int vz = -2; vz <= 1; vz++) {
                                            v27Blocks.put(new BlockPos(vx, 63, vz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    for (int s = 0; s <= 5; s++) {
                                        v27Blocks.put(new BlockPos(3, 63 - s, 1 + s), Blocks.STONE.defaultBlockState());
                                        v27Blocks.put(new BlockPos(4, 63 - s, 1 + s), Blocks.STONE.defaultBlockState());
                                    }
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    field(Entity.class, "position").set(v22Own, new Vec3(3.5, 58.0, 8.5));
                                    field(Entity.class, "blockPosition").set(v22Own, new BlockPos(3, 58, 8));
                                    field(ZealotFarmController.class, "orbAnchorPos").set(v27Ctrl, new Vec3(0.5, 64.0, 0.5));
                                    field(ZealotFarmController.class, "orbActiveUntilTick").setLong(v27Ctrl, 10_000L);
                                    field(ZealotFarmController.class, "liveLaserBeams").set(null, List.of());
                                    field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                            .set(v27Combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
                                    field(ZealotFarmController.class, "route").set(v27Ctrl, List.of());
                                    field(ZealotFarmController.class, "routeGoal").set(v27Ctrl, null);
                                    v27Actions.pathTo(new local.voidgloom.core.Frame.Position(3.5, 58.0, 8.5));
                                    @SuppressWarnings("unchecked")
                                    List<BlockPos> descentRoute = (List<BlockPos>) field(ZealotFarmController.class, "route").get(v27Ctrl);
                                    require(descentRoute.size() >= 4 && descentRoute.getLast().getY() <= 60,
                                            "V27-D Boss fallen 6 blocks below plans descent down stairs without upper-floor Overflux clamp: route="
                                                    + descentRoute);
                                    ZealotFarmController.stop(client);

                                    // V27-E: patrolAroundAnchor stall rotation & pathToNear follows A* routeLookTarget when sight=true across gap
                                    Map<BlockPos, BlockState> gapBlocks = new HashMap<>();
                                    for (int gx = -6; gx <= 6; gx++) {
                                        for (int gz = -6; gz <= 2; gz++) {
                                            gapBlocks.put(new BlockPos(gx, 63, gz), Blocks.STONE.defaultBlockState());
                                        }
                                        for (int gz = 5; gz <= 8; gz++) {
                                            gapBlocks.put(new BlockPos(gx, 63, gz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    // Bridge only along x=4
                                    for (int bz = 2; bz <= 5; bz++) {
                                        gapBlocks.put(new BlockPos(4, 63, bz), Blocks.STONE.defaultBlockState());
                                    }
                                    level.blocks = gapBlocks;
                                    level.flatTerrain = false;
                                    var gapMob = entity(TestBoss.class, 0.5, 64.0);
                                    field(Entity.class, "position").set(gapMob, new Vec3(0.5, 64.0, 6.5));
                                    field(Entity.class, "blockPosition").set(gapMob, new BlockPos(0, 64, 6));
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    player.setYRot(0.0f); // facing +Z across void gap toward gapMob
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V27-E");
                                    Object v27ECtrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v27EAdapter = v8AdapterCtor.newInstance(v27ECtrl, client);
                                    field(ZealotFarmController.class, "target").set(v27ECtrl, gapMob);
                                    field(ZealotFarmController.class, "farmTarget").set(v27ECtrl, gapMob.getUUID());
                                    var pathToNearMethod = v27EAdapter.getClass().getDeclaredMethod(
                                            "pathToNear", local.voidgloom.core.Frame.Position.class, int.class, boolean.class, boolean.class);
                                    pathToNearMethod.setAccessible(true);
                                    pathToNearMethod.invoke(v27EAdapter,
                                            new local.voidgloom.core.Frame.Position(0.5, 64.0, 6.5), 2, true, false);
                                    require(player.getYRot() < -15.0f,
                                            "V27-E Visible mob across void gap turns toward bridge A* waypoints instead of staring straight into gap: yaw="
                                                    + player.getYRot());
                                    // Patrol stuck counter rotates goal after 28 stagnant ticks
                                    var v27PatrolMethod = ZealotFarmController.class.getDeclaredMethod(
                                            "patrolAroundAnchor", Minecraft.class, v27EAdapter.getClass());
                                    v27PatrolMethod.setAccessible(true);
                                    BlockPos oldPatrolGoal = new BlockPos(5, 64, 6);
                                    field(ZealotFarmController.class, "patrolGoal").set(v27ECtrl, oldPatrolGoal);
                                    field(ZealotFarmController.class, "patrolGoalSetTick").setLong(v27ECtrl, 1L);
                                    field(ZealotFarmController.class, "lastPatrolProgressPos").set(v27ECtrl, new Vec3(0.5, 64.0, 0.5));
                                    field(ZealotFarmController.class, "patrolStuckTicks").setInt(v27ECtrl, 27);
                                    field(ZealotFarmController.class, "tick").setLong(v27ECtrl, 30L);
                                    v27PatrolMethod.invoke(v27ECtrl, client, v27EAdapter);
                                    BlockPos rotatedGoal = (BlockPos) field(ZealotFarmController.class, "patrolGoal").get(v27ECtrl);
                                    require(!oldPatrolGoal.equals(rotatedGoal),
                                            "V27-E patrolAroundAnchor rotates stalled goal after 28 ticks without progress: rotated=" + rotatedGoal);
                                    ZealotFarmController.stop(client);

                                    // V27-F: Miniboss spawn chat waits & catches nearby Floor 3 Miniboss instead of running to Floor 1 mob
                                    level.blocks = new HashMap<>();
                                    level.flatTerrain = true;
                                    var f1Mob = entity(TestBoss.class, 12.0, 64.0);
                                    field(Entity.class, "position").set(f1Mob, new Vec3(12.0, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(f1Mob, new BlockPos(12, 64, 0));
                                    field(Entity.class, "dimensions").set(f1Mob, EntityDimensions.scalable(0.6f, 2.9f));
                                    f1Mob.setBoundingBox(new AABB(11.7, 64.0, 0.2, 12.3, 66.9, 0.8));
                                    var f1Stand = entity(TestStand.class, 12.0, 67.2);
                                    field(Entity.class, "position").set(f1Stand, new Vec3(12.0, 67.2, 0.5));
                                    field(Entity.class, "dimensions").set(f1Stand, EntityDimensions.scalable(0.5f, 1.975f));
                                    f1Stand.label = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                    level.entities = List.of(f1Mob, f1Stand);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    cfg.farmZealots = true;
                                    cfg.targetMinibosses = true;
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V27-F");
                                    Object v27FCtrl = field(ZealotFarmController.class, "run").get(null);
                                    field(ZealotFarmController.class, "lastPosition").set(v27FCtrl, new Vec3(0.5, 64.0, 0.5));
                                    field(ZealotFarmController.class, "minibossSpawnWaitUntilTick").setLong(v27FCtrl, 35L);
                                    field(ZealotFarmController.class, "minibossSpawnSpot").set(v27FCtrl, new Vec3(0.5, 64.0, 3.0));
                                    var v27FSess = UUID.randomUUID();
                                    var v27FTracker = new FightTracker(v27FSess, PLAYER, 4);
                                    var v27FSampler = new ClientSampler();
                                    options.keyUp.setDown(false);
                                    ZealotFarmController.tick(client,
                                            v27FTracker.acceptLive(v27FSampler.sample(level, player, v27FSess, 1L, null), true));
                                    require(!options.keyUp.isDown() && field(ZealotFarmController.class, "farmTarget").get(v27FCtrl) == null,
                                            "V27-F While awaiting miniboss spawn, holds near spawn spot instead of running to distant mob");
                                    var spawnedMini27 = entity(TestBoss.class, 0.5, 64.0);
                                    field(Entity.class, "position").set(spawnedMini27, new Vec3(0.5, 64.0, 3.0));
                                    field(Entity.class, "blockPosition").set(spawnedMini27, new BlockPos(0, 64, 3));
                                    field(Entity.class, "dimensions").set(spawnedMini27, EntityDimensions.scalable(0.6f, 2.9f));
                                    spawnedMini27.setBoundingBox(new AABB(0.2, 64.0, 2.7, 0.8, 66.9, 3.3));
                                    var miniStand27 = entity(TestStand.class, 0.5, 67.2);
                                    field(Entity.class, "position").set(miniStand27, new Vec3(0.5, 67.2, 3.0));
                                    field(Entity.class, "dimensions").set(miniStand27, EntityDimensions.scalable(0.5f, 1.975f));
                                    miniStand27.label = Component.literal("[Lv310] Voidling Radical 15M❤");
                                    level.entities = List.of(f1Mob, f1Stand, spawnedMini27, miniStand27);
                                    ZealotFarmController.tick(client,
                                            v27FTracker.acceptLive(v27FSampler.sample(level, player, v27FSess, 2L, null), true));
                                    require(spawnedMini27.getUUID().equals(field(ZealotFarmController.class, "farmTarget").get(v27FCtrl)),
                                            "V27-F Immediately engages newly spawned Miniboss on tick 2");
                                    // Verify ~10% natural distraction distribution of onChatMessage("SLAYER MINIBOSS!...")
                                    int waitedCount = 0;
                                    for (int trial = 0; trial < 200; trial++) {
                                        field(ZealotFarmController.class, "minibossSpawnWaitUntilTick").setLong(v27FCtrl, -100L);
                                        ZealotFarmController.onChatMessage("SLAYER MINIBOSS! The Voidling Radical spawned!");
                                        if (field(ZealotFarmController.class, "minibossSpawnWaitUntilTick").getLong(v27FCtrl) > 0) {
                                            waitedCount++;
                                        }
                                    }
                                    require(waitedCount >= 160 && waitedCount <= 195,
                                            "V27-F Miniboss spawn chat triggers ~90% wait / ~10% human distraction rate: waited="
                                                    + waitedCount + "/200");
                                    ZealotFarmController.stop(client);

                                    // V30: Teleport pad avoidance, descending stairs cliffAhead, 1m obsidian pillar sidestep retention, & Laser LoS wall orbit
                                    Map<BlockPos, BlockState> padBlocks = new HashMap<>();
                                    for (int px = -4; px <= 4; px++) {
                                        for (int pz = -2; pz <= 6; pz++) {
                                            padBlocks.put(new BlockPos(px, 63, pz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    padBlocks.put(new BlockPos(0, 63, 3), Blocks.END_PORTAL_FRAME.defaultBlockState());
                                    level.blocks = padBlocks;
                                    level.flatTerrain = false;
                                    var padStand = entity(TestStand.class, 0.5, 65.0);
                                    field(Entity.class, "position").set(padStand, new Vec3(0.5, 65.0, 3.5));
                                    padStand.label = Component.literal("§d✦ Warp To The End");
                                    level.entities = List.of(padStand);
                                    List<BlockPos> padDetour = LocalGridPathfinder.findPath(
                                            level, new BlockPos(0, 64, 0), new BlockPos(0, 64, 6), 1, 480, false);
                                    boolean steppedOnPad = padDetour.stream().anyMatch(bp -> bp.getX() == 0 && bp.getZ() == 3);
                                    require(!padDetour.isEmpty() && !steppedOnPad,
                                            "V30 LocalGridPathfinder detours around END_PORTAL_FRAME teleport pad: " + padDetour);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    player.setYRot(0.0f);
                                    player.setXRot(0.0f);
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V30");
                                    Object v30Ctrl = field(ZealotFarmController.class, "run").get(null);
                                    var refreshPadsMethod = ZealotFarmController.class.getDeclaredMethod("refreshLiveTeleportPadStands");
                                    refreshPadsMethod.setAccessible(true);
                                    refreshPadsMethod.invoke(v30Ctrl);
                                    var hasFloorMethod = ZealotFarmController.class.getDeclaredMethod("hasSolidFloorBelow", Vec3.class, int.class);
                                    hasFloorMethod.setAccessible(true);
                                    var walkableGoalMethod = ZealotFarmController.class.getDeclaredMethod("isWalkableGoalBlock", BlockPos.class);
                                    walkableGoalMethod.setAccessible(true);
                                    require(!(boolean) hasFloorMethod.invoke(v30Ctrl, new Vec3(0.5, 64.0, 3.5), 3)
                                                    && !(boolean) walkableGoalMethod.invoke(v30Ctrl, new BlockPos(0, 64, 3)),
                                            "V30 Teleport pad and 'Warp To' hologram rejected by floor/goal checks");

                                    // Descending 5-step staircase along +Z: cliffAhead(depth=3) allows descent, real 5-block drop blocks
                                    level.entities = List.of();
                                    refreshPadsMethod.invoke(v30Ctrl);
                                    Map<BlockPos, BlockState> downStairBlocks = new HashMap<>();
                                    for (int sz = 0; sz <= 6; sz++) {
                                        downStairBlocks.put(new BlockPos(0, 63 - Math.min(sz, 5), sz), Blocks.STONE.defaultBlockState());
                                    }
                                    level.blocks = downStairBlocks;
                                    level.flatTerrain = false;
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    player.setYRot(0.0f);
                                    var cliffAheadDepthMethod = ZealotFarmController.class.getDeclaredMethod(
                                            "cliffAhead", boolean.class, boolean.class, boolean.class, boolean.class, int.class);
                                    cliffAheadDepthMethod.setAccessible(true);
                                    boolean stairBlocked30 = (boolean) cliffAheadDepthMethod.invoke(v30Ctrl, true, false, false, false, 3);
                                    require(!stairBlocked30,
                                            "V30 Descending staircase with step-by-step drop is walkable (no stair freeze)");
                                    Map<BlockPos, BlockState> realCliffBlocks = new HashMap<>();
                                    realCliffBlocks.put(new BlockPos(0, 63, 0), Blocks.STONE.defaultBlockState());
                                    for (int sz = 1; sz <= 5; sz++) {
                                        realCliffBlocks.put(new BlockPos(0, 58, sz), Blocks.STONE.defaultBlockState());
                                    }
                                    level.blocks = realCliffBlocks;
                                    boolean realCliffBlocked = (boolean) cliffAheadDepthMethod.invoke(v30Ctrl, true, false, false, false, 3);
                                    require(realCliffBlocked,
                                            "V30 Sheer 5-block vertical drop still triggers cliffAhead protection");

                                    // 1m obsidian pillar sidestep waypoint is not prematurely skipped by advanceRouteIndex
                                    Map<BlockPos, BlockState> sidestepBlocks = new HashMap<>();
                                    for (int sx = -2; sx <= 2; sx++) {
                                        for (int sz = -1; sz <= 4; sz++) {
                                            sidestepBlocks.put(new BlockPos(sx, 63, sz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    for (int py = 64; py <= 66; py++) {
                                        sidestepBlocks.put(new BlockPos(0, py, 1), Blocks.STONE.defaultBlockState());
                                    }
                                    level.blocks = sidestepBlocks;
                                    Object v30Adapter = v8AdapterCtor.newInstance(v30Ctrl, client);
                                    var v30Actions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v30Adapter;
                                    var advRouteMethod = v30Adapter.getClass().getDeclaredMethod("advanceRouteIndex");
                                    advRouteMethod.setAccessible(true);
                                    field(ZealotFarmController.class, "route").set(v30Ctrl, List.of(
                                            new BlockPos(0, 64, 0), new BlockPos(1, 64, 0), new BlockPos(0, 64, 2)));
                                    field(ZealotFarmController.class, "routeIndex").setInt(v30Ctrl, 1);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    advRouteMethod.invoke(v30Adapter);
                                    int keptRouteIndex = field(ZealotFarmController.class, "routeIndex").getInt(v30Ctrl);
                                    require(keptRouteIndex == 1,
                                            "V30 advanceRouteIndex preserves 1.0m sidestep waypoint around obsidian pillar: idx=" + keptRouteIndex);

                                    // Laser Phase blocked by wall suppresses SOUL_WHIP and triggers strafe recovery in STAND_AND_JUMP
                                    Map<BlockPos, BlockState> whipWallBlocks = new HashMap<>();
                                    for (int wx = -4; wx <= 4; wx++) {
                                        for (int wz = -2; wz <= 6; wz++) {
                                            whipWallBlocks.put(new BlockPos(wx, 63, wz), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    for (int wx = -1; wx <= 1; wx++) {
                                        for (int wy = 64; wy <= 66; wy++) {
                                            whipWallBlocks.put(new BlockPos(wx, wy, 2), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    level.blocks = whipWallBlocks;
                                    level.flatTerrain = false;
                                    level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 4.5));
                                    player.setYRot(0.0f);
                                    player.setXRot(0.0f);
                                    boolean prev30Whip = cfg.useSoulWhipInLaser;
                                    ModConfig.RadiationDodgeMode prev30Rad = cfg.radiationDodgeMode;
                                    try {
                                        cfg.radiationDodgeMode = ModConfig.RadiationDodgeMode.STAND_AND_JUMP;
                                        cfg.useSoulWhipInLaser = true;
                                        Object v30Combat = field(ZealotFarmController.class, "combat").get(v30Ctrl);
                                        field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                                .set(v30Combat, local.voidgloom.combat.VoidgloomStateMachine.State.RADIATION_DEFENSE);
                                        field(ZealotFarmController.class, "target").set(v30Ctrl, v22Own);
                                        field(ZealotFarmController.class, "farmTarget").set(v30Ctrl, null);
                                        field(ZealotFarmController.class, "lastUseTick").setLong(v30Ctrl, -1L);
                                        boolean whipBlockedUse = v30Actions.use(SurvivalController.Item.SOUL_WHIP);
                                        options.keyLeft.setDown(false);
                                        options.keyRight.setDown(false);
                                        v30Actions.move(false, false, false, false);
                                        require(!whipBlockedUse && (options.keyLeft.isDown() || options.keyRight.isDown()),
                                                "V30 Occluded Laser Phase blocks Soul Whip and strafes around wall in STAND_AND_JUMP");
                                    } finally {
                                        cfg.useSoulWhipInLaser = prev30Whip;
                                        cfg.radiationDodgeMode = prev30Rad;
                                        level.blocks = new HashMap<>();
                                        level.flatTerrain = true;
                                        player.setYRot(0.0f);
                                        player.setXRot(0.0f);
                                        ZealotFarmController.stop(client);
                                    }

                                    // V31: Obsidian pillar touching BEACON never passes clearSight/aimReady; adjacent floor bypass works; close laser glyph never detours 180 deg backwards; failed warp backoff
                                    Map<BlockPos, BlockState> v31Blocks = new HashMap<>();
                                    for (int x = -5; x <= 5; x++) {
                                        for (int z = -4; z <= 12; z++) {
                                            v31Blocks.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
                                        }
                                    }
                                    for (int py = 64; py <= 70; py++) {
                                        v31Blocks.put(new BlockPos(0, py, 9), Blocks.OBSIDIAN.defaultBlockState());
                                    }
                                    v31Blocks.put(new BlockPos(0, 64, 10), Blocks.BEACON.defaultBlockState());
                                    level.blocks = v31Blocks;
                                    level.flatTerrain = false;
                                    level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                    field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                    field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                    player.setYRot(0.0f);
                                    player.setXRot(5.0f);
                                    require(ZealotFarmController.start(client, Path.of("absent-engine.properties")), "Start for V31");
                                    Object v31Ctrl = field(ZealotFarmController.class, "run").get(null);
                                    Object v31Combat = field(ZealotFarmController.class, "combat").get(v31Ctrl);
                                    Object v31AdapterObj = v8AdapterCtor.newInstance(v31Ctrl, client);
                                    var v31GlyphActions = (local.voidgloom.combat.YangGlyphNavigator.Actions) v31AdapterObj;
                                    var v31PathActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) v31AdapterObj;
                                    try {
                                        field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                                .set(v31Combat, local.voidgloom.combat.VoidgloomStateMachine.State.GLYPH_EVASION);
                                        field(ZealotFarmController.class, "target").set(v31Ctrl, v22Own);
                                        field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, null);
                                        field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 50L);
                                        var v31ClearSightMethod = ZealotFarmController.class.getDeclaredMethod("clearSight", Vec3.class);
                                        v31ClearSightMethod.setAccessible(true);
                                        var landableMethod = ZealotFarmController.class.getDeclaredMethod("isEtherwarpLandableBlock", BlockPos.class);
                                        landableMethod.setAccessible(true);
                                        boolean pillarBlockedSight = !(boolean) v31ClearSightMethod.invoke(v31Ctrl, new Vec3(0.5, 64.5, 10.5));
                                        boolean pillarBlockedAimReady = !v31GlyphActions.glyphWarpAimReady(
                                                new local.voidgloom.core.Frame.Position(0.5, 64.38, 10.5), 0.5);
                                        require(pillarBlockedSight && pillarBlockedAimReady,
                                                "V31-A Obsidian pillar touching BEACON never passes clearSight or glyphWarpAimReady: sightClear="
                                                        + !pillarBlockedSight + ", aimReady=" + !pillarBlockedAimReady);
                                        var bypassTarget = v31GlyphActions.resolveGlyphWarpTarget(
                                                new local.voidgloom.core.Frame.Position(0.5, 64.5, 10.5));
                                        require(bypassTarget != null,
                                                "V31-A resolveGlyphWarpTarget selects visible adjacent standable floor block when BEACON is behind pillar");
                                        BlockPos bypassFloor = BlockPos.containing(bypassTarget.x(), bypassTarget.y(), bypassTarget.z());
                                        boolean bypassLandable = (boolean) landableMethod.invoke(v31Ctrl, bypassFloor);
                                        require(bypassLandable && Math.abs(bypassFloor.getX()) >= 1,
                                                "V31-A Bypass target lands on open adjacent floor instead of pillar: floor=" + bypassFloor);
                                        Vec3 sEye31 = new Vec3(0.5, 65.27, 0.5);
                                        Vec3 bDiff31 = new Vec3(bypassTarget.x(), bypassTarget.y(), bypassTarget.z()).subtract(sEye31);
                                        float bYaw31 = (float) (Math.toDegrees(Math.atan2(bDiff31.z, bDiff31.x)) - 90.0);
                                        float bPitch31 = (float) -Math.toDegrees(Math.atan2(bDiff31.y, bDiff31.horizontalDistance()));
                                        player.setYRot(bYaw31);
                                        player.setXRot(bPitch31);
                                        require(v31GlyphActions.glyphWarpAimReady(bypassTarget, 0.0),
                                                "V31-A Aiming at adjacent floor bypass block passes glyphWarpAimReady immediately");

                                        // V31-B: Close occluded glyph (~5m) during sweeping laser never detours 180 deg backwards
                                        v31Blocks.remove(new BlockPos(0, 64, 10));
                                        for (int py = 64; py <= 70; py++) {
                                            v31Blocks.remove(new BlockPos(0, py, 9));
                                        }
                                        v31Blocks.put(new BlockPos(0, 64, 2), Blocks.OBSIDIAN.defaultBlockState());
                                        v31Blocks.put(new BlockPos(0, 65, 2), Blocks.OBSIDIAN.defaultBlockState());
                                        v31Blocks.put(new BlockPos(0, 64, 5), Blocks.BEACON.defaultBlockState());
                                        field(Entity.class, "position").set(v22Own, new Vec3(-4.0, 64.0, 2.0));
                                        field(Entity.class, "blockPosition").set(v22Own, new BlockPos(-4, 64, 2));
                                        field(ZealotFarmController.class, "liveLaserBeams").set(null, List.of(
                                                new local.voidgloom.combat.LaserDodgeCalculator.BeamSegment(
                                                        UUID.randomUUID(),
                                                        new local.voidgloom.core.Frame.Position(-4.0, 65.0, 3.0),
                                                        new local.voidgloom.core.Frame.Position(4.0, 65.0, 3.0))));
                                        field(ZealotFarmController.class, "activeGlyphTicksRemaining").setLong(v31Ctrl, 35L);
                                        field(ZealotFarmController.class, "route").set(v31Ctrl, List.of());
                                        field(ZealotFarmController.class, "routeGoal").set(v31Ctrl, null);
                                        v31PathActions.pathTo(new local.voidgloom.core.Frame.Position(0.5, 64.5, 5.5));
                                        @SuppressWarnings("unchecked")
                                        List<BlockPos> v31Route = (List<BlockPos>) field(ZealotFarmController.class, "route").get(v31Ctrl);
                                        boolean anyBackwards = v31Route.stream().anyMatch(bp -> bp.getZ() < 0);
                                        require(!v31Route.isEmpty() && !anyBackwards,
                                                "V31-B Close glyph during laser phase detours locally forward instead of 180 deg backwards: " + v31Route);
                                        field(ZealotFarmController.class, "liveLaserBeams").set(null, List.of());

                                        // V31-C: Consecutive failed Etherwarps trigger backoff suppression & delegate to walking
                                        field(ZealotFarmController.class, "lastGlyphWarpSentTick").setLong(v31Ctrl, 100L);
                                        field(ZealotFarmController.class, "lastGlyphWarpSentOrigin").set(v31Ctrl, new Vec3(0.5, 64.0, 0.5));
                                        v31GlyphActions.isGlyphWarpInFlight(104L);
                                        field(ZealotFarmController.class, "lastGlyphWarpSentTick").setLong(v31Ctrl, 105L);
                                        field(ZealotFarmController.class, "lastGlyphWarpSentOrigin").set(v31Ctrl, new Vec3(0.5, 64.0, 0.5));
                                        v31GlyphActions.isGlyphWarpInFlight(109L);
                                        long suppressUntil = field(ZealotFarmController.class, "glyphWarpFailSuppressUntilTick").getLong(v31Ctrl);
                                        field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 110L);
                                        var suppressedTarget = v31GlyphActions.resolveGlyphWarpTarget(
                                                new local.voidgloom.core.Frame.Position(0.5, 64.5, 5.5));
                                        require(suppressUntil > 109L && suppressedTarget == null,
                                                "V31-C Consecutive failed Etherwarps trigger 14-tick suppression and fall back to A* pathing");

                                        // V32-B / V33 / V34: Vitality Florid + V32 terrain/laser/sampler checks + V34 anti-wall patrol, stair aim & Soulcry sync
                                        boolean prevV32Florid = cfg.useFlorid;
                                        boolean prevV33Wand = cfg.useWand;
                                        boolean prevV34Soulcry = cfg.useSoulcry;
                                        boolean prevV35Aote = cfg.useAote;
                                        boolean prevV36StopTp = cfg.stopOnWorldTeleport;
                                        boolean prevV36Macro = cfg.macroEnabled;
                                        ModConfig.SpawnAreaMode prevV36SpawnArea = cfg.spawnAreaMode;
                                        double prevV32Tether = cfg.overfluxTetherRadius;
                                        ItemStack prevSlot1Item33 = player.inventory.getItem(1);
                                        ItemStack prevSlot3Item34 = player.inventory.getItem(3);
                                        ItemStack prevSlot6Item35 = player.inventory.getItem(6);
                                        try {
                                            // V33-B1: Hypixel 26.2 PUA action bar parsing, unlimited Florid casts with Vitality,
                                            // Drain replenishment, "You do not have enough Vitality!" guard, and Wand reserve
                                            cfg.useFlorid = true;
                                            cfg.useWand = true;
                                            ItemStack v32Florid = new ItemStack(Items.GOLDEN_SWORD);
                                            v32Florid.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                                                    Component.literal("Heroic Florid Zombie Sword"));
                                            ItemStack v33Wand = new ItemStack(Items.STICK);
                                            v33Wand.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                                                    Component.literal("Wand of Atonement"));
                                            player.inventory.setItem(1, v33Wand);
                                            player.inventory.setItem(2, v32Florid);
                                            player.healthOverride = 100.0f;
                                            player.inventory.setSelectedSlot(3);
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, v22Own);
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 118L);
                                            ZealotFarmController.onActionBar(Component.literal(
                                                    "§c2,779/2,779\uE010   §a816\uE008   §4139/139\uE028   §b1,365/1,365\uE003"));
                                            require(field(ZealotFarmController.class, "actionBarHp").getInt(v31Ctrl) == 2779
                                                            && field(ZealotFarmController.class, "actionBarMaxHp").getInt(v31Ctrl) == 2779
                                                            && field(ZealotFarmController.class, "actionBarMana").getInt(v31Ctrl) == 1365
                                                            && field(ZealotFarmController.class, "actionBarVitality").getInt(v31Ctrl) == 139
                                                            && field(ZealotFarmController.class, "actionBarMaxVitality").getInt(v31Ctrl) == 139,
                                                    "V33-B1 Parses Hypixel 26.2 PUA HP/Vitality/Mana action bar accurately");

                                            for (int fUse = 0; fUse < 8; fUse++) {
                                                field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 120L + fUse * 2L);
                                                field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                                ZealotFarmController.onActionBar(Component.literal("§4139/139\uE028"));
                                                require(v31PathActions.use(SurvivalController.Item.FLORID),
                                                        "V33-B1 Florid cast #" + (fUse + 1) + " succeeds with NO 5-charge limit when Vitality permits");
                                            }

                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 200L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            ZealotFarmController.onActionBar(Component.literal("§430/139\uE028"));
                                            require(v31PathActions.use(SurvivalController.Item.FLORID),
                                                    "V33-B1 First Florid succeeds at 30/139 Vitality (costs 25 -> 5 remaining)");
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 201L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            player.inventory.setSelectedSlot(3);
                                            boolean floridNoVit = v31PathActions.use(SurvivalController.Item.FLORID);
                                            require(!floridNoVit && player.inventory.getSelectedSlot() == 3,
                                                    "V33-B1 Second Florid is blocked at ~5 Vitality without swapping off Katana slot 3");

                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 205L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            ZealotFarmController.onActionBar(Component.literal("§430/139\uE028"));
                                            require(v31PathActions.use(SurvivalController.Item.FLORID),
                                                    "V33-B1 Fresh 30/139 Vitality (from Drain) unlocks Florid immediately");

                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 207L);
                                            ZealotFarmController.onChatMessage("You do not have enough Vitality!");
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            player.inventory.setSelectedSlot(3);
                                            boolean floridChatBlocked = v31PathActions.use(SurvivalController.Item.FLORID);
                                            require(!floridChatBlocked && player.inventory.getSelectedSlot() == 3,
                                                    "V33-B1 'You do not have enough Vitality!' chat blocks Florid cleanly without slot swap");
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 209L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            ZealotFarmController.onActionBar(Component.literal("§440/139\uE028"));
                                            require(v31PathActions.use(SurvivalController.Item.FLORID),
                                                    "V33-B1 Recovery to 40/139 Vitality clears 'You do not have enough Vitality!' lock");

                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 220L);
                                            ZealotFarmController.onActionBar(Component.literal(
                                                    "§c2,779/2,779\uE010   §430/139\uE028   §b1,365/1,365\uE003"));
                                            player.healthOverride = 90.0f;
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            require(!v31PathActions.use(SurvivalController.Item.WAND),
                                                    "V33-B1 Wand preserves last 25 Vitality for emergency Florid at >=85% HP");
                                            player.healthOverride = 70.0f;
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            require(v31PathActions.use(SurvivalController.Item.WAND),
                                                    "V33-B1 Wand activates below 85% HP when >=25 Vitality is available");
                                            player.healthOverride = 100.0f;
                                            field(ZealotFarmController.class, "actionBarVitality").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "actionBarMaxVitality").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "lastActionBarVitalityTick").setLong(v31Ctrl, -1000L);
                                            field(ZealotFarmController.class, "pendingVitalityDeduction").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "lastVitalitySpendTick").setLong(v31Ctrl, -1000L);
                                            field(ZealotFarmController.class, "vitalityDepletedUntilTick").setLong(v31Ctrl, -1000L);

                                            // V32-B2: isClimbableStepAhead returns false on Blocks.BEACON
                                            Map<BlockPos, BlockState> stepBlocks32 = new HashMap<>();
                                            for (int sx = -2; sx <= 2; sx++) {
                                                for (int sz = -2; sz <= 4; sz++) {
                                                    stepBlocks32.put(new BlockPos(sx, 63, sz), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            stepBlocks32.put(new BlockPos(0, 64, 1), Blocks.STONE.defaultBlockState());
                                            level.blocks = stepBlocks32;
                                            level.flatTerrain = false;
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                            player.setYRot(0.0f);
                                            player.setXRot(0.0f);
                                            field(Entity.class, "onGround").setBoolean(player, true);
                                            player.horizontalCollision = true;
                                            var climbAheadMethod = ZealotFarmController.class.getDeclaredMethod(
                                                    "isClimbableStepAhead", boolean.class, boolean.class, boolean.class, boolean.class);
                                            climbAheadMethod.setAccessible(true);
                                            require((boolean) climbAheadMethod.invoke(v31Ctrl, true, false, false, false),
                                                    "V32-B2 Control: solid STONE step ahead triggers isClimbableStepAhead");
                                            stepBlocks32.put(new BlockPos(0, 64, 1), Blocks.BEACON.defaultBlockState());
                                            require(!(boolean) climbAheadMethod.invoke(v31Ctrl, true, false, false, false),
                                                    "V32-B2 Blocks.BEACON ahead never triggers isClimbableStepAhead jump overshoot");
                                            player.horizontalCollision = false;

                                            // V32-B3: ClientSampler 5-tick boss flicker preserves landings & 36-tick persistent flight times out
                                            var s32 = new ClientSampler();
                                            UUID sess32 = UUID.randomUUID();
                                            level.blocks = new HashMap<>();
                                            level.flatTerrain = true;
                                            v22Own.held = null;
                                            field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 4.5));
                                            field(Entity.class, "blockPosition").set(v22Own, new BlockPos(0, 64, 4));
                                            level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                            s32.sample(level, player, sess32, 1L, v22Own.getUUID());
                                            v22Own.held = Blocks.BEACON.defaultBlockState();
                                            s32.sample(level, player, sess32, 2L, v22Own.getUUID());
                                            v22Own.held = null;
                                            var throwStand32 = entity(TestStand.class, 0.5, 65.5);
                                            field(Entity.class, "position").set(throwStand32, new Vec3(0.5, 65.5, 5.5));
                                            throwStand32.helmet = new ItemStack(Items.BEACON);
                                            level.entities = List.of(v22Own, v22OwnOwner, v22OwnName, throwStand32);
                                            s32.sample(level, player, sess32, 3L, v22Own.getUUID());
                                            level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                            BlockPos landedPos32 = new BlockPos(0, 64, 6);
                                            level.blocks.put(landedPos32, Blocks.BEACON.defaultBlockState());
                                            var landedFrame32 = s32.sample(level, player, sess32, 4L, v22Own.getUUID());
                                            require(landedFrame32.signals().stream().anyMatch(s -> s.kind() == SignalKind.GLYPH_LANDED),
                                                    "V32-B3 Beacon placement emits GLYPH_LANDED");
                                            level.entities = List.of();
                                            for (long ft = 5L; ft <= 9L; ft++) {
                                                s32.sample(level, player, sess32, ft, v22Own.getUUID());
                                            }
                                            level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                            level.blocks.remove(landedPos32);
                                            var afterFlicker32 = s32.sample(level, player, sess32, 10L, v22Own.getUUID());
                                            require(afterFlicker32.signals().stream().anyMatch(s ->
                                                            s.kind() == SignalKind.GLYPH_MISSING || s.kind() == SignalKind.GLYPH_RESOLVED),
                                                    "V32-B3 5-tick boss flicker preserves active landing until beacon clears: signals="
                                                            + afterFlicker32.signals());
                                            v22Own.held = Blocks.BEACON.defaultBlockState();
                                            s32.sample(level, player, sess32, 11L, v22Own.getUUID());
                                            v22Own.held = null;
                                            var stuckStand32 = entity(TestStand.class, 0.5, 66.0);
                                            field(Entity.class, "position").set(stuckStand32, new Vec3(0.5, 66.0, 5.5));
                                            stuckStand32.helmet = new ItemStack(Items.BEACON);
                                            level.entities = List.of(v22Own, v22OwnOwner, v22OwnName, stuckStand32);
                                            boolean sawFlightTimeout32 = false;
                                            for (long ft = 12L; ft <= 52L; ft++) {
                                                var tf = s32.sample(level, player, sess32, ft, v22Own.getUUID());
                                                if (tf.signals().stream().anyMatch(s -> s.kind() == SignalKind.GLYPH_MISSING)) {
                                                    sawFlightTimeout32 = true;
                                                    break;
                                                }
                                            }
                                            require(sawFlightTimeout32,
                                                    "V32-B3 Persistent beacon-helmet stand times out stuck flight after 36 ticks instead of wedging");

                                            // V32-B4: scanForeignLaserThreat detects active Guardian beam on mounted foreign Seraph at player altitude
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                            field(ZealotFarmController.class, "lastGroundedPlayerY").setDouble(v31Ctrl, 64.0);
                                            field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 8.0));
                                            var foreignBoss32 = entity(TestBoss.class, 4.5, 64.0);
                                            field(Entity.class, "position").set(foreignBoss32, new Vec3(4.5, 64.0, 0.5));
                                            field(Entity.class, "dimensions").set(foreignBoss32, EntityDimensions.scalable(0.6f, 2.9f));
                                            var foreignMount32 = entity(TestStand.class, 4.5, 64.0);
                                            field(Entity.class, "position").set(foreignMount32, new Vec3(4.5, 64.0, 0.5));
                                            field(Entity.class, "vehicle").set(foreignBoss32, foreignMount32);
                                            var foreignGuardian32 = fixture(TestGuardian.class);
                                            field(Entity.class, "position").set(foreignGuardian32, new Vec3(-3.5, 64.0, 0.5));
                                            field(Entity.class, "dimensions").set(foreignGuardian32, EntityDimensions.scalable(0.85f, 0.85f));
                                            foreignGuardian32.attackTarget = foreignBoss32;
                                            level.entities = List.of(v22Own, foreignBoss32, foreignMount32, foreignGuardian32);
                                            var scanForeignMethod = ZealotFarmController.class.getDeclaredMethod("scanForeignLaserThreat", Entity.class);
                                            scanForeignMethod.setAccessible(true);
                                            boolean detectedForeignBeam = (boolean) scanForeignMethod.invoke(v31Ctrl, v22Own);
                                            @SuppressWarnings("unchecked")
                                            List<?> recordedForeignBeams = (List<?>) field(ZealotFarmController.class, "foreignLaserBeams").get(v31Ctrl);
                                            require(detectedForeignBeam && !recordedForeignBeams.isEmpty(),
                                                    "V32-B4 scanForeignLaserThreat detects mounted foreign Seraph beam across player: beams="
                                                            + recordedForeignBeams.size());
                                            field(ZealotFarmController.class, "foreignLaserBeams").set(v31Ctrl, List.of());

                                            // V32-B5: Overflux tether override allows approaching boss (>4.2m) outside orb radius
                                            level.blocks = new HashMap<>();
                                            level.flatTerrain = true;
                                            level.entities = List.of(v22Own, v22OwnOwner, v22OwnName);
                                            cfg.overfluxTetherRadius = 11.5;
                                            field(ZealotFarmController.class, "orbAnchorPos").set(v31Ctrl, new Vec3(0.5, 64.0, 0.5));
                                            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(v31Ctrl, 700L);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 520L);
                                            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                                    .set(v31Combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, v22Own);
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 11.0));
                                            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 11));
                                            player.setYRot(0.0f);
                                            player.setXRot(0.0f);
                                            field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 19.0));
                                            options.keyUp.setDown(false);
                                            v31PathActions.move(true, false, false, false);
                                            boolean orbRet32 = field(ZealotFarmController.class, "orbReturning").getBoolean(v31Ctrl);
                                            require(options.keyUp.isDown() && !orbRet32,
                                                    "V32-B5 Overflux tether override advances toward boss 8m away outside orb instead of freezing");
                                            field(ZealotFarmController.class, "orbAnchorPos").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(v31Ctrl, -1L);

                                            // V32-B6: Elevated solid 1x1 END_STONE pillar (onThinPerch == false) routes & steps off toward farm target
                                            Map<BlockPos, BlockState> elevBlocks32 = new HashMap<>();
                                            for (int ex = -5; ex <= 5; ex++) {
                                                for (int ez = -5; ez <= 5; ez++) {
                                                    elevBlocks32.put(new BlockPos(ex, 63, ez), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            for (int py = 64; py <= 68; py++) {
                                                elevBlocks32.put(new BlockPos(0, py, 0), Blocks.END_STONE.defaultBlockState());
                                            }
                                            level.blocks = elevBlocks32;
                                            level.flatTerrain = false;
                                            List<BlockPos> elevPath32 = LocalGridPathfinder.findPath(
                                                    level, new BlockPos(0, 69, 0), new BlockPos(4, 64, 0), 1, 480, false);
                                            require(!elevPath32.isEmpty() && elevPath32.getLast().getY() < 69,
                                                    "V32-B6 LocalGridPathfinder routes down from isolated 1x1 elevated solid pillar: path="
                                                            + elevPath32);

                                            var elevMob32 = entity(TestBoss.class, 4.5, 64.0);
                                            field(Entity.class, "position").set(elevMob32, new Vec3(4.5, 64.0, 0.5));
                                            field(Entity.class, "blockPosition").set(elevMob32, new BlockPos(4, 64, 0));
                                            field(Entity.class, "dimensions").set(elevMob32, EntityDimensions.scalable(0.6f, 2.9f));
                                            elevMob32.customName = Component.literal("[Lv85] Voidling Fanatic 750k❤");
                                            level.entities = List.of(elevMob32);
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 69.0, 0.5));
                                            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 69, 0));
                                            field(Entity.class, "onGround").setBoolean(player, true);
                                            player.setYRot(-90.0f);
                                            player.setXRot(0.0f);
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, elevMob32.getUUID());
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, elevMob32);
                                            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                                    .set(v31Combat, local.voidgloom.combat.VoidgloomStateMachine.State.WAIT);
                                            var thinPerchMethod = ZealotFarmController.class.getDeclaredMethod("isStandingOnThinPerch");
                                            thinPerchMethod.setAccessible(true);
                                            var elevPerchMethod = ZealotFarmController.class.getDeclaredMethod("isStandingOnElevatedPerch");
                                            elevPerchMethod.setAccessible(true);
                                            require(!(boolean) thinPerchMethod.invoke(v31Ctrl)
                                                            && (boolean) elevPerchMethod.invoke(v31Ctrl),
                                                    "V32-B6 Solid 1x1 pillar registers isStandingOnElevatedPerch=true and isStandingOnThinPerch=false");
                                            options.keyUp.setDown(false);
                                            options.keyDown.setDown(false);
                                            options.keyLeft.setDown(false);
                                            options.keyRight.setDown(false);
                                            options.keyShift.setDown(false);
                                            v31PathActions.move(true, false, false, false);
                                            require((options.keyUp.isDown() || options.keyLeft.isDown() || options.keyRight.isDown())
                                                            && !options.keyShift.isDown(),
                                                    "V32-B6 Solid elevated block moves off perch toward farm target without Shift freeze");

                                            // V34-A: Patrol never picks unreachable rooms behind walls or builds through-wall breadcrumbs
                                            Map<BlockPos, BlockState> wallRoomBlocks34 = new HashMap<>();
                                            for (int rx = -4; rx <= 4; rx++) {
                                                for (int rz = -4; rz <= 12; rz++) {
                                                    wallRoomBlocks34.put(new BlockPos(rx, 63, rz), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            for (int wy = 64; wy <= 67; wy++) {
                                                for (int wx = -4; wx <= 4; wx++) {
                                                    wallRoomBlocks34.put(new BlockPos(wx, wy, -4), Blocks.STONE.defaultBlockState());
                                                    wallRoomBlocks34.put(new BlockPos(wx, wy, 4), Blocks.STONE.defaultBlockState());
                                                }
                                                for (int wz = -4; wz <= 4; wz++) {
                                                    wallRoomBlocks34.put(new BlockPos(-4, wy, wz), Blocks.STONE.defaultBlockState());
                                                    wallRoomBlocks34.put(new BlockPos(4, wy, wz), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            level.blocks = wallRoomBlocks34;
                                            level.flatTerrain = false;
                                            level.entities = List.of();
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, null);
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                            field(Entity.class, "onGround").setBoolean(player, true);
                                            field(ZealotFarmController.class, "patrolGoal").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "route").set(v31Ctrl, List.of());
                                            field(ZealotFarmController.class, "routeGoal").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 300L);
                                            var v34PatrolMethod = ZealotFarmController.class.getDeclaredMethod(
                                                    "patrolAroundAnchor", Minecraft.class, v31PathActions.getClass());
                                            v34PatrolMethod.setAccessible(true);
                                            v34PatrolMethod.invoke(v31Ctrl, client, v31PathActions);
                                            BlockPos chosenPatrol34 = (BlockPos) field(ZealotFarmController.class, "patrolGoal").get(v31Ctrl);
                                            @SuppressWarnings("unchecked")
                                            List<BlockPos> patrolRoute34 = (List<BlockPos>) field(ZealotFarmController.class, "route").get(v31Ctrl);
                                            boolean patrolInUnreachableRoom = chosenPatrol34 != null && chosenPatrol34.getZ() >= 4;
                                            boolean routeCrossedWall = patrolRoute34.stream().anyMatch(bp -> bp.getZ() >= 4);
                                            require(!patrolInUnreachableRoom && !routeCrossedWall,
                                                    "V34-A Patrol never targets unreachable room behind wall or routes through walls: goal="
                                                            + chosenPatrol34 + ", route=" + patrolRoute34);
                                            var v34PathToNear = v31PathActions.getClass().getDeclaredMethod(
                                                    "pathToNear", local.voidgloom.core.Frame.Position.class, int.class, boolean.class, boolean.class);
                                            v34PathToNear.setAccessible(true);
                                            field(ZealotFarmController.class, "patrolGoal").set(v31Ctrl, new BlockPos(0, 64, 9));
                                            field(ZealotFarmController.class, "route").set(v31Ctrl, List.of());
                                            field(ZealotFarmController.class, "routeGoal").set(v31Ctrl, null);
                                            v34PathToNear.invoke(v31Ctrl == null ? null : v31PathActions,
                                                    new local.voidgloom.core.Frame.Position(0.5, 64.0, 9.5), 2, false, false);
                                            BlockPos clearedPatrol34 = (BlockPos) field(ZealotFarmController.class, "patrolGoal").get(v31Ctrl);
                                            @SuppressWarnings("unchecked")
                                            List<BlockPos> blockedRoute34 = (List<BlockPos>) field(ZealotFarmController.class, "route").get(v31Ctrl);
                                            require(clearedPatrol34 == null && blockedRoute34.isEmpty(),
                                                    "V34-A Blocked patrol goal behind wall cancels instead of creating straightLineBreadcrumbs: goal="
                                                            + clearedPatrol34 + ", route=" + blockedRoute34);

                                            // V34-B: Stair groundedStart snaps upward onto stair tread, diagonal drop blocks head corner clip,
                                            // passed-waypoint skips cleanly, and routeLookTarget looks smoothly up stairs without heel-spin
                                            Map<BlockPos, BlockState> stairBlocks34 = new HashMap<>();
                                            for (int sx = -2; sx <= 2; sx++) {
                                                for (int sz = -2; sz <= 6; sz++) {
                                                    stairBlocks34.put(new BlockPos(sx, 60, sz), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            stairBlocks34.put(new BlockPos(0, 63, 0), Blocks.STONE.defaultBlockState());
                                            stairBlocks34.put(new BlockPos(0, 64, 1), Blocks.STONE_BRICK_STAIRS.defaultBlockState());
                                            stairBlocks34.put(new BlockPos(0, 65, 2), Blocks.STONE_BRICK_STAIRS.defaultBlockState());
                                            stairBlocks34.put(new BlockPos(1, 65, 2), Blocks.STONE.defaultBlockState());
                                            stairBlocks34.put(new BlockPos(1, 66, 3), Blocks.STONE_BRICK_STAIRS.defaultBlockState());
                                            stairBlocks34.put(new BlockPos(1, 67, 4), Blocks.STONE.defaultBlockState());
                                            level.blocks = stairBlocks34;
                                            level.flatTerrain = false;
                                            BlockPos snappedStair = LocalGridPathfinder.groundedStart(level, new BlockPos(0, 64, 1));
                                            require(snappedStair.equals(new BlockPos(0, 65, 1)),
                                                    "V34-B groundedStart snaps upward onto stair top (0,65,1) instead of hollow floor below: " + snappedStair);

                                            List<BlockPos> zigStairRoute = List.of(
                                                    new BlockPos(0, 64, 0),
                                                    new BlockPos(0, 65, 1),
                                                    new BlockPos(0, 66, 2),
                                                    new BlockPos(1, 66, 2),
                                                    new BlockPos(1, 67, 3),
                                                    new BlockPos(1, 68, 4));
                                            field(ZealotFarmController.class, "route").set(v31Ctrl, zigStairRoute);
                                            field(ZealotFarmController.class, "routeIndex").setInt(v31Ctrl, 1);
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 65.2, 1.35));
                                            var advRouteMethod34 = v31PathActions.getClass().getDeclaredMethod("advanceRouteIndex");
                                            advRouteMethod34.setAccessible(true);
                                            advRouteMethod34.invoke(v31PathActions);
                                            int advancedIdx34 = field(ZealotFarmController.class, "routeIndex").getInt(v31Ctrl);
                                            var lookTargetMethod34 = v31PathActions.getClass().getDeclaredMethod("routeLookTarget", Vec3.class);
                                            lookTargetMethod34.setAccessible(true);
                                            Vec3 stairAim34 = (Vec3) lookTargetMethod34.invoke(v31PathActions, new Vec3(1.5, 68.5, 4.5));
                                            double lookDist34 = Math.hypot(stairAim34.x - player.getX(), stairAim34.z - player.getZ());
                                            require(advancedIdx34 >= 2 && lookDist34 >= 1.8,
                                                    "V34-B Stair passed-waypoint advances & smooth lookahead looks >=1.8m forward instead of heel spin: idx="
                                                            + advancedIdx34 + ", dist=" + lookDist34);

                                            Map<BlockPos, BlockState> cornerClipBlocks = new HashMap<>();
                                            for (int cx = -1; cx <= 2; cx++) {
                                                for (int cz = -1; cz <= 2; cz++) {
                                                    cornerClipBlocks.put(new BlockPos(cx, 63, cz), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            cornerClipBlocks.put(new BlockPos(0, 64, 0), Blocks.STONE.defaultBlockState());
                                            cornerClipBlocks.put(new BlockPos(1, 66, 0), Blocks.STONE.defaultBlockState());
                                            cornerClipBlocks.put(new BlockPos(0, 66, 1), Blocks.STONE.defaultBlockState());
                                            level.blocks = cornerClipBlocks;
                                            List<BlockPos> cornerDropPath = LocalGridPathfinder.findPath(
                                                    level, new BlockPos(0, 65, 0), new BlockPos(1, 64, 1), 0, 200, false);
                                            require(cornerDropPath.size() > 2,
                                                    "V34-B Diagonal drop refuses to clip through head-height wall corners: path=" + cornerDropPath);

                                            // V34-C: Soulcry clock sync, dropped packet auto-retry, Golden Sword & (Soulcry) detection, and mana gate
                                            level.blocks = new HashMap<>();
                                            level.flatTerrain = true;
                                            cfg.useSoulcry = true;
                                            ItemStack v34DiamondKatana = new ItemStack(Items.DIAMOND_SWORD);
                                            v34DiamondKatana.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                                                    Component.literal("Atomsplit Katana"));
                                            player.inventory.setItem(3, v34DiamondKatana);
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, v22Own);
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, null);
                                            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                                    .set(v31Combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);

                                            // 1. Clock desync: controller tick = 50_000 vs view.tick = 120 -> reschedule lands near ~156L, not 50_036L
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 50_000L);
                                            field(ZealotFarmController.class, "combatClockOffset").setLong(v31Ctrl, 120L - 50_000L);
                                            field(ZealotFarmController.class, "hasCombatClock").setBoolean(v31Ctrl, true);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            require(v31PathActions.use(SurvivalController.Item.KATANA), "V34-C Casts KATANA under clock offset");
                                            ZealotFarmController.onChatMessage("This ability is on cooldown for 2s.");
                                            long nextScDesync = field(local.voidgloom.combat.VoidgloomStateMachine.class, "nextSoulcry")
                                                    .getLong(v31Combat);
                                            require(nextScDesync >= 140L && nextScDesync <= 170L,
                                                    "V34-C Cooldown reschedule uses combat clock (~156L) instead of controller tick (50036L): next="
                                                            + nextScDesync);

                                            // 2. Dropped Soulcry cast (stays DIAMOND_SWORD after 10 ticks) auto-reschedules retry
                                            field(ZealotFarmController.class, "combatClockOffset").setLong(v31Ctrl, 0L);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 100L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            var syncScMethod = ZealotFarmController.class.getDeclaredMethod("syncSoulcryState", long.class);
                                            syncScMethod.setAccessible(true);
                                            ZealotFarmController.onActionBar(Component.literal("§c2,779/2,779\uE010   §b1,365/1,365\uE003"));
                                            syncScMethod.invoke(v31Ctrl, 100L);
                                            require(v31PathActions.use(SurvivalController.Item.KATANA), "V34-C Fires KATANA attempt at tick 100");
                                            ((local.voidgloom.combat.VoidgloomStateMachine) v31Combat).rescheduleSoulcry(180L);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 110L);
                                            syncScMethod.invoke(v31Ctrl, 110L);
                                            long nextScRetry = field(local.voidgloom.combat.VoidgloomStateMachine.class, "nextSoulcry")
                                                    .getLong(v31Combat);
                                            require(nextScRetry <= 112L,
                                                    "V34-C Unconfirmed Soulcry auto-retries within 10 ticks instead of waiting 80t: next="
                                                            + nextScRetry);

                                            // 3. GOLDEN_SWORD detects live Soulcry active & reverting to DIAMOND_SWORD unlocks recast immediately
                                            ItemStack v34GoldKatana = new ItemStack(Items.GOLDEN_SWORD);
                                            v34GoldKatana.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                                                    Component.literal("Atomsplit Katana"));
                                            player.inventory.setItem(3, v34GoldKatana);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 112L);
                                            syncScMethod.invoke(v31Ctrl, 112L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            require(!v31PathActions.use(SurvivalController.Item.KATANA),
                                                    "V34-C Skips redundant KATANA right-click while Sword is GOLDEN_SWORD (Soulcry active)");
                                            player.inventory.setItem(3, v34DiamondKatana);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 130L);
                                            syncScMethod.invoke(v31Ctrl, 130L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            require(field(local.voidgloom.combat.VoidgloomStateMachine.class, "nextSoulcry")
                                                            .getLong(v31Combat) <= 130L
                                                            && v31PathActions.use(SurvivalController.Item.KATANA),
                                                    "V34-C Reverting from GOLDEN_SWORD to DIAMOND_SWORD unlocks immediate Soulcry recast");

                                            // 4. Action bar "(Soulcry)" confirms active & low Mana (<180) blocks wasteful swap
                                            ZealotFarmController.onActionBar(Component.literal("§b-180 Mana (Soulcry)"));
                                            long scBarNext = field(local.voidgloom.combat.VoidgloomStateMachine.class, "nextSoulcry")
                                                    .getLong(v31Combat);
                                            require(field(ZealotFarmController.class, "pendingSoulcryAttemptTick").getLong(v31Ctrl) < 0L
                                                            && scBarNext >= 205L,
                                                    "V34-C Action bar (Soulcry) confirms Soulcry activation cleanly: next=" + scBarNext);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 160L);
                                            ZealotFarmController.onActionBar(Component.literal("§b100/1,365\uE003"));
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            require(!v31PathActions.use(SurvivalController.Item.KATANA),
                                                    "V34-C Low mana (<180) avoids wasted KATANA swap");

                                            // V35-A: Elevated target prioritizes real walkable stairs first; otherwise uses AOTV
                                            // (Etherwarp with Shift or upward Instant Transmission without Etherwarp)
                                            Map<BlockPos, BlockState> elevBlocks35 = new HashMap<>();
                                            for (int x = -2; x <= 12; x++) {
                                                for (int z = -2; z <= 10; z++) {
                                                    elevBlocks35.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            for (int x = -2; x <= 11; x++) {
                                                for (int z = 5; z <= 10; z++) {
                                                    elevBlocks35.put(new BlockPos(x, 68, z), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            for (int x = -2; x <= 8; x++) {
                                                for (int wy = 64; wy <= 68; wy++) {
                                                    elevBlocks35.put(new BlockPos(x, wy, 4), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            // Real walkable staircase off to the side at x = 10
                                            elevBlocks35.put(new BlockPos(10, 64, 1), Blocks.STONE.defaultBlockState());
                                            elevBlocks35.put(new BlockPos(10, 65, 2), Blocks.STONE.defaultBlockState());
                                            elevBlocks35.put(new BlockPos(10, 66, 3), Blocks.STONE.defaultBlockState());
                                            elevBlocks35.put(new BlockPos(10, 67, 4), Blocks.STONE.defaultBlockState());
                                            level.blocks = elevBlocks35;
                                            level.flatTerrain = false;

                                            var elevMob35 = entity(TestBoss.class, 0.5, 69.0);
                                            field(Entity.class, "position").set(elevMob35, new Vec3(0.5, 69.0, 6.5));
                                            field(Entity.class, "blockPosition").set(elevMob35, new BlockPos(0, 69, 6));
                                            field(Entity.class, "dimensions").set(elevMob35, EntityDimensions.scalable(0.6f, 2.9f));
                                            level.entities = List.of(elevMob35, v22Own);

                                            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                            field(Entity.class, "onGround").setBoolean(player, true);
                                            player.setYRot(0.0f);
                                            player.setXRot(0.0f);
                                            cfg.useAote = false;
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, elevMob35.getUUID());
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, elevMob35);
                                            field(ZealotFarmController.class, "route").set(v31Ctrl, List.of());
                                            field(ZealotFarmController.class, "routeGoal").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "nextRoute").setLong(v31Ctrl, 0L);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 300L);
                                            var v35PathToNear = v31PathActions.getClass().getDeclaredMethod(
                                                    "pathToNear", local.voidgloom.core.Frame.Position.class, int.class, boolean.class, boolean.class);
                                            v35PathToNear.setAccessible(true);
                                            v35PathToNear.invoke(v31PathActions,
                                                    new local.voidgloom.core.Frame.Position(0.5, 69.0, 6.5), 2, false, false);
                                            @SuppressWarnings("unchecked")
                                            List<BlockPos> stairClimbRoute35 = (List<BlockPos>) field(ZealotFarmController.class, "route").get(v31Ctrl);
                                            require(!stairClimbRoute35.isEmpty() && stairClimbRoute35.getLast().getY() >= 68,
                                                    "V35-A Side stairs up to elevated target are chosen instead of dead-end wall base: route="
                                                            + stairClimbRoute35);

                                            // 2. Seal off the side stairs so only AOTV can reach the elevated ledge -> Etherwarp AOTV
                                            for (int x = 9; x <= 12; x++) {
                                                for (int wy = 64; wy <= 68; wy++) {
                                                    elevBlocks35.put(new BlockPos(x, wy, 4), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            ItemStack ewAotv35 = new ItemStack(Items.DIAMOND_SHOVEL);
                                            ewAotv35.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                                                    Component.literal("Aspect of the Void"));
                                            CompoundTag ewTag35 = new CompoundTag();
                                            ewTag35.putString("id", "ASPECT_OF_THE_VOID");
                                            ewTag35.putByte("ethermerge", (byte) 1);
                                            ewAotv35.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, CustomData.of(ewTag35));
                                            player.inventory.setItem(6, ewAotv35);
                                            cfg.useAote = true;
                                            field(ZealotFarmController.class, "route").set(v31Ctrl, List.of());
                                            field(ZealotFarmController.class, "routeGoal").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "nextRoute").setLong(v31Ctrl, 0L);
                                            field(ZealotFarmController.class, "nextTeleport").setLong(v31Ctrl, 0L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            field(ZealotFarmController.class, "farmWarpsForTarget").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "fdSneaking").setBoolean(v31Ctrl, false);
                                            field(ZealotFarmController.class, "elevationShiftPrimedTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "elevationWarpArmUntilTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastElevationWarpSentTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastElevationWarpSentOrigin").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "elevationEtherwarpFailedUntilTick").setLong(v31Ctrl, -100L);
                                            options.keyShift.setDown(false);
                                            player.setYRot(0.0f);
                                            player.setXRot(-35.0f);
                                            int ewUsesBefore35 = v8GameMode.uses;
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 310L);
                                            v35PathToNear.invoke(v31PathActions,
                                                    new local.voidgloom.core.Frame.Position(0.5, 69.0, 6.5), 2, false, false);
                                            require(options.keyShift.isDown() && v8GameMode.uses == ewUsesBefore35,
                                                    "V35-A Elevation Etherwarp tick 1 primes Shift before teleporting");
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 311L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            v35PathToNear.invoke(v31PathActions,
                                                    new local.voidgloom.core.Frame.Position(0.5, 69.0, 6.5), 2, false, false);
                                            require(v8GameMode.uses == ewUsesBefore35 + 1 && v8GameMode.useSlot == 6
                                                            && options.keyShift.isDown(),
                                                    "V35-A Elevation Etherwarp tick 2 executes Shift+Right-Click up to ledge");

                                            // 3. Plain AOTE (no Etherwarp) uses upward Instant Transmission without Shift
                                            ItemStack plainAote35 = new ItemStack(Items.DIAMOND_SHOVEL);
                                            plainAote35.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                                                    Component.literal("Aspect of the End"));
                                            CompoundTag plainTag35 = new CompoundTag();
                                            plainTag35.putString("id", "ASPECT_OF_THE_END");
                                            plainAote35.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, CustomData.of(plainTag35));
                                            player.inventory.setItem(6, plainAote35);
                                            field(ZealotFarmController.class, "nextTeleport").setLong(v31Ctrl, 0L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            field(ZealotFarmController.class, "farmWarpsForTarget").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "elevationShiftPrimedTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "elevationWarpArmUntilTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastElevationWarpSentTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastElevationWarpSentOrigin").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "fdSneaking").setBoolean(v31Ctrl, true);
                                            options.keyShift.setDown(true);
                                            player.setYRot(0.0f);
                                            player.setXRot(-46.0f);
                                            int itUsesBefore35 = v8GameMode.uses;
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 315L);
                                            v35PathToNear.invoke(v31PathActions,
                                                    new local.voidgloom.core.Frame.Position(0.5, 69.0, 6.5), 2, false, false);
                                            require(v8GameMode.uses == itUsesBefore35 + 1 && v8GameMode.useSlot == 6
                                                            && !options.keyShift.isDown(),
                                                    "V35-A Plain AOTE (no Etherwarp) unsneaks and performs upward Instant Transmission");

                                            // 4. Boss above player in DPS_ENGAGE uses elevation Etherwarp AOTV to reach high boss
                                            player.inventory.setItem(6, ewAotv35);
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, v22Own);
                                            field(Entity.class, "position").set(v22Own, new Vec3(0.5, 69.0, 6.5));
                                            field(Entity.class, "blockPosition").set(v22Own, new BlockPos(0, 69, 6));
                                            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                                                    .set(v31Combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
                                            field(ZealotFarmController.class, "route").set(v31Ctrl, List.of());
                                            field(ZealotFarmController.class, "routeGoal").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "nextTeleport").setLong(v31Ctrl, 0L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            field(ZealotFarmController.class, "elevationShiftPrimedTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "elevationWarpArmUntilTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastElevationWarpSentTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastElevationWarpSentOrigin").set(v31Ctrl, null);
                                            options.keyShift.setDown(false);
                                            player.setYRot(0.0f);
                                            player.setXRot(-35.0f);
                                            int bossEwBefore35 = v8GameMode.uses;
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 320L);
                                            v31PathActions.pathTo(new local.voidgloom.core.Frame.Position(0.5, 69.0, 6.5));
                                            require(options.keyShift.isDown() && v8GameMode.uses == bossEwBefore35,
                                                    "V35-A Boss above player in DPS_ENGAGE tick 1 primes Shift for elevation Etherwarp");
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 321L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            v31PathActions.pathTo(new local.voidgloom.core.Frame.Position(0.5, 69.0, 6.5));
                                            require(v8GameMode.uses == bossEwBefore35 + 1 && v8GameMode.useSlot == 6
                                                            && options.keyShift.isDown(),
                                                    "V35-A Boss above player in DPS_ENGAGE tick 2 fires elevation Etherwarp");

                                            // V35-B: Player above boss on solid lower floor descends cleanly without inland push/Shift freeze;
                                            // true void below still blocks stepping forward.
                                            Map<BlockPos, BlockState> dropBlocks35 = new HashMap<>();
                                            for (int x = -4; x <= 4; x++) {
                                                for (int z = -4; z <= 8; z++) {
                                                    dropBlocks35.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
                                                }
                                                for (int z = -4; z <= 2; z++) {
                                                    dropBlocks35.put(new BlockPos(x, 69, z), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            level.blocks = dropBlocks35;
                                            level.flatTerrain = false;
                                            level.entities = List.of(v22Own);
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, v22Own);
                                            field(ZealotFarmController.class, "route").set(v31Ctrl, List.of());
                                            field(ZealotFarmController.class, "routeGoal").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "orbAnchorPos").set(v31Ctrl, new Vec3(0.5, 70.0, -2.0));
                                            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(v31Ctrl, 1000L);
                                            field(ZealotFarmController.class, "arenaEscapeMode").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "arenaEscapeTarget").set(v31Ctrl, null);
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 70.0, 1.5));
                                            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 70, 1));
                                            field(Entity.class, "onGround").setBoolean(player, true);
                                            field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 3.5));
                                            field(Entity.class, "blockPosition").set(v22Own, new BlockPos(0, 64, 3));
                                            player.setYRot(0.0f);
                                            player.setXRot(45.0f);
                                            field(ZealotFarmController.class, "fdSneaking").setBoolean(v31Ctrl, true);
                                            options.keyShift.setDown(true);
                                            options.keyUp.setDown(false);
                                            options.keyDown.setDown(false);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 330L);
                                            v31PathActions.move(true, false, false, false);
                                            require(options.keyUp.isDown() && !options.keyDown.isDown() && !options.keyShift.isDown(),
                                                    "V35-B Player above boss on solid lower floor steps forward off ledge without inland retreat or Shift freeze");

                                            List<BlockPos> dropPath35 = LocalGridPathfinder.findPath(
                                                    level, new BlockPos(0, 70, -3), new BlockPos(0, 64, 5), 1, 1400, false);
                                            require(!dropPath35.isEmpty() && dropPath35.getLast().getY() <= 65,
                                                    "V35-B LocalGridPathfinder plans full descent down 6-block ledge to solid boss floor: path="
                                                            + dropPath35);

                                            // Remove lower floor beneath z >= 3 -> true void must still stop forward movement
                                            for (int x = -4; x <= 4; x++) {
                                                for (int z = 3; z <= 8; z++) {
                                                    dropBlocks35.remove(new BlockPos(x, 63, z));
                                                }
                                            }
                                            options.keyUp.setDown(false);
                                            options.keyDown.setDown(false);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 331L);
                                            v31PathActions.move(true, false, false, false);
                                            require(!options.keyUp.isDown(),
                                                    "V35-B Void beneath ledge still blocks stepping forward off drop-off");

                                            // V36-A: Auto-stop fixes (lookAt renderExpected sync & player chat macro-check ignore)
                                            field(ZealotFarmController.class, "liveRenderFrames").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "lastRenderFrameNs").setLong(v31Ctrl, 0L);
                                            field(ZealotFarmController.class, "hasRenderExpected").setBoolean(v31Ctrl, false);
                                            ((java.util.ArrayDeque<?>) field(ZealotFarmController.class, "externalSnapTicks").get(v31Ctrl)).clear();
                                            field(ZealotFarmController.class, "externalHaltRequested").setBoolean(v31Ctrl, false);
                                            field(ZealotFarmController.class, "externalHaltReason").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "lastTeleportTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 350L);
                                            player.setYRot(0.0f);
                                            player.setXRot(0.0f);
                                            var v36LookAt = ZealotFarmController.class.getDeclaredMethod("lookAt", Minecraft.class, Vec3.class);
                                            v36LookAt.setAccessible(true);
                                            v36LookAt.invoke(v31Ctrl, client, new Vec3(-20.0, 65.0, -20.0));
                                            for (int f = 0; f < 4; f++) {
                                                field(ZealotFarmController.class, "lastRenderFrameNs").setLong(v31Ctrl, 0L);
                                                ZealotFarmController.onRenderFrame(client, 1.0f);
                                            }
                                            require(((java.util.ArrayDeque<?>) field(ZealotFarmController.class, "externalSnapTicks").get(v31Ctrl)).isEmpty()
                                                            && !field(ZealotFarmController.class, "externalHaltRequested").getBoolean(v31Ctrl),
                                                    "V36-A Engine lookAt fallback syncs renderExpected so onRenderFrame never false-triggers external snap halt");

                                            ZealotFarmController.onChatMessage("[MVP+] Bob: macro check lol");
                                            require(!field(ZealotFarmController.class, "externalHaltRequested").getBoolean(v31Ctrl),
                                                    "V36-A Player public chat containing 'macro check' does not trigger external halt");
                                            ZealotFarmController.onChatMessage("You were spawned in Limbo.");
                                            require(field(ZealotFarmController.class, "externalHaltRequested").getBoolean(v31Ctrl),
                                                    "V36-A Genuine server Limbo system message triggers external halt");
                                            field(ZealotFarmController.class, "externalHaltRequested").setBoolean(v31Ctrl, false);
                                            field(ZealotFarmController.class, "externalHaltReason").set(v31Ctrl, null);

                                            // V36-B: Farm high-ledge descent (downward Etherwarp AOTV + walkable drop without Shift freeze)
                                            Map<BlockPos, BlockState> farmDropBlocks36 = new HashMap<>();
                                            for (int x = -4; x <= 4; x++) {
                                                for (int z = -4; z <= 12; z++) {
                                                    farmDropBlocks36.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
                                                }
                                                for (int z = -4; z <= 2; z++) {
                                                    farmDropBlocks36.put(new BlockPos(x, 75, z), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            level.blocks = farmDropBlocks36;
                                            level.flatTerrain = false;
                                            var farmMob36 = entity(TestBoss.class, 0.5, 64.0);
                                            field(Entity.class, "position").set(farmMob36, new Vec3(0.5, 64.0, 8.5));
                                            field(Entity.class, "blockPosition").set(farmMob36, new BlockPos(0, 64, 8));
                                            field(Entity.class, "dimensions").set(farmMob36, EntityDimensions.scalable(0.6f, 2.9f));
                                            level.entities = List.of(farmMob36);
                                            player.inventory.setItem(6, ewAotv35);
                                            cfg.useAote = true;
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, farmMob36.getUUID());
                                            field(ZealotFarmController.class, "farmTargetKind").set(v31Ctrl, FightTracker.FarmTarget.ZEALOT_BRUISER);
                                            field(ZealotFarmController.class, "farmTargetOnOtherFloor").setBoolean(v31Ctrl, true);
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, farmMob36);
                                            field(ZealotFarmController.class, "route").set(v31Ctrl, List.of());
                                            field(ZealotFarmController.class, "routeGoal").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "nextTeleport").setLong(v31Ctrl, 0L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            field(ZealotFarmController.class, "farmWarpsForTarget").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "elevationShiftPrimedTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "elevationWarpArmUntilTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastElevationWarpSentTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastElevationWarpSentOrigin").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "elevationEtherwarpFailedUntilTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "nextElevationWarpScanTick").setLong(v31Ctrl, -100L);
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 76.0, 2.5));
                                            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 76, 2));
                                            field(Entity.class, "onGround").setBoolean(player, true);
                                            options.keyShift.setDown(false);
                                            player.setYRot(0.0f);
                                            player.setXRot(65.0f);
                                            int downEwBefore36 = v8GameMode.uses;
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 370L);
                                            v35PathToNear.invoke(v31PathActions,
                                                    new local.voidgloom.core.Frame.Position(0.5, 64.0, 8.5), 2, false, false);
                                            require(options.keyShift.isDown() && v8GameMode.uses == downEwBefore36,
                                                    "V36-B Downward farm Etherwarp tick 1 primes Shift");
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 371L);
                                            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
                                            v35PathToNear.invoke(v31PathActions,
                                                    new local.voidgloom.core.Frame.Position(0.5, 64.0, 8.5), 2, false, false);
                                            require(v8GameMode.uses == downEwBefore36 + 1 && v8GameMode.useSlot == 6
                                                            && options.keyShift.isDown(),
                                                    "V36-B Downward farm Etherwarp tick 2 executes Shift+Right-Click to lower mob floor");

                                            List<BlockPos> dropFarmPath36 = LocalGridPathfinder.findPath(
                                                    level, new BlockPos(0, 76, -2), new BlockPos(0, 64, 8), 1, 1400, false);
                                            require(!dropFarmPath36.isEmpty() && dropFarmPath36.getLast().getY() <= 65,
                                                    "V36-B LocalGridPathfinder descends 12-block farm ledge to lower solid floor: path="
                                                            + dropFarmPath36);
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 76.0, 1.5));
                                            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 76, 1));
                                            field(ZealotFarmController.class, "fdSneaking").setBoolean(v31Ctrl, true);
                                            options.keyShift.setDown(true);
                                            options.keyUp.setDown(false);
                                            options.keyDown.setDown(false);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 375L);
                                            v31PathActions.move(true, false, false, false);
                                            require(options.keyUp.isDown() && !options.keyDown.isDown() && !options.keyShift.isDown(),
                                                    "V36-B Walkable farm descent off high ledge steps forward without Shift or inland block");
                                            for (int x = -4; x <= 4; x++) {
                                                for (int z = 3; z <= 12; z++) {
                                                    farmDropBlocks36.remove(new BlockPos(x, 63, z));
                                                }
                                            }
                                            options.keyUp.setDown(false);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 376L);
                                            v31PathActions.move(true, false, false, false);
                                            require(!options.keyUp.isDown(),
                                                    "V36-B Farm void drop-off guard still stops stepping into true void");

                                            // V36-C: Distant occluded Zealot Bruiser acquisition (30m + 4m terrace step) & sloped active patrol
                                            Map<BlockPos, BlockState> bruiserBlocks36 = new HashMap<>();
                                            for (int x = -4; x <= 6; x++) {
                                                for (int z = -2; z <= 34; z++) {
                                                    int floorY = (x >= 2 && z >= 26) ? 59 : 63;
                                                    bruiserBlocks36.put(new BlockPos(x, floorY, z), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            for (int x = -2; x <= 1; x++) {
                                                for (int wy = 64; wy <= 67; wy++) {
                                                    bruiserBlocks36.put(new BlockPos(x, wy, 12), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            level.blocks = bruiserBlocks36;
                                            level.flatTerrain = false;
                                            var bruiser36 = entity(TestBoss.class, 0.5, 64.0);
                                            field(Entity.class, "position").set(bruiser36, new Vec3(0.5, 64.0, 30.5));
                                            field(Entity.class, "blockPosition").set(bruiser36, new BlockPos(0, 64, 30));
                                            field(Entity.class, "dimensions").set(bruiser36, EntityDimensions.scalable(0.6f, 2.9f));
                                            level.entities = List.of(bruiser36);
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
                                            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "nextCrossFloorScanTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 390L);
                                            cfg.spawnAreaMode = ModConfig.SpawnAreaMode.BRUISER_HIDEOUT;
                                            cfg.maxTargetRange = 48;
                                            var selectFarmMethod36 = ZealotFarmController.class.getDeclaredMethod(
                                                    "selectFarmTarget", FightTracker.Observation.class);
                                            selectFarmMethod36.setAccessible(true);
                                            var bruiserView36 = new FightTracker.View(
                                                    FightTracker.Status.WAITING, null, 390L, null, null,
                                                    FightTracker.Shield.UNKNOWN, null, 0, false,
                                                    FightTracker.Radiation.UNKNOWN, 0, false,
                                                    false, false, false, false, List.of(), List.of());
                                            var obsBruiser36 = new FightTracker.Observation(
                                                    bruiserView36, Map.of(bruiser36.getUUID(), FightTracker.FarmTarget.ZEALOT_BRUISER), false);
                                            Entity pickedBruiser36 = (Entity) selectFarmMethod36.invoke(v31Ctrl, obsBruiser36);
                                            require(pickedBruiser36 == bruiser36,
                                                    "V36-C Distant occluded Zealot Bruiser 30m away near 4m rocky drop is selected: picked="
                                                            + pickedBruiser36);

                                            // Empty sloped Bruiser canyon (dy=-3 terrace) actively plans far roam instead of idling
                                            Map<BlockPos, BlockState> slopedPatrol36 = new HashMap<>();
                                            for (int x = -18; x <= 18; x++) {
                                                for (int z = -18; z <= 18; z++) {
                                                    int fy = Math.abs(x) + Math.abs(z) <= 6 ? 63
                                                            : (Math.abs(x) + Math.abs(z) <= 12 ? 62 : 61);
                                                    for (int y = 59; y <= fy; y++) {
                                                        slopedPatrol36.put(new BlockPos(x, y, z), Blocks.STONE.defaultBlockState());
                                                    }
                                                }
                                            }
                                            level.blocks = slopedPatrol36;
                                            level.entities = List.of();
                                            field(ZealotFarmController.class, "patrolGoal").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "route").set(v31Ctrl, List.of());
                                            field(ZealotFarmController.class, "routeGoal").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "nextPatrolSearchTick").setLong(v31Ctrl, -100L);
                                            ((java.util.ArrayDeque<?>) field(ZealotFarmController.class, "recentRoamSpots").get(v31Ctrl)).clear();
                                            ((java.util.ArrayDeque<?>) field(ZealotFarmController.class, "recentFailedPatrolGoals").get(v31Ctrl)).clear();
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 395L);
                                            v34PatrolMethod.invoke(v31Ctrl, client, v31PathActions);
                                            BlockPos slopedGoal36 = (BlockPos) field(ZealotFarmController.class, "patrolGoal").get(v31Ctrl);
                                            @SuppressWarnings("unchecked")
                                            List<BlockPos> slopedRoute36 = (List<BlockPos>) field(ZealotFarmController.class, "route").get(v31Ctrl);
                                            require(slopedGoal36 != null && slopedRoute36.size() >= 3,
                                                    "V36-C Sloped empty Bruiser Hideout actively patrols across terraces: goal=" + slopedGoal36);

                                            // V36-D: FPS throttle backoffs (walled patrol cooldown + occluded elevation cooldown) & teleport displacement rule
                                            Map<BlockPos, BlockState> boxBlocks36 = new HashMap<>();
                                            boxBlocks36.put(new BlockPos(0, 63, 0), Blocks.STONE.defaultBlockState());
                                            for (int wy = 64; wy <= 67; wy++) {
                                                boxBlocks36.put(new BlockPos(1, wy, 0), Blocks.STONE.defaultBlockState());
                                                boxBlocks36.put(new BlockPos(-1, wy, 0), Blocks.STONE.defaultBlockState());
                                                boxBlocks36.put(new BlockPos(0, wy, 1), Blocks.STONE.defaultBlockState());
                                                boxBlocks36.put(new BlockPos(0, wy, -1), Blocks.STONE.defaultBlockState());
                                            }
                                            level.blocks = boxBlocks36;
                                            field(ZealotFarmController.class, "patrolGoal").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "nextPatrolSearchTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 400L);
                                            v34PatrolMethod.invoke(v31Ctrl, client, v31PathActions);
                                            long patrolCooldownUntil = field(ZealotFarmController.class, "nextPatrolSearchTick").getLong(v31Ctrl);
                                            require(patrolCooldownUntil > 400L,
                                                    "V36-D Enclosed empty room arms nextPatrolSearchTick cooldown to stop A* thrash: until="
                                                            + patrolCooldownUntil);

                                            Map<BlockPos, BlockState> roofBlocks36 = new HashMap<>();
                                            for (int x = -2; x <= 2; x++) {
                                                for (int z = -2; z <= 8; z++) {
                                                    roofBlocks36.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
                                                    roofBlocks36.put(new BlockPos(x, 67, z), Blocks.STONE.defaultBlockState());
                                                    roofBlocks36.put(new BlockPos(x, 68, z), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            level.blocks = roofBlocks36;
                                            level.entities = List.of(elevMob35);
                                            player.inventory.setItem(6, ewAotv35);
                                            cfg.useAote = true;
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, elevMob35.getUUID());
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, elevMob35);
                                            field(ZealotFarmController.class, "nextTeleport").setLong(v31Ctrl, 0L);
                                            field(ZealotFarmController.class, "nextElevationWarpScanTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 410L);
                                            v35PathToNear.invoke(v31PathActions,
                                                    new local.voidgloom.core.Frame.Position(0.5, 69.0, 6.5), 2, false, false);
                                            long elevCooldownUntil = field(ZealotFarmController.class, "nextElevationWarpScanTick").getLong(v31Ctrl);
                                            require(elevCooldownUntil > 410L,
                                                    "V36-D Occluded elevated target arms nextElevationWarpScanTick backoff: until="
                                                            + elevCooldownUntil);

                                            verifyV37DescentWallAndHumanization(level, player, options, cfg,
                                                    v8GameMode, v31Ctrl, v31Combat, v31PathActions, v22Own, ewAotv35, v35PathToNear);
                                            verifyV38OverfluxAuraAndOpenArena(client, level, player, options, cfg,
                                                    v8GameMode, v31Ctrl, v31Combat, v31PathActions, v22Own);
                                            verifyV39EmptyPatrolStability(client, level, player, options,
                                                    v31Ctrl, v31PathActions, v35PathToNear);
                                            verifyV40CrimsonWardenRagnarockAndBadHealth(client, level, player, options, cfg,
                                                    v8GameMode, v31Ctrl, v31Combat, v31PathActions, v22Own, ewAotv35, v35PathToNear);
                                            verifyV41VitalityProtectionAndBuffs(client, level, player, options, cfg,
                                                    v8GameMode, v31Ctrl);
                                            verifyV42HitPhaseSoulcryRagnarockGlyphBudget(client, level, player, options, cfg,
                                                    v8GameMode, v31Ctrl);
                                            verifyV43OverflowManaLaserRagAndSurvivability(client, level, player, cfg,
                                                    v31Ctrl, v22Own);
                                            verifyV44HitshieldAotvStandoff(client, level, player, options, cfg,
                                                    v8GameMode, v31Ctrl, v22Own);
                                            verifyV45StairAvoidanceAndFlatArena(level, player, v31Ctrl, v22Own);
                                            verifyV46LaserOverfluxAndHitshieldAotv(client, level, player, cfg, v8GameMode,
                                                    v31Ctrl, v22Own);

                                            // 40m Etherwarp within 25 ticks survives stopOnWorldTeleport, whereas 160m world pull stops cleanly
                                            Map<BlockPos, BlockState> flat36 = new HashMap<>();
                                            for (int x = -2; x <= 2; x++) {
                                                for (int z = -2; z <= 45; z++) {
                                                    flat36.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
                                                }
                                            }
                                            level.blocks = flat36;
                                            level.entities = List.of();
                                            cfg.macroEnabled = true;
                                            cfg.stopOnWorldTeleport = true;
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 420L);
                                            field(ZealotFarmController.class, "lastTeleportTick").setLong(v31Ctrl, 405L);
                                            field(ZealotFarmController.class, "lastPosition").set(v31Ctrl, new Vec3(0.5, 64.0, 0.5));
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 40.5));
                                            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 40));
                                            field(Entity.class, "onGround").setBoolean(player, true);
                                            var obsWait36 = new FightTracker.Observation(bruiserView36, Map.of(), false);
                                            ZealotFarmController.tick(client, obsWait36);
                                            require(field(ZealotFarmController.class, "run").get(null) == v31Ctrl,
                                                    "V36-D 40m Etherwarp 15 ticks after teleport does not trigger false stopOnWorldTeleport");
                                            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 200.5));
                                            ZealotFarmController.tick(client, obsWait36);
                                            require(field(ZealotFarmController.class, "run").get(null) == null,
                                                    "V36-D True 160m displacement still triggers stopOnWorldTeleport safely");
                                        } finally {
                                            cfg.useFlorid = prevV32Florid;
                                            cfg.useWand = prevV33Wand;
                                            cfg.useSoulcry = prevV34Soulcry;
                                            cfg.useAote = prevV35Aote;
                                            cfg.stopOnWorldTeleport = prevV36StopTp;
                                            cfg.macroEnabled = prevV36Macro;
                                            cfg.spawnAreaMode = prevV36SpawnArea;
                                            cfg.overfluxTetherRadius = prevV32Tether;
                                            player.inventory.setItem(1, prevSlot1Item33);
                                            player.inventory.setItem(3, prevSlot3Item34);
                                            player.inventory.setItem(6, prevSlot6Item35);
                                            player.inventory.setItem(2, ItemStack.EMPTY);
                                            player.healthOverride = 100.0f;
                                            player.horizontalCollision = false;
                                            field(Entity.class, "onGround").setBoolean(player, false);
                                            field(ZealotFarmController.class, "combatClockOffset").setLong(v31Ctrl, 0L);
                                            field(ZealotFarmController.class, "hasCombatClock").setBoolean(v31Ctrl, false);
                                            field(ZealotFarmController.class, "katanaEverSeenNonGolden").setBoolean(v31Ctrl, false);
                                            field(ZealotFarmController.class, "katanaEverSeenGolden").setBoolean(v31Ctrl, false);
                                            field(ZealotFarmController.class, "katanaWasGolden").setBoolean(v31Ctrl, false);
                                            field(ZealotFarmController.class, "soulcryConfirmedUntilCombatTick").setLong(v31Ctrl, -1000L);
                                            field(ZealotFarmController.class, "pendingSoulcryAttemptTick").setLong(v31Ctrl, -1000L);
                                            field(ZealotFarmController.class, "consecutiveUnconfirmedSoulcries").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "soulflowEmptyUntilTick").setLong(v31Ctrl, -1000L);
                                            field(ZealotFarmController.class, "elevationEtherwarpRequest").setBoolean(v31Ctrl, false);
                                            field(ZealotFarmController.class, "elevationInstantWarpRequest").setBoolean(v31Ctrl, false);
                                            field(ZealotFarmController.class, "elevationShiftPrimedTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "elevationWarpArmUntilTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastElevationWarpSentTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastElevationWarpSentOrigin").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "elevationEtherwarpFailedUntilTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "nextTeleport").setLong(v31Ctrl, 0L);
                                            field(ZealotFarmController.class, "farmWarpsForTarget").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "fdSneaking").setBoolean(v31Ctrl, false);
                                            field(ZealotFarmController.class, "arenaEscapeMode").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "arenaEscapeTarget").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "bossPathActiveUntilTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "bossStuckTicks").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "patrolGoal").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "route").set(v31Ctrl, List.of());
                                            field(ZealotFarmController.class, "routeGoal").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "actionBarHp").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "actionBarMaxHp").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "actionBarMana").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "actionBarMaxMana").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "actionBarVitality").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "actionBarMaxVitality").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "lastActionBarHpTick").setLong(v31Ctrl, -1000L);
                                            field(ZealotFarmController.class, "lastActionBarManaTick").setLong(v31Ctrl, -1000L);
                                            field(ZealotFarmController.class, "lastActionBarVitalityTick").setLong(v31Ctrl, -1000L);
                                            field(ZealotFarmController.class, "pendingVitalityDeduction").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "lastVitalitySpendTick").setLong(v31Ctrl, -1000L);
                                            field(ZealotFarmController.class, "vitalityDepletedUntilTick").setLong(v31Ctrl, -1000L);
                                            field(ZealotFarmController.class, "lastDrainProcTick").setLong(v31Ctrl, -1000L);
                                            field(ZealotFarmController.class, "drainProcsSinceDepletion").setInt(v31Ctrl, 0);
                                            field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "target").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "foreignLaserBeams").set(v31Ctrl, List.of());
                                            field(ZealotFarmController.class, "orbAnchorPos").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(v31Ctrl, -1L);
                                            field(ZealotFarmController.class, "nextPatrolSearchTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastPatrolSearchPos").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "nextCrossFloorScanTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastCrossFloorScanPos").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "nextElevationWarpScanTick").setLong(v31Ctrl, -100L);
                                            field(ZealotFarmController.class, "lastElevationWarpScanPlayerPos").set(v31Ctrl, null);
                                            field(ZealotFarmController.class, "lastElevationWarpScanDest").set(v31Ctrl, null);
                                            ((Map<?, ?>) field(ZealotFarmController.class, "recentUnreachableWallMobUntil").get(v31Ctrl)).clear();
                                            field(ZealotFarmController.class, "roamExploreAngle").setDouble(v31Ctrl, 0.0);
                                            field(ZealotFarmController.class, "externalHaltRequested").setBoolean(v31Ctrl, false);
                                            field(ZealotFarmController.class, "externalHaltReason").set(v31Ctrl, null);
                                        }
                                    } finally {
                                        field(ZealotFarmController.class, "liveLaserBeams").set(null, List.of());
                                        level.blocks = new HashMap<>();
                                        level.flatTerrain = true;
                                        player.setYRot(0.0f);
                                        player.setXRot(0.0f);
                                        ZealotFarmController.stop(client);
                                    }
                                } finally {
                                    level.blocks = prevV19Blocks;
                                    level.flatTerrain = prevV19Flat;
                                }
                            } finally {
                                level.entities = prevV15Entities;
                                cfg.usePowerOrb = prevV15UseOrb;
                                cfg.useFireVeil = prevV15UseVeil;
                                cfg.useSoulcry = prevV15UseSoulcry;
                                cfg.soulcryOnMiniboss = prevV15MiniSoulcry;
                                cfg.finalDestinationShift = prevV15Shift;
                            }
                        } finally {
                            level.blocks = prevV14Blocks;
                            level.flatTerrain = prevV14Flat;
                        }
                    } finally {
                        field(ZealotFarmController.class, "liveLaserBeams").set(null, List.of());
                        field(Options.class, "keyAttack").set(options, prevAttackKey13);
                        field(Options.class, "keyUse").set(options, prevUseKey13);
                        player.inventory.setItem(6, ItemStack.EMPTY);
                        player.inventory.setItem(8, ItemStack.EMPTY);
                        player.inventory.setSelectedSlot(3);
                        ZealotFarmController.stop(client);
                    }
                } finally {
                    level.forceBlockClip = false;
                    cfg.usePowerOrb = prevPowerOrb;
                    cfg.useSoulcry = prevSoulcry;
                    cfg.soulcryOnMiniboss = prevSoulcryMini;
                }
            } finally {
                if (client.getWindow() != null) {
                    field(Window.class, "focused").setBoolean(client.getWindow(), false);
                }
                cfg.useFireVeil = prevUseVeil;
                cfg.meleeBackpedal = prevBackpedal;
                cfg.overfluxTetherRadius = prevTether;
                cfg.useAote = prevUseAote;
            }
        } finally {
            client.hitResult = null;
            player.healthOverride = -1.0f;
            field(LivingEntity.class, "equipment").set(player, null);
            ZealotFarmController.stop(client);
            level.entities = prevEntities;
            client.gameMode = null;
            field(Minecraft.class, "options").set(client, null);
            field(Minecraft.class, "window").set(client, null);
        }
        System.out.println("PASS V4 continuous camera yaw across multi-turn wrap and non-player exclusion filter");
    }

    private static void verifyV38OverfluxAuraAndOpenArena(
            Minecraft client,
            TestLevel level,
            TestPlayer player,
            Options options,
            ModConfig cfg,
            TestGameMode v8GameMode,
            Object ctrl,
            Object combat,
            local.voidgloom.combat.VoidgloomStateMachine.Actions actions,
            TestBoss boss) throws Exception {
        double prevTether = cfg.overfluxTetherRadius;
        boolean prevUseOrb = cfg.usePowerOrb;
        var prevBlocks = level.blocks;
        boolean prevFlat = level.flatTerrain;
        var prevEntities = level.entities;
        ItemStack prevSlot4 = player.inventory.getItem(4);
        try {
            cfg.overfluxTetherRadius = 11.5;
            cfg.usePowerOrb = true;
            ItemStack overflux38 = new ItemStack(Items.PLAYER_HEAD);
            overflux38.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Overflux Power Orb"));
            player.inventory.setItem(4, overflux38);
            player.inventory.setSelectedSlot(3);
            player.healthOverride = 100.0f;
            field(Entity.class, "onGround").setBoolean(player, true);
            level.entities = List.of();
            field(ZealotFarmController.class, "target").set(ctrl, null);
            field(ZealotFarmController.class, "farmTarget").set(ctrl, null);
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, null);
            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "orbEquipTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "orbHoldUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "orbDistanceSuppressedUntilTick").setLong(ctrl, -1000L);
            field(ZealotFarmController.class, "preOrbArenaTarget").set(ctrl, null);
            field(ZealotFarmController.class, "preOrbArenaRelocateStartTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "cachedBestArenaFrom").set(ctrl, null);
            field(ZealotFarmController.class, "arenaEscapeMode").setInt(ctrl, 0);
            field(ZealotFarmController.class, "arenaEscapeTarget").set(ctrl, null);
            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                    .set(combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);

            // V38-A: cramped low-ceiling spot is bad; open plateau is chosen; Overflux deploy is deferred then released
            Map<BlockPos, BlockState> arena38 = new HashMap<>();
            for (int x = -22; x <= 22; x++) {
                for (int z = -22; z <= 22; z++) {
                    arena38.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
                }
            }
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    arena38.put(new BlockPos(x, 66, z), Blocks.STONE.defaultBlockState());
                }
            }
            level.blocks = arena38;
            level.flatTerrain = false;
            var isBadMethod = ZealotFarmController.class.getDeclaredMethod("isBadArenaSpot", Vec3.class, int.class);
            isBadMethod.setAccessible(true);
            var bestArenaMethod = ZealotFarmController.class.getDeclaredMethod("findBestBossArenaSpot", int.class, int.class);
            bestArenaMethod.setAccessible(true);
            var scoreArenaMethod = ZealotFarmController.class.getDeclaredMethod("scoreBossArenaSpot", Vec3.class, int.class);
            scoreArenaMethod.setAccessible(true);
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
            field(ZealotFarmController.class, "tick").setLong(ctrl, 600L);
            require((boolean) isBadMethod.invoke(ctrl, new Vec3(0.5, 64.0, 0.5), 5),
                    "V38-A Spot under 2-block ceiling slab is classified as a bad Overflux/arena spot");
            require(!(boolean) isBadMethod.invoke(ctrl, new Vec3(9.5, 64.0, 0.5), 5),
                    "V38-A Wide open flat spot is not a bad arena spot");
            Vec3 bestArena38 = (Vec3) bestArenaMethod.invoke(ctrl, 14, 5);
            require(bestArena38 != null && !(boolean) isBadMethod.invoke(ctrl, bestArena38, 5)
                            && (double) scoreArenaMethod.invoke(ctrl, bestArena38, 5)
                                    >= (double) scoreArenaMethod.invoke(ctrl, new Vec3(0.5, 64.0, 0.5), 5) + 10.0,
                    "V38-A findBestBossArenaSpot picks a reachable open spot clearly better than the cramped corner: "
                            + bestArena38);

            var deployMethod38 = ZealotFarmController.class.getDeclaredMethod(
                    "updateBossPowerOrbDeployment",
                    Minecraft.class,
                    Class.forName("local.voidgloom.engine.ZealotFarmController$Adapter"),
                    ModConfig.class,
                    Class.forName("local.voidgloom.engine.ZealotFarmController$LaserHazard"));
            deployMethod38.setAccessible(true);
            var hazardCtor38 = Class.forName("local.voidgloom.engine.ZealotFarmController$LaserHazard")
                    .getDeclaredConstructor(boolean.class, int.class);
            hazardCtor38.setAccessible(true);
            Object noHazard38 = hazardCtor38.newInstance(false, 1);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            deployMethod38.invoke(ctrl, client, actions, cfg, noHazard38);
            require(field(ZealotFarmController.class, "preOrbArenaTarget").get(ctrl) != null
                            && field(ZealotFarmController.class, "orbEquipTick").getLong(ctrl) < 0L
                            && player.inventory.getSelectedSlot() != 4,
                    "V38-A Overflux deploy is deferred while standing in a cramped corner and an open arena exists");
            field(Entity.class, "position").set(player, new Vec3(9.5, 64.0, 0.5));
            field(Entity.class, "blockPosition").set(player, new BlockPos(9, 64, 0));
            field(ZealotFarmController.class, "tick").setLong(ctrl, 601L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            deployMethod38.invoke(ctrl, client, actions, cfg, noHazard38);
            require(field(ZealotFarmController.class, "preOrbArenaTarget").get(ctrl) == null
                            && player.inventory.getSelectedSlot() == 4,
                    "V38-A Overflux equip starts immediately once standing on the open arena");
            field(ZealotFarmController.class, "orbEquipTick").setLong(ctrl, -100L);
            player.inventory.setSelectedSlot(3);
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
            field(ZealotFarmController.class, "preOrbArenaRelocateStartTick").setLong(ctrl, 600L);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 660L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            deployMethod38.invoke(ctrl, client, actions, cfg, noHazard38);
            require(player.inventory.getSelectedSlot() == 4,
                    "V38-A Relocation timeout (50 ticks) deploys Overflux even in a cramped corner");
            field(ZealotFarmController.class, "orbEquipTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "preOrbArenaTarget").set(ctrl, null);
            field(ZealotFarmController.class, "preOrbArenaRelocateStartTick").setLong(ctrl, -1L);
            player.inventory.setSelectedSlot(3);

            // V38-B: orb Y is the true floor, never the player's altitude; tether uses 3D distance
            var groundedYMethod = ZealotFarmController.class.getDeclaredMethod(
                    "resolveGroundedOrbY", net.minecraft.world.entity.decoration.ArmorStand.class);
            groundedYMethod.setAccessible(true);
            var stand38 = entity(TestStand.class, 0.5, 65.0);
            field(Entity.class, "position").set(stand38, new Vec3(0.5, 65.0, 0.5));
            double orbY38 = (double) groundedYMethod.invoke(ctrl, stand38);
            require(orbY38 == 64.0,
                    "V38-B Overflux anchor Y resolves to the floor under the orb stand instead of player altitude: " + orbY38);
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, new Vec3(0.5, 64.0, 0.5));
            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(ctrl, 10_000L);
            var outsideMethod38 = ZealotFarmController.class.getDeclaredMethod("isOutsideOrbTether");
            outsideMethod38.setAccessible(true);
            field(Entity.class, "position").set(player, new Vec3(0.5, 72.0, 10.5));
            require((boolean) outsideMethod38.invoke(ctrl),
                    "V38-B 10m horizontal + 8m vertical (12.8m 3D) counts as outside an 11.5m Overflux tether");
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 10.5));
            require(!(boolean) outsideMethod38.invoke(ctrl),
                    "V38-B 10m on the same floor stays inside the 11.5m Overflux tether");

            // V38-C: escape spots never leave the hard 3D Overflux radius
            var escapeSpotMethod38 = ZealotFarmController.class.getDeclaredMethod(
                    "findOpenArenaEscapeSpot", boolean.class, boolean.class, int.class);
            escapeSpotMethod38.setAccessible(true);
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 13.5));
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 13));
            field(Entity.class, "position").set(boss, new Vec3(0.5, 64.0, 17.0));
            field(Entity.class, "blockPosition").set(boss, new BlockPos(0, 64, 17));
            level.entities = List.of(boss);
            field(ZealotFarmController.class, "target").set(ctrl, boss);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 700L);
            Vec3 orbAnchor38 = new Vec3(0.5, 64.0, 0.5);
            for (boolean terminatorMode : new boolean[] { false, true }) {
                Vec3 escapeSpot38 = (Vec3) escapeSpotMethod38.invoke(ctrl, !terminatorMode, terminatorMode, 5);
                require(escapeSpot38 == null || escapeSpot38.distanceTo(orbAnchor38) <= 15.5 + 1e-6,
                        "V38-C Arena escape spot stays inside the hard Overflux radius (terminator=" + terminatorMode
                                + "): " + escapeSpot38);
            }

            // V38-D: Terminator retreat is allowed at 11.4m but blocked past the outer cap
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, new Vec3(0, 64, 0));
            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(ctrl, 10_000L);
            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                    .set(combat, local.voidgloom.combat.VoidgloomStateMachine.State.HITSHIELD_BURST);
            var prevShield38 = field(ZealotFarmController.class, "activeShieldStrategy").get(ctrl);
            field(ZealotFarmController.class, "activeShieldStrategy")
                    .set(ctrl, ModConfig.HitshieldStrategy.TERMINATOR_ONLY);
            field(ZealotFarmController.class, "nowMs").setLong(ctrl, 30_000L);
            ((StochasticInputEngine) field(ZealotFarmController.class, "inputs").get(ctrl)).reset();
            level.blocks = new HashMap<>();
            level.flatTerrain = true;
            field(Entity.class, "position").set(boss, new Vec3(0.0, 64.0, 17.5));
            field(Entity.class, "position").set(player, new Vec3(0, 64, 11.4));
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 11));
            player.setYRot(180.0f);
            player.setXRot(0.0f);
            options.keyDown.setDown(false);
            actions.move(false, true, false, false);
            require(options.keyDown.isDown(),
                    "V38-D Terminator retreat at 11.4m inside Overflux is still allowed");
            field(Entity.class, "position").set(player, new Vec3(0, 64, 14.8));
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 14));
            options.keyDown.setDown(false);
            actions.move(false, true, false, false);
            require(!options.keyDown.isDown(),
                    "V38-D Terminator retreat past the Overflux outer cap (14.8m) is blocked instead of leaving the aura");
            field(ZealotFarmController.class, "activeShieldStrategy").set(ctrl, prevShield38);

            // V38-E / V38-F: melee chase never leaves the hard radius; far boss is kited back into the orb
            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                    .set(combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, new Vec3(0.5, 64.0, 0.5));
            field(Entity.class, "position").set(boss, new Vec3(0.5, 64.0, 30.0));
            field(Entity.class, "blockPosition").set(boss, new BlockPos(0, 64, 30));
            player.setYRot(0.0f);
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 15.5));
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 15));
            options.keyUp.setDown(false);
            options.keyDown.setDown(false);
            actions.move(true, false, false, false);
            require(!options.keyUp.isDown(),
                    "V38-E Chasing a far boss never steps beyond the hard Overflux radius (15.0m -> 16.2m)");
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 19.5));
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 19));
            options.keyUp.setDown(false);
            options.keyDown.setDown(false);
            actions.move(true, false, false, false);
            require(!options.keyUp.isDown() && options.keyDown.isDown()
                            && field(ZealotFarmController.class, "orbReturning").getBoolean(ctrl),
                    "V38-F Player 19m from the orb kites back toward Overflux instead of chasing the boss");

            // V38-F: sustained 17.5m+ separation releases the stale orb without a 300-tick lockout
            var invalidateMethod38 = ZealotFarmController.class.getDeclaredMethod("invalidateFarOrb", ModConfig.class);
            invalidateMethod38.setAccessible(true);
            field(ZealotFarmController.class, "outOfOrbAuraTicks").setInt(ctrl, 0);
            field(ZealotFarmController.class, "orbDistanceSuppressedUntilTick").setLong(ctrl, -1000L);
            field(ZealotFarmController.class, "actionBarMana").setInt(ctrl, 0);
            field(ZealotFarmController.class, "actionBarMaxMana").setInt(ctrl, 0);
            field(ZealotFarmController.class, "lastActionBarManaTick").setLong(ctrl, -1000L);
            for (int i = 0; i < 49; i++) {
                field(ZealotFarmController.class, "tick").setLong(ctrl, 800L + i);
                invalidateMethod38.invoke(ctrl, cfg);
            }
            require(field(ZealotFarmController.class, "orbAnchorPos").get(ctrl) != null,
                    "V38-F Overflux anchor survives 49 ticks outside the 17.5m aura");
            field(ZealotFarmController.class, "tick").setLong(ctrl, 849L);
            invalidateMethod38.invoke(ctrl, cfg);
            require(field(ZealotFarmController.class, "orbAnchorPos").get(ctrl) == null
                            && field(ZealotFarmController.class, "orbDistanceSuppressedUntilTick").getLong(ctrl) < 849L,
                    "V38-F 50 ticks outside the real Overflux aura drops the stale anchor so a fresh orb can be placed");
        } finally {
            cfg.overfluxTetherRadius = prevTether;
            cfg.usePowerOrb = prevUseOrb;
            level.blocks = prevBlocks;
            level.flatTerrain = prevFlat;
            level.entities = prevEntities;
            player.inventory.setItem(4, prevSlot4);
            player.inventory.setSelectedSlot(3);
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, null);
            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "orbEquipTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "orbReturning").setBoolean(ctrl, false);
            field(ZealotFarmController.class, "outOfOrbAuraTicks").setInt(ctrl, 0);
            field(ZealotFarmController.class, "preOrbArenaTarget").set(ctrl, null);
            field(ZealotFarmController.class, "preOrbArenaRelocateStartTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "target").set(ctrl, null);
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
            player.setYRot(0.0f);
        }
        System.out.println("PASS V38 open-arena Overflux placement and strict 3D Overflux aura retention");
    }

    private static void verifyV40CrimsonWardenRagnarockAndBadHealth(
            Minecraft client,
            TestLevel level,
            TestPlayer player,
            Options options,
            ModConfig cfg,
            TestGameMode v8GameMode,
            Object ctrl,
            Object combat,
            local.voidgloom.combat.VoidgloomStateMachine.Actions actions,
            TestBoss boss,
            ItemStack aotv,
            java.lang.reflect.Method pathToNear) throws Exception {
        ModConfig.ArmorCombatMode prevArmorMode = cfg.armorCombatMode;
        ModConfig.FinalDestinationShiftMode prevFdShift = cfg.finalDestinationShift;
        boolean prevRagnarock = cfg.useRagnarock;
        boolean prevBadHealth = cfg.useSwordOfBadHealth;
        boolean prevUseAote = cfg.useAote;
        double prevAotvDist = cfg.aotvWarpDistance;
        boolean prevUseWand = cfg.useWand;
        boolean prevUseFlorid = cfg.useFlorid;
        boolean prevUseSoulcry = cfg.useSoulcry;
        boolean prevUseFireVeil = cfg.useFireVeil;
        boolean prevBackpedal = cfg.meleeBackpedal;
        var prevBlocks = level.blocks;
        boolean prevFlat = level.flatTerrain;
        var prevEntities = level.entities;
        var prevEquipment = field(LivingEntity.class, "equipment").get(player);
        ItemStack prevSlot0 = player.inventory.getItem(0);
        ItemStack prevSlot1 = player.inventory.getItem(1);
        ItemStack prevSlot2 = player.inventory.getItem(2);
        ItemStack prevSlot3 = player.inventory.getItem(3);
        ItemStack prevSlot5 = player.inventory.getItem(5);
        ItemStack prevSlot6 = player.inventory.getItem(6);
        ItemStack prevSlot7 = player.inventory.getItem(7);
        ItemStack prevSlot8 = player.inventory.getItem(8);
        try {
            cfg.armorCombatMode = ModConfig.ArmorCombatMode.AUTO_DETECT;
            cfg.finalDestinationShift = ModConfig.FinalDestinationShiftMode.AUTO_WHEN_WEARING;
            cfg.useRagnarock = true;
            cfg.useSwordOfBadHealth = true;
            cfg.useAote = true;
            cfg.aotvWarpDistance = 7.5;
            cfg.useWand = true;
            cfg.useFlorid = true;
            cfg.useSoulcry = true;
            cfg.useFireVeil = true;
            cfg.meleeBackpedal = true;

            ItemStack wardenHelm = new ItemStack(Items.PLAYER_HEAD);
            wardenHelm.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Warden Helmet"));
            ItemStack crimsonChest = new ItemStack(Items.LEATHER_CHESTPLATE);
            crimsonChest.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Fiery Crimson Chestplate"));
            ItemStack crimsonLegs = new ItemStack(Items.LEATHER_LEGGINGS);
            crimsonLegs.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Fiery Crimson Leggings"));
            ItemStack crimsonBoots = new ItemStack(Items.LEATHER_BOOTS);
            crimsonBoots.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Burning Crimson Boots"));
            EntityEquipment crimsonEq = new EntityEquipment();
            crimsonEq.set(EquipmentSlot.HEAD, wardenHelm);
            crimsonEq.set(EquipmentSlot.CHEST, crimsonChest);
            crimsonEq.set(EquipmentSlot.LEGS, crimsonLegs);
            crimsonEq.set(EquipmentSlot.FEET, crimsonBoots);
            field(LivingEntity.class, "equipment").set(player, crimsonEq);

            ItemStack ragnarock = new ItemStack(Items.GOLDEN_AXE);
            ragnarock.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Withered Ragnarock"));
            ragnarock.set(net.minecraft.core.component.DataComponents.LORE,
                    new net.minecraft.world.item.component.ItemLore(List.of(
                            Component.literal("Ability: Ragnarock  RIGHT CLICK"),
                            Component.literal("Mana Cost: 150"))));
            ItemStack badHealth = new ItemStack(Items.IRON_SWORD);
            badHealth.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Sword of Bad Health"));
            ItemStack katana = new ItemStack(Items.DIAMOND_SWORD);
            katana.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Atomsplit Katana"));
            ItemStack wand = new ItemStack(Items.STICK);
            wand.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Wand of Atonement"));
            ItemStack florid = new ItemStack(Items.GOLDEN_SWORD);
            florid.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Florid Zombie Sword"));
            ItemStack fireVeil = new ItemStack(Items.BLAZE_ROD);
            fireVeil.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Fire Veil Wand"));

            player.inventory.setItem(0, ragnarock);
            player.inventory.setItem(1, wand);
            player.inventory.setItem(2, florid);
            player.inventory.setItem(3, katana);
            player.inventory.setItem(5, fireVeil);
            player.inventory.setItem(6, aotv);
            player.inventory.setItem(8, badHealth);
            player.inventory.setSelectedSlot(3);

            // V40-A: Armor detection & utility exclusion
            require(SkyblockItemResolver.detectArmorProfile(player) == SkyblockItemResolver.ArmorProfile.CRIMSON_WARDEN,
                    "V40-A Detects Crimson + Warden Helmet armor profile automatically");
            var report = local.voidgloom.engine.BossGearInspector.inspect(player, cfg);
            require(report.armorProfile() == SkyblockItemResolver.ArmorProfile.CRIMSON_WARDEN
                            && report.hasRagnarock() && report.hasSwordOfBadHealth()
                            && !report.wearingFinalDestination(),
                    "V40-A ReadinessReport exposes CRIMSON_WARDEN, Ragnarock Axe, and Sword of Bad Health");
            require(SkyblockItemResolver.isRagnarock(ragnarock) && !SkyblockItemResolver.isMeleeFallbackWeapon(ragnarock),
                    "V40-A Ragnarock Axe is excluded from melee fallback weapons");
            require(SkyblockItemResolver.isSwordOfBadHealth(badHealth) && !SkyblockItemResolver.isMeleeFallbackWeapon(badHealth),
                    "V40-A Sword of Bad Health is excluded from melee fallback weapons");

            // V40-B: Combat shift disabled under Crimson + Warden, preserved for Etherwarp shift priming and FD
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, SkyblockItemResolver.ArmorProfile.CRIMSON_WARDEN);
            field(ZealotFarmController.class, "elevationShiftPrimedTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "elevationWarpArmUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "fdSneaking").setBoolean(ctrl, false);
            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                    .set(combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
            var sneakMethod = ZealotFarmController.class.getDeclaredMethod(
                    "computeBossFdSneak",
                    ModConfig.class, boolean.class, Entity.class,
                    Class.forName("local.voidgloom.engine.ZealotFarmController$Adapter"));
            sneakMethod.setAccessible(true);
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
            field(Entity.class, "position").set(boss, new Vec3(0.5, 64.0, 3.0));
            field(ZealotFarmController.class, "tick").setLong(ctrl, 1000L);
            boolean crimsonSneak = Boolean.TRUE.equals(sneakMethod.invoke(ctrl, cfg, false, boss, actions));
            require(!crimsonSneak, "V40-B Crimson + Warden never holds combat shift while meleeing boss");
            field(ZealotFarmController.class, "elevationShiftPrimedTick").setLong(ctrl, 1000L);
            require(Boolean.TRUE.equals(sneakMethod.invoke(ctrl, cfg, false, boss, actions)),
                    "V40-B Crimson + Warden still primes shift during Etherwarp");
            field(ZealotFarmController.class, "elevationShiftPrimedTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, SkyblockItemResolver.ArmorProfile.FINAL_DESTINATION);
            require(Boolean.TRUE.equals(sneakMethod.invoke(ctrl, cfg, true, boss, actions)),
                    "V40-B Final Destination retains combat shift behavior");

            // V40-C: Aggressive safe farm AOTV for Warden Helmet slow movement
            level.blocks = new HashMap<>();
            level.flatTerrain = true;
            var farmMob40 = entity(TestBoss.class, 0.5, 64.0);
            field(Entity.class, "position").set(farmMob40, new Vec3(0.5, 64.0, 7.1));
            field(Entity.class, "blockPosition").set(farmMob40, new BlockPos(0, 64, 7));
            field(Entity.class, "dimensions").set(farmMob40, EntityDimensions.scalable(0.6f, 2.9f));
            level.entities = List.of(farmMob40);
            field(ZealotFarmController.class, "farmTarget").set(ctrl, farmMob40.getUUID());
            field(ZealotFarmController.class, "target").set(ctrl, farmMob40);
            field(ZealotFarmController.class, "farmTargetOnOtherFloor").setBoolean(ctrl, false);
            field(ZealotFarmController.class, "route").set(ctrl, List.of());
            field(ZealotFarmController.class, "routeGoal").set(ctrl, null);
            field(ZealotFarmController.class, "nextTeleport").setLong(ctrl, 0L);
            field(ZealotFarmController.class, "farmWarpsForTarget").setInt(ctrl, 0);
            field(ZealotFarmController.class, "actionBarMana").setInt(ctrl, 1200);
            field(ZealotFarmController.class, "actionBarMaxMana").setInt(ctrl, 1500);
            field(ZealotFarmController.class, "lastActionBarManaTick").setLong(ctrl, 1010L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 1010L);
            field(ZealotFarmController.class, "farmTurnReactUntilTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "liveRenderFrames").setInt(ctrl, 0);
            player.setYRot(0.0f);
            player.setXRot(0.0f);
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, SkyblockItemResolver.ArmorProfile.FINAL_DESTINATION);
            int tpBeforeFd = v8GameMode.uses;
            pathToNear.invoke(actions, new local.voidgloom.core.Frame.Position(0.5, 64.0, 7.1), 2, true, false);
            require(v8GameMode.uses == tpBeforeFd,
                    "V40-C Final Destination does not AOTV warp on a 6.6m farm target (min 7.5m)");
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, SkyblockItemResolver.ArmorProfile.CRIMSON_WARDEN);
            field(ZealotFarmController.class, "nextTeleport").setLong(ctrl, 0L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 1011L);
            player.setYRot(0.0f);
            player.setXRot(0.0f);
            pathToNear.invoke(actions, new local.voidgloom.core.Frame.Position(0.5, 64.0, 7.1), 2, true, false);
            require(v8GameMode.uses == tpBeforeFd + 1 && v8GameMode.useSlot == 6,
                    "V40-C Crimson + Warden aggressively uses AOTV on 6.6m farm target to compensate Warden slow");
            field(ZealotFarmController.class, "farmTarget").set(ctrl, null);
            field(ZealotFarmController.class, "target").set(ctrl, null);

            // V40-D / E / F: State machine tests for Ragnarock (~4s left laser), Bad Health, continuous Wand + Soulcry + Double Skip
            var unitSurvival = new SurvivalController();
            var unitSm = new local.voidgloom.combat.VoidgloomStateMachine(unitSurvival, new java.util.Random(40L));
            List<SurvivalController.Item> usedItems = new java.util.ArrayList<>();
            boolean[] holdRagCalled = { false };
            boolean[] holdKatanaCalled = { false };
            boolean[] cancelRagCalled = { false };
            boolean[] ragChanneling = { false };
            boolean[] ragBuff = { false };
            int[] jumps = { 0 };
            int[] attacks = { 0 };
            boolean[] lastBackMove = { false };
            boolean[] lastFwdMove = { false };
            boolean[] recentlyDamagedFlag = { false };
            local.voidgloom.combat.VoidgloomStateMachine.Actions smActions = new local.voidgloom.combat.VoidgloomStateMachine.Actions() {
                @Override public boolean use(SurvivalController.Item item) {
                    usedItems.add(item);
                    if (item == SurvivalController.Item.RAGNAROCK) {
                        ragChanneling[0] = true;
                    }
                    return true;
                }
                @Override public double aim(local.voidgloom.core.Frame.Position p) { return 0.0; }
                @Override public void move(boolean fwd, boolean back, boolean orbit, boolean jump) {
                    lastFwdMove[0] = fwd;
                    lastBackMove[0] = back;
                    if (jump) jumps[0]++;
                }
                @Override public void pathTo(local.voidgloom.core.Frame.Position d) { }
                @Override public void cancelPath() { }
                @Override public boolean clearSight(local.voidgloom.core.Frame.Position p) { return true; }
                @Override public void attack(boolean shield) { attacks[0]++; }
                @Override public void orbitDirection(int d) { }
                @Override public boolean canBackpedalInMelee() { return true; }
                @Override public boolean crimsonMeleeMode() { return true; }
                @Override public boolean useRagnarockInLaser() { return true; }
                @Override public boolean useSwordOfBadHealth() { return true; }
                @Override public boolean isRagnarockChanneling() { return ragChanneling[0]; }
                @Override public boolean isRagnarockBuffActive() { return ragBuff[0]; }
                @Override public void holdRagnarock() { holdRagCalled[0] = true; }
                @Override public void holdKatana() { holdKatanaCalled[0] = true; }
                @Override public void cancelRagnarockChannel() { cancelRagCalled[0] = true; ragChanneling[0] = false; }
                @Override public boolean recentlyDamaged() { return recentlyDamagedFlag[0]; }
                @Override public boolean useFireVeilDps() { return true; }
                @Override public boolean useTerminatorForShield() { return true; }
                @Override public boolean standAndJumpRadiation() { return true; }
            };
            UUID bossId40 = UUID.randomUUID();
            var playerPos40 = new local.voidgloom.core.Frame.Position(0, 64, 0);
            var eyePos40 = new local.voidgloom.core.Frame.Position(0, 65.6, 0);
            var bossClose24 = new local.voidgloom.core.Frame.Position(0, 64, 2.4);
            var bossComfort31 = new local.voidgloom.core.Frame.Position(0, 64, 3.1);
            var bossPosLaserFar = new local.voidgloom.core.Frame.Position(0, 64, 6.0);

            // V40-D1: Crimson melee spacing keeps 2.70..3.35m instead of hugging too closely
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 80L, 190_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.UNKNOWN, 0, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossClose24, 0f, 0f, 0.90, false, 1),
                    smActions);
            require(!lastFwdMove[0] && lastBackMove[0],
                    "V40-D Crimson melee backs off at 2.4m so boss is not face-hugging");
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 81L, 185_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.UNKNOWN, 0, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossComfort31, 0f, 0f, 0.90, false, 1),
                    smActions);
            require(!lastFwdMove[0] && !lastBackMove[0],
                    "V40-D Crimson melee holds comfortable reach at 3.1m");

            // V40-D2: Live ClientSampler starts Radiation.ACTIVE on tick 1 -> pre-laser melee keeps swinging while HP drops (no Bad Health self-harm)
            usedItems.clear();
            attacks[0] = 0;
            var bossPosRag36 = new local.voidgloom.core.Frame.Position(0, 64, 3.6);
            var bossPosRag54 = new local.voidgloom.core.Frame.Position(0, 64, 5.4);
            long[] prepHps = { 175_000_000L, 165_000_000L, 155_000_000L, 148_000_000L };
            long[] prepTicks = { 100L, 110L, 120L, 130L };
            for (int i = 0; i < prepTicks.length; i++) {
                unitSm.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, bossId40, prepTicks[i], prepHps[i], null,
                                FightTracker.Shield.CLEARED, null, 1, false,
                                FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossComfort31, 0f, 0f, 0.90, false, 1),
                        smActions);
            }
            require(attacks[0] >= 4 && !usedItems.contains(SurvivalController.Item.RAGNAROCK)
                            && !usedItems.contains(SurvivalController.Item.BAD_HEALTH),
                    "V40-D2 Pre-laser melee keeps attacking across early ACTIVE ticks while HP drops: attacks="
                            + attacks[0] + ", used=" + usedItems);

            // V40-D3: Once HP stalls for 7 ticks, backs out cleanly; waits if recentlyDamaged or <4.8m, then casts Ragnarock safely at 5.4m
            usedItems.clear();
            for (long t = 131L; t <= 137L; t++) {
                unitSm.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, bossId40, t, 148_000_000L, null,
                                FightTracker.Shield.CLEARED, null, 1, false,
                                FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossPosRag36, 0f, 0f, 0.85, false, 1),
                        smActions);
            }
            recentlyDamagedFlag[0] = true;
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 138L, 148_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossPosRag54, 0f, 0f, 0.85, false, 1),
                    smActions);
            require(!usedItems.contains(SurvivalController.Item.RAGNAROCK),
                    "V40-D3 Ragnarock waits when recentlyDamaged=true");

            recentlyDamagedFlag[0] = false;
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 139L, 148_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossPosRag36, 0f, 0f, 0.85, false, 1),
                    smActions);
            require(!usedItems.contains(SurvivalController.Item.RAGNAROCK) && lastBackMove[0],
                    "V40-D3 Ragnarock backs out from 3.6m before casting instead of taking AoE damage");

            usedItems.clear();
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 142L, 148_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossPosRag54, 0f, 0f, 0.85, false, 1),
                    smActions);
            require(usedItems.contains(SurvivalController.Item.RAGNAROCK) && ragChanneling[0],
                    "V40-D3 Ragnarock fires cleanly once HP stalls and safe spacing (5.4m) is reached: used=" + usedItems);

            // During channel + laser at altitude -> holds Ragnarock, jumps over beam, and blocks swaps
            usedItems.clear();
            var ctxLaserJump40 = new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossPosLaserFar, 0f, 0f, 0.75, true, 1);
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 145L, 148_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false), ctxLaserJump40, smActions);
            require(holdRagCalled[0] && jumps[0] >= 1 && usedItems.isEmpty(),
                    "V40-D Holds Ragnarock without hotbar swaps while still jumping laser beams");

            // Critical HP < 0.38 cancels Ragnarock channel for emergency heal
            var ctxLowHp40 = new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossPosLaserFar, 0f, 0f, 0.35, false, 1);
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 148L, 148_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false), ctxLowHp40, smActions);
            require(cancelRagCalled[0] && usedItems.contains(SurvivalController.Item.FLORID),
                    "V40-D Critical HP (<0.38) cancels Ragnarock channel to use Florid healing");

            // V40-D4: post-Ragnarock prep at end of laser (elapsed >= 122) casts Bad Health and pre-holds Katana
            var ctxLaserState40 = new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossPosLaserFar, 0f, 0f, 0.85, false, 1);
            ragChanneling[0] = false;
            ragBuff[0] = true;
            holdKatanaCalled[0] = false;
            usedItems.clear();
            for (long t = 222L; t <= 226L; t++) {
                unitSm.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, bossId40, t, 148_000_000L, null,
                                FightTracker.Shield.CLEARED, null, 1, false,
                                FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false), ctxLaserState40, smActions);
            }
            require(usedItems.contains(SurvivalController.Item.BAD_HEALTH) && holdKatanaCalled[0],
                    "V40-D4 Post-Ragnarock end-of-laser prep activates Sword of Bad Health and pre-holds Katana: used=" + usedItems);

            // Controller checks: Ultimate Wise V mana cost (150 < 25% of 1000), ActionBar CASTING IN 2s, and chat cancel
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, SkyblockItemResolver.ArmorProfile.CRIMSON_WARDEN);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 1070L);
            field(ZealotFarmController.class, "actionBarMana").setInt(ctrl, 180);
            field(ZealotFarmController.class, "actionBarMaxMana").setInt(ctrl, 1000);
            field(ZealotFarmController.class, "lastActionBarManaTick").setLong(ctrl, 1070L);
            require(actions.useRagnarockInLaser(),
                    "V40-D Lore mana cost (Ultimate Wise V = 150) allows Ragnarock at 180/1000 mana (<25%)");
            field(ZealotFarmController.class, "ragnarockCastStartTick").setLong(ctrl, 1050L);
            field(ZealotFarmController.class, "ragnarockChannelUntilTick").setLong(ctrl, 1126L);
            player.inventory.setSelectedSlot(0);
            require(!actions.use(SurvivalController.Item.KATANA) && player.inventory.getSelectedSlot() == 0,
                    "V40-D4 Ironclad lock blocks Soulcry from stealing slot 0 while Ragnarock channels");
            actions.holdKatana();
            require(player.inventory.getSelectedSlot() == 0,
                    "V40-D4 Ironclad lock blocks holdKatana from leaving slot 0 while Ragnarock channels");
            ZealotFarmController.onActionBar(Component.literal("6,833/6,833❤  1,169❈ Defense  CASTING IN 2s  400/1,000✎ Mana"));
            require(field(ZealotFarmController.class, "ragnarockChannelUntilTick").getLong(ctrl) >= 1126L,
                    "V40-D Action bar CASTING IN 2s maintains/extends active ragnarockChannelUntilTick");
            field(ZealotFarmController.class, "lastAbilityAttemptMs").setLong(ctrl, 0L);
            field(ZealotFarmController.class, "lastKatanaCastMs").setLong(ctrl, 0L);
            field(ZealotFarmController.class, "ragnarockBuffUntilTick").setLong(ctrl, 1300L);
            ZealotFarmController.onChatMessage("Ragnarock was cancelled due to taking damage!");
            require(field(ZealotFarmController.class, "ragnarockChannelUntilTick").getLong(ctrl) < 0L
                            && field(ZealotFarmController.class, "ragnarockBuffUntilTick").getLong(ctrl) < 0L,
                    "V40-D Ragnarock damage cancellation chat works even >1200ms after cast");
            ZealotFarmController.onActionBar(Component.literal("6,833/6,833❤  1,169❈ Defense  CASTING IN 2s  400/1,000✎ Mana"));
            require(field(ZealotFarmController.class, "ragnarockChannelUntilTick").getLong(ctrl) < 0L,
                    "V40-D4 Stale CASTING IN action bar never resurrects a cancelled Ragnarock channel");

            // V40-E & V40-F: 3-tier Crimson healing preserves Vitality for Wand before proactive Florid; Bad Health weaves >= 0.55
            ragChanneling[0] = false;
            ragBuff[0] = true;
            usedItems.clear();
            var ctxCloseLow40 = new local.voidgloom.combat.VoidgloomStateMachine.Context(
                    playerPos40, eyePos40, bossComfort31, 0f, 0f, 0.52, false, 1);
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 400L, 90_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false), ctxCloseLow40, smActions);
            require(usedItems.contains(SurvivalController.Item.WAND)
                            && !usedItems.contains(SurvivalController.Item.FLORID)
                            && !usedItems.contains(SurvivalController.Item.BAD_HEALTH),
                    "V40-E Wand runs before proactive Florid at 0.52 HP and Bad Health waits above 0.55: " + usedItems);
            usedItems.clear();
            var ctxCloseProactive40 = new local.voidgloom.combat.VoidgloomStateMachine.Context(
                    playerPos40, eyePos40, bossComfort31, 0f, 0f, 0.43, false, 1);
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 401L, 90_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false), ctxCloseProactive40, smActions);
            require(usedItems.contains(SurvivalController.Item.FLORID)
                            && !usedItems.contains(SurvivalController.Item.BAD_HEALTH),
                    "V40-E Proactive Florid fires at 0.43 HP when Wand is on cooldown: " + usedItems);

            usedItems.clear();
            unitSurvival.rescheduleWand(420L);
            var ctxCloseHealthy40 = new local.voidgloom.combat.VoidgloomStateMachine.Context(
                    playerPos40, eyePos40, bossComfort31, 0f, 0f, 0.90, false, 1);
            for (long t = 420L; t <= 422L; t++) {
                unitSm.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, bossId40, t, 85_000_000L - (t - 420L) * 2_000_000L, null,
                                FightTracker.Shield.CLEARED, null, 1, false,
                                FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false), ctxCloseHealthy40, smActions);
            }
            require(usedItems.contains(SurvivalController.Item.WAND)
                            && usedItems.contains(SurvivalController.Item.BAD_HEALTH)
                            && !usedItems.contains(SurvivalController.Item.FIRE_VEIL),
                    "V40-E/F Crimson DPS weaves continuous Wand + Soulcry + Sword of Bad Health while skipping Fire Veil during phase-skip burst: "
                            + usedItems);

            // V40-F: Soulcry still runs in Crimson Hitshield even when hitsLeft=10 (early Katana finish) and Wand is NOT deferred at 85% HP
            usedItems.clear();
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 560L, 70_000_000L, 10,
                            FightTracker.Shield.ACTIVE, null, 2, false,
                            FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, new local.voidgloom.core.Frame.Position(0, 64, 6.0), 0f, 0f, 0.85, false, 1),
                    smActions);
            require(usedItems.contains(SurvivalController.Item.WAND)
                            || usedItems.contains(SurvivalController.Item.KATANA),
                    "V40-F Crimson Hitshield keeps Wand upkeep and Soulcry active even below 15 hits: " + usedItems);
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 561L, 70_000_000L, 8,
                            FightTracker.Shield.ACTIVE, null, 2, false,
                            FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, new local.voidgloom.core.Frame.Position(0, 64, 6.0), 0f, 0f, 0.85, false, 1),
                    smActions);
            require(usedItems.contains(SurvivalController.Item.WAND) && usedItems.contains(SurvivalController.Item.KATANA),
                    "V40-F Crimson Hitshield runs both Wand and Soulcry without healthy deferral: " + usedItems);

            // V40-D6: Routine Wand is deferred on Ragnarock trigger tick (726 >= 560+120 and >= 142+400)
            ragBuff[0] = false;
            ragChanneling[0] = false;
            recentlyDamagedFlag[0] = false;
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 700L, 50_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 2, false,
                            FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false), ctxLaserState40, smActions);
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 701L, 50_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 2, false,
                            FightTracker.Radiation.ACTIVE, 2, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossComfort31, 0f, 0f, 0.96, false, 1),
                    smActions);
            for (long t = 711L; t <= 718L; t++) {
                unitSm.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, bossId40, t, 50_000_000L, null,
                                FightTracker.Shield.CLEARED, null, 2, false,
                                FightTracker.Radiation.ACTIVE, 2, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossComfort31, 0f, 0f, 0.96, false, 1),
                        smActions);
            }
            usedItems.clear();
            unitSm.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, bossId40, 726L, 50_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 2, false,
                            FightTracker.Radiation.ACTIVE, 2, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(playerPos40, eyePos40, bossPosRag54, 0f, 0f, 0.85, false, 1),
                    smActions);
            require(usedItems.contains(SurvivalController.Item.RAGNAROCK)
                            && !usedItems.contains(SurvivalController.Item.WAND),
                    "V40-D6 Routine Wand is deferred on Ragnarock trigger tick so Wand never starves Ragnarock: " + usedItems);
        } finally {
            cfg.armorCombatMode = prevArmorMode;
            cfg.finalDestinationShift = prevFdShift;
            cfg.useRagnarock = prevRagnarock;
            cfg.useSwordOfBadHealth = prevBadHealth;
            cfg.useAote = prevUseAote;
            cfg.aotvWarpDistance = prevAotvDist;
            cfg.useWand = prevUseWand;
            cfg.useFlorid = prevUseFlorid;
            cfg.useSoulcry = prevUseSoulcry;
            cfg.useFireVeil = prevUseFireVeil;
            cfg.meleeBackpedal = prevBackpedal;
            level.blocks = prevBlocks;
            level.flatTerrain = prevFlat;
            level.entities = prevEntities;
            field(LivingEntity.class, "equipment").set(player, prevEquipment);
            player.inventory.setItem(0, prevSlot0);
            player.inventory.setItem(1, prevSlot1);
            player.inventory.setItem(2, prevSlot2);
            player.inventory.setItem(3, prevSlot3);
            player.inventory.setItem(5, prevSlot5);
            player.inventory.setItem(6, prevSlot6);
            player.inventory.setItem(7, prevSlot7);
            player.inventory.setItem(8, prevSlot8);
            player.inventory.setSelectedSlot(3);
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, SkyblockItemResolver.ArmorProfile.STANDARD);
            field(ZealotFarmController.class, "ragnarockChannelUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "ragnarockBuffUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "farmTarget").set(ctrl, null);
            field(ZealotFarmController.class, "target").set(ctrl, null);
            field(ZealotFarmController.class, "nextTeleport").setLong(ctrl, 0L);
        }
        System.out.println("PASS V40 Crimson + Warden armor detection, Ragnarock Axe, Sword of Bad Health and Phase Skip");
    }

    private static void verifyV39EmptyPatrolStability(
            Minecraft client,
            TestLevel level,
            TestPlayer player,
            Options options,
            Object ctrl,
            local.voidgloom.combat.VoidgloomStateMachine.Actions actions,
            java.lang.reflect.Method pathToNear) throws Exception {
        Map<BlockPos, BlockState> prevBlocks = level.blocks;
        boolean prevFlat = level.flatTerrain;
        List<Entity> prevEntities = level.entities;
        try {
            Map<BlockPos, BlockState> floor39 = new HashMap<>();
            for (int x = -18; x <= 18; x++) {
                for (int z = -18; z <= 24; z++) {
                    floor39.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
                }
            }
            level.blocks = floor39;
            level.flatTerrain = false;
            level.entities = List.of();
            field(ZealotFarmController.class, "farmTarget").set(ctrl, null);
            field(ZealotFarmController.class, "target").set(ctrl, null);
            field(ZealotFarmController.class, "patrolGoal").set(ctrl, null);
            field(ZealotFarmController.class, "route").set(ctrl, List.of());
            field(ZealotFarmController.class, "routeGoal").set(ctrl, null);
            field(ZealotFarmController.class, "roamExploreAngleInitialized").setBoolean(ctrl, false);
            field(ZealotFarmController.class, "nextPatrolSearchTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "consecutivePatrolFailures").setInt(ctrl, 0);
            field(ZealotFarmController.class, "committedStrafeDir").setInt(ctrl, 0);
            field(ZealotFarmController.class, "committedStrafeUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "wallPushTicks").setInt(ctrl, 0);
            ((java.util.Collection<?>) field(ZealotFarmController.class, "recentRoamSpots").get(ctrl)).clear();
            ((java.util.Collection<?>) field(ZealotFarmController.class, "recentFailedPatrolGoals").get(ctrl)).clear();

            // V39-A: Patrol initializes roam heading from player's current facing yaw (+Z, yaw=0) instead of whipping East
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
            field(Entity.class, "onGround").setBoolean(player, true);
            player.setYRot(0.0f);
            player.setXRot(0.0f);
            var patrolMethod = ZealotFarmController.class.getDeclaredMethod(
                    "patrolAroundAnchor", Minecraft.class, actions.getClass());
            patrolMethod.setAccessible(true);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 900L);
            patrolMethod.invoke(ctrl, client, actions);
            BlockPos forwardGoal39 = (BlockPos) field(ZealotFarmController.class, "patrolGoal").get(ctrl);
            require(forwardGoal39 != null && forwardGoal39.getZ() > 4,
                    "V39-A Empty patrol initializes explore direction from player facing (+Z) instead of snapping sideways: goal="
                            + forwardGoal39);

            // V39-B: Turning toward a sideways patrol route or colliding with a wall in patrolMode NEVER presses A/D/S
            List<BlockPos> sidewaysRoute = List.of(
                    new BlockPos(0, 64, 0), new BlockPos(1, 64, 0), new BlockPos(2, 64, 0),
                    new BlockPos(3, 64, 0), new BlockPos(4, 64, 0), new BlockPos(5, 64, 0));
            field(ZealotFarmController.class, "patrolGoal").set(ctrl, new BlockPos(5, 64, 0));
            field(ZealotFarmController.class, "route").set(ctrl, sidewaysRoute);
            field(ZealotFarmController.class, "routeGoal").set(ctrl, new BlockPos(5, 64, 0));
            field(ZealotFarmController.class, "routeIndex").setInt(ctrl, 1);
            field(ZealotFarmController.class, "wallPushTicks").setInt(ctrl, 5);
            player.setYRot(0.0f); // Facing +Z while patrol route goes +X (90 degrees left)
            options.keyUp.setDown(false);
            options.keyDown.setDown(false);
            options.keyLeft.setDown(false);
            options.keyRight.setDown(false);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 902L);
            pathToNear.invoke(actions, new local.voidgloom.core.Frame.Position(5.5, 64.0, 0.5), 2, false, false);
            require(!options.keyLeft.isDown() && !options.keyRight.isDown() && !options.keyDown.isDown(),
                    "V39-B Patrol route turning/wall-touch never strafes left/right or backpedals: L="
                            + options.keyLeft.isDown() + ", R=" + options.keyRight.isDown()
                            + ", B=" + options.keyDown.isDown());

            // V39-C: Failed unreachable patrol goal arms nextPatrolSearchTick cooldown instead of thrashing on next tick
            Map<BlockPos, BlockState> blockedRoom39 = new HashMap<>(floor39);
            for (int wx = -18; wx <= 18; wx++) {
                for (int wy = 64; wy <= 66; wy++) {
                    blockedRoom39.put(new BlockPos(wx, wy, 4), Blocks.STONE.defaultBlockState());
                }
            }
            level.blocks = blockedRoom39;
            field(ZealotFarmController.class, "patrolGoal").set(ctrl, new BlockPos(0, 64, 12));
            field(ZealotFarmController.class, "route").set(ctrl, List.of());
            field(ZealotFarmController.class, "routeGoal").set(ctrl, null);
            field(ZealotFarmController.class, "nextPatrolSearchTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 910L);
            pathToNear.invoke(actions, new local.voidgloom.core.Frame.Position(0.5, 64.0, 12.5), 2, false, false);
            long patrolCooldownUntil = field(ZealotFarmController.class, "nextPatrolSearchTick").getLong(ctrl);
            require(field(ZealotFarmController.class, "patrolGoal").get(ctrl) == null && patrolCooldownUntil > 910L,
                    "V39-C Failed patrol goal sets search cooldown instead of immediately whipping to a new goal: until="
                            + patrolCooldownUntil);

            // V39-D: Non-patrol route steering does not lock committedStrafeDir for 14-22 ticks or strafe while turning
            level.blocks = floor39;
            var routeMob39 = entity(TestBoss.class, 5.5, 64.0);
            field(Entity.class, "position").set(routeMob39, new Vec3(5.5, 64.0, 0.5));
            field(Entity.class, "blockPosition").set(routeMob39, new BlockPos(5, 64, 0));
            field(ZealotFarmController.class, "farmTarget").set(ctrl, routeMob39.getUUID());
            field(ZealotFarmController.class, "target").set(ctrl, routeMob39);
            field(ZealotFarmController.class, "route").set(ctrl, sidewaysRoute);
            field(ZealotFarmController.class, "routeGoal").set(ctrl, new BlockPos(5, 64, 0));
            field(ZealotFarmController.class, "routeIndex").setInt(ctrl, 1);
            field(ZealotFarmController.class, "committedStrafeDir").setInt(ctrl, 0);
            field(ZealotFarmController.class, "committedStrafeUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "wallPushTicks").setInt(ctrl, 0);
            player.setYRot(0.0f);
            options.keyLeft.setDown(false);
            options.keyRight.setDown(false);
            var steerMethod = actions.getClass().getDeclaredMethod(
                    "steerAlongActiveRoute", double.class, boolean.class, double.class, int.class);
            steerMethod.setAccessible(true);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 920L);
            steerMethod.invoke(actions, 75.0, false, 55.0, 4);
            require(!options.keyLeft.isDown() && !options.keyRight.isDown()
                            && field(ZealotFarmController.class, "committedStrafeDir").getInt(ctrl) == 0,
                    "V39-D Route steering never strafes while still turning (lookAngle >= maxFwdAngle) and never locks committedStrafeDir");
        } finally {
            level.blocks = prevBlocks;
            level.flatTerrain = prevFlat;
            level.entities = prevEntities;
            field(ZealotFarmController.class, "farmTarget").set(ctrl, null);
            field(ZealotFarmController.class, "target").set(ctrl, null);
            field(ZealotFarmController.class, "patrolGoal").set(ctrl, null);
            field(ZealotFarmController.class, "route").set(ctrl, List.of());
            field(ZealotFarmController.class, "routeGoal").set(ctrl, null);
            field(ZealotFarmController.class, "wallPushTicks").setInt(ctrl, 0);
            field(ZealotFarmController.class, "nextPatrolSearchTick").setLong(ctrl, -100L);
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
            player.setYRot(0.0f);
        }
        System.out.println("PASS V39 calm empty-area patrol steering, heading continuity, and non-oscillating route steering");
    }

    private static void verifyV41VitalityProtectionAndBuffs(
            Minecraft client,
            TestLevel level,
            TestPlayer player,
            Options options,
            ModConfig cfg,
            TestGameMode v8GameMode,
            Object ctrl) throws Exception {
        boolean prevUseTuba = cfg.useWeirdTuba;
        boolean prevUseBadHealth = cfg.useSwordOfBadHealth;
        boolean prevUseRagnarock = cfg.useRagnarock;
        boolean prevUseWand = cfg.useWand;
        boolean prevUseFlorid = cfg.useFlorid;
        boolean prevUseSoulcry = cfg.useSoulcry;
        var prevArmor = field(ZealotFarmController.class, "liveArmorProfile").get(ctrl);
        var prevS0 = player.inventory.getItem(0);
        var prevS2 = player.inventory.getItem(2);
        var prevS5 = player.inventory.getItem(5);
        var prevS6 = player.inventory.getItem(6);
        var prevS7 = player.inventory.getItem(7);
        try {
            // V41-A: SkyblockItemResolver.isWeirdTuba & ModConfig.useWeirdTuba default
            ItemStack weirdTuba = new ItemStack(Items.GOLDEN_HORSE_ARMOR);
            weirdTuba.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Weird Tuba"));
            ItemStack wandStack = new ItemStack(Items.BLAZE_ROD);
            wandStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Wand of Atonement"));
            ItemStack floridStack = new ItemStack(Items.GOLDEN_SWORD);
            floridStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Florid Zombie Sword"));
            ItemStack badHealthStack = new ItemStack(Items.IRON_SWORD);
            badHealthStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Sword of Bad Health"));
            ItemStack ragStack = new ItemStack(Items.GOLDEN_AXE);
            ragStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Withered Ragnarock"));
            ItemStack katanaStack = new ItemStack(Items.DIAMOND_SWORD);
            katanaStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Fabled Atomsplit Katana"));
            require(SkyblockItemResolver.isWeirdTuba(weirdTuba)
                            && !SkyblockItemResolver.isMeleeFallbackWeapon(weirdTuba),
                    "V41-A SkyblockItemResolver recognizes Weird Tuba and excludes it from melee fallback");
            require(new ModConfig().useWeirdTuba, "V41-A ModConfig.useWeirdTuba defaults to true");

            // V41-B: 3-tier SurvivalController Crimson priority (Emergency Florid <0.38 > Wand > Proactive Florid <=0.46)
            cfg.useWand = true;
            cfg.useFlorid = true;
            var surv = new SurvivalController();
            List<SurvivalController.Item> used41 = new java.util.ArrayList<>();
            SurvivalController.Actions recActions = item -> {
                used41.add(item);
                return true;
            };
            require(surv.update(10L, 0.52, true, false, true, recActions)
                            && used41.getLast() == SurvivalController.Item.WAND,
                    "V41-B At 0.52 HP in Crimson mode, Wand casts BEFORE proactive Florid: " + used41);
            used41.clear();
            require(surv.update(11L, 0.35, true, false, true, recActions)
                            && used41.getLast() == SurvivalController.Item.FLORID,
                    "V41-B At critical <0.38 HP, Emergency Florid fires immediately even with Wand ready: " + used41);
            var survWandFirst = new SurvivalController();
            used41.clear();
            require(survWandFirst.update(20L, 0.43, true, false, true, recActions)
                            && used41.getLast() == SurvivalController.Item.WAND,
                    "V41-B At 0.43 HP (>=0.38) with Wand ready, Wand runs BEFORE proactive Florid: " + used41);
            used41.clear();
            require(survWandFirst.update(21L, 0.43, true, false, true, recActions)
                            && used41.getLast() == SurvivalController.Item.FLORID,
                    "V41-B On next tick after Wand is active, proactive Florid fires at 0.43 HP: " + used41);

            // V41-C: Pre-laser melee continues throughout Radiation.PREPARING (even if nametag HP stalls),
            // backs out & casts Ragnarock after Radiation.ACTIVE starts, and skips Ragnarock if foreign lasers active
            cfg.useWeirdTuba = true;
            cfg.useSwordOfBadHealth = true;
            cfg.useRagnarock = true;
            cfg.useSoulcry = true;
            boolean[] foreignLaser = { false };
            boolean[] ragChanneling = { false };
            boolean[] ragBuff = { false };
            boolean[] canAffordFlorid = { true };
            boolean[] needsVit = { false };
            boolean[] backpedalAllowed = { false };
            boolean[] movedOrbit = { false };
            int[] smAttacks = { 0 };
            List<SurvivalController.Item> smUsed = new java.util.ArrayList<>();
            var sm41 = new local.voidgloom.combat.VoidgloomStateMachine(new SurvivalController(), new java.util.Random(41L));
            var smAct41 = new local.voidgloom.combat.VoidgloomStateMachine.Actions() {
                @Override public boolean use(SurvivalController.Item item) {
                    if (item == SurvivalController.Item.FLORID && !canAffordFlorid[0]) {
                        return false;
                    }
                    smUsed.add(item);
                    if (item == SurvivalController.Item.RAGNAROCK) ragChanneling[0] = true;
                    return true;
                }
                @Override public double aim(local.voidgloom.core.Frame.Position p) { return 0.0; }
                @Override public void move(boolean fwd, boolean back, boolean orbit, boolean jump) { movedOrbit[0] = orbit; }
                @Override public void pathTo(local.voidgloom.core.Frame.Position d) { }
                @Override public void cancelPath() { }
                @Override public boolean clearSight(local.voidgloom.core.Frame.Position p) { return true; }
                @Override public void attack(boolean shield) { smAttacks[0]++; }
                @Override public void orbitDirection(int d) { }
                @Override public boolean crimsonMeleeMode() { return true; }
                @Override public boolean standAndJumpRadiation() { return true; }
                @Override public boolean useRagnarockInLaser() { return true; }
                @Override public boolean useSwordOfBadHealth() { return true; }
                @Override public boolean useWeirdTuba() { return true; }
                @Override public boolean hasForeignLaserNearby() { return foreignLaser[0]; }
                @Override public boolean isRagnarockChanneling() { return ragChanneling[0]; }
                @Override public boolean isRagnarockBuffActive() { return ragBuff[0]; }
                @Override public void cancelRagnarockChannel() { ragChanneling[0] = false; }
                @Override public boolean canAffordFlorid() { return canAffordFlorid[0]; }
                @Override public boolean needsDrainVitality() { return needsVit[0]; }
                @Override public boolean canBackpedalInMelee() { return backpedalAllowed[0]; }
                @Override public boolean useTerminatorForShield() { return true; }
            };
            UUID boss41 = UUID.randomUUID();
            var pPos = new local.voidgloom.core.Frame.Position(0, 64, 0);
            var eyePos = new local.voidgloom.core.Frame.Position(0, 65.6, 0);
            var bossAt32 = new local.voidgloom.core.Frame.Position(0, 64, 3.2);
            var bossAt56 = new local.voidgloom.core.Frame.Position(0, 64, 5.6);
            var bossTooClose = new local.voidgloom.core.Frame.Position(0, 64, 1.5);
            for (long t = 100L; t <= 122L; t++) {
                sm41.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, boss41, t, 155_000_000L, null,
                                FightTracker.Shield.CLEARED, null, 1, false,
                                FightTracker.Radiation.PREPARING, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(pPos, eyePos, bossAt32, 0f, 0f, 0.90, false, 1),
                        smAct41);
            }
            require(smAttacks[0] >= 18 && !smUsed.contains(SurvivalController.Item.RAGNAROCK),
                    "V41-C Pre-laser melee keeps attacking through 23t of Radiation.PREPARING before beams spawn: attacks="
                            + smAttacks[0] + ", used=" + smUsed);

            // Foreign laser blocks Ragnarock start
            foreignLaser[0] = true;
            smUsed.clear();
            for (long t = 123L; t <= 135L; t++) {
                sm41.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, boss41, t, 155_000_000L, null,
                                FightTracker.Shield.CLEARED, null, 1, false,
                                FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(pPos, eyePos, bossAt56, 0f, 0f, 0.90, false, 1),
                        smAct41);
            }
            require(!smUsed.contains(SurvivalController.Item.RAGNAROCK),
                    "V41-C Foreign laser beams block Ragnarock cast instead of eating 24-beam overlap damage");

            // Clear foreign laser -> Ragnarock fires cleanly once ACTIVE settles
            foreignLaser[0] = false;
            smUsed.clear();
            sm41.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss41, 136L, 155_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(pPos, eyePos, bossAt56, 0f, 0f, 0.90, false, 1),
                    smAct41);
            require(smUsed.contains(SurvivalController.Item.RAGNAROCK) && ragChanneling[0],
                    "V41-C Once foreign lasers clear and beams active, Ragnarock starts cleanly: " + smUsed);

            // Channeling blocks Weird Tuba & Sword of Bad Health; post-channel DPS weaves Weird Tuba + Bad Health
            smUsed.clear();
            sm41.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss41, 138L, 155_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(pPos, eyePos, bossAt56, 0f, 0f, 0.90, false, 1),
                    smAct41);
            require(smUsed.isEmpty(),
                    "V41-D Active Ragnarock channel blocks Weird Tuba / Bad Health / Soulcry swaps: " + smUsed);

            ragChanneling[0] = false;
            ragBuff[0] = true;
            smUsed.clear();
            for (long t = 230L; t <= 234L; t++) {
                sm41.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, boss41, t, 140_000_000L, null,
                                FightTracker.Shield.CLEARED, null, 1, false,
                                FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(pPos, eyePos, bossAt32, 0f, 0f, 0.58, false, 1),
                        smAct41);
            }
            require(smUsed.contains(SurvivalController.Item.WEIRD_TUBA)
                            && smUsed.contains(SurvivalController.Item.BAD_HEALTH),
                    "V41-D Crimson DPS continuously weaves Weird Tuba + Sword of Bad Health at 0.58 HP: " + smUsed);

            // V41-E: Close-range strafe when < 2.05m and backpedal blocked
            movedOrbit[0] = false;
            sm41.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss41, 236L, 130_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(pPos, eyePos, bossTooClose, 0f, 0f, 0.80, false, 1),
                    smAct41);
            require(movedOrbit[0], "V41-E Close boss (<2.05m) with blocked backpedal enables lateral strafe");

            // V41-F: Hitshield stays on safe Terminator at 0.34 HP without pulling into lethal melee,
            // and only takes early Katana finish when healthy (>=0.55 HP)
            canAffordFlorid[0] = false;
            needsVit[0] = true;
            smAttacks[0] = 0;
            var bossAt65 = new local.voidgloom.core.Frame.Position(0, 64, 6.5);
            for (long t = 300L; t <= 303L; t++) {
                sm41.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, boss41, t, 120_000_000L, null,
                                FightTracker.Shield.ACTIVE, 80, 2, false,
                                FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(pPos, eyePos, bossAt65, 0f, 0f, 0.34, false, 1),
                        smAct41);
            }
            require(sm41.isTerminatorActive() && smAttacks[0] == 0,
                    "V41-F Critical HP (0.34) stays on safe Terminator instead of pulling into point-blank melee: attacks=" + smAttacks[0]);
            sm41.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss41, 304L, 120_000_000L, null,
                            FightTracker.Shield.ACTIVE, 10, 2, false,
                            FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(pPos, eyePos, bossAt65, 0f, 0f, 0.40, false, 1),
                    smAct41);
            require(sm41.isTerminatorActive(),
                    "V41-F Low HP (0.40 < 0.55) at 10 hits keeps Terminator instead of rushing melee");
            sm41.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss41, 305L, 120_000_000L, null,
                            FightTracker.Shield.ACTIVE, 10, 2, false,
                            FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(pPos, eyePos, bossAt32, 0f, 0f, 0.85, false, 1),
                    smAct41);
            require(!sm41.isTerminatorActive(),
                    "V41-F Healthy Crimson (0.85 >= 0.55) at <=16 hits switches to Katana early finish");

            // V41-G: Controller Florid cooldown parsing + Vitality reserve + Weird Tuba cooldown parsing + Ragnarock hurt cancel
            player.inventory.setItem(0, katanaStack);
            player.inventory.setItem(2, floridStack);
            player.inventory.setItem(5, weirdTuba);
            player.inventory.setItem(6, wandStack);
            player.inventory.setItem(7, ragStack);
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, SkyblockItemResolver.ArmorProfile.CRIMSON_WARDEN);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 2000L);
            field(ZealotFarmController.class, "combatClockOffset").setLong(ctrl, 0L);
            field(ZealotFarmController.class, "hasCombatClock").setBoolean(ctrl, true);
            field(ZealotFarmController.class, "actionBarVitality").setInt(ctrl, 40);
            field(ZealotFarmController.class, "actionBarMaxVitality").setInt(ctrl, 115);
            field(ZealotFarmController.class, "lastActionBarVitalityTick").setLong(ctrl, 2000L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "actionBarMana").setInt(ctrl, 900);
            field(ZealotFarmController.class, "actionBarMaxMana").setInt(ctrl, 1000);
            field(ZealotFarmController.class, "lastActionBarManaTick").setLong(ctrl, 2000L);
            var ctrlSurvival = (SurvivalController) field(ZealotFarmController.class, "survival").get(ctrl);
            var ctrlAdapter = (SurvivalController.Actions) newAdapterForChecks(ctrl, client);
            field(ZealotFarmController.class, "actionBarHp").setInt(ctrl, 2400);
            field(ZealotFarmController.class, "actionBarMaxHp").setInt(ctrl, 4000);
            field(ZealotFarmController.class, "lastActionBarHpTick").setLong(ctrl, 2000L);
            player.healthOverride = 60.0f; // 0.60 >= 0.38 -> must reserve 25 VIT for ready Wand
            ctrlSurvival.rescheduleWand(2000L);
            require(!ctrlAdapter.use(SurvivalController.Item.FLORID),
                    "V41-G Florid at 0.60 HP with only 40 VIT reserves 25 VIT for ready Wand");
            field(ZealotFarmController.class, "lastAbilityAttemptItem").set(ctrl, SurvivalController.Item.FLORID);
            field(ZealotFarmController.class, "lastAbilityAttemptMs").setLong(ctrl, System.currentTimeMillis());
            ZealotFarmController.onChatMessage("This ability is on cooldown for 15s.");
            long floridCdAt = field(SurvivalController.class, "nextFlorid").getLong(ctrlSurvival);
            require(floridCdAt >= 2000L + 290L,
                    "V41-G Chat 'on cooldown for 15s' reschedules Florid instead of spamming slot every 0.3s: nextFlorid=" + floridCdAt);
        } finally {
            cfg.useWeirdTuba = prevUseTuba;
            cfg.useSwordOfBadHealth = prevUseBadHealth;
            cfg.useRagnarock = prevUseRagnarock;
            cfg.useWand = prevUseWand;
            cfg.useFlorid = prevUseFlorid;
            cfg.useSoulcry = prevUseSoulcry;
            player.healthOverride = 100.0f;
            field(ZealotFarmController.class, "actionBarHp").setInt(ctrl, 0);
            field(ZealotFarmController.class, "actionBarMaxHp").setInt(ctrl, 0);
            field(ZealotFarmController.class, "lastActionBarHpTick").setLong(ctrl, -1000L);
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, prevArmor);
            player.inventory.setItem(0, prevS0);
            player.inventory.setItem(2, prevS2);
            player.inventory.setItem(5, prevS5);
            player.inventory.setItem(6, prevS6);
            player.inventory.setItem(7, prevS7);
        }
        System.out.println("PASS V41 Vitality protection, Florid/Tuba cooldowns, pre-laser melee, Terminator Drain & foreign laser safety");
    }

    private static void verifyV42HitPhaseSoulcryRagnarockGlyphBudget(
            Minecraft client,
            TestLevel level,
            TestPlayer player,
            Options options,
            ModConfig cfg,
            TestGameMode v8GameMode,
            Object ctrl) throws Exception {
        boolean prevUseTuba = cfg.useWeirdTuba;
        boolean prevUseRag = cfg.useRagnarock;
        boolean prevUseSoulcry = cfg.useSoulcry;
        boolean prevUseWand = cfg.useWand;
        boolean prevUseCloak = cfg.useWitherCloak;
        int prevCloakDeadline = cfg.cloakDeadlineTicks;
        var prevBlocks = level.blocks;
        boolean prevFlat = level.flatTerrain;
        var prevEntities = level.entities;
        var prevArmor = field(ZealotFarmController.class, "liveArmorProfile").get(ctrl);
        var prevS0 = player.inventory.getItem(0);
        var prevS5 = player.inventory.getItem(5);
        var prevS6 = player.inventory.getItem(6);
        var prevS7 = player.inventory.getItem(7);
        try {
            cfg.useWeirdTuba = true;
            cfg.useRagnarock = true;
            cfg.useSoulcry = true;
            cfg.useWand = true;
            cfg.useWitherCloak = false;
            cfg.cloakDeadlineTicks = 35;

            ItemStack katanaStack = new ItemStack(Items.DIAMOND_SWORD);
            katanaStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Fabled Atomsplit Katana"));
            ItemStack weirdTuba = new ItemStack(Items.GOLDEN_HORSE_ARMOR);
            weirdTuba.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Weird Tuba"));
            ItemStack wandStack = new ItemStack(Items.BLAZE_ROD);
            wandStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Wand of Atonement"));
            ItemStack ragStack = new ItemStack(Items.GOLDEN_AXE);
            ragStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Withered Ragnarock"));
            player.inventory.setItem(0, katanaStack);
            player.inventory.setItem(5, weirdTuba);
            player.inventory.setItem(6, wandStack);
            player.inventory.setItem(7, ragStack);
            player.inventory.setSelectedSlot(0);
            player.healthOverride = 100.0f;
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, SkyblockItemResolver.ArmorProfile.CRIMSON_WARDEN);
            field(ZealotFarmController.class, "combatClockOffset").setLong(ctrl, 0L);
            field(ZealotFarmController.class, "hasCombatClock").setBoolean(ctrl, true);
            field(ZealotFarmController.class, "actionBarMana").setInt(ctrl, 900);
            field(ZealotFarmController.class, "actionBarMaxMana").setInt(ctrl, 1000);
            field(ZealotFarmController.class, "lastActionBarManaTick").setLong(ctrl, 3000L);
            field(ZealotFarmController.class, "soulflowEmptyUntilTick").setLong(ctrl, -1000L);
            field(ZealotFarmController.class, "katanaEverSeenNonGolden").setBoolean(ctrl, false);
            field(ZealotFarmController.class, "katanaWasGolden").setBoolean(ctrl, false);
            field(ZealotFarmController.class, "lastServerSoulcryCooldownUntilCombatTick").setLong(ctrl, -1000L);

            // V42-A: Weird Tuba 19s cooldown right after Katana Soulcry reschedules Weird Tuba ONLY and NEVER locks Soulcry
            var ctrlCombat = (local.voidgloom.combat.VoidgloomStateMachine) field(ZealotFarmController.class, "combat").get(ctrl);
            var adapterRaw = newAdapterForChecks(ctrl, client);
            var ctrlItems = (SurvivalController.Actions) adapterRaw;
            var ctrlStateActions = (local.voidgloom.combat.VoidgloomStateMachine.Actions) adapterRaw;
            ctrlCombat.rescheduleSoulcry(0L);
            ctrlCombat.rescheduleWeirdTuba(0L);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 3000L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            require(ctrlItems.use(SurvivalController.Item.KATANA), "V42-A Pre-spawn Katana Soulcry fires");
            field(ZealotFarmController.class, "tick").setLong(ctrl, 3001L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            require(ctrlItems.use(SurvivalController.Item.WEIRD_TUBA), "V42-A Pre-spawn Weird Tuba fires right after Katana");
            ZealotFarmController.onChatMessage("This ability is on cooldown for 19s.");
            long weirdNext = field(local.voidgloom.combat.VoidgloomStateMachine.class, "nextWeirdTuba").getLong(ctrlCombat);
            long soulcryNext = field(local.voidgloom.combat.VoidgloomStateMachine.class, "nextSoulcry").getLong(ctrlCombat);
            require(weirdNext >= 3380L && soulcryNext < 3090L,
                    "V42-A Weird Tuba 19s cooldown updates nextWeirdTuba only without locking out Soulcry: weird="
                            + weirdNext + ", soulcry=" + soulcryNext);

            // V42-B: Distant foreign boss laser (22m) does NOT block Ragnarock, close foreign beam (5m) DOES block Ragnarock
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
            field(ZealotFarmController.class, "lastGroundedPlayerY").setDouble(ctrl, 64.0);
            var scanForeign = ZealotFarmController.class.getDeclaredMethod("scanForeignLaserThreat", Entity.class);
            scanForeign.setAccessible(true);
            var farForeignBoss = entity(TestBoss.class, 0.5, 64.0);
            field(Entity.class, "position").set(farForeignBoss, new Vec3(0.5, 64.0, 22.5));
            var farMount = entity(TestStand.class, 0.5, 64.0);
            field(Entity.class, "vehicle").set(farForeignBoss, farMount);
            var farGuardian = fixture(TestGuardian.class);
            field(Entity.class, "position").set(farGuardian, new Vec3(-1.5, 65.0, 22.5));
            farGuardian.attackTarget = farForeignBoss;
            level.entities = List.of(farForeignBoss, farMount, farGuardian);
            scanForeign.invoke(ctrl, (Object) null);
            require(!ctrlStateActions.hasForeignLaserNearby(),
                    "V42-B Distant foreign laser 22m away does NOT block Ragnarock");

            var closeForeignBoss = entity(TestBoss.class, 0.5, 64.0);
            field(Entity.class, "position").set(closeForeignBoss, new Vec3(0.5, 64.0, 5.0));
            var closeMount = entity(TestStand.class, 0.5, 64.0);
            field(Entity.class, "vehicle").set(closeForeignBoss, closeMount);
            var closeGuardian = fixture(TestGuardian.class);
            field(Entity.class, "position").set(closeGuardian, new Vec3(-1.5, 65.0, 5.0));
            closeGuardian.attackTarget = closeForeignBoss;
            level.entities = List.of(closeForeignBoss, closeMount, closeGuardian);
            scanForeign.invoke(ctrl, (Object) null);
            require(ctrlStateActions.hasForeignLaserNearby(),
                    "V42-B Nearby foreign laser beam 4.5m away blocks Ragnarock for safety");

            // V42-C: PREPARING -> ACTIVE exits pre-laser melee within 2 flat ticks & casts Ragnarock before activeElapsed > 58
            List<SurvivalController.Item> used42 = new java.util.ArrayList<>();
            boolean[] ragCh = { false };
            long[] ragRemTicks = { 0L };
            boolean[] canTpGlyph = { true };
            boolean[] cancelRag = { false };
            boolean[] holdRag = { false };
            int[] atk42 = { 0 };
            var sm42 = new local.voidgloom.combat.VoidgloomStateMachine(new SurvivalController(), new java.util.Random(42L));
            var act42 = new local.voidgloom.combat.VoidgloomStateMachine.Actions() {
                @Override public boolean use(SurvivalController.Item item) {
                    used42.add(item);
                    if (item == SurvivalController.Item.RAGNAROCK) {
                        ragCh[0] = true;
                        ragRemTicks[0] = 60L;
                    }
                    return true;
                }
                @Override public double aim(local.voidgloom.core.Frame.Position p) { return 0.0; }
                @Override public void move(boolean f, boolean b, boolean o, boolean j) { }
                @Override public void pathTo(local.voidgloom.core.Frame.Position d) { }
                @Override public void cancelPath() { }
                @Override public boolean clearSight(local.voidgloom.core.Frame.Position p) { return true; }
                @Override public void attack(boolean shield) { atk42[0]++; }
                @Override public void orbitDirection(int d) { }
                @Override public boolean crimsonMeleeMode() { return true; }
                @Override public boolean standAndJumpRadiation() { return true; }
                @Override public boolean useRagnarockInLaser() { return true; }
                @Override public boolean isRagnarockChanneling() { return ragCh[0]; }
                @Override public long ragnarockChannelRemainingTicks() { return ragRemTicks[0]; }
                @Override public void holdRagnarock() { holdRag[0] = true; }
                @Override public void cancelRagnarockChannel() { cancelRag[0] = true; ragCh[0] = false; ragRemTicks[0] = 0L; }
                @Override public boolean canTeleportToGlyph(local.voidgloom.core.Frame.Position d) { return canTpGlyph[0]; }
                @Override public local.voidgloom.core.Frame.Position resolveGlyphWarpTarget(local.voidgloom.core.Frame.Position d) {
                    return canTpGlyph[0] ? d : null;
                }
            };
            UUID boss42 = UUID.randomUUID();
            var p0 = new local.voidgloom.core.Frame.Position(0, 64, 0);
            var e0 = new local.voidgloom.core.Frame.Position(0, 65.6, 0);
            var bClose = new local.voidgloom.core.Frame.Position(0, 64, 3.3);
            var bMidRag = new local.voidgloom.core.Frame.Position(0, 64, 5.0);
            for (long t = 100L; t <= 125L; t++) {
                sm42.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, boss42, t, 160_000_000L, null,
                                FightTracker.Shield.CLEARED, null, 1, false,
                                FightTracker.Radiation.PREPARING, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(p0, e0, bClose, 0f, 0f, 0.90, false, 1),
                        act42);
            }
            require(atk42[0] >= 20 && !used42.contains(SurvivalController.Item.RAGNAROCK),
                    "V42-C Keeps meleeing throughout Radiation.PREPARING before beams spawn: attacks=" + atk42[0]);
            used42.clear();
            for (long t = 126L; t <= 130L; t++) {
                sm42.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, boss42, t, 155_000_000L, null,
                                FightTracker.Shield.CLEARED, null, 1, false,
                                FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(p0, e0, bMidRag, 0f, 0f, 0.90, false, 1),
                        act42);
            }
            require(used42.contains(SurvivalController.Item.RAGNAROCK) && ragCh[0],
                    "V42-C Exits pre-laser melee within 2 flat ACTIVE ticks and starts Ragnarock promptly: used=" + used42);

            // Too late in ACTIVE (activeElapsed > 58) must NOT cast late Ragnarock
            var smLate = new local.voidgloom.combat.VoidgloomStateMachine(new SurvivalController(), new java.util.Random(43L));
            used42.clear();
            ragCh[0] = false;
            ragRemTicks[0] = 0L;
            smLate.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss42, 200L, 160_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.PREPARING, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(p0, e0, bClose, 0f, 0f, 0.90, false, 1), act42);
            smLate.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss42, 230L, 160_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(p0, e0, bMidRag, 0f, 0f, 0.90, false, 1), act42);
            used42.clear();
            smLate.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss42, 292L, 160_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(p0, e0, bMidRag, 0f, 0f, 0.90, false, 1), act42);
            require(!used42.contains(SurvivalController.Item.RAGNAROCK),
                    "V42-C Late ACTIVE laser (activeElapsed=62 > 58) refuses to start doomed late Ragnarock");

            // V42-D: Concurrent Yang Glyph + Ragnarock time-budget calculation
            var glyphFar = List.of(new FightTracker.Glyph(
                    UUID.randomUUID(), FightTracker.GlyphStage.LANDED,
                    new local.voidgloom.core.Frame.Position(12, 64, 0), 375L));
            // 1) Channeling ragRem=30t + glyphNeed=28t <= glyphRem=75t -> keeps Ragnarock!
            ragCh[0] = true;
            ragRemTicks[0] = 30L;
            cancelRag[0] = false;
            holdRag[0] = false;
            smLate.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss42, 300L, 160_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, glyphFar, List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(p0, e0, bMidRag, 0f, 0f, 0.85, false, 1), act42);
            require(smLate.state() == local.voidgloom.combat.VoidgloomStateMachine.State.RADIATION_DEFENSE
                            && !cancelRag[0] && holdRag[0],
                    "V42-D1 Enough time budget (ragRem=30 + tpNeed=28 <= glyphRem=75) finishes Ragnarock before warping glyph");

            // 2) Channeling ragRem=55t + glyphNeed=28t > glyphRem=65t -> cancels Ragnarock and enters GLYPH_EVASION!
            ragRemTicks[0] = 55L;
            cancelRag[0] = false;
            var glyphTight = List.of(new FightTracker.Glyph(
                    UUID.randomUUID(), FightTracker.GlyphStage.LANDED,
                    new local.voidgloom.core.Frame.Position(12, 64, 0), 366L));
            smLate.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss42, 301L, 160_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, glyphTight, List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(p0, e0, bMidRag, 0f, 0f, 0.85, false, 1), act42);
            require(smLate.state() == local.voidgloom.combat.VoidgloomStateMachine.State.GLYPH_EVASION && cancelRag[0],
                    "V42-D2 Insufficient time budget (55 + 28 > 65) cancels Ragnarock immediately to break Yang Glyph");

            // 3) Ready Ragnarock in early ACTIVE laser + fresh Yang Glyph (98t left >= 66 + 28 = 94) -> starts Ragnarock first
            var smStart = new local.voidgloom.combat.VoidgloomStateMachine(new SurvivalController(), new java.util.Random(44L));
            ragCh[0] = false;
            ragRemTicks[0] = 0L;
            used42.clear();
            smStart.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss42, 10L, 160_000_000L, null,
                            FightTracker.Shield.CLEARED, null, 1, false,
                            FightTracker.Radiation.PREPARING, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(p0, e0, bClose, 0f, 0f, 0.90, false, 1), act42);
            for (long t = 40L; t <= 41L; t++) {
                smStart.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, boss42, t, 160_000_000L, null,
                                FightTracker.Shield.CLEARED, null, 1, false,
                                FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(p0, e0, bClose, 0f, 0f, 0.90, false, 1), act42);
            }
            used42.clear();
            var freshGlyph = List.of(new FightTracker.Glyph(
                    UUID.randomUUID(), FightTracker.GlyphStage.LANDED,
                    new local.voidgloom.core.Frame.Position(12, 64, 0), 140L)); // 98t left at t=42
            for (long t = 42L; t <= 43L; t++) {
                smStart.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, boss42, t, 160_000_000L, null,
                                FightTracker.Shield.CLEARED, null, 1, false,
                                FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, freshGlyph, List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(p0, e0, bMidRag, 0f, 0f, 0.90, false, 1), act42);
            }
            require(used42.contains(SurvivalController.Item.RAGNAROCK) && ragCh[0],
                    "V42-D3 Fresh glyph (98t >= 66+28) allows starting Ragnarock first before warping glyph: used=" + used42);
        } finally {
            cfg.useWeirdTuba = prevUseTuba;
            cfg.useRagnarock = prevUseRag;
            cfg.useSoulcry = prevUseSoulcry;
            cfg.useWand = prevUseWand;
            cfg.useWitherCloak = prevUseCloak;
            cfg.cloakDeadlineTicks = prevCloakDeadline;
            level.blocks = prevBlocks;
            level.flatTerrain = prevFlat;
            level.entities = prevEntities;
            player.healthOverride = 100.0f;
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, prevArmor);
            field(ZealotFarmController.class, "foreignLaserCloseForRagnarock").setBoolean(ctrl, false);
            field(ZealotFarmController.class, "foreignLaserBeams").set(ctrl, List.of());
            player.inventory.setItem(0, prevS0);
            player.inventory.setItem(5, prevS5);
            player.inventory.setItem(6, prevS6);
            player.inventory.setItem(7, prevS7);
        }
        System.out.println("PASS V42 Hitshield Terminator retention, Tuba/Soulcry cooldown isolation, activeElapsed Ragnarock & Glyph time budget");
    }

    private static void verifyV43OverflowManaLaserRagAndSurvivability(
            Minecraft client,
            TestLevel level,
            TestPlayer player,
            ModConfig cfg,
            Object ctrl,
            TestBoss boss) throws Exception {
        boolean prevUseOrb = cfg.usePowerOrb;
        boolean prevUseRag = cfg.useRagnarock;
        boolean prevUseSoulcry = cfg.useSoulcry;
        boolean prevUseTuba = cfg.useWeirdTuba;
        boolean prevUseBadHealth = cfg.useSwordOfBadHealth;
        var prevArmor = field(ZealotFarmController.class, "liveArmorProfile").get(ctrl);
        var prevEntities = level.entities;
        var prevBlocks = level.blocks;
        boolean prevFlat = level.flatTerrain;
        var prevS0 = player.inventory.getItem(0);
        var prevS1 = player.inventory.getItem(1);
        var prevS2 = player.inventory.getItem(2);
        var prevS3 = player.inventory.getItem(3);
        var prevS4 = player.inventory.getItem(4);
        var prevS5 = player.inventory.getItem(5);
        var prevS6 = player.inventory.getItem(6);
        var prevS7 = player.inventory.getItem(7);
        try {
            cfg.usePowerOrb = true;
            cfg.useRagnarock = true;
            cfg.useSoulcry = true;
            cfg.useWeirdTuba = true;
            cfg.useSwordOfBadHealth = true;

            ItemStack katanaStack = new ItemStack(Items.DIAMOND_SWORD);
            katanaStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Fabled Atomsplit Katana"));
            ItemStack termStack = new ItemStack(Items.BOW);
            termStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Precise Terminator"));
            ItemStack orbStack = new ItemStack(Items.PLAYER_HEAD);
            orbStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Overflux Power Orb"));
            ItemStack tubaStack = new ItemStack(Items.GOLDEN_HORSE_ARMOR);
            tubaStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Weird Tuba"));
            ItemStack badHealthStack = new ItemStack(Items.IRON_SWORD);
            badHealthStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Sword of Bad Health"));
            ItemStack ragStack = new ItemStack(Items.GOLDEN_AXE);
            ragStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Withered Ragnarock"));
            player.inventory.setItem(0, katanaStack);
            player.inventory.setItem(1, termStack);
            player.inventory.setItem(2, ItemStack.EMPTY);
            player.inventory.setItem(3, ItemStack.EMPTY);
            player.inventory.setItem(4, orbStack);
            player.inventory.setItem(5, tubaStack);
            player.inventory.setItem(6, badHealthStack);
            player.inventory.setItem(7, ragStack);
            player.inventory.setSelectedSlot(0);
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, SkyblockItemResolver.ArmorProfile.CRIMSON_WARDEN);
            field(ZealotFarmController.class, "combatClockOffset").setLong(ctrl, 0L);
            field(ZealotFarmController.class, "hasCombatClock").setBoolean(ctrl, true);
            field(ZealotFarmController.class, "soulflowEmptyUntilTick").setLong(ctrl, -1000L);
            field(ZealotFarmController.class, "katanaEverSeenNonGolden").setBoolean(ctrl, false);
            field(ZealotFarmController.class, "katanaWasGolden").setBoolean(ctrl, false);
            field(ZealotFarmController.class, "ragnarockChannelUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "ragnarockCastStartTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "ragnarockBuffUntilTick").setLong(ctrl, -100L);

            // V43-A: Overflow mana (400ʬ) unlocks Soulcry, Ragnarock, Weird Tuba, and Overflux at low regular mana
            field(ZealotFarmController.class, "tick").setLong(ctrl, 4000L);
            ZealotFarmController.onActionBar(Component.literal("§c4,017/4,017\uE010   §a1,155\uE008   §b135/1,014\uE003 400\uE017"));
            require(field(ZealotFarmController.class, "actionBarMana").getInt(ctrl) == 135
                            && field(ZealotFarmController.class, "actionBarOverflowMana").getInt(ctrl) == 400,
                    "V43-A ActionBar parses PUA Overflow Mana (400\\uE017)");
            ZealotFarmController.onActionBar(Component.literal("4,017/4,017❤  135/1,014✎ Mana  400ʬ"));
            var usableManaMethod = ZealotFarmController.class.getDeclaredMethod("usableActionBarMana");
            usableManaMethod.setAccessible(true);
            int usable = (int) usableManaMethod.invoke(ctrl);
            require(usable == 535, "V43-A usableActionBarMana combines regular + overflow: " + usable);

            var adapterObj = newAdapterForChecks(ctrl, client);
            var ctrlItems = (SurvivalController.Actions) adapterObj;
            player.healthOverride = 100.0f;
            field(ZealotFarmController.class, "actionBarHp").setInt(ctrl, 4017);
            field(ZealotFarmController.class, "actionBarMaxHp").setInt(ctrl, 4017);
            field(ZealotFarmController.class, "lastActionBarHpTick").setLong(ctrl, 4000L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            require(ctrlItems.use(SurvivalController.Item.KATANA),
                    "V43-A Katana Soulcry fires with 135 regular + 400 overflow mana");
            field(ZealotFarmController.class, "tick").setLong(ctrl, 4001L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            require(ctrlItems.use(SurvivalController.Item.WEIRD_TUBA),
                    "V43-A Weird Tuba fires with 135 regular + 400 overflow mana");
            field(ZealotFarmController.class, "tick").setLong(ctrl, 4002L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            require(ctrlItems.use(SurvivalController.Item.RAGNAROCK),
                    "V43-A Ragnarock fires with 135 regular + 400 overflow mana");
            field(ZealotFarmController.class, "ragnarockChannelUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 4003L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, null);
            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(ctrl, -1L);
            require(ctrlItems.use(SurvivalController.Item.POWER_ORB),
                    "V43-A Missing Overflux deploys with 135 regular + 400 overflow mana (>=50% of 1014)");

            // Bad Health safety floor without Florid
            field(ZealotFarmController.class, "actionBarHp").setInt(ctrl, 2320); // ~57.7%
            player.healthOverride = 57.7f;
            field(ZealotFarmController.class, "tick").setLong(ctrl, 4004L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            var ctrlCombat = (local.voidgloom.combat.VoidgloomStateMachine) field(ZealotFarmController.class, "combat").get(ctrl);
            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                    .set(ctrlCombat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
            require(!ctrlItems.use(SurvivalController.Item.BAD_HEALTH),
                    "V43-A Bad Health safely skipped at 57.7% HP in DPS when no Florid on hotbar");

            // Reset overflow to 0 when action bar omits overflow symbol
            ZealotFarmController.onActionBar(Component.literal("4,017/4,017❤  135/1,014✎ Mana"));
            require(field(ZealotFarmController.class, "actionBarOverflowMana").getInt(ctrl) == 0,
                    "V43-A Overflow mana resets to 0 when omitted from action bar");

            // V43-B: Phase-skip Shield.ACTIVE overlapping RADIATION_DEFENSE prioritizes Ragnarock over Terminator
            List<SurvivalController.Item> used43 = new java.util.ArrayList<>();
            boolean[] ragCh43 = { false };
            boolean[] heldTerm43 = { false };
            boolean[] calledPath43 = { false };
            int[] atk43 = { 0 };
            var sm43 = new local.voidgloom.combat.VoidgloomStateMachine(new SurvivalController(), new java.util.Random(43L));
            var act43 = new local.voidgloom.combat.VoidgloomStateMachine.Actions() {
                @Override public boolean use(SurvivalController.Item item) {
                    used43.add(item);
                    if (item == SurvivalController.Item.RAGNAROCK) ragCh43[0] = true;
                    return true;
                }
                @Override public double aim(local.voidgloom.core.Frame.Position p) { return 0.0; }
                @Override public void move(boolean f, boolean b, boolean o, boolean j) { }
                @Override public void pathTo(local.voidgloom.core.Frame.Position d) { calledPath43[0] = true; }
                @Override public void cancelPath() { }
                @Override public boolean clearSight(local.voidgloom.core.Frame.Position p) { return false; }
                @Override public void attack(boolean shield) { atk43[0]++; }
                @Override public void orbitDirection(int d) { }
                @Override public boolean crimsonMeleeMode() { return true; }
                @Override public boolean standAndJumpRadiation() { return true; }
                @Override public boolean useRagnarockInLaser() { return true; }
                @Override public boolean useSwordOfBadHealth() { return true; }
                @Override public boolean useWeirdTuba() { return true; }
                @Override public boolean useTerminatorForShield() { return true; }
                @Override public void holdTerminator() { heldTerm43[0] = true; }
                @Override public boolean isRagnarockChanneling() { return ragCh43[0]; }
            };
            var clearSightAct43 = new local.voidgloom.combat.VoidgloomStateMachine.Actions() {
                @Override public boolean use(SurvivalController.Item item) { return act43.use(item); }
                @Override public double aim(local.voidgloom.core.Frame.Position p) { return 0.0; }
                @Override public void move(boolean f, boolean b, boolean o, boolean j) { }
                @Override public void pathTo(local.voidgloom.core.Frame.Position d) { }
                @Override public void cancelPath() { }
                @Override public boolean clearSight(local.voidgloom.core.Frame.Position p) { return true; }
                @Override public void attack(boolean shield) { }
                @Override public void orbitDirection(int d) { }
                @Override public boolean crimsonMeleeMode() { return true; }
                @Override public boolean standAndJumpRadiation() { return true; }
                @Override public boolean useRagnarockInLaser() { return true; }
                @Override public boolean useSwordOfBadHealth() { return true; }
                @Override public boolean useWeirdTuba() { return true; }
                @Override public boolean useTerminatorForShield() { return true; }
                @Override public void holdTerminator() { heldTerm43[0] = true; }
                @Override public boolean isRagnarockChanneling() { return ragCh43[0]; }
            };
            UUID boss43 = UUID.randomUUID();
            var p43 = new local.voidgloom.core.Frame.Position(0, 64, 0);
            var e43 = new local.voidgloom.core.Frame.Position(0, 65.6, 0);
            var b43Mid = new local.voidgloom.core.Frame.Position(0, 64, 5.5);
            for (long t = 1L; t <= 10L; t++) {
                sm43.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, boss43, t, null, null,
                                FightTracker.Shield.ACTIVE, 97, 1, false,
                                FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(p43, e43, b43Mid, 0f, 0f, 0.45, false, 1),
                        clearSightAct43);
            }
            require(used43.contains(SurvivalController.Item.RAGNAROCK)
                            && !used43.contains(SurvivalController.Item.TERMINATOR),
                    "V43-B Laser + Shield.ACTIVE casts Ragnarock without Terminator override: used=" + used43);

            // End of laser preps Tuba + Bad Health + Soulcry + holds Terminator
            ragCh43[0] = false;
            used43.clear();
            heldTerm43[0] = false;
            for (long t = 115L; t <= 122L; t++) {
                sm43.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, boss43, t, null, null,
                                FightTracker.Shield.ACTIVE, 97, 1, false,
                                FightTracker.Radiation.ACTIVE, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(p43, e43, b43Mid, 0f, 0f, 0.65, false, 1),
                        clearSightAct43);
            }
            require(used43.contains(SurvivalController.Item.WEIRD_TUBA)
                            && used43.contains(SurvivalController.Item.BAD_HEALTH)
                            && used43.contains(SurvivalController.Item.KATANA)
                            && heldTerm43[0],
                    "V43-B Post-Rag laser window stacks Tuba + Bad Health + Soulcry and holds Terminator: used=" + used43);

            // V43-C: Despawned Overflux re-deploys in safe RADIATION_DEFENSE window at 45% HP + overflow mana
            ZealotFarmController.onActionBar(Component.literal("§c1,800/4,000\uE010   §b140/1,014\uE003 400\uE017"));
            player.healthOverride = 45.0f;
            field(ZealotFarmController.class, "target").set(ctrl, boss);
            field(ZealotFarmController.class, "farmTarget").set(ctrl, null);
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, null);
            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "orbEquipTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "orbDistanceSuppressedUntilTick").setLong(ctrl, -1000L);
            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                    .set(ctrlCombat, local.voidgloom.combat.VoidgloomStateMachine.State.RADIATION_DEFENSE);
            field(local.voidgloom.combat.VoidgloomStateMachine.class, "holdingOffForRagnarock")
                    .setBoolean(ctrlCombat, false);
            var deployMethod43 = ZealotFarmController.class.getDeclaredMethod(
                    "updateBossPowerOrbDeployment",
                    Minecraft.class,
                    Class.forName("local.voidgloom.engine.ZealotFarmController$Adapter"),
                    ModConfig.class,
                    Class.forName("local.voidgloom.engine.ZealotFarmController$LaserHazard"));
            deployMethod43.setAccessible(true);
            var hazardCtor43 = Class.forName("local.voidgloom.engine.ZealotFarmController$LaserHazard")
                    .getDeclaredConstructor(boolean.class, int.class);
            hazardCtor43.setAccessible(true);
            Object noHazard43 = hazardCtor43.newInstance(false, 1);
            level.flatTerrain = true;
            field(ZealotFarmController.class, "tick").setLong(ctrl, 4010L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            player.inventory.setSelectedSlot(0);
            deployMethod43.invoke(ctrl, client, adapterObj, cfg, noHazard43);
            require(field(ZealotFarmController.class, "orbEquipTick").getLong(ctrl) == 4010L
                            && player.inventory.getSelectedSlot() == 4,
                    "V43-C Missing Overflux re-deploys in safe RADIATION_DEFENSE window at 45% HP + overflow mana");

            // V43-D: Low-HP Hitshield prevents brief-LOS W walk-in AND point-blank Katana inDeadPocket at 33% HP
            var sm43d = new local.voidgloom.combat.VoidgloomStateMachine(new SurvivalController(), new java.util.Random(44L));
            calledPath43[0] = false;
            sm43d.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss43, 1L, null, null,
                            FightTracker.Shield.ACTIVE, 76, 3, false,
                            FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(
                            p43, e43, new local.voidgloom.core.Frame.Position(0, 64, 6.4), 0f, 0f, 0.25, false, 1),
                    act43);
            require(!calledPath43[0], "V43-D Brief LOS loss in Hitshield at 25% HP does NOT pathTo/W into boss");

            atk43[0] = 0;
            for (long t = 2L; t <= 6L; t++) {
                sm43d.update(new FightTracker.Observation(
                        new FightTracker.View(FightTracker.Status.TRACKING, boss43, t, null, null,
                                FightTracker.Shield.ACTIVE, 39, 3, false,
                                FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                        Map.of(), false),
                        new local.voidgloom.combat.VoidgloomStateMachine.Context(
                                p43, e43, new local.voidgloom.core.Frame.Position(0, 64, 2.8), 0f, 0f, 0.33, false, 1),
                        clearSightAct43);
            }
            require(atk43[0] == 0,
                    "V43-D Hitshield at 33% HP and 2.8m (not wall-trapped) does NOT swap into Katana melee");
        } finally {
            cfg.usePowerOrb = prevUseOrb;
            cfg.useRagnarock = prevUseRag;
            cfg.useSoulcry = prevUseSoulcry;
            cfg.useWeirdTuba = prevUseTuba;
            cfg.useSwordOfBadHealth = prevUseBadHealth;
            level.entities = prevEntities;
            level.blocks = prevBlocks;
            level.flatTerrain = prevFlat;
            player.healthOverride = 100.0f;
            field(ZealotFarmController.class, "actionBarHp").setInt(ctrl, 0);
            field(ZealotFarmController.class, "actionBarMaxHp").setInt(ctrl, 0);
            field(ZealotFarmController.class, "lastActionBarHpTick").setLong(ctrl, -1000L);
            field(ZealotFarmController.class, "actionBarMana").setInt(ctrl, 0);
            field(ZealotFarmController.class, "actionBarMaxMana").setInt(ctrl, 0);
            field(ZealotFarmController.class, "actionBarOverflowMana").setInt(ctrl, 0);
            field(ZealotFarmController.class, "lastActionBarManaTick").setLong(ctrl, -1000L);
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, prevArmor);
            player.inventory.setItem(0, prevS0);
            player.inventory.setItem(1, prevS1);
            player.inventory.setItem(2, prevS2);
            player.inventory.setItem(3, prevS3);
            player.inventory.setItem(4, prevS4);
            player.inventory.setItem(5, prevS5);
            player.inventory.setItem(6, prevS6);
            player.inventory.setItem(7, prevS7);
        }
        System.out.println("PASS V43 Overflow mana parsing, Phase-skip Ragnarock vs Terminator, safe Overflux & Hitshield kiting");
    }

    private static void verifyV44HitshieldAotvStandoff(
            Minecraft client,
            TestLevel level,
            TestPlayer player,
            Options options,
            ModConfig cfg,
            TestGameMode v8GameMode,
            Object ctrl,
            TestBoss boss) throws Exception {
        boolean prevUseAote = cfg.useAote;
        boolean prevUseRag = cfg.useRagnarock;
        boolean prevUseOrb = cfg.usePowerOrb;
        double prevTermSafe = cfg.terminatorSafeDistance;
        var prevArmor = field(ZealotFarmController.class, "liveArmorProfile").get(ctrl);
        var prevBlocks = level.blocks;
        boolean prevFlat = level.flatTerrain;
        var prevEntities = level.entities;
        var prevS0 = player.inventory.getItem(0);
        var prevS1 = player.inventory.getItem(1);
        var prevS2 = player.inventory.getItem(2);
        var prevGameMode = client.gameMode;
        try {
            cfg.useAote = true;
            cfg.useRagnarock = true;
            cfg.usePowerOrb = true;
            cfg.terminatorSafeDistance = 5.8;

            Map<BlockPos, BlockState> arena = new HashMap<>();
            for (int x = -16; x <= 16; x++) {
                for (int z = -16; z <= 16; z++) {
                    arena.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
                }
            }
            level.blocks = arena;
            level.flatTerrain = false;
            level.entities = List.of(boss);

            ItemStack katanaStack = new ItemStack(Items.DIAMOND_SWORD);
            katanaStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Fabled Atomsplit Katana"));
            ItemStack termStack = new ItemStack(Items.BOW);
            termStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Precise Terminator"));
            ItemStack aotvStack = new ItemStack(Items.DIAMOND_SHOVEL);
            aotvStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Aspect of the Void"));
            aotvStack.set(net.minecraft.core.component.DataComponents.LORE,
                    new net.minecraft.world.item.component.ItemLore(List.of(
                            Component.literal("Right-click: Teleport 12 blocks ahead"))));
            player.inventory.setItem(0, katanaStack);
            player.inventory.setItem(1, termStack);
            player.inventory.setItem(2, aotvStack);
            player.inventory.setSelectedSlot(1);

            client.gameMode = v8GameMode;
            player.healthOverride = 100.0f;
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
            field(Entity.class, "onGround").setBoolean(player, true);
            player.setYRot(0.0f);
            player.setXRot(0.0f);
            field(Entity.class, "position").set(boss, new Vec3(0.5, 64.0, 3.7)); // 3.2m ahead (+Z)
            field(ZealotFarmController.class, "target").set(ctrl, boss);
            field(ZealotFarmController.class, "farmTarget").set(ctrl, null);
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, SkyblockItemResolver.ArmorProfile.CRIMSON_WARDEN);
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, new Vec3(0.5, 64.0, 0.5));
            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(ctrl, 10_000L);
            field(ZealotFarmController.class, "nextTeleport").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "nextHitshieldWarpTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "hitshieldWarpTarget").set(ctrl, null);
            field(ZealotFarmController.class, "ragnarockChannelUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "actionBarMana").setInt(ctrl, 550);
            field(ZealotFarmController.class, "actionBarMaxMana").setInt(ctrl, 1023);
            field(ZealotFarmController.class, "actionBarOverflowMana").setInt(ctrl, 0);
            field(ZealotFarmController.class, "lastActionBarManaTick").setLong(ctrl, 5000L);
            field(ZealotFarmController.class, "katanaEverSeenNonGolden").setBoolean(ctrl, false);
            field(ZealotFarmController.class, "katanaWasGolden").setBoolean(ctrl, false);

            // V44-A: Warden mode at 3.2m in Hitshield selects safe AOTV Instant Transmission escape, unsneaks, and teleports
            var adapter = (local.voidgloom.combat.VoidgloomStateMachine.Actions) newAdapterForChecks(ctrl, client);
            v8GameMode.uses = 0;
            v8GameMode.useSlot = -1;
            field(ZealotFarmController.class, "fdSneaking").setBoolean(ctrl, true);
            options.keyShift.setDown(true);
            for (long t = 5000L; t <= 5006L; t++) {
                field(ZealotFarmController.class, "tick").setLong(ctrl, t);
                field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
                field(ZealotFarmController.class, "nowMs").setLong(ctrl, 500_000L + (t - 5000L) * 50L);
                field(ZealotFarmController.class, "lastActionBarManaTick").setLong(ctrl, t);
                adapter.stepHitshieldAotvRetreat(3.2, 5.8, false, 0.70);
                if (v8GameMode.uses > 0) break;
            }
            require(v8GameMode.uses == 1 && v8GameMode.useSlot == 2
                            && !options.keyShift.isDown()
                            && !field(ZealotFarmController.class, "fdSneaking").getBoolean(ctrl)
                            && field(ZealotFarmController.class, "nextHitshieldWarpTick").getLong(ctrl) > 5000L,
                    "V44-A Warden Hitshield at 3.2m unsneaks and fires AOTV retreat: uses=" + v8GameMode.uses
                            + " slot=" + v8GameMode.useSlot + " sneak=" + options.keyShift.isDown());

            // V44-B: Wall directly behind player forces lateral open escape instead of teleporting into wall
            for (int wx = -5; wx <= 5; wx++) {
                for (int wy = 64; wy <= 66; wy++) {
                    arena.put(new BlockPos(wx, wy, -2), Blocks.STONE.defaultBlockState());
                }
            }
            var findEscapeMethod = ZealotFarmController.class.getDeclaredMethod(
                    "findHitshieldAotvRetreatTarget", double.class, double.class);
            findEscapeMethod.setAccessible(true);
            Vec3 lateralEscape = (Vec3) findEscapeMethod.invoke(ctrl, 5.8, 12.0);
            require(lateralEscape != null && Math.abs(lateralEscape.x - 0.5) >= 4.0,
                    "V44-B Wall directly behind picks lateral open AOTV escape instead of wall: " + lateralEscape);

            // V44-C: Low mana (< TP + Soulcry reserve) preserves mana for Soulcry and skips AOTV
            field(ZealotFarmController.class, "nextTeleport").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "nextHitshieldWarpTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "hitshieldWarpTarget").set(ctrl, null);
            field(ZealotFarmController.class, "actionBarMana").setInt(ctrl, 190);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 5020L);
            field(ZealotFarmController.class, "lastActionBarManaTick").setLong(ctrl, 5020L);
            require(!adapter.stepHitshieldAotvRetreat(3.0, 5.8, true, 0.50),
                    "V44-C Low mana (< TP + Soulcry reserve) skips AOTV retreat");

            // V44-D: State machine respects AOTV retreat hold, blocks Terminator override, and clears on low hits / exit
            boolean[] aotvActive = { true };
            boolean[] cleared = { false };
            List<SurvivalController.Item> used44 = new java.util.ArrayList<>();
            var sm44 = new local.voidgloom.combat.VoidgloomStateMachine(new SurvivalController(), new java.util.Random(44L));
            var act44 = new local.voidgloom.combat.VoidgloomStateMachine.Actions() {
                @Override public boolean use(SurvivalController.Item item) { used44.add(item); return true; }
                @Override public double aim(local.voidgloom.core.Frame.Position p) { return 0.0; }
                @Override public void move(boolean f, boolean b, boolean o, boolean j) { }
                @Override public void pathTo(local.voidgloom.core.Frame.Position d) { }
                @Override public void cancelPath() { }
                @Override public boolean clearSight(local.voidgloom.core.Frame.Position p) { return true; }
                @Override public void attack(boolean shield) { }
                @Override public void orbitDirection(int d) { }
                @Override public boolean crimsonMeleeMode() { return true; }
                @Override public boolean useTerminatorForShield() { return true; }
                @Override public boolean stepHitshieldAotvRetreat(double d, double safeMin, boolean w, double hp) {
                    return aotvActive[0];
                }
                @Override public void clearHitshieldAotvRetreat() { cleared[0] = true; }
            };
            UUID boss44 = UUID.randomUUID();
            var p44 = new local.voidgloom.core.Frame.Position(0, 64, 0);
            var e44 = new local.voidgloom.core.Frame.Position(0, 65.6, 0);
            var b44Close = new local.voidgloom.core.Frame.Position(0, 64, 3.0);
            sm44.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss44, 1L, null, null,
                            FightTracker.Shield.ACTIVE, 70, 1, false,
                            FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(p44, e44, b44Close, 0f, 0f, 0.65, false, 1),
                    act44);
            require(used44.isEmpty(),
                    "V44-D Active AOTV retreat suppresses Terminator/buff swaps cleanly: used=" + used44);
            cleared[0] = false;
            sm44.update(new FightTracker.Observation(
                    new FightTracker.View(FightTracker.Status.TRACKING, boss44, 2L, null, null,
                            FightTracker.Shield.ACTIVE, 12, 2, false,
                            FightTracker.Radiation.ENDED, 1, false, false, false, false, false, List.of(), List.of()),
                    Map.of(), false),
                    new local.voidgloom.combat.VoidgloomStateMachine.Context(p44, e44, b44Close, 0f, 0f, 0.70, false, 1),
                    act44);
            require(cleared[0], "V44-D Near-end hitshield (<=14 hits / Katana finish) clears AOTV retreat state");
        } finally {
            cfg.useAote = prevUseAote;
            cfg.useRagnarock = prevUseRag;
            cfg.usePowerOrb = prevUseOrb;
            cfg.terminatorSafeDistance = prevTermSafe;
            level.blocks = prevBlocks;
            level.flatTerrain = prevFlat;
            level.entities = prevEntities;
            client.gameMode = prevGameMode;
            options.keyShift.setDown(false);
            player.healthOverride = 100.0f;
            field(ZealotFarmController.class, "actionBarMana").setInt(ctrl, 0);
            field(ZealotFarmController.class, "actionBarMaxMana").setInt(ctrl, 0);
            field(ZealotFarmController.class, "actionBarOverflowMana").setInt(ctrl, 0);
            field(ZealotFarmController.class, "lastActionBarManaTick").setLong(ctrl, -1000L);
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, null);
            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "hitshieldWarpTarget").set(ctrl, null);
            field(ZealotFarmController.class, "hitshieldWarpUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "nextHitshieldWarpTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, prevArmor);
            player.inventory.setItem(0, prevS0);
            player.inventory.setItem(1, prevS1);
            player.inventory.setItem(2, prevS2);
        }
        System.out.println("PASS V44 Warden Hitshield AOTV Instant Transmission standoff, wall avoidance & Soulcry mana guard");
    }

    private static void verifyV45StairAvoidanceAndFlatArena(
            TestLevel level,
            TestPlayer player,
            Object ctrl,
            TestBoss boss) throws Exception {
        var prevBlocks = level.blocks;
        boolean prevFlat = level.flatTerrain;
        var prevEntities = level.entities;
        try {
            Map<BlockPos, BlockState> arena = new HashMap<>();
            for (int x = -14; x <= 14; x++) {
                for (int z = -14; z <= 14; z++) {
                    arena.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
                }
            }
            // Staircase zone along -Z (z = -6..-13, x = -4..4)
            for (int x = -4; x <= 4; x++) {
                arena.put(new BlockPos(x, 64, -6), Blocks.STONE_BRICK_STAIRS.defaultBlockState());
                arena.put(new BlockPos(x, 64, -7), Blocks.STONE.defaultBlockState());
                arena.put(new BlockPos(x, 65, -7), Blocks.STONE_SLAB.defaultBlockState());
                for (int z = -13; z <= -8; z++) {
                    arena.put(new BlockPos(x, 64, z), Blocks.STONE.defaultBlockState());
                    arena.put(new BlockPos(x, 65, z), Blocks.STONE_BRICK_STAIRS.defaultBlockState());
                }
            }
            level.blocks = arena;
            level.flatTerrain = false;
            level.entities = List.of(boss);

            var onStairsMethod = ZealotFarmController.class.getDeclaredMethod("isOnOrNearStairs", Vec3.class);
            onStairsMethod.setAccessible(true);
            var isBadMethod = ZealotFarmController.class.getDeclaredMethod("isBadArenaSpot", Vec3.class, int.class);
            isBadMethod.setAccessible(true);
            var scoreMethod = ZealotFarmController.class.getDeclaredMethod("scoreBossArenaSpot", Vec3.class, int.class);
            scoreMethod.setAccessible(true);
            var bestArenaMethod = ZealotFarmController.class.getDeclaredMethod("findBestBossArenaSpot", int.class, int.class);
            bestArenaMethod.setAccessible(true);
            var escapeMethod = ZealotFarmController.class.getDeclaredMethod(
                    "findOpenArenaEscapeSpot", boolean.class, boolean.class, int.class);
            escapeMethod.setAccessible(true);
            var retreatAotvMethod = ZealotFarmController.class.getDeclaredMethod(
                    "findHitshieldAotvRetreatTarget", double.class, double.class);
            retreatAotvMethod.setAccessible(true);

            // V45-A: Staircase detected as bad arena spot & flat arena strongly outscores stairs
            Vec3 stairSpot = new Vec3(0.5, 65.0, -7.5);
            Vec3 flatSpot = new Vec3(0.5, 64.0, 4.5);
            field(Entity.class, "position").set(player, stairSpot);
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 65, -8));
            field(Entity.class, "onGround").setBoolean(player, true);
            field(ZealotFarmController.class, "target").set(ctrl, boss);
            field(ZealotFarmController.class, "farmTarget").set(ctrl, null);
            field(Entity.class, "position").set(boss, new Vec3(0.5, 64.0, 0.5));
            field(ZealotFarmController.class, "cachedBestArenaTick").setLong(ctrl, -1000L);
            require((boolean) onStairsMethod.invoke(ctrl, stairSpot)
                            && (boolean) isBadMethod.invoke(ctrl, stairSpot, 5),
                    "V45-A Staircase is flagged as stair/bad arena spot");
            require(!(boolean) onStairsMethod.invoke(ctrl, flatSpot)
                            && !(boolean) isBadMethod.invoke(ctrl, flatSpot, 5),
                    "V45-A Open flat stone floor is clean and non-stair");
            double flatScore = (double) scoreMethod.invoke(ctrl, flatSpot, 5);
            double stairScore = (double) scoreMethod.invoke(ctrl, stairSpot, 5);
            require(flatScore > stairScore + 10.0,
                    "V45-A Flat arena strongly outscores stairs: flat=" + flatScore + " stair=" + stairScore);
            Vec3 bestArena = (Vec3) bestArenaMethod.invoke(ctrl, 14, 5);
            require(bestArena != null && !(boolean) onStairsMethod.invoke(ctrl, bestArena),
                    "V45-A findBestBossArenaSpot picks flat non-stair spot: " + bestArena);

            // V45-C: findOpenArenaEscapeSpot while standing on stairs moves player onto flat ground
            Vec3 escOffStairs = (Vec3) escapeMethod.invoke(ctrl, false, false, 5);
            require(escOffStairs != null && !(boolean) onStairsMethod.invoke(ctrl, escOffStairs),
                    "V45-C Arena escape off stairs lands on non-stair floor: " + escOffStairs);

            // V45-B: Hitshield AOTV retreat avoids staircase directly behind (-Z) and escapes onto flat lateral ground
            Vec3 originFlat = new Vec3(0.5, 64.0, 0.5);
            field(Entity.class, "position").set(player, originFlat);
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
            field(Entity.class, "position").set(boss, new Vec3(0.5, 64.0, 3.7));
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, null);
            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(ctrl, -1L);
            Vec3 aotvAim = (Vec3) retreatAotvMethod.invoke(ctrl, 5.8, 12.0);
            require(aotvAim != null && Math.abs(aotvAim.x - 0.5) >= 4.0,
                    "V45-B Hitshield AOTV retreat rejects staircase behind (-Z) and picks flat lateral floor: " + aotvAim);

            // V45-D: 'There are blocks in the way!' clears pending Hitshield AOTV target and applies backoff
            field(ZealotFarmController.class, "tick").setLong(ctrl, 5500L);
            field(ZealotFarmController.class, "lastAbilityAttemptItem").set(ctrl, SurvivalController.Item.TELEPORT);
            field(ZealotFarmController.class, "lastAbilityAttemptMs").setLong(ctrl, System.nanoTime() / 1_000_000L);
            field(ZealotFarmController.class, "hitshieldWarpTarget").set(ctrl, new Vec3(0.5, 65.0, -8.0));
            field(ZealotFarmController.class, "hitshieldWarpUntilTick").setLong(ctrl, 5505L);
            field(ZealotFarmController.class, "nextHitshieldWarpTick").setLong(ctrl, 0L);
            ZealotFarmController.onChatMessage("There are blocks in the way!");
            require(field(ZealotFarmController.class, "hitshieldWarpTarget").get(ctrl) == null
                            && field(ZealotFarmController.class, "nextHitshieldWarpTick").getLong(ctrl) >= 5520L,
                    "V45-D 'There are blocks in the way!' clears hitshield AOTV target and backs off >= 20 ticks");
        } finally {
            level.blocks = prevBlocks;
            level.flatTerrain = prevFlat;
            level.entities = prevEntities;
            field(ZealotFarmController.class, "hitshieldWarpTarget").set(ctrl, null);
            field(ZealotFarmController.class, "hitshieldWarpUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "nextHitshieldWarpTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "cachedBestArenaTick").setLong(ctrl, -1000L);
        }
        System.out.println("PASS V45 Stair/slope avoidance across arena scoring, Overflux, escape & Hitshield AOTV");
    }

    private static void verifyV46LaserOverfluxAndHitshieldAotv(
            Minecraft client,
            TestLevel level,
            TestPlayer player,
            ModConfig cfg,
            TestGameMode gameMode,
            Object ctrl,
            TestBoss boss) throws Exception {
        var prevBlocks = level.blocks;
        boolean prevFlat = level.flatTerrain;
        var prevEntities = level.entities;
        var prevGameMode = client.gameMode;
        boolean prevUseOrb = cfg.usePowerOrb;
        boolean prevUseAote = cfg.useAote;
        double prevTermSafe = cfg.terminatorSafeDistance;
        ItemStack prevS0 = player.inventory.getItem(0).copy();
        ItemStack prevS2 = player.inventory.getItem(2).copy();
        ItemStack prevS4 = player.inventory.getItem(4).copy();
        float prevHealth = player.healthOverride;
        var prevArmor = field(ZealotFarmController.class, "liveArmorProfile").get(ctrl);
        try {
            cfg.usePowerOrb = true;
            cfg.useAote = true;
            cfg.terminatorSafeDistance = 5.8;
            client.gameMode = gameMode;

            Map<BlockPos, BlockState> arena = new HashMap<>();
            for (int x = -16; x <= 16; x++) {
                for (int z = -16; z <= 16; z++) {
                    arena.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
                }
            }
            // V46-E landing slab step (+1.0 block) in +X to verify relaxed 1.25 maxFloorDelta
            for (int x = 6; x <= 16; x++) {
                for (int z = -6; z <= 6; z++) {
                    arena.put(new BlockPos(x, 64, z), Blocks.STONE.defaultBlockState());
                }
            }
            level.blocks = arena;
            level.flatTerrain = false;
            level.entities = List.of(boss);

            ItemStack katanaStack = new ItemStack(Items.DIAMOND_SWORD);
            katanaStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Fabled Atomsplit Katana"));
            ItemStack aotvStack = new ItemStack(Items.DIAMOND_SHOVEL);
            aotvStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Aspect of the Void"));
            aotvStack.set(net.minecraft.core.component.DataComponents.LORE,
                    new net.minecraft.world.item.component.ItemLore(List.of(
                            Component.literal("Right-click: Teleport 12 blocks ahead"))));
            ItemStack orbStack = new ItemStack(Items.PLAYER_HEAD);
            orbStack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Overflux Power Orb"));
            player.inventory.setItem(0, katanaStack);
            player.inventory.setItem(2, aotvStack);
            player.inventory.setItem(4, orbStack);

            // V46-D: Mid-air Overflux deploys in RADIATION_DEFENSE at 38% HP even when beamAtAltitude is true
            Object ctrlCombat = field(ZealotFarmController.class, "combat").get(ctrl);
            field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                    .set(ctrlCombat, local.voidgloom.combat.VoidgloomStateMachine.State.RADIATION_DEFENSE);
            field(local.voidgloom.combat.VoidgloomStateMachine.class, "holdingOffForRagnarock")
                    .setBoolean(ctrlCombat, false);
            field(ZealotFarmController.class, "target").set(ctrl, boss);
            field(ZealotFarmController.class, "farmTarget").set(ctrl, null);
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, null);
            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "orbEquipTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "orbHoldUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "orbDistanceSuppressedUntilTick").setLong(ctrl, -1000L);
            field(ZealotFarmController.class, "ragnarockChannelUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "actionBarMana").setInt(ctrl, 620);
            field(ZealotFarmController.class, "actionBarMaxMana").setInt(ctrl, 1000);
            field(ZealotFarmController.class, "actionBarOverflowMana").setInt(ctrl, 0);
            player.healthOverride = 38.0f;
            field(Entity.class, "position").set(player, new Vec3(0.5, 67.0, 0.5));
            field(Entity.class, "onGround").setBoolean(player, false);

            var deployMethod = ZealotFarmController.class.getDeclaredMethod(
                    "updateBossPowerOrbDeployment",
                    Minecraft.class,
                    Class.forName("local.voidgloom.engine.ZealotFarmController$Adapter"),
                    ModConfig.class,
                    Class.forName("local.voidgloom.engine.ZealotFarmController$LaserHazard"));
            deployMethod.setAccessible(true);
            var hazardCtor = Class.forName("local.voidgloom.engine.ZealotFarmController$LaserHazard")
                    .getDeclaredConstructor(boolean.class, int.class);
            hazardCtor.setAccessible(true);
            Object activeBeamHazard = hazardCtor.newInstance(true, 1);
            Object adapterObj = newAdapterForChecks(ctrl, client);

            gameMode.uses = 0;
            field(ZealotFarmController.class, "tick").setLong(ctrl, 6000L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            player.inventory.setSelectedSlot(0);
            deployMethod.invoke(ctrl, client, adapterObj, cfg, activeBeamHazard);
            field(ZealotFarmController.class, "tick").setLong(ctrl, 6001L);
            field(ZealotFarmController.class, "lastUseTick").setLong(ctrl, -1L);
            deployMethod.invoke(ctrl, client, adapterObj, cfg, activeBeamHazard);
            require(field(ZealotFarmController.class, "orbAnchorPos").get(ctrl) != null && gameMode.uses == 1,
                    "V46-D Mid-air Overflux deploys within 2 ticks during RADIATION_DEFENSE at 38% HP: uses="
                            + gameMode.uses + " anchor=" + field(ZealotFarmController.class, "orbAnchorPos").get(ctrl));

            // V46-E: Hitshield AOTV retreat favors smaller turn angle (+X lateral vs 180° -Z) and allows +1.0 step
            field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
            field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
            field(Entity.class, "onGround").setBoolean(player, true);
            field(Entity.class, "position").set(boss, new Vec3(0.5, 64.0, 3.7));
            player.setYRot(0.0f); // Facing +Z (towards boss), so +-90 lateral requires 90° turn vs 180° for -Z
            player.setXRot(0.0f);
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, null);
            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(ctrl, -1L);
            var findEscapeMethod = ZealotFarmController.class.getDeclaredMethod(
                    "findHitshieldAotvRetreatTarget", double.class, double.class);
            findEscapeMethod.setAccessible(true);
            Vec3 turnPrefAim = (Vec3) findEscapeMethod.invoke(ctrl, 5.8, 12.0);
            require(turnPrefAim != null && Math.abs(turnPrefAim.x - 0.5) >= 4.0,
                    "V46-E Hitshield AOTV retreat selects low-turn lateral angle (+1.0 step ok) over 180° reverse: "
                            + turnPrefAim);
        } finally {
            cfg.usePowerOrb = prevUseOrb;
            cfg.useAote = prevUseAote;
            cfg.terminatorSafeDistance = prevTermSafe;
            level.blocks = prevBlocks;
            level.flatTerrain = prevFlat;
            level.entities = prevEntities;
            client.gameMode = prevGameMode;
            player.healthOverride = prevHealth;
            player.inventory.setItem(0, prevS0);
            player.inventory.setItem(2, prevS2);
            player.inventory.setItem(4, prevS4);
            field(ZealotFarmController.class, "orbAnchorPos").set(ctrl, null);
            field(ZealotFarmController.class, "orbActiveUntilTick").setLong(ctrl, -1L);
            field(ZealotFarmController.class, "orbEquipTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "orbHoldUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "hitshieldWarpTarget").set(ctrl, null);
            field(ZealotFarmController.class, "hitshieldWarpUntilTick").setLong(ctrl, -100L);
            field(ZealotFarmController.class, "liveArmorProfile").set(ctrl, prevArmor);
        }
        System.out.println("PASS V46 Laser Overflux mid-air deploy & Hitshield AOTV turn/step improvements");
    }

    private static Object newAdapterForChecks(Object ctrl, Minecraft client) throws Exception {
        for (Class<?> inner : ZealotFarmController.class.getDeclaredClasses()) {
            if (inner.getSimpleName().equals("Adapter")) {
                var ctor = inner.getDeclaredConstructor(ZealotFarmController.class, Minecraft.class);
                ctor.setAccessible(true);
                return ctor.newInstance(ctrl, client);
            }
        }
        throw new AssertionError("Adapter inner class not found");
    }

    private static void verifyV37DescentWallAndHumanization(
            TestLevel level,
            TestPlayer player,
            Options options,
            ModConfig cfg,
            TestGameMode v8GameMode,
            Object v31Ctrl,
            Object v31Combat,
            local.voidgloom.combat.VoidgloomStateMachine.Actions v31PathActions,
            TestBoss v22Own,
            ItemStack ewAotv35,
            java.lang.reflect.Method v35PathToNear) throws Exception {
        // V37-A: Boss 5-block & 2-block ledge descent + Y=6 floor + Terminator perch descent + downward boss Etherwarp
        Map<BlockPos, BlockState> bossDrop5Blocks = new HashMap<>();
        for (int x = -5; x <= 5; x++) {
            for (int z = -2; z <= 10; z++) {
                bossDrop5Blocks.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
            }
            for (int z = -2; z <= 1; z++) {
                bossDrop5Blocks.put(new BlockPos(x, 69, z), Blocks.STONE.defaultBlockState());
            }
        }
        for (int step = 0; step < 6; step++) {
            bossDrop5Blocks.put(new BlockPos(3, 68 - step, 2 + step), Blocks.STONE.defaultBlockState());
        }
        level.blocks = bossDrop5Blocks;
        level.flatTerrain = false;
        List<BlockPos> bossDropPath5 = LocalGridPathfinder.findPath(
                level, new BlockPos(0, 70, 1), new BlockPos(0, 64, 8), 1, 2400, false);
        require(!bossDropPath5.isEmpty() && bossDropPath5.getLast().getY() <= 65,
                "V37-A 5-block boss descent path lands on lower floor instead of stalling on ledge: path="
                        + bossDropPath5);

        Map<BlockPos, BlockState> bossDrop2Blocks = new HashMap<>();
        for (int x = -3; x <= 3; x++) {
            for (int z = -2; z <= 8; z++) {
                bossDrop2Blocks.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
            }
            for (int z = -2; z <= 1; z++) {
                bossDrop2Blocks.put(new BlockPos(x, 65, z), Blocks.STONE.defaultBlockState());
            }
        }
        level.blocks = bossDrop2Blocks;
        List<BlockPos> bossDropPath2 = LocalGridPathfinder.findPath(
                level, new BlockPos(0, 66, 0), new BlockPos(0, 64, 5), 1, 2400, false);
        require(!bossDropPath2.isEmpty() && bossDropPath2.getLast().getY() <= 65,
                "V37-A 2-block boss overhang descent reaches boss floor (strictVerticalArrival): path="
                        + bossDropPath2);

        Map<BlockPos, BlockState> deepFloor37 = new HashMap<>();
        for (int x = -3; x <= 3; x++) {
            for (int z = -2; z <= 8; z++) {
                deepFloor37.put(new BlockPos(x, 5, z), Blocks.STONE.defaultBlockState());
            }
            for (int z = -2; z <= 1; z++) {
                deepFloor37.put(new BlockPos(x, 9, z), Blocks.STONE.defaultBlockState());
            }
        }
        deepFloor37.put(new BlockPos(2, 8, 2), Blocks.STONE.defaultBlockState());
        deepFloor37.put(new BlockPos(2, 7, 3), Blocks.STONE.defaultBlockState());
        deepFloor37.put(new BlockPos(2, 6, 4), Blocks.STONE.defaultBlockState());
        level.blocks = deepFloor37;
        List<BlockPos> deepPath37 = LocalGridPathfinder.findPath(
                level, new BlockPos(0, 10, 0), new BlockPos(0, 6, 6), 1, 2400, false);
        require(!deepPath37.isEmpty() && deepPath37.getLast().getY() <= 7,
                "V37-A Y=6 bottom floor is routable from elevated ledge: path=" + deepPath37);

        Map<BlockPos, BlockState> pillarBoss37 = new HashMap<>();
        for (int x = -4; x <= 4; x++) {
            for (int z = 4; z <= 12; z++) {
                pillarBoss37.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
            }
        }
        pillarBoss37.put(new BlockPos(0, 74, 0), Blocks.STONE.defaultBlockState());
        level.blocks = pillarBoss37;
        level.entities = List.of(v22Own);
        field(Entity.class, "position").set(v22Own, new Vec3(0.5, 64.0, 8.5));
        field(Entity.class, "blockPosition").set(v22Own, new BlockPos(0, 64, 8));
        field(Entity.class, "dimensions").set(v22Own, EntityDimensions.scalable(0.6f, 2.9f));
        field(Entity.class, "position").set(player, new Vec3(0.5, 75.0, 0.5));
        field(Entity.class, "blockPosition").set(player, new BlockPos(0, 75, 0));
        field(Entity.class, "onGround").setBoolean(player, true);
        field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, null);
        field(ZealotFarmController.class, "target").set(v31Ctrl, v22Own);
        field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                .set(v31Combat, local.voidgloom.combat.VoidgloomStateMachine.State.HITSHIELD_BURST);
        var prevShieldStrat37 = field(ZealotFarmController.class, "activeShieldStrategy").get(v31Ctrl);
        field(ZealotFarmController.class, "activeShieldStrategy")
                .set(v31Ctrl, ModConfig.HitshieldStrategy.TERMINATOR_AND_SUMMONS);
        require(v31PathActions.bossPathBlocked(new local.voidgloom.core.Frame.Position(0.5, 64.0, 8.5)),
                "V37-A Terminator Hitshield on cramped 1x1 high perch triggers bossPathBlocked descent");

        field(local.voidgloom.combat.VoidgloomStateMachine.class, "state")
                .set(v31Combat, local.voidgloom.combat.VoidgloomStateMachine.State.DPS_ENGAGE);
        field(ZealotFarmController.class, "activeShieldStrategy").set(v31Ctrl, prevShieldStrat37);
        player.inventory.setItem(6, ewAotv35);
        cfg.useAote = true;
        field(ZealotFarmController.class, "liveRenderFrames").setInt(v31Ctrl, 0);
        field(ZealotFarmController.class, "lastRenderFrameNs").setLong(v31Ctrl, 0L);
        field(ZealotFarmController.class, "nextTeleport").setLong(v31Ctrl, 0L);
        field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
        field(ZealotFarmController.class, "route").set(v31Ctrl, List.of());
        field(ZealotFarmController.class, "routeGoal").set(v31Ctrl, null);
        field(ZealotFarmController.class, "bossStuckTicks").setInt(v31Ctrl, 6);
        field(ZealotFarmController.class, "elevationShiftPrimedTick").setLong(v31Ctrl, -100L);
        field(ZealotFarmController.class, "elevationWarpArmUntilTick").setLong(v31Ctrl, -100L);
        field(ZealotFarmController.class, "lastElevationWarpSentTick").setLong(v31Ctrl, -100L);
        field(ZealotFarmController.class, "lastElevationWarpSentOrigin").set(v31Ctrl, null);
        field(ZealotFarmController.class, "elevationEtherwarpFailedUntilTick").setLong(v31Ctrl, -100L);
        field(ZealotFarmController.class, "nextElevationWarpScanTick").setLong(v31Ctrl, -100L);
        player.setYRot(0.0f);
        player.setXRot(52.0f);
        options.keyShift.setDown(false);
        int bossDownBefore37 = v8GameMode.uses;
        field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 412L);
        v31PathActions.pathTo(new local.voidgloom.core.Frame.Position(0.5, 64.0, 8.5));
        require(options.keyShift.isDown() && v8GameMode.uses == bossDownBefore37,
                "V37-A Boss downward Etherwarp tick 1 primes Shift before firing");
        for (int wt = 1; wt <= 8 && v8GameMode.uses == bossDownBefore37; wt++) {
            Thread.sleep(45);
            field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 412L + wt);
            field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
            v31PathActions.pathTo(new local.voidgloom.core.Frame.Position(0.5, 64.0, 8.5));
        }
        require(v8GameMode.uses == bossDownBefore37 + 1 && v8GameMode.useSlot == 6,
                "V37-A Boss downward Etherwarp completes aim glide and teleports down to safe boss offset floor");

        // V37-B: Wall-detour routing, zero through-wall breadcrumbs, 1.5m slab ceiling reject, walled mob blacklist
        Map<BlockPos, BlockState> wallDetourBlocks37 = new HashMap<>();
        for (int x = -5; x <= 6; x++) {
            for (int z = -2; z <= 8; z++) {
                wallDetourBlocks37.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
            }
        }
        for (int wx = -2; wx <= 2; wx++) {
            for (int wy = 64; wy <= 66; wy++) {
                wallDetourBlocks37.put(new BlockPos(wx, wy, 3), Blocks.STONE.defaultBlockState());
            }
        }
        level.blocks = wallDetourBlocks37;
        List<BlockPos> detourPath37 = LocalGridPathfinder.findPath(
                level, new BlockPos(0, 64, 0), new BlockPos(0, 64, 6), 1, 800, false);
        boolean detourOutside = detourPath37.stream().anyMatch(p -> Math.abs(p.getX()) >= 3);
        boolean hitsWall = detourPath37.stream().anyMatch(p -> p.getZ() == 3 && Math.abs(p.getX()) <= 2);
        require(detourPath37.size() >= 6 && detourOutside && !hitsWall,
                "V37-B Pathfinder detours cleanly around obstructing wall without clipping: path="
                        + detourPath37);

        Map<BlockPos, BlockState> lowCeiling37 = new HashMap<>();
        for (int x = -1; x <= 1; x++) {
            for (int z = 0; z <= 3; z++) {
                lowCeiling37.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
            }
        }
        lowCeiling37.put(new BlockPos(0, 64, 1), Blocks.STONE_SLAB.defaultBlockState());
        lowCeiling37.put(new BlockPos(0, 66, 1), Blocks.STONE.defaultBlockState());
        level.blocks = lowCeiling37;
        List<BlockPos> lowCeilPath37 = LocalGridPathfinder.findPath(
                level, new BlockPos(0, 64, 0), new BlockPos(0, 64, 2), 0, 200, false);
        boolean enteredLowCeil = lowCeilPath37.stream().anyMatch(p -> p.getX() == 0 && p.getZ() == 1);
        require(!enteredLowCeil,
                "V37-B LocalGridPathfinder rejects 1.5m low ceiling above bottom slab: path="
                        + lowCeilPath37);

        Map<BlockPos, BlockState> fullWall37 = new HashMap<>();
        for (int x = -6; x <= 6; x++) {
            for (int z = -2; z <= 8; z++) {
                fullWall37.put(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
            }
            for (int wy = 64; wy <= 66; wy++) {
                fullWall37.put(new BlockPos(x, wy, 3), Blocks.STONE.defaultBlockState());
            }
        }
        level.blocks = fullWall37;
        field(Entity.class, "position").set(player, new Vec3(0.5, 64.0, 0.5));
        field(Entity.class, "blockPosition").set(player, new BlockPos(0, 64, 0));
        field(Entity.class, "onGround").setBoolean(player, true);
        var clippedCrumbsMethod = v31PathActions.getClass().getDeclaredMethod(
                "clippedOpenBreadcrumbs", BlockPos.class, BlockPos.class);
        clippedCrumbsMethod.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<BlockPos> crumbs37 = (List<BlockPos>) clippedCrumbsMethod.invoke(
                v31PathActions, new BlockPos(0, 64, 0), new BlockPos(0, 64, 6));
        require(crumbs37.stream().noneMatch(bp -> bp.getZ() >= 3),
                "V37-B clippedOpenBreadcrumbs never traverses through solid wall: " + crumbs37);

        var walledMob37 = entity(TestBoss.class, 0.5, 64.0);
        field(Entity.class, "position").set(walledMob37, new Vec3(0.5, 64.0, 6.5));
        field(Entity.class, "blockPosition").set(walledMob37, new BlockPos(0, 64, 6));
        field(Entity.class, "dimensions").set(walledMob37, EntityDimensions.scalable(0.6f, 2.9f));
        level.entities = List.of(walledMob37);
        field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, walledMob37.getUUID());
        field(ZealotFarmController.class, "target").set(v31Ctrl, walledMob37);
        field(ZealotFarmController.class, "farmTargetOnOtherFloor").setBoolean(v31Ctrl, false);
        field(ZealotFarmController.class, "route").set(v31Ctrl, List.of());
        field(ZealotFarmController.class, "routeGoal").set(v31Ctrl, null);
        field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 415L);
        ((Map<?, ?>) field(ZealotFarmController.class, "farmBlacklistUntil").get(v31Ctrl)).clear();
        v35PathToNear.invoke(v31PathActions,
                new local.voidgloom.core.Frame.Position(0.5, 64.0, 6.5), 2, false, false);
        require(field(ZealotFarmController.class, "farmTarget").get(v31Ctrl) == null
                        && ((Map<?, ?>) field(ZealotFarmController.class, "farmBlacklistUntil")
                                .get(v31Ctrl)).containsKey(walledMob37.getUUID()),
                "V37-B Unreachable walled farm mob blacklists instead of wall-ramming");
        ((Map<?, ?>) field(ZealotFarmController.class, "farmBlacklistUntil").get(v31Ctrl)).clear();

        // V37-C: Soulcry cooldown survives subsequent Wand/Terminator cast & burst rhythm envelope
        ItemStack katana37 = new ItemStack(Items.DIAMOND_SWORD);
        katana37.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                Component.literal("Atomsplit Katana"));
        ItemStack wand37 = new ItemStack(Items.STICK);
        wand37.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                Component.literal("Wand of Atonement"));
        CompoundTag wandTag37 = new CompoundTag();
        wandTag37.putString("id", "WAND_OF_ATONEMENT");
        wand37.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, CustomData.of(wandTag37));
        player.inventory.setItem(3, katana37);
        player.inventory.setItem(2, wand37);
        cfg.useSoulcry = true;
        cfg.useWand = true;
        field(ZealotFarmController.class, "combatClockOffset").setLong(v31Ctrl, 0L);
        field(ZealotFarmController.class, "hasCombatClock").setBoolean(v31Ctrl, false);
        field(ZealotFarmController.class, "farmTarget").set(v31Ctrl, null);
        field(ZealotFarmController.class, "target").set(v31Ctrl, v22Own);
        field(ZealotFarmController.class, "lastUseTick").setLong(v31Ctrl, -1L);
        field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 417L);
        require(v31PathActions.use(SurvivalController.Item.KATANA),
                "V37-C Casts KATANA before unrelated item use");
        field(ZealotFarmController.class, "tick").setLong(v31Ctrl, 418L);
        require(v31PathActions.use(SurvivalController.Item.WAND),
                "V37-C Wand cast overwrites lastAbilityAttemptItem without erasing lastKatanaCastMs");
        ZealotFarmController.onChatMessage("This ability is on cooldown for 4s.");
        long paddedNextSoulcry = field(local.voidgloom.combat.VoidgloomStateMachine.class, "nextSoulcry")
                .getLong(v31Combat);
        require(paddedNextSoulcry >= 418L + 82L && paddedNextSoulcry <= 418L + 85L,
                "V37-C Soulcry cooldown message honors +2..+5t pad even after subsequent Wand cast: next="
                        + paddedNextSoulcry);

        StochasticInputEngine burstInputs37 = new StochasticInputEngine(new java.util.Random(37L));
        java.util.Set<Long> distinctIntervals37 = new java.util.HashSet<>();
        for (int bi = 0; bi < 40; bi++) {
            long iv = burstInputs37.combatClickIntervalMs(false);
            require(iv >= 111L && iv <= 166L,
                    "V37-C Humanized click rhythm stays strictly in [111, 166]ms: got=" + iv);
            distinctIntervals37.add(iv);
        }
        require(distinctIntervals37.size() >= 8,
                "V37-C Humanized click burst exhibits natural timing variance: distinct="
                        + distinctIntervals37.size());
        System.out.println("PASS V37 boss descent, anti-wall pathing/breadcrumbs, Soulcry cooldown and click rhythm");
    }

    private static <T> T fixture(Class<T> type) throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Object unsafe = field(unsafeClass, "theUnsafe").get(null);
        return type.cast(unsafeClass.getMethod("allocateInstance", Class.class).invoke(unsafe, type));
    }

    private static <T extends Entity> T entity(Class<T> type, double x, double y) throws Exception {
        T entity = fixture(type);
        field(Entity.class, "position").set(entity, new Vec3(x, y, 0));
        entity.setUUID(UUID.randomUUID());
        return entity;
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private static final class TestLevel extends ClientLevel {
        Map<BlockPos, BlockState> blocks;
        List<Entity> entities;
        DimensionType dimension;
        WorldBorder border;
        boolean flatTerrain;
        boolean forceBlockClip;

        TestLevel() { super(null, null, null, null, 0, 0, null, false, 0, 0); }
        @Override public boolean hasChunk(int x, int z) { return true; }
        @Override public Iterable<Entity> entitiesForRendering() { return entities; }
        @Override public Entity getEntity(UUID id) {
            if (entities == null || id == null) return null;
            for (Entity e : entities) {
                if (id.equals(e.getUUID())) return e;
            }
            return null;
        }
        @Override public DimensionType dimensionType() { return dimension; }
        @Override public WorldBorder getWorldBorder() { return border; }
        @Override public BlockState getBlockState(BlockPos pos) {
            return blocks.getOrDefault(pos, (flatTerrain && pos.getY() < 64 ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }
        @Override public BlockHitResult clip(ClipContext context) {
            if (forceBlockClip) {
                return new BlockHitResult(context.getTo(), Direction.NORTH, BlockPos.containing(context.getTo()), false);
            }
            if (blocks != null && !blocks.isEmpty()) {
                Vec3 from = context.getFrom();
                Vec3 to = context.getTo();
                for (int i = 1; i <= 16; i++) {
                    double t = i / 16.0;
                    Vec3 p = from.lerp(to, t);
                    BlockPos bp = BlockPos.containing(p);
                    if (!getBlockState(bp).getCollisionShape(this, bp).isEmpty()) {
                        return new BlockHitResult(p, Direction.NORTH, bp, false);
                    }
                }
            }
            return BlockHitResult.miss(context.getTo(), Direction.UP, BlockPos.containing(context.getTo()));
        }
    }

    private static final class TestBlockStates extends BlockStateInterface {
        TestLevel level;

        TestBlockStates() { super(null); }
        @Override public BlockState get0(int x, int y, int z) { return level.getBlockState(new BlockPos(x, y, z)); }
        @Override public boolean isLoaded(int x, int z) { return Math.abs(x) <= 16 && Math.abs(z) <= 16; }
        @Override public boolean worldContainsLoadedChunk(int x, int z) { return isLoaded(x, z); }
    }

    private static final class TestCalculation extends CalculationContext {
        TestCalculation() { super(null); }
        @Override public double costOfPlacingAt(int x, int y, int z, BlockState state) { return ActionCosts.COST_INF; }
        @Override public double breakCostMultiplierAt(int x, int y, int z, BlockState state) { return ActionCosts.COST_INF; }
    }

    private static final class TestPlayer extends LocalPlayer {
        boolean dead;
        boolean usingItem;
        float healthOverride = -1.0f;
        String overlay = "";
        Inventory inventory;

        TestPlayer() { super(null, null, null, null, null, null, false, null); }
        @Override public GameProfile getGameProfile() { return new GameProfile(new UUID(0, 99), PLAYER); }
        @Override public boolean isDeadOrDying() { return dead; }
        @Override public boolean isSpectator() { return false; }
        @Override public boolean isUsingItem() { return usingItem; }
        @Override public void stopUsingItem() { usingItem = false; }
        @Override public boolean isShiftKeyDown() { return input != null && super.isShiftKeyDown(); }
        @Override public double entityInteractionRange() { return 3.0; }
        @Override public float getHealth() { return healthOverride < 0.0f ? 100.0f : healthOverride; }
        @Override public double getAttributeValue(Holder<Attribute> attribute) { return 100.0; }
        @Override public net.minecraft.world.effect.MobEffectInstance getEffect(Holder<net.minecraft.world.effect.MobEffect> effect) { return null; }
        @Override public void setSprinting(boolean sprinting) { }
        @Override public Inventory getInventory() { return inventory; }
        @Override public void swing(InteractionHand hand) { }
        @Override public void sendOverlayMessage(Component message) { overlay = message.getString(); }
    }

    private static final class TestGameMode extends MultiPlayerGameMode {
        int uses, useSlot, attackSlot;
        boolean releasedUseItem;
        TestGameMode() { super(null, null); }
        @Override public InteractionResult useItem(Player player, InteractionHand hand) {
            uses++;
            useSlot = player.getInventory().getSelectedSlot();
            return InteractionResult.PASS;
        }
        @Override public void releaseUsingItem(Player player) {
            releasedUseItem = true;
            player.stopUsingItem();
        }
        @Override public void attack(Player player, Entity target) { attackSlot = player.getInventory().getSelectedSlot(); }
        @Override public void stopDestroyBlock() { }
    }

    private static final class TestConnection extends Connection {
        boolean online;
        int disconnects;
        TestConnection() { super(PacketFlow.CLIENTBOUND); }
        @Override public boolean isConnected() { return online; }
        @Override public void disconnect(Component reason) { disconnects++; online = false; }
    }

    private static final class TestListener extends ClientPacketListener {
        TestConnection network;
        int commands;
        String command;
        TestListener() { super(null, null, null); }
        @Override public Connection getConnection() { return network; }
        @Override public void sendCommand(String value) { commands++; command = value; }
    }

    private static final class TestBoss extends EnderMan {
        BlockState held;
        boolean invisible;
        Component customName;

        TestBoss() { super(null, null); }
        @Override public boolean isAlive() { return true; }
        @Override public boolean isInvisible() { return invisible; }
        @Override public float getHealth() { return 100.0f; }
        @Override public double getAttributeValue(Holder<Attribute> attribute) { return 100.0; }
        @Override public double distanceToSqr(Entity entity) { return 0; }
        @Override public BlockState getCarriedBlock() { return held; }
        @Override public Component getCustomName() { return customName != null ? customName : Component.literal("[Lv655] Voidgloom Seraph IV 120M/210M❤"); }
    }

    private static final class TestStand extends ArmorStand {
        Component label;
        ItemStack helmet;
        boolean invisible;

        TestStand() { super(null, null); }
        @Override public boolean isAlive() { return true; }
        @Override public boolean isMarker() { return false; }
        @Override public boolean isInvisible() { return invisible; }
        @Override public double distanceToSqr(Entity entity) { return 0; }
        @Override public Component getCustomName() { return label; }
        @Override public ItemStack getItemBySlot(EquipmentSlot slot) { return helmet == null ? ItemStack.EMPTY : helmet; }
    }

    private static final class TestGuardian extends Guardian {
        LivingEntity attackTarget;

        TestGuardian() { super(null, null); }
        @Override public boolean isAlive() { return true; }
        @Override public boolean hasActiveAttackTarget() { return attackTarget != null; }
        @Override public LivingEntity getActiveAttackTarget() { return attackTarget; }
    }

    private static final class TestItemEntity extends ItemEntity {
        ItemStack stack = ItemStack.EMPTY;

        TestItemEntity() { super(null, 0, 0, 0, ItemStack.EMPTY); }
        @Override public boolean isAlive() { return true; }
        @Override public ItemStack getItem() { return stack == null ? ItemStack.EMPTY : stack; }
    }
}
