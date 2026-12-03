# Pride Skills for 1.12.2 — PREVIEW

**Skill trees for Minecraft 1.12.2** (Forge or Cleanroom). Earn experience by playing, level up each tree and spend
points on a big zoomable map of glowing skills. Fully data-driven: it reads **Pufferfish's Skills** data packs, so
community trees work on 1.12.2 too — **21 trees / 1,781 skills** out of the box.

> **PREVIEW / beta.** Play-tested in survival, but expect bugs. Please
> **[report them here](../../issues/new?template=bug_report.md)**.

![Combat tree](docs/images/01_combat_tree_wide.png)

## Features
- **Skill screen (key K):** Pride-themed window, tree list, pannable + zoomable node graph, parallax star background,
  glowing nodes, rainbow beams with energy flowing along unlocked paths, unlock bursts, minimap, search
  (`/` or Ctrl+F), and tooltips spelling out every reward, cost and why something is locked.
- **Pages:** How to earn, Bonuses (all your attribute bonuses totalled), Respec (refund a tree), Help.
- **7 built-in Pride trees, 190 skills:** Combat, Mining, Farming, Magic, Crafting, Exploration and **Classes**
  (pick one of 8: Warrior, Ranger, Mage, Rogue, Paladin, Druid, Dwarf, Bard).
- **Bundled community trees** (data only): Default Skill Trees, RPG skill tree, Stronger Skill Tree, Adventurer Skills.
- **21 experience sources:** mining, kills, damage dealt/taken, healing, fishing, enchanting, crafting, smelting,
  eating, potions, breeding, taming, placing, travel, new biomes, advancements, sleeping, dimensions and more —
  with expressions, conditions and anti-farming like Pufferfish's format.
- **Rewards:** attributes (vanilla + 47 Pride attributes: crit, dodge, lifesteal, mining speed, fortune, crop yield,
  stamina, XP gain, stealth…), commands, permanent effects, scoreboard tags and **item locks** (an item can't be
  used until the skill is learned).
- Per-player save (kept through death), multiplayer sync, op commands, config, drop-in pack folders.
- Follows [PrideCanvas](https://github.com/crunkazcanbe/PrideCanvas) menu themes when installed.

## Screenshots
| | |
|---|---|
| ![Tooltip](docs/images/03_tooltip_unlocked_node.png) | ![How to earn](docs/images/04_how_to_earn_page.png) |
| ![Imported Stronger Skill Tree](docs/images/05_imported_stronger_skill_tree.png) | ![XP popups and level-up](docs/images/08_hud_xp_popups_levelup.png) |
| ![Pick a class](docs/images/09_classes_exclusive_choice.png) | ![Reward tooltip](docs/images/13_zoomed_tooltip_gives_reward.png) |

## Commands
`/prideskills` (also `/skills`, `/puffish_skills`): `open`, `list`, `info`, `reload`,
`points|experience add|set <player> <tree|*> <n>`, `level set`, `skill unlock|lock`,
`category unlock|lock|default|erase|reset`, `reset <player> [tree|*]`.

## Adding more trees
Drop a Pufferfish's Skills data pack (folder, .zip or the mod .jar) into `config/prideskills/packs/` or
`<world>/datapacks/`, then `/prideskills reload`. Modern ids are mapped to 1.12 (e.g. `oak_log` → `log:0`,
`#c:ores` → ore dictionary); things that don't exist in 1.12 simply never match.

## Requirements
- Minecraft **1.12.2** with **Forge 14.23.5.2860+** or **[Cleanroom](https://github.com/CleanroomMC/Cleanroom)**
- Standalone — no other mods needed, no block ids, no mixins.

## Config
`config/prideskills/prideskills.cfg`: disable whole packs (`puffish_default`, `rpg_skill_tree`,
`stronger_skill_tree`, `adventurer_skills`) or single trees if 21 tabs is too many; respec cost (5 levels by default).

## Known issues
- Not yet tested on a real multiplayer server or inside a big modpack.
- The `take_damage`, `heal` and `change_dimension` experience sources were not exercised in the play-test.
- Modern-only content in imported packs (deepslate, warden…) never matches on 1.12.

## Please report bugs!
Found something broken? **[Open an issue](../../issues/new?template=bug_report.md)** with your `logs/latest.log`
and mod list. Every report helps.

## Credits & license
- Our own code and art, **MIT** (see `LICENSE`, `NOTICE.md`).
- Inspired by **[Pufferfish's Skills](https://github.com/pufmat/skillsmod)** by pufmat. Its code is All Rights
  Reserved and **none of it is used** — Pride Skills only reads the same data-pack *format* (published under MIT).
- Bundled skill trees (unchanged data, credits also in `META-INF/NOTICE.md` inside the jar):
  - [Default Skill Trees](https://modrinth.com/datapack/default-skill-trees) by Pufferfish — CC0-1.0
  - [RPG skill tree](https://modrinth.com/datapack/rpg-skill-tree) by PanCaKe_0_0_0 — MIT (its own metadata says
    "unknown"; its Modrinth page lists MIT, which we follow)
  - [Stronger Skill Tree](https://github.com/PanCaKePanCaKee/Stronger-Skill-Tree) by PanCaKe_0_0_0 — MIT
  - [Adventurer Skills](https://modrinth.com/datapack/adventurer-skills-pufferfishs-skills) by SundGGs — MIT
- Made with AI (Claude Opus 5.5), directed by Josie. Built with Claude Code and Blockbench.
