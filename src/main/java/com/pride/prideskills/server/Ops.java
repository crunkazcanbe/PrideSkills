package com.pride.prideskills.server;

import com.google.gson.JsonObject;
import com.pride.prideskills.data.Compat;
import com.pride.prideskills.data.Json;
import com.pride.prideskills.data.SkillTree;
import net.minecraft.block.BlockCrops;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.properties.PropertyInteger;
import net.minecraft.block.state.IBlockState;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs a variable's operation chain ("get_killed_living_entity" -> "get_max_health") over an event context.
 * Context keys are the op names without "get_": mined_block_state, tool_item_stack, killed_living_entity,
 * dropped_experience, weapon_item_stack, fished_item_stack, levels, crafted_item_stack, ...
 */
public final class Ops {
    private Ops() {}

    public static Map<String, Double> vars(SkillTree.Source src, Map<String, Object> ctx) {
        Map<String, Double> out = new HashMap<>();
        for (Map.Entry<String, Object> e : ctx.entrySet()) if (e.getValue() instanceof Number) out.put(e.getKey(), ((Number) e.getValue()).doubleValue());
        for (Map.Entry<String, List<SkillTree.Op>> v : src.vars.entrySet()) out.put(v.getKey(), num(run(v.getValue(), ctx)));
        return out;
    }

    static double num(Object o) {
        if (o == null) return 0;
        if (o instanceof Boolean) return (Boolean) o ? 1 : 0;
        if (o instanceof Number) return ((Number) o).doubleValue();
        if (o instanceof ItemStack) return ((ItemStack) o).isEmpty() ? 0 : ((ItemStack) o).getCount();
        return 1;
    }

    static Object run(List<SkillTree.Op> ops, Map<String, Object> ctx) {
        Object cur = null;
        for (SkillTree.Op op : ops) {
            try { cur = step(op, cur, ctx); } catch (Exception ex) { if (SkillServer.debug) com.pride.prideskills.PrideSkills.LOG.warn("[PrideSkills] op " + op.type + " failed", ex); return null; }
            if (cur == null) return null;
        }
        return cur;
    }

    private static Object step(SkillTree.Op op, Object cur, Map<String, Object> ctx) {
        String t = op.type.contains(":") ? op.type.substring(op.type.indexOf(':') + 1) : op.type;
        switch (t) {
            case "test": return test(op.data, cur);
            case "get_max_health": return cur instanceof EntityLivingBase ? (double) ((EntityLivingBase) cur).getMaxHealth() : null;
            case "get_health": return cur instanceof EntityLivingBase ? (double) ((EntityLivingBase) cur).getHealth() : null;
            case "get_type": return cur instanceof Entity ? Compat.entityId((Entity) cur) : null;
            case "get_count": return cur instanceof ItemStack ? (double) ((ItemStack) cur).getCount() : null;
            case "get_item": return cur instanceof ItemStack ? cur : null;
            case "get_block": return cur instanceof IBlockState ? cur : null;
            case "get_age": return cur instanceof IBlockState ? (double) age((IBlockState) cur)[0] : null;
            case "is_mature": case "get_mature": return cur instanceof IBlockState ? mature((IBlockState) cur) : null;
            case "get_armor": return cur instanceof EntityLivingBase ? (double) ((EntityLivingBase) cur).getTotalArmorValue() : null;
            default:
                if (t.startsWith("get_")) {
                    Object v = ctx.get(t.substring(4));
                    if (v == null && t.equals("get_attacked_living_entity")) v = ctx.get("damaged_living_entity");
                    return v;
                }
                return null;
        }
    }

    static int[] age(IBlockState st) {
        for (IProperty<?> p : st.getPropertyKeys())
            if (p instanceof PropertyInteger && p.getName().equals("age")) {
                PropertyInteger pi = (PropertyInteger) p;
                int max = 0;
                for (Integer i : pi.getAllowedValues()) max = Math.max(max, i);
                return new int[]{st.getValue(pi), max};
            }
        return new int[]{0, 0};
    }

    static boolean mature(IBlockState st) {
        if (st.getBlock() instanceof BlockCrops) return ((BlockCrops) st.getBlock()).isMaxAge(st);
        int[] a = age(st);
        return a[1] == 0 || a[0] >= a[1];
    }

    @SuppressWarnings("unchecked")
    private static Boolean test(JsonObject d, Object cur) {
        if (d == null) return cur != null;
        if (d.has("block")) {
            String b = Json.str(d, "block", "");
            if (cur instanceof IBlockState) return Compat.blockMatches(b, (IBlockState) cur);
            if (cur instanceof ItemStack) return Compat.itemMatches(b, (ItemStack) cur);
            return false;
        }
        if (d.has("item")) {
            String it = Json.str(d, "item", "");
            if (cur instanceof ItemStack && !Compat.itemMatches(it, (ItemStack) cur)) return false;
            if (!(cur instanceof ItemStack)) return false;
        }
        if (d.has("entity_type") || d.has("entity")) {
            String id = cur instanceof Entity ? Compat.entityId((Entity) cur) : cur instanceof String ? (String) cur : "";
            return Compat.entityMatches(Json.str(d, d.has("entity_type") ? "entity_type" : "entity", ""), id);
        }
        for (String k : new String[]{"biome", "advancement", "value"})
            if (d.has(k)) {
                String want = Json.str(d, k, "");
                if (!want.contains(":") && !k.equals("value")) want = "minecraft:" + want;
                return cur instanceof String && (cur.equals(want) || (want.endsWith("*") && ((String) cur).startsWith(want.substring(0, want.length() - 1))));
            }
        if (d.has("nbt")) return cur instanceof ItemStack && nbtMatches(Json.str(d, "nbt", "{}"), (ItemStack) cur);
        if (d.has("mature")) return cur instanceof IBlockState && mature((IBlockState) cur) == Json.bool(d, "mature", true);
        return d.has("item") || cur != null;
    }

    /** modern enchantment NBT ({Enchantments:[{id:"minecraft:silk_touch",lvl:1s}]}) is checked with real enchant levels */
    static boolean nbtMatches(String snbt, ItemStack s) {
        if (s.isEmpty()) return false;
        try {
            NBTTagCompound want = JsonToNBT.getTagFromJson(snbt);
            if (want.hasKey("Enchantments", 9) || want.hasKey("StoredEnchantments", 9)) {
                NBTTagList l = want.hasKey("Enchantments", 9) ? want.getTagList("Enchantments", 10) : want.getTagList("StoredEnchantments", 10);
                for (int i = 0; i < l.tagCount(); i++) {
                    NBTTagCompound e = l.getCompoundTagAt(i);
                    String id = e.getString("id");
                    Enchantment en = ForgeRegistries.ENCHANTMENTS.getValue(new ResourceLocation(id.contains(":") ? id : "minecraft:" + id));
                    if (en == null) return false;
                    int have = EnchantmentHelper.getEnchantmentLevel(en, s);
                    if (have <= 0 || (e.hasKey("lvl") && have != e.getInteger("lvl"))) return false;
                }
                want.removeTag("Enchantments");
                want.removeTag("StoredEnchantments");
                if (want.hasNoTags()) return true;
            }
            return NBTUtil.areNBTEquals(want, s.getTagCompound(), true);
        } catch (NBTException ex) { return false; }
    }
}
