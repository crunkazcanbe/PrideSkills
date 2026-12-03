package com.pride.prideskills;

import com.pride.prideskills.net.Net;
import com.pride.prideskills.server.*;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = PrideSkills.MODID, name = "Pride Skills", version = "0.1.0", acceptedMinecraftVersions = "[1.12.2]")
public final class PrideSkills {
    public static final String MODID = "prideskills";
    public static final Logger LOG = LogManager.getLogger("PrideSkills");

    @SidedProxy(clientSide = "com.pride.prideskills.client.ClientProxy", serverSide = "com.pride.prideskills.CommonProxy")
    public static CommonProxy proxy;

    @Mod.EventHandler
    public void pre(FMLPreInitializationEvent e) {
        Net.init();
        MinecraftForge.EVENT_BUS.register(new SourceEvents());
        MinecraftForge.EVENT_BUS.register(new BonusEvents());
        MinecraftForge.EVENT_BUS.register(this);
        proxy.pre();
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) { proxy.init(); }

    @Mod.EventHandler
    public void serverStart(FMLServerStartingEvent e) {
        e.registerServerCommand(new SkillCommand());
        SkillServer.reload(e.getServer());
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.player instanceof EntityPlayerMP)) return;
        SkillServer.refresh(e.player);
        SkillServer.sendAll((EntityPlayerMP) e.player);
    }

    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (!(e.player instanceof EntityPlayerMP)) return;
        SkillServer.refresh(e.player);
        e.player.setHealth(e.player.getMaxHealth());
        SkillServer.sendAll((EntityPlayerMP) e.player);
    }

    /** keep progress through death / leaving the End */
    @SubscribeEvent
    public void onClone(net.minecraftforge.event.entity.player.PlayerEvent.Clone e) {
        NBTTagCompound old = e.getOriginal().getEntityData().getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        NBTTagCompound now = e.getEntityPlayer().getEntityData().getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        for (String k : new String[]{"PrideSkills", "PrideSkillsBiomes"}) if (old.hasKey(k)) now.setTag(k, old.getTag(k).copy());
        e.getEntityPlayer().getEntityData().setTag(EntityPlayer.PERSISTED_NBT_TAG, now);
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase == TickEvent.Phase.END) SkillServer.tick(FMLCommonHandler.instance().getMinecraftServerInstance());
    }
}
