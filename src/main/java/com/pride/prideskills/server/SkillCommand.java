package com.pride.prideskills.server;

import com.pride.prideskills.data.PackLoader;
import com.pride.prideskills.data.Progress;
import com.pride.prideskills.data.SkillTree;
import com.pride.prideskills.net.Net;
import net.minecraft.command.*;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;

import javax.annotation.Nullable;
import java.util.*;

/** /prideskills (aliases /skills, /puffish_skills) - op tools + "open" for everyone. */
public final class SkillCommand extends CommandBase {
    private static final List<String> SUBS = Arrays.asList("open", "list", "info", "reload", "points", "experience", "level", "skill", "category", "reset");

    @Override public String getName() { return "prideskills"; }
    @Override public List<String> getAliases() { return Arrays.asList("skills", "puffish_skills"); }
    @Override public int getRequiredPermissionLevel() { return 0; }
    @Override public boolean checkPermission(MinecraftServer server, ICommandSender sender) { return true; }

    @Override
    public String getUsage(ICommandSender s) {
        return "/prideskills open | list | info [player] [tree] | reload | points|experience <add|set> <player> <tree|*> <n> | level set <player> <tree|*> <n>"
                + " | skill <unlock|lock> <player> <tree> <skill|*> | category <unlock|lock|default|erase|reset> <player> <tree|*> | reset <player> [tree|*]";
    }

    private static void say(ICommandSender s, String msg) { s.sendMessage(new TextComponentString(msg)); }

    private static void op(MinecraftServer server, ICommandSender s) throws CommandException {
        if (!s.canUseCommand(2, "prideskills")) throw new CommandException("commands.generic.permission");
    }

    private static List<SkillTree.Category> cats(String arg) throws CommandException {
        if (arg.equals("*") || arg.equals("all")) return new ArrayList<>(SkillTree.CATEGORIES.values());
        SkillTree.Category c = SkillTree.find(arg);
        if (c == null) throw new CommandException("Unknown skill tree: " + arg + " (try /prideskills list)");
        return Collections.singletonList(c);
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender s, String[] a) throws CommandException {
        if (a.length == 0) throw new WrongUsageException(getUsage(s));
        switch (a[0]) {
            case "open": {
                EntityPlayerMP p = a.length > 1 ? getPlayer(server, s, a[1]) : getCommandSenderAsPlayer(s);
                if (p != s.getCommandSenderEntity()) op(server, s);
                SkillServer.sendAll(p);
                Net.CH.sendTo(new Net.Pop(Net.Pop.OPEN, a.length > 2 ? a[2] : "", 0, ""), p);
                return;
            }
            case "list": {
                for (SkillTree.Category c : SkillTree.CATEGORIES.values())
                    say(s, TextFormatting.GOLD + c.id + TextFormatting.GRAY + "  \"" + c.title + "\"  " + c.skills.size() + " skills, "
                            + c.sources.size() + " xp sources  [" + c.packTitle + "]");
                say(s, SkillTree.CATEGORIES.size() + " trees");
                return;
            }
            case "debug": {
                op(server, s);
                SkillServer.debug = !SkillServer.debug;
                say(s, "Pride Skills debug logging " + (SkillServer.debug ? "ON (see latest.log)" : "off"));
                return;
            }
            case "reload": {
                op(server, s);
                PackLoader.Result r = SkillServer.reload(server);
                say(s, TextFormatting.GREEN + "Reloaded " + r.bundles.size() + " trees from " + r.packs.size() + " packs" + (r.errors.isEmpty() ? "" : TextFormatting.RED + " (" + r.errors.size() + " problems, see log)"));
                for (String p : r.packs) say(s, TextFormatting.GRAY + "  " + p);
                return;
            }
            case "info": {
                EntityPlayerMP p = a.length > 1 ? getPlayer(server, s, a[1]) : getCommandSenderAsPlayer(s);
                Progress pr = SkillServer.get(p);
                for (SkillTree.Category c : a.length > 2 ? cats(a[2]) : new ArrayList<>(SkillTree.CATEGORIES.values())) {
                    Progress.Cat pc = pr.cats.get(c.id);
                    double[] li = c.levelInfo(pc == null ? 0 : pc.xp);
                    say(s, (pr.open(c) ? TextFormatting.GOLD : TextFormatting.DARK_GRAY) + c.title + TextFormatting.GRAY + " lv " + (int) li[0]
                            + " (" + String.format("%.1f/%.0f", li[1], li[2]) + " xp)  points " + pr.available(c) + "/" + pr.earned(c)
                            + "  skills " + (pc == null ? 0 : pc.skills.size()) + "/" + c.skills.size());
                }
                return;
            }
            case "points": case "experience": case "level": {
                op(server, s);
                if (a.length < 5) throw new WrongUsageException("/prideskills " + a[0] + " <add|set> <player> <tree|*> <amount>");
                EntityPlayerMP p = getPlayer(server, s, a[2]);
                double n = parseDouble(a[4]);
                Progress pr = SkillServer.get(p);
                for (SkillTree.Category c : cats(a[3])) {
                    Progress.Cat pc = pr.cat(c.id);
                    boolean set = a[1].equals("set");
                    if (a[0].equals("points")) pc.extra = (int) (set ? n : pc.extra + n);
                    else if (a[0].equals("experience")) {
                        if (set) pc.xp = Math.max(0, n); else SkillServer.addXp(p, pr, c, n, false);
                    } else {
                        int target = (int) (set ? n : pr.level(c) + n);
                        double total = 0;
                        for (int i = 0; i < Math.min(target, c.levelLimit); i++) total += c.xpForLevel(i);
                        pc.xp = total;
                    }
                }
                SkillServer.save(p, pr);
                say(s, TextFormatting.GREEN + "Done: " + a[0] + " " + a[1] + " " + a[4] + " for " + p.getName() + " in " + a[3]);
                return;
            }
            case "skill": {
                op(server, s);
                if (a.length < 5) throw new WrongUsageException("/prideskills skill <unlock|lock> <player> <tree> <skill|*>");
                EntityPlayerMP p = getPlayer(server, s, a[2]);
                SkillTree.Category c = cats(a[3]).get(0);
                List<String> ids = a[4].equals("*") ? new ArrayList<>(c.skills.keySet()) : Collections.singletonList(a[4]);
                int n = 0;
                for (String id : ids) {
                    if (a[1].equals("unlock")) { if (SkillServer.unlock(p, c, id, true) == null) n++; }
                    else if (SkillServer.lock(p, c, id)) n++;
                }
                say(s, TextFormatting.GREEN + (a[1].equals("unlock") ? "Unlocked " : "Locked ") + n + " skill(s) in " + c.title + " for " + p.getName());
                return;
            }
            case "category": {
                op(server, s);
                if (a.length < 4) throw new WrongUsageException("/prideskills category <unlock|lock|default|erase|reset> <player> <tree|*>");
                EntityPlayerMP p = getPlayer(server, s, a[2]);
                Progress pr = SkillServer.get(p);
                for (SkillTree.Category c : cats(a[3])) {
                    switch (a[1]) {
                        case "unlock": pr.cat(c.id).unlock = 1; break;
                        case "lock": pr.cat(c.id).unlock = 2; break;
                        case "default": pr.cat(c.id).unlock = 0; break;
                        case "reset": SkillServer.respec(p, c); break;
                        case "erase": SkillServer.respec(p, c); pr.cats.remove(c.id); break;
                        default: throw new WrongUsageException("unlock | lock | default | erase | reset");
                    }
                }
                SkillServer.save(p, pr);
                SkillServer.refresh(p);
                say(s, TextFormatting.GREEN + "category " + a[1] + " done for " + p.getName());
                return;
            }
            case "reset": {
                op(server, s);
                EntityPlayerMP p = a.length > 1 ? getPlayer(server, s, a[1]) : getCommandSenderAsPlayer(s);
                int n = 0;
                for (SkillTree.Category c : cats(a.length > 2 ? a[2] : "*")) n += SkillServer.respec(p, c);
                say(s, TextFormatting.GREEN + "Refunded " + n + " skill(s) for " + p.getName());
                return;
            }
            default:
                throw new WrongUsageException(getUsage(s));
        }
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender s, String[] a, @Nullable BlockPos pos) {
        List<String> cats = new ArrayList<>(SkillTree.CATEGORIES.keySet());
        cats.add("*");
        if (a.length == 1) return getListOfStringsMatchingLastWord(a, SUBS);
        String sub = a[0];
        switch (sub) {
            case "open": case "info":
                if (a.length == 2) return getListOfStringsMatchingLastWord(a, server.getOnlinePlayerNames());
                if (a.length == 3) return getListOfStringsMatchingLastWord(a, cats);
                break;
            case "reset":
                if (a.length == 2) return getListOfStringsMatchingLastWord(a, server.getOnlinePlayerNames());
                if (a.length == 3) return getListOfStringsMatchingLastWord(a, cats);
                break;
            case "points": case "experience": case "level": case "skill": case "category":
                if (a.length == 2) return getListOfStringsMatchingLastWord(a, sub.equals("skill") ? Arrays.asList("unlock", "lock")
                        : sub.equals("category") ? Arrays.asList("unlock", "lock", "default", "erase", "reset") : sub.equals("level") ? Collections.singletonList("set") : Arrays.asList("add", "set"));
                if (a.length == 3) return getListOfStringsMatchingLastWord(a, server.getOnlinePlayerNames());
                if (a.length == 4) return getListOfStringsMatchingLastWord(a, cats);
                if (a.length == 5 && sub.equals("skill")) {
                    SkillTree.Category c = SkillTree.find(a[3]);
                    if (c != null) { List<String> ids = new ArrayList<>(c.skills.keySet()); ids.add("*"); return getListOfStringsMatchingLastWord(a, ids); }
                }
                break;
            default:
        }
        return Collections.emptyList();
    }

    @Override public boolean isUsernameIndex(String[] a, int i) { return false; }
}
