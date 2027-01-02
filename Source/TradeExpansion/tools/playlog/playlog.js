// Reads the logs and the saved data of a game that was really played and writes what happened in it, feature by feature
// (docs/release/playlog.md). It only reads the game's files,
// and keeps copies of its logs in playlogs/ (the game deletes them, see keepLogs).
//   node tools/playlog/playlog.js [game folder] [--since 2026-12-20] [--world name]
// Without a folder: the Prism Launcher instance with this mod that was played last. Without --since: from the log file
// in which the world's first market was made (older logs may be of another world).
// The report goes to build/playlog/report.md and to the console.
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const MOD = 'ak_trade_expansion';
const KEPT = path.join(__dirname, '..', '..', 'playlogs');
const args = process.argv.slice(2);
const option = name => {
	const i = args.indexOf(name);
	return i < 0 ? null : args.splice(i, 2)[1];
};
const sinceOption = option('--since');
const worldOption = option('--world');

// ---- the files ----

const list = dir => fs.existsSync(dir) ? fs.readdirSync(dir) : [];
const time = file => fs.existsSync(file) ? fs.statSync(file).mtimeMs : 0;
const latest = files => files.sort((a, b) => time(b) - time(a))[0];

function gameFolder() {
	if (args[0]) return args[0];
	const base = path.join(process.env.APPDATA ?? '', 'PrismLauncher', 'instances');
	const found = list(base).flatMap(i => ['minecraft', '.minecraft'].map(d => path.join(base, i, d)))
		.filter(d => list(path.join(d, 'mods')).some(f => f.startsWith(MOD)));
	if (!found.length) throw new Error('No Prism Launcher instance with this mod: give the game folder');
	return found.sort((a, b) => time(path.join(b, 'logs')) - time(path.join(a, 'logs')))[0];
}

function worldFolder(game) {
	const saves = path.join(game, 'saves');
	const worlds = list(saves).filter(w => fs.existsSync(path.join(saves, w, 'data', MOD, 'markets.dat')));
	if (worldOption) return path.join(saves, worldOption);
	const best = latest(worlds.map(w => path.join(saves, w, 'data', MOD, 'markets.dat')));
	return best ? path.dirname(path.dirname(path.dirname(best))) : null;
}

/** NBT to plain objects; long arrays only as their length (nothing here needs them). */
function readNbt(file) {
	if (!file || !fs.existsSync(file)) return {};
	let b = fs.readFileSync(file);
	if (b[0] === 0x1f) b = zlib.gunzipSync(b);
	let p = 0;
	const int = () => (p += 4, b.readInt32BE(p - 4));
	const text = () => {
		const n = b.readUInt16BE(p);
		p += 2 + n;
		return b.toString('utf8', p - n, p);
	};
	const read = type => {
		switch (type) {
			case 1: return b.readInt8(p++);
			case 2: return p += 2, b.readInt16BE(p - 2);
			case 3: return int();
			case 4: return p += 8, Number(b.readBigInt64BE(p - 8));
			case 5: return p += 4, b.readFloatBE(p - 4);
			case 6: return p += 8, b.readDoubleBE(p - 8);
			case 7: { const n = int(); p += n; return n; }
			case 8: return text();
			case 9: { const t = b[p++], n = int(); return Array.from({length: n}, () => read(t)); }
			case 10: { const o = {}; for (let t; (t = b[p++]);) { const k = text(); o[k] = read(t); } return o; }
			case 11: { const n = int(); return Array.from({length: n}, int); }
			case 12: { const n = int(); p += 8 * n; return n; }
			default: throw new Error(`NBT tag ${type} in ${file}`);
		}
	};
	const type = b[p++];
	text();
	return read(type).data ?? {};
}

/**
 * The game keeps only 7 logs a day: starting it once more deletes the oldest of that day and renumbers the rest. So every
 * finished log is copied to playlogs/<game>/ (not in the repository), named by its day and the time it was finished
 * (the file time, which renumbering keeps).
 */
function keepLogs(game) {
	const from = path.join(game, 'logs');
	const to = path.join(KEPT, path.resolve(game).replace(/[^\p{L}\p{N}]+/gu, '_'));
	fs.mkdirSync(to, {recursive: true});
	let added = 0;
	for (const f of list(from)) {
		const m = f.match(/^(\d+-\d+-\d+)-\d+\.log\.gz$/);
		if (!m) continue;
		const source = path.join(from, f);
		const target = path.join(to, `${m[1]}_${Math.floor(time(source) / 1000)}.log.gz`);
		if (time(target) && fs.statSync(target).size === fs.statSync(source).size) continue;
		fs.copyFileSync(source, target + '.part');
		fs.renameSync(target + '.part', target); // never a half-written copy
		added++;
	}
	return {dir: to, added};
}

/** The kept logs, oldest first, then latest.log. */
function readLogs(game, dir) {
	const key = f => f.match(/^(\d+-\d+-\d+)_(\d+)\.log\.gz$/);
	const files = list(dir).filter(key).sort((a, b) => key(a)[2] - key(b)[2]);
	const seen = new Set(); // the same log twice when the game folder was copied and the file times changed
	const logs = [];
	for (const f of files) {
		const text = zlib.gunzipSync(fs.readFileSync(path.join(dir, f)), {finishFlush: zlib.constants.Z_SYNC_FLUSH}).toString('utf8');
		if (seen.has(text)) continue;
		seen.add(text);
		logs.push({name: `${key(f)[1]} ${text.match(/^\[(\d+:\d+)/)?.[1] ?? ''}`.trim(), date: key(f)[1], text});
	}
	const last = path.join(game, 'logs', 'latest.log');
	if (fs.existsSync(last) && fs.statSync(last).size) {
		const text = fs.readFileSync(last, 'utf8');
		if (!seen.has(text)) logs.push({name: 'latest', date: '9999', text});
	}
	const logged = logs.filter(l => l.text.includes(MOD));
	if (sinceOption) return logged.filter(l => l.date >= sinceOption);
	const first = logged.findLastIndex(l => /Created market #1 /.test(l.text));
	return logged.slice(Math.max(0, first));
}

// ---- counting ----

const num = s => Number(String(s).replace(/,/g, ''));
const short = id => String(id).replace(/^(minecraft|ak_trade_expansion):/, '');
const c = n => `${Math.round(n).toLocaleString('en-US')}c`;
const sum = a => a.reduce((x, y) => x + y, 0);
const avg = a => a.length ? sum(a) / a.length : 0;
const median = a => a.length ? [...a].sort((x, y) => x - y)[a.length >> 1] : 0;
const count = a => {
	const m = new Map();
	for (const x of a) m.set(x, (m.get(x) ?? 0) + 1);
	return [...m].sort((x, y) => y[1] - x[1]).map(([k, n]) => `${k} ${n}`).join('、') || 'なし';
};

const game = gameFolder();
const world = worldFolder(game);
const kept = keepLogs(game);
const logs = readLogs(game, kept.dir);
if (!logs.length) throw new Error(`No logs with ${MOD} in ${game}`);
const lines = logs.flatMap(l => l.text.split(/\r?\n/).map(t => t.match(/^\[[^\]]*\] \[(.*?)\/(\w+)\](?::| \([^)]*\)) (.*)$/)).filter(Boolean)
	.map(m => ({log: l.name, thread: m[1], level: m[2], text: m[3]})));
const server = lines.filter(l => l.thread === 'Server thread');

/** Every server line that matches, as the regex match; {@code day}: the market day it happened on (null before the first). */
let today = null;
for (const l of server) {
	const m = l.text.match(/^STOCKS day (\d+):/);
	if (m) today = Number(m[1]);
	l.day = today;
}
const all = re => server.flatMap((l, at) => {
	const m = l.text.match(re);
	return m ? [Object.assign(m, {day: l.day, at})] : [];
});
const days = [...new Set(server.map(l => l.day).filter(d => d != null))];

/** Base price of each item, from the goods of this repository. */
const GOODS = path.join(__dirname, '..', '..', 'src', 'main', 'resources', 'data', MOD, MOD, 'goods');
const JA = JSON.parse(fs.readFileSync(path.join(__dirname, '../../src/main/resources/assets', MOD, 'lang/ja_jp.json'), 'utf8'));
const price = {};
const itemOf = {}; // goods id -> item
for (const f of list(GOODS)) {
	const g = JSON.parse(fs.readFileSync(path.join(GOODS, f), 'utf8'));
	if (g.item && !(g.unit > 1)) price[g.item] ??= g.base_price;
	if (g.item) itemOf[`${MOD}:${f.replace('.json', '')}`] = g.item;
}
/** The items of the goods lists of a data folder of the mod (goods_group, rain_goods), by file name. */
const itemsIn = dir => new Map(list(path.join(GOODS, '..', dir)).map(f => [f.replace('.json', ''),
	new Set(JSON.parse(fs.readFileSync(path.join(GOODS, '..', dir, f), 'utf8')).goods.map(g => itemOf[g] ?? g))]));
/** Every sale of goods of a known base price, also by clerks and carriers; ratio: the money per item to the base price. */
const sales = () => all(/^(.*) SELL (\S+) x(\d+) @market#(\d+) total=([\d,]+)c/).filter(m => price[m[2]])
	.map(m => ({at: m.at, day: m.day, own: !/STAFF/.test(m[1]), item: m[2], units: Number(m[3]), market: m[4], money: num(m[5]), ratio: num(m[5]) / Number(m[3]) / price[m[2]]}));
/** Money per item to the base price over several sales. */
const worth = v => sum(v.map(s => s.money)) / sum(v.map(s => s.units * price[s.item]));
/** How much dearer the sales in {@code some} were than those in {@code others}, item and market by item and market (same item, same market only). */
function compare(some, others) {
	const pairs = [];
	for (const key of new Set(some.map(s => `${s.item} ${s.market}`))) {
		const a = some.filter(s => `${s.item} ${s.market}` === key), b = others.filter(s => `${s.item} ${s.market}` === key);
		if (b.length) pairs.push({key, times: worth(a) / worth(b), money: sum(a.map(s => s.money))});
	}
	return pairs;
}
const compared = pairs => pairs.length ? `同じ品を同じ市場で売った時と比べて ×${(sum(pairs.map(x => x.times * x.money)) / sum(pairs.map(x => x.money))).toFixed(2)}（${pairs.length}組。`
	+ `${pairs.sort((a, b) => b.money - a.money).slice(0, 6).map(x => `${short(x.key.split(' ')[0])} #${x.key.split(' ')[1]} ×${x.times.toFixed(2)}`).join('、')}）` : '比べられる売却はまだ無い';

const L = [];
const unused = [];
const h = t => L.push('', `## ${t}`, '');
const p = t => L.push(`- ${t}`);
/** A section only when the feature was used; otherwise its name goes to the list at the end. */
function section(title, matches, write) {
	if (!matches.length) {
		unused.push(title);
		return;
	}
	h(title);
	write(matches);
}
/** Average and median of a day, over the days since the first of {@code matches} (days without any count as 0). */
function perDay(matches, money) {
	const from = Math.min(...matches.map(m => m.day ?? Infinity));
	const span = days.filter(d => d >= from);
	if (!span.length) return '日ごとの数は不明';
	const totals = new Map(span.map(d => [d, 0]));
	for (const m of matches) if (totals.has(m.day)) totals.set(m.day, totals.get(m.day) + money(m));
	const v = [...totals.values()];
	return `1日平均 ${c(avg(v))}・中央値 ${c(median(v))}・最大 ${c(Math.max(...v))}（${v.length}日）`;
}

const data = name => world ? readNbt(path.join(world, 'data', MOD, `${name}.dat`)) : {};
const markets = data('markets');
const now = Math.max(0, ...(markets.markets ?? []).map(m => m.last_update ?? 0));

// ---- the report ----

const versions = logs.flatMap(l => l.text.match(/^\s*- ak_trade_expansion (\S+)/m)?.[1] ?? []);
L.push('# 遊んだ記録', '', '`tools/playlog/playlog.js` が作る生成物。見方は `docs/release/playlog.md`。', '');
p(`ゲーム：${game}`);
p(`ワールド：${world ? path.basename(world) : 'なし'}`);
p(`ログ：${logs[0].name} 〜 ${logs.at(-1).name}（${logs.length}本）、市場の日 ${days[0] ?? '?'} 〜 ${days.at(-1) ?? '?'}（記録のある日 ${days.length}）`);
p(`写したログ：今回 ${kept.added}本、全部で ${list(kept.dir).length}本（${path.basename(KEPT)}/）`);
p(`Mod の版：${versions[0] ?? '?'} 〜 ${versions.at(-1) ?? '?'}（途中で数値が変わった機能は、新しい版の分だけを見る。--since で絞れる）`);

h('問題（エラー・重さ）');
const bad = lines.filter(l => /^(WARN|ERROR|FATAL)$/.test(l.level) && /tradeexpansion|\(ak_trade_expansion\)|Structure search|Request kind|Facility look/.test(l.text));
p(`この Mod の警告・エラー：${bad.length}件${bad.length ? `（${count(bad.map(l => l.text.slice(0, 90)))}）` : ''}`);
const lag = all(/Can't keep up! .*?Running (\d+)ms/);
p(`サーバーの遅れの警告：${lag.length}回${lag.length ? `（最大 ${Math.max(...lag.map(m => Number(m[1])))}ms）` : ''}`);
const searches = all(/explorer site (\S+) .*\((\d+) ms\)/i);
if (searches.length) p(`探検家の遺跡探し：${searches.length}回、最大 ${Math.max(...searches.map(m => Number(m[2])))}ms`);
const air = all(/minecraft:air x\d/); // not the statistics the game prints when it cannot read them
if (air.length) p(`品名が air の行：${air.length}件`);

if (markets.markets) {
	h('市場（保存データ）');
	for (const m of markets.markets) {
		const buildings = (m.facilities ?? []).map(f => `${short(f.id)} Lv${f.level ?? 1}${f.state === 'complete' ? '' : '（工事中）'}`).join('、') || 'なし';
		p(`#${m.id} ${short(m.profile)} Lv${m.level ?? 1}、発展度 ${Math.round(m.development ?? 0)}、人 ${m.village_people ?? 0}、住人 ${(m.residents ?? []).length}、`
			+ `品不足 ${m.shortages_fulfilled ?? 0}回解消、品 ${(m.goods ?? []).length}、建物：${buildings}`);
		const work = Object.entries(m.village_work ?? {}).map(([k, v]) => `${k} ${v}`).join('、');
		const reputation = (Array.isArray(m.reputation) ? m.reputation : []).map(r => `${r.name || r.player} ${Math.round(r.points ?? 0)}`).join('、');
		if (work || reputation) p(`　村人の仕事（レベルの合計）：${work || 'なし'}。評判：${reputation || 'なし'}`);
	}
}

section('自分で売り買い', all(/ (SELL|BUY) (\S+) x(\d+) @market#(\d+) total=([\d,]+)c/).filter(m => !/STAFF/.test(m[0]) && !/STAFF/.test(m.input)), ms => {
	for (const side of ['SELL', 'BUY']) {
		const v = ms.filter(m => m[1] === side);
		p(`${side === 'SELL' ? '売った' : '買った'}：${v.length}回、${c(sum(v.map(m => num(m[5]))))}。品ごとの回数：${count(v.map(m => short(m[2])))}`);
	}
});

section('品ごとの稼ぎ（自分の売却。値段の付けすぎを探す）', all(/ SELL (\S+) x(\d+) @market#\d+ total=([\d,]+)c/).filter(m => !/STAFF/.test(m.input)), ms => {
	const total = sum(ms.map(m => num(m[3])));
	const goods = [...new Set(ms.map(m => m[1]))].map(g => {
		const v = ms.filter(m => m[1] === g), units = sum(v.map(m => Number(m[2]))), money = sum(v.map(m => num(m[3])));
		const byDay = new Map();
		for (const m of v) if (m.day != null) byDay.set(m.day, (byDay.get(m.day) ?? 0) + num(m[3]));
		return {g, units, money, days: byDay.size, best: Math.max(0, ...byDay.values())};
	}).sort((a, b) => b.money - a.money);
	for (const x of goods.slice(0, 15)) {
		p(`${short(x.g)}：${c(x.money)}（全体の ${(x.money / total * 100).toFixed(1)}%）、${x.units}個、1個 ${(x.money / x.units).toFixed(1)}c${price[x.g] ? `・基準 ${price[x.g]}c` : ''}、`
			+ `売った日 ${x.days}日、多い日 ${c(x.best)}`);
	}
});

const posted = kind => all(new RegExp(`posts an? (${kind}) request: (?:.*reward ([\\d,]+)c)?`));
section('依頼（ふつう・輸送）', all(/ DELIVER (CARGO )?(\S+) x(\d+) .*(?:reward|paid)=([\d,]+)c/), ms => {
	const cargo = ms.filter(m => m[1]), plain = ms.filter(m => !m[1]);
	if (plain.length) p(`納品：${plain.length}件、報酬の平均 ${c(avg(plain.map(m => num(m[4]))))}（${plain.map(m => `${short(m[2])} ${m[4]}c`).join('、')}）`);
	if (cargo.length) p(`輸送：${cargo.length}件（受けた ${all(/ TAKE CARGO /).length}件）、受け取りの平均 ${c(avg(cargo.map(m => num(m[4]))))}（預り金を含む）`);
	p(`荷箱を狙う略奪者：${all(/ CARGO AMBUSH [1-9]\d* raiders/).length}回（ほかに、略奪者が出られずに終わった ${all(/ CARGO AMBUSH 0 raiders/).length}回・出る場所を待った ${all(/ CARGO AMBUSH waits/).length}回）`);
});
section('収集家の依頼', all(/posts a request of ak_trade_expansion:collector: (\S+) x(\d+) \(reward (\d+)c\)| DELIVER ak_trade_expansion:collector x(\d+) .*reward=([\d,]+)c(?:.* item=(\S+))?/), ms => {
	const out = ms.filter(m => m[1]), done = ms.filter(m => m[4]);
	if (out.length) p(`出た：${out.length}件、報酬の平均 ${c(avg(out.map(m => num(m[3]))))}（${count(out.map(m => short(m[1])))}）`);
	p(`届けた：${done.map(m => `${m[6] ? short(m[6]) : '品は不明'} ${m[4]}個 ${m[5]}c`).join('、') || 'なし'}`);
});
section('イベントの依頼', all(/posts a request for event (\S+): (\S+) x(\d+) \(reward (\d+)c\)| DELIVER (\S+) x(\d+) .*reward=([\d,]+)c.* event=(\S+)/), ms => {
	const out = ms.filter(m => m[1]), done = ms.filter(m => m[5]);
	if (out.length) p(`出た：${out.length}件、報酬の平均 ${c(avg(out.map(m => num(m[4]))))}（${count(out.map(m => short(m[2])))}）`);
	p(`届けた：${done.map(m => `${short(m[5])} ${m[6]}個 ${m[7]}c`).join('、') || 'なし'}`);
});
section('略奪者との戦い（荷箱・護衛）', all(/ (CARGO|ESCORT) AMBUSH ([1-9]\d*) raiders/), ms => {
	const dead = all(/^AMBUSH raider (\S+) died \((.*)\)/);
	p(`襲われた：荷箱 ${ms.filter(m => m[1] === 'CARGO').length}回・護衛 ${ms.filter(m => m[1] === 'ESCORT').length}回、略奪者は合わせて ${sum(ms.map(m => Number(m[2])))}体`);
	p(`倒した略奪者：${dead.length}体（うちプレイヤーが ${dead.filter(m => m[2].startsWith('by ')).length}体）`);
	p(`プレイヤーが倒された：${all(/ AMBUSH LOST: /).length}回、行商人が襲撃で倒された：${all(/^The escort of market .* failed: .*, ambush\)/).length}回`);
});
section('冒険の依頼（探検・懸賞・遺跡の品）', posted('explore|bounty|relic'), ms => {
	p(`出た数：${count(ms.map(m => m[1]))}。報酬の平均：${['explore', 'bounty', 'relic'].map(k => `${k} ${c(avg(ms.filter(m => m[1] === k && m[2]).map(m => num(m[2]))))}`).join('、')}`);
	const places = {};
	for (const m of all(/posts an? (?:explore|bounty|relic) request: (\S+ at -?\d+, -?\d+, -?\d+) /)) places[m[1]] = (places[m[1]] || 0) + 1;
	const again = Object.entries(places).filter(e => e[1] > 1).sort((a, b) => b[1] - a[1]);
	p(`行き先：${Object.keys(places).length}か所。2回以上出た所：${again.map(e => `${short(e[0])} ${e[1]}回`).join('、') || 'なし'}`);
	const done = all(/ REPORT (\w+) (\S+) @market#\d+ reward=([\d,]+)c/).filter(m => m[1] !== 'escort' && m[1] !== 'expedition');
	p(`果たした：${done.map(m => `${m[1]} ${short(m[2])} ${m[3]}c`).join('、') || 'なし'}`);
	const none = all(/has no place for a (\w+) request \((\d+) kinds searched\)/);
	if (none.length) p(`行き先が見つからず出なかった：${count(none.map(m => m[1]))}`);
	p(`村の発見：${all(/found the village of market #/).length}回、襲撃のお礼：${all(/defended market #/).length}回`);
});
section('行商人の護衛', all(/ REPORT escort .*reward=([\d,]+)c/), ms => p(`果たした ${ms.length}回（${ms.map(m => `${m[1]}c`).join('、')}）、出た依頼 ${all(/posts an escort request/).length}、`
	+ `襲われた ${all(/ ESCORT AMBUSH /).length}回、行商人が倒れた ${all(/The escort of market .* failed/).length}回`));
section('救援', all(/calls for relief|RELIEF /), ms => p(`呼びかけ・納品：${ms.length}行`));
section('地図屋で買う', all(/ BUY MAP (\S+) .*price=([\d,]+)c/), ms => p(`${ms.length}枚（${ms.map(m => `${short(m[1])} ${m[2]}c`).join('、')}）`));
section('測量した地図の買い取り', all(/ SELL MAPS (\d+) chunks=([\d,]+) .*price=([\d,]+)c/), ms => p(ms.map(m => `${m[1]}枚・${m[2]}チャンクで ${m[3]}c`).join('、')));
section('骨董品の鑑定', all(/ SELL ANTIQUES (\d+) .*price=([\d,]+)c/), ms => p(ms.map(m => `${m[1]}個 ${m[2]}c`).join('、')));
section('博物館への寄贈', all(/ donated (\S+) to the museum/), ms => p(`${ms.length}品`));
section('前線の市場', all(/is a frontier market/), ms => p(`${ms.length}か所`));
section('遺跡の戦利品（古い金貨・遺物）', all(/^Ruin loot (\S+): \[(.*)\]/), ms => {
	for (const table of [...new Set(ms.map(m => m[1]))]) {
		const v = ms.filter(m => m[1] === table), hit = v.filter(m => m[2]);
		p(`${table}：${v.length}回中 ${hit.length}回で出た（${count(hit.flatMap(m => m[2].split(', ').map(i => short(i.replace(/ x\d+$/, '')))))}）`);
	}
	const far = ms.map(m => m.input.match(/ (\d+) blocks from the start of (\S+)$/)).filter(Boolean);
	for (const s of [...new Set(far.map(m => m[2]))]) {
		const v = far.filter(m => m[2] === s).map(m => Number(m[1]));
		p(`${short(s)}：依頼の目的地からの距離は最大 ${Math.max(...v)} ブロック、160 より遠い ${v.filter(d => d > 160).length}/${v.length}回`);
	}
});

section('遠征（資源ワールド）', all(/ PERMIT |generation \d+ \(reward|Camp market #\d+ put up/), ms => {
	p(`許可証：${all(/ PERMIT /).length}回、発見：${count(all(/ found (\S+) in \S+ generation/).map(m => short(m[1])))}、野営地：${all(/^Camp market #/).length}か所`);
	p(`遠征の依頼：出た ${posted('expedition').length}、果たした ${all(/ REPORT expedition /).length}`);
});
section('落とし物の回収・保険', all(/ RECOVER (\d+) items .*fee=([\d,]+)c|The insurance of/), ms => p(ms.map(m => m[2] ? `${m[1]}個を ${m[2]}c で受け取り` : '保険が効いた').join('、')));
section('世代のテーマと相場', all(/The theme (\S+) of/), ms => p(count(ms.map(m => m[1]))));

section('競り', all(/Auction of (\S+) @market#\d+ ended: (.+) for ([\d,]+)c/), ms => {
	const start = all(/puts (\S+) up for auction .*opening bid ([\d,]+)c/);
	p(`出た ${start.length}・終わった ${ms.length}。落札：${ms.map(m => `${short(m[1])} ${short(m[2])} ${m[3]}c`).join('、')}`);
	p(`プレイヤーの入札：${all(/ BID (\S+) .*amount=([\d,]+)c/).map(m => `${short(m[1])} ${m[2]}c`).join('、') || 'なし'}`);
	p(`上回られた：${all(/ OUTBID (\S+) @market#\d+ ([\d,]+)c by ([\d,]+)c \((.+)\)/).map(m => `${short(m[1])} ${m[2]}c → ${m[3]}c（${m[4] === 'last morning' ? '締め切りの朝' : 'あと' + parseInt(m[4]) + '日'}）`).join('、') || 'なし'}`);
	p(`落とした品の受け取り：${all(/ AUCTION FETCHED (\S+) @market#(\d+)/).map(m => `${short(m[1])}（#${m[2]}）`).join('、') || 'なし'}`);
	p(`上回られた知らせを画面に出した：${all(/ AUCTION NOTICE shown @market#\d+/).length}回`);
});

section('商会の株', all(/^STOCKS day \d+: (.*)/), ms => {
	const jumps = [], last = {}, parts = {};
	// what moved each price that day, in % (the log says it from v2.10 on)
	const names = ['商会の動き', 'イベント', '取引高', 'ゆらぎ'];
	for (const m of all(/^STOCKS parts day (\d+) [^:]*:(.*)/)) {
		for (const [, g, v] of m[2].matchAll(/([\w:]+)=([-\d./]+)/g)) (parts[g] ??= {})[m[1]] = v.split('/').map(Number);
	}
	const why = (g, day) => parts[g]?.[day] ? `（${names.map((n, i) => [n, parts[g][day][i]]).filter(x => Math.abs(x[1]) >= 1).map(x => `${x[0]} ${x[1] > 0 ? '+' : ''}${x[1]}%`).join('・')}）` : '';
	for (const m of ms) {
		const day = m[0].match(/day (\d+)/)[1];
		for (const [, g, v] of m[1].matchAll(/([\w:]+)=([\d,]+)/g)) {
			if (last[g] && Math.abs(num(v) / last[g] - 1) >= 0.15) jumps.push(`日${day} ${short(g)} ${last[g]} → ${v}c${why(g, day)}`);
			last[g] = num(v);
		}
	}
	p(`1日に15%以上動いた日：${jumps.join('、') || 'なし'}`);
	const prices = {};
	for (const m of ms) for (const [, g, v] of m[1].matchAll(/([\w:]+)=([\d,]+)/g)) (prices[g] ??= []).push(num(v));
	for (const [g, v] of Object.entries(prices)) p(`${short(g)}：${v[0]} → ${v.at(-1)}c（${Math.min(...v)}〜${Math.max(...v)}、平均 ${avg(v).toFixed(0)}）`);
	// Too flat or too wild: a week's move against the fee of buying and selling (2% each by default)
	const week = Object.values(prices).flatMap(v => v.slice(7).map((x, i) => Math.abs(x / v[i] - 1) * 100)).sort((a, b) => a - b);
	const day = Object.values(prices).flatMap(v => v.slice(1).map((x, i) => Math.abs(x / v[i] - 1) * 100)).sort((a, b) => a - b);
	const at = (v, q) => v[Math.floor(q * v.length)].toFixed(1);
	if (week.length) p(`動きの幅：1日で 真ん中 ${at(day, 0.5)}%・大きい方の1割 ${at(day, 0.9)}% 以上。7回分で 真ん中 ${at(week, 0.5)}%・大きい方の1割 ${at(week, 0.9)}% 以上、往復の手数料 4% を超えたのは ${(100 * week.filter(x => x > 4).length / week.length).toFixed(0)}%`);
	const rows = Object.values(parts).flatMap(d => Object.values(d));
	if (rows.length) p(`動いた理由（1日の大きさの平均、商会ごと ${rows.length}件）：${names.map((n, i) => `${n} ${avg(rows.map(r => Math.abs(r[i]))).toFixed(1)}%`).join('・')}`);
	const buys = all(/ STOCK_BUY \S+ ([\d,]+)c/), sells = all(/ STOCK_SELL \S+ ([\d,]+)c/);
	const stocks = data('stocks'), price = Object.fromEntries((stocks.guilds ?? []).map(g => [g.id, g.history?.at(-1) ?? 100]));
	const held = (stocks.holders ?? []).flatMap(o => o.holdings ?? []);
	p(`買った ${buys.length}回 ${c(sum(buys.map(m => num(m[1]))))}、売った ${sells.length}回 ${c(sum(sells.map(m => num(m[1]))))}`);
	const values = all(/^STOCKS value day \d+: (.*)/);
	if (values.length) p(`いまの実力：${values.at(-1)[1]}`);
	const paid = all(/ STOCK_DIVIDEND ([\d,]+)c day (\d+)/);
	if (paid.length) p(`配当：${paid.length}回、${paid.map(m => `日${m[2]} ${m[1]}c`).join('、')}`);
	p(`今の持ち株：買値 ${c(sum(held.map(s => s.cost)))}、値打ち ${c(sum(held.map(s => s.shares * price[s.guild])))}`);
});
section('自分の商会', all(/^COMPANY DAY (-?\d+) (\S+) upkeep=([\d,]+)c funds=([\d,]+)c shares(.*)/), ms => {
	const shares = {};
	for (const m of ms) for (const [, market, v] of m[5].matchAll(/#(\d+)=([\d.]+)%/g)) (shares[`${m[2]} 市場${market}`] ??= []).push(+v);
	for (const [who, v] of Object.entries(shares)) p(`${who} の勢力：${v[0]}% → ${v.at(-1)}%（${v.length}日、最大 ${Math.max(...v)}%、平均 ${avg(v).toFixed(1)}%）`);
	p(`維持費 ${c(sum(ms.map(m => num(m[3]))))}（${ms.length}日）、最後の資金 ${ms.at(-1)[4]}c、休業のあった日 ${ms.filter(m => m[5].includes('(closed)')).length}`);
	for (const m of all(/ COMPANY (\w+) @market#(\d+) amount=([\d,]+c) funds=([\d,]+c) branches=(\d+)/)) p(`日${m.day ?? '?'} ${m[1]} 市場${m[2]} ${m[3]}（資金 ${m[4]}、支店 ${m[5]}）`);
	for (const m of all(/^COMPANY SHARE (\S+) @market#(\d+) tier (\d) \(([\d.]+)%\)/)) p(`日${m.day ?? '?'} ${m[1]} 市場${m[2]} が「${['新参', '顔なじみ', '有力', '筆頭'][m[3]]}」に（${m[4]}%）`);
});
section('商会との勝負', all(/^COMPANY MATCH (\w+) (\S+) (\S+) @market#(\d+) goal=([\d,]+)c fee=([\d,]+)c score=(-?[\d,]+)c/), ms => {
	const count = what => ms.filter(m => m[1] === what).length;
	p(`申し込み ${count('OFFER')}、受けた ${count('ACCEPT')}、断った ${count('DECLINE')}、期限切れ ${count('EXPIRED')}、勝ち ${count('WON')}、負け ${count('LOST')}、取りやめ ${count('CANCELLED')}`);
	for (const m of ms) if (['WON', 'LOST'].includes(m[1])) p(`日${m.day ?? '?'} ${m[2]} ${short(m[3])} 市場${m[4]}：${m[1] === 'WON' ? '勝ち' : '負け'}（売上 ${m[7]}／${m[5]}c、参加費 ${m[6]}c）`);
	const offers = ms.filter(m => m[1] === 'OFFER');
	if (offers.length) p(`目標額の平均 ${c(avg(offers.map(m => num(m[5]))))}`);
});
section('商会の格と注文', all(/^COMPANY (RANK|POLICY|TREND|ORDER|HALL) (\S+) (.*)/), ms => {
	const kind = what => ms.filter(m => m[1] === what);
	for (const m of kind('RANK')) p(`日${m.day ?? '?'} ${m[2]} の格が「${['', '新興', '中堅', '大手', '地域一番'][+m[3][0]]}」に`);
	for (const m of ms) if (['POLICY', 'TREND'].includes(m[1])) {
		const [, market, group] = m[3].match(/@market#(\d+) (\S+)/);
		p(`日${m.day ?? '?'} ${m[2]} 市場${market} の${m[1] === 'POLICY' ? '方針' : '次の流行'}：${short(group)}`);
	}
	for (const m of kind('HALL')) p(`日${m.day ?? '?'} ${m[2]} 市場${m[3].match(/#(\d+)/)[1]} に商会の本店が完成（Lv${m[3].match(/lv=(\d)/)[1]}）`);
	const orders = kind('ORDER').map(m => m[3].match(/@market#(\d+) (\S+) x(\d+) reward=([\d,]+)c/)).filter(Boolean);
	const done = all(/ DELIVER \S+ x\d+ @market#\d+ reward=([\d,]+)c.* order$/);
	if (orders.length) p(`注文 ${orders.length}件（報酬の平均 ${c(Math.round(avg(orders.map(m => num(m[4])))))}）、届けた ${done.length}件 ${c(sum(done.map(m => num(m[1]))))}。${count(orders.map(m => short(m[2])))}`);
});
section('宝くじ', all(/ (LOTTERY_TICKET|SCRATCH_CARD)x(\d+) ([\d,]+)c/), ms => {
	p(`買った：${ms.map(m => `${m[1] === 'SCRATCH_CARD' ? 'スクラッチ' : '券'} ${m[2]}枚 ${m[3]}c`).join('、')}`);
	p(`抽選：${all(/^LOTTERY round (\d+) number (\S+) jackpot ([\d,]+c x\d+)/).map(m => `第${m[1]}回 ${m[2]}（1等 ${m[3]}）`).join('、') || 'まだ'}`);
});
section('村人との取引（コイン・エメラルド）', all(/ VILLAGER (\S+) x(\d+) (emeralds|total)=([\d,]+)c?( card=)?/), ms => {
	const coins = ms.filter(m => m[3] === 'total'), emeralds = ms.filter(m => m[3] === 'emeralds');
	p(`コイン：${coins.length}回 ${c(sum(coins.map(m => num(m[4]))))}（うちカード ${coins.filter(m => m[5]).length}回）。${count(coins.map(m => short(m[1])))}`);
	p(`エメラルド：${emeralds.length}回 ${sum(emeralds.map(m => num(m[4])))}個。${count(emeralds.map(m => short(m[1])))}`);
});

section('雇い人', markets.employees ?? [], es => {
	const value = e => sum([...(e.cargo ?? []), ...(e.return_cargo ?? [])].map(x => x.cost ?? 0));
	for (const e of es) {
		const s = e.stats ?? {}, held = value(e), d = Math.max(1, (now - (s.hired ?? now)) / 24000);
		const gain = (s.earned ?? 0) - (s.spent ?? 0) - (s.wages ?? 0) + held;
		const role = e.settings?.role;
		const steps = {carrier: [10, 30, 60, 100, 150], clerk: [5000, 15000, 40000, 80000, 150000]}[role]; // AF-9 (StaffMath)
		const name = s.name >= 0 ? JA[`resident.${MOD}.name.${s.name}`] : null;
		p(`#${e.id} ${role} ${short(e.settings?.goods)}${name ? `「${name}」` : ''}${steps ? `・腕 ${steps.filter(x => (role === 'clerk' ? s.earned ?? 0 : s.trips ?? 0) >= x).length}` : ''}：雇って ${d.toFixed(0)}日、往復 ${s.trips ?? 0}回、売上 ${c(s.earned ?? 0)}・仕入れ ${c(s.spent ?? 0)}・給金 ${c(s.wages ?? 0)}`
			+ (role === 'explorer' ? `、持ち帰り ${s.sold ?? 0}品・失敗 ${s.lost ?? 0}` : `、差し引き ${c(gain)}（1日 ${c(gain / d)}${role === 'clerk' ? '。仕入れ値は入っていない' : ''}）`));
		const last = (e.log ?? []).map(x => x.key);
		if (last.length) p(`　最近の出来事：${count(last)}`);
	}
	const ups = all(/ \((carrier|clerk) #(\d+)\) SKILL (\d+)/);
	if (ups.length) p(`腕が上がった：${ups.map(m => `#${m[2]} → ${m[3]}`).join('、')}`);
});
section('運び屋の往復・探検家の帰り（ログ）', all(/ TRIP \d+ market#| BACK from /), () => {
	const keeps = all(/ \(carrier #(\d+)\) KEEPS (\d+) items of return cargo/);
	if (keeps.length) p(`売れずに預かった帰り荷：${keeps.length}回、${sum(keeps.map(m => num(m[2])))}個`);
	const trips = all(/ \(carrier #(\d+)\) TRIP \d+ market#(-?\d+) -> market#(-?\d+) profit=(-?\d+) commission=(\d+)(?: day=([\d.]+))?/);
	if (trips.length) p(`運び屋の往復：${trips.length}回、儲けの平均 ${c(avg(trips.map(m => Number(m[4]))))}、儲けなし ${trips.filter(m => Number(m[4]) <= 0).length}回`);
	// what each round trip sold: the sales of the carrier since its trip before
	const sales = all(/ \(carrier #(\d+)\) STAFF SELL (\S+) x(\d+) @market#\d+ total=[\d,]+c( \(shortage\))?/);
	const timed = trips.filter(m => m[6]);
	for (const id of [...new Set(timed.map(m => m[1]))]) {
		const mine = trips.filter(m => m[1] === id);
		const rows = mine.map((m, i) => {
			const from = i ? mine[i - 1].at : -1;
			const sold = sales.filter(s => s[1] === id && s.at > from && s.at < m.at);
			return {timed: m[6], first: !i, profit: Number(m[4]), units: sum(sold.map(s => Number(s[3]))), short: sold.some(s => s[4]),
				days: i && mine[i - 1][6] && m[6] ? Number(m[6]) - Number(mine[i - 1][6]) : null};
		}).filter(r => r.timed && !r.first); // the trip the log began in is not whole
		for (const [name, v] of [['品不足なし', rows.filter(r => !r.short)], ['品不足に当たった', rows.filter(r => r.short)]]) {
			if (!v.length) continue;
			p(`運び屋 #${id} ${name}：${v.length}往復、1往復の儲け 平均 ${c(avg(v.map(r => r.profit)))}・中央値 ${c(median(v.map(r => r.profit)))}、運んだ数 平均 ${avg(v.map(r => r.units)).toFixed(1)}個、`
				+ `日数 平均 ${avg(v.filter(r => r.days != null).map(r => r.days)).toFixed(2)}日`);
		}
	}
	const back = all(/ \(explorer #\d+\) BACK from (\S+): (.*)/);
	const leaves = all(/ \(explorer #\d+\) LEAVES for (\S+) fee=(\d+) food=(\d+)/);
	if (back.length) {
		const items = back.flatMap(m => [...m[2].matchAll(/([a-z0-9_.-]+:[a-z0-9_/.-]+) x(\d+)/g)]);
		const known = items.filter(i => price[i[1]]);
		p(`探検家の持ち帰り：値打ち（基準の値段）${c(sum(known.map(i => price[i[1]] * Number(i[2]))))}（1回 ${c(sum(known.map(i => price[i[1]] * Number(i[2]))) / back.length)}）、`
			+ `値段の無い品 ${items.length - known.length}種。出発 ${leaves.length}回の給金 ${c(sum(leaves.map(m => Number(m[2]))))}・食料 ${c(sum(leaves.map(m => Number(m[3]))))}`);
	}
	if (back.length) p(`探検家の帰り：${back.map(m => `${short(m[1])} ${m[2]}`).join('、')}`);
});
section('番頭の売り買い（ログ）', all(/ \(clerk #(\d+)\) STAFF (BUY|SELL) (\S+) x(\d+) @market#\d+ total=([\d,]+)c/), ms => {
	const sells = ms.filter(m => m[2] === 'SELL'), buys = ms.filter(m => m[2] === 'BUY');
	for (const id of [...new Set(sells.map(m => m[1]))]) p(`#${id} 売上：${perDay(sells.filter(m => m[1] === id), m => num(m[5]))}`);
	if (buys.length) p(`掘り出し物の注文で買った：${buys.length}回 ${c(sum(buys.map(m => num(m[5]))))}（${count(buys.map(m => short(m[3])))}）`);
});
section('自分の店', all(/ SOLD (\S+) x(\d+) @market#\d+ total=[\d,]+c \(net ([\d,]+)c\)/), ms => {
	p(`売上：${c(sum(ms.map(m => num(m[3]))))}、${perDay(ms, m => num(m[3]))}`);
	const goods = [...new Set(ms.map(m => m[1]))].map(g => {
		const v = ms.filter(m => m[1] === g);
		return [g, sum(v.map(m => Number(m[2]))), sum(v.map(m => num(m[3])))];
	}).sort((a, b) => b[2] - a[2]);
	p(goods.map(([g, n, t]) => `${short(g)} ${n}個 ${c(t)}`).join('、'));
});

section('品不足', all(/^Shortage of (\S+) at market #(\d+) began|fulfilled the shortage of (\S+) at market #(\d+)/), ms => {
	const done = ms.filter(m => m[3]), began = ms.filter(m => m[1]), missed = all(/^Shortage of \S+ at market #\d+ ended unfilled \(sold (\d+) of/);
	p(`満たした ${done.length}回（${count(done.map(m => short(m[3])))}）、村人が来た ${all(/^A villager came to market/).length}回`);
	if (began.length) p(`始まった ${began.length}回、満たされずに終わった ${missed.length}回（うち少しは売れた ${missed.filter(m => Number(m[1]) > 0).length}回）`);
});
section('うわさ', all(/^(.+) RUMOR (\S+) @market#(\d+) told at market#\d+ \((\d+) blocks, (-?[\d.]+) days left\)/), ms => {
	// one line a day while it is told: the same shortage only once
	const told = [];
	for (const m of ms) {
		const same = told.find(t => t[1] === m[1] && t[2] === m[2] && t[3] === m[3] && m.day - t.day < 3);
		if (!same) told.push(m);
	}
	const visits = all(/^(.+) (?:SELL|BUY) (\S+) x\d+ @market#(\d+) /);
	const ends = all(/^Shortage of (\S+) at market #(\d+) ended unfilled|fulfilled the shortage of (\S+) at market #(\d+)/);
	let intime = 0, late = 0;
	for (const m of told) {
		const visit = visits.find(v => v.at > m.at && v[1] === m[1] && v[3] === m[3]);
		if (!visit) continue;
		if (ends.some(e => e.at > m.at && e.at < visit.at && (e[1] ?? e[3]) === m[2] && (e[2] ?? e[4]) === m[3])) late++;
		else intime++;
	}
	p(`聞いた ${told.length}件（遠さの平均 ${Math.round(avg(told.map(m => Number(m[4]))))} ブロック、残り 平均 ${avg(told.map(m => Number(m[5]))).toFixed(1)}日）。その後その市場で売り買い：間に合った ${intime}・終わった後 ${late}・行っていない ${told.length - intime - late}`);
});
section('村人の仕事と買い物', all(/^Village of market #(\d+): people (\d+), trait (\S+), shopping \[(.*)\], made \[(.*)\]$/), ms => {
	for (const m of new Map(ms.map(m => [m[1], m])).values()) p(`#${m[1]} 村人 ${m[2]}人、特徴 ${m[3]}、買い物で値上がり：${m[4] || 'なし'}、入荷が増える：${m[5] || 'なし'}`);
});
section('村人の荷車', all(/^Carts of market #(\d+) -> #(\d+): sent (\d+) brought (\d+) \(room (\d+)/), ms => {
	const moved = ms.map(m => Number(m[3]) + Number(m[4]));
	p(`${ms.length}回、1回に平均 ${avg(moved).toFixed(1)}個、上限まで積んだ ${ms.filter((m, i) => moved[i] >= Number(m[5])).length}回`);
});
section('村の流行', all(/^Trend at market #(\d+): (\S+) x([\d.]+)/), ms => {
	p(`${ms.length}件：人気 ${count(ms.filter(m => m[3] > 1).map(m => short(m[2])))}／不人気 ${count(ms.filter(m => m[3] < 1).map(m => short(m[2])))}`);
	// The trends of a market are written together; they hold until its next lines.
	const groups = itemsIn('goods_group');
	const rounds = new Map();
	for (const m of ms) {
		const of = rounds.get(m[1]) ?? rounds.set(m[1], []).get(m[1]);
		if (!of.length || m.at - of.at(-1).last > 5) of.push({from: m.at, last: m.at, trends: []});
		of.at(-1).last = m.at;
		of.at(-1).trends.push(m);
	}
	const known = sales().map(s => {
		const round = (rounds.get(s.market) ?? []).findLast(x => x.from < s.at);
		const hit = round?.trends.filter(m => groups.get(short(m[2]))?.has(s.item)) ?? [];
		return round && {...s, trend: hit.reduce((a, m) => a * Number(m[3]), 1)};
	}).filter(Boolean);
	const plain = known.filter(s => s.trend === 1);
	for (const [name, v] of [['人気の品', known.filter(s => s.trend > 1)], ['不人気の品', known.filter(s => s.trend < 1)]]) {
		if (v.length) p(`${name}を売った ${v.length}回 ${c(sum(v.map(s => s.money)))}（ログの売却の ${(v.length / known.length * 100).toFixed(0)}%。流行の倍率の平均 ×${avg(v.map(s => s.trend)).toFixed(2)}）。${compared(compare(v, plain))}`);
	}
	if (plain.length) p(`流行の無い品：${plain.length}回、基準の値段の ${(worth(plain) * 100).toFixed(0)}%で売れた`);
});
section('天気と相場', all(/^(Rainy spell|Thunderstorm) (began|ended) \(day (-?\d+)\)| DELIVER CARGO .* paid=([\d,]+)c.*\(storm\)/), ms => {
	const spells = ms.filter(m => m[1] === 'Rainy spell');
	const length = [];
	spells.forEach((m, i) => { if (m[2] === 'began' && spells[i + 1]?.[2] === 'ended') length.push(spells[i + 1][3] - m[3]); });
	p(`雨続き：${spells.filter(m => m[2] === 'began').length}回${length.length ? `（終わったものの長さ ${length.join('、')}日）` : ''}、雷雨 ${ms.filter(m => m[1] === 'Thunderstorm' && m[2] === 'began').length}回、雷雨の中で届けた荷箱 ${ms.filter(m => m[4]).length}回`);
	const crops = new Set([...itemsIn('rain_goods').values()].flatMap(x => [...x]));
	const first = spells[0]?.at ?? Infinity;
	const sold = sales().filter(s => crops.has(s.item) && s.at > first).map(s => ({...s, rainy: spells.findLast(m => m.at < s.at)[2] === 'began'}));
	const wet = sold.filter(s => s.rainy);
	if (wet.length) p(`雨続きの間に売った作物 ${wet.length}回 ${c(sum(wet.map(s => s.money)))}。${compared(compare(wet, sold.filter(s => !s.rainy)))}`);
});
section('鋳造所', all(/ MINT (\S+) x(\d+) @market#(\d+) total=([\d,]+)c/), ms => {
	for (const metal of new Set(ms.map(m => m[1]))) {
		const v = ms.filter(m => m[1] === metal), blocks = sum(v.map(m => Number(m[2]))), money = sum(v.map(m => num(m[4])));
		p(`${short(metal)}：${v.length}回、${blocks}個で ${c(money)}（9個で ${c(money / blocks * 9)}）`);
	}
	p(`1日あたり：${perDay(ms, m => num(m[4]))}`);
});
section('持ち帰りの得意品', all(/ (?:SELL|BUY) (\S+) x(\d+) @market#(\d+) total=([\d,]+)c.*\(haul (\w+)\)|^Market #\d+ has a Nether portal/), ms => {
	const trades = ms.filter(m => m[1]);
	p(`ネザーの門が近い市場：${new Set(ms.filter(m => !m[1]).map(m => m.input)).size}か所。得意品の売り買い ${trades.length}回 ${c(sum(trades.map(m => num(m[4]))))}（${count(trades.map(m => `${m[5]} ${short(m[1])}`))}）`);
});
section('建てる場所探し', all(/^Site search at market #(\d+) for (\S+): (.+) \((\d+) ms, radius (\d+)\)/), ms => {
	const slow = ms.reduce((a, b) => Number(b[4]) > Number(a[4]) ? b : a);
	p(`${ms.length}回（${count(ms.map(m => m[3]))}）、平均 ${avg(ms.map(m => Number(m[4]))).toFixed(0)}ms、最大 ${slow[4]}ms（市場 #${slow[1]}・半径 ${slow[5]}・${slow[3]}）`);
});
section('村人の引っ越し', all(/^Resident .* moves from market/), ms => p(`${ms.length}回`));
section('なじみの村人への贈り物', all(/ gave \S+ to resident/), ms => p(`${ms.length}回`));
section('村の作業目標', all(/finished the work goal (\S+)/), ms => p(ms.map(m => short(m[1])).join('、')));
section('建物', all(/^Facility (\S+) of market #(\d+) (completed|raised to level \d)/), ms => p(ms.map(m => `${short(m[1])} ${m[3] === 'completed' ? '完成' : m[3].replace('raised to level ', 'Lv')}`).join('、')));
section('建物の前と後', all(/^Facility (\S+) of market #(\d+) (completed|raised to level (\d))/).filter(m => m.day != null), ms => {
	const SPAN = 10; // days compared on each side
	const sold = sales(), delivered = all(/ (?:DELIVER|REPORT) .*@market#(\d+) |DELIVER CARGO .*-> market#(\d+) /), filled = all(/fulfilled the shortage of \S+ at market #(\d+)/);
	const state = all(/^Day of market #(\d+): goods (\d+), specials (\d+), requests (\d+), shortages (\d+), points (\d+), vigor (\d+), buildings \[(.*)\]/);
	p(`下は、建った（上げた）日の前と後の ${SPAN}日までの1日の平均。ほかの出来事も混じるので、大まかな目安。`);
	for (const m of ms) {
		const before = days.filter(d => d < m.day && d >= m.day - SPAN), after = days.filter(d => d > m.day && d <= m.day + SPAN);
		const name = `${short(m[1])} #${m[2]} ${m[4] ? `Lv${m[4]}` : '完成'}（日${m.day}）`;
		if (before.length < 2 || after.length < 2) {
			p(`${name}：前後の日が足りない（前 ${before.length}日・後 ${after.length}日）`);
			continue;
		}
		const both = (matches, value = () => 1) => [before, after].map(ds => sum(matches.filter(x => ds.includes(x.day)).map(value)) / ds.length);
		const here = s => s.market === m[2];
		const arrow = ([a, b], f) => `${f(a)} → ${f(b)}`;
		const one = n => n.toFixed(1);
		const parts = [`自分の売上 ${arrow(both(sold.filter(s => here(s) && s.own), s => s.money), c)}`, `雇い人の売上 ${arrow(both(sold.filter(s => here(s) && !s.own), s => s.money), c)}`,
			`依頼 ${arrow(both(delivered.filter(x => (x[1] ?? x[2]) === m[2])), one)}件`, `品不足の解消 ${arrow(both(filled.filter(x => x[1] === m[2])), one)}回`];
		const of = state.filter(x => x[1] === m[2]);
		const figures = [before, after].map(ds => of.filter(x => ds.includes(x.day)));
		if (figures.every(v => v.length)) {
			[['扱う品', 2], ['掘り出し物', 3], ['依頼の数', 4], ['品不足', 5]].forEach(([label, i]) => {
				const [a, b] = figures.map(v => avg(v.map(x => Number(x[i]))));
				if (Math.abs(a - b) > 0.05) parts.push(`${label} ${one(a)} → ${one(b)}`);
			});
		}
		p(`${name}：${parts.join('、')}`);
	}
});
section('建物の効果の強さ（今）', all(/^Day of market #(\d+): .*buildings \[(.+)\]/), ms => {
	for (const m of new Map(ms.map(m => [m[1], m])).values()) p(`#${m[1]}：${m[2]}（×1.00 が Lv1 の効果。/ の右は2つ目の効果）`);
});
section('商人の紋', all(/the merchant's crest on/), ms => p(`${ms.length}回`));
section('開拓地', all(/^Settlement #/), ms => p(ms.map(m => m.input).join('、')));
section('できた市場', all(/^Created market #(\d+) \((\w+), (\w+)/), ms => p(ms.map(m => `#${m[1]} ${m[2]} ${m[3]}`).join('、')));
section('市場イベント', all(/^Market event (\S+) at market #(\d+): day (\d+) to (\d+), x([\d.]+)/), ms => p(`${ms.length}件：${ms.map(m => `${short(m[1])} ×${m[5]} ${m[4] - m[3]}日`).join('、')}`));
section('商会の動き', all(/^Guild (\S+) (buys up|sells off) (\S+) at market #(\d+)/), ms => p(`${ms.length}件：${count(ms.map(m => short(m[1])))}`));
section('鉄道', all(/^(Railway opened|RAILWAY WEAKENS|RAILWAY GONE|RAILWAY RENEWED)(?: market#(\d+) - market#(\d+) after ([\d.]+) days( \(weakened\))?)?/), ms => {
	const n = k => ms.filter(m => m[1] === k).length;
	p(`つながった ${n('Railway opened')}回・弱まり始めた ${n('RAILWAY WEAKENS')}回・走らずに消えた ${n('RAILWAY GONE')}回`);
	const again = ms.filter(m => m[1] === 'RAILWAY RENEWED');
	p(`走り直した ${again.length}回（うち弱まり始めた後 ${again.filter(m => m[5]).length}回）。前に走ってから1日より短い走り直しは数えない`);
	again.slice(-20).forEach(m => p(`- 日${m.day} #${m[2]} ↔ #${m[3]}：${m[4]}日ぶり${m[5] ? '（弱まっていた）' : ''}`));
});
section('線路を引く', all(/^RAILWORK (\S+) (START|WAY|DONE|BLOCKED|TOO_FAR|NO_\w+|STOP|LAY|LIGHTS|REMOVED|no way|cut a tree|moved a torch)(.*)/), ms => {
	const n = k => ms.filter(m => m[2] === k).length;
	p(`始めた ${n('START')}・できた ${n('DONE')}・道が無い ${n('BLOCKED')}・調べきれない ${n('TOO_FAR')}・材料待ち ${ms.filter(m => /^NO_/.test(m[2])).length}・やめた ${n('STOP')}・片付けた ${n('REMOVED')}`);
	const used = k => sum(ms.filter(m => m[2] === 'DONE').map(m => +(m[3].match(new RegExp(` ${k}=(\\d+)`))?.[1] ?? 0)));
	p(`できた線路の合計：線路 ${used('laid')}（うちパワードレール ${used('powered')}）・橋のブロック ${used('blocks')}・松明 ${used('lights')}・掘った ${used('dug')}`);
	p(`切った木 ${n('cut a tree')}本（原木 ${sum(ms.filter(m => m[2] === 'cut a tree').map(m => +(m[3].match(/: (\d+) logs/)?.[1] ?? 0)))}個）・動かした松明 ${n('moved a torch')}本`);
	ms.filter(m => !/^(no way|cut a tree|moved a torch)/.test(m[2])).slice(-20).forEach(m => p(`- ${m[2]}${m[3]}`));
});
section('乗合馬車', all(/ COACH market#(\d+) -> market#(\d+) fare=([\d,]+)c( \(card\))?/), ms => {
	const fares = ms.map(m => num(m[3]));
	p(`${ms.length}回（うちカード ${ms.filter(m => m[4]).length}回）、運賃 合計 ${c(sum(fares))}・平均 ${c(avg(fares))}・最大 ${c(Math.max(...fares))}`);
	// The log has only the whole fare: the part for the distance comes from the centers and the default settings (C-8)
	const center = id => (markets.markets ?? []).find(m => m.id === Number(id))?.center;
	const trips = new Map();
	for (const m of ms) {
		const key = `${m[1]} → #${m[2]}`;
		trips.set(key, [...(trips.get(key) ?? []), m]);
	}
	for (const [key, rides] of trips) {
		const [a, b] = [center(rides[0][1]), center(rides[0][2])];
		const blocks = a && b ? Math.hypot(a[0] - b[0], a[2] - b[2]) : null;
		const road = blocks == null ? '距離は不明' : `${Math.round(blocks)} ブロック、距離の運賃は道なら ${c(Math.ceil(20 + blocks / 10 - 1e-9))}・鉄道なら ${c(Math.ceil((20 + blocks / 10) / 2 - 1e-9))}（既定の設定）。残りは持っていた商品の分`;
		p(`#${key}：${rides.length}回、${rides.map(m => `${m.day == null ? '' : `日${m.day} `}${m[3]}c`).join('、')}。${road}`);
	}
});
section('送り状（トロッコ）', all(/ DELIVER CARGO (\S+) x(\d+) market#(\d+) -> market#(\d+) paid=([\d,]+)c \(waybill\)| SELL (\S+) x(\d+) @market#(\d+) total=([\d,]+)c fee=([\d,]+)c \(waybill\)/), ms => {
	const cargo = ms.filter(m => m[1]);
	const sold = ms.filter(m => m[6]);
	p(`荷箱を届けた：${cargo.length}回、受け取り ${c(sum(cargo.map(m => num(m[5]))))}（預り金を含む）`);
	p(`品を売った：${sold.length}回、${c(sum(sold.map(m => num(m[9]))))}（手数料 ${c(sum(sold.map(m => num(m[10]))))}）。${count(sold.map(m => `#${m[8]} ${short(m[6])}`))}`);
	if (sold.length) p(`売上：${perDay(sold, m => num(m[9]))}`);
});

if (world) {
	const dir = path.join(world, 'players', 'advancements');
	const done = list(dir).flatMap(f => Object.entries(JSON.parse(fs.readFileSync(path.join(dir, f), 'utf8')))
		.filter(([k, v]) => k.startsWith(`${MOD}:`) && !k.includes('recipes/') && v.done).map(([k]) => short(k)));
	h('進捗');
	p(`${done.length}個：${done.join('、')}`);
}
h('この期間に記録が無いもの（使っていない、または記録を足す前の版）');
p(unused.join('、') || 'なし');

const out = path.join(__dirname, '..', '..', 'build', 'playlog', 'report.md');
fs.mkdirSync(path.dirname(out), {recursive: true});
fs.writeFileSync(out, L.join('\n') + '\n');
console.log(L.join('\n'));
