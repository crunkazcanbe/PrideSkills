package com.pride.prideskills.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.pride.prideskills.PSConfig;
import com.pride.prideskills.PrideSkills;
import com.pride.prideskills.data.*;
import com.pride.prideskills.net.Net;
import net.minecraft.command.CommandSenderWrapper;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

import java.io.File;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Server-side brain: player progress storage, experience, unlocking, respec, rewards, syncing. */
public final class SkillServer {
    private SkillServer() {}

    static final String TAG = "PrideSkills";
    private static final WeakHashMap<EntityPlayer, Progress> CACHE = new WeakHashMap<>();
    private static final Set<EntityPlayerMP> DIRTY = Collections.newSetFromMap(new WeakHashMap<>());
    private static final WeakHashMap<EntityPlayerMP, Map<String, Float>> PENDING_XP = new WeakHashMap<>();
    private static final Map<String, long[]> FARM = new HashMap<>();
    /** item entry -> skills (cat, skill, title) that unlock its use */
    static final Map<String, List<String[]>> ITEM_LOCKS = new LinkedHashMap<>();
    private static String defsJson = "{\"categories\":[]}";
    public static PackLoader.Result lastLoad;
    /** /prideskills debug: log every experience calculation */
    public static boolean debug;

    // ------------------------------------------------------------------ storage

    public static Progress get(EntityPlayer p) {
        Progress pr = CACHE.get(p);
        if (pr == null) {
            NBTTagCompound per = p.getEntityData().getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
            pr = Progress.fromNBT(per.getCompoundTag(TAG));
            CACHE.put(p, pr);
        }
        pr.bonusPoints = PSConfig.general.bonusStartingPoints;
        return pr;
    }

    public static void save(EntityPlayer p, Progress pr) {
        NBTTagCompound data = p.getEntityData();
        NBTTagCompound per = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        per.setTag(TAG, pr.toNBT());
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, per);
        if (p instanceof EntityPlayerMP) DIRTY.add((EntityPlayerMP) p);
    }

    static void forget(EntityPlayer p) { CACHE.remove(p); }

    // ------------------------------------------------------------------ loading

    public static PackLoader.Result reload(MinecraftServer server) {
        File cfg = new File(Loader.instance().getConfigDir(), "prideskills");
        File world = server == null ? null : server.getWorld(0).getSaveHandler().getWorldDirectory();
        PackLoader.Result r = PackLoader.load(cfg, world);
        LinkedHashMap<String, SkillTree.Category> cats = new LinkedHashMap<>();
        JsonArray arr = new JsonArray();
        for (JsonObject b : r.bundles) {
            try {
                SkillTree.Category c = new SkillTree.Category(b);
                cats.put(c.id, c);
                arr.add(b);
            } catch (Exception ex) { r.errors.add(Json.str(b, "id", "?") + ": " + ex); }
        }
        SkillTree.CATEGORIES = cats;
        ITEM_LOCKS.clear();
        for (SkillTree.Category c : cats.values())
            for (SkillTree.Skill s : c.skills.values())
                for (SkillTree.Reward rw : c.def(s).rewards) {
                    String k = rw.kind();
                    if (!k.equals("item_use") && !k.equals("unlock_items") && !k.equals("lock_items")) continue;
                    JsonArray items = Json.arr(rw.data, "items");
                    if (items == null && rw.data.has("item")) { items = new JsonArray(); items.add(rw.data.get("item")); }
                    if (items != null) for (JsonElement e : items)
                        ITEM_LOCKS.computeIfAbsent(e.getAsString(), x -> new ArrayList<>()).add(new String[]{c.id, s.id, c.def(s).title + " (" + c.title + ")"});
                }
        JsonObject root = new JsonObject();
        root.addProperty("bonusPoints", PSConfig.general.bonusStartingPoints);
        root.addProperty("allowRespec", PSConfig.general.allowRespec);
        root.addProperty("respecCost", PSConfig.general.respecLevelCost);
        root.add("categories", arr);
        JsonObject locks = new JsonObject();
        for (Map.Entry<String, List<String[]>> e : ITEM_LOCKS.entrySet()) locks.addProperty(e.getKey(), e.getValue().get(0)[2]);
        root.add("itemLocks", locks);
        defsJson = root.toString();
        lastLoad = r;
        int n = 0;
        for (SkillTree.Category c : cats.values()) n += c.skills.size();
        PrideSkills.LOG.info("[PrideSkills] loaded {} trees / {} skills from {} packs: {}", cats.size(), n, r.packs.size(), r.packs);
        for (String e : r.errors) PrideSkills.LOG.warn("[PrideSkills] pack problem: {}", e);
        if (server != null) for (EntityPlayerMP p : server.getPlayerList().getPlayers()) { refresh(p); sendAll(p); }
        return r;
    }

    // ------------------------------------------------------------------ sync

    public static void sendAll(EntityPlayerMP p) {
        Net.CH.sendTo(new Net.Defs(defsJson), p);
        Net.CH.sendTo(new Net.Prog(get(p).toNBT()), p);
    }

    /** rewards that are state, not one-shots: attribute modifiers + tags */
    public static void refresh(EntityPlayer p) {
        Progress pr = get(p);
        Attrs.apply(p, pr);
        for (SkillTree.Category c : SkillTree.CATEGORIES.values()) {
            Progress.Cat pc = pr.cats.get(c.id);
            if (pc == null || !pr.open(c)) continue;
            for (String sid : pc.skills) {
                SkillTree.Skill s = c.skills.get(sid);
                if (s != null) for (SkillTree.Reward r : c.def(s).rewards) if (r.kind().equals("tag")) p.addTag(Json.str(r.data, "tag", "skill"));
            }
        }
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCounter() % 4 == 0 && !DIRTY.isEmpty()) {
            for (EntityPlayerMP p : new ArrayList<>(DIRTY)) if (p.connection != null) Net.CH.sendTo(new Net.Prog(get(p).toNBT()), p);
            DIRTY.clear();
        }
        if (server.getTickCounter() % 10 == 0 && !PENDING_XP.isEmpty()) {
            for (Map.Entry<EntityPlayerMP, Map<String, Float>> e : new ArrayList<>(PENDING_XP.entrySet()))
                if (e.getKey().connection != null) for (Map.Entry<String, Float> x : e.getValue().entrySet())
                    Net.CH.sendTo(new Net.Pop(Net.Pop.XP, x.getKey(), x.getValue(), ""), e.getKey());
            PENDING_XP.clear();
        }
        if (server.getTickCounter() % 40 == 0) {
            for (EntityPlayerMP p : server.getPlayerList().getPlayers()) effectRewards(p);
            long now = System.currentTimeMillis();
            FARM.values().removeIf(v -> now > v[1]);
        }
    }

    private static void effectRewards(EntityPlayerMP p) {
        Progress pr = get(p);
        for (SkillTree.Category c : SkillTree.CATEGORIES.values()) {
            Progress.Cat pc = pr.cats.get(c.id);
            if (pc == null || pc.skills.isEmpty() || !pr.open(c)) continue;
            for (String sid : pc.skills) {
                SkillTree.Skill s = c.skills.get(sid);
                if (s == null) continue;
                for (SkillTree.Reward r : c.def(s).rewards) {
                    if (!r.kind().equals("effect")) continue;
                    Potion pot = Compat.potion(Json.str(r.data, "effect", ""));
                    if (pot == null) continue;
                    int amp = (int) Json.num(r.data, "amplifier", 0);
                    PotionEffect cur = p.getActivePotionEffect(pot);
                    if (cur == null || cur.getAmplifier() < amp || cur.getDuration() < 260)
                        p.addPotionEffect(new PotionEffect(pot, 400, amp, true, Json.bool(r.data, "particles", false)));
                }
            }
        }
    }

    // ------------------------------------------------------------------ experience

    private static String bare(String type) { return type.contains(":") ? type.substring(type.indexOf(':') + 1) : type; }

    public static void fire(EntityPlayer p, String type, Map<String, Object> ctx, BlockPos where) {
        if (!(p instanceof EntityPlayerMP) || p instanceof FakePlayer) return;
        if (p.isCreative() && !PSConfig.general.creativeEarnsExperience) return;
        if (SkillTree.CATEGORIES.isEmpty()) return;
        Progress pr = get(p);
        String t = bare(type);
        boolean changed = false;
        for (SkillTree.Category c : SkillTree.CATEGORIES.values()) {
            if (!pr.open(c)) continue;
            for (int i = 0; i < c.sources.size(); i++) {
                SkillTree.Source s = c.sources.get(i);
                if (!bare(s.type).equals(t)) continue;
                double xp;
                Map<String, Double> vars;
                try { vars = Ops.vars(s, ctx); xp = s.eval(vars); }
                catch (Exception ex) { if (debug) PrideSkills.LOG.warn("[PrideSkills] source error " + c.id + " " + s.type, ex); continue; }
                if (debug) PrideSkills.LOG.info("[PrideSkills] {} {} -> {} xp {}", c.id, s.type, xp, vars);
                if (!(xp > 0) || Double.isInfinite(xp)) continue;
                if (PSConfig.general.antiFarming && s.limitPerChunk > 0 && !farmOk(p, c.id + "#" + i, where, s)) continue;
                addXp((EntityPlayerMP) p, pr, c, xp * PSConfig.general.experienceMultiplier, false);
                changed = true;
            }
        }
        if (changed) save(p, pr);
    }

    private static boolean farmOk(EntityPlayer p, String key, BlockPos where, SkillTree.Source s) {
        BlockPos b = where == null ? p.getPosition() : where;
        String k = p.getUniqueID() + "|" + key + "|" + p.dimension + "|" + (b.getX() >> 4) + "," + (b.getZ() >> 4);
        long now = System.currentTimeMillis();
        long[] v = FARM.get(k);
        if (v == null || now > v[1]) { v = new long[]{0, now + (long) (Math.max(1, s.resetSeconds) * 1000)}; FARM.put(k, v); }
        return ++v[0] <= s.limitPerChunk;
    }

    public static void addXp(EntityPlayerMP p, Progress pr, SkillTree.Category c, double amount, boolean saveNow) {
        Progress.Cat pc = pr.cat(c.id);
        int before = (int) c.levelInfo(pc.xp)[0];
        pc.xp = Math.max(0, pc.xp + amount);
        int after = (int) c.levelInfo(pc.xp)[0];
        if (amount > 0) PENDING_XP.computeIfAbsent(p, k -> new HashMap<>()).merge(c.id, (float) amount, Float::sum);
        if (after > before)
            Net.CH.sendTo(new Net.Pop(Net.Pop.LEVEL, c.id, after, c.title + " reached level " + after + "  (+" + (after - before) + " point" + (after - before == 1 ? "" : "s") + ")"), p);
        if (saveNow) save(p, pr);
    }

    // ------------------------------------------------------------------ unlocking

    public static void onAction(EntityPlayerMP p, Net.Action a) {
        SkillTree.Category c = SkillTree.get(a.cat);
        switch (a.act) {
            case Net.Action.UNLOCK:
                if (c == null) return;
                String why = unlock(p, c, a.skill, false);
                if (why != null) Net.CH.sendTo(new Net.Pop(Net.Pop.TEXT, c.id, 0, why), p);
                break;
            case Net.Action.RESPEC:
                if (c == null) return;
                if (!PSConfig.general.allowRespec) { Net.CH.sendTo(new Net.Pop(Net.Pop.TEXT, c.id, 0, "Respec is turned off on this server"), p); return; }
                int cost = PSConfig.general.respecLevelCost;
                if (!p.isCreative() && cost > 0) {
                    if (p.experienceLevel < cost) { Net.CH.sendTo(new Net.Pop(Net.Pop.TEXT, c.id, 0, "Respec costs " + cost + " XP levels"), p); return; }
                    p.addExperienceLevel(-cost);
                }
                int n = respec(p, c);
                Net.CH.sendTo(new Net.Pop(Net.Pop.TEXT, c.id, 0, "Reset " + c.title + ": " + n + " skill" + (n == 1 ? "" : "s") + " refunded"), p);
                break;
            default:
                sendAll(p);
        }
    }

    /** null = done, else why not */
    public static String unlock(EntityPlayerMP p, SkillTree.Category c, String skill, boolean force) {
        Progress pr = get(p);
        SkillTree.Skill s = c.skills.get(skill);
        if (s == null) return "No such skill";
        if (pr.has(c, skill)) return "Already unlocked";
        if (!force) { String why = pr.whyNot(c, skill); if (why != null) return why; }
        pr.cat(c.id).skills.add(skill);
        save(p, pr);
        Attrs.apply(p, pr);
        SkillTree.Def d = c.def(s);
        for (SkillTree.Reward r : d.rewards) {
            switch (r.kind()) {
                case "command":
                    String cmd = Json.str(r.data, "unlock_command", Json.str(r.data, "command", ""));
                    if (!cmd.isEmpty()) runCommand(p, cmd);
                    break;
                case "tag": p.addTag(Json.str(r.data, "tag", "skill")); break;
                case "effect": effectRewards(p); break;
                default:
            }
        }
        Net.CH.sendTo(new Net.Pop(Net.Pop.UNLOCK, c.id, 0, skill), p);
        return null;
    }

    public static boolean lock(EntityPlayerMP p, SkillTree.Category c, String skill) {
        Progress pr = get(p);
        if (!pr.cat(c.id).skills.remove(skill)) return false;
        onLocked(p, c, skill);
        save(p, pr);
        Attrs.apply(p, pr);
        return true;
    }

    private static void onLocked(EntityPlayerMP p, SkillTree.Category c, String skill) {
        SkillTree.Skill s = c.skills.get(skill);
        if (s == null) return;
        for (SkillTree.Reward r : c.def(s).rewards) {
            if (r.kind().equals("command")) { String cmd = Json.str(r.data, "lock_command", ""); if (!cmd.isEmpty()) runCommand(p, cmd); }
            if (r.kind().equals("tag")) p.removeTag(Json.str(r.data, "tag", "skill"));
            if (r.kind().equals("effect")) { Potion pot = Compat.potion(Json.str(r.data, "effect", "")); if (pot != null) p.removePotionEffect(pot); }
        }
    }

    /** refund every skill of a tree, returns how many */
    public static int respec(EntityPlayerMP p, SkillTree.Category c) {
        Progress pr = get(p);
        Progress.Cat pc = pr.cat(c.id);
        List<String> had = new ArrayList<>(pc.skills);
        pc.skills.clear();
        for (String s : had) onLocked(p, c, s);
        save(p, pr);
        Attrs.apply(p, pr);
        return had.size();
    }

    // ------------------------------------------------------------------ items locked behind skills

    /** null = allowed, else the skill title that unlocks it */
    public static String lockedBy(EntityPlayer p, ItemStack st) {
        if (ITEM_LOCKS.isEmpty() || st.isEmpty() || p.isCreative()) return null;
        Progress pr = get(p);
        String need = null;
        for (Map.Entry<String, List<String[]>> e : ITEM_LOCKS.entrySet()) {
            if (!Compat.itemMatches(e.getKey(), st)) continue;
            for (String[] k : e.getValue()) {
                SkillTree.Category c = SkillTree.get(k[0]);
                if (c != null && pr.has(c, k[1])) return null;
                if (need == null) need = k[2];
            }
        }
        return need;
    }

    // ------------------------------------------------------------------ command rewards

    private static final Pattern GIVE = Pattern.compile("^give\\s+(\\S+)\\s+([#a-z0-9_:.\\-]+)(\\{.*}|\\[.*])?(?:\\s+(\\d+))?\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern POTION = Pattern.compile("(?:Potion:\\s*\\\\?\"?|potion:\\s*\\\\?\"?)(?:minecraft:)?([a-z_]+)");

    /** modern command syntax -> 1.12 where we can (give with components / potions, effect give) */
    public static String translate(String cmd) {
        String c = cmd.trim();
        if (c.startsWith("/")) c = c.substring(1);
        if (c.startsWith("effect give ")) c = "effect " + c.substring(12);
        Matcher m = GIVE.matcher(c);
        if (!m.matches()) return c;
        String sel = m.group(1), item = m.group(2), extra = m.group(3), count = m.group(4) == null ? "1" : m.group(4);
        ItemStack st = Compat.stack(item);
        if (st.isEmpty()) return null;
        String nbt = "";
        if (extra != null) {
            Matcher pm = POTION.matcher(extra);
            if (pm.find()) {
                String pot = pm.group(1);
                if (!ForgeRegistries.POTION_TYPES.containsKey(new ResourceLocation("minecraft", pot))) pot = pot.startsWith("long_") ? "long_regeneration" : "regeneration";
                nbt = " {Potion:\"minecraft:" + pot + "\"}";
            } else if (extra.startsWith("{")) nbt = " " + extra;
        }
        return "give " + sel + " " + st.getItem().getRegistryName() + " " + count + " " + st.getMetadata() + nbt;
    }

    public static void runCommand(EntityPlayerMP p, String cmd) {
        String c = translate(cmd);
        if (c == null) { PrideSkills.LOG.info("[PrideSkills] skipped reward command (item missing in 1.12): {}", cmd); return; }
        MinecraftServer s = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (s == null) return;
        CommandSenderWrapper w = CommandSenderWrapper.create(p).withPermissionLevel(PSConfig.general.commandPermissionLevel).withSendCommandFeedback(false);
        try { s.getCommandManager().executeCommand(w, c); }
        catch (Exception ex) { PrideSkills.LOG.warn("[PrideSkills] reward command failed: {} ({})", c, ex.toString()); }
    }
}
