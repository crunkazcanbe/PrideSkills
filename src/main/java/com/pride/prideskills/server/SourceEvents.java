package com.pride.prideskills.server;

import com.pride.prideskills.PSConfig;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.ContainerEnchantment;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.*;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Turns gameplay into skill experience. Every event becomes a "source type" plus a context map that the packs'
 * variable operations read (see Ops). Pufferfish's names are kept (mine_block, kill_entity, fish_item, enchant_item,
 * craft_item, eat_food, breed_animal, take_damage, deal_damage, heal) and Pride Skills adds more (smelt_item,
 * place_block, travel, discover_biome, advancement, gain_experience, level_up, sleep, tame_animal, drink_potion,
 * change_dimension).
 */
public final class SourceEvents {
    private static Method xpPoints;
    private static final WeakHashMap<EntityPlayer, double[]> LAST = new WeakHashMap<>();   // x, z, level, accumulated, enchant-level snapshot..

    private static Map<String, Object> ctx(EntityPlayer p) {
        Map<String, Object> m = new HashMap<>();
        m.put("player", p);
        m.put("tool_item_stack", p.getHeldItemMainhand());
        m.put("weapon_item_stack", p.getHeldItemMainhand());
        m.put("player_level", (double) p.experienceLevel);
        return m;
    }

    private static void fire(EntityPlayer p, String type, Map<String, Object> m, BlockPos at) {
        if (p == null || p.world.isRemote) return;
        SkillServer.fire(p, type, m, at);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBreak(BlockEvent.BreakEvent e) {
        EntityPlayer p = e.getPlayer();
        if (p == null || e.isCanceled()) return;
        Map<String, Object> m = ctx(p);
        m.put("mined_block_state", e.getState());
        m.put("dropped_experience", (double) e.getExpToDrop());
        fire(p, "mine_block", m, e.getPos());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPlace(BlockEvent.PlaceEvent e) {
        if (e.isCanceled() || e.getPlayer() == null) return;
        Map<String, Object> m = ctx(e.getPlayer());
        m.put("placed_block_state", e.getPlacedBlock());
        fire(e.getPlayer(), "place_block", m, e.getPos());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDeath(LivingDeathEvent e) {
        Entity src = e.getSource().getTrueSource();
        if (!(src instanceof EntityPlayer) || e.isCanceled() || e.getEntityLiving().world.isRemote) return;
        EntityPlayer p = (EntityPlayer) src;
        EntityLivingBase dead = e.getEntityLiving();
        Map<String, Object> m = ctx(p);
        m.put("killed_living_entity", dead);
        m.put("killed_entity", dead);
        m.put("damage_source", e.getSource().getDamageType());
        m.put("dropped_experience", (double) droppedXp(dead, p));
        m.put("is_projectile", e.getSource().isProjectile());
        fire(p, "kill_entity", m, dead.getPosition());
    }

    private static int droppedXp(EntityLivingBase e, EntityPlayer p) {
        try {
            if (xpPoints == null) xpPoints = ObfuscationReflectionHelper.findMethod(EntityLivingBase.class, "func_70693_a", int.class, EntityPlayer.class);
            return (Integer) xpPoints.invoke(e, p);
        } catch (Throwable t) { return 0; }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onHurt(LivingHurtEvent e) {
        if (e.isCanceled() || e.getEntityLiving().world.isRemote) return;
        Entity src = e.getSource().getTrueSource();
        if (src instanceof EntityPlayer && src != e.getEntityLiving()) {
            Map<String, Object> m = ctx((EntityPlayer) src);
            m.put("dealt_damage", (double) e.getAmount());
            m.put("damaged_living_entity", e.getEntityLiving());
            fire((EntityPlayer) src, "deal_damage", m, e.getEntityLiving().getPosition());
        }
        if (e.getEntityLiving() instanceof EntityPlayer) {
            EntityPlayer p = (EntityPlayer) e.getEntityLiving();
            Map<String, Object> m = ctx(p);
            m.put("taken_damage", (double) e.getAmount());
            m.put("damage", (double) e.getAmount());
            if (src != null) m.put("attacker_entity", src);
            m.put("damage_source", e.getSource().getDamageType());
            fire(p, "take_damage", m, null);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onHeal(LivingHealEvent e) {
        if (e.isCanceled() || !(e.getEntityLiving() instanceof EntityPlayer) || e.getEntityLiving().world.isRemote) return;
        EntityPlayer p = (EntityPlayer) e.getEntityLiving();
        if (p.getHealth() >= p.getMaxHealth()) return;
        Map<String, Object> m = ctx(p);
        m.put("healed", (double) Math.min(e.getAmount(), p.getMaxHealth() - p.getHealth()));
        m.put("amount", m.get("healed"));
        fire(p, "heal", m, null);
    }

    @SubscribeEvent
    public void onFish(ItemFishedEvent e) {
        EntityPlayer p = e.getEntityPlayer();
        for (ItemStack s : e.getDrops()) {
            Map<String, Object> m = ctx(p);
            m.put("fished_item_stack", s);
            fire(p, "fish_item", m, null);
        }
    }

    @SubscribeEvent
    public void onCraft(PlayerEvent.ItemCraftedEvent e) {
        if (e.crafting.isEmpty()) return;
        Map<String, Object> m = ctx(e.player);
        m.put("crafted_item_stack", e.crafting);
        m.put("count", (double) e.crafting.getCount());
        fire(e.player, "craft_item", m, null);
    }

    @SubscribeEvent
    public void onSmelt(PlayerEvent.ItemSmeltedEvent e) {
        if (e.smelting.isEmpty()) return;
        Map<String, Object> m = ctx(e.player);
        m.put("smelted_item_stack", e.smelting);
        m.put("count", (double) e.smelting.getCount());
        fire(e.player, "smelt_item", m, null);
    }

    @SubscribeEvent
    public void onUse(LivingEntityUseItemEvent.Finish e) {
        if (!(e.getEntityLiving() instanceof EntityPlayer)) return;
        EntityPlayer p = (EntityPlayer) e.getEntityLiving();
        ItemStack s = e.getItem();
        Map<String, Object> m = ctx(p);
        if (s.getItem() instanceof ItemFood) {
            ItemFood f = (ItemFood) s.getItem();
            m.put("eaten_item_stack", s);
            m.put("food", (double) f.getHealAmount(s));
            m.put("saturation", (double) f.getSaturationModifier(s));
            fire(p, "eat_food", m, null);
        } else if (s.getItem() instanceof ItemPotion) {
            m.put("drunk_item_stack", s);
            fire(p, "drink_potion", m, null);
        }
    }

    @SubscribeEvent
    public void onBreed(BabyEntitySpawnEvent e) {
        EntityPlayer p = e.getCausedByPlayer();
        if (p == null || e.getChild() == null) return;
        Map<String, Object> m = ctx(p);
        m.put("bred_living_entity", e.getChild());
        m.put("child", e.getChild());
        m.put("parent_a", e.getParentA());
        m.put("parent_b", e.getParentB());
        fire(p, "breed_animal", m, e.getParentA().getPosition());
    }

    @SubscribeEvent
    public void onTame(AnimalTameEvent e) {
        Map<String, Object> m = ctx(e.getTamer());
        m.put("tamed_living_entity", e.getAnimal());
        fire(e.getTamer(), "tame_animal", m, null);
    }

    @SubscribeEvent
    public void onXp(PlayerPickupXpEvent e) {
        Map<String, Object> m = ctx(e.getEntityPlayer());
        m.put("amount", (double) e.getOrb().xpValue);
        m.put("experience", (double) e.getOrb().xpValue);
        fire(e.getEntityPlayer(), "gain_experience", m, null);
    }

    @SubscribeEvent
    public void onAdvancement(AdvancementEvent e) {
        String id = e.getAdvancement().getId().toString();
        if (id.contains(":recipes/") || e.getAdvancement().getDisplay() == null) return;
        Map<String, Object> m = ctx(e.getEntityPlayer());
        m.put("advancement", id);
        m.put("is_challenge", e.getAdvancement().getDisplay().getFrame() == net.minecraft.advancements.FrameType.CHALLENGE);
        m.put("is_goal", e.getAdvancement().getDisplay().getFrame() == net.minecraft.advancements.FrameType.GOAL);
        fire(e.getEntityPlayer(), "advancement", m, null);
    }

    @SubscribeEvent
    public void onWake(PlayerWakeUpEvent e) {
        EntityPlayer p = e.getEntityPlayer();
        if (p.world.isRemote || e.wakeImmediately()) return;
        fire(p, "sleep", ctx(p), null);
    }

    @SubscribeEvent
    public void onDim(PlayerEvent.PlayerChangedDimensionEvent e) {
        Map<String, Object> m = ctx(e.player);
        m.put("dimension", (double) e.toDim);
        m.put("from_dimension", (double) e.fromDim);
        fire(e.player, "change_dimension", m, null);
    }

    /** travel distance, vanilla level-ups, enchanting (no Forge event in 1.12), new biomes */
    @SubscribeEvent
    public void onTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof EntityPlayerMP)) return;
        EntityPlayer p = e.player;
        double[] s = LAST.get(p);
        if (s == null) { s = new double[]{p.posX, p.posZ, p.experienceLevel, 0, 0, 0, 0}; LAST.put(p, s); return; }
        // travel
        double dx = p.posX - s[0], dz = p.posZ - s[1];
        double d = Math.sqrt(dx * dx + dz * dz);
        s[0] = p.posX; s[1] = p.posZ;
        if (d < 12) s[3] += d;                 // ignore teleports
        if (s[3] >= PSConfig.general.travelChunkBlocks) {
            Map<String, Object> m = ctx(p);
            m.put("distance", s[3]);
            m.put("sprinting", p.isSprinting());
            m.put("swimming", p.isInWater());
            m.put("flying", p.capabilities.isFlying || p.isElytraFlying());
            m.put("elytra", p.isElytraFlying());
            m.put("riding", p.isRiding());
            m.put("sneaking", p.isSneaking());
            m.put("y", p.posY);
            s[3] = 0;
            fire(p, "travel", m, null);
        }
        // enchanting = levels go down while the enchanting table is open
        if (p.openContainer instanceof ContainerEnchantment) {
            ContainerEnchantment ce = (ContainerEnchantment) p.openContainer;
            int drop = (int) s[2] - p.experienceLevel;
            if (drop >= 1 && drop <= 3 && s[4 + drop - 1] > 0) {
                Map<String, Object> m = ctx(p);
                m.put("levels", s[4 + drop - 1]);
                m.put("cost", (double) drop);
                fire(p, "enchant_item", m, null);
                BonusEvents.onEnchanted(p, drop);
            }
            for (int i = 0; i < 3; i++) s[4 + i] = ce.enchantLevels[i];
        }
        // vanilla level up
        if (p.experienceLevel > s[2]) {
            Map<String, Object> m = ctx(p);
            m.put("level", (double) p.experienceLevel);
            m.put("levels", (double) (p.experienceLevel - (int) s[2]));
            fire(p, "level_up", m, null);
        }
        s[2] = p.experienceLevel;
        // biomes
        if (p.ticksExisted % 40 == 0) {
            Biome b = p.world.getBiome(p.getPosition());
            ResourceLocation rl = b.getRegistryName();
            if (rl != null) {
                NBTTagCompound per = p.getEntityData().getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
                NBTTagList seen = per.getTagList("PrideSkillsBiomes", 8);
                String id = rl.toString();
                boolean known = false;
                for (int i = 0; i < seen.tagCount() && !known; i++) known = seen.getStringTagAt(i).equals(id);
                if (!known) {
                    seen.appendTag(new NBTTagString(id));
                    per.setTag("PrideSkillsBiomes", seen);
                    p.getEntityData().setTag(EntityPlayer.PERSISTED_NBT_TAG, per);
                    Map<String, Object> m = ctx(p);
                    m.put("biome", id);
                    m.put("biomes_discovered", (double) seen.tagCount());
                    m.put("temperature", (double) b.getDefaultTemperature());
                    fire(p, "discover_biome", m, null);
                }
            }
        }
    }
}
