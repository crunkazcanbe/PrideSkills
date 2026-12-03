package com.pride.prideskills.server;

import com.google.gson.JsonObject;
import com.pride.prideskills.data.Json;
import com.pride.prideskills.data.Progress;
import com.pride.prideskills.data.SkillTree;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.*;
import net.minecraft.entity.player.EntityPlayer;

import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Player attributes: the vanilla/Forge ones plus our own "prideskills.*" ones (what Pufferfish's Attributes calls
 * puffish_attributes:*). Skill rewards are plain AttributeModifiers, so they stack with gear, sync to the client and
 * show in any attribute viewer. Our attributes are read by {@link BonusEvents}.
 */
public final class Attrs {
    private Attrs() {}

    public static final String MOD_NAME = "PrideSkills";
    public static final LinkedHashMap<String, IAttribute> CUSTOM = new LinkedHashMap<>();
    /** what each custom attribute does, for tooltips / the bonuses page */
    public static final Map<String, String> LABEL = new HashMap<>();
    /** true: base 1, shown as a percentage; false: base 0, shown as a plain number or chance */
    public static final Map<String, Boolean> PERCENT = new HashMap<>();

    private static void add(String name, double base, double max, String label) {
        CUSTOM.put(name, new RangedAttribute(null, "prideskills." + name, base, base == 1 ? 0 : -max, max).setDescription(label).setShouldWatch(true));
        LABEL.put(name, label);
        PERCENT.put(name, base == 1);
    }

    static {
        add("melee_damage", 1, 100, "Melee Damage");
        add("ranged_damage", 1, 100, "Ranged Damage");
        add("magic_damage", 1, 100, "Magic Damage");
        add("tamed_damage", 1, 100, "Pet Damage");
        add("resistance", 1, 100, "Damage Resistance");
        add("melee_resistance", 1, 100, "Melee Resistance");
        add("ranged_resistance", 1, 100, "Ranged Resistance");
        add("magic_resistance", 1, 100, "Magic Resistance");
        add("fire_resistance", 1, 100, "Fire Resistance");
        add("fall_resistance", 1, 100, "Fall Resistance");
        add("explosion_resistance", 1, 100, "Explosion Resistance");
        add("tamed_resistance", 1, 100, "Pet Resistance");
        add("healing", 1, 100, "Healing");
        add("mining_speed", 1, 100, "Mining Speed");
        add("pickaxe_speed", 1, 100, "Pickaxe Speed");
        add("axe_speed", 1, 100, "Axe Speed");
        add("shovel_speed", 1, 100, "Shovel Speed");
        add("hoe_speed", 1, 100, "Hoe Speed");
        add("sword_speed", 1, 100, "Sword Mining Speed");
        add("jump", 1, 100, "Jump Strength");
        add("sprinting_speed", 1, 100, "Sprinting Speed");
        add("knockback", 1, 100, "Knockback");
        add("experience", 1, 100, "Experience Gain");
        add("bow_projectile_speed", 1, 100, "Bow Arrow Speed");
        add("crossbow_projectile_speed", 1, 100, "Crossbow Arrow Speed");
        add("repair_cost", 1, 100, "Anvil Cost");
        add("stamina", 1, 100, "Stamina");
        add("fortune", 0, 100, "Fortune");
        add("crop_yield", 0, 100, "Bonus Crop Chance");
        add("log_yield", 0, 100, "Bonus Log Chance");
        add("armor_shred", 0, 100, "Armor Shred");
        add("stealth", 0, 1, "Stealth");
        add("lifesteal", 0, 1, "Lifesteal");
        add("crit_chance", 0, 1, "Critical Chance");
        add("crit_damage", 0, 100, "Critical Damage");
        add("dodge", 0, 0.8, "Dodge Chance");
        add("thorns", 0, 100, "Thorns");
        add("regeneration", 0, 100, "Regeneration (HP / 5 s)");
        add("hunger_regen", 0, 100, "Food Restore (per 30 s)");
        add("fishing_luck", 0, 100, "Fishing Luck");
        add("breeding_twins", 0, 1, "Twin Births");
        add("smelting_bonus", 0, 1, "Bonus Smelt Chance");
        add("crafting_refund", 0, 1, "Craft Refund Chance");
        add("enchant_discount", 0, 30, "Enchanting Discount (levels)");
        add("potion_duration", 1, 100, "Potion Duration");
        add("night_vision", 0, 1, "Dark Sight");
        add("water_breathing", 0, 1, "Gills");
    }

    private static final Map<String, String> VANILLA = new HashMap<>();
    static {
        String[][] v = {{"max_health", "generic.maxHealth"}, {"movement_speed", "generic.movementSpeed"}, {"attack_damage", "generic.attackDamage"},
                {"attack_speed", "generic.attackSpeed"}, {"armor", "generic.armor"}, {"armor_toughness", "generic.armorToughness"},
                {"luck", "generic.luck"}, {"knockback_resistance", "generic.knockbackResistance"}, {"follow_range", "generic.followRange"},
                {"reach", "generic.reachDistance"}, {"reach_distance", "generic.reachDistance"}, {"block_interaction_range", "generic.reachDistance"},
                {"entity_interaction_range", "generic.reachDistance"}, {"swim_speed", "forge.swimSpeed"}, {"attack_knockback", "prideskills.knockback"}};
        for (String[] p : v) VANILLA.put(p[0], p[1]);
    }

    public static void register(EntityPlayer p) {
        AbstractAttributeMap m = p.getAttributeMap();
        for (IAttribute a : CUSTOM.values()) if (m.getAttributeInstance(a) == null) m.registerAttribute(a);
    }

    /** pack attribute id -> the attribute's 1.12 name ("generic.maxHealth", "prideskills.melee_damage", or unchanged) */
    public static String resolveName(String id) {
        if (id == null) return "";
        String n = id.trim();
        for (String pre : new String[]{"puffish_attributes:", "puffish_skills:", "prideskills:", "minecraft:", "forge:", "player.", "generic.", "prideskills."}) {
            if (n.startsWith(pre)) n = n.substring(pre.length());
        }
        if (n.startsWith("player.")) n = n.substring(7);
        if (CUSTOM.containsKey(n)) return "prideskills." + n;
        String v = VANILLA.get(n);
        if (v != null) return v;
        String camel = n;
        if (n.contains("_")) {
            StringBuilder sb = new StringBuilder();
            boolean up = false;
            for (char ch : n.toCharArray()) { if (ch == '_') { up = true; continue; } sb.append(up ? Character.toUpperCase(ch) : ch); up = false; }
            camel = "generic." + sb;
        }
        return camel.equals(n) ? id : camel;
    }

    public static IAttributeInstance instance(EntityLivingBase e, String id) {
        String n = resolveName(id);
        IAttributeInstance i = e.getAttributeMap().getAttributeInstanceByName(n);
        if (i == null) i = e.getAttributeMap().getAttributeInstanceByName(id);
        return i;
    }

    public static double get(EntityLivingBase e, String custom) {
        IAttribute a = CUSTOM.get(custom);
        if (a == null) return 0;
        IAttributeInstance i = e.getAttributeMap().getAttributeInstance(a);
        return i == null ? a.getDefaultValue() : i.getAttributeValue();
    }

    public static int op(String s) {
        if (s == null) return 0;
        switch (s.toLowerCase(Locale.ROOT)) {
            case "multiply_base": case "add_multiplied_base": case "1": return 1;
            case "multiply_total": case "add_multiplied_total": case "2": return 2;
            default: return 0;
        }
    }

    static UUID uuid(String cat, String skill, int i) {
        return UUID.nameUUIDFromBytes(("prideskills:" + cat + "/" + skill + "/" + i).getBytes(StandardCharsets.UTF_8));
    }

    /** remove every skill modifier and re-add the ones the player has now */
    public static void apply(EntityPlayer p, Progress prog) {
        register(p);
        float hpBefore = p.getHealth();
        for (IAttributeInstance inst : p.getAttributeMap().getAllAttributes()) {
            for (AttributeModifier m : new ArrayList<>(inst.getModifiers())) if (MOD_NAME.equals(m.getName())) inst.removeModifier(m);
        }
        for (SkillTree.Category c : SkillTree.CATEGORIES.values()) {
            if (!prog.open(c)) continue;
            Progress.Cat pc = prog.cats.get(c.id);
            if (pc == null) continue;
            for (String sid : pc.skills) {
                SkillTree.Skill s = c.skills.get(sid);
                if (s == null) continue;
                List<SkillTree.Reward> rw = c.def(s).rewards;
                for (int i = 0; i < rw.size(); i++) {
                    SkillTree.Reward r = rw.get(i);
                    if (!r.kind().equals("attribute")) continue;
                    JsonObject d = r.data;
                    IAttributeInstance inst = instance(p, Json.str(d, "attribute", ""));
                    if (inst == null) continue;
                    UUID u = uuid(c.id, sid, i);
                    if (inst.getModifier(u) != null) inst.removeModifier(u);
                    inst.applyModifier(new AttributeModifier(u, MOD_NAME, Json.num(d, "value", 0), op(Json.str(d, "operation", "addition"))));
                }
            }
        }
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
        else if (hpBefore > p.getHealth()) p.setHealth(Math.min(hpBefore, p.getMaxHealth()));
    }

    static IAttributeInstance speed(EntityPlayer p) { return p.getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED); }
}
