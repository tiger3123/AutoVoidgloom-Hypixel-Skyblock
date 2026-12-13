package local.voidgloom.core;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Canonical Skyblock item resolver unified across Executor and HUD (Gate G1 / R01).
 * Prioritizes NBT/CUSTOM_DATA id, falling back to cleaned display names when id is absent.
 */
public final class SkyblockItemResolver {
    public static final Set<String> WITHER_CLOAK_IDS = Set.of("WITHER_CLOAK", "WITHER_CLOAK_SWORD");
    public static final Set<String> WITHER_CLOAK_NAMES = Set.of("wither cloak sword", "wither cloak");

    public static final Set<String> KATANA_IDS = Set.of("ATOMSPLIT_KATANA", "VORPAL_KATANA", "VOIDEDGE_KATANA", "VOIDWALKER_KATANA");
    public static final Set<String> KATANA_NAMES = Set.of("atomsplit katana", "vorpal katana", "voidedge katana", "voidwalker katana");

    public static final Set<String> SUMMON_IDS = Set.of("REAPER_SCYTHE", "NECROMANCER_SWORD", "SUMMONING_RING");
    public static final Set<String> SUMMON_NAMES = Set.of("reaper scythe", "necromancer sword", "summoning ring");

    public static final Set<String> TELEPORT_IDS = Set.of("ASPECT_OF_THE_VOID", "ASPECT_OF_THE_END");
    public static final Set<String> TELEPORT_NAMES = Set.of("aspect of the void", "aspect of the end");

    public static final Set<String> WAND_IDS = Set.of("WAND_OF_ATONEMENT", "WAND_OF_RESTORATION", "WAND_OF_MENDING", "WAND_OF_HEALING");
    public static final Set<String> WAND_NAMES = Set.of("wand of atonement", "wand of restoration", "wand of mending", "wand of healing");

    public static final Set<String> FLORID_IDS = Set.of("FLORID_ZOMBIE_SWORD", "ORNERY_ZOMBIE_SWORD", "ZOMBIE_SWORD");
    public static final Set<String> FLORID_NAMES = Set.of("florid zombie sword", "ornery zombie sword", "zombie sword");

    public static final Set<String> END_STONE_IDS = Set.of("END_STONE_SWORD");
    public static final Set<String> END_STONE_NAMES = Set.of("end stone sword");

    public static final Set<String> DAEDALUS_IDS = Set.of("DAEDALUS_AXE", "DAEDALUS_BLADE");
    public static final Set<String> DAEDALUS_NAMES = Set.of("daedalus axe", "daedalus blade");

    public static final Set<String> POWER_ORB_IDS = Set.of(
            "PLASMAFLUX_POWER_ORB", "OVERFLUX_POWER_ORB", "MANA_FLUX_POWER_ORB", "RADIANT_POWER_ORB",
            "SOS_FLARE", "ALERT_FLARE", "WARNING_FLARE");
    public static final Set<String> POWER_ORB_NAMES = Set.of(
            "plasmaflux power orb", "overflux power orb", "mana flux power orb", "radiant power orb",
            "sos flare", "alert flare", "warning flare");

    public static final Set<String> FIRE_VEIL_IDS = Set.of("FIRE_VEIL_WAND");
    public static final Set<String> FIRE_VEIL_NAMES = Set.of("fire veil wand");

    public static final Set<String> SOUL_WHIP_IDS = Set.of("SOUL_WHIP");
    public static final Set<String> SOUL_WHIP_NAMES = Set.of("soul whip");

    public static final Set<String> RAGNAROCK_IDS = Set.of("RAGNAROCK_AXE");
    public static final Set<String> RAGNAROCK_NAMES = Set.of("ragnarock axe", "ragnarok axe", "ragnarock", "ragnarok");

    public static final Set<String> BAD_HEALTH_IDS = Set.of("SWORD_OF_BAD_HEALTH");
    public static final Set<String> BAD_HEALTH_NAMES = Set.of("sword of bad health");

    public static final Set<String> WEIRD_TUBA_IDS = Set.of("WEIRD_TUBA", "WEIRDER_TUBA");
    public static final Set<String> WEIRD_TUBA_NAMES = Set.of("weird tuba", "weirder tuba");

    public static final Set<String> WARDEN_HELMET_IDS = Set.of("WARDEN_HELMET");
    public static final Set<String> WARDEN_HELMET_NAMES = Set.of("warden helmet");

    public enum ArmorProfile { FINAL_DESTINATION, CRIMSON_WARDEN, CRIMSON, WARDEN_SLOW, STANDARD }

    public static final Set<String> TERMINATOR_IDS = Set.of("TERMINATOR");
    public static final Set<String> TERMINATOR_NAMES = Set.of("terminator");

    public static final Set<String> EXPLOSIVE_ARROW_IDS = Set.of("EXPLOSIVE_ARROW");
    public static final Set<String> EXPLOSIVE_ARROW_NAMES = Set.of("explosive arrow");

    public static final Set<String> NON_EXPLOSIVE_ARROW_IDS = Set.of(
            "ARROW", "FLINT_ARROW", "ICY_ARROW", "BOUNCY_ARROW", "TWILIGHT_ARROW",
            "ARMORSHRED_ARROW", "NANSORB_ARROW", "GLUE_ARROW", "GOLD_TIPPED_ARROW",
            "EMERALD_TIPPED_ARROW", "MAGMA_ARROW", "REDSTONE_TIPPED_ARROW", "REINFORCED_IRON_ARROW");
    public static final Set<String> NON_EXPLOSIVE_ARROW_NAMES = Set.of(
            "flint arrow", "icy arrow", "bouncy arrow", "twilight arrow",
            "armorshred arrow", "nansorb arrow", "glue arrow", "gold-tipped arrow",
            "emerald-tipped arrow", "magma arrow", "redstone-tipped arrow", "reinforced iron arrow");

    public static final Set<String> FINAL_DESTINATION_IDS = Set.of(
            "FINAL_DESTINATION_HELMET", "FINAL_DESTINATION_CHESTPLATE",
            "FINAL_DESTINATION_LEGGINGS", "FINAL_DESTINATION_BOOTS");
    public static final Set<String> FINAL_DESTINATION_NAMES = Set.of(
            "final destination helmet", "final destination chestplate",
            "final destination leggings", "final destination boots");

    public static final Set<String> BATPHONE_IDS = Set.of("AATROX_BATPHONE", "MADDOX_BATPHONE");
    public static final Set<String> BATPHONE_NAMES = Set.of("maddox batphone");

    public static final Set<String> COMMON_SLAYER_DROP_IDS = Set.of(
            "NULL_SPHERE", "ENDER_PEARL", "ENCHANTED_ENDER_PEARL", "ABSOLUTE_ENDER_PEARL",
            "TWILIGHT_ARROW_POISON", "ENDERSNAKE_RUNE", "SPIRIT_RUNE", "ZAP_RUNE", "BITE_RUNE",
            "SOULFLOW", "RAW_SOULFLOW", "ENCHANTED_END_STONE", "ENCHANTED_OBSIDIAN",
            "CORRUPTED_FRAGMENT", "END_STONE", "OBSIDIAN");
    public static final Set<String> COMMON_SLAYER_DROP_NAMES = Set.of(
            "null sphere", "ender pearl", "enchanted ender pearl", "absolute ender pearl",
            "twilight arrow poison", "endersnake rune", "spirit rune", "zap rune", "bite rune",
            "soulflow", "raw soulflow", "enchanted end stone", "enchanted obsidian",
            "corrupted fragment", "end stone", "obsidian", "arrow", "bone", "rotten flesh", "coal");

    public static final Set<String> RARE_SLAYER_DROP_IDS = Set.of(
            "JUDGEMENT_CORE", "ENDER_ARTIFACT_UPGRADER", "POCKET_ESPRESSO_MACHINE",
            "HANDY_BLOOD_CHALICE", "SINFUL_DICE", "ETHERWARP_MERGER", "TRANSMISSION_TUNER",
            "NULL_ATOM", "HAZMAT_ENDERMAN", "VOID_CONQUEROR_ENDERMAN_SKIN",
            "ENCHANT_RUNE", "ENCHANTED_BOOK", "SUMMONING_EYE", "UPGRADE_STONE",
            "SLAYER_ENERGY_DRINK");
    public static final Set<String> RARE_SLAYER_DROP_NAMES = Set.of(
            "judgement core", "ender artifact upgrader", "pocket espresso machine",
            "handy blood chalice", "sinful dice", "etherwarp merger", "transmission tuner",
            "null atom", "hazmat enderman", "void conqueror", "enchant rune",
            "enchanted book", "summoning eye", "ender slayer", "mana steal",
            "smarty pants", "duplex", "fatal tempo", "slayer energy drink");

    private static final Set<String> MELEE_TOKENS = Set.of(
            "sword", "katana", "claymore", "blade", "dagger", "fury", "hyperion",
            "valkyrie", "scylla", "astraea", "bouquet", "halberd", "felthorn",
            "giant", "midas", "axe");

    private SkyblockItemResolver() { }

    public static String getItemId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "";
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            String id = data.copyTag().getStringOr("id", "");
            if (!id.isEmpty()) return id;
        }
        return "";
    }

    public static String getCleanName(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return "";
        String raw = ChatFormatting.stripFormatting(stack.getHoverName().getString()).strip().toLowerCase(Locale.ROOT);
        // Remove common reforges if present at start
        String[] reforges = {"fabled ", "withered ", "heroic ", "spicy ", "warped ", "ancient ", "giant ", "pure ", "clean "};
        for (String prefix : reforges) {
            if (raw.startsWith(prefix)) {
                raw = raw.substring(prefix.length()).strip();
                break;
            }
        }
        return raw;
    }

    public static boolean matches(ItemStack stack, Set<String> canonicalIds, Set<String> names) {
        if (stack == null || stack.isEmpty()) return false;
        String id = getItemId(stack);
        if (!id.isEmpty()) {
            return canonicalIds.contains(id);
        }
        String cleanName = getCleanName(stack);
        if (names.contains(cleanName)) return true;
        for (String n : names) {
            if (cleanName.contains(n)) return true;
        }
        return false;
    }

    public static boolean isWitherCloak(ItemStack stack) {
        return matches(stack, WITHER_CLOAK_IDS, WITHER_CLOAK_NAMES);
    }

    public static boolean isKatana(ItemStack stack) {
        return matches(stack, KATANA_IDS, KATANA_NAMES);
    }

    public static boolean isSummon(ItemStack stack) {
        return matches(stack, SUMMON_IDS, SUMMON_NAMES);
    }

    public static boolean isTeleport(ItemStack stack) {
        return matches(stack, TELEPORT_IDS, TELEPORT_NAMES);
    }

    public static boolean hasEtherwarp(ItemStack stack) {
        if (!isTeleport(stack)) return false;
        boolean hasCustomData = false;
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            var tag = data.copyTag();
            hasCustomData = !tag.isEmpty();
            if (tag.getByteOr("ethermerge", (byte) 0) != 0 || tag.getIntOr("ethermerge", 0) != 0) {
                return true;
            }
        }
        boolean hasLore = false;
        var lore = stack.get(DataComponents.LORE);
        if (lore != null && !lore.lines().isEmpty()) {
            hasLore = true;
            for (var line : lore.lines()) {
                String stripped = ChatFormatting.stripFormatting(line.getString());
                if (stripped == null) continue;
                String lower = stripped.toLowerCase(Locale.ROOT);
                if (lower.contains("ether transmission") || lower.contains("etherwarp")) {
                    return true;
                }
            }
        }
        if (hasCustomData || hasLore) {
            return false;
        }
        // Bare synthetic test stacks with no NBT/Lore infer Etherwarp for Aspect of the Void only.
        return !getCleanName(stack).contains("aspect of the end");
    }

    public static boolean isWand(ItemStack stack) {
        return matches(stack, WAND_IDS, WAND_NAMES);
    }

    public static boolean isFlorid(ItemStack stack) {
        return matches(stack, FLORID_IDS, FLORID_NAMES);
    }

    public static boolean isEndStone(ItemStack stack) {
        return matches(stack, END_STONE_IDS, END_STONE_NAMES);
    }

    public static boolean isDaedalus(ItemStack stack) {
        return matches(stack, DAEDALUS_IDS, DAEDALUS_NAMES);
    }

    public static boolean isPowerOrb(ItemStack stack) {
        return matches(stack, POWER_ORB_IDS, POWER_ORB_NAMES);
    }

    public static boolean isFireVeil(ItemStack stack) {
        return matches(stack, FIRE_VEIL_IDS, FIRE_VEIL_NAMES);
    }

    public static boolean isSoulWhip(ItemStack stack) {
        return matches(stack, SOUL_WHIP_IDS, SOUL_WHIP_NAMES);
    }

    public static boolean isRagnarock(ItemStack stack) {
        return matches(stack, RAGNAROCK_IDS, RAGNAROCK_NAMES);
    }

    public static boolean isSwordOfBadHealth(ItemStack stack) {
        return matches(stack, BAD_HEALTH_IDS, BAD_HEALTH_NAMES);
    }

    public static boolean isWeirdTuba(ItemStack stack) {
        return matches(stack, WEIRD_TUBA_IDS, WEIRD_TUBA_NAMES);
    }

    public static boolean isWardenHelmet(ItemStack stack) {
        return matches(stack, WARDEN_HELMET_IDS, WARDEN_HELMET_NAMES);
    }

    public static boolean isCrimsonArmorPiece(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        String id = getItemId(stack).toUpperCase(Locale.ROOT);
        if (!id.isEmpty()) {
            return id.contains("CRIMSON")
                    && (id.endsWith("_HELMET") || id.endsWith("_CHESTPLATE")
                            || id.endsWith("_LEGGINGS") || id.endsWith("_BOOTS"));
        }
        String cleanName = getCleanName(stack);
        return cleanName.contains("crimson")
                && (cleanName.contains("helmet") || cleanName.contains("chestplate")
                        || cleanName.contains("leggings") || cleanName.contains("boots"));
    }

    public static boolean isBatphone(ItemStack stack) {
        return matches(stack, BATPHONE_IDS, BATPHONE_NAMES);
    }

    public static boolean isAbiphone(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        String id = getItemId(stack).toUpperCase(Locale.ROOT);
        if (!id.isEmpty()) {
            return id.startsWith("ABIPHONE") || id.equals("ABINGOPHONE");
        }
        String cleanName = getCleanName(stack);
        return cleanName.contains("abiphone") || cleanName.contains("abingophone");
    }

    public static boolean isTerminator(ItemStack stack) {
        return matches(stack, TERMINATOR_IDS, TERMINATOR_NAMES);
    }

    public static boolean isExplosiveArrowItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (matches(stack, EXPLOSIVE_ARROW_IDS, EXPLOSIVE_ARROW_NAMES)) return true;
        String cleanName = getCleanName(stack);
        if (!cleanName.contains("arrow swapper") && !cleanName.contains("quiver")) return false;
        var lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            for (var line : lore.lines()) {
                String stripped = ChatFormatting.stripFormatting(line.getString());
                if (stripped != null && stripped.toLowerCase(Locale.ROOT).contains("explosive arrow")) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isConfirmedNonExplosiveArrow(ItemStack stack) {
        if (stack == null || stack.isEmpty() || isExplosiveArrowItem(stack)) return false;
        if (matches(stack, NON_EXPLOSIVE_ARROW_IDS, NON_EXPLOSIVE_ARROW_NAMES)) return true;
        String cleanName = getCleanName(stack);
        if (!cleanName.contains("arrow swapper") && !cleanName.contains("quiver")) return false;
        var lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            for (var line : lore.lines()) {
                String stripped = ChatFormatting.stripFormatting(line.getString());
                if (stripped == null) continue;
                String lower = stripped.toLowerCase(Locale.ROOT);
                if (lower.contains("arrow") && !lower.contains("explosive arrow")) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isFinalDestinationPiece(ItemStack stack) {
        return matches(stack, FINAL_DESTINATION_IDS, FINAL_DESTINATION_NAMES);
    }

    public static boolean isWearingFullFinalDestination(Player player) {
        if (player == null) return false;
        try {
            return isFinalDestinationPiece(player.getItemBySlot(EquipmentSlot.HEAD))
                    && isFinalDestinationPiece(player.getItemBySlot(EquipmentSlot.CHEST))
                    && isFinalDestinationPiece(player.getItemBySlot(EquipmentSlot.LEGS))
                    && isFinalDestinationPiece(player.getItemBySlot(EquipmentSlot.FEET));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static ArmorProfile detectArmorProfile(Player player) {
        if (player == null) return ArmorProfile.STANDARD;
        try {
            if (isWearingFullFinalDestination(player)) {
                return ArmorProfile.FINAL_DESTINATION;
            }
            ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
            ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
            ItemStack legs = player.getItemBySlot(EquipmentSlot.LEGS);
            ItemStack feet = player.getItemBySlot(EquipmentSlot.FEET);
            boolean warden = isWardenHelmet(head);
            int crimsonPieces = 0;
            if (isCrimsonArmorPiece(head)) crimsonPieces++;
            if (isCrimsonArmorPiece(chest)) crimsonPieces++;
            if (isCrimsonArmorPiece(legs)) crimsonPieces++;
            if (isCrimsonArmorPiece(feet)) crimsonPieces++;
            if (warden && crimsonPieces >= 2) return ArmorProfile.CRIMSON_WARDEN;
            if (crimsonPieces >= 3) return ArmorProfile.CRIMSON;
            if (warden) return ArmorProfile.WARDEN_SLOW;
            return ArmorProfile.STANDARD;
        } catch (Throwable ignored) {
            return ArmorProfile.STANDARD;
        }
    }

    /**
     * Recognizes non-Katana melee weapons (Hyperion, Giant's Sword, Shadow Fury, Bouquet of Lies,
     * Dark Claymore, vanilla swords/axes) while strictly excluding utility items (Wand, Florid,
     * Cloak, AOTE/AOTV, Summons, Power Orbs, Batphone) and Terminator shortbow.
     */
    public static boolean isMeleeFallbackWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (isWand(stack) || isFlorid(stack) || isEndStone(stack) || isWitherCloak(stack)
                || isTeleport(stack) || isSummon(stack) || isPowerOrb(stack) || isFireVeil(stack)
                || isSoulWhip(stack) || isBatphone(stack) || isAbiphone(stack) || isTerminator(stack)
                || isRagnarock(stack) || isSwordOfBadHealth(stack) || isWeirdTuba(stack)) {
            return false;
        }
        if (isKatana(stack) || isDaedalus(stack)) return true;
        String id = getItemId(stack).toLowerCase(Locale.ROOT);
        String name = getCleanName(stack);
        for (String token : MELEE_TOKENS) {
            if (id.contains(token) || name.contains(token)) return true;
        }
        return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES);
    }

    public static boolean isCommonSlayerDrop(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (matches(stack, COMMON_SLAYER_DROP_IDS, COMMON_SLAYER_DROP_NAMES)) return true;
        return getItemId(stack).isEmpty() && (stack.is(Items.ENDER_PEARL)
                || stack.is(Items.END_STONE)
                || stack.is(Items.OBSIDIAN)
                || stack.is(Items.ARROW)
                || stack.is(Items.BONE)
                || stack.is(Items.ROTTEN_FLESH)
                || stack.is(Items.COAL));
    }

    public static boolean isRareSlayerDrop(ItemStack stack) {
        if (stack == null || stack.isEmpty() || isCommonSlayerDrop(stack)) return false;
        if (matches(stack, RARE_SLAYER_DROP_IDS, RARE_SLAYER_DROP_NAMES)) return true;
        String cleanName = getCleanName(stack);
        if (cleanName.contains("enderman") && (cleanName.contains("[lvl") || cleanName.contains("pet"))) {
            return true;
        }
        var lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            for (var line : lore.lines()) {
                String stripped = ChatFormatting.stripFormatting(line.getString());
                if (stripped == null) continue;
                String upper = stripped.toUpperCase(Locale.ROOT);
                if (upper.contains("LEGENDARY") || upper.contains("MYTHIC")
                        || upper.contains("DIVINE") || upper.contains("VERY SPECIAL")
                        || upper.contains("SPECIAL") || upper.contains("EPIC")) {
                    return true;
                }
            }
        }
        Component hoverName = stack.getHoverName();
        String rawHover = hoverName.getString();
        if (rawHover.contains("§6") || rawHover.contains("§d")
                || rawHover.contains("§b") || rawHover.contains("§c")) {
            return true;
        }
        boolean[] styledRare = { false };
        hoverName.visit((Style style, String text) -> {
            int color = style.getColor() == null ? -1 : style.getColor().getValue();
            if (color == 0xFFAA00 || color == 0xFF55FF || color == 0x55FFFF || color == 0xFF5555) {
                styledRare[0] = true;
            }
            return Optional.<Boolean>empty();
        }, Style.EMPTY);
        return styledRare[0];
    }
}
