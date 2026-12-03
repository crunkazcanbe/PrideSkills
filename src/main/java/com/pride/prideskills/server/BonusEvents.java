package com.pride.prideskills.server;

import com.pride.prideskills.PSConfig;
import com.pride.prideskills.data.Compat;
import net.minecraft.block.Block;
import net.minecraft.block.BlockCrops;
import net.minecraft.block.IGrowable;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityAgeable;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.init.MobEffects;
import net.minecraft.inventory.ContainerRepair;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemHoe;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.util.FoodStats;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.*;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.lang.reflect.Field;
import java.util.*;

/** Makes the "prideskills.*" attributes do things. Runs on both sides where the client must agree (jump, digging). */
public final class BonusEvents {
    private static final UUID SPRINT = UUID.fromString("5c1e2a40-7d1b-4a55-9f0e-6b8d1c3a7e21");
    private static Field exhaustion, potionDuration;
    private static final WeakHashMap<EntityPlayer, float[]> EXH = new WeakHashMap<>();
    private static final WeakHashMap<Object, int[]> ANVIL = new WeakHashMap<>();
    private static final Random RNG = new Random();

    private static double a(EntityLivingBase e, String n) { return Attrs.get(e, n); }

    /** resistance-style value (base 1) -> damage factor; 1.25 = 25% less damage, capped at 80% */
    private static float resist(double v) { return (float) Math.max(0.2, Math.min(2.0, 2.0 - v)); }

    private static int chanceInt(double v) { int n = (int) Math.floor(v); return n + (RNG.nextDouble() < v - n ? 1 : 0); }

    @SubscribeEvent
    public void onConstruct(EntityEvent.EntityConstructing e) {
        if (e.getEntity() instanceof EntityPlayer) Attrs.register((EntityPlayer) e.getEntity());
    }

    // ------------------------------------------------------------------ combat

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onHurt(LivingHurtEvent e) {
        EntityLivingBase victim = e.getEntityLiving();
        if (victim.world.isRemote) return;
        DamageSource src = e.getSource();
        Entity attacker = src.getTrueSource(), direct = src.getImmediateSource();
        float amt = e.getAmount();
        if (attacker instanceof EntityPlayer && attacker != victim) {
            EntityPlayer p = (EntityPlayer) attacker;
            if (direct == p && !src.isProjectile() && !src.isMagicDamage()) {
                amt *= a(p, "melee_damage");
                double crit = a(p, "crit_chance");
                if (crit > 0 && RNG.nextDouble() < crit) {
                    amt *= 1.5f + (float) a(p, "crit_damage");
                    p.onCriticalHit(victim);
                }
                double shred = a(p, "armor_shred");
                if (shred > 0) amt *= 1 + Math.min(1.0, shred * victim.getTotalArmorValue() / 40.0);
            } else if (src.isProjectile()) amt *= a(p, "ranged_damage");
            if (src.isMagicDamage()) amt *= a(p, "magic_damage");
            double ls = a(p, "lifesteal");
            if (ls > 0 && direct == p) p.heal((float) (amt * ls));
        }
        if (attacker instanceof EntityTameable && ((EntityTameable) attacker).getOwner() instanceof EntityPlayer)
            amt *= a((EntityPlayer) ((EntityTameable) attacker).getOwner(), "tamed_damage");
        if (victim instanceof EntityTameable && ((EntityTameable) victim).getOwner() instanceof EntityPlayer)
            amt *= resist(a((EntityPlayer) ((EntityTameable) victim).getOwner(), "tamed_resistance"));
        if (victim instanceof EntityPlayer) {
            EntityPlayer v = (EntityPlayer) victim;
            double dodge = a(v, "dodge");
            if (dodge > 0 && !src.isUnblockable() && attacker != null && RNG.nextDouble() < dodge) {
                e.setCanceled(true);
                v.sendStatusMessage(new TextComponentString(TextFormatting.AQUA + "Dodged!"), true);
                return;
            }
            amt *= resist(a(v, "resistance"));
            if (attacker instanceof EntityLivingBase && direct == attacker) amt *= resist(a(v, "melee_resistance"));
            if (src.isProjectile()) amt *= resist(a(v, "ranged_resistance"));
            if (src.isMagicDamage()) amt *= resist(a(v, "magic_resistance"));
            if (src.isFireDamage()) amt *= resist(a(v, "fire_resistance"));
            if (src.isExplosion()) amt *= resist(a(v, "explosion_resistance"));
            if (src == DamageSource.FALL) amt *= resist(a(v, "fall_resistance"));
            double th = a(v, "thorns");
            if (th > 0 && attacker instanceof EntityLivingBase && direct == attacker && !src.damageType.equals("thorns"))
                attacker.attackEntityFrom(DamageSource.causeThornsDamage(v), (float) (e.getAmount() * th));
        }
        e.setAmount(Math.max(0, amt));
    }

    @SubscribeEvent
    public void onHeal(LivingHealEvent e) {
        if (e.getEntityLiving() instanceof EntityPlayer) e.setAmount((float) (e.getAmount() * a(e.getEntityLiving(), "healing")));
    }

    @SubscribeEvent
    public void onKnock(LivingKnockBackEvent e) {
        if (e.getAttacker() instanceof EntityPlayer) e.setStrength((float) (e.getStrength() * a((EntityPlayer) e.getAttacker(), "knockback")));
    }

    @SubscribeEvent
    public void onTarget(LivingSetAttackTargetEvent e) {
        if (!(e.getTarget() instanceof EntityPlayer) || !(e.getEntityLiving() instanceof EntityLiving)) return;
        double s = a(e.getTarget(), "stealth");
        if (s <= 0) return;
        EntityLiving mob = (EntityLiving) e.getEntityLiving();
        IAttributeInstance fr = mob.getEntityAttribute(SharedMonsterAttributes.FOLLOW_RANGE);
        double range = (fr == null ? 16 : fr.getAttributeValue()) * Math.max(0.1, 1 - s);
        if (mob.getDistance(e.getTarget()) > range && mob.getRevengeTarget() != e.getTarget()) mob.setAttackTarget(null);
    }

    @SubscribeEvent
    public void onArrow(EntityJoinWorldEvent e) {
        if (e.getWorld().isRemote || !(e.getEntity() instanceof EntityArrow)) return;
        EntityArrow ar = (EntityArrow) e.getEntity();
        if (!(ar.shootingEntity instanceof EntityPlayer) || ar.ticksExisted > 0 || ar.getEntityData().getBoolean("pskSped")) return;
        ar.getEntityData().setBoolean("pskSped", true);
        double m = a((EntityPlayer) ar.shootingEntity, "bow_projectile_speed");
        if (m != 1) { ar.motionX *= m; ar.motionY *= m; ar.motionZ *= m; }
    }

    // ------------------------------------------------------------------ movement (client + server)

    @SubscribeEvent
    public void onJump(LivingEvent.LivingJumpEvent e) {
        if (!(e.getEntityLiving() instanceof EntityPlayer)) return;
        double j = a(e.getEntityLiving(), "jump");
        if (j != 1) e.getEntityLiving().motionY *= j;
    }

    @SubscribeEvent
    public void onFall(LivingFallEvent e) {
        if (!(e.getEntityLiving() instanceof EntityPlayer)) return;
        double j = a(e.getEntityLiving(), "jump");
        if (j > 1) e.setDistance((float) Math.max(0, e.getDistance() - (j - 1) * 6));   // a higher jump must not hurt
    }

    // ------------------------------------------------------------------ gathering

    @SubscribeEvent
    public void onDig(net.minecraftforge.event.entity.player.PlayerEvent.BreakSpeed e) {
        EntityPlayer p = e.getEntityPlayer();
        ItemStack held = p.getHeldItemMainhand();
        double m = a(p, "mining_speed");
        Set<String> tc = held.isEmpty() ? Collections.<String>emptySet() : held.getItem().getToolClasses(held);
        String need = e.getState().getBlock().getHarvestTool(e.getState());
        boolean right = need == null || tc.contains(need);
        if (right) {
            if (tc.contains("pickaxe")) m *= a(p, "pickaxe_speed");
            if (tc.contains("axe")) m *= a(p, "axe_speed");
            if (tc.contains("shovel")) m *= a(p, "shovel_speed");
            if (held.getItem() instanceof ItemHoe) m *= a(p, "hoe_speed");
            if (held.getItem() instanceof ItemSword) m *= a(p, "sword_speed");
        }
        if (m != 1) e.setNewSpeed((float) (e.getNewSpeed() * m));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onDrops(BlockEvent.HarvestDropsEvent e) {
        EntityPlayer p = e.getHarvester();
        if (p == null || e.getWorld().isRemote || e.isSilkTouching()) return;
        IBlockState st = e.getState();
        Block b = st.getBlock();
        int extra = chanceInt(a(p, "fortune"));
        if (extra > 0) {
            net.minecraft.util.NonNullList<ItemStack> l = net.minecraft.util.NonNullList.create();
            b.getDrops(l, e.getWorld(), e.getPos(), st, e.getFortuneLevel() + extra);
            boolean selfDrop = l.size() == 1 && Block.getBlockFromItem(l.get(0).getItem()) == b;
            if (!l.isEmpty() && !selfDrop) { e.getDrops().clear(); e.getDrops().addAll(l); }
        }
        boolean crop = (b instanceof BlockCrops || b instanceof IGrowable) && Ops.mature(st);
        if (crop) {
            int n = chanceInt(a(p, "crop_yield"));
            List<ItemStack> base = new ArrayList<>(e.getDrops());
            for (int i = 0; i < n; i++) for (ItemStack s : base) e.getDrops().add(s.copy());
        }
        if (Compat.blockMatches("#logs", st)) {
            int n = chanceInt(a(p, "log_yield"));
            List<ItemStack> base = new ArrayList<>(e.getDrops());
            for (int i = 0; i < n; i++) for (ItemStack s : base) e.getDrops().add(s.copy());
        }
    }

    @SubscribeEvent
    public void onFish(ItemFishedEvent e) {
        int n = chanceInt(a(e.getEntityPlayer(), "fishing_luck"));
        if (n <= 0 || e.getDrops().isEmpty()) return;
        EntityPlayer p = e.getEntityPlayer();
        for (int i = 0; i < n; i++) {
            ItemStack s = e.getDrops().get(RNG.nextInt(e.getDrops().size())).copy();
            if (!p.inventory.addItemStackToInventory(s)) p.dropItem(s, false);
        }
    }

    @SubscribeEvent
    public void onBreed(BabyEntitySpawnEvent e) {
        EntityPlayer p = e.getCausedByPlayer();
        if (p == null || !(e.getParentA() instanceof EntityAgeable) || !(e.getParentB() instanceof EntityAgeable) || e.getParentA().world.isRemote) return;
        if (RNG.nextDouble() >= a(p, "breeding_twins")) return;
        EntityAgeable twin = ((EntityAgeable) e.getParentA()).createChild((EntityAgeable) e.getParentB());
        if (twin == null) return;
        twin.setGrowingAge(-24000);
        twin.setLocationAndAngles(e.getParentA().posX, e.getParentA().posY, e.getParentA().posZ, 0, 0);
        e.getParentA().world.spawnEntity(twin);
        p.sendStatusMessage(new TextComponentString(TextFormatting.LIGHT_PURPLE + "Twins!"), true);
    }

    @SubscribeEvent
    public void onSmelt(PlayerEvent.ItemSmeltedEvent e) {
        if (e.player.world.isRemote || e.smelting.isEmpty()) return;
        int n = 0;
        for (int i = 0; i < e.smelting.getCount(); i++) if (RNG.nextDouble() < a(e.player, "smelting_bonus")) n++;
        if (n > 0) give(e.player, new ItemStack(e.smelting.getItem(), n, e.smelting.getMetadata()));
    }

    @SubscribeEvent
    public void onCraft(PlayerEvent.ItemCraftedEvent e) {
        if (e.player.world.isRemote || e.craftMatrix == null || RNG.nextDouble() >= a(e.player, "crafting_refund")) return;
        IInventory m = e.craftMatrix;
        List<ItemStack> in = new ArrayList<>();
        for (int i = 0; i < m.getSizeInventory(); i++) if (!m.getStackInSlot(i).isEmpty() && !m.getStackInSlot(i).getItem().hasContainerItem(m.getStackInSlot(i))) in.add(m.getStackInSlot(i));
        if (in.isEmpty()) return;
        ItemStack r = in.get(RNG.nextInt(in.size())).copy();
        r.setCount(1);
        give(e.player, r);
        e.player.sendStatusMessage(new TextComponentString(TextFormatting.GREEN + "Refunded: " + r.getDisplayName()), true);
    }

    private static void give(EntityPlayer p, ItemStack s) { if (!p.inventory.addItemStackToInventory(s)) p.dropItem(s, false); }

    static void onEnchanted(EntityPlayer p, int cost) {
        int back = Math.min(cost, (int) a(p, "enchant_discount"));
        if (back > 0) { p.addExperienceLevel(back); p.sendStatusMessage(new TextComponentString(TextFormatting.LIGHT_PURPLE + "Enchanting refund: " + back + " level" + (back == 1 ? "" : "s")), true); }
    }

    @SubscribeEvent
    public void onXp(PlayerPickupXpEvent e) {
        double m = a(e.getEntityPlayer(), "experience");
        if (m != 1) e.getOrb().xpValue = Math.max(0, chanceInt(e.getOrb().xpValue * m));
    }

    @SubscribeEvent
    public void onPotion(PotionEvent.PotionAddedEvent e) {
        if (!(e.getEntityLiving() instanceof EntityPlayer) || e.getEntityLiving().world.isRemote) return;
        PotionEffect pe = e.getPotionEffect();
        if (pe.getIsAmbient() || pe.getPotion().isBadEffect() || pe.getPotion().isInstant()) return;
        double m = a(e.getEntityLiving(), "potion_duration");
        if (m == 1) return;
        try {
            if (potionDuration == null) potionDuration = ObfuscationReflectionHelper.findField(PotionEffect.class, "field_76460_b");
            potionDuration.setInt(pe, (int) Math.max(1, pe.getDuration() * m));
        } catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------------ per-tick: sprint, stamina, regen, anvil

    @SubscribeEvent
    public void onTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || e.player.world.isRemote) return;
        EntityPlayer p = e.player;
        // sprinting speed
        IAttributeInstance sp = Attrs.speed(p);
        double ss = a(p, "sprinting_speed") - 1;
        AttributeModifier cur = sp.getModifier(SPRINT);
        boolean want = p.isSprinting() && Math.abs(ss) > 1e-6;
        if (cur != null && (!want || Math.abs(cur.getAmount() - ss) > 1e-6)) sp.removeModifier(SPRINT);
        if (want && sp.getModifier(SPRINT) == null) sp.applyModifier(new AttributeModifier(SPRINT, "PrideSkills sprint", ss, 1).setSaved(false));
        // stamina = slower hunger
        double st = a(p, "stamina");
        if (st != 1) try {
            if (exhaustion == null) exhaustion = ObfuscationReflectionHelper.findField(FoodStats.class, "field_75126_c");
            FoodStats fs = p.getFoodStats();
            float now = exhaustion.getFloat(fs);
            float[] last = EXH.computeIfAbsent(p, k -> new float[]{now});
            if (now > last[0]) { float fixed = last[0] + (float) ((now - last[0]) / Math.max(0.05, st)); exhaustion.setFloat(fs, fixed); last[0] = fixed; }
            else last[0] = now;
        } catch (Throwable ignored) {}
        // regeneration / food
        if (p.ticksExisted % 100 == 0) { double r = a(p, "regeneration"); if (r > 0 && p.getHealth() < p.getMaxHealth()) p.heal((float) r); }
        if (p.ticksExisted % 600 == 0) { double f = a(p, "hunger_regen"); if (f > 0) p.getFoodStats().addStats((int) Math.max(1, f), 0.3f); }
        if (p.ticksExisted % 40 == 0) {
            if (a(p, "night_vision") > 0) keep(p, MobEffects.NIGHT_VISION);
            if (a(p, "water_breathing") > 0 && p.isInWater()) keep(p, MobEffects.WATER_BREATHING);
        }
        // anvil
        if (p.openContainer instanceof ContainerRepair) {
            double m = a(p, "repair_cost");
            ContainerRepair cr = (ContainerRepair) p.openContainer;
            int[] seen = ANVIL.computeIfAbsent(cr, k -> new int[]{-1});
            if (m != 1 && cr.maximumCost > 0 && cr.maximumCost != seen[0]) {
                int raw = cr.maximumCost;
                cr.maximumCost = (int) Math.max(1, Math.round(raw * Math.max(0.05, m)));
                seen[0] = cr.maximumCost;
                cr.detectAndSendChanges();
            }
        }
        // locked armor comes off
        if (p.ticksExisted % 20 == 0 && !SkillServer.ITEM_LOCKS.isEmpty())
            for (EntityEquipmentSlot slot : new EntityEquipmentSlot[]{EntityEquipmentSlot.HEAD, EntityEquipmentSlot.CHEST, EntityEquipmentSlot.LEGS, EntityEquipmentSlot.FEET, EntityEquipmentSlot.OFFHAND}) {
                ItemStack s = p.getItemStackFromSlot(slot);
                String need = SkillServer.lockedBy(p, s);
                if (need == null) continue;
                p.setItemStackToSlot(slot, ItemStack.EMPTY);
                give(p, s);
                locked(p, need);
            }
    }

    private static void keep(EntityPlayer p, net.minecraft.potion.Potion pot) {
        PotionEffect c = p.getActivePotionEffect(pot);
        if (c == null || c.getDuration() < 260) p.addPotionEffect(new PotionEffect(pot, 400, 0, true, false));
    }

    // ------------------------------------------------------------------ item use locked behind skills

    static void locked(EntityPlayer p, String need) {
        if (PSConfig.general.lockedItemMessage && p instanceof EntityPlayerMP)
            p.sendStatusMessage(new TextComponentString(TextFormatting.RED + "✖ Locked - needs the skill " + TextFormatting.GOLD + need), true);
    }

    @SubscribeEvent
    public void onUseItem(PlayerInteractEvent.RightClickItem e) {
        if (e.getWorld().isRemote) return;
        String need = SkillServer.lockedBy(e.getEntityPlayer(), e.getItemStack());
        if (need != null) { e.setCanceled(true); locked(e.getEntityPlayer(), need); }
    }

    @SubscribeEvent
    public void onUseOnBlock(PlayerInteractEvent.RightClickBlock e) {
        if (e.getWorld().isRemote) return;
        String need = SkillServer.lockedBy(e.getEntityPlayer(), e.getItemStack());
        if (need != null) { e.setUseItem(Event.Result.DENY); locked(e.getEntityPlayer(), need); }
    }

    @SubscribeEvent
    public void onAttack(AttackEntityEvent e) {
        if (e.getEntityPlayer().world.isRemote) return;
        String need = SkillServer.lockedBy(e.getEntityPlayer(), e.getEntityPlayer().getHeldItemMainhand());
        if (need != null) { e.setCanceled(true); locked(e.getEntityPlayer(), need); }
    }

    static boolean isServer(EntityPlayer p) { return p.world instanceof WorldServer; }
}
