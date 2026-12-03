package com.pride.prideskills.data;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;

import java.io.StringReader;

/** Small lenient-JSON helpers (skill packs are hand-written and often carry comments / trailing commas). */
public final class Json {
    private Json() {}

    public static JsonElement parse(String s) {
        JsonReader r = new JsonReader(new StringReader(s));
        r.setLenient(true);
        return new JsonParser().parse(r);
    }

    public static JsonObject obj(JsonObject o, String k) {
        JsonElement e = o == null ? null : o.get(k);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }

    public static JsonArray arr(JsonObject o, String k) {
        JsonElement e = o == null ? null : o.get(k);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : null;
    }

    public static String str(JsonObject o, String k, String def) {
        JsonElement e = o == null ? null : o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : def;
    }

    public static double num(JsonObject o, String k, double def) {
        JsonElement e = o == null ? null : o.get(k);
        try { return e != null && e.isJsonPrimitive() ? e.getAsDouble() : def; } catch (Exception ex) { return def; }
    }

    public static boolean bool(JsonObject o, String k, boolean def) {
        JsonElement e = o == null ? null : o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsBoolean() : def;
    }

    /** Text: plain string, a text component {"text":..} / {"translate":..}, or an array of those. */
    public static String text(JsonElement e) {
        if (e == null || e.isJsonNull()) return "";
        if (e.isJsonPrimitive()) return e.getAsString();
        StringBuilder sb = new StringBuilder();
        if (e.isJsonArray()) {
            for (JsonElement x : e.getAsJsonArray()) sb.append(text(x));
            return sb.toString();
        }
        JsonObject o = e.getAsJsonObject();
        if (o.has("text")) sb.append(o.get("text").getAsString());
        else if (o.has("translate")) sb.append(o.get("translate").getAsString());
        if (o.has("extra")) sb.append(text(o.get("extra")));
        return sb.toString();
    }
}
