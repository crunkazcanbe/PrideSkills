package com.pride.prideskills.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.pride.prideskills.PSConfig;
import com.pride.prideskills.PrideSkills;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Finds skill packs and reads their Pufferfish-format data:
 * <pre>data/&lt;ns&gt;/puffish_skills/config.json  (or data/&lt;ns&gt;/prideskills/config.json)
 * data/&lt;ns&gt;/puffish_skills/categories/&lt;name&gt;/{category,definitions,skills,connections,experience}.json
 * data/&lt;ns&gt;/tags/{blocks,items,entity_types}/&lt;path&gt;.json</pre>
 * Places, in load order (a later category with the same id replaces an earlier one):
 * our jar (prideskills_packs/*), config/prideskills/packs/* (folders, .zip or .jar), &lt;world&gt;/datapacks/*.
 */
public final class PackLoader {
    private PackLoader() {}

    /** a pack's files, relative paths with '/' */
    interface FS extends Closeable {
        List<String> list();
        String read(String path) throws IOException;
    }

    static final class DirFS implements FS {
        final Path root;
        DirFS(Path root) { this.root = root; }
        public List<String> list() {
            List<String> out = new ArrayList<>();
            try (Stream<Path> s = Files.walk(root)) {
                s.filter(Files::isRegularFile).forEach(p -> out.add(root.relativize(p).toString().replace('\\', '/')));
            } catch (IOException ignored) {}
            return out;
        }
        public String read(String path) throws IOException { return new String(Files.readAllBytes(root.resolve(path)), StandardCharsets.UTF_8); }
        public void close() {}
    }

    static final class ZipFS implements FS {
        final ZipFile zip;
        final String prefix;
        final boolean own;
        ZipFS(ZipFile zip, String prefix, boolean own) { this.zip = zip; this.prefix = prefix; this.own = own; }
        public List<String> list() {
            List<String> out = new ArrayList<>();
            Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (!e.isDirectory() && e.getName().startsWith(prefix)) out.add(e.getName().substring(prefix.length()));
            }
            return out;
        }
        public String read(String path) throws IOException {
            ZipEntry e = zip.getEntry(prefix + path);
            if (e == null) throw new FileNotFoundException(path);
            try (InputStream in = zip.getInputStream(e)) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                return new String(bo.toByteArray(), StandardCharsets.UTF_8);
            }
        }
        public void close() throws IOException { if (own) zip.close(); }
    }

    public static final class Result {
        public final List<JsonObject> bundles = new ArrayList<>();
        public final List<String> packs = new ArrayList<>();
        public final List<String> errors = new ArrayList<>();
    }

    public static Result load(File configDir, File worldDir) {
        Result r = new Result();
        Compat.resetTags();
        LinkedHashMap<String, JsonObject> byId = new LinkedHashMap<>();
        // 1) built-in packs inside our jar (or the dev resources folder)
        for (Map.Entry<String, FS> e : builtin().entrySet()) loadPack(e.getKey(), "builtin", e.getValue(), byId, r);
        // 2) config/prideskills/packs
        File cfgPacks = new File(configDir, "packs");
        if (!cfgPacks.isDirectory()) cfgPacks.mkdirs();
        scanFolder(cfgPacks, "config", byId, r);
        // 3) <world>/datapacks
        if (worldDir != null) scanFolder(new File(worldDir, "datapacks"), "world", byId, r);
        Set<String> offCats = new HashSet<>(Arrays.asList(PSConfig.general.disabledCategories));
        for (JsonObject b : byId.values()) if (!offCats.contains(Json.str(b, "id", ""))) r.bundles.add(b);
        return r;
    }

    private static void scanFolder(File dir, String origin, Map<String, JsonObject> byId, Result r) {
        File[] fs = dir.isDirectory() ? dir.listFiles() : null;
        if (fs == null) return;
        Arrays.sort(fs);
        for (File f : fs) {
            String name = f.getName();
            try {
                if (f.isDirectory()) loadPack(name, origin, new DirFS(f.toPath()), byId, r);
                else if (name.endsWith(".zip") || name.endsWith(".jar")) loadPack(name.replaceAll("\\.(zip|jar)$", ""), origin, new ZipFS(new ZipFile(f), "", true), byId, r);
            } catch (IOException ex) { r.errors.add(name + ": " + ex.getMessage()); }
        }
    }

    private static Map<String, FS> builtin() {
        Map<String, FS> out = new TreeMap<>((a, b) -> a.equals(b) ? 0 : a.equals("pride_skills") ? -1 : b.equals("pride_skills") ? 1 : a.compareTo(b));
        try {
            File src = null;
            net.minecraftforge.fml.common.ModContainer mc = net.minecraftforge.fml.common.Loader.instance().getIndexedModList().get(PrideSkills.MODID);
            if (mc != null) src = mc.getSource();
            if (src != null && src.isFile()) {
                ZipFile z = new ZipFile(src);
                Set<String> names = new TreeSet<>();
                Enumeration<? extends ZipEntry> en = z.entries();
                while (en.hasMoreElements()) {
                    String n = en.nextElement().getName();
                    if (n.startsWith("prideskills_packs/")) { String[] p = n.split("/"); if (p.length > 2) names.add(p[1]); }
                }
                for (String n : names) out.put(n, new ZipFS(z, "prideskills_packs/" + n + "/", false));
                return out;
            }
            // dev: resources directory on the classpath
            java.net.URL u = PackLoader.class.getResource("/prideskills_packs");
            if (u != null && "file".equals(u.getProtocol())) {
                File d = new File(u.toURI());
                File[] fs = d.listFiles();
                if (fs != null) for (File f : fs) if (f.isDirectory()) out.put(f.getName(), new DirFS(f.toPath()));
            }
        } catch (Exception ex) { PrideSkills.LOG.error("[PrideSkills] could not read built-in packs", ex); }
        return out;
    }

    private static void loadPack(String packName, String origin, FS fs, Map<String, JsonObject> byId, Result r) {
        try {
            Set<String> off = new HashSet<>(Arrays.asList(PSConfig.general.disabledPacks));
            if (off.contains(packName)) { r.packs.add(packName + " (" + origin + ", disabled)"); return; }
            List<String> files = fs.list();
            String packTitle = packName;
            if (files.contains("prideskills_pack.json")) {
                JsonObject meta = Json.parse(fs.read("prideskills_pack.json")).getAsJsonObject();
                packTitle = Json.str(meta, "title", packName);
            }
            int cats = 0;
            // tags first (any namespace)
            for (String f : files) {
                if (!f.startsWith("data/") || !f.endsWith(".json")) continue;
                String[] p = f.split("/", 5);
                if (p.length < 5 || !p[2].equals("tags")) continue;
                Map<String, List<String>> map;
                switch (p[3]) {
                    case "blocks": case "block": map = Compat.BLOCK_TAGS; break;
                    case "items": case "item": map = Compat.ITEM_TAGS; break;
                    case "entity_types": case "entity_type": map = Compat.ENTITY_TAGS; break;
                    default: continue;
                }
                try {
                    JsonObject t = Json.parse(fs.read(f)).getAsJsonObject();
                    List<String> vals = new ArrayList<>();
                    JsonArray a = Json.arr(t, "values");
                    if (a != null) for (JsonElement v : a) vals.add(v.isJsonObject() ? Json.str(v.getAsJsonObject(), "id", "") : v.getAsString());
                    Compat.addTag(map, p[1] + ":" + p[4].substring(0, p[4].length() - 5), vals, Json.bool(t, "replace", false));
                } catch (Exception ex) { r.errors.add(packName + "/" + f + ": " + ex.getMessage()); }
            }
            for (String f : files) {
                String[] p = f.split("/");
                if (p.length != 4 || !p[0].equals("data") || !p[3].equals("config.json")) continue;
                if (!p[2].equals("puffish_skills") && !p[2].equals("prideskills")) continue;
                String ns = p[1], base = "data/" + ns + "/" + p[2] + "/";
                JsonObject cfg = Json.parse(fs.read(f)).getAsJsonObject();
                JsonArray list = Json.arr(cfg, "categories");
                if (list == null) continue;
                for (JsonElement ce : list) {
                    String name = ce.getAsString();
                    if (name.contains(":")) name = name.substring(name.indexOf(':') + 1);
                    String dir = base + "categories/" + name + "/";
                    JsonObject b = new JsonObject();
                    String id = ns + ":" + name;
                    b.addProperty("id", id);
                    b.addProperty("pack", packName);
                    b.addProperty("packTitle", packTitle);
                    b.addProperty("origin", origin);
                    for (String part : new String[]{"category", "definitions", "skills", "connections", "experience"}) {
                        if (!files.contains(dir + part + ".json")) continue;
                        try { b.add(part, Json.parse(fs.read(dir + part + ".json"))); }
                        catch (Exception ex) { r.errors.add(packName + "/" + dir + part + ".json: " + ex.getMessage()); }
                    }
                    if (!b.has("category") && !b.has("skills")) { r.errors.add(packName + ": category " + id + " has no files"); continue; }
                    byId.remove(id);
                    byId.put(id, b);
                    cats++;
                }
            }
            r.packs.add(packName + " (" + origin + ", " + cats + " trees)");
        } catch (Exception ex) {
            r.errors.add(packName + ": " + ex);
        } finally {
            try { fs.close(); } catch (IOException ignored) {}
        }
    }
}
