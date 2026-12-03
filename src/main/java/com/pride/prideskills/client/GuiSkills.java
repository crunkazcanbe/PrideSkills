package com.pride.prideskills.client;

import com.pride.prideskills.PSConfig;
import com.pride.prideskills.data.Compat;
import com.pride.prideskills.data.Progress;
import com.pride.prideskills.data.SkillTree;
import com.pride.prideskills.net.Net;
import com.pride.prideskills.server.Attrs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.text.TextFormatting;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.util.*;

/**
 * The skill screen: centred Pride panel, tree list on the left, a zoomable / pannable node graph with glowing
 * nodes, flowing connection beams, parallax star background, search, minimap, tooltips, unlock bursts,
 * "how to earn", bonuses and respec pages.
 */
public class GuiSkills extends GuiScreen {
    private static final Map<String, ItemStack> ICONS = new HashMap<>();
    private static final Map<String, float[]> CAMS = new HashMap<>();
    private static final Map<String, Boolean> TEX_OK = new HashMap<>();
    private static String lastCat;
    private static final int OV_NONE = 0, OV_SOURCES = 1, OV_BONUS = 2, OV_RESPEC = 3, OV_HELP = 4;

    private String catId;
    private List<SkillTree.Category> cats = new ArrayList<>();
    // layout
    private int px, py, pw, ph, sx0, sy0, sw, sh, cx0, cy0, cw, ch;
    // camera
    private float camX, camY, zoom = 1, zoomTarget = 1, anchorX, anchorY;
    private float[] panTarget;
    private boolean dragging, dragMoved;
    private int dragX, dragY, lastMX, lastMY;
    private float sideScroll, overlayScroll;
    private int overlay;
    private GuiTextField search;
    private final List<String> matches = new ArrayList<>();
    private int matchIdx = -1;
    private final Map<String, Float> hover = new HashMap<>();
    private final List<Object[]> bursts = new ArrayList<>();
    private final Map<String, Long> shakes = new HashMap<>();
    private String status = "";
    private long statusT, openT, catT, lastNanos;
    private int seenVersion = -1;
    private final List<Btn> buttons = new ArrayList<>();
    private String hoverSkill, focusSkill;
    private float[][] stars;

    private static final class Btn {
        final int x, y, w, h;
        final String label, tip;
        final Runnable run;
        final boolean on;
        Btn(int x, int y, int w, int h, String label, String tip, boolean on, Runnable run) { this.x = x; this.y = y; this.w = w; this.h = h; this.label = label; this.tip = tip; this.on = on; this.run = run; }
        boolean in(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    public GuiSkills(String cat) { this.catId = cat; }

    @Override public boolean doesGuiPauseGame() { return false; }

    // ------------------------------------------------------------------ setup

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        Theme.sync();
        if (openT == 0) openT = System.currentTimeMillis();
        cats = new ArrayList<>(ClientData.CATS.values());
        if (catId != null) { SkillTree.Category c = find(catId); catId = c == null ? null : c.id; }
        if (catId == null) catId = lastCat != null && ClientData.CATS.containsKey(lastCat) ? lastCat : cats.isEmpty() ? null : cats.get(0).id;
        layout();
        String old = search == null ? "" : search.getText();
        boolean focus = search != null && search.isFocused();
        search = new GuiTextField(1, fontRenderer, cx0 + 14, py + 31, 118, 12);
        search.setEnableBackgroundDrawing(false);
        search.setMaxStringLength(40);
        search.setText(old);
        search.setFocused(focus);
        if (stars == null) {
            Random r = new Random(42);
            stars = new float[220][];
            for (int i = 0; i < stars.length; i++) stars[i] = new float[]{r.nextFloat() * 1024, r.nextFloat() * 1024, i % 3, r.nextFloat() * 6.28f, 0.5f + r.nextFloat() * 2, r.nextInt(8)};
        }
        selectCat(catId, false);
    }

    private SkillTree.Category find(String id) {
        SkillTree.Category c = ClientData.CATS.get(id);
        if (c != null) return c;
        for (SkillTree.Category x : ClientData.CATS.values()) if (x.id.endsWith(":" + id)) return x;
        return null;
    }

    private void layout() {
        pw = Math.min(width - 12, PSConfig.client.maxWidth);
        ph = Math.min(height - 12, PSConfig.client.maxHeight);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        sx0 = px + 6; sy0 = py + 28; sw = Math.min(134, pw / 4); sh = ph - 34;
        cx0 = sx0 + sw + 6; cy0 = py + 48; cw = px + pw - 6 - cx0; ch = ph - 48 - 28;
    }

    private SkillTree.Category cat() { return catId == null ? null : ClientData.CATS.get(catId); }

    private void selectCat(String id, boolean sound) {
        if (catId != null && !catId.equals(id)) CAMS.put(catId, new float[]{camX, camY, zoomTarget});
        catId = id;
        lastCat = id;
        catT = System.currentTimeMillis();
        bursts.clear();
        focusSkill = null;
        float[] c = id == null ? null : CAMS.get(id);
        if (c != null) { camX = c[0]; camY = c[1]; zoom = zoomTarget = c[2]; }
        else fit(true);
        panTarget = null;
        refreshMatches();
        if (sound) click(1.2f);
    }

    private void fit(boolean instant) {
        SkillTree.Category c = cat();
        if (c == null || c.skills.isEmpty()) { camX = camY = 0; zoom = zoomTarget = 1; return; }
        float[] b = bounds(c);
        float bw = b[2] - b[0] + 70, bh = b[3] - b[1] + 70;
        float z = Math.max(0.25f, Math.min(1.6f, Math.min(cw / bw, ch / bh)));
        float x = (b[0] + b[2]) / 2, y = (b[1] + b[3]) / 2;
        zoomTarget = z;
        anchorX = cx0 + cw / 2f; anchorY = cy0 + ch / 2f;
        if (instant) { camX = x; camY = y; zoom = z; } else panTarget = new float[]{x, y};
    }

    private static float[] bounds(SkillTree.Category c) {
        float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (SkillTree.Skill s : c.skills.values()) { b[0] = Math.min(b[0], s.x); b[1] = Math.min(b[1], s.y); b[2] = Math.max(b[2], s.x); b[3] = Math.max(b[3], s.y); }
        return b;
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        if (catId != null) CAMS.put(catId, new float[]{camX, camY, zoomTarget});
    }

    // ------------------------------------------------------------------ helpers

    private void click(float pitch) { if (PSConfig.client.sounds) sound(SoundEvents.UI_BUTTON_CLICK, pitch); }

    private void sound(SoundEvent s, float pitch) { mc.getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(s, pitch)); }

    public void status(String s) { status = s; statusT = System.currentTimeMillis(); }

    public void onUnlocked(String cat, String skill) {
        bursts.add(new Object[]{cat, skill, System.currentTimeMillis()});
        if (PSConfig.client.sounds) { sound(SoundEvents.BLOCK_NOTE_CHIME, 1.5f); sound(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.8f); }
        SkillTree.Category c = ClientData.CATS.get(cat);
        if (c != null && c.skills.containsKey(skill)) status(TextFormatting.GREEN + "✔ Unlocked " + TextFormatting.WHITE + c.def(c.skills.get(skill)).title);
    }

    static ItemStack iconStack(SkillTree.Icon ic) {
        if (ic == null || !ic.type.equals("item")) return ItemStack.EMPTY;
        return ICONS.computeIfAbsent(ic.value, Compat::stack);
    }

    private float sxOf(float wx) { return cx0 + cw / 2f + (wx - camX) * zoom; }
    private float syOf(float wy) { return cy0 + ch / 2f + (wy - camY) * zoom; }

    private static String plain(String s) { return TextFormatting.getTextWithoutFormattingCodes(s == null ? "" : s); }

    private String searchText(SkillTree.Category c, SkillTree.Skill s) {
        SkillTree.Def d = c.def(s);
        StringBuilder sb = new StringBuilder(d.title).append(' ').append(d.description);
        for (SkillTree.Reward r : d.rewards) { String t = Describe.reward(r); if (t != null) sb.append(' ').append(plain(t)); }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    private int countMatches(SkillTree.Category c, String q) {
        int n = 0;
        for (SkillTree.Skill s : c.skills.values()) if (searchText(c, s).contains(q)) n++;
        return n;
    }

    private void refreshMatches() {
        matches.clear();
        matchIdx = -1;
        SkillTree.Category c = cat();
        String q = search == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
        if (c == null || q.isEmpty()) return;
        for (SkillTree.Skill s : c.skills.values()) if (searchText(c, s).contains(q)) matches.add(s.id);
    }

    /** keyboard: step the focused skill (nearest-first from the camera), shows its tooltip */
    private void focusStep(int dir) {
        SkillTree.Category c = cat();
        if (c == null || c.skills.isEmpty()) return;
        List<SkillTree.Skill> l = new ArrayList<>(c.skills.values());
        l.sort((a, b) -> Float.compare(a.y * 10000 + a.x, b.y * 10000 + b.x));
        int i = -1;
        for (int k = 0; k < l.size(); k++) if (l.get(k).id.equals(focusSkill)) i = k;
        SkillTree.Skill s = l.get(((i + dir) % l.size() + l.size()) % l.size());
        focusSkill = s.id;
        panTarget = new float[]{s.x, s.y};
        anchorX = cx0 + cw / 2f; anchorY = cy0 + ch / 2f;
        click(1.7f);
    }

    private void nextMatch() {
        if (matches.isEmpty()) return;
        matchIdx = (matchIdx + 1) % matches.size();
        SkillTree.Skill s = cat().skills.get(matches.get(matchIdx));
        focusSkill = s.id;
        panTarget = new float[]{s.x, s.y};
        zoomTarget = Math.max(zoomTarget, 1.3f);
        anchorX = cx0 + cw / 2f; anchorY = cy0 + ch / 2f;
        click(1.6f);
    }

    // ------------------------------------------------------------------ input

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int d = Mouse.getEventDWheel();
        if (d == 0) return;
        int mx = Mouse.getEventX() * width / mc.displayWidth, my = height - Mouse.getEventY() * height / mc.displayHeight - 1;
        if (overlay != OV_NONE) { overlayScroll -= Math.signum(d) * 20; return; }
        if (mx >= sx0 && mx < sx0 + sw && my >= sy0 && my < sy0 + sh) { sideScroll -= Math.signum(d) * 24; return; }
        if (inCanvas(mx, my)) {
            zoomTarget = Math.max(0.2f, Math.min(4f, zoomTarget * (d > 0 ? 1.2f : 1 / 1.2f)));
            anchorX = mx; anchorY = my;
            panTarget = null;
        }
    }

    private boolean inCanvas(int mx, int my) { return mx >= cx0 && mx < cx0 + cw && my >= cy0 && my < cy0 + ch; }

    @Override
    protected void mouseClicked(int mx, int my, int btn) throws IOException {
        search.mouseClicked(mx, my, btn);
        if (overlay != OV_NONE) { overlayClick(mx, my); return; }
        for (Btn b : buttons) if (b.in(mx, my)) { click(1); b.run.run(); return; }
        // sidebar
        if (mx >= sx0 && mx < sx0 + sw && my >= sy0 && my < sy0 + sh) {
            for (Object[] row : sideRows()) {
                int ry = (int) row[1];
                if (row[0] instanceof SkillTree.Category && my >= ry && my < ry + 20) { selectCat(((SkillTree.Category) row[0]).id, true); return; }
            }
            return;
        }
        if (minimapHit(mx, my)) return;
        if (inCanvas(mx, my) && (btn == 0 || btn == 1)) {
            dragging = true; dragMoved = false; dragX = lastMX = mx; dragY = lastMY = my;
        }
    }

    @Override
    protected void mouseClickMove(int mx, int my, int btn, long t) {
        if (!dragging) return;
        if (Math.abs(mx - dragX) + Math.abs(my - dragY) > 3) dragMoved = true;
        if (dragMoved) { camX -= (mx - lastMX) / zoom; camY -= (my - lastMY) / zoom; panTarget = null; }
        lastMX = mx; lastMY = my;
    }

    @Override
    protected void mouseReleased(int mx, int my, int state) {
        if (dragging && !dragMoved && hoverSkill != null) tryUnlock(hoverSkill);
        dragging = false;
    }

    private void tryUnlock(String skill) {
        SkillTree.Category c = cat();
        if (c == null) return;
        String why = ClientData.PROG.whyNot(c, skill);
        if (why == null) {
            Net.CH.sendToServer(new Net.Action(Net.Action.UNLOCK, c.id, skill));
            click(1.4f);
        } else {
            if (!why.startsWith("Already")) { shakes.put(skill, System.currentTimeMillis()); if (PSConfig.client.sounds) sound(SoundEvents.BLOCK_NOTE_BASS, 0.7f); }
            status(TextFormatting.RED + why);
        }
    }

    @Override
    protected void keyTyped(char ch, int key) throws IOException {
        if (key == Keyboard.KEY_ESCAPE) {
            if (overlay != OV_NONE) { overlay = OV_NONE; return; }
            if (search.isFocused()) { search.setFocused(false); return; }
            mc.displayGuiScreen(null);
            return;
        }
        if (search.isFocused()) {
            if (key == Keyboard.KEY_RETURN) { nextMatch(); return; }
            if (search.textboxKeyTyped(ch, key)) refreshMatches();
            return;
        }
        if (ClientProxy.OPEN.isActiveAndMatches(key) || key == mc.gameSettings.keyBindInventory.getKeyCode()) { mc.displayGuiScreen(null); return; }
        if (ch == '/' || (key == Keyboard.KEY_F && isCtrlKeyDown())) { search.setFocused(true); return; }
        if (key == Keyboard.KEY_F || ch == 'f') { fit(false); return; }
        if (key == Keyboard.KEY_RETURN) { nextMatch(); return; }
        if (key == Keyboard.KEY_EQUALS || key == Keyboard.KEY_ADD || ch == '=' || ch == '+') { zoomTarget = Math.min(4, zoomTarget * 1.2f); anchorX = cx0 + cw / 2f; anchorY = cy0 + ch / 2f; }
        if (key == Keyboard.KEY_MINUS || key == Keyboard.KEY_SUBTRACT || ch == '-') { zoomTarget = Math.max(0.2f, zoomTarget / 1.2f); anchorX = cx0 + cw / 2f; anchorY = cy0 + ch / 2f; }
        if (key == Keyboard.KEY_TAB && !cats.isEmpty()) {
            int i = cats.indexOf(cat());
            selectCat(cats.get(((i + (isShiftKeyDown() ? -1 : 1)) % cats.size() + cats.size()) % cats.size()).id, true);
        }
        if (ch == ']' || ch == '[') { focusStep(ch == ']' ? 1 : -1); return; }
        if ((key == Keyboard.KEY_SPACE || key == Keyboard.KEY_RETURN) && focusSkill != null) { tryUnlock(focusSkill); return; }
        if (key == Keyboard.KEY_H || ch == 'h') overlay = overlay == OV_HELP ? OV_NONE : OV_HELP;
    }

    @Override
    public void updateScreen() { search.updateCursorCounter(); }

    // ------------------------------------------------------------------ drawing

    @Override
    public void drawScreen(int mx, int my, float pt) {
        Theme.sync();
        if (ClientData.version != seenVersion) {
            seenVersion = ClientData.version;
            cats = new ArrayList<>(ClientData.CATS.values());
            if (catId != null && !ClientData.CATS.containsKey(catId)) { catId = null; }
            if (catId == null && !cats.isEmpty()) selectCat(cats.get(0).id, false);
            refreshMatches();
        }
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0.016f : Math.min(0.1f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        animateCamera(dt);
        layout();
        buttons.clear();
        hoverSkill = null;

        Draw.begin(false);
        Draw.grad(0, 0, width, height, 0x88050310, 0xC0050310);
        Draw.end();

        long age = System.currentTimeMillis() - openT;
        float open = Math.min(1, age / 220f);
        float ease = 1 - (1 - open) * (1 - open) * (1 - open);
        GlStateManager.pushMatrix();
        if (open < 1) {
            float s = 0.94f + 0.06f * ease;
            GlStateManager.translate(width / 2f, height / 2f, 0);
            GlStateManager.scale(s, s, 1);
            GlStateManager.translate(-width / 2f, -height / 2f, 0);
        }
        drawPanel(mx, my);
        drawSidebar(mx, my);
        drawToolbar(mx, my);
        drawCanvas(mx, my);
        drawFooter(mx, my);
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        if (overlay != OV_NONE) drawOverlay(mx, my);
        GlStateManager.popMatrix();
        if (!status.isEmpty() && System.currentTimeMillis() - statusT < 4000) {
            float f = Math.min(1, (4000 - (System.currentTimeMillis() - statusT)) / 500f);
            int w = fontRenderer.getStringWidth(status) + 16, x = cx0 + (cw - w) / 2, y = cy0 + ch - 22;
            Draw.begin(false);
            Draw.rect(x, y, x + w, y + 16, Draw.alpha(0xE0100A1C, f));
            Draw.rect(x, y + 15, x + w, y + 16, Draw.alpha(Theme.ACCENT, f));
            Draw.end();
            fontRenderer.drawStringWithShadow(status, x + 8, y + 4, Draw.withA(0xFFFFFF, (int) (255 * f)) | 0x04000000);
        }
        if (overlay == OV_NONE) {
            for (Btn b : buttons) if (b.in(mx, my) && b.tip != null) { tooltip(Collections.singletonList(b.tip), mx, my); break; }
            GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
            if (hoverSkill != null) skillTooltip(cat(), hoverSkill, mx, my);
            else if (focusSkill != null && cat() != null && cat().skills.containsKey(focusSkill)) {
                SkillTree.Skill fs = cat().skills.get(focusSkill);
                skillTooltip(cat(), focusSkill, (int) (sxOf(fs.x) + radius(cat(), fs)), (int) syOf(fs.y));
            }
        }
    }

    private void animateCamera(float dt) {
        float k = Math.min(1, dt * 12);
        if (Math.abs(zoomTarget - zoom) > 1e-4f) {
            float wx = camX + (anchorX - (cx0 + cw / 2f)) / zoom, wy = camY + (anchorY - (cy0 + ch / 2f)) / zoom;
            zoom += (zoomTarget - zoom) * k;
            if (panTarget == null) { camX = wx - (anchorX - (cx0 + cw / 2f)) / zoom; camY = wy - (anchorY - (cy0 + ch / 2f)) / zoom; }
        }
        if (panTarget != null) {
            camX += (panTarget[0] - camX) * Math.min(1, dt * 8);
            camY += (panTarget[1] - camY) * Math.min(1, dt * 8);
            if (Math.abs(panTarget[0] - camX) + Math.abs(panTarget[1] - camY) < 0.3f) panTarget = null;
        }
        if (!search.isFocused() && overlay == OV_NONE) {
            float sp = 320 * dt / zoom;
            if (Keyboard.isKeyDown(Keyboard.KEY_LEFT) || Keyboard.isKeyDown(Keyboard.KEY_A)) { camX -= sp; panTarget = null; }
            if (Keyboard.isKeyDown(Keyboard.KEY_RIGHT) || Keyboard.isKeyDown(Keyboard.KEY_D)) { camX += sp; panTarget = null; }
            if (Keyboard.isKeyDown(Keyboard.KEY_UP) || Keyboard.isKeyDown(Keyboard.KEY_W)) { camY -= sp; panTarget = null; }
            if (Keyboard.isKeyDown(Keyboard.KEY_DOWN) || Keyboard.isKeyDown(Keyboard.KEY_S)) { camY += sp; panTarget = null; }
        }
    }

    private void drawPanel(int mx, int my) {
        Draw.begin(false);
        for (int i = 1; i <= 6; i++) Draw.rect(px - i, py - i, px + pw + i, py + ph + i, Draw.withA(Theme.ON, 22 - i * 3));
        Draw.grad(px, py, px + pw, py + ph, Theme.TOP | 0xFF000000, Theme.BOTTOM | 0xFF000000);
        Draw.border(px, py, px + pw, py + ph, 1, Theme.HOVER);
        for (int i = 0; i < 8; i++) Draw.rect(px + pw * i / 8.0, py, px + pw * (i + 1) / 8.0, py + 3, Theme.BAND[i]);
        Draw.gradH(px + 1, py + 3, px + pw - 1, py + 24, Draw.withA(Theme.ON, 70), Draw.withA(Theme.ON, 0));
        Draw.end();
        long t = System.currentTimeMillis();
        String star = "✦";
        fontRenderer.drawStringWithShadow(star, px + 8, py + 9, Draw.band(Theme.BAND, (t % 3600000L) / 2500f));
        fontRenderer.drawStringWithShadow(TextFormatting.BOLD + "Pride Skills", px + 19, py + 9, Theme.TEXT);
        int unlocked = 0, total = 0, pts = 0;
        for (SkillTree.Category c : cats) {
            total += c.skills.size();
            Progress.Cat pc = ClientData.PROG.cats.get(c.id);
            if (pc != null) unlocked += pc.skills.size();
            if (ClientData.PROG.open(c)) pts += Math.max(0, ClientData.PROG.available(c));
        }
        String sum = TextFormatting.GRAY + "" + cats.size() + " trees  ·  " + TextFormatting.WHITE + unlocked + TextFormatting.GRAY + "/" + total
                + " skills  ·  " + TextFormatting.GOLD + pts + TextFormatting.GRAY + " points to spend";
        int sw2 = fontRenderer.getStringWidth(sum);
        fontRenderer.drawStringWithShadow(sum, px + pw - sw2 - 22, py + 9, 0xFFFFFF);
        buttons.add(new Btn(px + pw - 16, py + 6, 12, 14, "✕", "Close (Esc)", false, () -> mc.displayGuiScreen(null)));
        drawBtn(buttons.get(buttons.size() - 1), mx, my);
    }

    private void drawBtn(Btn b, int mx, int my) {
        boolean h = b.in(mx, my);
        Draw.begin(false);
        Draw.grad(b.x, b.y, b.x + b.w, b.y + b.h, h ? Theme.HOVER : b.on ? Theme.ON : Theme.BUTTON, h ? Theme.ON : Theme.TILE);
        Draw.border(b.x, b.y, b.x + b.w, b.y + b.h, 1, h ? Theme.ACCENT : Draw.withA(Theme.DIM, 120));
        Draw.end();
        int w = fontRenderer.getStringWidth(b.label);
        fontRenderer.drawStringWithShadow(b.label, b.x + (b.w - w) / 2f, b.y + (b.h - 8) / 2f, h ? 0xFFFFFF : Theme.TEXT);
    }

    // ------------------------------------------------------------------ sidebar

    /** rows: {Category or String header, y} */
    private List<Object[]> sideRows() {
        List<Object[]> rows = new ArrayList<>();
        int maxScroll = 0;
        String pack = null;
        int y = 0;
        for (SkillTree.Category c : cats) {
            if (!c.packTitle.equals(pack)) { pack = c.packTitle; rows.add(new Object[]{pack, y}); y += 13; }
            rows.add(new Object[]{c, y});
            y += 21;
        }
        maxScroll = Math.max(0, y - sh + 4);
        sideScroll = Math.max(0, Math.min(maxScroll, sideScroll));
        for (Object[] r : rows) r[1] = sy0 + 2 + (int) r[1] - (int) sideScroll;
        return rows;
    }

    private void drawSidebar(int mx, int my) {
        Draw.begin(false);
        Draw.rect(sx0, sy0, sx0 + sw, sy0 + sh, 0x60000000);
        Draw.border(sx0, sy0, sx0 + sw, sy0 + sh, 1, Draw.withA(Theme.HOVER, 200));
        Draw.end();
        Draw.scissor(sx0 + 1, sy0 + 1, sw - 2, sh - 2);
        String q = search.getText().trim().toLowerCase(Locale.ROOT);
        long t = System.currentTimeMillis();
        for (Object[] row : sideRows()) {
            int y = (int) row[1];
            if (y > sy0 + sh || y < sy0 - 22) continue;
            if (row[0] instanceof String) {
                fontRenderer.drawString(trim(((String) row[0]).toUpperCase(Locale.ROOT), sw - 10), sx0 + 5, y + 3, Theme.DIM);
                continue;
            }
            SkillTree.Category c = (SkillTree.Category) row[0];
            boolean sel = c.id.equals(catId), h = mx >= sx0 && mx < sx0 + sw && my >= y && my < y + 20 && my >= sy0 && my < sy0 + sh;
            boolean openC = ClientData.PROG.open(c);
            Draw.begin(false);
            if (sel) { Draw.gradH(sx0 + 1, y, sx0 + sw - 1, y + 20, Draw.withA(Theme.ON, 200), Draw.withA(Theme.ON, 40)); Draw.rect(sx0 + 1, y, sx0 + 3, y + 20, Draw.band(Theme.BAND, (t % 3600000L) / 3000f)); }
            else if (h) Draw.rect(sx0 + 1, y, sx0 + sw - 1, y + 20, Draw.withA(Theme.HOVER, 200));
            Draw.end();
            icon(c.icon, sx0 + 13, y + 10, 16, !openC);
            int avail = openC ? ClientData.PROG.available(c) : 0;
            String name = (openC ? "" : TextFormatting.DARK_GRAY + "✖ ") + c.title;
            int badgeW = avail > 0 ? fontRenderer.getStringWidth(String.valueOf(avail)) + 8 : 0;
            fontRenderer.drawStringWithShadow(trim(name, sw - 30 - badgeW), sx0 + 24, y + 2, sel ? 0xFFFFFF : openC ? Theme.TEXT : 0xFF777080);
            Progress.Cat pc = ClientData.PROG.cats.get(c.id);
            String sub = "Lv " + ClientData.PROG.level(c) + "  ·  " + (pc == null ? 0 : pc.skills.size()) + "/" + c.skills.size();
            if (!q.isEmpty()) { int n = countMatches(c, q); if (n > 0) sub += TextFormatting.AQUA + "  ⌕" + n; }
            GlStateManager.pushMatrix();
            GlStateManager.translate(sx0 + 24, y + 12, 0);
            GlStateManager.scale(0.75, 0.75, 1);
            fontRenderer.drawString(sub, 0, 0, Theme.DIM);
            GlStateManager.popMatrix();
            if (avail > 0) {
                int bx = sx0 + sw - 6 - badgeW;
                float pulse = 0.6f + 0.4f * (float) Math.sin(t / 300.0);
                Draw.begin(false);
                Draw.rect(bx, y + 5, bx + badgeW, y + 15, Draw.mix(0xFFB07A10, Theme.GOLD, pulse));
                Draw.end();
                fontRenderer.drawString(String.valueOf(avail), bx + 4, y + 6, 0xFF2A1A00);
            }
        }
        Draw.noScissor();
    }

    private String trim(String s, int w) { return fontRenderer.getStringWidth(s) <= w ? s : fontRenderer.trimStringToWidth(s, w - 6) + "…"; }

    // ------------------------------------------------------------------ toolbar

    private void drawToolbar(int mx, int my) {
        int y = py + 28;
        Draw.begin(false);
        Draw.rect(cx0, y, cx0 + 140, y + 16, 0x90000000);
        Draw.border(cx0, y, cx0 + 140, y + 16, 1, search.isFocused() ? Theme.ACCENT2 : Draw.withA(Theme.DIM, 120));
        Draw.end();
        fontRenderer.drawString("⌕", cx0 + 4, y + 4, Theme.DIM);
        search.x = cx0 + 14; search.y = y + 4; search.width = 120;
        if (search.getText().isEmpty() && !search.isFocused()) fontRenderer.drawString("Search skills  ( / )", cx0 + 14, y + 4, 0xFF5E5870);
        search.drawTextBox();
        int x = cx0 + 146;
        if (!search.getText().trim().isEmpty()) {
            String m = matches.isEmpty() ? TextFormatting.RED + "no match" : (matchIdx + 1) + "/" + matches.size() + "  ↵";
            fontRenderer.drawStringWithShadow(m, x, y + 4, Theme.ACCENT2);
            x += fontRenderer.getStringWidth(m) + 8;
        }
        SkillTree.Category c = cat();
        String[][] defs = {
                {"⤢ Fit", "Fit the whole tree (F)"},
                {"⌖ Root", "Centre on the starting skills"},
                {"★ How to earn", "Where this tree's experience comes from"},
                {"♥ Bonuses", "Everything your skills give you right now"},
                {"⟲ Respec", ClientData.allowRespec ? "Refund all points of this tree" + (ClientData.respecCost > 0 ? " (costs " + ClientData.respecCost + " levels)" : "") : "Respec is off on this server"},
                {"?", "Help + controls (H)"}};
        Runnable[] runs = {() -> fit(false), this::centerRoot, () -> { overlay = OV_SOURCES; overlayScroll = 0; },
                () -> { overlay = OV_BONUS; overlayScroll = 0; }, () -> { if (c != null && ClientData.allowRespec) overlay = OV_RESPEC; }, () -> overlay = OV_HELP};
        int bx = cx0 + cw;
        for (int i = defs.length - 1; i >= 0; i--) {
            int w = fontRenderer.getStringWidth(defs[i][0]) + 10;
            bx -= w;
            if (bx < x) break;
            Btn b = new Btn(bx, y, w, 16, defs[i][0], defs[i][1], false, runs[i]);
            buttons.add(b);
            drawBtn(b, mx, my);
            bx -= 3;
        }
    }

    private void centerRoot() {
        SkillTree.Category c = cat();
        if (c == null) return;
        float x = 0, y = 0;
        int n = 0;
        for (SkillTree.Skill s : c.skills.values()) if (s.root) { x += s.x; y += s.y; n++; }
        panTarget = n == 0 ? new float[]{0, 0} : new float[]{x / n, y / n};
        zoomTarget = Math.max(zoomTarget, 1f);
        anchorX = cx0 + cw / 2f; anchorY = cy0 + ch / 2f;
    }

    // ------------------------------------------------------------------ canvas

    private void drawCanvas(int mx, int my) {
        SkillTree.Category c = cat();
        long now = System.currentTimeMillis();
        float t = (now % 3600000L) / 1000f;
        Draw.scissor(cx0, cy0, cw, ch);
        drawBackground(c, t);
        if (c == null) {
            drawCenteredString(fontRenderer, "No skill trees loaded (is Pride Skills on the server?)", cx0 + cw / 2, cy0 + ch / 2, Theme.DIM);
            Draw.noScissor();
            return;
        }
        Progress pr = ClientData.PROG;
        float fade = Math.min(1, (now - catT) / 260f);
        boolean searching = !search.getText().trim().isEmpty();
        Set<String> match = new HashSet<>(matches);
        boolean anim = PSConfig.client.animations, glowOn = PSConfig.client.glow;

        // hover detection (topmost wins = last drawn)
        if (overlay == OV_NONE && inCanvas(mx, my) && !dragMoved && !minimapArea(mx, my))
            for (SkillTree.Skill s : c.skills.values()) {
                float r = radius(c, s) * 1.15f;
                float dx = mx - sxOf(s.x), dy = my - syOf(s.y);
                if (dx * dx + dy * dy <= r * r) hoverSkill = s.id;
            }

        // connections
        Map<String, Integer> st = new HashMap<>();
        for (SkillTree.Skill s : c.skills.values()) st.put(s.id, pr.state(c, s.id));
        float lw = Math.max(1.2f, 2.2f * zoom);
        if (glowOn) {
            Draw.begin(true);
            for (String[] e : c.edges) {
                int a = st.get(e[0]), b = st.get(e[1]);
                if (a == Progress.UNLOCKED && b == Progress.UNLOCKED) {
                    SkillTree.Skill s1 = c.skills.get(e[0]), s2 = c.skills.get(e[1]);
                    int col = Draw.band(Theme.BAND, (s1.x + s1.y) / 160f + t / 5);
                    Draw.beam(sxOf(s1.x), syOf(s1.y), sxOf(s2.x), syOf(s2.y), lw * 5, Draw.withA(col, (int) (90 * fade)));
                }
            }
            Draw.end();
        }
        Draw.begin(false);
        for (String[] e : c.edges) {
            SkillTree.Skill s1 = c.skills.get(e[0]), s2 = c.skills.get(e[1]);
            int a = st.get(e[0]), b = st.get(e[1]);
            float x1 = sxOf(s1.x), y1 = syOf(s1.y), x2 = sxOf(s2.x), y2 = syOf(s2.y);
            int c1, c2;
            if (a == Progress.UNLOCKED && b == Progress.UNLOCKED) {
                c1 = Draw.band(Theme.BAND, (s1.x + s1.y) / 160f + t / 5); c2 = Draw.band(Theme.BAND, (s2.x + s2.y) / 160f + t / 5);
            } else if (a == Progress.UNLOCKED || b == Progress.UNLOCKED) {
                int lit = 0xFFE8B84A, dim = 0xFF6A5A3A;
                c1 = a == Progress.UNLOCKED ? lit : dim; c2 = b == Progress.UNLOCKED ? lit : dim;
            } else { c1 = c2 = 0xFF3C3748; }
            if (searching && !(match.contains(e[0]) || match.contains(e[1]))) { c1 = Draw.alpha(c1, 0.35f); c2 = Draw.alpha(c2, 0.35f); }
            Draw.line(x1, y1, x2, y2, lw, Draw.alpha(c1, fade), Draw.alpha(c2, fade));
            if ("u".equals(e[2])) arrow(x1, y1, x2, y2, lw, Draw.alpha(c2, fade));
        }
        for (String[] e : c.exEdges) {
            SkillTree.Skill s1 = c.skills.get(e[0]), s2 = c.skills.get(e[1]);
            float x1 = sxOf(s1.x), y1 = syOf(s1.y), x2 = sxOf(s2.x), y2 = syOf(s2.y);
            int dashes = Math.max(2, (int) (Math.hypot(x2 - x1, y2 - y1) / (8 * Math.max(0.6f, zoom))));
            for (int i = 0; i < dashes; i += 2) {
                float f1 = i / (float) dashes, f2 = Math.min(1, (i + 1) / (float) dashes);
                Draw.line(x1 + (x2 - x1) * f1, y1 + (y2 - y1) * f1, x1 + (x2 - x1) * f2, y1 + (y2 - y1) * f2, Math.max(1, lw * 0.7f), Draw.alpha(0xC0E0405A, fade));
            }
        }
        Draw.end();
        // energy flowing along unlocked paths
        if (anim && glowOn) {
            Draw.begin(true);
            for (String[] e : c.edges) {
                if (st.get(e[0]) != Progress.UNLOCKED || st.get(e[1]) != Progress.UNLOCKED) continue;
                SkillTree.Skill s1 = c.skills.get(e[0]), s2 = c.skills.get(e[1]);
                float len = (float) Math.hypot(s2.x - s1.x, s2.y - s1.y);
                float ph2 = ((t * 40 / Math.max(20, len)) + (s1.x * 7 + s2.y * 3) % 1) % 1;
                for (int k = 0; k < 2; k++) {
                    float f = (ph2 + k * 0.5f) % 1;
                    float x = sxOf(s1.x + (s2.x - s1.x) * f), y = syOf(s1.y + (s2.y - s1.y) * f);
                    Draw.glow(x, y, 3.5f * Math.max(0.7f, zoom), Draw.withA(0xFFFFFF, (int) (200 * fade)), 0x00FFFFFF);
                }
            }
            Draw.end();
        }

        // nodes
        for (SkillTree.Skill s : c.skills.values()) {
            float x = sxOf(s.x), y = syOf(s.y), r = radius(c, s);
            if (x < cx0 - r * 3 || x > cx0 + cw + r * 3 || y < cy0 - r * 3 || y > cy0 + ch + r * 3) continue;
            Long sk = shakes.get(s.id);
            if (sk != null) { long a = now - sk; if (a < 420) x += (float) Math.sin(a * 0.08) * 4 * (1 - a / 420f); else shakes.remove(s.id); }
            float h = hover.getOrDefault(s.id, 0f);
            h += ((s.id.equals(hoverSkill) || s.id.equals(focusSkill) ? 1 : 0) - h) * 0.25f;
            hover.put(s.id, h);
            drawNode(c, s, x, y, r * (1 + 0.14f * h), st.get(s.id), h, searching ? match.contains(s.id) ? 1 : -1 : 0, fade, t);
        }
        // labels
        if (zoom >= PSConfig.client.labelZoom)
            for (SkillTree.Skill s : c.skills.values()) {
                float x = sxOf(s.x), y = syOf(s.y) + radius(c, s) + 3;
                if (x < cx0 - 60 || x > cx0 + cw + 60 || y < cy0 - 20 || y > cy0 + ch) continue;
                String title = trim(c.def(s).title, (int) (70 * zoom));
                GlStateManager.pushMatrix();
                GlStateManager.translate(x, y, 0);
                GlStateManager.scale(0.75, 0.75, 1);
                int w = fontRenderer.getStringWidth(title);
                fontRenderer.drawStringWithShadow(title, -w / 2f, 0, st.get(s.id) == Progress.UNLOCKED ? Theme.TEXT : Theme.DIM);
                GlStateManager.popMatrix();
            }
        // unlock bursts
        Iterator<Object[]> it = bursts.iterator();
        Draw.begin(true);
        while (it.hasNext()) {
            Object[] b = it.next();
            long a = now - (long) b[2];
            if (a > 1000 || !c.id.equals(b[0])) { if (a > 1000) it.remove(); continue; }
            SkillTree.Skill s = c.skills.get((String) b[1]);
            if (s == null) continue;
            float e = a / 1000f, x = sxOf(s.x), y = syOf(s.y), r = radius(c, s);
            Draw.glow(x, y, r * (1.2f + e), Draw.withA(0xFFFFFF, (int) (220 * (1 - e) * (1 - e))), 0x00FFFFFF);
            Draw.ring(x, y, r * (1 + 3.2f * e), Math.max(1.5f, 3 * zoom * (1 - e)), Draw.withA(Draw.band(Theme.BAND, e), (int) (255 * (1 - e))));
            for (int i = 0; i < 16; i++) {
                double ang = i * Math.PI / 8 + e * 1.5;
                float d = r * (1 + 4.5f * (float) Math.sqrt(e));
                Draw.glow(x + Math.cos(ang) * d, y + Math.sin(ang) * d, Math.max(1.5f, 3.2f * zoom * (1 - e)), Draw.withA(Theme.BAND[i % 8], (int) (255 * (1 - e))), 0);
            }
        }
        Draw.end();
        if (!pr.open(c)) {
            Draw.begin(false);
            Draw.rect(cx0, cy0, cx0 + cw, cy0 + ch, 0x90000000);
            Draw.end();
            drawCenteredString(fontRenderer, TextFormatting.RED + "✖ This tree is locked", cx0 + cw / 2, cy0 + ch / 2 - 10, 0xFFFFFF);
            drawCenteredString(fontRenderer, TextFormatting.GRAY + "It opens through a quest, an item or an admin (/prideskills category unlock)", cx0 + cw / 2, cy0 + ch / 2 + 4, 0xFFFFFF);
        }
        if (PSConfig.client.minimap) drawMinimap(c, st, mx, my);
        // vignette + frame
        Draw.begin(false);
        Draw.grad(cx0, cy0, cx0 + cw, cy0 + 18, 0x70000000, 0);
        Draw.grad(cx0, cy0 + ch - 18, cx0 + cw, cy0 + ch, 0, 0x70000000);
        Draw.gradH(cx0, cy0, cx0 + 18, cy0 + ch, 0x60000000, 0);
        Draw.gradH(cx0 + cw - 18, cy0, cx0 + cw, cy0 + ch, 0, 0x60000000);
        Draw.end();
        Draw.noScissor();
        Draw.begin(false);
        Draw.border(cx0 - 1, cy0 - 1, cx0 + cw + 1, cy0 + ch + 1, 1, Theme.HOVER);
        Draw.end();
    }

    private float radius(SkillTree.Category c, SkillTree.Skill s) { return 13 * c.def(s).size * zoom; }

    private void arrow(float x1, float y1, float x2, float y2, float w, int col) {
        float mxp = (x1 + x2) / 2, myp = (y1 + y2) / 2;
        double ang = Math.atan2(y2 - y1, x2 - x1);
        float s = Math.max(3, w * 2.5f);
        Draw.poly(mxp, myp, s, 3, 1, ang, col, col);
    }

    private void drawBackground(SkillTree.Category c, float t) {
        Draw.begin(false);
        Draw.grad(cx0, cy0, cx0 + cw, cy0 + ch, 0xFF0B0716, 0xFF05030A);
        Draw.end();
        boolean par = PSConfig.client.parallaxBackground;
        // category art, tiled, slow parallax
        if (c != null && !c.background.isEmpty() && texOk(c.background)) {
            mc.getTextureManager().bindTexture(new ResourceLocation(c.background));
            GlStateManager.enableBlend();
            GlStateManager.color(1, 1, 1, 0.16f);
            float f = par ? 0.35f : 0;
            int tile = 32;
            int ox = (int) Math.floorMod((int) (-camX * zoom * f), tile), oy = (int) Math.floorMod((int) (-camY * zoom * f), tile);
            for (int x = cx0 - tile + ox; x < cx0 + cw; x += tile)
                for (int y = cy0 - tile + oy; y < cy0 + ch; y += tile) drawModalRectWithCustomSizedTexture(x, y, 0, 0, tile, tile, tile, tile);
            GlStateManager.color(1, 1, 1, 1);
        }
        // nebula clouds
        Draw.begin(true);
        for (int i = 0; i < 5; i++) {
            float f = par ? 0.06f + i * 0.02f : 0;
            float nx = cx0 + cw * ((0.2f + i * 0.17f) % 1) - camX * zoom * f + (float) Math.sin(t * 0.07 + i) * 20;
            float ny = cy0 + ch * ((0.3f + i * 0.29f) % 1) - camY * zoom * f + (float) Math.cos(t * 0.05 + i * 2) * 14;
            Draw.glow(nx, ny, 120 + i * 30, Draw.withA(Theme.BAND[(i * 3 + 5) % 8], 26), 0);
        }
        // stars, three depths
        for (float[] s : stars) {
            float f = par ? 0.08f + s[2] * 0.18f : 0;
            float x = ((s[0] - camX * zoom * f) % 1024 + 1024) % 1024, y = ((s[1] - camY * zoom * f) % 1024 + 1024) % 1024;
            if (x > cw || y > ch) continue;
            float tw = PSConfig.client.animations ? 0.45f + 0.55f * (float) Math.abs(Math.sin(t * s[4] + s[3])) : 0.8f;
            int col = s[5] < 5 ? 0xFFFFFF : Theme.BAND[(int) s[5]] & 0xFFFFFF;
            float size = 0.6f + s[2] * 0.5f;
            Draw.rect(cx0 + x - size, cy0 + y - size, cx0 + x + size, cy0 + y + size, Draw.withA(col, (int) (200 * tw)));
        }
        Draw.end();
    }

    private boolean texOk(String path) {
        return TEX_OK.computeIfAbsent(path, p -> {
            try { mc.getResourceManager().getResource(new ResourceLocation(p)); return true; } catch (Exception e) { return false; }
        });
    }

    private void drawNode(SkillTree.Category c, SkillTree.Skill s, float x, float y, float r, int state, float hov, int match, float fade, float t) {
        SkillTree.Def d = c.def(s);
        boolean anim = PSConfig.client.animations;
        float pulse = anim ? 0.5f + 0.5f * (float) Math.sin(t * 3.2 + s.x * 0.05) : 0.7f;
        boolean afford = state == Progress.AVAILABLE && ClientData.PROG.whyNot(c, s.id) == null;
        int border, fillC, fillE, glow = 0;
        float glowA = 0;
        switch (state) {
            case Progress.UNLOCKED:
                border = Draw.band(Theme.BAND, (s.x + s.y) / 160f + t / 5);
                fillC = Draw.mix(Theme.ON, 0xFFFFFFFF, 0.25f); fillE = Draw.mix(Theme.ON, 0xFF000000, 0.35f);
                glow = border; glowA = 0.55f;
                break;
            case Progress.AVAILABLE:
                border = afford ? Draw.mix(0xFFB8860B, Theme.GOLD, pulse) : 0xFF8A7040;
                fillC = Theme.HOVER; fillE = Theme.TILE;
                glow = Theme.GOLD; glowA = afford ? 0.3f + 0.4f * pulse : 0.16f;
                break;
            case Progress.EXCLUDED:
                border = 0xFF7A2A36; fillC = 0xFF3A1A20; fillE = 0xFF1E0C10;
                break;
            default:
                border = Theme.LOCKED; fillC = 0xFF26222F; fillE = 0xFF141119;
        }
        float dim = match < 0 ? 0.3f : 1;
        border = Draw.alpha(border, fade * dim); fillC = Draw.alpha(fillC, fade * dim); fillE = Draw.alpha(fillE, fade * dim);
        GlStateManager.disableDepth();
        if (PSConfig.client.glow && glowA > 0) {
            Draw.begin(true);
            Draw.glow(x, y, r * (2.0f + 0.3f * hov), Draw.withA(glow, (int) (255 * glowA * fade * dim)), 0);
            Draw.end();
        }
        Draw.begin(false);
        int pts; double inner, rot, rr = r;
        switch (d.frame) {
            case "challenge": pts = 8; inner = 0.78; rot = -Math.PI / 2; rr = r * 1.12; break;
            case "goal": pts = 24; inner = 1; rot = 0; break;
            default: pts = 4; inner = 1; rot = Math.PI / 4; rr = r * 1.25;
        }
        Draw.poly(x, y, rr, pts, inner, rot, fillC, fillE);
        Draw.polyRing(x, y, rr, pts, inner, rot, Math.max(1.4, 2.2 * zoom), border);
        if (hov > 0.05f) Draw.polyRing(x, y, rr + 2.5 * zoom, pts, inner, rot, Math.max(1, zoom), Draw.withA(0xFFFFFF, (int) (160 * hov)));
        if (match > 0) Draw.ring(x, y, (float) rr + 5 * zoom + pulse * 2, Math.max(1, 1.5f * zoom), Draw.withA(Theme.ACCENT2, (int) (220 * fade)));
        Draw.end();
        GlStateManager.enableDepth();
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        icon(d.icon, x, y, r * 1.25f, state == Progress.LOCKED || state == Progress.EXCLUDED || match < 0);
        GlStateManager.disableDepth();
        if (state == Progress.EXCLUDED) {
            Draw.begin(false);
            Draw.line(x - r * 0.6, y - r * 0.6, x + r * 0.6, y + r * 0.6, Math.max(1.5, 2.5 * zoom), 0xE0E0405A);
            Draw.line(x + r * 0.6, y - r * 0.6, x - r * 0.6, y + r * 0.6, Math.max(1.5, 2.5 * zoom), 0xE0E0405A);
            Draw.end();
        }
        if (d.cost != 1 && zoom > 0.6f && state != Progress.UNLOCKED) {
            String cs = String.valueOf(d.cost);
            GlStateManager.pushMatrix();
            GlStateManager.translate(x + r * 0.7f, y + r * 0.45f, 0);
            GlStateManager.scale(0.75, 0.75, 1);
            fontRenderer.drawStringWithShadow(cs, 0, 0, Theme.GOLD);
            GlStateManager.popMatrix();
        }
        GlStateManager.enableDepth();
    }

    /** item / effect / texture icon centred at (x, y), size = edge length in GUI pixels */
    private void icon(SkillTree.Icon ic, float x, float y, float size, boolean dark) {
        if (ic == null) return;
        GlStateManager.color(1, 1, 1, 1);
        if (ic.type.equals("effect")) {
            Potion p = Compat.potion(ic.value);
            if (p != null && p.hasStatusIcon()) {
                mc.getTextureManager().bindTexture(GuiContainer.INVENTORY_BACKGROUND);
                int idx = p.getStatusIconIndex();
                GlStateManager.enableBlend();
                if (dark) GlStateManager.color(0.35f, 0.33f, 0.4f, 1);
                GlStateManager.pushMatrix();
                GlStateManager.translate(x, y, 0);
                GlStateManager.scale(size / 18f, size / 18f, 1);
                drawTexturedModalRect(-9, -9, idx % 8 * 18, 198 + idx / 8 * 18, 18, 18);
                GlStateManager.popMatrix();
                GlStateManager.color(1, 1, 1, 1);
                return;
            }
        } else if (ic.type.equals("texture") && texOk(ic.value)) {
            mc.getTextureManager().bindTexture(new ResourceLocation(ic.value));
            if (dark) GlStateManager.color(0.35f, 0.33f, 0.4f, 1);
            drawModalRectWithCustomSizedTexture((int) (x - size / 2), (int) (y - size / 2), 0, 0, (int) size, (int) size, size, size);
            GlStateManager.color(1, 1, 1, 1);
            return;
        }
        ItemStack st = iconStack(ic);
        if (st.isEmpty()) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, 0);
            GlStateManager.scale(size / 12f, size / 12f, 1);
            int w = fontRenderer.getStringWidth("✦");
            fontRenderer.drawStringWithShadow("✦", -w / 2f, -4, dark ? 0xFF555060 : Theme.ACCENT);
            GlStateManager.popMatrix();
            return;
        }
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0);
        float k = size / 16f;
        GlStateManager.scale(k, k, k);
        RenderHelper.enableGUIStandardItemLighting();
        itemRender.renderItemAndEffectIntoGUI(st, -8, -8);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.popMatrix();
        if (dark) {
            GlStateManager.disableDepth();
            Draw.begin(false);
            Draw.rect(x - size / 2, y - size / 2, x + size / 2, y + size / 2, 0x9A0C0A12);
            Draw.end();
            GlStateManager.enableDepth();
        }
    }

    // ------------------------------------------------------------------ minimap

    private int[] mmRect() { int w = Math.max(60, Math.min(112, cw / 5)), h = w * 5 / 8; return new int[]{cx0 + cw - w - 6, cy0 + ch - h - 6, w, h}; }

    private boolean minimapArea(int mx, int my) {
        if (!PSConfig.client.minimap) return false;
        int[] m = mmRect();
        return mx >= m[0] && mx < m[0] + m[2] && my >= m[1] && my < m[1] + m[3];
    }

    private boolean minimapHit(int mx, int my) {
        SkillTree.Category c = cat();
        if (c == null || c.skills.isEmpty() || !minimapArea(mx, my)) return false;
        int[] m = mmRect();
        float[] b = bounds(c);
        float sc = mmScale(b, m);
        panTarget = new float[]{b[0] + (mx - m[0] - 4) / sc, b[1] + (my - m[1] - 4) / sc};
        click(1.8f);
        return true;
    }

    private static float mmScale(float[] b, int[] m) { return Math.min((m[2] - 8) / Math.max(1, b[2] - b[0]), (m[3] - 8) / Math.max(1, b[3] - b[1])); }

    private void drawMinimap(SkillTree.Category c, Map<String, Integer> st, int mx, int my) {
        if (c.skills.isEmpty()) return;
        int[] m = mmRect();
        float[] b = bounds(c);
        float sc = mmScale(b, m);
        Draw.begin(false);
        Draw.rect(m[0], m[1], m[0] + m[2], m[1] + m[3], minimapArea(mx, my) ? 0xC0140E22 : 0xA00A0612);
        Draw.border(m[0], m[1], m[0] + m[2], m[1] + m[3], 1, Draw.withA(Theme.ACCENT, 140));
        for (String[] e : c.edges) {
            SkillTree.Skill s1 = c.skills.get(e[0]), s2 = c.skills.get(e[1]);
            Draw.line(m[0] + 4 + (s1.x - b[0]) * sc, m[1] + 4 + (s1.y - b[1]) * sc, m[0] + 4 + (s2.x - b[0]) * sc, m[1] + 4 + (s2.y - b[1]) * sc, 0.6, 0x50FFFFFF, 0x50FFFFFF);
        }
        for (SkillTree.Skill s : c.skills.values()) {
            int stt = st.get(s.id);
            int col = stt == Progress.UNLOCKED ? Theme.ACCENT : stt == Progress.AVAILABLE ? Theme.GOLD : stt == Progress.EXCLUDED ? 0xFF7A2A36 : 0xFF5A5468;
            float x = m[0] + 4 + (s.x - b[0]) * sc, y = m[1] + 4 + (s.y - b[1]) * sc;
            Draw.rect(x - 1, y - 1, x + 1, y + 1, col);
        }
        float vx1 = m[0] + 4 + (camX - cw / 2f / zoom - b[0]) * sc, vy1 = m[1] + 4 + (camY - ch / 2f / zoom - b[1]) * sc;
        float vx2 = vx1 + cw / zoom * sc, vy2 = vy1 + ch / zoom * sc;
        vx1 = Math.max(m[0], vx1); vy1 = Math.max(m[1], vy1); vx2 = Math.min(m[0] + m[2], vx2); vy2 = Math.min(m[1] + m[3], vy2);
        if (vx2 > vx1 && vy2 > vy1) Draw.border(vx1, vy1, vx2, vy2, 1, 0xC0FFFFFF);
        Draw.end();
    }

    // ------------------------------------------------------------------ footer: level / xp / points

    private void drawFooter(int mx, int my) {
        SkillTree.Category c = cat();
        int y = py + ph - 26, x = cx0, w = cw;
        Draw.begin(false);
        Draw.grad(x, y, x + w, y + 22, Draw.withA(Theme.TILE, 230), Draw.withA(Theme.BOTTOM, 230));
        Draw.border(x, y, x + w, y + 22, 1, Draw.withA(Theme.HOVER, 220));
        Draw.end();
        if (c == null) return;
        Progress pr = ClientData.PROG;
        Progress.Cat pc = pr.cats.get(c.id);
        double[] li = c.levelInfo(pc == null ? 0 : pc.xp);
        icon(c.icon, x + 12, y + 11, 16, !pr.open(c));
        String head = TextFormatting.BOLD + c.title + TextFormatting.RESET + TextFormatting.GRAY + "  Lv " + TextFormatting.WHITE + (int) li[0];
        fontRenderer.drawStringWithShadow(head, x + 24, y + 7, Theme.TEXT);
        int avail0 = pr.available(c);
        String pts0 = (avail0 > 0 ? "\u2605 " + avail0 : "\u2605 0") + " point" + (avail0 == 1 ? "" : "s") + "  \u00b7  " + pr.spent(c) + " spent  \u00b7  " + (pc == null ? 0 : pc.skills.size()) + "/" + c.skills.size() + " skills";
        int bx = x + 30 + fontRenderer.getStringWidth(head), bw = Math.max(30, Math.min(170, w - (bx - x) - fontRenderer.getStringWidth(pts0) - 20));
        float frac = li[2] <= 0 ? 1 : (float) (li[1] / li[2]);
        long t = System.currentTimeMillis();
        Draw.begin(false);
        Draw.rect(bx, y + 7, bx + bw, y + 15, 0xFF0A0710);
        int segs = Math.max(1, (int) (bw * frac / 3));
        for (int i = 0; i < segs; i++) {
            float f0 = i / (float) segs, f1 = (i + 1) / (float) segs;
            Draw.rect(bx + bw * frac * f0, y + 8, bx + bw * frac * f1, y + 14, Draw.band(Theme.BAND, f0 * frac - (t % 3600000L) / 4000f));
        }
        Draw.rect(bx, y + 8, bx + bw * frac, y + 10, 0x40FFFFFF);
        Draw.border(bx, y + 7, bx + bw, y + 15, 1, Draw.withA(Theme.DIM, 160));
        Draw.end();
        String xp = li[2] <= 0 ? "MAX" : String.format(Locale.ROOT, "%.0f / %.0f xp", li[1], li[2]);
        GlStateManager.pushMatrix();
        GlStateManager.translate(bx + bw / 2f, y + 16.5f, 0);
        GlStateManager.scale(0.6, 0.6, 1);
        fontRenderer.drawString(xp, -fontRenderer.getStringWidth(xp) / 2, 0, Theme.DIM);
        GlStateManager.popMatrix();
        int avail = pr.available(c);
        String pts = (avail > 0 ? TextFormatting.GOLD + "★ " + avail : TextFormatting.GRAY + "★ 0") + TextFormatting.GRAY + " point" + (avail == 1 ? "" : "s")
                + "  ·  " + pr.spent(c) + " spent  ·  " + (pc == null ? 0 : pc.skills.size()) + "/" + c.skills.size() + " skills";
        fontRenderer.drawStringWithShadow(pts, x + w - fontRenderer.getStringWidth(pts) - 8, y + 7, 0xFFFFFF);
        if (mx >= bx && mx < bx + bw && my >= y + 5 && my < y + 17)
            tooltipLater = Arrays.asList(TextFormatting.GOLD + "Level " + (int) li[0] + (c.levelLimit < 10000 ? " / " + c.levelLimit : ""),
                    TextFormatting.GRAY + "Every level = 1 skill point", TextFormatting.GRAY + String.format(Locale.ROOT, "Total experience: %.0f", pc == null ? 0 : pc.xp));
        if (tooltipLater != null) { tooltip(tooltipLater, mx, my); tooltipLater = null; }
    }

    private List<String> tooltipLater;

    // ------------------------------------------------------------------ tooltips

    private void skillTooltip(SkillTree.Category c, String id, int mx, int my) {
        if (c == null) return;
        SkillTree.Skill s = c.skills.get(id);
        SkillTree.Def d = c.def(s);
        Progress pr = ClientData.PROG;
        int state = pr.state(c, id);
        List<String> l = new ArrayList<>();
        TextFormatting tc = state == Progress.UNLOCKED ? TextFormatting.LIGHT_PURPLE : state == Progress.AVAILABLE ? TextFormatting.GOLD : state == Progress.EXCLUDED ? TextFormatting.RED : TextFormatting.GRAY;
        l.add(tc + "" + TextFormatting.BOLD + d.title);
        l.add(TextFormatting.DARK_GRAY + Describe.frame(d.frame) + (s.root ? "  ·  starting skill" : ""));
        if (!d.description.isEmpty()) for (String line : fontRenderer.listFormattedStringToWidth(d.description.replace("\\n", "\n"), 210)) l.add(TextFormatting.GRAY + line);
        boolean any = false;
        for (SkillTree.Reward r : d.rewards) { String t = Describe.reward(r); if (t != null) { if (!any) { l.add(""); any = true; } l.add(t); } }
        l.add("");
        String cost = TextFormatting.GOLD + "Cost: " + d.cost + " point" + (d.cost == 1 ? "" : "s");
        if (d.requiredPoints > 0) cost += TextFormatting.GRAY + "  ·  needs " + d.requiredPoints + " spent";
        l.add(cost);
        String why = pr.whyNot(c, id);
        if (state == Progress.UNLOCKED) l.add(TextFormatting.GREEN + "✔ Unlocked");
        else if (why == null) l.add(TextFormatting.YELLOW + "▶ Click to unlock");
        else l.add(TextFormatting.RED + why);
        tooltip(l, mx, my);
    }

    private void tooltip(List<String> lines, int mx, int my) {
        int w = 0;
        for (String s : lines) w = Math.max(w, fontRenderer.getStringWidth(s));
        int h = lines.size() * 10 + 6;
        int x = mx + 12, y = my - 8;
        if (x + w + 12 > width) x = mx - w - 18;
        if (y + h + 4 > height) y = height - h - 4;
        y = Math.max(4, y);
        GlStateManager.disableDepth();
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, 0, 400);
        Draw.begin(false);
        Draw.grad(x - 4, y - 4, x + w + 6, y + h, 0xF5120C20, 0xF5080512);
        Draw.border(x - 4, y - 4, x + w + 6, y + h, 1, Theme.ON);
        Draw.gradH(x - 4, y - 4, x + w + 6, y - 3, Theme.ACCENT, Theme.ACCENT2);
        Draw.end();
        int yy = y;
        for (String s : lines) { fontRenderer.drawStringWithShadow(s, x + 1, yy, 0xFFFFFF); yy += 10; }
        GlStateManager.popMatrix();
        GlStateManager.enableDepth();
    }

    // ------------------------------------------------------------------ overlay pages

    private int[] ovRect() { int w = Math.min(cw - 30, 380), h = Math.min(ch - 20, 300); return new int[]{cx0 + (cw - w) / 2, cy0 + (ch - h) / 2, w, h}; }

    private void overlayClick(int mx, int my) {
        int[] r = ovRect();
        if (overlay == OV_RESPEC) {
            int by = r[1] + r[3] - 26;
            if (my >= by && my < by + 18) {
                if (mx >= r[0] + r[2] / 2 - 90 && mx < r[0] + r[2] / 2 - 10) {
                    Net.CH.sendToServer(new Net.Action(Net.Action.RESPEC, catId, ""));
                    click(0.8f);
                    overlay = OV_NONE;
                    return;
                }
                if (mx >= r[0] + r[2] / 2 + 10 && mx < r[0] + r[2] / 2 + 90) { overlay = OV_NONE; click(1); return; }
            }
        }
        if (mx < r[0] || mx > r[0] + r[2] || my < r[1] || my > r[1] + r[3] || (mx > r[0] + r[2] - 14 && my < r[1] + 14)) overlay = OV_NONE;
    }

    private void drawOverlay(int mx, int my) {
        int[] r = ovRect();
        Draw.begin(false);
        Draw.rect(cx0, cy0, cx0 + cw, cy0 + ch, 0x90000000);
        Draw.grad(r[0], r[1], r[0] + r[2], r[1] + r[3], 0xF8160F26, 0xF80A0614);
        Draw.border(r[0], r[1], r[0] + r[2], r[1] + r[3], 1, Theme.ON);
        for (int i = 0; i < 8; i++) Draw.rect(r[0] + r[2] * i / 8.0, r[1], r[0] + r[2] * (i + 1) / 8.0, r[1] + 2, Theme.BAND[i]);
        Draw.end();
        fontRenderer.drawStringWithShadow("✕", r[0] + r[2] - 11, r[1] + 5, mx > r[0] + r[2] - 14 && my < r[1] + 14 ? 0xFFFFFF : Theme.DIM);
        SkillTree.Category c = cat();
        List<String> lines = new ArrayList<>();
        String title;
        switch (overlay) {
            case OV_SOURCES: title = "★ How to earn " + (c == null ? "" : c.title) + " experience"; lines = sourceLines(c); break;
            case OV_BONUS: title = "♥ Your skill bonuses"; lines = bonusLines(); break;
            case OV_RESPEC: title = "⟲ Reset " + (c == null ? "" : c.title) + "?"; lines = respecLines(c); break;
            default: title = "? Pride Skills help"; lines = helpLines();
        }
        fontRenderer.drawStringWithShadow(TextFormatting.BOLD + title, r[0] + 8, r[1] + 7, Theme.TEXT);
        int top = r[1] + 22, bottom = r[1] + r[3] - (overlay == OV_RESPEC ? 32 : 6);
        List<String> wrapped = new ArrayList<>();
        for (String s : lines) wrapped.addAll(s.isEmpty() ? Collections.singletonList("") : fontRenderer.listFormattedStringToWidth(s, r[2] - 22));
        int maxScroll = Math.max(0, wrapped.size() * 10 - (bottom - top));
        overlayScroll = Math.max(0, Math.min(maxScroll, overlayScroll));
        Draw.scissor(r[0] + 1, top, r[2] - 2, bottom - top);
        int y = top - (int) overlayScroll;
        for (String s : wrapped) { if (y > top - 10 && y < bottom) fontRenderer.drawStringWithShadow(s, r[0] + 9, y, 0xFFFFFF); y += 10; }
        Draw.noScissor();
        if (maxScroll > 0) {
            float f = overlayScroll / maxScroll;
            int bh = Math.max(10, (bottom - top) * (bottom - top) / (wrapped.size() * 10));
            Draw.begin(false);
            Draw.rect(r[0] + r[2] - 5, top, r[0] + r[2] - 3, bottom, 0x40FFFFFF);
            Draw.rect(r[0] + r[2] - 5, top + (bottom - top - bh) * f, r[0] + r[2] - 3, top + (bottom - top - bh) * f + bh, Theme.ACCENT);
            Draw.end();
        }
        if (overlay == OV_RESPEC) {
            int by = r[1] + r[3] - 26;
            drawBtn(new Btn(r[0] + r[2] / 2 - 90, by, 80, 18, TextFormatting.RED + "Reset", null, false, null), mx, my);
            drawBtn(new Btn(r[0] + r[2] / 2 + 10, by, 80, 18, "Cancel", null, false, null), mx, my);
        }
    }

    private List<String> sourceLines(SkillTree.Category c) {
        List<String> l = new ArrayList<>();
        if (c == null) return l;
        if (!c.description.isEmpty()) { l.add(TextFormatting.GRAY + c.description); l.add(""); }
        if (c.sources.isEmpty()) l.add(TextFormatting.GRAY + "This tree has no experience sources - points come from commands or quests.");
        for (SkillTree.Source s : c.sources) {
            l.add(TextFormatting.GOLD + "▸ " + Describe.sourceName(s.type));
            if (!s.description.isEmpty()) l.add(TextFormatting.WHITE + "   " + s.description);
            String raw = s.raw.length() > 140 ? s.raw.substring(0, 138) + "…" : s.raw;
            if (s.description.isEmpty()) l.add(TextFormatting.DARK_GRAY + "   " + raw.replace("\"", ""));
            if (s.limitPerChunk > 0) l.add(TextFormatting.DARK_GRAY + "   limit " + s.limitPerChunk + " per chunk every " + (int) s.resetSeconds + " s");
        }
        l.add("");
        StringBuilder sb = new StringBuilder(TextFormatting.AQUA + "Experience per level: ");
        for (int i = 0; i < 6; i++) sb.append(i == 0 ? "" : ", ").append((int) c.xpForLevel(i));
        l.add(sb + " …" + (c.levelLimit < 10000 ? "  (max level " + c.levelLimit + ")" : ""));
        l.add(TextFormatting.GRAY + "Each level gives 1 skill point" + (ClientData.bonusPoints > 0 ? " (+" + ClientData.bonusPoints + " bonus points)" : "") + ".");
        return l;
    }

    private List<String> bonusLines() {
        List<String> l = new ArrayList<>();
        if (mc.player == null) return l;
        for (IAttributeInstance inst : mc.player.getAttributeMap().getAllAttributes()) {
            String n = inst.getAttribute().getName();
            double sumAdd = 0, sumMul = 0;
            boolean ours = false;
            for (AttributeModifier m : inst.getModifiers()) if (Attrs.MOD_NAME.equals(m.getName())) { ours = true; if (m.getOperation() == 0) sumAdd += m.getAmount(); else sumMul += m.getAmount(); }
            boolean custom = n.startsWith("prideskills.");
            if (!ours && !(custom && Math.abs(inst.getAttributeValue() - inst.getBaseValue()) > 1e-6)) continue;
            String key = custom ? n.substring(12) : n;
            String label = custom ? Attrs.LABEL.getOrDefault(key, key) : Describe.attrLabel(n);
            double v = inst.getAttributeValue();
            String val;
            if (custom && Attrs.PERCENT.getOrDefault(key, false)) val = String.format(Locale.ROOT, "%+.1f%%", (v - 1) * 100);
            else if (custom) val = String.format(Locale.ROOT, v < 1 && v > 0 ? "%.1f%%" : "%.2f", v < 1 && v > 0 ? v * 100 : v);
            else val = String.format(Locale.ROOT, "%.2f", v) + TextFormatting.DARK_GRAY + String.format(Locale.ROOT, "  (base %.2f%s%s)", inst.getBaseValue(),
                    sumAdd != 0 ? String.format(Locale.ROOT, ", %+.2f", sumAdd) : "", sumMul != 0 ? String.format(Locale.ROOT, ", %+.0f%%", sumMul * 100) : "");
            l.add(TextFormatting.GREEN + "▸ " + TextFormatting.WHITE + label + ": " + TextFormatting.GOLD + val);
        }
        if (l.isEmpty()) l.add(TextFormatting.GRAY + "No bonuses yet - unlock some skills!");
        l.add(0, TextFormatting.GRAY + "Totals from every tree (gear not included where it does not use attributes).");
        l.add(1, "");
        return l;
    }

    private List<String> respecLines(SkillTree.Category c) {
        List<String> l = new ArrayList<>();
        if (c == null) return l;
        Progress.Cat pc = ClientData.PROG.cats.get(c.id);
        int n = pc == null ? 0 : pc.skills.size();
        l.add(TextFormatting.WHITE + "All " + n + " unlocked skill" + (n == 1 ? "" : "s") + " in " + c.title + " are refunded (" + ClientData.PROG.spent(c) + " points).");
        l.add(TextFormatting.GRAY + "Your levels and experience stay. Items already given by skills stay.");
        if (ClientData.respecCost > 0) l.add(TextFormatting.GOLD + "Costs " + ClientData.respecCost + " XP levels (free in creative).");
        return l;
    }

    private List<String> helpLines() {
        return Arrays.asList(
                TextFormatting.GOLD + "Earn experience " + TextFormatting.GRAY + "by playing - each tree lists its sources under ★ How to earn. Every level = 1 skill point.",
                TextFormatting.GOLD + "Click a glowing gold node " + TextFormatting.GRAY + "to spend points. Unlocked skills light up in rainbow and open their neighbours.",
                "",
                TextFormatting.WHITE + "■ square" + TextFormatting.GRAY + " = normal skill,  " + TextFormatting.WHITE + "● round" + TextFormatting.GRAY + " = goal,  "
                        + TextFormatting.WHITE + "✶ star" + TextFormatting.GRAY + " = challenge / big skill",
                TextFormatting.RED + "Red dashed lines" + TextFormatting.GRAY + " = you can only pick one side.  " + TextFormatting.RED + "✖" + TextFormatting.GRAY + " = blocked by your choice.",
                TextFormatting.GOLD + "Small gold number" + TextFormatting.GRAY + " on a node = it costs more than 1 point.",
                "",
                TextFormatting.AQUA + "Controls",
                TextFormatting.GRAY + "Drag or WASD / arrows: move  ·  Wheel or + / -: zoom  ·  F: fit  ·  Tab: next tree",
                TextFormatting.GRAY + "/ or Ctrl+F: search, Enter: jump to next match  ·  click the minimap to jump  ·  H: this page",
                TextFormatting.GRAY + "[ and ]: step through skills with the keyboard, Space: unlock the selected skill",
                TextFormatting.GRAY + "K opens this screen (change it in Controls).",
                "",
                TextFormatting.DARK_GRAY + "Pride Skills reads Pufferfish's Skills data packs: drop them into config/prideskills/packs or <world>/datapacks.",
                TextFormatting.DARK_GRAY + "Menu theme: " + Theme.themeName());
    }
}
