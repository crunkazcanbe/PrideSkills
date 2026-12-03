package com.pride.prideskills.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.pride.prideskills.data.Compat;
import com.pride.prideskills.data.Json;
import com.pride.prideskills.data.SkillTree;
import com.pride.prideskills.server.Attrs;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.util.text.TextFormatting;

import java.util.*;

/** Human text for rewards and experience sources (tooltips, the "How to earn" page). */
public final class Describe {
    private Describe() {}

    private static final Map<String, String> VANILLA = new HashMap<>();
    private static final Set<String> CHANCE = new HashSet<>(Arrays.asList("crit_chance", "dodge", "lifesteal", "breeding_twins", "smelting_bonus",
            "crafting_refund", "stealth", "crop_yield", "log_yield", "fishing_luck"));
    static {
        VANILLA.put("generic.maxHealth", "Max Health"); VANILLA.put("generic.movementSpeed", "Movement Speed");
        VANILLA.put("generic.attackDamage", "Attack Damage"); VANILLA.put("generic.attackSpeed", "Attack Speed");
        VANILLA.put("generic.armor", "Armor"); VANILLA.put("generic.armorToughness", "Armor Toughness");
        VANILLA.put("generic.luck", "Luck"); VANILLA.put("generic.knockbackResistance", "Knockback Resistance");
        VANILLA.put("generic.reachDistance", "Reach"); VANILLA.put("forge.swimSpeed", "Swim Speed"); VANILLA.put("generic.followRange", "Follow Range");
    }

    public static String attrLabel(String id) {
        String n = Attrs.resolveName(id);
        if (n.startsWith("prideskills.")) return Attrs.LABEL.getOrDefault(n.substring(12), n);
        return VANILLA.getOrDefault(n, n);
    }

    private static String num(double v) {
        if (Math.abs(v - Math.round(v)) < 1e-9) return String.valueOf(Math.round(v));
        String s = String.format(Locale.ROOT, "%.2f", v);
        return s.replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    public static String reward(SkillTree.Reward r) {
        switch (r.kind()) {
            case "attribute": {
                String id = Json.str(r.data, "attribute", "?");
                double v = Json.num(r.data, "value", 0);
                int op = Attrs.op(Json.str(r.data, "operation", "addition"));
                String n = Attrs.resolveName(id);
                String custom = n.startsWith("prideskills.") ? n.substring(12) : null;
                String label = attrLabel(id);
                boolean bad = v < 0;
                if (custom != null && custom.equals("repair_cost")) bad = !bad;
                if (custom != null && custom.equals("stealth")) bad = v < 0;
                String col = (bad ? TextFormatting.RED : TextFormatting.GREEN).toString();
                String sign = v >= 0 ? "+" : "-";
                double av = Math.abs(v);
                String unknown = custom == null && !VANILLA.containsKey(n) ? TextFormatting.DARK_GRAY + " (not in this pack)" : "";
                if (op != 0 || (custom != null && (Attrs.PERCENT.getOrDefault(custom, false) || CHANCE.contains(custom))))
                    return col + sign + num(av * 100) + "% " + label + unknown;
                if (n.equals("generic.maxHealth")) return col + sign + num(av) + " Max Health" + TextFormatting.GRAY + " (" + sign + num(av / 2) + " ❤)";
                return col + sign + num(av) + " " + label + unknown;
            }
            case "command": {
                String c = Json.str(r.data, "unlock_command", Json.str(r.data, "command", ""));
                if (c.startsWith("/")) c = c.substring(1);
                String[] p = c.split("\\s+");
                if (p.length >= 3 && p[0].equals("give")) {
                    String item = p[2].replaceAll("[\\[{].*$", "");
                    ItemStack s = Compat.stack(item);
                    String count = p[p.length - 1].matches("\\d+") ? p[p.length - 1] : "1";
                    return TextFormatting.AQUA + "✦ Gives " + count + " × " + (s.isEmpty() ? item : s.getDisplayName());
                }
                if (c.length() > 44) c = c.substring(0, 42) + "…";
                return TextFormatting.AQUA + "⚡ /" + c;
            }
            case "effect": {
                Potion pot = Compat.potion(Json.str(r.data, "effect", ""));
                int amp = (int) Json.num(r.data, "amplifier", 0);
                String name = pot == null ? Json.str(r.data, "effect", "?") : net.minecraft.client.resources.I18n.format(pot.getName());
                return TextFormatting.LIGHT_PURPLE + "Permanent " + name + (amp > 0 ? " " + (amp + 1) : "");
            }
            case "tag": return TextFormatting.GRAY + "Tag: " + Json.str(r.data, "tag", "");
            case "item_use": case "unlock_items": {
                JsonArray a = Json.arr(r.data, "items");
                List<String> names = new ArrayList<>();
                if (a != null) for (JsonElement e : a) { ItemStack s = Compat.stack(e.getAsString()); names.add(s.isEmpty() ? e.getAsString() : s.getDisplayName()); }
                return TextFormatting.GOLD + "✷ Unlocks use of: " + String.join(", ", names);
            }
            case "dummy": return null;
            default: return TextFormatting.DARK_GRAY + r.type;
        }
    }

    private static final Map<String, String> SRC = new LinkedHashMap<>();
    static {
        SRC.put("mine_block", "Mining blocks"); SRC.put("kill_entity", "Defeating mobs"); SRC.put("fish_item", "Fishing");
        SRC.put("enchant_item", "Enchanting"); SRC.put("craft_item", "Crafting"); SRC.put("eat_food", "Eating food");
        SRC.put("breed_animal", "Breeding animals"); SRC.put("take_damage", "Taking damage"); SRC.put("deal_damage", "Dealing damage");
        SRC.put("heal", "Healing"); SRC.put("smelt_item", "Smelting (taking items out of furnaces)"); SRC.put("place_block", "Placing blocks");
        SRC.put("travel", "Travelling"); SRC.put("discover_biome", "Discovering new biomes"); SRC.put("advancement", "Earning advancements");
        SRC.put("gain_experience", "Picking up experience orbs"); SRC.put("level_up", "Gaining vanilla XP levels"); SRC.put("sleep", "Sleeping through the night");
        SRC.put("tame_animal", "Taming animals"); SRC.put("drink_potion", "Drinking potions"); SRC.put("change_dimension", "Travelling between dimensions");
    }

    public static String sourceName(String type) {
        String t = type.contains(":") ? type.substring(type.indexOf(':') + 1) : type;
        return SRC.getOrDefault(t, t.replace('_', ' '));
    }

    public static String frame(String f) {
        switch (f) {
            case "challenge": return "❖ Challenge";
            case "goal": return "◆ Goal";
            default: return "■ Skill";
        }
    }
}
