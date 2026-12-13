package local.voidgloom.gui;

import local.voidgloom.config.ModConfig;
import local.voidgloom.core.SkyblockItemResolver;
import local.voidgloom.engine.BossGearInspector;
import local.voidgloom.engine.KeyInputHandler;
import local.voidgloom.engine.ZealotFarmController;
import net.azureaaron.dandelion.api.ButtonOption;
import net.azureaaron.dandelion.api.ConfigCategory;
import net.azureaaron.dandelion.api.ConfigManager;
import net.azureaaron.dandelion.api.ConfigType;
import net.azureaaron.dandelion.api.DandelionConfigScreen;
import net.azureaaron.dandelion.api.LabelOption;
import net.azureaaron.dandelion.api.Option;
import net.azureaaron.dandelion.api.OptionGroup;
import net.azureaaron.dandelion.api.controllers.BooleanController;
import net.azureaaron.dandelion.api.controllers.EnumController;
import net.azureaaron.dandelion.api.controllers.FloatController;
import net.azureaaron.dandelion.api.controllers.IntegerController;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Builds autoVoidgloom's configuration GUI directly with Skyblocker's Dandelion
 * framework (MoulConfig & YACL), backed by Dandelion's official ConfigManager.create(...) factory.
 */
public final class SkyblockerConfigBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("autovoidgloom/skyblocker-ui");
    private static final Component TAG_CORE = Component.literal("Core").withStyle(ChatFormatting.GOLD);
    private static final Component TAG_COMBAT = Component.literal("Boss").withStyle(ChatFormatting.LIGHT_PURPLE);
    private static final Component TAG_FARM = Component.literal("Spawn").withStyle(ChatFormatting.GREEN);
    private static final Component TAG_SAFETY = Component.literal("Safety").withStyle(ChatFormatting.AQUA);
    private static volatile ConfigManager<ModConfig> sharedManager;

    private SkyblockerConfigBridge() { }

    public static ConfigManager<ModConfig> createManager(Path path) {
        return ConfigManager.create(ModConfig.class, path, builder -> builder.disableHtmlEscaping());
    }

    private static ConfigManager<ModConfig> defaultManager() {
        ConfigManager<ModConfig> current = sharedManager;
        if (current == null) {
            synchronized (SkyblockerConfigBridge.class) {
                current = sharedManager;
                if (current == null) {
                    current = createManager(ModConfig.configPath());
                    sharedManager = current;
                }
            }
        }
        return current;
    }

    public static void syncFromLive(ModConfig live) {
        syncFromLive(sharedManager, live);
    }

    public static void syncFromLive(ConfigManager<ModConfig> manager, ModConfig live) {
        if (manager == null || live == null) return;
        live.normalize();
        ModConfig managedUnpatched = manager.unpatchedInstance();
        if (managedUnpatched != null && managedUnpatched != live) {
            managedUnpatched.copyFrom(live);
        }
        manager.updatePatchedInstance();
    }

    public static Screen createScreen(Screen parent) {
        ModConfig liveConfig = ModConfig.getInstance();
        Minecraft mc = Minecraft.getInstance();
        DandelionConfigScreen dandelion = build(defaultManager(), liveConfig, mc);
        ConfigType type = liveConfig.uiBackend == ModConfig.UiBackend.SKYBLOCKER_YACL
                ? ConfigType.YACL
                : ConfigType.MOUL_CONFIG;
        return dandelion.generateScreen(parent, type);
    }

    public static DandelionConfigScreen build(ModConfig liveConfig, Minecraft client) {
        return build(defaultManager(), liveConfig, client);
    }

    public static DandelionConfigScreen build(ConfigManager<ModConfig> manager, ModConfig liveConfig, Minecraft client) {
        ModConfig targetLive = liveConfig == null ? ModConfig.getInstance() : liveConfig;
        targetLive.normalize();
        ModConfig managedUnpatched = manager.unpatchedInstance();
        if (managedUnpatched != null && managedUnpatched != targetLive) {
            managedUnpatched.copyFrom(targetLive);
        }
        manager.updatePatchedInstance();

        return DandelionConfigScreen.create(manager, (defaults, cfg, builder) -> {
            builder.title(Component.literal("★ ").withStyle(ChatFormatting.AQUA)
                    .append(Component.literal("autoVoidgloom").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
                    .append(Component.literal("  v1.17").withStyle(ChatFormatting.GRAY)));

            // 1. Quick Start
            LabelOption quickBanner = LabelOption.createBuilder()
                    .label(Component.literal("Auto-runs the full Voidgloom loop: Accept Quest → Farm Mobs → Kill Boss → Collect Loot.")
                                    .withStyle(ChatFormatting.GRAY),
                            buildGearSummaryLine(client, targetLive))
                    .build();

            OptionGroup coreGroup = OptionGroup.createBuilder()
                    .id(id("group_quick_core"))
                    .name(Component.literal("✦ Quick Setup").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                    .description(Component.literal("Essential Voidgloom settings — change hotkeys anytime in Minecraft Controls.")
                            .withStyle(ChatFormatting.GRAY))
                    .collapsed(false)
                    .option(boolOpt("macro_enabled", "Enable Auto Voidgloom", ChatFormatting.GREEN, true,
                            "Turns the Auto Voidgloom Slayer loop ON or OFF.",
                            null, TAG_CORE, false,
                            () -> targetLive == ModConfig.getInstance() && client != null && client.level != null
                                    ? ZealotFarmController.isActive()
                                    : cfg.macroEnabled,
                            value -> {
                                boolean next = value;
                                Minecraft mc = client != null ? client : Minecraft.getInstance();
                                if (mc != null && mc.level != null) {
                                    if (!value && ZealotFarmController.isActive()) {
                                        ZealotFarmController.stop(mc);
                                    } else if (value && !ZealotFarmController.isActive()) {
                                        try {
                                            ZealotFarmController.start(mc, KeyInputHandler.optionsPath());
                                        } catch (Exception exception) {
                                            LOGGER.warn("Cannot start engine from Skyblocker UI", exception);
                                        }
                                    }
                                    next = ZealotFarmController.isActive();
                                    ModNotificationHud.notifyActivation(
                                            next,
                                            false,
                                            "Tier " + targetLive.slayerTier + "  •  " + (next ? "Engaged" : "Disarmed"));
                                }
                                cfg.macroEnabled = next;
                                if (targetLive != cfg) {
                                    targetLive.macroEnabled = next;
                                }
                            }))
                    .option(intSlider("slayer_tier", "Boss Tier", ChatFormatting.LIGHT_PURPLE,
                            "Voidgloom Seraph tier to farm (Tier I – IV).",
                            TAG_CORE, defaults.slayerTier, () -> cfg.slayerTier,
                            syncInt(cfg, targetLive, (c, v) -> c.slayerTier = v), 1, 4, 1))
                    .option(enumOpt("hitshield_strategy", "Hitshield Weapon", ChatFormatting.YELLOW,
                            "How to break Hitshield: auto-detect Terminator & Summons on your hotbar, or pick one manually.",
                            null, TAG_COMBAT, defaults.hitshieldStrategy, () -> cfg.hitshieldStrategy,
                            sync(cfg, targetLive, (c, v) -> c.hitshieldStrategy = v),
                            ModConfig.HitshieldStrategy::label))
                    .option(enumOpt("fd_auto_shift", "Final Destination Shift", ChatFormatting.LIGHT_PURPLE,
                            "Holds sneak in combat when wearing 4/4 Final Destination Armor for bonus stats.",
                            null, TAG_COMBAT, defaults.finalDestinationShift, () -> cfg.finalDestinationShift,
                            sync(cfg, targetLive, (c, v) -> c.finalDestinationShift = v),
                            ModConfig.FinalDestinationShiftMode::label))
                    .option(enumOpt("auto_slayer_mode", "Auto-Slayer", ChatFormatting.AQUA,
                            "Supports Hypixel Auto-Slayer (Slayer LvL 6+) or falls back to Abiphone / Batphone.",
                            null, TAG_CORE, defaults.autoSlayerMode, () -> cfg.autoSlayerMode,
                            sync(cfg, targetLive, (c, v) -> c.autoSlayerMode = v),
                            ModConfig.AutoSlayerMode::label))
                    .option(enumOpt("spawn_area_mode", "Hunting Zone", ChatFormatting.GREEN,
                            "Restricts which End area mobs count toward spawning your boss.",
                            null, TAG_FARM, defaults.spawnAreaMode, () -> cfg.spawnAreaMode,
                            sync(cfg, targetLive, (c, v) -> c.spawnAreaMode = v),
                            ModConfig.SpawnAreaMode::label))
                    .option(editHudButton("edit_hud_quick", client))
                    .build();

            OptionGroup questAdvGroup = OptionGroup.createBuilder()
                    .id(id("group_quick_advanced"))
                    .name(Component.literal("» Quest Calling & Menu Style").withStyle(ChatFormatting.GRAY))
                    .description(Component.literal("Maddox contact method, missing gear checks, and menu look.")
                            .withStyle(ChatFormatting.GRAY))
                    .collapsed(true)
                    .option(boolOpt("auto_quest", "Auto Quest Restart", ChatFormatting.WHITE, false,
                            "Claims finished quests and starts the next Voidgloom boss automatically.",
                            null, TAG_CORE, defaults.autoQuest, () -> cfg.autoQuest,
                            syncBool(cfg, targetLive, (c, v) -> c.autoQuest = v)))
                    .option(enumOpt("quest_method", "Call Maddox Via", ChatFormatting.WHITE,
                            "Opens your Abiphone and clicks Maddox the Slayer GUI, runs /call maddox, or uses Batphone.",
                            null, TAG_CORE, defaults.questMethod, () -> cfg.questMethod,
                            sync(cfg, targetLive, (c, v) -> c.questMethod = v),
                            ModConfig.QuestMethod::label))
                    .option(intSlider("slayer_cooldown", "Call Cooldown (Ticks)", ChatFormatting.WHITE,
                            "Minimum delay between quest call attempts (20 ticks = 1 second).",
                            TAG_CORE, defaults.slayerCommandCooldownTicks, () -> cfg.slayerCommandCooldownTicks,
                            syncInt(cfg, targetLive, (c, v) -> c.slayerCommandCooldownTicks = v), 100, 1200, 20))
                    .option(enumOpt("missing_item_policy", "Missing Gear Handling", ChatFormatting.WHITE,
                            "Warn & adapt if gear is missing, or block starting until essentials are on hotbar.",
                            null, TAG_CORE, defaults.missingItemPolicy, () -> cfg.missingItemPolicy,
                            sync(cfg, targetLive, (c, v) -> c.missingItemPolicy = v),
                            ModConfig.MissingItemPolicy::label))
                    .option(enumOpt("ui_backend", "Menu Theme", ChatFormatting.AQUA,
                            "Switch between Skyblocker MoulConfig, Skyblocker YACL, or the compact built-in UI.",
                            null, TAG_CORE, defaults.uiBackend, () -> cfg.uiBackend,
                            sync(cfg, targetLive, (c, v) -> c.uiBackend = v),
                            ModConfig.UiBackend::label))
                    .build();

            builder.category(ConfigCategory.createBuilder()
                    .id(id("category_quick"))
                    .name(Component.literal("★ Quick Start").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                    .description(Component.literal("Main switch, Boss Tier, Hitshield weapon, and HUD layout editor."))
                    .option(quickBanner)
                    .group(coreGroup)
                    .group(questAdvGroup)
                    .build());

            // 2. Boss Combat
            OptionGroup mechanicsGroup = OptionGroup.createBuilder()
                    .id(id("group_combat_mechanics"))
                    .name(Component.literal("✦ Boss Fight & Abilities").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
                    .description(Component.literal("Laser dodging, Overflux boss positioning, Fire Veil DPS, Katana, and Summons.")
                            .withStyle(ChatFormatting.GRAY))
                    .collapsed(false)
                    .option(enumOptStyled("radiation_dodge_mode", "Laser Dodge Style", ChatFormatting.RED,
                            "Stand & Jump waits calmly and jumps over approaching beams without running into walls.",
                            null, TAG_COMBAT, defaults.radiationDodgeMode, () -> cfg.radiationDodgeMode,
                            sync(cfg, targetLive, (c, v) -> c.radiationDodgeMode = v),
                            mode -> mode == ModConfig.RadiationDodgeMode.STAND_AND_JUMP
                                    ? Component.literal(mode.label()).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
                                    : Component.literal(mode.label()).withStyle(ChatFormatting.YELLOW)))
                    .option(boolOpt("soul_whip_laser", "Soul Whip in Laser Phase", ChatFormatting.AQUA, false,
                            "Whips the boss from range during Radiation Phase for Drain Vitality recovery and Mana Steal.",
                            "Replaces Wither Cloak (Creeper Veil) so Vitality is never drained.",
                            TAG_COMBAT, defaults.useSoulWhipInLaser, () -> cfg.useSoulWhipInLaser,
                            syncBool(cfg, targetLive, (c, v) -> c.useSoulWhipInLaser = v)))
                    .option(floatSlider("laser_offset_ticks", "Laser Jump Offset (ticks)", ChatFormatting.YELLOW,
                            "Fine-tune laser jump timing: increase if jumping late, decrease if jumping early.",
                            TAG_COMBAT, (float) defaults.laserOffsetTicks, () -> (float) cfg.laserOffsetTicks,
                            syncFloat(cfg, targetLive, (c, v) -> c.laserOffsetTicks = v.doubleValue()),
                            -4.00f, 6.00f, 0.50f))
                    .option(boolOpt("melee_backpedal", "Slow Backpedal (Shift Melee)", ChatFormatting.AQUA, true,
                            "Steps slowly backward while attacking so you keep clean melee reach.",
                            "Stays inside your placed Power Orb / Overflux heal circle.",
                            TAG_COMBAT, defaults.meleeBackpedal, () -> cfg.meleeBackpedal,
                            syncBool(cfg, targetLive, (c, v) -> c.meleeBackpedal = v)))
                    .option(boolOpt("use_power_orb", "Power Orb / Overflux (Boss Only)", ChatFormatting.AQUA, false,
                            "Places Overflux, Plasmaflux, Mana Flux, or Flare during Voidgloom Boss fights.",
                            "Never wastes Power Orb on Minibosses.",
                            TAG_COMBAT, defaults.usePowerOrb, () -> cfg.usePowerOrb,
                            syncBool(cfg, targetLive, (c, v) -> c.usePowerOrb = v)))
                    .option(floatSlider("overflux_tether_radius", "Overflux Stay Radius (m)", ChatFormatting.AQUA,
                            "Maximum distance to drift away from your deployed Power Orb.",
                            TAG_COMBAT, (float) defaults.overfluxTetherRadius, () -> (float) cfg.overfluxTetherRadius,
                            syncFloat(cfg, targetLive, (c, v) -> c.overfluxTetherRadius = v.doubleValue()),
                            6.00f, 18.00f, 0.50f))
                    .option(boolOpt("use_fire_veil", "Fire Veil Wand (DPS)", ChatFormatting.GOLD, true,
                            "Triggers Fire Veil Wand every 5s when near the Boss or Miniboss during DPS.",
                            null, TAG_COMBAT, defaults.useFireVeil, () -> cfg.useFireVeil,
                            syncBool(cfg, targetLive, (c, v) -> c.useFireVeil = v)))
                    .option(enumOpt("armor_combat_mode", "Armor Combat Profile", ChatFormatting.GOLD,
                            "Auto-detects Final Destination vs Crimson / Warden Helmet.",
                            "Crimson + Warden disables combat shift, teleports more while farming, and prioritizes phase-skip buffs.",
                            TAG_COMBAT, defaults.armorCombatMode, () -> cfg.armorCombatMode,
                            sync(cfg, targetLive, (c, v) -> c.armorCombatMode = v),
                            ModConfig.ArmorCombatMode::label))
                    .option(boolOpt("use_ragnarock", "Ragnarock Axe (Laser)", ChatFormatting.GOLD, true,
                            "Channels Ragnarock Axe when ~4s remain in Voidgloom laser phase for 1.5x Strength.",
                            null, TAG_COMBAT, defaults.useRagnarock, () -> cfg.useRagnarock,
                            syncBool(cfg, targetLive, (c, v) -> c.useRagnarock = v)))
                    .option(boolOpt("use_bad_health", "Sword of Bad Health", ChatFormatting.GOLD, true,
                            "Activates Sword of Bad Health for up to +100 Strength when healthy.",
                            null, TAG_COMBAT, defaults.useSwordOfBadHealth, () -> cfg.useSwordOfBadHealth,
                            syncBool(cfg, targetLive, (c, v) -> c.useSwordOfBadHealth = v)))
                    .option(boolOpt("use_weird_tuba", "Weird / Weirder Tuba", ChatFormatting.GOLD, true,
                            "Uses Weird Tuba on cooldown for Strength and Speed during boss fights.",
                            null, TAG_COMBAT, defaults.useWeirdTuba, () -> cfg.useWeirdTuba,
                            syncBool(cfg, targetLive, (c, v) -> c.useWeirdTuba = v)))
                    .option(boolOpt("use_soulcry", "Katana Soulcry", ChatFormatting.LIGHT_PURPLE, false,
                            "Activates Voidedge / Vorpal / Atomsplit Katana ability for bonus ferocity.",
                            null, TAG_COMBAT, defaults.useSoulcry, () -> cfg.useSoulcry,
                            syncBool(cfg, targetLive, (c, v) -> c.useSoulcry = v)))
                    .option(boolOpt("use_summons", "Necromancy Summons", ChatFormatting.LIGHT_PURPLE, false,
                            "Spawns Reaper Scythe / Summoning Ring mobs during Hitshields.",
                            null, TAG_COMBAT, defaults.useSummons, () -> cfg.useSummons,
                            syncBool(cfg, targetLive, (c, v) -> c.useSummons = v)))
                    .build();

            OptionGroup mobilityTermGroup = OptionGroup.createBuilder()
                    .id(id("group_combat_mobility_term"))
                    .name(Component.literal("» Terminator, AOTV & Loot Swap").withStyle(ChatFormatting.AQUA))
                    .description(Component.literal("Shortbow range settings, safe AOTV warps, and Magic Find swap.")
                            .withStyle(ChatFormatting.GRAY))
                    .collapsed(true)
                    .option(boolOpt("use_aote", "AOTE / AOTV Warps", ChatFormatting.AQUA, false,
                            "Teleports toward distant targets cleanly and rescues if knocked into the Void.",
                            null, TAG_COMBAT, defaults.useAote, () -> cfg.useAote,
                            syncBool(cfg, targetLive, (c, v) -> c.useAote = v)))
                    .option(floatSlider("aotv_warp_dist", "Min Warp Distance (m)", ChatFormatting.AQUA,
                            "Minimum distance required before using AOTE / AOTV.",
                            TAG_COMBAT, (float) defaults.aotvWarpDistance, () -> (float) cfg.aotvWarpDistance,
                            syncFloat(cfg, targetLive, (c, v) -> c.aotvWarpDistance = v.doubleValue()),
                            5.00f, 18.00f, 0.50f))
                    .option(floatSlider("terminator_safe_dist", "Terminator Distance (m)", ChatFormatting.GOLD,
                            "Target spacing for Terminator Explosive Arrows (default 5.8m; stays safely outside 25% splash).",
                            TAG_COMBAT, (float) defaults.terminatorSafeDistance,
                            () -> (float) cfg.terminatorSafeDistance,
                            syncFloat(cfg, targetLive, (c, v) -> c.terminatorSafeDistance = v.doubleValue()),
                            2.20f, 9.50f, 0.20f))
                    .option(boolOpt("terminator_aim_feet", "Aim Feet with Terminator", ChatFormatting.WHITE, false,
                            "Aims low at boss feet for consistent Explosive Arrow splash hits.",
                            null, TAG_COMBAT, defaults.terminatorAimFeet, () -> cfg.terminatorAimFeet,
                            syncBool(cfg, targetLive, (c, v) -> c.terminatorAimFeet = v)))
                    .option(boolOpt("despawn_summons_after", "Despawn Summons After Shield", ChatFormatting.WHITE, false,
                            "Shift + right-clicks your summon item once Hitshield breaks.",
                            null, TAG_COMBAT, defaults.despawnSummonsAfterShield, () -> cfg.despawnSummonsAfterShield,
                            syncBool(cfg, targetLive, (c, v) -> c.despawnSummonsAfterShield = v)))
                    .option(boolOpt("use_magic_find", "Daedalus <5% HP Swap", ChatFormatting.GOLD, false,
                            "Switches to Daedalus Axe/Blade below 5% boss HP for Magic Find.",
                            null, TAG_COMBAT, defaults.useMagicFindSwap, () -> cfg.useMagicFindSwap,
                            syncBool(cfg, targetLive, (c, v) -> c.useMagicFindSwap = v)))
                    .build();

            OptionGroup advCombatGroup = OptionGroup.createBuilder()
                    .id(id("group_combat_tuning"))
                    .name(Component.literal("» Fine-Tuning").withStyle(ChatFormatting.GRAY))
                    .description(Component.literal("Weapon slot overrides, melee reach, camera smoothness, and looting.")
                            .withStyle(ChatFormatting.GRAY))
                    .collapsed(true)
                    .option(intSlider("boss_weapon_slot", "Boss Weapon Slot (0=Auto)", ChatFormatting.WHITE,
                            "0 picks your best Katana automatically; 1–9 locks a fixed hotbar slot.",
                            TAG_COMBAT, defaults.bossWeaponSlot, () -> cfg.bossWeaponSlot,
                            syncInt(cfg, targetLive, (c, v) -> c.bossWeaponSlot = v), 0, 9, 1))
                    .option(floatSlider("boss_distance", "Melee Reach Distance (m)", ChatFormatting.WHITE,
                            "Preferred fighting distance while swinging at the boss.",
                            TAG_COMBAT, (float) defaults.bossCombatDistance,
                            () -> (float) cfg.bossCombatDistance,
                            syncFloat(cfg, targetLive, (c, v) -> c.bossCombatDistance = v.doubleValue()),
                            2.20f, 3.50f, 0.10f))
                    .option(boolOpt("orbit_combat", "Strafe in Combat", ChatFormatting.WHITE, false,
                            "Circles smoothly around the boss to avoid stationary hits.",
                            null, TAG_COMBAT, defaults.orbitInCombat, () -> cfg.orbitInCombat,
                            syncBool(cfg, targetLive, (c, v) -> c.orbitInCombat = v)))
                    .option(intSlider("gaze_focus", "Head Stare Ticks", ChatFormatting.WHITE,
                            "How long to look at each Nukekubi skull before clearing it.",
                            TAG_COMBAT, defaults.gazeFocusTicks, () -> cfg.gazeFocusTicks,
                            syncInt(cfg, targetLive, (c, v) -> c.gazeFocusTicks = v), 10, 20, 1))
                    .option(floatSlider("aim_speed", "Camera Turn Speed", ChatFormatting.WHITE,
                            "Smoothness speed for camera rotation (0.25x – 3.00x).",
                            TAG_COMBAT, (float) defaults.aimSpeedMultiplier,
                            () -> (float) cfg.aimSpeedMultiplier,
                            syncFloat(cfg, targetLive, (c, v) -> c.aimSpeedMultiplier = v.doubleValue()),
                            0.25f, 3.00f, 0.05f))
                    .option(boolOpt("auto_loot", "Pick Up Drops", ChatFormatting.WHITE, false,
                            "Walks over nearby dropped loot right after killing the boss.",
                            null, TAG_COMBAT, defaults.autoLoot, () -> cfg.autoLoot,
                            syncBool(cfg, targetLive, (c, v) -> c.autoLoot = v)))
                    .option(intSlider("loot_radius", "Loot Search Range (m)", ChatFormatting.WHITE,
                            "Maximum block distance to check for dropped items.",
                            TAG_COMBAT, defaults.lootRadius, () -> cfg.lootRadius,
                            syncInt(cfg, targetLive, (c, v) -> c.lootRadius = v), 4, 12, 1))
                    .build();

            builder.category(ConfigCategory.createBuilder()
                    .id(id("category_combat"))
                    .name(Component.literal("✦ Boss Combat").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
                    .description(Component.literal("Boss phases, Terminator Hitshield, Shift-melee kiting, and DPS tools."))
                    .group(mechanicsGroup)
                    .group(mobilityTermGroup)
                    .group(advCombatGroup)
                    .build());

            // 3. Spawning & Healing
            OptionGroup spawnGroup = OptionGroup.createBuilder()
                    .id(id("group_farm_spawn"))
                    .name(Component.literal("✦ Boss Spawning").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD))
                    .description(Component.literal("Automatically hunts Endermen, Zealots, and Slayer Minibosses.")
                            .withStyle(ChatFormatting.GRAY))
                    .collapsed(false)
                    .option(boolOpt("farm_zealots", "Hunt Mobs to Spawn Boss", ChatFormatting.GREEN, true,
                            "Finds and kills Endermen / Zealots until your boss spawns.",
                            null, TAG_FARM, defaults.farmZealots, () -> cfg.farmZealots,
                            syncBool(cfg, targetLive, (c, v) -> c.farmZealots = v)))
                    .option(boolOpt("target_minibosses", "Prioritize Minibosses", ChatFormatting.GOLD, false,
                            "Focuses Voidling Devotee, Voidling Radical, and Voidcrazed Maniac for fast XP.",
                            null, TAG_FARM, defaults.targetMinibosses, () -> cfg.targetMinibosses,
                            syncBool(cfg, targetLive, (c, v) -> c.targetMinibosses = v)))
                    .option(boolOpt("soulcry_miniboss", "Soulcry on Miniboss", ChatFormatting.LIGHT_PURPLE, false,
                            "Uses Katana ability when fighting T4 Minibosses.",
                            null, TAG_FARM, defaults.soulcryOnMiniboss, () -> cfg.soulcryOnMiniboss,
                            syncBool(cfg, targetLive, (c, v) -> c.soulcryOnMiniboss = v)))
                    .option(boolOpt("patrol_when_empty", "Roam When Area Clear", ChatFormatting.WHITE, false,
                            "Walks around your starting spot while waiting for respawns.",
                            null, TAG_FARM, defaults.patrolWhenEmpty, () -> cfg.patrolWhenEmpty,
                            syncBool(cfg, targetLive, (c, v) -> c.patrolWhenEmpty = v)))
                    .build();

            OptionGroup healGroup = OptionGroup.createBuilder()
                    .id(id("group_farm_healing"))
                    .name(Component.literal("♥ Healing & Protection").withStyle(ChatFormatting.RED, ChatFormatting.BOLD))
                    .description(Component.literal("Keeps healing crisp during boss fights without wasting mana while farming.")
                            .withStyle(ChatFormatting.GRAY))
                    .collapsed(false)
                    .option(boolOpt("boss_only_wand", "Save Wand While Spawning", ChatFormatting.AQUA, true,
                            "Only keeps Wand ticking during Boss fights — farms normally unless HP drops low.",
                            null, TAG_COMBAT, defaults.bossOnlyWandUpkeep, () -> cfg.bossOnlyWandUpkeep,
                            syncBool(cfg, targetLive, (c, v) -> c.bossOnlyWandUpkeep = v)))
                    .option(floatSlider("farm_heal_hp", "Emergency Farm Heal HP", ChatFormatting.YELLOW,
                            "Triggers healing during mob farming only below this HP ratio.",
                            TAG_FARM, (float) defaults.farmHealHpThreshold, () -> (float) cfg.farmHealHpThreshold,
                            syncFloat(cfg, targetLive, (c, v) -> c.farmHealHpThreshold = v.doubleValue()),
                            0.20f, 0.90f, 0.05f))
                    .option(boolOpt("use_wand", "Wand of Atonement", ChatFormatting.WHITE, false,
                            "Maintains regeneration from Wand of Atonement / Restoration during bosses.",
                            null, TAG_COMBAT, defaults.useWand, () -> cfg.useWand,
                            syncBool(cfg, targetLive, (c, v) -> c.useWand = v)))
                    .option(boolOpt("use_florid", "Florid Zombie Sword", ChatFormatting.WHITE, false,
                            "Fires Florid burst heals (Vitality-based, no charge cap) when HP drops below threshold.",
                            null, TAG_COMBAT, defaults.useFlorid, () -> cfg.useFlorid,
                            syncBool(cfg, targetLive, (c, v) -> c.useFlorid = v)))
                    .option(boolOpt("use_end_stone", "End Stone Sword", ChatFormatting.WHITE, false,
                            "Triggers emergency damage reduction when critically low.",
                            null, TAG_COMBAT, defaults.useEndStone, () -> cfg.useEndStone,
                            syncBool(cfg, targetLive, (c, v) -> c.useEndStone = v)))
                    .option(boolOpt("use_wither_cloak", "Wither Cloak (Legacy)", ChatFormatting.GRAY, false,
                            "Off by default (Creeper Veil drains Vitality/mana; use Soul Whip + Laser Jump instead).",
                            null, TAG_COMBAT, defaults.useWitherCloak, () -> cfg.useWitherCloak,
                            syncBool(cfg, targetLive, (c, v) -> c.useWitherCloak = v)))
                    .build();

            OptionGroup advFarmHealGroup = OptionGroup.createBuilder()
                    .id(id("group_farm_heal_adv"))
                    .name(Component.literal("» Thresholds & Search Range").withStyle(ChatFormatting.GRAY))
                    .description(Component.literal("Adjust scan range, path lookahead, and per-item HP triggers.")
                            .withStyle(ChatFormatting.GRAY))
                    .collapsed(true)
                    .option(intSlider("max_target_range", "Search Range (Blocks)", ChatFormatting.WHITE,
                            "Maximum scan distance for Endermen and Minibosses.",
                            TAG_FARM, defaults.maxTargetRange, () -> cfg.maxTargetRange,
                            syncInt(cfg, targetLive, (c, v) -> c.maxTargetRange = v), 16, 64, 2))
                    .option(intSlider("path_lookahead", "Path Lookahead", ChatFormatting.WHITE,
                            "How many path nodes ahead the camera looks while walking.",
                            TAG_FARM, defaults.pathLookaheadBlocks, () -> cfg.pathLookaheadBlocks,
                            syncInt(cfg, targetLive, (c, v) -> c.pathLookaheadBlocks = v), 1, 5, 1))
                    .option(intSlider("farm_weapon_slot", "Spawn Weapon Slot (0=Auto)", ChatFormatting.WHITE,
                            "0 auto-selects Katana / weapon; 1–9 locks a hotbar slot.",
                            TAG_FARM, defaults.farmWeaponSlot, () -> cfg.farmWeaponSlot,
                            syncInt(cfg, targetLive, (c, v) -> c.farmWeaponSlot = v), 0, 9, 1))
                    .option(floatSlider("wand_hp", "Wand HP Trigger", ChatFormatting.WHITE,
                            "Boss HP ratio below which Wand heals activate.",
                            TAG_COMBAT, (float) defaults.wandHpThreshold, () -> (float) cfg.wandHpThreshold,
                            syncFloat(cfg, targetLive, (c, v) -> c.wandHpThreshold = v.doubleValue()),
                            0.50f, 1.00f, 0.01f))
                    .option(floatSlider("florid_hp", "Florid HP Trigger", ChatFormatting.WHITE,
                            "HP ratio below which Florid Zombie Sword fires.",
                            TAG_COMBAT, (float) defaults.floridHpThreshold, () -> (float) cfg.floridHpThreshold,
                            syncFloat(cfg, targetLive, (c, v) -> c.floridHpThreshold = v.doubleValue()),
                            0.20f, 0.80f, 0.01f))
                    .option(floatSlider("endstone_hp", "End Stone HP Trigger", ChatFormatting.WHITE,
                            "Critical HP ratio below which End Stone Sword fires.",
                            TAG_COMBAT, (float) defaults.endStoneHpThreshold, () -> (float) cfg.endStoneHpThreshold,
                            syncFloat(cfg, targetLive, (c, v) -> c.endStoneHpThreshold = v.doubleValue()),
                            0.10f, 0.50f, 0.01f))
                    .option(intSlider("cloak_deadline", "Cloak Timing (Ticks)", ChatFormatting.WHITE,
                            "Ticks before Glyph detonation to arm Wither Cloak.",
                            TAG_COMBAT, defaults.cloakDeadlineTicks, () -> cfg.cloakDeadlineTicks,
                            syncInt(cfg, targetLive, (c, v) -> c.cloakDeadlineTicks = v), 10, 40, 1))
                    .option(boolOpt("abort_no_heal", "Abort Critical HP (No Heal)", ChatFormatting.WHITE, false,
                            "Stops safely if HP falls critically low without healing items on your hotbar.",
                            null, TAG_SAFETY, defaults.abortIfNoHealAtLowHp, () -> cfg.abortIfNoHealAtLowHp,
                            syncBool(cfg, targetLive, (c, v) -> c.abortIfNoHealAtLowHp = v)))
                    .build();

            builder.category(ConfigCategory.createBuilder()
                    .id(id("category_spawning_healing"))
                    .name(Component.literal("♥ Spawning & Healing").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD))
                    .description(Component.literal("Mob hunting targets, smart Wand conservation, and healing thresholds."))
                    .group(spawnGroup)
                    .group(healGroup)
                    .group(advFarmHealGroup)
                    .build());

            // 4. Safety & HUD
            OptionGroup safetyGroup = OptionGroup.createBuilder()
                    .id(id("group_safety_guards"))
                    .name(Component.literal("✦ Failsafe & Anti-Watchdog").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
                    .description(Component.literal("Automatic protection against server checks, warps, and Void falls.")
                            .withStyle(ChatFormatting.GRAY))
                    .collapsed(false)
                    .option(enumOpt("failsafe_action", "Emergency Action", ChatFormatting.RED,
                            "What to do if a staff check or critical threat is detected.",
                            null, TAG_SAFETY, defaults.failsafeAction, () -> cfg.failsafeAction,
                            sync(cfg, targetLive, (c, v) -> c.failsafeAction = v),
                            ModConfig.FailsafeAction::label))
                    .option(boolOpt("stop_on_teleport", "Pause on Server Warp", ChatFormatting.WHITE, false,
                            "Stops automatically if the server teleports you unexpectedly.",
                            null, TAG_SAFETY, defaults.stopOnWorldTeleport, () -> cfg.stopOnWorldTeleport,
                            syncBool(cfg, targetLive, (c, v) -> c.stopOnWorldTeleport = v)))
                    .option(boolOpt("void_rescue", "End Void AOTE Rescue", ChatFormatting.WHITE, false,
                            "Looks up smoothly and warps if knocked off the island into the Void.",
                            null, TAG_SAFETY, defaults.voidRescueEnabled, () -> cfg.voidRescueEnabled,
                            syncBool(cfg, targetLive, (c, v) -> c.voidRescueEnabled = v)))
                    .option(boolOpt("watchdog_orbit", "Orbit Bot Detector", ChatFormatting.WHITE, false,
                            "Watches for invisible entities circling the player.",
                            null, TAG_SAFETY, defaults.watchdogOrbitDetect, () -> cfg.watchdogOrbitDetect,
                            syncBool(cfg, targetLive, (c, v) -> c.watchdogOrbitDetect = v)))
                    .option(boolOpt("spectator_gaze", "Spectator Watch Detector", ChatFormatting.WHITE, false,
                            "Alerts when an invisible spectator stares closely at you.",
                            null, TAG_SAFETY, defaults.spectatorGazeDetect, () -> cfg.spectatorGazeDetect,
                            syncBool(cfg, targetLive, (c, v) -> c.spectatorGazeDetect = v)))
                    .option(boolOpt("staff_tab_check", "Staff List Detector", ChatFormatting.WHITE, false,
                            "Triggers emergency action if staff tags appear in TabList.",
                            null, TAG_SAFETY, defaults.staffTabCheck, () -> cfg.staffTabCheck,
                            syncBool(cfg, targetLive, (c, v) -> c.staffTabCheck = v)))
                    .option(boolOpt("suspicious_glance", "Subtle Look Reaction", ChatFormatting.WHITE, false,
                            "Adds small natural glances on suspicious detections.",
                            null, TAG_SAFETY, defaults.suspiciousMicroGlance, () -> cfg.suspiciousMicroGlance,
                            syncBool(cfg, targetLive, (c, v) -> c.suspiciousMicroGlance = v)))
                    .build();

            OptionGroup visualsBasicGroup = OptionGroup.createBuilder()
                    .id(id("group_visuals_basic"))
                    .name(Component.literal("✦ HUD & 3D ESP").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
                    .description(Component.literal("Resize/move the compact overlay HUD and toggle 3D ESP markers.")
                            .withStyle(ChatFormatting.GRAY))
                    .collapsed(false)
                    .option(editHudButton("edit_hud_visuals", client))
                    .option(boolOpt("render_hud", "Show Status HUD", ChatFormatting.AQUA, false,
                            "Shows compact Boss HP, Hitshield, Glyph, Radiation, and Gear overlay.",
                            "Auto-scales cleanly with Minecraft GUI Scale; drag via Edit HUD above.",
                            TAG_CORE, defaults.renderObserverHud, () -> cfg.renderObserverHud,
                            syncBool(cfg, targetLive, (c, v) -> c.renderObserverHud = v)))
                    .option(boolOpt("auto_show_hud", "Auto-Show HUD When Running", ChatFormatting.WHITE, false,
                            "Displays the status HUD automatically while Auto Voidgloom is active.",
                            null, TAG_CORE, defaults.autoShowHudWhenActive, () -> cfg.autoShowHudWhenActive,
                            syncBool(cfg, targetLive, (c, v) -> c.autoShowHudWhenActive = v)))
                    .option(boolOpt("esp_enabled", "Enable 3D ESP Overlays", ChatFormatting.LIGHT_PURPLE, false,
                            "Shows path lines, target box, Yang Glyphs, and laser warnings in-world.",
                            null, TAG_COMBAT, defaults.espEnabled, () -> cfg.espEnabled,
                            syncBool(cfg, targetLive, (c, v) -> c.espEnabled = v)))
                    .build();

            OptionGroup visualsAdvGroup = OptionGroup.createBuilder()
                    .id(id("group_visuals_layers"))
                    .name(Component.literal("» ESP Details & Manual HUD Coordinates").withStyle(ChatFormatting.GRAY))
                    .description(Component.literal("Fine-grained ESP toggles and exact HUD X/Y/Scale values.")
                            .withStyle(ChatFormatting.GRAY))
                    .collapsed(true)
                    .option(boolOpt("render_breadcrumbs", "Path Route Lines", ChatFormatting.WHITE, false,
                            "Draw cyan Baritone path line toward current target.",
                            null, TAG_COMBAT, defaults.renderBreadcrumbs, () -> cfg.renderBreadcrumbs,
                            syncBool(cfg, targetLive, (c, v) -> c.renderBreadcrumbs = v)))
                    .option(boolOpt("render_destination", "Destination Block Box", ChatFormatting.WHITE, false,
                            "Highlight the destination block on the active route.",
                            null, TAG_COMBAT, defaults.renderDestinationBox, () -> cfg.renderDestinationBox,
                            syncBool(cfg, targetLive, (c, v) -> c.renderDestinationBox = v)))
                    .option(boolOpt("render_target_box", "Target Hitbox & Arrow", ChatFormatting.WHITE, false,
                            "Outline active mob with a floating 3D marker.",
                            null, TAG_COMBAT, defaults.renderTargetHitbox, () -> cfg.renderTargetHitbox,
                            syncBool(cfg, targetLive, (c, v) -> c.renderTargetHitbox = v)))
                    .option(boolOpt("render_glyph_esp", "Yang Glyph Highlight", ChatFormatting.WHITE, false,
                            "Draw beacon box and pillar at landed Yang Glyphs.",
                            null, TAG_COMBAT, defaults.renderGlyphEsp, () -> cfg.renderGlyphEsp,
                            syncBool(cfg, targetLive, (c, v) -> c.renderGlyphEsp = v)))
                    .option(boolOpt("render_laser_esp", "Laser Beam Lines", ChatFormatting.WHITE, false,
                            "Show 4-way laser indicator during Radiation phase.",
                            null, TAG_COMBAT, defaults.renderLaserEsp, () -> cfg.renderLaserEsp,
                            syncBool(cfg, targetLive, (c, v) -> c.renderLaserEsp = v)))
                    .option(intSlider("hud_x", "HUD X Position", ChatFormatting.WHITE,
                            "Horizontal HUD offset in scaled GUI pixels.",
                            TAG_CORE, defaults.hudX, () -> cfg.hudX,
                            syncInt(cfg, targetLive, (c, v) -> c.hudX = v), 0, 1000, 4))
                    .option(intSlider("hud_y", "HUD Y Position", ChatFormatting.WHITE,
                            "Vertical HUD offset in scaled GUI pixels.",
                            TAG_CORE, defaults.hudY, () -> cfg.hudY,
                            syncInt(cfg, targetLive, (c, v) -> c.hudY = v), 0, 600, 4))
                    .option(floatSlider("hud_scale", "HUD Size Scale", ChatFormatting.WHITE,
                            "Custom HUD scale factor (default 0.65x; auto-adapts to GUI Scale).",
                            TAG_CORE, (float) defaults.hudScale, () -> (float) cfg.hudScale,
                            syncFloat(cfg, targetLive, (c, v) -> c.hudScale = v.doubleValue()),
                            0.35f, 1.50f, 0.05f))
                    .build();

            builder.category(ConfigCategory.createBuilder()
                    .id(id("category_safety_visuals"))
                    .name(Component.literal("✦ Safety & HUD").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
                    .description(Component.literal("Interactive HUD layout editor, 3D ESP layers, and failsafe rules."))
                    .group(safetyGroup)
                    .group(visualsBasicGroup)
                    .group(visualsAdvGroup)
                    .build());

            return builder;
        });
    }

    private static ButtonOption editHudButton(String optionId, Minecraft client) {
        return ButtonOption.createBuilder()
                .id(id(optionId))
                .name(Component.literal("Edit HUD Position & Size").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
                .description(Component.literal("Open interactive HUD editor: drag to move, scroll or -/+ to resize.").withStyle(ChatFormatting.GRAY))
                .tags(TAG_CORE)
                .prompt(Component.literal("Edit HUD"))
                .action(screen -> {
                    Minecraft mc = client != null ? client : Minecraft.getInstance();
                    if (mc != null && mc.gui != null) {
                        Screen parent = screen != null ? screen : mc.gui.screen();
                        mc.gui.setScreen(new HudEditScreen(parent));
                    }
                })
                .build();
    }

    private static Component buildGearSummaryLine(Minecraft client, ModConfig cfg) {
        if (client == null || client.player == null) {
            return Component.literal("Auto-detects: ").withStyle(ChatFormatting.DARK_AQUA)
                    .append(Component.literal("Katana, Terminator + Explosive Arrows, Summons, Fire Veil, Overflux, FD 4/4")
                            .withStyle(ChatFormatting.GRAY));
        }
        try {
            BossGearInspector.ReadinessReport report = BossGearInspector.inspect(client.player, cfg);
            List<String> detected = new ArrayList<>();
            if (report.hasKatana()) detected.add("Katana");
            else if (report.hasFallbackWeapon()) detected.add("Melee");
            if (report.hasTerminator()) detected.add("Terminator");
            if (report.hasExplosiveArrows()) detected.add("Explosive Arrows");
            if (report.hasSummons()) detected.add("Summons");
            if (report.hasFireVeil()) detected.add("Fire Veil");
            if (report.hasSoulWhip()) detected.add("Soul Whip");
            if (report.hasPowerOrb()) detected.add("Orb/Flare");
            if (report.hasWitherCloak()) detected.add("Cloak");
            if (report.hasAbiphone()) detected.add("Abiphone");
            else if (report.hasBatphone()) detected.add("Batphone");
            if (report.wearingFinalDestination() || SkyblockItemResolver.isWearingFullFinalDestination(client.player)) {
                detected.add("FD 4/4");
            }
            MutableComponent line = Component.literal("Ready Gear: ").withStyle(ChatFormatting.DARK_AQUA)
                    .append(Component.literal(detected.isEmpty() ? "None" : String.join(", ", detected))
                            .withStyle(detected.isEmpty() ? ChatFormatting.YELLOW : ChatFormatting.GREEN));
            String warn = report.summary(cfg.slayerTier);
            if (warn != null && !warn.isBlank()) {
                line.append(Component.literal("  |  " + warn).withStyle(ChatFormatting.YELLOW));
            }
            return line;
        } catch (Throwable ignored) {
            return Component.literal("Auto-detects: ").withStyle(ChatFormatting.DARK_AQUA)
                    .append(Component.literal("Katana, Terminator, Summons, Fire Veil, Overflux, FD 4/4")
                            .withStyle(ChatFormatting.GRAY));
        }
    }

    @FunctionalInterface
    private interface FieldSetter<V> {
        void apply(ModConfig target, V value);
    }

    private static <V> Consumer<V> sync(ModConfig cfg, ModConfig live, FieldSetter<V> setter) {
        return value -> {
            setter.apply(cfg, value);
            cfg.normalize();
            if (live != null && live != cfg) {
                setter.apply(live, value);
                live.normalize();
            }
        };
    }

    private static Consumer<Boolean> syncBool(ModConfig cfg, ModConfig live, FieldSetter<Boolean> setter) {
        return sync(cfg, live, setter);
    }

    private static Consumer<Integer> syncInt(ModConfig cfg, ModConfig live, FieldSetter<Integer> setter) {
        return sync(cfg, live, setter);
    }

    private static Consumer<Float> syncFloat(ModConfig cfg, ModConfig live, FieldSetter<Float> setter) {
        return sync(cfg, live, setter);
    }

    private static <E extends Enum<E>> Option<E> enumOpt(String key, String title, ChatFormatting titleColor,
                                                         String desc, String tip, Component tag,
                                                         E def, Supplier<E> getter, Consumer<E> setter,
                                                         Function<E, String> labeler) {
        return enumOptStyled(key, title, titleColor, desc, tip, tag, def, getter, setter,
                v -> Component.literal(labeler.apply(v)).withStyle(ChatFormatting.AQUA));
    }

    private static <E extends Enum<E>> Option<E> enumOptStyled(String key, String title, ChatFormatting titleColor,
                                                               String desc, String tip, Component tag,
                                                               E def, Supplier<E> getter, Consumer<E> setter,
                                                               Function<E, Component> formatter) {
        return Option.<E>createBuilder()
                .id(id(key))
                .name(Component.literal(title).withStyle(titleColor))
                .description(descriptions(desc, tip))
                .tags(tag)
                .binding(def, getter, setter)
                .controller(EnumController.<E>createBuilder()
                        .dropdown(true)
                        .formatter(formatter)
                        .build())
                .build();
    }

    private static Option<Boolean> boolOpt(String key, String title, ChatFormatting titleColor, boolean boldTitle,
                                           String desc, String tip, Component tag,
                                           boolean def, Supplier<Boolean> getter, Consumer<Boolean> setter) {
        var styledName = boldTitle
                ? Component.literal(title).withStyle(titleColor, ChatFormatting.BOLD)
                : Component.literal(title).withStyle(titleColor);
        return Option.<Boolean>createBuilder()
                .id(id(key))
                .name(styledName)
                .description(descriptions(desc, tip))
                .tags(tag)
                .binding(def, getter, setter)
                .controller(BooleanController.createBuilder()
                        .booleanStyle(BooleanController.BooleanStyle.ON_OFF)
                        .coloured(true)
                        .build())
                .build();
    }

    private static Option<Integer> intSlider(String key, String title, ChatFormatting titleColor, String desc,
                                             Component tag, int def, Supplier<Integer> getter, Consumer<Integer> setter,
                                             int min, int max, int step) {
        return Option.<Integer>createBuilder()
                .id(id(key))
                .name(Component.literal(title).withStyle(titleColor))
                .description(Component.literal(desc).withStyle(ChatFormatting.GRAY))
                .tags(tag)
                .binding(def, getter, setter)
                .controller(IntegerController.createBuilder()
                        .range(min, max)
                        .slider(step)
                        .build())
                .build();
    }

    private static Option<Float> floatSlider(String key, String title, ChatFormatting titleColor, String desc,
                                             Component tag, float def, Supplier<Float> getter, Consumer<Float> setter,
                                             float min, float max, float step) {
        return Option.<Float>createBuilder()
                .id(id(key))
                .name(Component.literal(title).withStyle(titleColor))
                .description(Component.literal(desc).withStyle(ChatFormatting.GRAY))
                .tags(tag)
                .binding(def, getter, setter)
                .controller(FloatController.createBuilder()
                        .range(min, max)
                        .slider(step)
                        .build())
                .build();
    }

    private static Component[] descriptions(String desc, String tip) {
        if (tip == null || tip.isBlank()) {
            return new Component[] { Component.literal(desc).withStyle(ChatFormatting.GRAY) };
        }
        return new Component[] {
                Component.literal(desc).withStyle(ChatFormatting.GRAY),
                Component.literal(tip).withStyle(ChatFormatting.DARK_AQUA)
        };
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("autovoidgloom", path);
    }
}
