package local.voidgloom.engine;

import local.voidgloom.config.ModConfig;
import local.voidgloom.core.SkyblockItemResolver;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Inspects armor slots (Final Destination 4/4), hotbar (0..8), and main inventory (9..35)
 * for Voidgloom Slayer weapons, Terminator/Explosive Arrows, Summons, and healing gear so the
 * engine automatically selects the right hitshield strategy and safe fallback behavior.
 */
public final class BossGearInspector {
    public record ReadinessReport(
            boolean hasKatana,
            boolean hasFallbackWeapon,
            boolean hasWand,
            boolean hasFlorid,
            boolean hasEndStone,
            boolean hasWitherCloak,
            boolean hasSummons,
            boolean hasTeleport,
            boolean hasPowerOrb,
            boolean hasFireVeil,
            boolean hasSoulWhip,
            boolean hasDaedalus,
            boolean hasBatphone,
            boolean hasAbiphone,
            boolean hasTerminator,
            boolean hasTerminatorInInventoryOnly,
            boolean hasExplosiveArrows,
            boolean wearingFinalDestination,
            boolean hasRagnarock,
            boolean hasSwordOfBadHealth,
            SkyblockItemResolver.ArmorProfile armorProfile,
            ModConfig.HitshieldStrategy resolvedHitshieldStrategy,
            List<String> missingCore,
            List<String> missingRecommended) {

        public boolean hasAnyWeapon() {
            return hasKatana || hasFallbackWeapon;
        }

        public boolean hasAnyHealing() {
            return hasWand || hasFlorid || hasEndStone;
        }

        public String summary(int tier) {
            if (!missingCore.isEmpty()) {
                return "Missing Core T" + tier + ": " + String.join(", ", missingCore);
            }
            if (!missingRecommended.isEmpty()) {
                return "Missing Gear T" + tier + ": " + String.join(", ", missingRecommended);
            }
            return "";
        }
    }

    private BossGearInspector() { }

    public static ModConfig.HitshieldStrategy resolveHitshieldStrategy(
            ModConfig.HitshieldStrategy configured, boolean hasTerminator, boolean hasSummons) {
        ModConfig.HitshieldStrategy requested = configured == null ? ModConfig.HitshieldStrategy.AUTO : configured;
        return switch (requested) {
            case AUTO -> {
                if (hasTerminator && hasSummons) yield ModConfig.HitshieldStrategy.TERMINATOR_AND_SUMMONS;
                if (hasTerminator) yield ModConfig.HitshieldStrategy.TERMINATOR_ONLY;
                if (hasSummons) yield ModConfig.HitshieldStrategy.SUMMONS_ONLY;
                yield ModConfig.HitshieldStrategy.MELEE_ONLY;
            }
            case TERMINATOR_AND_SUMMONS -> {
                if (hasTerminator && hasSummons) yield ModConfig.HitshieldStrategy.TERMINATOR_AND_SUMMONS;
                if (hasTerminator) yield ModConfig.HitshieldStrategy.TERMINATOR_ONLY;
                if (hasSummons) yield ModConfig.HitshieldStrategy.SUMMONS_ONLY;
                yield ModConfig.HitshieldStrategy.MELEE_ONLY;
            }
            case TERMINATOR_ONLY -> hasTerminator ? ModConfig.HitshieldStrategy.TERMINATOR_ONLY : ModConfig.HitshieldStrategy.MELEE_ONLY;
            case SUMMONS_ONLY -> hasSummons ? ModConfig.HitshieldStrategy.SUMMONS_ONLY : ModConfig.HitshieldStrategy.MELEE_ONLY;
            case MELEE_ONLY -> ModConfig.HitshieldStrategy.MELEE_ONLY;
        };
    }

    public static SkyblockItemResolver.ArmorProfile resolveArmorProfile(
            ModConfig.ArmorCombatMode configured, SkyblockItemResolver.ArmorProfile detected) {
        SkyblockItemResolver.ArmorProfile autoProfile = detected == null
                ? SkyblockItemResolver.ArmorProfile.STANDARD
                : detected;
        if (configured == null) return autoProfile;
        return switch (configured) {
            case AUTO_DETECT -> autoProfile;
            case FINAL_DESTINATION -> SkyblockItemResolver.ArmorProfile.FINAL_DESTINATION;
            case CRIMSON_WARDEN -> SkyblockItemResolver.ArmorProfile.CRIMSON_WARDEN;
        };
    }

    public static ReadinessReport inspect(Player player, ModConfig cfg) {
        if (player == null) {
            return inspect((Inventory) null, cfg, false, SkyblockItemResolver.ArmorProfile.STANDARD);
        }
        SkyblockItemResolver.ArmorProfile detected = SkyblockItemResolver.detectArmorProfile(player);
        return inspect(player.getInventory(), cfg,
                detected == SkyblockItemResolver.ArmorProfile.FINAL_DESTINATION,
                detected);
    }

    public static ReadinessReport inspect(Inventory inventory, ModConfig cfg) {
        return inspect(inventory, cfg, false, SkyblockItemResolver.ArmorProfile.STANDARD);
    }

    private static ReadinessReport inspect(
            Inventory inventory, ModConfig cfg, boolean wearingFd, SkyblockItemResolver.ArmorProfile detectedArmor) {
        if (inventory == null) {
            return inspect(List.of(), List.of(), cfg, wearingFd, detectedArmor);
        }
        List<ItemStack> hotbar = new ArrayList<>(9);
        for (int slot = 0; slot < 9; slot++) {
            hotbar.add(inventory.getItem(slot));
        }
        List<ItemStack> bag = new ArrayList<>(27);
        for (int slot = 9; slot < 36; slot++) {
            bag.add(inventory.getItem(slot));
        }
        return inspect(hotbar, bag, cfg, wearingFd, detectedArmor);
    }

    public static ReadinessReport inspect(List<ItemStack> hotbar, ModConfig cfg) {
        return inspect(hotbar, List.of(), cfg, false, SkyblockItemResolver.ArmorProfile.STANDARD);
    }

    public static ReadinessReport inspect(
            List<ItemStack> hotbar, List<ItemStack> backpackOrMainInv, ModConfig cfg, boolean wearingFd) {
        return inspect(hotbar, backpackOrMainInv, cfg, wearingFd,
                wearingFd ? SkyblockItemResolver.ArmorProfile.FINAL_DESTINATION : SkyblockItemResolver.ArmorProfile.STANDARD);
    }

    public static ReadinessReport inspect(
            List<ItemStack> hotbar, List<ItemStack> backpackOrMainInv, ModConfig cfg,
            boolean wearingFd, SkyblockItemResolver.ArmorProfile detectedArmor) {
        ModConfig config = cfg == null ? new ModConfig() : cfg;
        boolean hasKatana = false;
        boolean hasFallbackWeapon = false;
        boolean hasWand = false;
        boolean hasFlorid = false;
        boolean hasEndStone = false;
        boolean hasWitherCloak = false;
        boolean hasSummons = false;
        boolean hasTeleport = false;
        boolean hasPowerOrb = false;
        boolean hasFireVeil = false;
        boolean hasSoulWhip = false;
        boolean hasDaedalus = false;
        boolean hasBatphone = false;
        boolean hasAbiphone = false;
        boolean hasTerminator = false;
        boolean hasTerminatorInBag = false;
        boolean hasExplosiveArrows = false;
        boolean hasRagnarock = false;
        boolean hasSwordOfBadHealth = false;

        if (hotbar != null) {
            int limit = Math.min(9, hotbar.size());
            for (int i = 0; i < limit; i++) {
                ItemStack stack = hotbar.get(i);
                if (stack == null || stack.isEmpty()) continue;
                if (SkyblockItemResolver.isKatana(stack)) hasKatana = true;
                else if (SkyblockItemResolver.isMeleeFallbackWeapon(stack)) hasFallbackWeapon = true;
                if (SkyblockItemResolver.isWand(stack)) hasWand = true;
                if (SkyblockItemResolver.isFlorid(stack)) hasFlorid = true;
                if (SkyblockItemResolver.isEndStone(stack)) hasEndStone = true;
                if (SkyblockItemResolver.isWitherCloak(stack)) hasWitherCloak = true;
                if (SkyblockItemResolver.isSummon(stack)) hasSummons = true;
                if (SkyblockItemResolver.isTeleport(stack)) hasTeleport = true;
                if (SkyblockItemResolver.isPowerOrb(stack)) hasPowerOrb = true;
                if (SkyblockItemResolver.isFireVeil(stack)) hasFireVeil = true;
                if (SkyblockItemResolver.isSoulWhip(stack)) hasSoulWhip = true;
                if (SkyblockItemResolver.isDaedalus(stack)) hasDaedalus = true;
                if (SkyblockItemResolver.isBatphone(stack)) hasBatphone = true;
                if (SkyblockItemResolver.isAbiphone(stack)) hasAbiphone = true;
                if (SkyblockItemResolver.isTerminator(stack)) hasTerminator = true;
                if (SkyblockItemResolver.isExplosiveArrowItem(stack)) hasExplosiveArrows = true;
                if (SkyblockItemResolver.isRagnarock(stack)) hasRagnarock = true;
                if (SkyblockItemResolver.isSwordOfBadHealth(stack)) hasSwordOfBadHealth = true;
            }
        }

        if (backpackOrMainInv != null) {
            for (ItemStack stack : backpackOrMainInv) {
                if (stack == null || stack.isEmpty()) continue;
                if (SkyblockItemResolver.isAbiphone(stack)) {
                    hasAbiphone = true;
                }
                if (!hasTerminator && SkyblockItemResolver.isTerminator(stack)) {
                    hasTerminatorInBag = true;
                }
                if (SkyblockItemResolver.isExplosiveArrowItem(stack)) {
                    hasExplosiveArrows = true;
                }
            }
        }

        ModConfig.HitshieldStrategy resolvedStrategy = resolveHitshieldStrategy(
                config.hitshieldStrategy, hasTerminator, config.useSummons && hasSummons);

        List<String> missingCore = new ArrayList<>();
        List<String> missingRecommended = new ArrayList<>();
        boolean anyWeapon = hasKatana || hasFallbackWeapon || config.bossWeaponSlot > 0;
        boolean anyHeal = (config.useWand && hasWand) || (config.useFlorid && hasFlorid) || (config.useEndStone && hasEndStone)
                || hasWand || hasFlorid;
        if (!anyWeapon) {
            missingCore.add("Melee Weapon");
        }
        if (config.slayerTier >= 3 && !anyHeal) {
            missingCore.add("Healing (Wand/Florid)");
        }

        if (!hasKatana && hasFallbackWeapon && config.bossWeaponSlot == 0) {
            missingRecommended.add("Katana (using fallback weapon)");
        }
        if (hasTerminatorInBag) {
            missingRecommended.add("Move Terminator to hotbar");
        }
        if (config.slayerTier >= 3 && config.useWitherCloak && !hasWitherCloak) {
            missingRecommended.add("Wither Cloak");
        }
        if (config.slayerTier >= 3 && !hasTerminator && config.useSummons && !hasSummons) {
            missingRecommended.add("Summons/Terminator");
        }
        if (config.usePowerOrb && !hasPowerOrb) {
            missingRecommended.add("Power Orb");
        }
        if (config.useAote && !hasTeleport) {
            missingRecommended.add("AOTE/AOTV");
        }
        if (config.questMethod == ModConfig.QuestMethod.BATPHONE_ONLY && !hasBatphone) {
            missingRecommended.add("Maddox Batphone");
        } else if (config.questMethod == ModConfig.QuestMethod.ABIPHONE_GUI && !hasAbiphone && !hasBatphone) {
            missingRecommended.add("Abiphone");
        }

        SkyblockItemResolver.ArmorProfile resolvedArmor = resolveArmorProfile(config.armorCombatMode, detectedArmor);
        boolean resolvedFd = resolvedArmor == SkyblockItemResolver.ArmorProfile.FINAL_DESTINATION;
        return new ReadinessReport(
                hasKatana, hasFallbackWeapon, hasWand, hasFlorid, hasEndStone,
                hasWitherCloak, hasSummons, hasTeleport, hasPowerOrb, hasFireVeil, hasSoulWhip, hasDaedalus,
                hasBatphone, hasAbiphone,
                hasTerminator, hasTerminatorInBag, hasExplosiveArrows, resolvedFd,
                hasRagnarock, hasSwordOfBadHealth, resolvedArmor,
                resolvedStrategy, List.copyOf(missingCore), List.copyOf(missingRecommended));
    }

    /**
     * Defaults to Explosive Arrow spacing safety unless a non-explosive arrow type is explicitly confirmed,
     * because Skyblock slot 8 shows the SkyBlock Menu while holding melee weapons and hides Quiver lore.
     */
    public static boolean usesExplosiveArrowSafety(Player player) {
        if (player == null) return true;
        Inventory inv = player.getInventory();
        if (inv == null) return true;
        boolean confirmedNonExplosive = false;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = inv.getItem(slot);
            if (stack == null || stack.isEmpty()) continue;
            if (SkyblockItemResolver.isExplosiveArrowItem(stack)) {
                return true;
            }
            if (SkyblockItemResolver.isConfirmedNonExplosiveArrow(stack)) {
                confirmedNonExplosive = true;
            }
        }
        return !confirmedNonExplosive;
    }
}
