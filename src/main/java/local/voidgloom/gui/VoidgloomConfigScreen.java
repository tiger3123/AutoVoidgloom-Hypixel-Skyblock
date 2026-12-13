package local.voidgloom.gui;

import local.voidgloom.config.ModConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

public final class VoidgloomConfigScreen extends Screen {
    private static final Logger LOGGER = LoggerFactory.getLogger("autovoidgloom/gui");

    private static final int PURPLE = 0xFFBF91FF;
    private static final int CYAN = 0xFF00F5D4;
    private static final int GREEN = 0xFF68DEAD;
    private static final int RED = 0xFFFF536F;
    private static final int GOLD = 0xFFFFD166;
    private static final int TEXT = 0xFFF1F4FA;
    private static final int MUTED = 0xFFB0B8CC;
    private static final int PANEL_BG = 0xF50B0E17;
    private static final int HEADER_BG = 0xFF131826;
    private static final int FOOTER_BG = 0xFF101421;
    private static final int BORDER_SUBTLE = 0xFF283044;
    private static final int BORDER_HOVER = 0xFF7C9BFF;

    private enum Tab {
        GENERAL("General"),
        COMBAT("Combat"),
        SAFETY("Safety"),
        VISUALS("Visuals");

        private final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    public enum TabLayoutMode { SINGLE_ROW, TWO_ROW, COMPACT }

    public record TabLayout(TabLayoutMode mode, int contentTopOffset, int rowsPerPage) { }

    public static TabLayout computeTabLayout(int panelWidth, int panelHeight, int[] labelWidths) {
        int count = Math.max(1, labelWidths.length);
        int maxLabel = 0;
        for (int w : labelWidths) {
            if (w > maxLabel) maxLabel = w;
        }
        int singleCell = (panelWidth - 24) / count;
        if (panelHeight >= 180 && (singleCell - 4) >= (maxLabel + 14)) {
            return new TabLayout(TabLayoutMode.SINGLE_ROW, 70, Math.max(1, (panelHeight - 120) / 26));
        }
        int topRowCount = (count + 1) / 2;
        int twoRowCell = (panelWidth - 24) / Math.max(1, topRowCount);
        if (panelHeight >= 210 && (twoRowCell - 4) >= (maxLabel + 14)) {
            return new TabLayout(TabLayoutMode.TWO_ROW, 96, Math.max(1, (panelHeight - 146) / 26));
        }
        return new TabLayout(TabLayoutMode.COMPACT, 70, Math.max(1, (panelHeight - 120) / 26));
    }

    private record Bounds(int x, int y, int width) { }

    private final Screen parent;
    private final ModConfig config = ModConfig.getInstance();

    private final List<Function<Bounds, AbstractWidget>> entries = new ArrayList<>();

    private Tab tab = Tab.GENERAL;
    private int page;
    private int totalPages = 1;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;

    private String status = "";
    private boolean savedOnClose;
    private boolean rebuilding;

    public VoidgloomConfigScreen(Screen parent) {
        super(Component.literal("autoVoidgloom"));
        while (parent instanceof VoidgloomConfigScreen configParent) {
            parent = configParent.parent;
        }
        if (parent == this) parent = null;
        this.parent = parent;
        config.normalize();
    }

    @Override
    protected void rebuildWidgets() {
        if (rebuilding) return;
        rebuilding = true;
        try {
            super.rebuildWidgets();
        } finally {
            rebuilding = false;
        }
    }

    public boolean isCapturing() { return false; }

    @Override
    protected void init() {
        clearWidgets();
        entries.clear();

        panelWidth = Math.min(620, width - 16);
        panelHeight = Math.min(430, height - 16);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;

        if (panelWidth >= 420) {
            boolean engineActive = local.voidgloom.engine.ZealotFarmController.isActive();
            NeonButton masterBtn = new NeonButton(
                    left + panelWidth - 166,
                    top + 7,
                    96,
                    20,
                    Component.literal(engineActive ? "◆ ACTIVE" : "◇ STANDBY")
                            .withStyle(engineActive ? ChatFormatting.AQUA : ChatFormatting.GRAY, ChatFormatting.BOLD),
                    false,
                    pressed -> toggleEngineFromUi());
            masterBtn.setTooltip(Tooltip.create(Component.literal("Toggle AutoVoidgloom Engine (K)")));
            addRenderableWidget(masterBtn);

            NeonButton hudBtn = new NeonButton(
                    left + panelWidth - 66,
                    top + 7,
                    54,
                    20,
                    Component.literal("HUD").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD),
                    false,
                    pressed -> {
                        if (minecraft != null && minecraft.gui != null) {
                            minecraft.gui.setScreen(new HudEditScreen(this));
                        }
                    });
            hudBtn.setTooltip(Tooltip.create(Component.literal("Reposition & Resize Observer HUD")));
            addRenderableWidget(hudBtn);
        }

        Tab[] tabs = Tab.values();
        int[] labelWidths = new int[tabs.length];
        for (int i = 0; i < tabs.length; i++) {
            labelWidths[i] = font.width(tabs[i].label);
        }
        TabLayout tabLayout = computeTabLayout(panelWidth, panelHeight, labelWidths);

        switch (tabLayout.mode()) {
            case SINGLE_ROW -> {
                int tabWidth = (panelWidth - 24) / tabs.length;
                for (Tab item : tabs) {
                    NeonButton button = new NeonButton(
                            left + 12 + item.ordinal() * tabWidth,
                            top + 38,
                            tabWidth - 4,
                            Component.literal(item.label).withStyle(tab == item ? ChatFormatting.AQUA : ChatFormatting.WHITE,
                                    tab == item ? ChatFormatting.BOLD : ChatFormatting.RESET),
                            true,
                            pressed -> {
                                tab = item;
                                page = 0;
                                status = "";
                                rebuildWidgets();
                            });
                    button.active = tab != item;
                    addRenderableWidget(button);
                }
            }
            case TWO_ROW -> {
                int topCount = (tabs.length + 1) / 2;
                int bottomCount = tabs.length - topCount;
                int topWidth = (panelWidth - 24) / Math.max(1, topCount);
                int bottomWidth = (panelWidth - 24) / Math.max(1, bottomCount);
                for (Tab item : tabs) {
                    int idx = item.ordinal();
                    boolean topRow = idx < topCount;
                    int col = topRow ? idx : idx - topCount;
                    int cellWidth = topRow ? topWidth : bottomWidth;
                    int y = topRow ? top + 38 : top + 64;
                    NeonButton button = new NeonButton(
                            left + 12 + col * cellWidth,
                            y,
                            cellWidth - 4,
                            Component.literal(item.label).withStyle(tab == item ? ChatFormatting.AQUA : ChatFormatting.WHITE,
                                    tab == item ? ChatFormatting.BOLD : ChatFormatting.RESET),
                            true,
                            pressed -> {
                                tab = item;
                                page = 0;
                                status = "";
                                rebuildWidgets();
                            });
                    button.active = tab != item;
                    addRenderableWidget(button);
                }
            }
            case COMPACT -> addRenderableWidget(new NeonButton(
                    left + 12,
                    top + 38,
                    panelWidth - 24,
                    Component.literal("Tab: ").withStyle(ChatFormatting.GRAY)
                            .append(Component.literal(tab.label).withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD))
                            .append(Component.literal(" [Next]").withStyle(ChatFormatting.DARK_AQUA)),
                    true,
                    pressed -> {
                        tab = tabs[(tab.ordinal() + 1) % tabs.length];
                        page = 0;
                        status = "";
                        rebuildWidgets();
                    }));
        }

        switch (tab) {
            case GENERAL -> {
                toggle(
                        "Macro enabled",
                        () -> local.voidgloom.engine.ZealotFarmController.isActive(),
                        value -> applyMacroToggle(value));

                cycle("UI Style", () -> config.uiBackend, v -> config.uiBackend = v,
                        ModConfig.UiBackend::next, ModConfig.UiBackend::label);

                cycle("Missing gear", () -> config.missingItemPolicy, v -> config.missingItemPolicy = v,
                        ModConfig.MissingItemPolicy::next, ModConfig.MissingItemPolicy::label);

                toggle(
                        "Auto-quest (Abiphone)",
                        () -> config.autoQuest,
                        value -> config.autoQuest = value);

                cycle("Auto-Slayer", () -> config.autoSlayerMode, v -> config.autoSlayerMode = v,
                        ModConfig.AutoSlayerMode::next, ModConfig.AutoSlayerMode::label);

                slider(
                        "Slayer tier",
                        () -> config.slayerTier,
                        value -> config.slayerTier = (int) Math.round(value),
                        1,
                        4,
                        1,
                        value -> "Tier " + (int) Math.round(value));

                cycle("Quest method", () -> config.questMethod, v -> config.questMethod = v,
                        ModConfig.QuestMethod::next, ModConfig.QuestMethod::label);

                toggle(
                        "Auto kill spawn mobs",
                        () -> config.farmZealots,
                        value -> config.farmZealots = value);

                cycle("Spawn zone", () -> config.spawnAreaMode, v -> config.spawnAreaMode = v,
                        ModConfig.SpawnAreaMode::next, ModConfig.SpawnAreaMode::label);

                toggle(
                        "Target minibosses",
                        () -> config.targetMinibosses,
                        value -> config.targetMinibosses = value);

                toggle(
                        "Patrol when empty",
                        () -> config.patrolWhenEmpty,
                        value -> config.patrolWhenEmpty = value);

                slider(
                        "Max target range",
                        () -> config.maxTargetRange,
                        value -> config.maxTargetRange = (int) Math.round(value),
                        16,
                        64,
                        2,
                        value -> (int) Math.round(value) + "m");

                slider(
                        "Path lookahead",
                        () -> config.pathLookaheadBlocks,
                        value -> config.pathLookaheadBlocks = (int) Math.round(value),
                        1,
                        5,
                        1,
                        value -> (int) Math.round(value) + " blocks");

                slider(
                        "Farm weapon slot",
                        () -> config.farmWeaponSlot,
                        value -> config.farmWeaponSlot = (int) value,
                        0,
                        9,
                        1,
                        VoidgloomConfigScreen::slotLabel);

                slider(
                        "Boss weapon slot",
                        () -> config.bossWeaponSlot,
                        value -> config.bossWeaponSlot = (int) value,
                        0,
                        9,
                        1,
                        VoidgloomConfigScreen::slotLabel);

                slider(
                        "Aim speed",
                        () -> config.aimSpeedMultiplier,
                        value -> config.aimSpeedMultiplier = value,
                        0.25,
                        3.0,
                        0.05,
                        value -> String.format(Locale.ROOT, "%.2fx", value));

                slider(
                        "Slayer cmd cooldown",
                        () -> config.slayerCommandCooldownTicks,
                        value -> config.slayerCommandCooldownTicks = (int) Math.round(value),
                        100,
                        1200,
                        20,
                        value -> String.format(Locale.ROOT, "%.1fs", value / 20.0));
            }

            case COMBAT -> {
                cycle("Radiation dodge", () -> config.radiationDodgeMode, v -> config.radiationDodgeMode = v,
                        ModConfig.RadiationDodgeMode::next, ModConfig.RadiationDodgeMode::label);

                toggle(
                        "Soul Whip in laser",
                        () -> config.useSoulWhipInLaser,
                        value -> config.useSoulWhipInLaser = value);

                slider(
                        "Laser jump offset",
                        () -> config.laserOffsetTicks,
                        value -> config.laserOffsetTicks = value,
                        -4.0,
                        6.0,
                        0.5,
                        value -> String.format(Locale.ROOT, "%+.1ft", value));

                cycle("Hitshield", () -> config.hitshieldStrategy, v -> config.hitshieldStrategy = v,
                        ModConfig.HitshieldStrategy::next, ModConfig.HitshieldStrategy::label);

                toggle(
                        "Shift-melee backpedal",
                        () -> config.meleeBackpedal,
                        value -> config.meleeBackpedal = value);

                slider(
                        "Overflux radius",
                        () -> config.overfluxTetherRadius,
                        value -> config.overfluxTetherRadius = value,
                        6.0,
                        18.0,
                        0.5,
                        value -> String.format(Locale.ROOT, "%.1fm", value));

                toggle(
                        "Fire Veil Wand DPS",
                        () -> config.useFireVeil,
                        value -> config.useFireVeil = value);

                slider(
                        "Term distance",
                        () -> config.terminatorSafeDistance,
                        value -> config.terminatorSafeDistance = value,
                        2.2,
                        9.5,
                        0.2,
                        value -> String.format(Locale.ROOT, "%.1fm", value));

                toggle(
                        "Term aim feet",
                        () -> config.terminatorAimFeet,
                        value -> config.terminatorAimFeet = value);

                toggle(
                        "Despawn summons",
                        () -> config.despawnSummonsAfterShield,
                        value -> config.despawnSummonsAfterShield = value);

                cycle("FD auto-shift", () -> config.finalDestinationShift, v -> config.finalDestinationShift = v,
                        ModConfig.FinalDestinationShiftMode::next, ModConfig.FinalDestinationShiftMode::label);

                cycle("Armor profile", () -> config.armorCombatMode, v -> config.armorCombatMode = v,
                        ModConfig.ArmorCombatMode::next, ModConfig.ArmorCombatMode::label);

                toggle(
                        "Ragnarock (Laser)",
                        () -> config.useRagnarock,
                        value -> config.useRagnarock = value);

                toggle(
                        "Bad Health Sword",
                        () -> config.useSwordOfBadHealth,
                        value -> config.useSwordOfBadHealth = value);

                toggle(
                        "Weird Tuba",
                        () -> config.useWeirdTuba,
                        value -> config.useWeirdTuba = value);

                toggle(
                        "Use Soulcry",
                        () -> config.useSoulcry,
                        value -> config.useSoulcry = value);

                toggle(
                        "Soulcry on miniboss",
                        () -> config.soulcryOnMiniboss,
                        value -> config.soulcryOnMiniboss = value);

                toggle(
                        "Use summons",
                        () -> config.useSummons,
                        value -> config.useSummons = value);

                toggle(
                        "Use AOTE/AOTV",
                        () -> config.useAote,
                        value -> config.useAote = value);

                slider(
                        "AOTV warp dist",
                        () -> config.aotvWarpDistance,
                        value -> config.aotvWarpDistance = value,
                        5.0,
                        18.0,
                        0.5,
                        value -> String.format(Locale.ROOT, "%.1fm", value));

                toggle(
                        "Boss-only Wand",
                        () -> config.bossOnlyWandUpkeep,
                        value -> config.bossOnlyWandUpkeep = value);

                slider(
                        "Farm heal HP",
                        () -> config.farmHealHpThreshold,
                        value -> config.farmHealHpThreshold = value,
                        0.20,
                        0.90,
                        0.05,
                        VoidgloomConfigScreen::percent);

                toggle(
                        "Power Orb (Boss Only)",
                        () -> config.usePowerOrb,
                        value -> config.usePowerOrb = value);

                toggle(
                        "Magic Find <5% swap",
                        () -> config.useMagicFindSwap,
                        value -> config.useMagicFindSwap = value);

                toggle(
                        "Orbit in combat",
                        () -> config.orbitInCombat,
                        value -> config.orbitInCombat = value);

                slider(
                        "Boss distance",
                        () -> config.bossCombatDistance,
                        value -> config.bossCombatDistance = value,
                        2.2,
                        3.5,
                        0.1,
                        value -> String.format(Locale.ROOT, "%.1fm", value));

                slider(
                        "Gaze focus",
                        () -> config.gazeFocusTicks,
                        value -> config.gazeFocusTicks = (int) value,
                        10,
                        20,
                        1,
                        value -> (int) value + " ticks");

                toggle(
                        "Use Wand",
                        () -> config.useWand,
                        value -> config.useWand = value);

                slider(
                        "Wand HP threshold",
                        () -> config.wandHpThreshold,
                        value -> config.wandHpThreshold = value,
                        0.50,
                        1.00,
                        0.01,
                        VoidgloomConfigScreen::percent);

                toggle(
                        "Use Florid Sword",
                        () -> config.useFlorid,
                        value -> config.useFlorid = value);

                slider(
                        "Florid HP threshold",
                        () -> config.floridHpThreshold,
                        value -> config.floridHpThreshold = value,
                        0.20,
                        0.80,
                        0.01,
                        VoidgloomConfigScreen::percent);

                toggle(
                        "Use End Stone Sword",
                        () -> config.useEndStone,
                        value -> config.useEndStone = value);

                slider(
                        "End Stone HP threshold",
                        () -> config.endStoneHpThreshold,
                        value -> config.endStoneHpThreshold = value,
                        0.10,
                        0.50,
                        0.01,
                        VoidgloomConfigScreen::percent);

                toggle(
                        "Use Wither Cloak",
                        () -> config.useWitherCloak,
                        value -> config.useWitherCloak = value);

                slider(
                        "Cloak deadline",
                        () -> config.cloakDeadlineTicks,
                        value -> config.cloakDeadlineTicks = (int) value,
                        10,
                        40,
                        1,
                        value -> (int) value + " ticks");

                toggle(
                        "Auto loot drops",
                        () -> config.autoLoot,
                        value -> config.autoLoot = value);

                slider(
                        "Loot radius",
                        () -> config.lootRadius,
                        value -> config.lootRadius = (int) Math.round(value),
                        4,
                        12,
                        1,
                        value -> (int) Math.round(value) + "m");
            }

            case SAFETY -> {
                cycle("Failsafe action", () -> config.failsafeAction, v -> config.failsafeAction = v,
                        ModConfig.FailsafeAction::next, ModConfig.FailsafeAction::label);

                toggle(
                        "Abort low HP (no heal)",
                        () -> config.abortIfNoHealAtLowHp,
                        value -> config.abortIfNoHealAtLowHp = value);

                toggle(
                        "Stop on warp/teleport",
                        () -> config.stopOnWorldTeleport,
                        value -> config.stopOnWorldTeleport = value);

                toggle(
                        "End void AOTE rescue",
                        () -> config.voidRescueEnabled,
                        value -> config.voidRescueEnabled = value);

                toggle(
                        "Watchdog orbit detect",
                        () -> config.watchdogOrbitDetect,
                        value -> config.watchdogOrbitDetect = value);

                toggle(
                        "Spectator gaze detect",
                        () -> config.spectatorGazeDetect,
                        value -> config.spectatorGazeDetect = value);

                toggle(
                        "Staff TabList check",
                        () -> config.staffTabCheck,
                        value -> config.staffTabCheck = value);

                toggle(
                        "Suspicious micro-glance",
                        () -> config.suspiciousMicroGlance,
                        value -> config.suspiciousMicroGlance = value);
            }

            case VISUALS -> {
                entries.add(bounds -> new NeonButton(
                        bounds.x(),
                        bounds.y(),
                        bounds.width(),
                        Component.literal("Edit HUD Layout...").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
                        false,
                        pressed -> {
                            if (minecraft != null && minecraft.gui != null) {
                                minecraft.gui.setScreen(new HudEditScreen(this));
                            }
                        }));

                toggle(
                        "Status HUD",
                        () -> config.renderObserverHud,
                        value -> config.renderObserverHud = value);

                toggle(
                        "Auto-show HUD active",
                        () -> config.autoShowHudWhenActive,
                        value -> config.autoShowHudWhenActive = value);

                slider(
                        "HUD Scale",
                        () -> config.hudScale,
                        value -> config.hudScale = value,
                        0.35,
                        1.50,
                        0.05,
                        value -> String.format(Locale.ROOT, "%.2fx", value));

                slider(
                        "HUD X",
                        () -> config.hudX,
                        value -> config.hudX = (int) Math.round(value),
                        0,
                        1000,
                        4,
                        value -> (int) Math.round(value) + " px");

                slider(
                        "HUD Y",
                        () -> config.hudY,
                        value -> config.hudY = (int) Math.round(value),
                        0,
                        600,
                        4,
                        value -> (int) Math.round(value) + " px");

                toggle(
                        "3D ESP Overlays",
                        () -> config.espEnabled,
                        value -> config.espEnabled = value);

                toggle(
                        "Path route lines",
                        () -> config.renderBreadcrumbs,
                        value -> config.renderBreadcrumbs = value);

                toggle(
                        "Destination block box",
                        () -> config.renderDestinationBox,
                        value -> config.renderDestinationBox = value);

                toggle(
                        "3D target box",
                        () -> config.renderTargetHitbox,
                        value -> config.renderTargetHitbox = value);

                toggle(
                        "Yang Glyph ESP",
                        () -> config.renderGlyphEsp,
                        value -> config.renderGlyphEsp = value);

                toggle(
                        "4-Way Laser ESP",
                        () -> config.renderLaserEsp,
                        value -> config.renderLaserEsp = value);
            }
        }

        int columns = panelWidth >= 500 ? 2 : 1;
        int rows = tabLayout.rowsPerPage();
        int pageSize = rows * columns;
        int pages = Math.max(1, (entries.size() + pageSize - 1) / pageSize);
        totalPages = pages;

        page = Math.clamp(page, 0, pages - 1);

        int columnWidth = (panelWidth - 24 - (columns - 1) * 8) / columns;
        int start = page * pageSize;
        int contentTop = top + tabLayout.contentTopOffset();
        AbstractWidget firstOption = null;

        for (int index = start; index < Math.min(entries.size(), start + pageSize); index++) {
            int cell = index - start;

            Bounds bounds = new Bounds(
                    left + 12 + (cell % columns) * (columnWidth + 8),
                    contentTop + (cell / columns) * 26,
                    columnWidth);

            AbstractWidget widget = addRenderableWidget(entries.get(index).apply(bounds));
            if (firstOption == null) {
                firstOption = widget;
            }
        }

        int footerY = top + panelHeight - 31;
        NeonButton previous = new NeonButton(
                left + 12,
                footerY,
                26,
                "<",
                pressed -> {
                    page--;
                    status = "";
                    rebuildWidgets();
                });

        previous.active = page > 0;
        addRenderableWidget(previous);

        NeonButton next = new NeonButton(
                left + 102,
                footerY,
                26,
                ">",
                pressed -> {
                    page++;
                    status = "";
                    rebuildWidgets();
                });

        next.active = page + 1 < pages;
        addRenderableWidget(next);

        if (panelWidth >= 340) {
            NeonButton resetBtn = new NeonButton(
                    left + panelWidth - 172,
                    footerY,
                    82,
                    Component.literal("Reset Tab").withStyle(ChatFormatting.YELLOW),
                    false,
                    pressed -> {
                        resetActiveTabDefaults();
                        changed();
                        status = "Reset " + tab.label + " tab to defaults";
                        rebuildWidgets();
                    });
            resetBtn.setTooltip(Tooltip.create(Component.literal("Reset all options in the " + tab.label + " tab")));
            addRenderableWidget(resetBtn);
        }

        NeonButton doneBtn = new NeonButton(
                left + panelWidth - 86,
                footerY,
                74,
                Component.literal("Done").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
                false,
                pressed -> onClose());
        addRenderableWidget(doneBtn);

        if (getFocused() == null) {
            setInitialFocus(firstOption != null ? firstOption : doneBtn);
        }

        if (status.isEmpty()) {
            status = "Tab: " + tab.label + "  |  Scroll wheel or </> to switch pages  |  Saves on close";
        }
    }

    private void applyMacroToggle(boolean value) {
        config.macroEnabled = value;
        if (this.minecraft != null) {
            if (!value && local.voidgloom.engine.ZealotFarmController.isActive()) {
                local.voidgloom.engine.ZealotFarmController.stop(this.minecraft);
            } else if (value && !local.voidgloom.engine.ZealotFarmController.isActive()) {
                try {
                    local.voidgloom.engine.ZealotFarmController.start(this.minecraft, local.voidgloom.engine.KeyInputHandler.optionsPath());
                } catch (Exception ignored) { }
            }
            boolean next = local.voidgloom.engine.ZealotFarmController.isActive();
            ModNotificationHud.notifyActivation(
                    next,
                    false,
                    "Tier " + config.slayerTier + "  •  " + (next ? "Engaged" : "Disarmed"));
        }
        changed();
    }

    private void toggleEngineFromUi() {
        boolean nextTarget = !local.voidgloom.engine.ZealotFarmController.isActive();
        applyMacroToggle(nextTarget);
        rebuildWidgets();
    }

    private void resetActiveTabDefaults() {
        ModConfig d = new ModConfig();
        switch (tab) {
            case GENERAL -> {
                config.uiBackend = d.uiBackend;
                config.missingItemPolicy = d.missingItemPolicy;
                config.autoQuest = d.autoQuest;
                config.autoSlayerMode = d.autoSlayerMode;
                config.slayerTier = d.slayerTier;
                config.questMethod = d.questMethod;
                config.farmZealots = d.farmZealots;
                config.spawnAreaMode = d.spawnAreaMode;
                config.targetMinibosses = d.targetMinibosses;
                config.patrolWhenEmpty = d.patrolWhenEmpty;
                config.maxTargetRange = d.maxTargetRange;
                config.pathLookaheadBlocks = d.pathLookaheadBlocks;
                config.farmWeaponSlot = d.farmWeaponSlot;
                config.bossWeaponSlot = d.bossWeaponSlot;
                config.aimSpeedMultiplier = d.aimSpeedMultiplier;
                config.slayerCommandCooldownTicks = d.slayerCommandCooldownTicks;
            }
            case COMBAT -> {
                config.radiationDodgeMode = d.radiationDodgeMode;
                config.useSoulWhipInLaser = d.useSoulWhipInLaser;
                config.laserOffsetTicks = d.laserOffsetTicks;
                config.hitshieldStrategy = d.hitshieldStrategy;
                config.meleeBackpedal = d.meleeBackpedal;
                config.overfluxTetherRadius = d.overfluxTetherRadius;
                config.useFireVeil = d.useFireVeil;
                config.terminatorSafeDistance = d.terminatorSafeDistance;
                config.terminatorAimFeet = d.terminatorAimFeet;
                config.despawnSummonsAfterShield = d.despawnSummonsAfterShield;
                config.finalDestinationShift = d.finalDestinationShift;
                config.armorCombatMode = d.armorCombatMode;
                config.useRagnarock = d.useRagnarock;
                config.useSwordOfBadHealth = d.useSwordOfBadHealth;
                config.useWeirdTuba = d.useWeirdTuba;
                config.useSoulcry = d.useSoulcry;
                config.soulcryOnMiniboss = d.soulcryOnMiniboss;
                config.useSummons = d.useSummons;
                config.useAote = d.useAote;
                config.aotvWarpDistance = d.aotvWarpDistance;
                config.bossOnlyWandUpkeep = d.bossOnlyWandUpkeep;
                config.farmHealHpThreshold = d.farmHealHpThreshold;
                config.usePowerOrb = d.usePowerOrb;
                config.useMagicFindSwap = d.useMagicFindSwap;
                config.orbitInCombat = d.orbitInCombat;
                config.bossCombatDistance = d.bossCombatDistance;
                config.gazeFocusTicks = d.gazeFocusTicks;
                config.useWand = d.useWand;
                config.wandHpThreshold = d.wandHpThreshold;
                config.useFlorid = d.useFlorid;
                config.floridHpThreshold = d.floridHpThreshold;
                config.useEndStone = d.useEndStone;
                config.endStoneHpThreshold = d.endStoneHpThreshold;
                config.useWitherCloak = d.useWitherCloak;
                config.cloakDeadlineTicks = d.cloakDeadlineTicks;
                config.autoLoot = d.autoLoot;
                config.lootRadius = d.lootRadius;
            }
            case SAFETY -> {
                config.failsafeAction = d.failsafeAction;
                config.abortIfNoHealAtLowHp = d.abortIfNoHealAtLowHp;
                config.stopOnWorldTeleport = d.stopOnWorldTeleport;
                config.voidRescueEnabled = d.voidRescueEnabled;
                config.watchdogOrbitDetect = d.watchdogOrbitDetect;
                config.spectatorGazeDetect = d.spectatorGazeDetect;
                config.staffTabCheck = d.staffTabCheck;
                config.suspiciousMicroGlance = d.suspiciousMicroGlance;
            }
            case VISUALS -> {
                config.renderObserverHud = d.renderObserverHud;
                config.autoShowHudWhenActive = d.autoShowHudWhenActive;
                config.hudScale = d.hudScale;
                config.hudX = d.hudX;
                config.hudY = d.hudY;
                config.espEnabled = d.espEnabled;
                config.renderBreadcrumbs = d.renderBreadcrumbs;
                config.renderDestinationBox = d.renderDestinationBox;
                config.renderTargetHitbox = d.renderTargetHitbox;
                config.renderGlyphEsp = d.renderGlyphEsp;
                config.renderLaserEsp = d.renderLaserEsp;
            }
        }
        config.normalize();
    }

    private void changed() {
        savedOnClose = false;
        status = "";
    }

    private <E extends Enum<E>> void cycle(
            String label,
            Supplier<E> getter,
            Consumer<E> setter,
            UnaryOperator<E> nextFn,
            Function<E, String> labelFn) {
        entries.add(bounds -> {
            String initialVal = labelFn.apply(getter.get());
            NeonButton btn = new NeonButton(
                    bounds.x(),
                    bounds.y(),
                    bounds.width(),
                    22,
                    styledEnumLabel(label, initialVal),
                    false,
                    pressed -> {
                        E next = nextFn.apply(getter.get());
                        setter.accept(next);
                        changed();
                        String updatedVal = labelFn.apply(next);
                        Component updated = styledEnumLabel(label, updatedVal);
                        pressed.setMessage(updated);
                        pressed.setTooltip(Tooltip.create(updated));
                        if (pressed instanceof NeonButton nb) {
                            nb.setKeyBadge(label, "‹ " + updatedVal + " ›", CYAN);
                        }
                    });
            btn.setKeyBadge(label, "‹ " + initialVal + " ›", CYAN);
            return btn;
        });
    }

    private void toggle(
            String label,
            BooleanSupplier getter,
            Consumer<Boolean> setter) {
        entries.add(bounds -> {
            boolean initial = getter.getAsBoolean();
            NeonButton btn = new NeonButton(
                    bounds.x(),
                    bounds.y(),
                    bounds.width(),
                    22,
                    styledToggleLabel(label, initial),
                    false,
                    pressed -> {
                        setter.accept(!getter.getAsBoolean());
                        changed();
                        boolean now = getter.getAsBoolean();
                        Component updated = styledToggleLabel(label, now);
                        pressed.setMessage(updated);
                        pressed.setTooltip(Tooltip.create(updated));
                        if (pressed instanceof NeonButton nb) {
                            nb.setKeyBadge(label, now ? "ON" : "OFF", now ? GREEN : RED);
                        }
                        if ("Macro enabled".equals(label) && panelWidth >= 420) {
                            rebuildWidgets();
                        }
                    });
            btn.setKeyBadge(label, initial ? "ON" : "OFF", initial ? GREEN : RED);
            return btn;
        });
    }

    private static Component styledToggleLabel(String label, boolean enabled) {
        return Component.literal(label + ": ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(enabled ? "ON" : "OFF")
                        .withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED, ChatFormatting.BOLD));
    }

    private static Component styledEnumLabel(String label, String value) {
        return Component.literal(label + ": ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(value).withStyle(ChatFormatting.AQUA));
    }

    private void slider(
            String label,
            DoubleSupplier getter,
            DoubleConsumer setter,
            double min,
            double max,
            double step,
            DoubleFunction<String> formatter) {
        entries.add(bounds -> new NeonSlider(
                bounds,
                label,
                getter.getAsDouble(),
                setter,
                min,
                max,
                step,
                formatter));
    }

    private static String slotLabel(double value) {
        return value == 0 ? "Auto" : "Slot " + (int) value;
    }

    private static String percent(double value) {
        return Math.round(value * 100) + "%";
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (totalPages > 1 && Math.abs(verticalAmount) > 1e-6) {
            if (verticalAmount < 0 && page + 1 < totalPages) {
                page++;
                status = "";
                rebuildWidgets();
                return true;
            }
            if (verticalAmount > 0 && page > 0) {
                page--;
                status = "";
                rebuildWidgets();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(
            MouseButtonEvent event,
            boolean doubleClick) {
        if (local.voidgloom.engine.KeyInputHandler.abortKey() != null
                && local.voidgloom.engine.KeyInputHandler.abortKey().matchesMouse(event)) {
            local.voidgloom.engine.ZealotFarmController.emergencyAbort(this.minecraft);
            this.onClose();
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (local.voidgloom.engine.KeyInputHandler.abortKey() != null
                && local.voidgloom.engine.KeyInputHandler.abortKey().matches(event)) {
            local.voidgloom.engine.ZealotFarmController.emergencyAbort(this.minecraft);
            this.onClose();
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(
            GuiGraphicsExtractor graphics,
            int mouseX,
            int mouseY,
            float partialTick) {
        graphics.fillGradient(
                0,
                0,
                width,
                height,
                0xD2080A12,
                0xE60D111C);

        graphics.fill(
                left - 2,
                top - 2,
                left + panelWidth + 2,
                top + panelHeight + 2,
                0x2000F5D4);

        graphics.fill(
                left,
                top,
                left + panelWidth,
                top + panelHeight,
                PANEL_BG);

        graphics.fill(
                left + 1,
                top + 2,
                left + panelWidth - 1,
                top + 34,
                HEADER_BG);

        graphics.fill(
                left + 1,
                top + 34,
                left + panelWidth - 1,
                top + 35,
                BORDER_SUBTLE);

        // Footer bar
        graphics.fill(
                left + 1,
                top + panelHeight - 36,
                left + panelWidth - 1,
                top + panelHeight - 1,
                FOOTER_BG);
        graphics.fill(
                left + 1,
                top + panelHeight - 36,
                left + panelWidth - 1,
                top + panelHeight - 35,
                BORDER_SUBTLE);

        graphics.outline(
                left,
                top,
                panelWidth,
                panelHeight,
                BORDER_SUBTLE);

        graphics.fill(
                left + 1,
                top + 1,
                left + panelWidth - 1,
                top + 3,
                CYAN);

        graphics.pose().pushMatrix();
        graphics.pose().translate(left + 13.0f, top + 10.0f);
        graphics.pose().scale(1.20f, 1.20f);
        graphics.text(
                font,
                Component.literal("✦ ").withStyle(ChatFormatting.AQUA)
                        .append(Component.literal("autoVoidgloom").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD)),
                0,
                0,
                TEXT,
                false);
        graphics.pose().popMatrix();

        int titleEnd = left + 13 + Math.round((font.width("✦ autoVoidgloom") + 4) * 1.20f);
        if (titleEnd + 36 < left + panelWidth - (panelWidth >= 420 ? 176 : 110)) {
            graphics.fill(titleEnd, top + 10, titleEnd + 32, top + 23, 0xFF1C2336);
            graphics.outline(titleEnd, top + 10, 32, 13, BORDER_SUBTLE);
            graphics.centeredText(font, "v1.17", titleEnd + 16, top + 13, CYAN);
        }

        if (panelWidth < 420) {
            boolean active = local.voidgloom.engine.ZealotFarmController.isActive();
            Component badge = Component.literal(active ? "◆ ACTIVE" : "◇ STANDBY")
                    .withStyle(active ? ChatFormatting.AQUA : ChatFormatting.GRAY, ChatFormatting.BOLD);
            graphics.text(
                    font,
                    badge,
                    left + panelWidth - 12 - font.width(badge),
                    top + 13,
                    CYAN,
                    false);
        }

        // Page pill between < and >
        int footerY = top + panelHeight - 31;
        graphics.fill(left + 42, footerY, left + 98, footerY + 22, 0xFF161B2B);
        graphics.outline(left + 42, footerY, 56, 22, BORDER_SUBTLE);
        graphics.centeredText(font, (page + 1) + " / " + totalPages, left + 70, footerY + 7, TEXT);

        graphics.text(
                font,
                font.plainSubstrByWidth(status, panelWidth - 24),
                left + 12,
                top + panelHeight - 48,
                MUTED,
                false);

        super.extractRenderState(
                graphics,
                mouseX,
                mouseY,
                partialTick);
    }

    @Override
    public void onClose() {
        try {
            config.save();
            savedOnClose = true;
            minecraft.gui.setScreen(parent);
        } catch (IOException exception) {
            LOGGER.warn("Cannot save autoVoidgloom settings", exception);
            status = "Save failed; check latest.log and retry Done";
        }
    }

    @Override
    public void removed() {
        if (!savedOnClose) {
            try {
                config.save();
            } catch (IOException exception) {
                LOGGER.warn("Cannot save settings while the screen is being removed", exception);
            }
        }

        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void surface(
            GuiGraphicsExtractor graphics,
            AbstractWidget widget) {
        boolean selectedTab = widget instanceof NeonButton nb && nb.tabButton && !widget.active;
        boolean keyboardFocused = widget.isFocused() && !widget.isHovered();
        boolean hovered = widget.isHovered();
        int border = keyboardFocused ? CYAN : selectedTab ? PURPLE : hovered ? BORDER_HOVER : BORDER_SUBTLE;
        int fill = selectedTab ? 0xFF1C263B : hovered ? 0xFF1B2338 : keyboardFocused ? 0xFF172133 : 0xFF121725;

        graphics.fill(
                widget.getX(),
                widget.getY(),
                widget.getRight(),
                widget.getBottom(),
                fill);

        graphics.outline(
                widget.getX(),
                widget.getY(),
                widget.getWidth(),
                widget.getHeight(),
                widget.active || selectedTab ? border : 0xFF1F2638);

        if (keyboardFocused && widget.active) {
            graphics.outline(
                    widget.getX() - 1,
                    widget.getY() - 1,
                    widget.getWidth() + 2,
                    widget.getHeight() + 2,
                    0xBB00F5D4);
            graphics.fill(widget.getX(), widget.getY() + 2, widget.getX() + 3, widget.getBottom() - 2, CYAN);
        }

        if (selectedTab) {
            graphics.fill(widget.getX() + 1, widget.getBottom() - 2, widget.getRight() - 1, widget.getBottom(), CYAN);
        }
    }

    private void label(
            GuiGraphicsExtractor graphics,
            AbstractWidget widget) {
        if (widget instanceof NeonButton nb && nb.keyLabel != null) {
            int maxPillW = Math.max(28, widget.getWidth() / 2 - 4);
            String pillStr = nb.pillValue == null ? "" : font.plainSubstrByWidth(nb.pillValue, maxPillW);
            int pillW = pillStr.isEmpty() ? 0 : font.width(pillStr) + 10;
            int textAvail = Math.max(12, widget.getWidth() - 14 - (pillW > 0 ? pillW + 6 : 0));
            String clippedKey = font.plainSubstrByWidth(nb.keyLabel, textAvail);
            graphics.text(font, clippedKey, widget.getX() + 7, widget.getY() + 7, TEXT, false);
            if (!pillStr.isEmpty()) {
                int px = widget.getRight() - pillW - 4;
                int py = widget.getY() + 4;
                int ph = widget.getHeight() - 8;
                graphics.fill(px, py, px + pillW, py + ph, 0xFF182034);
                graphics.outline(px, py, pillW, ph, (nb.pillColor & 0x00FFFFFF) | 0x80000000);
                graphics.centeredText(font, pillStr, px + pillW / 2, py + 3, nb.pillColor);
            }
            return;
        }
        int avail = Math.max(0, widget.getWidth() - 12);
        int textColor = widget.active || (widget instanceof NeonButton nb && nb.tabButton) ? TEXT : 0xFF6B738A;
        if (widget instanceof NeonButton nb && nb.tabButton && !widget.active) {
            textColor = CYAN;
        }
        int textY = widget.getY() + (widget.getHeight() - 8) / 2;
        if (font.width(widget.getMessage()) <= avail) {
            int x = widget.getWidth() <= 104 ? widget.getX() + (widget.getWidth() - font.width(widget.getMessage())) / 2 : widget.getX() + 7;
            graphics.text(font, widget.getMessage(), x, textY, textColor, false);
            return;
        }
        String text = font.plainSubstrByWidth(widget.getMessage().getString(), avail);
        graphics.text(font, text, widget.getX() + 7, textY, textColor, false);
    }

    private final class NeonButton extends Button {
        private final boolean tabButton;
        private String keyLabel;
        private String pillValue;
        private int pillColor;

        private NeonButton(
                int x,
                int y,
                int width,
                String text,
                OnPress onPress) {
            this(x, y, width, 22, Component.literal(text), false, onPress);
        }

        private NeonButton(
                int x,
                int y,
                int width,
                Component text,
                boolean tabButton,
                OnPress onPress) {
            this(x, y, width, 22, text, tabButton, onPress);
        }

        private NeonButton(
                int x,
                int y,
                int width,
                int height,
                Component text,
                boolean tabButton,
                OnPress onPress) {
            super(
                    x,
                    y,
                    width,
                    height,
                    text,
                    onPress,
                    DEFAULT_NARRATION);
            this.tabButton = tabButton;
            setTooltip(Tooltip.create(text));
        }

        private void setKeyBadge(String key, String value, int color) {
            this.keyLabel = key;
            this.pillValue = value;
            this.pillColor = color;
        }

        @Override
        protected void extractContents(
                GuiGraphicsExtractor graphics,
                int mouseX,
                int mouseY,
                float partialTick) {
            surface(graphics, this);
            label(graphics, this);
        }
    }

    private final class NeonSlider extends AbstractSliderButton {
        private final String labelText;
        private final DoubleConsumer setter;
        private final double min;
        private final double max;
        private final double step;
        private final DoubleFunction<String> formatter;

        private NeonSlider(
                Bounds bounds,
                String label,
                double initial,
                DoubleConsumer setter,
                double min,
                double max,
                double step,
                DoubleFunction<String> formatter) {
            super(
                    bounds.x(),
                    bounds.y(),
                    bounds.width(),
                    22,
                    Component.empty(),
                    Math.clamp((Math.clamp(initial, min, max) - min) / (max - min), 0.0, 1.0));

            this.labelText = label;
            this.setter = setter;
            this.min = min;
            this.max = max;
            this.step = step;
            this.formatter = formatter;

            updateMessage();
        }

        private double setting() {
            return Math.clamp(
                    min + Math.round(value * (max - min) / step) * step,
                    min,
                    max);
        }

        @Override
        protected void updateMessage() {
            Component msg = Component.literal(labelText + ": ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(formatter.apply(setting())).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
            setMessage(msg);
            setTooltip(Tooltip.create(msg));
        }

        @Override
        protected void applyValue() {
            setter.accept(setting());
            changed();
        }

        @Override
        public void extractWidgetRenderState(
                GuiGraphicsExtractor graphics,
                int mouseX,
                int mouseY,
                float partialTick) {
            surface(graphics, this);

            String valStr = formatter.apply(setting());
            int valW = font.width(valStr);
            int keyAvail = Math.max(12, getWidth() - valW - 18);
            graphics.text(font, font.plainSubstrByWidth(labelText, keyAvail), getX() + 7, getY() + 4, TEXT, false);
            graphics.text(font, valStr, getRight() - valW - 7, getY() + 4, GOLD, false);

            int trackLeft = getX() + 7;
            int trackRight = getRight() - 7;
            int trackWidth = Math.max(8, trackRight - trackLeft);
            double progress = Math.clamp(value, 0.0, 1.0);
            int thumbX = Math.clamp(trackLeft + (int) Math.round(progress * (trackWidth - 4)), trackLeft, trackRight - 4);

            graphics.fill(
                    trackLeft,
                    getBottom() - 6,
                    trackRight,
                    getBottom() - 4,
                    0xFF1D2436);

            graphics.fill(
                    trackLeft,
                    getBottom() - 6,
                    thumbX + 2,
                    getBottom() - 4,
                    CYAN);

            graphics.fill(
                    thumbX,
                    getBottom() - 8,
                    thumbX + 4,
                    getBottom() - 2,
                    TEXT);
            graphics.fill(
                    thumbX,
                    getBottom() - 8,
                    thumbX + 4,
                    getBottom() - 6,
                    PURPLE);

            handleCursor(graphics);
        }
    }
}
