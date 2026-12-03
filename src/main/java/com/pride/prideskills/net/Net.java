package com.pride.prideskills.net;

import com.pride.prideskills.PrideSkills;
import com.pride.prideskills.server.SkillServer;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class Net {
    private Net() {}

    public static final SimpleNetworkWrapper CH = NetworkRegistry.INSTANCE.newSimpleChannel(PrideSkills.MODID);

    public static void init() {
        CH.registerMessage(DefsHandler.class, Defs.class, 0, Side.CLIENT);
        CH.registerMessage(ProgHandler.class, Prog.class, 1, Side.CLIENT);
        CH.registerMessage(PopHandler.class, Pop.class, 2, Side.CLIENT);
        CH.registerMessage(ActionHandler.class, Action.class, 3, Side.SERVER);
    }

    // ---------------------------------------------------------------- tree data (gzipped JSON), server -> client
    public static class Defs implements IMessage {
        public String json;
        public Defs() {}
        public Defs(String json) { this.json = json; }
        public void toBytes(ByteBuf b) {
            try {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                try (GZIPOutputStream gz = new GZIPOutputStream(bo)) { gz.write(json.getBytes(StandardCharsets.UTF_8)); }
                byte[] d = bo.toByteArray();
                b.writeInt(d.length);
                b.writeBytes(d);
            } catch (IOException e) { throw new RuntimeException(e); }
        }
        public void fromBytes(ByteBuf b) {
            byte[] d = new byte[b.readInt()];
            b.readBytes(d);
            try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(d))) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = gz.read(buf)) > 0) bo.write(buf, 0, n);
                json = new String(bo.toByteArray(), StandardCharsets.UTF_8);
            } catch (IOException e) { json = "{}"; }
        }
    }

    public static class DefsHandler implements IMessageHandler<Defs, IMessage> {
        public IMessage onMessage(Defs m, MessageContext ctx) { PrideSkills.proxy.onDefs(m.json); return null; }
    }

    // ---------------------------------------------------------------- player progress, server -> client
    public static class Prog implements IMessage {
        public NBTTagCompound tag;
        public Prog() {}
        public Prog(NBTTagCompound t) { tag = t; }
        public void toBytes(ByteBuf b) { ByteBufUtils.writeTag(b, tag); }
        public void fromBytes(ByteBuf b) { tag = ByteBufUtils.readTag(b); }
    }

    public static class ProgHandler implements IMessageHandler<Prog, IMessage> {
        public IMessage onMessage(Prog m, MessageContext ctx) { PrideSkills.proxy.onProgress(m.tag); return null; }
    }

    // ---------------------------------------------------------------- popups: xp gain, level up, unlock, open screen
    public static class Pop implements IMessage {
        public static final byte XP = 0, LEVEL = 1, UNLOCK = 2, TEXT = 3, OPEN = 4;
        public byte kind;
        public String cat = "", text = "";
        public float amount;
        public Pop() {}
        public Pop(byte kind, String cat, float amount, String text) { this.kind = kind; this.cat = cat; this.amount = amount; this.text = text; }
        public void toBytes(ByteBuf b) { b.writeByte(kind); ByteBufUtils.writeUTF8String(b, cat); b.writeFloat(amount); ByteBufUtils.writeUTF8String(b, text); }
        public void fromBytes(ByteBuf b) { kind = b.readByte(); cat = ByteBufUtils.readUTF8String(b); amount = b.readFloat(); text = ByteBufUtils.readUTF8String(b); }
    }

    public static class PopHandler implements IMessageHandler<Pop, IMessage> {
        public IMessage onMessage(Pop m, MessageContext ctx) { PrideSkills.proxy.onPop(m); return null; }
    }

    // ---------------------------------------------------------------- client -> server: unlock / respec / resync
    public static class Action implements IMessage {
        public static final byte UNLOCK = 0, RESPEC = 1, RESYNC = 2;
        public byte act;
        public String cat = "", skill = "";
        public Action() {}
        public Action(byte act, String cat, String skill) { this.act = act; this.cat = cat; this.skill = skill; }
        public void toBytes(ByteBuf b) { b.writeByte(act); ByteBufUtils.writeUTF8String(b, cat); ByteBufUtils.writeUTF8String(b, skill); }
        public void fromBytes(ByteBuf b) { act = b.readByte(); cat = ByteBufUtils.readUTF8String(b); skill = ByteBufUtils.readUTF8String(b); }
    }

    public static class ActionHandler implements IMessageHandler<Action, IMessage> {
        public IMessage onMessage(Action m, MessageContext ctx) {
            EntityPlayerMP p = ctx.getServerHandler().player;
            p.getServerWorld().addScheduledTask(() -> SkillServer.onAction(p, m));
            return null;
        }
    }
}
