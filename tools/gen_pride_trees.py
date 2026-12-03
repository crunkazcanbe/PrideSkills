#!/usr/bin/env python3
"""Generates the built-in Pride trees (Pufferfish-format JSON) into
src/main/resources/prideskills_packs/pride_skills/.  Run: python3 tools/gen_pride_trees.py"""
import json, math, os, shutil

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "prideskills_packs", "pride_skills")
NS = "prideskills"


def A(attr, value, op="multiply_base"):
    return {"type": "prideskills:attribute", "data": {"attribute": attr, "value": value, "operation": op}}


def ADD(attr, value):
    return A(attr, value, "addition")


def CMD(c):
    return {"type": "prideskills:command", "data": {"command": c}}


def EFF(e, amp=0):
    return {"type": "prideskills:effect", "data": {"effect": e, "amplifier": amp}}


def I(item):
    return {"type": "item", "data": {"item": item}}


def E(eff):
    return {"type": "effect", "data": {"effect": eff}}


def node(title, icon, rewards, desc="", frame="task", cost=1, size=1, req=0):
    d = {"title": title, "icon": icon, "frame": {"type": "advancement", "data": {"frame": frame}},
         "rewards": rewards if isinstance(rewards, list) else [rewards], "cost": cost}
    if desc: d["description"] = desc
    if size != 1: d["size"] = size
    if req: d["required_points"] = req
    return d


def chain(prefix, base_title, icon, reward_fn, n, desc):
    return [node(f"{base_title} {roman(i + 1)}", icon, reward_fn(i), desc) for i in range(n)]


def roman(n):
    return ["I", "II", "III", "IV", "V", "VI", "VII", "VIII"][n - 1]


def build(cat, title, icon, desc, root, branches, sources, xp_expr, bg, color, exclusive_root=False, ring_at=(1, 3), excl_pairs=(), spacing=44, start=56, extra_roots=None):
    """branches: list of (key, [node dicts]) laid out as spokes around the root(s)."""
    defs, skills, normal, excl = {}, {}, [], []
    nb = len(branches)
    if root is not None:
        defs["root"] = root
        skills["root"] = {"definition": "root", "x": 0, "y": 0, "root": True}
    ids = []
    for bi, (key, nodes) in enumerate(branches):
        ang = -math.pi / 2 + bi * 2 * math.pi / nb
        row = []
        for k, nd in enumerate(nodes):
            did = f"{key}_{k}"
            defs[did] = nd
            r = start + k * spacing
            # gentle swirl so spokes curve
            a = ang + k * 0.06
            sid = f"{key}{k}"
            skills[sid] = {"definition": did, "x": round(math.cos(a) * r), "y": round(math.sin(a) * r)}
            if root is None and k == 0:
                skills[sid]["root"] = True
            row.append(sid)
            if k == 0 and root is not None:
                normal.append(["root", sid])
            if k > 0:
                normal.append([row[k - 1], sid])
        ids.append(row)
    for k in ring_at:
        for bi in range(nb):
            a, b = ids[bi], ids[(bi + 1) % nb]
            if k < len(a) and k < len(b):
                normal.append([a[k], b[k]])
    for (b1, k1), (b2, k2) in excl_pairs:
        excl.append([ids[b1][k1], ids[b2][k2]])
    cat_json = {"title": title, "description": desc, "icon": I(icon), "background": bg, "unlocked_by_default": True,
                "exclusive_root": exclusive_root, "color": color}
    total = sum(d.get("cost", 1) for d in defs.values())
    cat_json["level_limit"] = total + 5
    exp = {"experience_per_level": {"type": "expression", "data": {"expression": xp_expr}}, "sources": sources}
    con = {"normal": {"bidirectional": normal}}
    if excl: con["exclusive"] = {"bidirectional": excl}
    d = os.path.join(ROOT, "data", NS, "puffish_skills", "categories", cat)
    os.makedirs(d, exist_ok=True)
    for name, obj in (("category", cat_json), ("definitions", defs), ("skills", skills), ("connections", con), ("experience", exp)):
        with open(os.path.join(d, name + ".json"), "w") as f:
            json.dump(obj, f, indent=1)
    return cat, len(skills)


def src(t, exp, variables=None, desc="", af=None):
    d = {"experience": exp, "description": desc}
    if variables: d["variables"] = variables
    if af: d["anti_farming"] = {"limit_per_chunk": af[0], "reset_after_seconds": af[1]}
    return {"type": "prideskills:" + t, "data": d}


def var(*ops):
    return {"operations": list(ops)}


def op(t, data=None):
    o = {"type": t}
    if data: o["data"] = data
    return o


XP = "30 + level * 10 + level ^ 1.7"
trees = []

# ------------------------------------------------------------------ COMBAT
trees.append(build("combat", "Combat", "minecraft:diamond_sword",
    "Blades, bows and grit. Every fight makes you stronger.",
    node("Fighter's Spirit", I("minecraft:iron_sword"), [A("prideskills:melee_damage", 0.03), ADD("max_health", 2)], "Where every warrior begins.", "challenge", 1, 1.3),
    [
        ("blade", [node("Sharpened Edge I", I("minecraft:stone_sword"), A("prideskills:melee_damage", 0.04), "Hit harder with swords, axes and fists."),
                   node("Sharpened Edge II", I("minecraft:iron_sword"), A("prideskills:melee_damage", 0.04)),
                   node("Keen Eye", E("strength"), ADD("prideskills:crit_chance", 0.05), "A chance to land critical blows.", "goal", 2),
                   node("Sharpened Edge III", I("minecraft:golden_sword"), A("prideskills:melee_damage", 0.05)),
                   node("Brutal Crits", I("minecraft:redstone"), ADD("prideskills:crit_damage", 0.25), "Critical hits deal +25% more."),
                   node("Executioner", I("minecraft:diamond_sword"), [A("prideskills:melee_damage", 0.10), ADD("prideskills:crit_chance", 0.08)], "Master of the blade.", "challenge", 3, 1.3, 10)]),
        ("archery", [node("Steady Aim I", I("minecraft:bow"), A("prideskills:ranged_damage", 0.05), "Arrows hit harder."),
                     node("Taut String", I("minecraft:string"), A("prideskills:bow_projectile_speed", 0.10), "Arrows fly faster and further."),
                     node("Steady Aim II", I("minecraft:arrow"), A("prideskills:ranged_damage", 0.05), "", "goal", 2),
                     node("Quiver Refill", I("minecraft:spectral_arrow"), CMD("give @s minecraft:arrow 32"), "A bundle of 32 arrows, right now."),
                     node("Steady Aim III", I("minecraft:tipped_arrow"), A("prideskills:ranged_damage", 0.07)),
                     node("Deadeye", I("minecraft:ender_eye"), [A("prideskills:ranged_damage", 0.15), A("prideskills:bow_projectile_speed", 0.15)], "Never miss.", "challenge", 3, 1.3, 10)]),
        ("guard", [node("Toughness I", I("minecraft:leather_chestplate"), A("prideskills:resistance", 0.03), "Take less damage from everything."),
                   node("Vitality I", E("health_boost"), ADD("max_health", 2), "+1 heart."),
                   node("Iron Skin", I("minecraft:iron_chestplate"), [ADD("armor", 2), A("prideskills:resistance", 0.03)], "", "goal", 2),
                   node("Vitality II", E("health_boost"), ADD("max_health", 2)),
                   node("Sentinel's Oath", I("minecraft:shield"), [ADD("knockback_resistance", 0.25), A("prideskills:melee_resistance", 0.08)], "Stand your ground. (Cannot take Berserker's Path)", "goal", 2),
                   node("Bulwark", I("minecraft:diamond_chestplate"), [ADD("max_health", 6), ADD("prideskills:thorns", 0.15)], "Attackers feel your armour bite back.", "challenge", 3, 1.3, 10)]),
        ("fury", [node("Quick Hands I", I("minecraft:feather"), A("attack_speed", 0.05), "Swing faster."),
                  node("Quick Hands II", I("minecraft:sugar"), A("attack_speed", 0.05)),
                  node("Vampiric Touch", I("minecraft:fermented_spider_eye"), ADD("prideskills:lifesteal", 0.03), "Heal for 3% of melee damage dealt.", "goal", 2),
                  node("Quick Hands III", I("minecraft:blaze_powder"), A("attack_speed", 0.07)),
                  node("Berserker's Path", I("minecraft:golden_axe"), [A("prideskills:melee_damage", 0.08), A("prideskills:resistance", -0.04)], "More damage, less defence. (Cannot take Sentinel's Oath)", "goal", 2),
                  node("Bloodlust", I("minecraft:nether_wart"), [ADD("prideskills:lifesteal", 0.06), A("attack_speed", 0.08)], "", "challenge", 3, 1.3, 10)]),
        ("agility", [node("Light Feet", I("minecraft:leather_boots"), A("movement_speed", 0.03), "Move a little faster."),
                     node("Evasion I", I("minecraft:rabbit_foot"), ADD("prideskills:dodge", 0.04), "Chance to dodge an attack completely."),
                     node("Footwork", E("speed"), A("prideskills:sprinting_speed", 0.06), "", "goal", 2),
                     node("Evasion II", I("minecraft:ghast_tear"), ADD("prideskills:dodge", 0.04)),
                     node("Phantom", I("minecraft:elytra"), [ADD("prideskills:dodge", 0.06), ADD("prideskills:stealth", 0.15)], "Hard to hit, hard to notice.", "challenge", 3, 1.3, 8)]),
        ("beasts", [node("Pack Leader I", I("minecraft:bone"), A("prideskills:tamed_damage", 0.10), "Your tamed wolves and cats hit harder."),
                    node("Loyal Hide", I("minecraft:leather"), A("prideskills:tamed_resistance", 0.15), "Your pets take less damage."),
                    node("Pack Leader II", I("minecraft:cooked_beef"), A("prideskills:tamed_damage", 0.15), "", "goal", 2),
                    node("Alpha", I("minecraft:lead"), [A("prideskills:tamed_damage", 0.25), A("prideskills:tamed_resistance", 0.20)], "", "challenge", 3, 1.3, 8)]),
    ],
    [src("kill_entity", "dropped_xp + max_health / 8", {"dropped_xp": var(op("get_dropped_experience")), "max_health": var(op("get_killed_living_entity"), op("get_max_health"))},
         "Defeat mobs: their XP drop + 1/8 of their max health.", (20, 300)),
     src("deal_damage", "min(dealt_damage, 20) * 0.1", None, "A little for every hit you land.")],
    XP, "textures/gui/advancements/backgrounds/adventure.png", "E40303", excl_pairs=(((2, 4), (3, 4)),)))

# ------------------------------------------------------------------ MINING
mine_vars = {"is_ore": var(op("get_mined_block_state"), op("prideskills:test", {"block": "#c:ores"})),
             "is_stone": var(op("get_mined_block_state"), op("prideskills:test", {"block": "#base_stone_overworld"})),
             "is_dirt": var(op("get_mined_block_state"), op("prideskills:test", {"block": "#dirt"})),
             "silk": var(op("get_tool_item_stack"), op("prideskills:test", {"nbt": "{Enchantments:[{id:\"minecraft:silk_touch\"}]}"}))}
trees.append(build("mining", "Mining", "minecraft:diamond_pickaxe",
    "Dig deep. Ores are worth far more than stone.",
    node("Miner's Instinct", I("minecraft:stone_pickaxe"), [A("prideskills:mining_speed", 0.05)], "The first swing of a long career.", "challenge", 1, 1.3),
    [
        ("speed", [node("Quick Pick I", I("minecraft:wooden_pickaxe"), A("prideskills:pickaxe_speed", 0.08), "Pickaxes dig faster."),
                   node("Quick Pick II", I("minecraft:iron_pickaxe"), A("prideskills:pickaxe_speed", 0.08)),
                   node("Momentum", E("haste"), A("prideskills:mining_speed", 0.08), "Every tool digs faster.", "goal", 2),
                   node("Quick Pick III", I("minecraft:golden_pickaxe"), A("prideskills:pickaxe_speed", 0.12)),
                   node("Tunnel Bore", I("minecraft:diamond_pickaxe"), [A("prideskills:mining_speed", 0.20)], "Stone melts before you.", "challenge", 3, 1.3, 10)]),
        ("fortune", [node("Lucky Strike I", I("minecraft:coal"), ADD("prideskills:fortune", 0.10), "Chance for an extra Fortune level on ores."),
                     node("Lucky Strike II", I("minecraft:redstone"), ADD("prideskills:fortune", 0.15)),
                     node("Gem Sense", I("minecraft:emerald"), ADD("prideskills:fortune", 0.25), "", "goal", 2),
                     node("Lucky Strike III", I("minecraft:dye:4"), ADD("prideskills:fortune", 0.20)),
                     node("Motherlode", I("minecraft:diamond"), [ADD("prideskills:fortune", 0.50), CMD("give @s minecraft:diamond 2")], "Fortune +0.5 and two diamonds to celebrate.", "challenge", 3, 1.3, 10)]),
        ("dig", [node("Shovel Knight I", I("minecraft:wooden_shovel"), A("prideskills:shovel_speed", 0.10), "Shovels dig faster."),
                 node("Shovel Knight II", I("minecraft:iron_shovel"), A("prideskills:shovel_speed", 0.12)),
                 node("Earthmover", I("minecraft:gravel"), A("prideskills:shovel_speed", 0.20), "", "goal", 2),
                 node("Landscaper", I("minecraft:diamond_shovel"), [A("prideskills:shovel_speed", 0.25), ADD("reach", 0.5)], "Dig faster and reach further.", "challenge", 3, 1.3, 8)]),
        ("deep", [node("Dark Sight", E("night_vision"), ADD("prideskills:night_vision", 1), "See in the dark forever (night vision)."),
                  node("Cave Lungs", I("minecraft:glass_bottle"), ADD("prideskills:water_breathing", 1), "Breathe underwater in flooded caves.", "goal", 2),
                  node("Stone Skin", I("minecraft:cobblestone"), [A("prideskills:resistance", 0.04), A("prideskills:explosion_resistance", 0.15)], "Creepers and cave-ins hurt less."),
                  node("Delver", I("minecraft:torch"), [ADD("max_health", 4), EFF("haste")], "Permanent Haste and two extra hearts.", "challenge", 3, 1.3, 10)]),
        ("wealth", [node("Prospector I", I("minecraft:gold_nugget"), ADD("luck", 0.25), "Better loot from chests and fishing."),
                    node("Ore Wisdom", I("minecraft:experience_bottle"), A("prideskills:experience", 0.08), "More vanilla XP from everything."),
                    node("Prospector II", I("minecraft:gold_ingot"), ADD("luck", 0.5), "", "goal", 2),
                    node("Midas", I("minecraft:gold_block"), [A("prideskills:experience", 0.15), ADD("luck", 1)], "", "challenge", 3, 1.3, 8)]),
    ],
    [src("mine_block", [{"condition": "is_ore & !silk", "expression": "8"}, {"condition": "is_ore & silk", "expression": "2"},
                        {"condition": "is_stone", "expression": "0.4"}, {"condition": "is_dirt", "expression": "0.15"}],
         mine_vars, "Ores give 8 xp (2 with Silk Touch), stone 0.4, dirt 0.15.")],
    XP, "textures/gui/advancements/backgrounds/stone.png", "8E8E8E"))

# ------------------------------------------------------------------ FARMING
trees.append(build("farming", "Farming", "minecraft:wheat",
    "Crops, critters, fish and forests.",
    node("Green Thumb", I("minecraft:wheat_seeds"), [ADD("prideskills:crop_yield", 0.05)], "A farmer's first harvest.", "challenge", 1, 1.3),
    [
        ("harvest", [node("Bountiful I", I("minecraft:wheat"), ADD("prideskills:crop_yield", 0.10), "Chance of a double harvest from mature crops."),
                     node("Swift Scythe", I("minecraft:iron_hoe"), A("prideskills:hoe_speed", 0.25), "Hoes work faster."),
                     node("Bountiful II", I("minecraft:carrot"), ADD("prideskills:crop_yield", 0.15), "", "goal", 2),
                     node("Bountiful III", I("minecraft:potato"), ADD("prideskills:crop_yield", 0.20)),
                     node("Golden Harvest", I("minecraft:golden_carrot"), [ADD("prideskills:crop_yield", 0.35), CMD("give @s minecraft:golden_carrot 8")], "", "challenge", 3, 1.3, 10)]),
        ("ranch", [node("Animal Friend", I("minecraft:wheat"), ADD("prideskills:breeding_twins", 0.10), "Bred animals sometimes have twins."),
                   node("Herder", I("minecraft:lead"), A("movement_speed", 0.02), "Keep up with the herd."),
                   node("Fertile Fields", I("minecraft:egg"), ADD("prideskills:breeding_twins", 0.15), "", "goal", 2),
                   node("Rancher", I("minecraft:saddle"), [ADD("prideskills:breeding_twins", 0.25), A("prideskills:tamed_resistance", 0.10)], "", "challenge", 3, 1.3, 8)]),
        ("angler", [node("Patient Line I", I("minecraft:fishing_rod"), ADD("prideskills:fishing_luck", 0.10), "Chance of an extra catch."),
                    node("Sea Luck", I("minecraft:fish:1"), ADD("luck", 0.5), "Better treasure from the sea."),
                    node("Patient Line II", I("minecraft:fish:2"), ADD("prideskills:fishing_luck", 0.15), "", "goal", 2),
                    node("Gills", E("water_breathing"), [ADD("prideskills:water_breathing", 1), A("swim_speed", 0.15)], "Breathe and swim like a fish."),
                    node("Master Angler", I("minecraft:fish:3"), [ADD("prideskills:fishing_luck", 0.30), ADD("luck", 1)], "", "challenge", 3, 1.3, 10)]),
        ("hearth", [node("Hearty Meals I", I("minecraft:bread"), A("prideskills:stamina", 0.10), "Get hungry more slowly."),
                    node("Herbal Remedy", E("regeneration"), A("prideskills:healing", 0.08), "All healing is stronger."),
                    node("Hearty Meals II", I("minecraft:cooked_beef"), A("prideskills:stamina", 0.15), "", "goal", 2),
                    node("Full Pantry", I("minecraft:cake"), ADD("prideskills:hunger_regen", 1), "Restore 1 food point every 30 seconds."),
                    node("Feast", I("minecraft:golden_apple"), [ADD("max_health", 4), A("prideskills:healing", 0.15)], "", "challenge", 3, 1.3, 10)]),
        ("wood", [node("Lumberjack I", I("minecraft:wooden_axe"), A("prideskills:axe_speed", 0.10), "Axes chop faster."),
                  node("Timber I", I("minecraft:log"), ADD("prideskills:log_yield", 0.10), "Chance of an extra log."),
                  node("Lumberjack II", I("minecraft:iron_axe"), A("prideskills:axe_speed", 0.15), "", "goal", 2),
                  node("Timber II", I("minecraft:log2"), ADD("prideskills:log_yield", 0.15)),
                  node("Forest Lord", I("minecraft:sapling"), [A("prideskills:axe_speed", 0.30), ADD("prideskills:log_yield", 0.25)], "", "challenge", 3, 1.3, 10)]),
    ],
    [src("mine_block", [{"condition": "crop & ripe", "expression": "3"}, {"condition": "log", "expression": "1"}],
         {"crop": var(op("get_mined_block_state"), op("prideskills:test", {"block": "#minecraft:crops"})),
          "ripe": var(op("get_mined_block_state"), op("prideskills:is_mature")),
          "log": var(op("get_mined_block_state"), op("prideskills:test", {"block": "#logs"}))}, "Harvest ripe crops (3 xp) and chop logs (1 xp)."),
     src("breed_animal", "8", None, "Breed animals: 8 xp.", (12, 300)),
     src("fish_item", "6", None, "Catch anything while fishing: 6 xp."),
     src("tame_animal", "15", None, "Tame an animal: 15 xp."),
     src("eat_food", "food * 0.5", None, "Eat food: half its hunger value.")],
    XP, "textures/gui/advancements/backgrounds/husbandry.png", "008026"))

# ------------------------------------------------------------------ MAGIC
trees.append(build("magic", "Magic", "minecraft:enchanted_book",
    "Enchanting, brewing and the arcane.",
    node("Spark of Magic", I("minecraft:glowstone_dust"), [A("prideskills:magic_damage", 0.05), A("prideskills:experience", 0.03)], "Magic stirs.", "challenge", 1, 1.3),
    [
        ("arcane", [node("Arcane Power I", I("minecraft:blaze_powder"), A("prideskills:magic_damage", 0.10), "Potions of harming and magic hit harder."),
                    node("Arcane Power II", I("minecraft:blaze_rod"), A("prideskills:magic_damage", 0.10)),
                    node("Spellweaver", I("minecraft:ender_pearl"), A("prideskills:magic_damage", 0.15), "", "goal", 2),
                    node("Archmage", I("minecraft:nether_star"), [A("prideskills:magic_damage", 0.25), ADD("prideskills:regeneration", 0.5)], "", "challenge", 3, 1.3, 8)]),
        ("ward", [node("Warding I", I("minecraft:magma_cream"), A("prideskills:magic_resistance", 0.10), "Take less magic damage."),
                  node("Flame Ward", E("fire_resistance"), A("prideskills:fire_resistance", 0.15), "Take less fire damage."),
                  node("Warding II", I("minecraft:ghast_tear"), A("prideskills:magic_resistance", 0.12), "", "goal", 2),
                  node("Aegis", I("minecraft:totem_of_undying"), [A("prideskills:magic_resistance", 0.20), A("prideskills:fire_resistance", 0.20)], "", "challenge", 3, 1.3, 8)]),
        ("alchemy", [node("Lasting Brews I", I("minecraft:potion"), A("prideskills:potion_duration", 0.15), "Good potions last longer."),
                     node("Lasting Brews II", I("minecraft:brewing_stand"), A("prideskills:potion_duration", 0.15)),
                     node("Alchemist", I("minecraft:cauldron"), [A("prideskills:potion_duration", 0.25), CMD("give @s minecraft:potion 1 0 {Potion:\"minecraft:long_night_vision\"}")], "", "goal", 2),
                     node("Elixir Master", I("minecraft:dragon_breath"), [A("prideskills:potion_duration", 0.40), A("prideskills:healing", 0.10)], "", "challenge", 3, 1.3, 8)]),
        ("wisdom", [node("Wisdom I", I("minecraft:book"), A("prideskills:experience", 0.08), "More vanilla XP from orbs."),
                    node("Wisdom II", I("minecraft:bookshelf"), A("prideskills:experience", 0.08)),
                    node("Scholar", I("minecraft:experience_bottle"), [A("prideskills:experience", 0.12), CMD("give @s minecraft:experience_bottle 16")], "", "goal", 2),
                    node("Sage", I("minecraft:written_book"), A("prideskills:experience", 0.25), "", "challenge", 3, 1.3, 8)]),
        ("enchant", [node("Thrifty Enchanter I", I("minecraft:enchanting_table"), ADD("prideskills:enchant_discount", 1), "Get 1 level back after each enchant."),
                     node("Lapis Pouch", I("minecraft:dye:4"), CMD("give @s minecraft:dye 32 4"), "32 lapis lazuli."),
                     node("Thrifty Enchanter II", I("minecraft:enchanted_book"), ADD("prideskills:enchant_discount", 1), "", "goal", 2),
                     node("Runesmith", I("minecraft:anvil"), [A("prideskills:repair_cost", -0.25)], "Anvil repairs cost 25% less.", "challenge", 3, 1.3, 8)]),
        ("mystic", [node("Owl Eyes", E("night_vision"), ADD("prideskills:night_vision", 1), "Permanent night vision."),
                    node("Aura of Life", E("regeneration"), ADD("prideskills:regeneration", 0.5), "Regenerate half a heart every 5 seconds."),
                    node("Featherfall", I("minecraft:feather"), A("prideskills:fall_resistance", 0.30), "", "goal", 2),
                    node("Ascendant", I("minecraft:beacon"), [EFF("luck"), ADD("max_health", 4)], "Permanent Luck and two hearts.", "challenge", 3, 1.3, 8)]),
    ],
    [src("enchant_item", "levels * 1.5 + 5", {"levels": var(op("get_levels"))}, "Enchant items: 5 xp + 1.5 per enchanting level."),
     src("drink_potion", "6", None, "Drink potions: 6 xp."),
     src("gain_experience", "amount * 0.4", None, "Pick up XP orbs: 0.4 per point.")],
    XP, "textures/gui/advancements/backgrounds/end.png", "732982"))

# ------------------------------------------------------------------ CRAFTING
trees.append(build("crafting", "Crafting", "minecraft:crafting_table",
    "Smiths, smelters and builders.",
    node("Apprentice", I("minecraft:crafting_table"), [ADD("prideskills:crafting_refund", 0.02)], "Learn the trade.", "challenge", 1, 1.3),
    [
        ("artisan", [node("Frugal I", I("minecraft:stick"), ADD("prideskills:crafting_refund", 0.03), "Chance to get an ingredient back when crafting."),
                     node("Frugal II", I("minecraft:planks"), ADD("prideskills:crafting_refund", 0.04)),
                     node("Master Artisan", I("minecraft:chest"), ADD("prideskills:crafting_refund", 0.06), "", "goal", 2),
                     node("Grand Artisan", I("minecraft:ender_chest"), [ADD("prideskills:crafting_refund", 0.10), CMD("give @s minecraft:ender_chest 1")], "", "challenge", 3, 1.3, 8)]),
        ("smelter", [node("Hot Hands I", I("minecraft:furnace"), ADD("prideskills:smelting_bonus", 0.05), "Chance of a bonus item when taking smelted items."),
                     node("Coal Saver", I("minecraft:coal"), CMD("give @s minecraft:coal 32"), "32 coal for the road."),
                     node("Hot Hands II", I("minecraft:iron_ingot"), ADD("prideskills:smelting_bonus", 0.08), "", "goal", 2),
                     node("Forgemaster", I("minecraft:lava_bucket"), ADD("prideskills:smelting_bonus", 0.15), "", "challenge", 3, 1.3, 8)]),
        ("smith", [node("Smithing I", I("minecraft:iron_ingot"), A("prideskills:repair_cost", -0.08), "Anvil work costs fewer levels."),
                   node("Smithing II", I("minecraft:anvil"), A("prideskills:repair_cost", -0.08)),
                   node("Armorer", I("minecraft:iron_chestplate"), [ADD("armor", 2)], "", "goal", 2),
                   node("Smithing III", I("minecraft:diamond"), A("prideskills:repair_cost", -0.12)),
                   node("Legendary Smith", I("minecraft:diamond_chestplate"), [ADD("armor", 3), ADD("armor_toughness", 2)], "", "challenge", 3, 1.3, 10)]),
        ("builder", [node("Long Arms I", I("minecraft:ladder"), ADD("reach", 0.5), "Reach blocks a little further."),
                     node("Scaffolder", I("minecraft:planks"), A("prideskills:mining_speed", 0.05), "Tear down mistakes faster."),
                     node("Long Arms II", I("minecraft:fence"), ADD("reach", 0.75), "", "goal", 2),
                     node("Architect", I("minecraft:brick_block"), [ADD("reach", 1.0), CMD("give @s minecraft:stonebrick 64")], "", "challenge", 3, 1.3, 8)]),
        ("tinker", [node("Redstone Kit", I("minecraft:redstone"), CMD("give @s minecraft:redstone 32"), "32 redstone dust."),
                    node("Piston Pack", I("minecraft:piston"), CMD("give @s minecraft:piston 8"), "8 pistons."),
                    node("Tinker's Luck", I("minecraft:repeater"), ADD("luck", 0.5), "", "goal", 2),
                    node("Inventor", I("minecraft:observer"), [CMD("give @s minecraft:observer 8"), CMD("give @s minecraft:hopper 4"), ADD("prideskills:crafting_refund", 0.05)], "", "challenge", 3, 1.3, 8)]),
    ],
    [src("craft_item", "min(count, 8) * 0.6", None, "Craft anything: 0.6 xp per item (max 8 per craft)."),
     src("smelt_item", "count * 0.5", None, "Take smelted items out of a furnace: 0.5 xp each."),
     src("place_block", "0.1", None, "Place blocks: 0.1 xp each.", (200, 120))],
    XP, "textures/gui/advancements/backgrounds/husbandry.png", "FF8C00"))

# ------------------------------------------------------------------ EXPLORATION
trees.append(build("exploration", "Exploration", "minecraft:compass",
    "Walk far, see everything, sleep under strange skies.",
    node("Wanderlust", I("minecraft:map"), [A("movement_speed", 0.02)], "The road calls.", "challenge", 1, 1.3),
    [
        ("stride", [node("Stride I", I("minecraft:leather_boots"), A("movement_speed", 0.03), "Walk faster."),
                    node("Stride II", I("minecraft:iron_boots"), A("movement_speed", 0.03)),
                    node("Roadrunner", E("speed"), A("prideskills:sprinting_speed", 0.08), "Sprint faster.", "goal", 2),
                    node("Windwalker", I("minecraft:diamond_boots"), [A("movement_speed", 0.06), A("prideskills:sprinting_speed", 0.10)], "", "challenge", 3, 1.3, 8)]),
        ("leap", [node("Spring Step I", I("minecraft:slime_ball"), A("prideskills:jump", 0.08), "Jump higher."),
                  node("Soft Landing", I("minecraft:wool"), A("prideskills:fall_resistance", 0.25), "Fall damage reduced."),
                  node("Spring Step II", E("jump_boost"), A("prideskills:jump", 0.10), "", "goal", 2),
                  node("Skybound", I("minecraft:elytra"), [A("prideskills:jump", 0.15), A("prideskills:fall_resistance", 0.40)], "", "challenge", 3, 1.3, 8)]),
        ("swim", [node("Strong Strokes I", I("minecraft:water_bucket"), A("swim_speed", 0.20), "Swim faster."),
                  node("Deep Breath", E("water_breathing"), ADD("prideskills:water_breathing", 1), "Breathe underwater.", "goal", 2),
                  node("Strong Strokes II", I("minecraft:prismarine_shard"), A("swim_speed", 0.25)),
                  node("Tidecaller", I("minecraft:prismarine_crystals"), [A("swim_speed", 0.35), EFF("night_vision")], "", "challenge", 3, 1.3, 8)]),
        ("survivor", [node("Trail Rations", I("minecraft:bread"), A("prideskills:stamina", 0.10), "Travel further on a full stomach."),
                      node("Thick Skin", E("health_boost"), ADD("max_health", 2), "+1 heart."),
                      node("Second Wind", E("regeneration"), ADD("prideskills:regeneration", 0.5), "", "goal", 2),
                      node("Survivor", I("minecraft:golden_apple"), [ADD("max_health", 4), A("prideskills:stamina", 0.15)], "", "challenge", 3, 1.3, 8)]),
        ("wayfarer", [node("Quiet Steps", I("minecraft:wool:15"), ADD("prideskills:stealth", 0.10), "Mobs notice you from less far away."),
                      node("Lucky Traveller", I("minecraft:rabbit_foot"), ADD("luck", 0.5), "Better loot in faraway chests."),
                      node("Pathfinder", I("minecraft:compass"), [ADD("prideskills:stealth", 0.15), CMD("give @s minecraft:ender_pearl 8")], "", "goal", 2),
                      node("Worldwalker", I("minecraft:ender_eye"), [ADD("prideskills:stealth", 0.20), A("movement_speed", 0.05), CMD("give @s minecraft:ender_eye 4")], "", "challenge", 3, 1.3, 8)]),
    ],
    [src("travel", "distance * 0.12", None, "Walk, sprint, swim or fly: about 3 xp per 25 blocks."),
     src("discover_biome", "30", None, "Find a biome you have never been to: 30 xp."),
     src("advancement", [{"condition": "is_challenge", "expression": "60"}, {"condition": "is_goal", "expression": "30"}, {"condition": "!is_challenge & !is_goal", "expression": "15"}], None,
         "Earn advancements: 15 xp (goals 30, challenges 60)."),
     src("change_dimension", "20", None, "Travel to another dimension: 20 xp.", (3, 600)),
     src("sleep", "5", None, "Sleep through the night: 5 xp.")],
    XP, "textures/gui/advancements/backgrounds/adventure.png", "5BCEFA"))

# ------------------------------------------------------------------ CLASSES (pick one)
classes = [
    ("warrior", "Warrior", "minecraft:iron_sword", [ADD("max_health", 4), A("prideskills:melee_damage", 0.10), A("prideskills:ranged_damage", -0.10)],
     "+2 hearts, +10% melee, -10% ranged.",
     [("Battle Hardened", I("minecraft:iron_chestplate"), A("prideskills:resistance", 0.06)), ("Cleave", I("minecraft:iron_axe"), A("prideskills:melee_damage", 0.08)),
      ("Unbreakable", E("resistance"), ADD("max_health", 4)), ("Warlord", I("minecraft:diamond_sword"), [A("prideskills:melee_damage", 0.15), ADD("knockback_resistance", 0.3)])]),
    ("ranger", "Ranger", "minecraft:bow", [A("prideskills:ranged_damage", 0.15), A("movement_speed", 0.03), ADD("max_health", -2)],
     "+15% ranged, +3% speed, -1 heart.",
     [("Fletcher", I("minecraft:arrow"), CMD("give @s minecraft:arrow 64")), ("Swift Shot", I("minecraft:feather"), A("prideskills:bow_projectile_speed", 0.20)),
      ("Hunter's Mark", I("minecraft:spectral_arrow"), A("prideskills:ranged_damage", 0.10)), ("Sharpshooter", I("minecraft:ender_eye"), [A("prideskills:ranged_damage", 0.20), ADD("prideskills:crit_chance", 0.10)])]),
    ("mage", "Mage", "minecraft:blaze_rod", [A("prideskills:magic_damage", 0.25), A("prideskills:potion_duration", 0.20), A("prideskills:melee_damage", -0.10)],
     "+25% magic, +20% potion time, -10% melee.",
     [("Mana Font", I("minecraft:experience_bottle"), A("prideskills:experience", 0.10)), ("Arcane Shield", E("absorption"), A("prideskills:magic_resistance", 0.20)),
      ("Owl Sight", E("night_vision"), ADD("prideskills:night_vision", 1)), ("Archmage", I("minecraft:nether_star"), [A("prideskills:magic_damage", 0.30), ADD("prideskills:regeneration", 0.5)])]),
    ("rogue", "Rogue", "minecraft:golden_sword", [ADD("prideskills:crit_chance", 0.10), ADD("prideskills:stealth", 0.15), ADD("max_health", -2)],
     "+10% crit chance, stealth, -1 heart.",
     [("Shadowstep", I("minecraft:coal"), ADD("prideskills:dodge", 0.06)), ("Backstab", I("minecraft:iron_sword"), ADD("prideskills:crit_damage", 0.40)),
      ("Light Fingers", I("minecraft:gold_nugget"), ADD("luck", 1)), ("Assassin", I("minecraft:wither_skeleton_skull"), [ADD("prideskills:crit_chance", 0.12), ADD("prideskills:stealth", 0.20)])]),
    ("paladin", "Paladin", "minecraft:shield", [A("prideskills:resistance", 0.10), A("prideskills:healing", 0.15), A("attack_speed", -0.05)],
     "+10% resistance, +15% healing, -5% attack speed.",
     [("Holy Light", E("regeneration"), ADD("prideskills:regeneration", 0.5)), ("Retribution", I("minecraft:cactus"), ADD("prideskills:thorns", 0.20)),
      ("Bastion", I("minecraft:iron_block"), ADD("armor", 3)), ("Crusader", I("minecraft:golden_apple"), [ADD("max_health", 6), A("prideskills:healing", 0.20)])]),
    ("druid", "Druid", "minecraft:sapling", [ADD("prideskills:crop_yield", 0.20), A("prideskills:tamed_damage", 0.20), A("prideskills:melee_damage", -0.05)],
     "+20% crop chance, stronger pets, -5% melee.",
     [("Wild Bond", I("minecraft:bone"), A("prideskills:tamed_resistance", 0.25)), ("Grove Tender", I("minecraft:dye:15"), CMD("give @s minecraft:dye 32 15")),
      ("Nature's Mend", E("regeneration"), A("prideskills:healing", 0.20)), ("Archdruid", I("minecraft:leaves"), [ADD("prideskills:breeding_twins", 0.30), ADD("prideskills:crop_yield", 0.30)])]),
    ("dwarf", "Dwarf", "minecraft:iron_pickaxe", [A("prideskills:mining_speed", 0.15), ADD("prideskills:fortune", 0.25), A("movement_speed", -0.03)],
     "+15% mining speed, +0.25 fortune, -3% speed.",
     [("Stonesense", E("night_vision"), ADD("prideskills:night_vision", 1)), ("Deep Pockets", I("minecraft:chest"), ADD("prideskills:fortune", 0.25)),
      ("Iron Gut", I("minecraft:cooked_porkchop"), A("prideskills:stamina", 0.20)), ("Mountain King", I("minecraft:diamond_pickaxe"), [A("prideskills:mining_speed", 0.25), ADD("max_health", 4)])]),
    ("bard", "Bard", "minecraft:jukebox", [ADD("luck", 1), A("prideskills:experience", 0.15), A("prideskills:resistance", -0.05)],
     "+1 luck, +15% XP, -5% resistance.",
     [("Inspiring Tune", I("minecraft:record_cat"), A("movement_speed", 0.04)), ("Silver Tongue", I("minecraft:emerald"), CMD("give @s minecraft:emerald 8")),
      ("Encore", I("minecraft:note_block"), A("prideskills:experience", 0.10)), ("Maestro", I("minecraft:record_13"), [ADD("luck", 2), A("prideskills:sprinting_speed", 0.10)])]),
]
branches = []
for key, name, icon, root_rw, root_desc, perks in classes:
    nodes = [node("The " + name, I(icon), root_rw, root_desc + " Choosing a class locks the others (respec to change).", "challenge", 1, 1.4)]
    for i, (t, ic, rw) in enumerate(perks):
        last = i == len(perks) - 1
        nodes.append(node(t, ic, rw, "", "challenge" if last else ("goal" if i == 1 else "task"), 3 if last else (2 if i == 1 else 1), 1.3 if last else 1, 6 if last else 0))
    branches.append((key, nodes))
trees.append(build("classes", "Classes", "minecraft:nether_star",
    "Pick ONE class. Each class is a path with strengths and a weakness.",
    None, branches,
    [src("gain_experience", "amount * 0.5", None, "Pick up XP orbs: 0.5 per point."),
     src("level_up", "levels * 10", None, "Gain a vanilla XP level: 10 xp."),
     src("kill_entity", "max_health / 10", {"max_health": var(op("get_killed_living_entity"), op("get_max_health"))}, "Defeat mobs: 1/10 of their max health.", (20, 300))],
    "40 + level * 15", "textures/gui/advancements/backgrounds/nether.png", "F5A9B8", exclusive_root=True, ring_at=(), start=70, spacing=46))

with open(os.path.join(ROOT, "data", NS, "puffish_skills", "config.json"), "w") as f:
    json.dump({"version": 3, "categories": [t[0] for t in trees]}, f, indent=1)
with open(os.path.join(ROOT, "prideskills_pack.json"), "w") as f:
    json.dump({"title": "Pride Skills", "author": "crunkazcanbe", "license": "MIT"}, f, indent=1)
print("trees:", trees, "total skills:", sum(t[1] for t in trees))
