package com.pride.prideskills.data;

import net.minecraft.block.Block;
import net.minecraft.block.BlockCrops;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.item.*;
import net.minecraft.init.Items;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.oredict.OreDictionary;

import java.util.*;

/**
 * Bridges the modern (1.14+) ids used by skill packs to 1.12.2: flattened block/item names ("oak_log" -> log:0),
 * renamed entities, and tags (1.12 has none) -> our own tag table + ore dictionary.
 * Entry syntax everywhere: "ns:id", "ns:id:meta", "#tag", "ore:oreName" / "ore:prefix*", "class:crops".
 */
public final class Compat {
    private Compat() {}

    /** modern name -> 1.12 entry ("" = does not exist in 1.12) */
    private static final Map<String, String> FLAT = new HashMap<>();
    private static final Map<String, String> ENTITY = new HashMap<>();
    /** tag id (no '#', namespace optional) -> entries */
    public static final Map<String, List<String>> BLOCK_TAGS = new HashMap<>();
    public static final Map<String, List<String>> ITEM_TAGS = new HashMap<>();
    public static final Map<String, List<String>> ENTITY_TAGS = new HashMap<>();

    private static void f(String modern, String old) { FLAT.put("minecraft:" + modern, old); }

    static {
        f("oak_log", "minecraft:log:0"); f("spruce_log", "minecraft:log:1"); f("birch_log", "minecraft:log:2");
        f("jungle_log", "minecraft:log:3"); f("acacia_log", "minecraft:log2:0"); f("dark_oak_log", "minecraft:log2:1");
        f("oak_planks", "minecraft:planks:0"); f("oak_leaves", "minecraft:leaves:0");
        f("grass_block", "minecraft:grass"); f("dirt_path", "minecraft:grass_path"); f("coarse_dirt", "minecraft:dirt:1");
        f("podzol", "minecraft:dirt:2"); f("rooted_dirt", "minecraft:dirt:0"); f("red_sand", "minecraft:sand:1");
        f("snow_block", "minecraft:snow"); f("mushroom_stem", "minecraft:brown_mushroom_block"); f("melon", "minecraft:melon_block");
        f("soul_soil", "minecraft:soul_sand"); f("nether_quartz_ore", "minecraft:quartz_ore"); f("short_grass", "minecraft:tallgrass:1");
        f("copper_ore", "ore:oreCopper"); f("raw_copper", "ore:oreCopper"); f("copper_ingot", "ore:ingotCopper");
        f("enchanted_golden_apple", "minecraft:golden_apple:1"); f("bone_meal", "minecraft:dye:15");
        f("lapis_lazuli", "minecraft:dye:4"); f("ink_sac", "minecraft:dye:0"); f("cocoa_beans", "minecraft:dye:3");
        f("netherite_sword", "minecraft:diamond_sword"); f("netherite_axe", "minecraft:diamond_axe");
        f("netherite_pickaxe", "minecraft:diamond_pickaxe"); f("netherite_shovel", "minecraft:diamond_shovel");
        f("netherite_chestplate", "minecraft:diamond_chestplate"); f("netherite_helmet", "minecraft:diamond_helmet");
        f("netherite_scrap", "minecraft:obsidian"); f("ancient_debris", "minecraft:obsidian"); f("crying_obsidian", "minecraft:obsidian");
        f("netherite_ingot", "minecraft:diamond");
        f("amethyst_shard", "minecraft:prismarine_crystals"); f("spyglass", "minecraft:compass"); f("crossbow", "minecraft:bow");
        f("trident", "minecraft:prismarine_shard"); f("turtle_helmet", "minecraft:golden_helmet");
        f("suspicious_stew", "minecraft:mushroom_stew"); f("target", "minecraft:arrow"); f("honey_bottle", "minecraft:potion");
        f("cod", "minecraft:fish:0"); f("salmon", "minecraft:fish:1"); f("tropical_fish", "minecraft:fish:2"); f("pufferfish", "minecraft:fish:3");
        f("cooked_cod", "minecraft:cooked_fish:0"); f("cooked_salmon", "minecraft:cooked_fish:1");
        f("sweet_berries", "minecraft:apple"); f("glow_berries", "minecraft:apple"); f("scaffolding", "minecraft:ladder");
        f("smithing_table", "minecraft:crafting_table"); f("blast_furnace", "minecraft:furnace"); f("smoker", "minecraft:furnace");
        f("composter", "minecraft:cauldron"); f("barrel", "minecraft:chest"); f("bell", "minecraft:gold_block");
        f("lantern", "minecraft:torch"); f("campfire", "minecraft:torch"); f("honeycomb", "minecraft:sugar");
        f("wheat_seeds", "minecraft:wheat_seeds"); f("beetroot_seeds", "minecraft:beetroot_seeds");
        f("player_head", "minecraft:skull:3"); f("zombie_head", "minecraft:skull:2"); f("skeleton_skull", "minecraft:skull:0");
        f("wither_skeleton_skull", "minecraft:skull:1"); f("creeper_head", "minecraft:skull:4"); f("dragon_head", "minecraft:skull:5");
        f("firework_rocket", "minecraft:fireworks"); f("experience_bottle", "minecraft:experience_bottle");
        for (String m : new String[]{"coal", "iron", "gold", "redstone", "lapis", "diamond", "emerald", "copper"})
            f("deepslate_" + m + "_ore", "");
        for (String m : new String[]{"deepslate", "cobbled_deepslate", "tuff", "calcite", "mud", "muddy_mangrove_roots", "cherry_log",
                "mangrove_log", "crimson_stem", "warped_stem", "bee_nest", "beehive", "nether_gold_ore", "warden", "sculk"})
            f(m, "");

        ENTITY.put("minecraft:zombified_piglin", "minecraft:zombie_pigman");
        ENTITY.put("minecraft:snow_golem", "minecraft:snowman");
        ENTITY.put("minecraft:iron_golem", "minecraft:villager_golem");
        ENTITY.put("minecraft:evoker", "minecraft:evocation_illager");
        ENTITY.put("minecraft:vindicator", "minecraft:vindication_illager");
        ENTITY.put("minecraft:illusioner", "minecraft:illusion_illager");
        ENTITY.put("minecraft:mooshroom", "minecraft:mooshroom");
        ENTITY.put("minecraft:ocelot", "minecraft:ocelot");
        ENTITY.put("minecraft:ender_dragon", "minecraft:ender_dragon");

        resetTags();
    }

    /** built-in 1.12 meanings of the common modern tags; pack tag files add to these */
    public static void resetTags() {
        BLOCK_TAGS.clear(); ITEM_TAGS.clear(); ENTITY_TAGS.clear();
        List<String> ores = Arrays.asList("ore:ore*", "minecraft:coal_ore", "minecraft:iron_ore", "minecraft:gold_ore", "minecraft:diamond_ore",
                "minecraft:emerald_ore", "minecraft:lapis_ore", "minecraft:redstone_ore", "minecraft:lit_redstone_ore", "minecraft:quartz_ore");
        for (String t : new String[]{"c:ores", "forge:ores", "minecraft:ores", "ores"}) { BLOCK_TAGS.put(t, ores); ITEM_TAGS.put(t, ores); }
        List<String> stoneOres = Arrays.asList("minecraft:coal_ore", "minecraft:iron_ore", "minecraft:gold_ore", "minecraft:lapis_ore",
                "minecraft:redstone_ore", "minecraft:lit_redstone_ore", "ore:oreCopper", "ore:oreTin", "ore:oreLead", "ore:oreSilver",
                "ore:oreNickel", "ore:oreAluminum", "ore:oreUranium", "ore:oreOsmium", "ore:oreZinc");
        List<String> deepOres = Arrays.asList("minecraft:diamond_ore", "minecraft:emerald_ore", "ore:oreDiamond", "ore:oreEmerald",
                "ore:oreRuby", "ore:oreSapphire", "ore:orePlatinum", "ore:oreIridium");
        List<String> netherOres = Arrays.asList("minecraft:quartz_ore", "ore:oreQuartz", "ore:oreNether*");
        for (String ns : new String[]{"c", "forge"}) {
            BLOCK_TAGS.put(ns + ":ores_in_ground/stone", stoneOres);
            BLOCK_TAGS.put(ns + ":ores_in_ground/deepslate", deepOres);
            BLOCK_TAGS.put(ns + ":ores_in_ground/netherrack", netherOres);
        }
        List<String> logs = Arrays.asList("minecraft:log", "minecraft:log2", "ore:logWood");
        for (String t : new String[]{"logs", "minecraft:logs", "logs_that_burn", "minecraft:logs_that_burn", "c:logs", "forge:logs"}) { BLOCK_TAGS.put(t, logs); ITEM_TAGS.put(t, logs); }
        List<String> crops = Arrays.asList("class:crops", "minecraft:wheat", "minecraft:carrots", "minecraft:potatoes", "minecraft:beetroots", "minecraft:nether_wart", "minecraft:cocoa");
        for (String t : new String[]{"crops", "minecraft:crops", "c:crops"}) BLOCK_TAGS.put(t, crops);
        List<String> stone = Arrays.asList("minecraft:stone", "minecraft:cobblestone", "ore:stone");
        for (String t : new String[]{"base_stone_overworld", "minecraft:base_stone_overworld", "stone_ore_replaceables", "minecraft:stone_ore_replaceables"}) BLOCK_TAGS.put(t, stone);
        List<String> leaves = Arrays.asList("minecraft:leaves", "minecraft:leaves2", "ore:treeLeaves");
        for (String t : new String[]{"leaves", "minecraft:leaves"}) BLOCK_TAGS.put(t, leaves);
        List<String> dirt = Arrays.asList("minecraft:dirt", "minecraft:grass", "minecraft:mycelium", "minecraft:farmland", "minecraft:grass_path");
        for (String t : new String[]{"dirt", "minecraft:dirt", "minecraft:mineable/shovel"}) BLOCK_TAGS.put(t, dirt);
        List<String> fish = Arrays.asList("minecraft:fish", "minecraft:cooked_fish", "ore:listAllfishraw", "ore:listAllfishcooked");
        for (String t : new String[]{"fishes", "minecraft:fishes", "c:foods/raw_fish", "c:fishes", "forge:fishes"}) ITEM_TAGS.put(t, fish);
        List<String> bosses = Arrays.asList("minecraft:wither", "minecraft:ender_dragon");
        for (String t : new String[]{"c:bosses", "forge:bosses", "bosses"}) ENTITY_TAGS.put(t, bosses);
    }

    public static void addTag(Map<String, List<String>> map, String id, List<String> entries, boolean replace) {
        List<String> l = replace ? new ArrayList<>() : new ArrayList<>(map.getOrDefault(id, Collections.emptyList()));
        l.addAll(entries);
        map.put(id, l);
    }

    private static String ns(String id) { return id.indexOf(':') < 0 ? "minecraft:" + id : id; }

    /** "oak_log" -> "minecraft:log:0", unknown names returned namespaced as-is */
    public static String flat(String id) {
        String n = ns(id.trim());
        String m = FLAT.get(n);
        return m != null ? m : n;
    }

    public static String entity(String id) {
        String n = ns(id.trim());
        return ENTITY.getOrDefault(n, n);
    }

    // ---------------------------------------------------------------- items

    /** resolve "ns:id[:meta]" / "ore:x" / "#tag" / modern names to a display/give stack (EMPTY if none) */
    public static ItemStack stack(String id) {
        if (id == null || id.isEmpty()) return ItemStack.EMPTY;
        if (id.startsWith("#")) {
            List<String> l = lookupTag(ITEM_TAGS, id.substring(1));
            if (l == null) l = lookupTag(BLOCK_TAGS, id.substring(1));
            if (l != null) for (String e : l) { ItemStack s = stack(e); if (!s.isEmpty()) return s; }
            return ItemStack.EMPTY;
        }
        if (id.startsWith("ore:")) {
            String o = id.substring(4);
            if (o.endsWith("*")) {
                String pre = o.substring(0, o.length() - 1);
                for (String name : OreDictionary.getOreNames()) if (name.startsWith(pre)) {
                    List<ItemStack> l = OreDictionary.getOres(name, false);
                    if (!l.isEmpty()) return fix(l.get(0));
                }
                return ItemStack.EMPTY;
            }
            List<ItemStack> l = OreDictionary.doesOreNameExist(o) ? OreDictionary.getOres(o, false) : Collections.<ItemStack>emptyList();
            return l.isEmpty() ? ItemStack.EMPTY : fix(l.get(0));
        }
        if (id.startsWith("class:")) return id.equals("class:crops") ? new ItemStack(Items.WHEAT) : ItemStack.EMPTY;
        String f = flat(id);
        if (f.isEmpty()) return ItemStack.EMPTY;
        if (!f.equals(ns(id))) return stack(f);
        String[] p = f.split(":");
        int meta = 0;
        String rl = p[0] + ":" + (p.length > 1 ? p[1] : "");
        if (p.length > 2) try { meta = Integer.parseInt(p[2]); } catch (NumberFormatException ignored) {}
        Item it = ForgeRegistries.ITEMS.getValue(new ResourceLocation(rl));
        if (it == null || it == Items.AIR) {
            Block b = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(rl));
            if (b != null && b != net.minecraft.init.Blocks.AIR) it = Item.getItemFromBlock(b);
        }
        return it == null || it == Items.AIR ? ItemStack.EMPTY : new ItemStack(it, 1, meta);
    }

    private static ItemStack fix(ItemStack s) {
        s = s.copy();
        if (s.getMetadata() == OreDictionary.WILDCARD_VALUE) s.setItemDamage(0);
        return s;
    }

    private static List<String> lookupTag(Map<String, List<String>> map, String t) {
        List<String> l = map.get(t);
        if (l == null && t.startsWith("minecraft:")) l = map.get(t.substring(10));
        if (l == null && !t.contains(":")) l = map.get("minecraft:" + t);
        return l;
    }

    public static boolean itemMatches(String entry, ItemStack s) { return itemMatches(entry, s, 0); }

    private static boolean itemMatches(String entry, ItemStack s, int depth) {
        if (s == null || s.isEmpty() || depth > 8) return false;
        if (entry.startsWith("#")) {
            List<String> l = lookupTag(ITEM_TAGS, entry.substring(1));
            if (l == null) l = lookupTag(BLOCK_TAGS, entry.substring(1));
            if (l == null) return tagByClass(entry.substring(1), s);
            for (String e : l) if (itemMatches(e, s, depth + 1)) return true;
            return false;
        }
        if (entry.startsWith("ore:")) return oreMatches(entry.substring(4), s);
        if (entry.startsWith("class:")) return entry.equals("class:crops") && s.getItem() instanceof ItemSeeds;
        String f = flat(entry);
        if (f.isEmpty()) return false;
        if (f.startsWith("ore:") || f.startsWith("#")) return itemMatches(f, s, depth + 1);
        String[] p = f.split(":");
        ResourceLocation rl = s.getItem().getRegistryName();
        if (rl == null || !rl.toString().equals(p[0] + ":" + p[1])) return false;
        return p.length < 3 || p[2].equals(String.valueOf(s.getMetadata()));
    }

    /** a few modern item tags that are really "item class" tests */
    private static boolean tagByClass(String tag, ItemStack s) {
        String t = tag.replace("minecraft:", "").replace("c:", "").replace("forge:", "");
        Item i = s.getItem();
        switch (t) {
            case "swords": case "tools/swords": return i instanceof ItemSword;
            case "axes": case "tools/axes": return i instanceof ItemAxe || i.getToolClasses(s).contains("axe");
            case "pickaxes": case "tools/pickaxes": return i instanceof ItemPickaxe || i.getToolClasses(s).contains("pickaxe");
            case "shovels": case "tools/shovels": return i instanceof ItemSpade || i.getToolClasses(s).contains("shovel");
            case "hoes": case "tools/hoes": return i instanceof ItemHoe;
            case "bows": case "tools/bows": return i instanceof ItemBow;
            case "arrows": return i instanceof ItemArrow;
            case "foods": return i instanceof ItemFood;
            default: return false;
        }
    }

    private static boolean oreMatches(String o, ItemStack s) {
        boolean pre = o.endsWith("*");
        String p = pre ? o.substring(0, o.length() - 1) : o;
        for (int id : OreDictionary.getOreIDs(s)) {
            String n = OreDictionary.getOreName(id);
            if (pre ? n.startsWith(p) : n.equals(p)) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- blocks

    public static boolean blockMatches(String entry, IBlockState st) { return blockMatches(entry, st, 0); }

    @SuppressWarnings("deprecation")
    private static boolean blockMatches(String entry, IBlockState st, int depth) {
        if (st == null || depth > 8) return false;
        Block b = st.getBlock();
        if (entry.startsWith("#")) {
            List<String> l = lookupTag(BLOCK_TAGS, entry.substring(1));
            if (l == null) return false;
            for (String e : l) if (blockMatches(e, st, depth + 1)) return true;
            return false;
        }
        if (entry.startsWith("class:")) return entry.equals("class:crops") && b instanceof BlockCrops;
        if (entry.startsWith("ore:")) {
            Item it = Item.getItemFromBlock(b);
            if (it == Items.AIR) return false;
            return oreMatches(entry.substring(4), new ItemStack(it, 1, b.damageDropped(st)));
        }
        String f = flat(entry);
        if (f.isEmpty()) return false;
        if (f.startsWith("ore:") || f.startsWith("#")) return blockMatches(f, st, depth + 1);
        String[] p = f.split(":");
        ResourceLocation rl = b.getRegistryName();
        if (rl == null || !rl.toString().equals(p[0] + ":" + p[1])) return false;
        return p.length < 3 || p[2].equals(String.valueOf(b.getMetaFromState(st)));
    }

    // ---------------------------------------------------------------- entities

    public static String entityId(Entity e) {
        if (e instanceof net.minecraft.entity.player.EntityPlayer) return "minecraft:player";
        ResourceLocation rl = EntityList.getKey(e);
        return rl == null ? "" : rl.toString();
    }

    public static boolean entityMatches(String entry, String id) {
        if (entry.startsWith("#")) {
            List<String> l = lookupTag(ENTITY_TAGS, entry.substring(1));
            if (l == null) return false;
            for (String e : l) if (!e.startsWith("#") && entityMatches(e, id)) return true;
            return false;
        }
        return entity(entry).equals(id);
    }

    /** 1.12 potion registry name for a modern effect id */
    public static net.minecraft.potion.Potion potion(String id) {
        if (id == null) return null;
        String n = ns(id);
        if (n.equals("minecraft:darkness")) n = "minecraft:blindness";
        return ForgeRegistries.POTIONS.getValue(new ResourceLocation(n));
    }
}
