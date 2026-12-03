# Pride Skills - notices and credits

Pride Skills is written from scratch for Minecraft 1.12.2. It is inspired by
**Pufferfish's Skills** by pufmat (https://github.com/pufmat/skillsmod). Its code is
All Rights Reserved and none of it is used here. Pride Skills only reads the same
data-pack *format* (category / definitions / skills / connections / experience
JSON), which the Pufferfish's Skills project publishes under MIT.

## Bundled skill trees (data only)

| Pack (folder in the jar) | Author | License | Source |
|---|---|---|---|
| `prideskills_packs/puffish_default` - Default Skill Trees 1.1 | Pufferfish | CC0-1.0 | https://modrinth.com/datapack/default-skill-trees |
| `prideskills_packs/rpg_skill_tree` - RPG skill tree 1.3.1 | PanCaKe_0_0_0 | MIT | https://modrinth.com/datapack/rpg-skill-tree |
| `prideskills_packs/stronger_skill_tree` - Stronger Skill Tree 2.0.0 | PanCaKe_0_0_0 | MIT | https://github.com/PanCaKePanCaKee/Stronger-Skill-Tree |
| `prideskills_packs/adventurer_skills` - Adventurer Skills 1.3 (incl. bgtexture.png) | SundGGs | MIT | https://modrinth.com/datapack/adventurer-skills-pufferfishs-skills |

Licenses checked on Modrinth 2026-12-03. The MIT packs are used under the MIT license:
"Permission is hereby granted, free of charge ... The above copyright notice and this
permission notice shall be included in all copies or substantial portions of the Software."
(Note: the RPG skill tree's own fabric.mod.json says LicenseRef-Unknown; its Modrinth page
says MIT, which we follow.) The data files are unchanged; 1.12.2 differences (flattened ids,
tags, attributes) are bridged in code (`data/Compat.java`, `server/Attrs.java`).

The `prideskills_packs/pride_*` trees and all code/art are ours (MIT, see LICENSE).

Made with AI (Claude Opus 5.5), directed by Josie.
