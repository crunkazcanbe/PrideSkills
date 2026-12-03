package com.pride.prideskills.data;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

import java.util.*;

/** One player's progress in every tree, plus the pure rules (states, costs) shared by server and client. */
public final class Progress {
    public static final int LOCKED = 0, AVAILABLE = 1, UNLOCKED = 2, EXCLUDED = 3;

    public static final class Cat {
        public double xp;
        public int extra;
        /** 0 = category default, 1 = force unlocked, 2 = force locked */
        public byte unlock;
        public final LinkedHashSet<String> skills = new LinkedHashSet<>();
    }

    public final Map<String, Cat> cats = new HashMap<>();
    /** server-sent: config bonus points so the client shows the same numbers */
    public int bonusPoints;

    public Cat cat(String id) { return cats.computeIfAbsent(id, k -> new Cat()); }

    public static Progress fromNBT(NBTTagCompound t) {
        Progress p = new Progress();
        if (t == null) return p;
        for (String k : t.getKeySet()) {
            NBTTagCompound c = t.getCompoundTag(k);
            Cat x = p.cat(k);
            x.xp = c.getDouble("xp");
            x.extra = c.getInteger("extra");
            x.unlock = c.getByte("unlock");
            NBTTagList l = c.getTagList("skills", 8);
            for (int i = 0; i < l.tagCount(); i++) x.skills.add(l.getStringTagAt(i));
        }
        return p;
    }

    public NBTTagCompound toNBT() {
        NBTTagCompound t = new NBTTagCompound();
        for (Map.Entry<String, Cat> e : cats.entrySet()) {
            Cat x = e.getValue();
            if (x.xp == 0 && x.extra == 0 && x.unlock == 0 && x.skills.isEmpty()) continue;
            NBTTagCompound c = new NBTTagCompound();
            c.setDouble("xp", x.xp);
            c.setInteger("extra", x.extra);
            c.setByte("unlock", x.unlock);
            NBTTagList l = new NBTTagList();
            for (String s : x.skills) l.appendTag(new NBTTagString(s));
            c.setTag("skills", l);
            t.setTag(e.getKey(), c);
        }
        return t;
    }

    // ------------------------------------------------------------------ rules

    public boolean open(SkillTree.Category c) {
        Cat x = cats.get(c.id);
        byte u = x == null ? 0 : x.unlock;
        return u == 1 || (u == 0 && c.unlockedByDefault);
    }

    public int level(SkillTree.Category c) { Cat x = cats.get(c.id); return (int) c.levelInfo(x == null ? 0 : x.xp)[0]; }

    public int earned(SkillTree.Category c) { Cat x = cats.get(c.id); return level(c) + (x == null ? 0 : x.extra) + bonusPoints; }

    public int spent(SkillTree.Category c) { Cat x = cats.get(c.id); return x == null ? 0 : c.totalCostOf(x.skills); }

    public int available(SkillTree.Category c) { return earned(c) - spent(c); }

    public boolean has(SkillTree.Category c, String skill) { Cat x = cats.get(c.id); return x != null && x.skills.contains(skill); }

    public int state(SkillTree.Category c, String skill) {
        Cat x = cats.get(c.id);
        Set<String> u = x == null ? Collections.<String>emptySet() : x.skills;
        if (u.contains(skill)) return UNLOCKED;
        Set<String> ex = c.exclusive.get(skill);
        if (ex != null) for (String o : ex) if (u.contains(o)) return EXCLUDED;
        SkillTree.Skill s = c.skills.get(skill);
        if (s == null) return LOCKED;
        if (s.root) {
            if (c.exclusiveRoot) for (String o : u) { SkillTree.Skill os = c.skills.get(o); if (os != null && os.root) return EXCLUDED; }
            return AVAILABLE;
        }
        for (String o : u) { Set<String> n = c.next.get(o); if (n != null && n.contains(skill)) return AVAILABLE; }
        return LOCKED;
    }

    /** null = may unlock now, else a short reason */
    public String whyNot(SkillTree.Category c, String skill) {
        if (!open(c)) return "This tree is locked";
        int st = state(c, skill);
        if (st == UNLOCKED) return "Already unlocked";
        if (st == EXCLUDED) return "Blocked by a choice you made";
        if (st == LOCKED) return "Unlock a connected skill first";
        SkillTree.Skill s = c.skills.get(skill);
        SkillTree.Def d = c.def(s);
        if (spent(c) < d.requiredPoints) return "Spend " + d.requiredPoints + " points in this tree first (" + spent(c) + " spent)";
        for (String r : d.requiredSkills) if (!has(c, r)) return "Needs another skill first";
        if (available(c) < d.cost) return "Needs " + d.cost + " point" + (d.cost == 1 ? "" : "s") + " (" + Math.max(0, available(c)) + " available)";
        return null;
    }
}
