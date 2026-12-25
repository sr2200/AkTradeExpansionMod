// Generates the relic goods (design AB-13): one goods file per relic, the goods group "relics" and the item tag
// ak_trade_expansion:relics (the client hides relic rows of the sell tab the player has none of).
// Run in Source/TradeExpansion: node tools/relics/genrelics.js
// Edit the tables below, not the generated files.
const fs = require('fs');
const path = require('path');

const root = path.join(__dirname, '..', '..', 'src', 'main', 'resources', 'data', 'ak_trade_expansion');
const goodsDir = path.join(root, 'ak_trade_expansion', 'goods');
const groupFile = path.join(root, 'ak_trade_expansion', 'goods_group', 'relics.json');
const tagFile = path.join(root, 'tags', 'item', 'relics.json');

const biome = b => ({ type: 'ak_trade_expansion:biome', biome: b });
const dimension = d => ({ type: 'ak_trade_expansion:dimension', dimension: d });
const villager = v => ({ type: 'ak_trade_expansion:villager_type', villager_type: v });
const anyOf = (...terms) => [{ type: 'ak_trade_expansion:any_of', terms }];

// Where a relic sells: the markets near where it is found.
const WHERE = {
	// desert pyramids and wells
	desert: anyOf(villager('minecraft:desert'), biome('minecraft:desert'), biome('#minecraft:is_badlands')),
	// ocean ruins, shipwrecks, ocean monuments
	coast: anyOf(biome('#minecraft:is_beach'), biome('#minecraft:is_ocean')),
	// trail ruins, jungle temples, woodland mansions
	forest: anyOf(biome('#minecraft:is_forest'), biome('#minecraft:is_taiga'), biome('#minecraft:is_jungle'), villager('minecraft:taiga')),
	// ancient cities (deep under the mountains)
	mountain: anyOf(biome('#minecraft:is_mountain'), villager('minecraft:snow')),
	// trial chambers, strongholds, outposts, dungeons: anywhere in the overworld
	overworld: [dimension('minecraft:overworld')],
	nether: [dimension('minecraft:the_nether')],
	end: [dimension('minecraft:the_end')],
};

// [item path (minecraft, or a full id), base price, where]
const RELICS = [
	// pottery sherds
	['archer_pottery_sherd', 80, 'desert'],
	['miner_pottery_sherd', 80, 'desert'],
	['prize_pottery_sherd', 80, 'desert'],
	['skull_pottery_sherd', 80, 'desert'],
	['arms_up_pottery_sherd', 80, 'desert'],
	['brewer_pottery_sherd', 80, 'desert'],
	['angler_pottery_sherd', 80, 'coast'],
	['blade_pottery_sherd', 80, 'coast'],
	['explorer_pottery_sherd', 80, 'coast'],
	['mourner_pottery_sherd', 80, 'coast'],
	['plenty_pottery_sherd', 80, 'coast'],
	['shelter_pottery_sherd', 80, 'coast'],
	['snort_pottery_sherd', 80, 'coast'],
	['burn_pottery_sherd', 100, 'forest'],
	['danger_pottery_sherd', 100, 'forest'],
	['friend_pottery_sherd', 100, 'forest'],
	['heart_pottery_sherd', 100, 'forest'],
	['heartbreak_pottery_sherd', 100, 'forest'],
	['howl_pottery_sherd', 100, 'forest'],
	['sheaf_pottery_sherd', 100, 'forest'],
	['flow_pottery_sherd', 90, 'overworld'],
	['guster_pottery_sherd', 90, 'overworld'],
	['scrape_pottery_sherd', 90, 'overworld'],
	// smithing templates
	['dune_armor_trim_smithing_template', 200, 'desert'],
	['coast_armor_trim_smithing_template', 200, 'coast'],
	['tide_armor_trim_smithing_template', 400, 'coast'],
	['wild_armor_trim_smithing_template', 200, 'forest'],
	['vex_armor_trim_smithing_template', 400, 'forest'],
	['wayfinder_armor_trim_smithing_template', 200, 'forest'],
	['host_armor_trim_smithing_template', 200, 'forest'],
	['raiser_armor_trim_smithing_template', 200, 'forest'],
	['shaper_armor_trim_smithing_template', 200, 'forest'],
	['ward_armor_trim_smithing_template', 400, 'mountain'],
	['silence_armor_trim_smithing_template', 600, 'mountain'],
	['sentry_armor_trim_smithing_template', 200, 'overworld'],
	['eye_armor_trim_smithing_template', 400, 'overworld'],
	['flow_armor_trim_smithing_template', 200, 'overworld'],
	['bolt_armor_trim_smithing_template', 200, 'overworld'],
	['rib_armor_trim_smithing_template', 200, 'nether'],
	['snout_armor_trim_smithing_template', 200, 'nether'],
	['netherite_upgrade_smithing_template', 300, 'nether'],
	['spire_armor_trim_smithing_template', 400, 'end'],
	// music discs
	['music_disc_13', 120, 'overworld'],
	['music_disc_cat', 120, 'overworld'],
	['music_disc_blocks', 120, 'overworld'],
	['music_disc_chirp', 120, 'overworld'],
	['music_disc_far', 120, 'overworld'],
	['music_disc_mall', 120, 'overworld'],
	['music_disc_mellohi', 120, 'overworld'],
	['music_disc_stal', 120, 'overworld'],
	['music_disc_strad', 120, 'overworld'],
	['music_disc_ward', 120, 'overworld'],
	['music_disc_11', 120, 'overworld'],
	['music_disc_wait', 120, 'overworld'],
	['music_disc_otherside', 250, 'overworld'],
	['music_disc_creator', 250, 'overworld'],
	['music_disc_creator_music_box', 250, 'overworld'],
	['music_disc_precipice', 250, 'overworld'],
	['music_disc_bounce', 250, 'overworld'],
	['music_disc_flurry', 250, 'overworld'],
	['music_disc_lava_chicken', 250, 'overworld'],
	['music_disc_relic', 250, 'forest'],
	['music_disc_5', 250, 'mountain'],
	['disc_fragment_5', 40, 'mountain'],
	['music_disc_pigstep', 250, 'nether'],
	['music_disc_tears', 250, 'nether'],
	// other finds
	['trial_key', 25, 'overworld'],
	['ominous_trial_key', 120, 'overworld'],
	['heavy_core', 700, 'overworld'],
	['mace', 900, 'overworld'],
	['enchanted_golden_apple', 1500, 'overworld'],
	['echo_shard', 60, 'mountain'],
	// AB-15 (v1.45): the antiques of this mod, one of each old people
	['ak_trade_expansion:antique_goblet', 250, 'desert'],
	['ak_trade_expansion:antique_necklace', 250, 'coast'],
	['ak_trade_expansion:antique_figurine', 300, 'forest'],
	['ak_trade_expansion:antique_mask', 400, 'mountain'],
	// AB-21 (v1.65): the two rarer ones of each people
	['ak_trade_expansion:antique_scarab', 300, 'desert'],
	['ak_trade_expansion:antique_tablet', 300, 'desert'],
	['ak_trade_expansion:antique_conch', 300, 'coast'],
	['ak_trade_expansion:antique_compass', 300, 'coast'],
	['ak_trade_expansion:antique_bell', 350, 'forest'],
	['ak_trade_expansion:antique_lamp', 350, 'forest'],
	['ak_trade_expansion:antique_key', 450, 'mountain'],
	['ak_trade_expansion:antique_orb', 450, 'mountain'],
];

const json = v => JSON.stringify(v, null, 2) + '\n';
const ids = [];
const items = [];
for (const [entry, price, where] of RELICS) {
	if (!WHERE[where]) throw new Error('unknown place ' + where + ' of ' + entry);
	const itemId = entry.includes(':') ? entry : 'minecraft:' + entry;
	const item = itemId.slice(itemId.indexOf(':') + 1);
	const file = path.join(goodsDir, item + '.json');
	if (fs.existsSync(file)) {
		// do not overwrite a goods of the same name that is no relic (one this script did not write)
		const def = JSON.parse(fs.readFileSync(file, 'utf8'));
		if (!def.auto_add || def.buy !== false) throw new Error('goods ' + item + ' exists and is no relic');
	}
	// Sell only, few in stock: a few sales in a row soon lower the price (tau 6: about -15% a sale)
	fs.writeFileSync(file, json({
		item: itemId,
		base_price: price,
		elasticity: 6,
		target_stock: 0,
		max_stock: 3,
		restock_per_day: 0.5,
		buy: false,
		sell: true,
		auto_add: WHERE[where],
		// D-5: the rarer goods have a higher grade (BundledDataTest: 500c and up is grade 3 or more)
		...(price >= 500 ? { grade: price >= 1000 ? 5 : 4 } : {}),
	}));
	ids.push('ak_trade_expansion:' + item);
	items.push(itemId);
}
fs.writeFileSync(groupFile, json({ goods: ids }));
fs.mkdirSync(path.dirname(tagFile), { recursive: true });
fs.writeFileSync(tagFile, json({ values: items }));
console.log(`relics: ${RELICS.length} goods, group and tag written`);
