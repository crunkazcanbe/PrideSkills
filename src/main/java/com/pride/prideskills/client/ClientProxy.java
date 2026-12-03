package com.pride.prideskills.client;

import com.pride.prideskills.CommonProxy;
import com.pride.prideskills.PSConfig;
import com.pride.prideskills.data.SkillTree;
import com.pride.prideskills.net.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import org.lwjgl.input.Keyboard;

import java.util.*;

public class ClientProxy extends CommonProxy {
    public static final KeyBinding OPEN = new KeyBinding("Open Pride Skills", Keyboard.KEY_K, "Pride Skills");

    /** HUD popups: per tree "+xp" counters and banners */
    static final class Popup {
        String cat, text;
        float amount;
        long t0;
        byte kind;
    }

    static final List<Popup> POPS = new ArrayList<>();

    @Override
    public void pre() {
        ClientRegistry.registerKeyBinding(OPEN);
        MinecraftForge.EVENT_BUS.register(this);
    }

    private static void main(Runnable r) { Minecraft.getMinecraft().addScheduledTask(r); }

    @Override public void onDefs(String json) { main(() -> ClientData.onDefs(json)); }

    @Override public void onProgress(NBTTagCompound tag) { main(() -> ClientData.onProgress(tag)); }

    @Override
    public void onPop(Net.Pop m) {
        main(() -> {
            Minecraft mc = Minecraft.getMinecraft();
            GuiSkills open = mc.currentScreen instanceof GuiSkills ? (GuiSkills) mc.currentScreen : null;
            switch (m.kind) {
                case Net.Pop.OPEN: mc.displayGuiScreen(new GuiSkills(m.cat.isEmpty() ? null : m.cat)); return;
                case Net.Pop.UNLOCK: if (open != null) open.onUnlocked(m.cat, m.text); return;
                case Net.Pop.TEXT:
                    if (open != null) { open.status(m.text); return; }
                    break;
                case Net.Pop.LEVEL:
                    if (PSConfig.client.sounds) mc.player.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
                    if (open != null) open.status(m.text);
                    break;
                case Net.Pop.XP:
                    for (Popup p : POPS) if (p.kind == Net.Pop.XP && p.cat.equals(m.cat) && System.currentTimeMillis() - p.t0 < 2500) {
                        p.amount += m.amount; p.t0 = System.currentTimeMillis(); return;
                    }
                    break;
                default:
            }
            if (!PSConfig.client.experiencePopups && m.kind != Net.Pop.TEXT) return;
            Popup p = new Popup();
            p.cat = m.cat; p.text = m.text; p.amount = m.amount; p.kind = m.kind; p.t0 = System.currentTimeMillis();
            POPS.add(p);
            if (POPS.size() > 12) POPS.remove(0);
        });
    }

    @SubscribeEvent
    public void onKey(InputEvent.KeyInputEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (OPEN.isPressed() && mc.currentScreen == null && mc.player != null) mc.displayGuiScreen(new GuiSkills(null));
    }

    @SubscribeEvent
    public void onLogout(FMLNetworkEvent.ClientDisconnectionFromServerEvent e) {
        main(() -> { ClientData.CATS = new LinkedHashMap<>(); ClientData.PROG = new com.pride.prideskills.data.Progress(); POPS.clear(); });
    }

    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent e) {
        if (e.getEntityPlayer() == null) return;
        String need = ClientData.lockedBy(e.getItemStack());
        if (need != null) e.getToolTip().add(TextFormatting.RED + "✖ Locked: needs skill " + TextFormatting.GOLD + need);
    }

    @SubscribeEvent
    public void onHud(RenderGameOverlayEvent.Post e) {
        if (e.getType() != RenderGameOverlayEvent.ElementType.ALL || POPS.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        ScaledResolution sr = e.getResolution();
        FontRenderer fr = mc.fontRenderer;
        long now = System.currentTimeMillis();
        Theme.sync();
        int y = sr.getScaledHeight() / 3;
        Iterator<Popup> it = POPS.iterator();
        while (it.hasNext()) {
            Popup p = it.next();
            long age = now - p.t0;
            long life = p.kind == Net.Pop.XP ? 2600 : 5000;
            if (age > life) { it.remove(); continue; }
            float fade = Math.min(1, Math.min(age / 150f, (life - age) / 400f));
            SkillTree.Category c = ClientData.CATS.get(p.cat);
            String name = c == null ? p.cat : c.title;
            if (p.kind == Net.Pop.XP) {
                if (mc.currentScreen instanceof GuiSkills) continue;
                String s = "+" + fmt(p.amount) + " " + name + " XP";
                int w = fr.getStringWidth(s) + 26, x = sr.getScaledWidth() - w - 4;
                float slide = Math.min(1, age / 200f);
                x += (int) ((1 - slide) * 30);
                Draw.begin(false);
                Draw.gradH(x, y, x + w, y + 16, Draw.alpha(Theme.TOP, 0.85f * fade), Draw.alpha(Theme.BOTTOM, 0.6f * fade));
                Draw.rect(x, y, x + 2, y + 16, Draw.alpha(Draw.band(Theme.BAND, (now % 3600000L) / 3000f), fade));
                Draw.end();
                if (c != null) icon(mc, c.icon, x + 4, y);
                fr.drawStringWithShadow(s, x + 22, y + 4, Draw.withA(Theme.TEXT, (int) (255 * fade)) | 0x04000000);
                y += 18;
            } else {
                // banner at the top centre
                String s = p.text;
                int w = fr.getStringWidth(s) + 40, x = (sr.getScaledWidth() - w) / 2, by = 22 + (p.kind == Net.Pop.LEVEL ? 0 : 26);
                Draw.begin(false);
                Draw.grad(x, by, x + w, by + 22, Draw.alpha(Theme.TOP, 0.92f * fade), Draw.alpha(Theme.BOTTOM, 0.92f * fade));
                for (int i = 0; i < 8; i++) Draw.rect(x + w * i / 8.0, by, x + w * (i + 1) / 8.0, by + 2, Draw.alpha(Theme.BAND[i], fade));
                Draw.end();
                if (c != null) icon(mc, c.icon, x + 4, by + 4);
                fr.drawStringWithShadow((p.kind == Net.Pop.LEVEL ? TextFormatting.GOLD + "✦ " : "") + s, x + 24, by + 8, Draw.withA(0xFFFFFF, (int) (255 * fade)) | 0x04000000);
            }
        }
        GlStateManager.color(1, 1, 1, 1);
    }

    static String fmt(float v) { return v >= 10 || Math.abs(v - Math.round(v)) < 0.05 ? String.valueOf(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v); }

    static void icon(Minecraft mc, SkillTree.Icon ic, int x, int y) {
        ItemStack s = GuiSkills.iconStack(ic);
        if (s.isEmpty()) return;
        RenderHelper.enableGUIStandardItemLighting();
        mc.getRenderItem().renderItemAndEffectIntoGUI(s, x, y);
        RenderHelper.disableStandardItemLighting();
    }
}
