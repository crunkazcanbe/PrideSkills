package com.pride.prideskills.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

/** Untextured shape helpers (fans, polygons, thick lines, glows) for the skill screen. Colours are ARGB ints. */
public final class Draw {
    private Draw() {}

    public static int a(int c) { return c >>> 24 & 255; }
    public static int r(int c) { return c >> 16 & 255; }
    public static int g(int c) { return c >> 8 & 255; }
    public static int b(int c) { return c & 255; }

    public static int alpha(int c, float f) { return (Math.max(0, Math.min(255, (int) (a(c) * f))) << 24) | (c & 0xFFFFFF); }
    public static int withA(int c, int al) { return (Math.max(0, Math.min(255, al)) << 24) | (c & 0xFFFFFF); }

    public static int mix(int c1, int c2, float t) {
        t = Math.max(0, Math.min(1, t));
        return ((int) (a(c1) + (a(c2) - a(c1)) * t) << 24) | ((int) (r(c1) + (r(c2) - r(c1)) * t) << 16)
                | ((int) (g(c1) + (g(c2) - g(c1)) * t) << 8) | (int) (b(c1) + (b(c2) - b(c1)) * t);
    }

    /** smooth rainbow through a palette, t in any range */
    public static int band(int[] pal, float t) {
        float x = ((t % 1) + 1) % 1 * pal.length;
        int i = (int) x;
        return mix(pal[i % pal.length], pal[(i + 1) % pal.length], x - i);
    }

    public static void begin(boolean additive) {
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.disableAlpha();
        GlStateManager.disableCull();
        if (additive) GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        else GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
    }

    public static void end() {
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.enableAlpha();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1, 1, 1, 1);
    }

    private static BufferBuilder buf(int mode) {
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(mode, DefaultVertexFormats.POSITION_COLOR);
        return b;
    }

    private static void v(BufferBuilder bb, double x, double y, int c) { bb.pos(x, y, 0).color(r(c), g(c), b(c), a(c)).endVertex(); }

    public static void rect(double x1, double y1, double x2, double y2, int c) { grad(x1, y1, x2, y2, c, c); }

    public static void grad(double x1, double y1, double x2, double y2, int top, int bottom) {
        BufferBuilder bb = buf(GL11.GL_QUADS);
        v(bb, x2, y1, top); v(bb, x1, y1, top); v(bb, x1, y2, bottom); v(bb, x2, y2, bottom);
        Tessellator.getInstance().draw();
    }

    public static void gradH(double x1, double y1, double x2, double y2, int left, int right) {
        BufferBuilder bb = buf(GL11.GL_QUADS);
        v(bb, x2, y1, right); v(bb, x1, y1, left); v(bb, x1, y2, left); v(bb, x2, y2, right);
        Tessellator.getInstance().draw();
    }

    /** filled radial blob: centre colour fading to edge colour */
    public static void glow(double cx, double cy, double r, int center, int edge) {
        BufferBuilder bb = buf(GL11.GL_TRIANGLE_FAN);
        v(bb, cx, cy, center);
        int seg = Math.max(12, Math.min(48, (int) (r / 2)));
        for (int i = 0; i <= seg; i++) {
            double t = i * Math.PI * 2 / seg;
            v(bb, cx + Math.cos(t) * r, cy + Math.sin(t) * r, edge);
        }
        Tessellator.getInstance().draw();
    }

    /** regular or star polygon; inner < 1 makes a star with 'points' tips */
    public static void poly(double cx, double cy, double r, int points, double inner, double rot, int fillCenter, int fillEdge) {
        BufferBuilder bb = buf(GL11.GL_TRIANGLE_FAN);
        v(bb, cx, cy, fillCenter);
        int n = inner < 1 ? points * 2 : points;
        for (int i = 0; i <= n; i++) {
            double t = rot + i * Math.PI * 2 / n;
            double rr = inner < 1 && (i & 1) == 1 ? r * inner : r;
            v(bb, cx + Math.cos(t) * rr, cy + Math.sin(t) * rr, fillEdge);
        }
        Tessellator.getInstance().draw();
    }

    /** outline of the same polygon/star as a strip of width w */
    public static void polyRing(double cx, double cy, double r, int points, double inner, double rot, double w, int c) {
        BufferBuilder bb = buf(GL11.GL_TRIANGLE_STRIP);
        int n = inner < 1 ? points * 2 : points;
        for (int i = 0; i <= n; i++) {
            double t = rot + i * Math.PI * 2 / n;
            double rr = inner < 1 && (i & 1) == 1 ? r * inner : r;
            double ri = Math.max(0, rr - w * (inner < 1 && (i & 1) == 1 ? 1.2 : 1));
            v(bb, cx + Math.cos(t) * rr, cy + Math.sin(t) * rr, c);
            v(bb, cx + Math.cos(t) * ri, cy + Math.sin(t) * ri, c);
        }
        Tessellator.getInstance().draw();
    }

    public static void ring(double cx, double cy, double r, double w, int c) {
        BufferBuilder bb = buf(GL11.GL_TRIANGLE_STRIP);
        int seg = Math.max(16, Math.min(64, (int) r));
        for (int i = 0; i <= seg; i++) {
            double t = i * Math.PI * 2 / seg;
            v(bb, cx + Math.cos(t) * r, cy + Math.sin(t) * r, c);
            v(bb, cx + Math.cos(t) * (r - w), cy + Math.sin(t) * (r - w), c);
        }
        Tessellator.getInstance().draw();
    }

    /** thick line, optional different end colours */
    public static void line(double x1, double y1, double x2, double y2, double w, int c1, int c2) {
        double dx = x2 - x1, dy = y2 - y1, len = Math.sqrt(dx * dx + dy * dy);
        if (len < 0.01) return;
        double nx = -dy / len * w / 2, ny = dx / len * w / 2;
        BufferBuilder bb = buf(GL11.GL_QUADS);
        v(bb, x1 + nx, y1 + ny, c1); v(bb, x1 - nx, y1 - ny, c1); v(bb, x2 - nx, y2 - ny, c2); v(bb, x2 + nx, y2 + ny, c2);
        Tessellator.getInstance().draw();
    }

    public static void line(double x1, double y1, double x2, double y2, double w, int c) { line(x1, y1, x2, y2, w, c, c); }

    /** soft line: transparent edges, coloured centre (looks like a glowing beam) */
    public static void beam(double x1, double y1, double x2, double y2, double w, int c) {
        double dx = x2 - x1, dy = y2 - y1, len = Math.sqrt(dx * dx + dy * dy);
        if (len < 0.01) return;
        double nx = -dy / len * w / 2, ny = dx / len * w / 2;
        int clear = c & 0xFFFFFF;
        BufferBuilder bb = buf(GL11.GL_QUADS);
        v(bb, x1 + nx, y1 + ny, clear); v(bb, x1, y1, c); v(bb, x2, y2, c); v(bb, x2 + nx, y2 + ny, clear);
        v(bb, x1, y1, c); v(bb, x1 - nx, y1 - ny, clear); v(bb, x2 - nx, y2 - ny, clear); v(bb, x2, y2, c);
        Tessellator.getInstance().draw();
    }

    public static void border(double x1, double y1, double x2, double y2, double w, int c) {
        rect(x1, y1, x2, y1 + w, c); rect(x1, y2 - w, x2, y2, c);
        rect(x1, y1 + w, x1 + w, y2 - w, c); rect(x2 - w, y1 + w, x2, y2 - w, c);
    }

    // ------------------------------------------------------------------ scissor in GUI coordinates (nestable 1 level)

    public static void scissor(int x, int y, int w, int h) {
        Minecraft mc = Minecraft.getMinecraft();
        net.minecraft.client.gui.ScaledResolution sr = new net.minecraft.client.gui.ScaledResolution(mc);
        double f = sr.getScaleFactor();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor((int) (x * f), (int) (mc.displayHeight - (y + h) * f), (int) Math.max(0, w * f), (int) Math.max(0, h * f));
    }

    public static void noScissor() { GL11.glDisable(GL11.GL_SCISSOR_TEST); }
}
