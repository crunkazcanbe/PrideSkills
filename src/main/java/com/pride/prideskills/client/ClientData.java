package com.pride.prideskills.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.pride.prideskills.PrideSkills;
import com.pride.prideskills.data.Compat;
import com.pride.prideskills.data.Json;
import com.pride.prideskills.data.Progress;
import com.pride.prideskills.data.SkillTree;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import java.util.LinkedHashMap;
import java.util.Map;

/** What the client knows: the trees the server sent and this player's progress. */
public final class ClientData {
    private ClientData() {}

    public static LinkedHashMap<String, SkillTree.Category> CATS = new LinkedHashMap<>();
    public static Progress PROG = new Progress();
    public static int bonusPoints, respecCost;
    public static boolean allowRespec = true;
    public static final Map<String, String> ITEM_LOCKS = new LinkedHashMap<>();
    /** bumps on every change so screens can refresh cached things */
    public static int version;

    public static void onDefs(String json) {
        try {
            JsonObject o = Json.parse(json).getAsJsonObject();
            LinkedHashMap<String, SkillTree.Category> m = new LinkedHashMap<>();
            JsonArray a = Json.arr(o, "categories");
            if (a != null) for (JsonElement e : a) {
                try { SkillTree.Category c = new SkillTree.Category(e.getAsJsonObject()); m.put(c.id, c); }
                catch (Exception ex) { PrideSkills.LOG.warn("[PrideSkills] bad tree from server", ex); }
            }
            CATS = m;
            bonusPoints = (int) Json.num(o, "bonusPoints", 0);
            allowRespec = Json.bool(o, "allowRespec", true);
            respecCost = (int) Json.num(o, "respecCost", 0);
            ITEM_LOCKS.clear();
            JsonObject l = Json.obj(o, "itemLocks");
            if (l != null) for (Map.Entry<String, JsonElement> e : l.entrySet()) ITEM_LOCKS.put(e.getKey(), e.getValue().getAsString());
            PROG.bonusPoints = bonusPoints;
            version++;
        } catch (Exception ex) { PrideSkills.LOG.error("[PrideSkills] could not read trees from server", ex); }
    }

    public static void onProgress(NBTTagCompound t) {
        Progress p = Progress.fromNBT(t);
        p.bonusPoints = bonusPoints;
        PROG = p;
        version++;
    }

    /** title of the skill that unlocks this item, if the player lacks it (for tooltips) */
    public static String lockedBy(ItemStack s) {
        if (ITEM_LOCKS.isEmpty() || s.isEmpty()) return null;
        for (Map.Entry<String, String> e : ITEM_LOCKS.entrySet()) if (Compat.itemMatches(e.getKey(), s)) {
            String title = e.getValue();
            // unlocked? any skill in any tree whose item_use reward lists this entry
            for (SkillTree.Category c : CATS.values())
                for (SkillTree.Skill k : c.skills.values())
                    for (SkillTree.Reward r : c.def(k).rewards)
                        if ((r.kind().equals("item_use") || r.kind().equals("unlock_items")) && r.data.toString().contains("\"" + e.getKey() + "\"") && PROG.has(c, k.id)) return null;
            return title;
        }
        return null;
    }
}
