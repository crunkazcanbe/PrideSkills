package com.pride.prideskills.client;

/**
 * Colours. Defaults = the Pride theme; follows PrideCanvas's menu theme when it is installed
 * (it publishes "pride.theme.band" / "pride.theme.palette" / "pride.theme.version" as System properties).
 */
public final class Theme {
    private Theme() {}

    public static final int[] BAND = {0xFFE40303, 0xFFFF8C00, 0xFFFFED00, 0xFF008026, 0xFF24408E, 0xFF732982, 0xFF5BCEFA, 0xFFF5A9B8};
    public static int TOP = 0xF2140E22, BOTTOM = 0xF2080510, TILE = 0xFF1C1530, HOVER = 0xFF2A2140, ON = 0xFF6A3FA0,
            BUTTON = 0xFF2A2238, ACCENT = 0xFFF5A9B8, ACCENT2 = 0xFF5BCEFA, DIM = 0xFF8A8499;
    public static final int GOLD = 0xFFFFC94A, LOCKED = 0xFF4A4556, RED = 0xFFE0405A, TEXT = 0xFFF2EEF8;
    private static int ver = -1;

    public static void sync() {
        Object v = System.getProperties().get("pride.theme.version");
        if (!(v instanceof Integer) || (Integer) v == ver) return;
        ver = (Integer) v;
        Object b = System.getProperties().get("pride.theme.band"), p = System.getProperties().get("pride.theme.palette");
        if (b instanceof int[]) { int[] bb = (int[]) b; System.arraycopy(bb, 0, BAND, 0, Math.min(bb.length, BAND.length)); }
        if (p instanceof int[] && ((int[]) p).length >= 9) {
            int[] q = (int[]) p;
            TOP = q[0]; BOTTOM = q[1]; TILE = q[2]; HOVER = q[3]; ON = q[4]; BUTTON = q[5]; ACCENT = q[6]; ACCENT2 = q[7]; DIM = q[8];
        }
    }

    public static String themeName() {
        Object id = System.getProperties().get("pride.theme.id");
        return id == null ? "pride (built-in)" : id.toString();
    }
}
