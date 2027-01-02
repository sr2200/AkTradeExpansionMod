// Finds places in the facility templates where monsters could spawn: cells under a roof with a solid top below, two free
// cells and no block light. Run from Source/TradeExpansion: node tools/structures/darkspots.js [-v]
// genfacility.js uses darkSpots() to light the attics. Stairs and slabs count as blocking light, which is on the safe side.
const LIGHT = [[/(sea_lantern|glowstone|shroomlight|froglight|jack_o_lantern|:lantern|copper_lantern|lava|beacon)$/, 15], [/soul_(lantern|torch|wall_torch|campfire)$/, 10],
	[/campfire$/, 15], [/end_rod$|(^|:)(wall_)?torch$/, 14], [/crying_obsidian$/, 10], [/amethyst_cluster$/, 5]];
const PASSES = /(air|glass|_pane|pane|carpet|lantern|torch|candle|sign|banner|door|trapdoor|_fence|fence_gate|_bars|chain|ladder|_bed|potted_.*|flower_pot|_rod|bell|rail|button|pressure_plate|cauldron|anvil|lectern|grindstone|stonecutter|brewing_stand|chest|_wall|campfire|amethyst_cluster|skull|_head|decorated_pot|leaves|sapling|water|vine|wire|hook|scaffolding|snow|azalea|cake|bamboo|sugar_cane|froglight|sea_lantern|glowstone|shroomlight)$/;
const OPEN = /(air|carpet|torch|banner|sign|button|rail|candle|pressure_plate|vine|sapling|ladder)$/;
const NO_TOP = /(glass|_pane|carpet|lantern|torch|candle|sign|banner|door|trapdoor|_fence|fence_gate|_bars|chain|ladder|_bed|potted_.*|flower_pot|_rod|bell|rail|button|pressure_plate|cauldron|anvil|lectern|grindstone|stonecutter|brewing_stand|chest|_wall|campfire|amethyst_cluster|skull|_head|decorated_pot|leaves|sapling|water|lava|vine|air|dirt_path|farmland)$/;

/** Attics are at this height or above (the walls are 4 high). Lower dark cells (two porches and a corner in the Nether look) are open to the outside. */
const ATTIC = 5;

/** at(x, y, z) -> {id, props} or null (air). @return the dark cells [x, y, z] */
function darkSpots(W, H, D, at) {
	const id = (x, y, z) => at(x, y, z)?.id || 'minecraft:air';
	const light = new Map(), key = (x, y, z) => `${x},${y},${z}`, queue = [];
	const level = (b) => {
		if (!b) return 0;
		if (/campfire$|candle$/.test(b.id) && b.props?.lit !== 'true') return 0;
		if (/candle$/.test(b.id)) return 3 * Number(b.props.candles || 1);
		return LIGHT.find(([re]) => re.test(b.id))?.[1] || 0;
	};
	for (let x = 0; x < W; x++) for (let y = 0; y < H; y++) for (let z = 0; z < D; z++) {
		const l = level(at(x, y, z));
		if (l) { light.set(key(x, y, z), l); queue.push([x, y, z]); }
	}
	while (queue.length) {
		const [x, y, z] = queue.shift(), l = light.get(key(x, y, z)) - 1;
		if (l <= 0) continue;
		for (const [a, b, c] of [[1, 0, 0], [-1, 0, 0], [0, 1, 0], [0, -1, 0], [0, 0, 1], [0, 0, -1]]) {
			const p = [x + a, y + b, z + c];
			if (p[0] < -1 || p[0] > W || p[1] < 0 || p[1] > H || p[2] < -1 || p[2] > D || !PASSES.test(id(...p)) || (light.get(key(...p)) || 0) >= l) continue;
			light.set(key(...p), l);
			queue.push(p);
		}
	}
	const sturdy = (x, y, z) => {
		const b = at(x, y, z);
		if (!b) return false;
		if (/_slab$/.test(b.id)) return b.props?.type !== 'bottom';
		if (/_stairs$/.test(b.id)) return b.props?.half === 'top';
		return !NO_TOP.test(b.id);
	};
	const out = [];
	for (let x = 0; x < W; x++) for (let y = 1; y < H; y++) for (let z = 0; z < D; z++) {
		if (!OPEN.test(id(x, y, z)) || !OPEN.test(id(x, y + 1, z)) || !sturdy(x, y - 1, z) || light.get(key(x, y, z))) continue;
		let roof = false;
		for (let yy = y + 2; yy < H; yy++) roof ||= !!at(x, yy, z) && id(x, yy, z) !== 'minecraft:air';
		if (roof) out.push([x, y, z]);
	}
	return out;
}
module.exports = { darkSpots, ATTIC };

if (require.main === module) {
	const fs = require('fs'), path = require('path'), n = require('./nbt.js');
	const dir = 'src/main/resources/data/ak_trade_expansion/structure/facility';
	const verbose = process.argv.includes('-v');
	let bad = 0, all = 0;
	const kinds = new Map();
	for (const style of fs.readdirSync(dir)) for (const f of fs.readdirSync(path.join(dir, style))) {
		const t = n.plain(n.read(fs.readFileSync(path.join(dir, style, f))));
		const grid = new Map(t.blocks.map(b => [b.pos.join(), t.palette[b.state]]));
		const spots = darkSpots(...t.size, (x, y, z) => { const s = grid.get(`${x},${y},${z}`); return s ? { id: s.id || s.Name, props: s.properties || s.Properties } : null; }).filter(c => c[1] >= ATTIC);
		all++;
		if (!spots.length) continue;
		bad++;
		const k = f.replace('.nbt', '');
		if (!kinds.has(k)) kinds.set(k, []);
		kinds.get(k).push(`${style} ${spots.length}` + (verbose ? ` [${spots.map(s => s.join()).join(' ')}]` : ''));
	}
	for (const [k, v] of [...kinds].sort()) console.log(k + ': ' + v.join(', '));
	console.log(`${bad} of ${all} templates have dark attics`);
	process.exitCode = bad ? 1 : 0;
}
