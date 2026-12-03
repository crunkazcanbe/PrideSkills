package com.pride.prideskills.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.*;

/**
 * The loaded skill data. One {@link Category} per tree. Parsed from a "bundle" JSON object holding the five files of a
 * Pufferfish-format category (category / definitions / skills / connections / experience) so the server can ship the
 * very same bundles to clients and both sides parse them identically.
 */
public final class SkillTree {
    private SkillTree() {}

    /** the live set (server: loaded from packs; client: received from the server) */
    public static volatile LinkedHashMap<String, Category> CATEGORIES = new LinkedHashMap<>();

    public static Category get(String id) { return id == null ? null : CATEGORIES.get(id); }

    /** accept "combat" for "ns:combat" when unambiguous */
    public static Category find(String id) {
        Category c = get(id);
        if (c != null || id == null) return c;
        for (Category x : CATEGORIES.values()) if (x.id.endsWith(":" + id)) return x;
        return null;
    }

    public static final class Icon {
        public final String type, value;
        Icon(String type, String value) { this.type = type; this.value = value; }
        static Icon parse(JsonObject o) {
            if (o == null) return new Icon("item", "minecraft:barrier");
            String t = Json.str(o, "type", "item");
            JsonObject d = Json.obj(o, "data");
            if (t.equals("effect")) return new Icon("effect", Json.str(d, "effect", "minecraft:speed"));
            if (t.equals("texture")) return new Icon("texture", Json.str(d, "texture", ""));
            String it = Json.str(d, "item", null);
            if (it == null) { JsonObject s = Json.obj(d, "item"); it = s == null ? "minecraft:barrier" : Json.str(s, "id", "minecraft:barrier"); }
            return new Icon("item", it);
        }
    }

    public static final class Reward {
        public final String type;
        public final JsonObject data;
        Reward(String type, JsonObject data) { this.type = type; this.data = data == null ? new JsonObject() : data; }
        /** "puffish_skills:attribute" and "prideskills:attribute" both -> "attribute" */
        public String kind() { int i = type.indexOf(':'); return i < 0 ? type : type.substring(i + 1); }
    }

    public static final class Def {
        public final String id, title, description, frame;
        public final Icon icon;
        public final float size;
        public final int cost, requiredPoints;
        public final List<String> requiredSkills = new ArrayList<>();
        public final List<Reward> rewards = new ArrayList<>();

        Def(String id, JsonObject o) {
            this.id = id;
            String t = Json.text(o.get("title"));
            this.title = t.isEmpty() ? id : t;
            this.description = Json.text(o.get("description"));
            this.icon = Icon.parse(Json.obj(o, "icon"));
            JsonObject fr = Json.obj(o, "frame");
            this.frame = fr == null ? "task" : Json.str(Json.obj(fr, "data"), "frame", "task");
            this.size = (float) Json.num(o, "size", 1);
            this.cost = (int) Json.num(o, "cost", 1);
            this.requiredPoints = (int) Math.max(Json.num(o, "required_points", 0), Json.num(o, "required_spent_points", 0));
            JsonArray rs = Json.arr(o, "required_skills");
            if (rs != null) for (JsonElement e : rs) requiredSkills.add(e.getAsString());
            JsonArray rw = Json.arr(o, "rewards");
            if (rw != null) for (JsonElement e : rw) if (e.isJsonObject())
                rewards.add(new Reward(Json.str(e.getAsJsonObject(), "type", "dummy"), Json.obj(e.getAsJsonObject(), "data")));
        }
    }

    public static final class Skill {
        public final String id, def;
        public final float x, y;
        public final boolean root;
        Skill(String id, JsonObject o) {
            this.id = id;
            this.def = Json.str(o, "definition", "");
            this.x = (float) Json.num(o, "x", 0);
            this.y = (float) Json.num(o, "y", 0);
            this.root = Json.bool(o, "root", false);
        }
    }

    public static final class Op {
        public final String type;
        public final JsonObject data;
        Op(String type, JsonObject data) { this.type = type; this.data = data; }
    }

    public static final class Cond {
        public final Expr.Node cond, value;
        Cond(Expr.Node c, Expr.Node v) { cond = c; value = v; }
    }

    public static final class Source {
        public final String type;
        public final LinkedHashMap<String, List<Op>> vars = new LinkedHashMap<>();
        public final List<Cond> experience = new ArrayList<>();
        public final int limitPerChunk;
        public final double resetSeconds;
        public final String raw, description;

        Source(String cat, JsonObject o) {
            this.type = Json.str(o, "type", "?");
            JsonObject d = Json.obj(o, "data");
            if (d == null) d = new JsonObject();
            JsonObject vs = Json.obj(d, "variables");
            if (vs != null) for (Map.Entry<String, JsonElement> e : vs.entrySet()) {
                List<Op> ops = new ArrayList<>();
                JsonArray a = e.getValue().isJsonObject() ? Json.arr(e.getValue().getAsJsonObject(), "operations") : null;
                if (a != null) for (JsonElement x : a) if (x.isJsonObject())
                    ops.add(new Op(Json.str(x.getAsJsonObject(), "type", ""), Json.obj(x.getAsJsonObject(), "data")));
                vars.put(e.getKey(), ops);
            }
            JsonElement ex = d.get("experience");
            String where = cat + " " + type;
            if (ex != null && ex.isJsonArray()) {
                for (JsonElement x : ex.getAsJsonArray()) if (x.isJsonObject()) {
                    JsonObject c = x.getAsJsonObject();
                    experience.add(new Cond(Expr.safe(Json.str(c, "condition", "1"), where), Expr.safe(Json.str(c, "expression", "0"), where)));
                }
            } else if (ex != null && ex.isJsonPrimitive()) {
                experience.add(new Cond(v -> 1, Expr.safe(ex.getAsString(), where)));
            }
            JsonObject af = Json.obj(d, "anti_farming");
            limitPerChunk = af == null ? 0 : (int) Json.num(af, "limit_per_chunk", 0);
            resetSeconds = af == null ? 0 : Json.num(af, "reset_after_seconds", 0);
            raw = ex == null ? "" : ex.toString();
            description = Json.text(d.get("description"));
        }

        public double eval(Map<String, Double> v) {
            double sum = 0;
            for (Cond c : experience) if (Expr.t(c.cond.eval(v))) sum += c.value.eval(v);
            return sum;
        }
    }

    public static final class Category {
        public final String id, pack, packTitle, title, description, background;
        public final Icon icon;
        public final boolean unlockedByDefault, exclusiveRoot;
        public final int levelLimit, color;
        public final LinkedHashMap<String, Def> defs = new LinkedHashMap<>();
        public final LinkedHashMap<String, Skill> skills = new LinkedHashMap<>();
        /** unlocking key makes each value reachable */
        public final Map<String, Set<String>> next = new HashMap<>();
        /** unlocking key blocks each value (and vice versa) */
        public final Map<String, Set<String>> exclusive = new HashMap<>();
        /** for drawing: each normal/exclusive edge once */
        public final List<String[]> edges = new ArrayList<>(), exEdges = new ArrayList<>();
        public final List<Source> sources = new ArrayList<>();
        public final JsonObject bundle;
        private Expr.Node xpExpr;
        private double[] xpValues;

        public Category(JsonObject b) {
            this.bundle = b;
            this.id = Json.str(b, "id", "unknown:unknown");
            this.pack = Json.str(b, "pack", "?");
            this.packTitle = Json.str(b, "packTitle", pack);
            JsonObject c = Json.obj(b, "category");
            if (c == null) c = new JsonObject();
            String t = Json.text(c.get("title"));
            this.title = t.isEmpty() ? id.substring(id.indexOf(':') + 1) : t;
            this.description = Json.text(c.get("description"));
            this.icon = Icon.parse(Json.obj(c, "icon"));
            JsonElement bg = c.get("background");
            this.background = bg == null ? "" : bg.isJsonObject() ? Json.str(bg.getAsJsonObject(), "texture", "") : bg.getAsString();
            this.unlockedByDefault = Json.bool(c, "unlocked_by_default", true);
            this.exclusiveRoot = Json.bool(c, "exclusive_root", false);
            String col = Json.str(c, "color", "");
            int cc = 0;
            try { if (!col.isEmpty()) cc = (int) Long.parseLong(col.replace("#", ""), 16); } catch (NumberFormatException ignored) {}
            this.color = cc;

            JsonObject defs = Json.obj(b, "definitions");
            if (defs != null) for (Map.Entry<String, JsonElement> e : defs.entrySet())
                if (e.getValue().isJsonObject()) this.defs.put(e.getKey(), new Def(e.getKey(), e.getValue().getAsJsonObject()));
            JsonObject sk = Json.obj(b, "skills");
            if (sk != null) for (Map.Entry<String, JsonElement> e : sk.entrySet())
                if (e.getValue().isJsonObject()) {
                    Skill s = new Skill(e.getKey(), e.getValue().getAsJsonObject());
                    if (this.defs.containsKey(s.def)) skills.put(s.id, s);
                }
            JsonObject con = Json.obj(b, "connections");
            if (con != null) {
                JsonObject n = Json.obj(con, "normal");
                if (n != null) { edges(Json.arr(n, "bidirectional"), true, next, edges); edges(Json.arr(n, "unidirectional"), false, next, edges); }
                JsonObject x = Json.obj(con, "exclusive");
                if (x != null) { edges(Json.arr(x, "bidirectional"), true, exclusive, exEdges); edges(Json.arr(x, "unidirectional"), true, exclusive, exEdges); }
            }
            JsonObject ex = Json.obj(b, "experience");
            int lim = (int) Json.num(c, "level_limit", 0);
            if (ex != null) {
                JsonObject per = Json.obj(ex, "experience_per_level");
                if (per != null) {
                    JsonObject d = Json.obj(per, "data");
                    if ("values".equals(Json.str(per, "type", ""))) {
                        JsonArray a = Json.arr(d, "values");
                        xpValues = new double[a == null ? 0 : a.size()];
                        for (int i = 0; i < xpValues.length; i++) xpValues[i] = a.get(i).getAsDouble();
                    } else xpExpr = Expr.safe(Json.str(d, "expression", "10"), id + " experience_per_level");
                }
                if (lim <= 0) lim = (int) Json.num(ex, "level_limit", 0);
                JsonArray srcs = Json.arr(ex, "sources");
                if (srcs != null) for (JsonElement e : srcs) if (e.isJsonObject()) sources.add(new Source(id, e.getAsJsonObject()));
            }
            if (xpExpr == null && xpValues == null) xpExpr = v -> 10 + 2 * v.getOrDefault("level", 0d);
            if (lim <= 0 && xpValues != null) lim = xpValues.length;
            this.levelLimit = lim <= 0 ? 10000 : lim;
        }

        private void edges(JsonArray a, boolean both, Map<String, Set<String>> into, List<String[]> draw) {
            if (a == null) return;
            for (JsonElement e : a) {
                if (!e.isJsonArray() || e.getAsJsonArray().size() < 2) continue;
                String x = e.getAsJsonArray().get(0).getAsString(), y = e.getAsJsonArray().get(1).getAsString();
                if (x.equals(y) || !skills.containsKey(x) || !skills.containsKey(y)) continue;
                into.computeIfAbsent(x, k -> new LinkedHashSet<>()).add(y);
                if (both) into.computeIfAbsent(y, k -> new LinkedHashSet<>()).add(x);
                draw.add(new String[]{x, y, both ? "b" : "u"});
            }
        }

        public Def def(Skill s) { return defs.get(s.def); }

        /** experience needed to go from level to level+1 */
        public double xpForLevel(int level) {
            if (xpValues != null) return level < xpValues.length ? xpValues[level] : xpValues.length == 0 ? 100 : xpValues[xpValues.length - 1];
            HashMap<String, Double> v = new HashMap<>();
            v.put("level", (double) level);
            return Math.max(1, xpExpr.eval(v));
        }

        /** {level, xp into level, xp needed for next} from total experience */
        public double[] levelInfo(double total) {
            int lvl = 0;
            double left = total;
            while (lvl < levelLimit) {
                double need = xpForLevel(lvl);
                if (left < need) return new double[]{lvl, left, need};
                left -= need;
                lvl++;
                if (lvl > 100000) break;
            }
            return new double[]{lvl, left, 0};
        }

        public int totalCostOf(Collection<String> unlocked) {
            int s = 0;
            for (String id : unlocked) { Skill k = skills.get(id); if (k != null) s += Math.max(0, def(k).cost); }
            return s;
        }
    }
}
