package com.pride.prideskills;

import net.minecraftforge.common.config.Config;
import net.minecraftforge.common.config.ConfigManager;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

@Config(modid = PrideSkills.MODID, name = "prideskills/prideskills")
@Mod.EventBusSubscriber(modid = PrideSkills.MODID)
public final class PSConfig {
    private PSConfig() {}

    public static General general = new General();
    public static Client client = new Client();

    public static final class General {
        @Config.Comment("Multiplier for ALL skill experience gained from experience sources.")
        @Config.RangeDouble(min = 0, max = 1000)
        public double experienceMultiplier = 1.0;

        @Config.Comment("Extra skill points every player gets in every tree (on top of points earned from levels).")
        @Config.RangeInt(min = 0, max = 10000)
        public int bonusStartingPoints = 0;

        @Config.Comment("Let players reset (respec) a tree themselves from the skill screen.")
        public boolean allowRespec = true;

        @Config.Comment("Vanilla experience LEVELS a self-respec costs (0 = free). Ops' /prideskills reset is always free.")
        @Config.RangeInt(min = 0, max = 1000)
        public int respecLevelCost = 5;

        @Config.Comment("Use the anti_farming limits written in the packs (kills / blocks per chunk).")
        public boolean antiFarming = true;

        @Config.Comment("Creative-mode players earn skill experience too.")
        public boolean creativeEarnsExperience = true;

        @Config.Comment("Blocks walked/sprinted/swum/flown that make one 'prideskills:travel' event.")
        @Config.RangeInt(min = 1, max = 10000)
        public int travelChunkBlocks = 25;

        @Config.Comment("Skill packs (folder / zip names, or built-in names like puffish_default, rpg_skill_tree) that are NOT loaded.")
        public String[] disabledPacks = new String[0];

        @Config.Comment("Category ids (namespace:name, e.g. rpg_skill_tree:potionbag) that are NOT loaded.")
        public String[] disabledCategories = new String[0];

        @Config.Comment("Command rewards run with this permission level (2 = like a command block).")
        @Config.RangeInt(min = 0, max = 4)
        public int commandPermissionLevel = 2;

        @Config.Comment("Tell the player in the action bar when an item is locked behind a skill.")
        public boolean lockedItemMessage = true;
    }

    public static final class Client {
        @Config.Comment("Moving star layers + category art behind the skill tree.")
        public boolean parallaxBackground = true;

        @Config.Comment("Glow halos around nodes and lines.")
        public boolean glow = true;

        @Config.Comment("Unlock bursts, pulsing nodes and flowing energy on lines.")
        public boolean animations = true;

        @Config.Comment("Show skill names under nodes when zoomed in at least this far.")
        @Config.RangeDouble(min = 0.25, max = 10)
        public double labelZoom = 1.5;

        @Config.Comment("Largest size (GUI pixels) of the centred skill window.")
        @Config.RangeInt(min = 200, max = 4000)
        public int maxWidth = 900;
        @Config.RangeInt(min = 150, max = 4000)
        public int maxHeight = 520;

        @Config.Comment("Small '+5 Mining XP' popups and the level-up banner.")
        public boolean experiencePopups = true;

        @Config.Comment("Play sounds in the skill screen.")
        public boolean sounds = true;

        @Config.Comment("Show the minimap in the corner of the tree.")
        public boolean minimap = true;
    }

    @SubscribeEvent
    public static void onChanged(ConfigChangedEvent.OnConfigChangedEvent e) {
        if (e.getModID().equals(PrideSkills.MODID)) ConfigManager.sync(PrideSkills.MODID, Config.Type.INSTANCE);
    }
}
