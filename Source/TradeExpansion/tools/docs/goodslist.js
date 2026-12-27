// Builds docs/goods-list.md (the list of goods linked from the README) from the bundled data (goods, profiles, consumables tag) and the
// Japanese names in docs/goods-design.md.
// Usage (from the repository root): node Source/TradeExpansion/tools/docs/goodslist.js .
const fs = require('fs');
const root = process.argv[2];
const D = root + '/Source/TradeExpansion/src/main/resources/data/ak_trade_expansion/';
const goodsDoc = fs.readFileSync(root + '/docs/goods-design.md', 'utf8');

// names and categories from goods-design section 2
const manualNames = { red_tulip: '赤いチューリップ', orange_tulip: '橙色のチューリップ', white_tulip: '白いチューリップ', pink_tulip: 'ピンクのチューリップ', emerald_coin: 'エメラルド貨', ancient_coin: '古い金貨' };
const categories = [];
let current = null;
for (const line of goodsDoc.split('\n')) {
  const h = line.match(/^### 2-(\d+)\. ([^（]+)/);
  if (h) { current = { title: h[2].trim(), ids: [] }; categories.push(current); continue; }
  if (line.startsWith('### ') || line.startsWith('## ')) current = null;
  if (!current || !line.startsWith('| `')) continue;
  const cells = line.split('|').map(c => c.trim());
  const ids = [...cells[1].matchAll(/`([a-z0-9_]+)`/g)].map(m => m[1]);
  const names = ids.length > 1 ? cells[2].split('・') : [cells[2]];
  ids.forEach((id, i) => { if (!manualNames[id]) manualNames[id] = names.length === ids.length ? names[i].trim() : cells[2]; current.ids.push(id); });
}

const coinCat = categories.find(c => c.title.startsWith('補助コイン')); if (coinCat) { coinCat.title = '補助コイン'; coinCat.ids.push('emerald_coin', 'ancient_coin'); categories.push(categories.splice(categories.indexOf(coinCat), 1)[0]); }
categories.push({ title: '許可状', ids: ['settlement_permit', 'expedition_permit', 'expedition_insurance'] }); // AD (v1.54), AB-22 (v1.71), AB-25 (v1.75): bought only
manualNames.settlement_permit = '開拓の許可状';
manualNames.expedition_permit = '遠征の許可証';
manualNames.expedition_insurance = '遠征の保険証';
const goods = {};
for (const f of fs.readdirSync(D + 'ak_trade_expansion/goods')) goods[f.replace('.json', '')] = JSON.parse(fs.readFileSync(D + 'ak_trade_expansion/goods/' + f, 'utf8'));

// consumables
const tag = JSON.parse(fs.readFileSync(D + 'tags/item/consumables.json', 'utf8')).values;
const isConsumable = item => tag.includes(item) || (tag.includes('#minecraft:logs') && /_(log|stem)$/.test(item)) || (tag.includes('#minecraft:planks') && /_planks$/.test(item));

// markets
const shortName = { plains_village: '平原', desert_village: '砂漠', savanna_village: 'サバンナ', snowy_village: '雪原', taiga_village: 'タイガ', jungle: 'ジャングル', swamp: '沼地', coast: '海辺', crafted_stall: '開拓地', default_overworld: '既定', default_the_nether: 'ネザー', default_the_end: 'エンド', default: '他の次元' };
const overworld = ['plains_village', 'desert_village', 'savanna_village', 'snowy_village', 'taiga_village', 'jungle', 'swamp', 'coast', 'crafted_stall', 'default_overworld'];
const where = {}; // goods -> {profile: minLevel}
for (const f of fs.readdirSync(D + 'ak_trade_expansion/market_profile')) {
  const id = f.replace('.json', '');
  if (id === 'expedition_camp') continue; // AB-24 (v1.74): no place to look for goods; told in the introduction
  const p = JSON.parse(fs.readFileSync(D + 'ak_trade_expansion/market_profile/' + f, 'utf8'));
  const put = (g, lvl) => { const k = g.replace('ak_trade_expansion:', ''); (where[k] ??= {}); where[k][id] = Math.min(where[k][id] ?? 99, lvl); };
  (p.always || []).forEach(g => put(g, 1));
  (p.pools || []).forEach(pool => pool.entries.forEach(e => put(e.goods, e.min_level || 1)));
}
// W-3 (v1.09): the specialties: stocked at their origin profiles only, bought (dearer far away) by every other market
const specialties = {};
for (const f of fs.readdirSync(D + 'ak_trade_expansion/specialty')) {
  const sp = JSON.parse(fs.readFileSync(D + 'ak_trade_expansion/specialty/' + f, 'utf8'));
  specialties[sp.goods.replace('ak_trade_expansion:', '')] = sp.origins.map(o => o.replace('ak_trade_expansion:', ''));
}
const profileName = { plains_village: '平原の村', desert_village: '砂漠の村', savanna_village: 'サバンナの村', snowy_village: '雪原の村', taiga_village: 'タイガの村', jungle: 'ジャングルの市場', swamp: '沼地の市場', coast: '海辺の市場' };
// AB-13 (v1.41): the relics, sold to the markets near where they are found (the auto_add conditions of tools/relics/genrelics.js)
const relics = new Set(JSON.parse(fs.readFileSync(D + 'ak_trade_expansion/goods_group/relics.json', 'utf8')).goods.map(g => g.replace('ak_trade_expansion:', '')));
function relicPlace(conditions) {
  const t = JSON.stringify(conditions);
  if (t.includes('"minecraft:desert"')) return '砂漠の村・砂漠・荒野の市場';
  if (t.includes('is_beach')) return '海辺の市場';
  if (t.includes('is_forest')) return '森・タイガ・ジャングルの市場';
  if (t.includes('is_mountain')) return '山・雪原の市場';
  if (t.includes('the_nether')) return 'ネザーの市場';
  if (t.includes('the_end')) return 'エンドの市場';
  if (t.includes('overworld')) return 'オーバーワールドの全市場';
  throw new Error('unknown relic place ' + t);
}
function markets(id) {
  if (specialties[id]) return specialties[id].map(o => profileName[o] ?? o).join('・') + 'で売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠）';
  if (relics.has(id)) return relicPlace(goods[id].auto_add) + 'が買い取るだけ（商品数とは別枠）';
  if (id === 'expedition_permit' || id === 'expedition_insurance') return 'AK Spare Earth を入れている時、すべての市場（商品数とは別枠）';
  if (goods[id].auto_add) return goods[id].auto_add.length ? '条件に合う市場（商品数とは別枠）' : 'すべての市場（商品数とは別枠）';
  const w = where[id] || {};
  const keys = Object.keys(w).filter(k => k !== 'default');
  if (!keys.length) return '-';
  const lv = n => n > 1 ? '（レベル' + n + '〜）' : '';
  const parts = [];
  let rest = keys;
  if (overworld.every(k => k in w)) {
    const levels = overworld.map(k => w[k]);
    const common = Math.max(...levels);
    parts.push('オーバーワールドの全市場' + lv(common));
    // regions where it appears earlier than in the common pool (e.g. a local specialty)
    rest = keys.filter(k => !overworld.includes(k) || w[k] < common);
  }
  const order = Object.keys(shortName);
  rest.sort((x, y) => order.indexOf(x) - order.indexOf(y)).forEach(k => parts.push(shortName[k] + lv(w[k])));
  return parts.join('・');
}
const price = (b, s, up) => up ? Math.max(1, Math.ceil(b * (1 + s / 2) - 1e-9)) : Math.max(1, Math.floor(b * (1 - s / 2) + 1e-9));
const fmt = n => n.toLocaleString('en-US');

let out = '# AK Trade Expansion 商品一覧\n\n';
out += '同梱の商品は' + Object.keys(goods).filter(id => !goods[id].auto_add || specialties[id]).length + '種（名産品' + Object.keys(specialties).length + '種を含む）と、補助コインのエメラルド貨、買うだけの開拓の許可状・遠征の許可証・遠征の保険証、売るだけの遺物' + relics.size + '種です。1つの市場が扱うのはこのうち10〜20種（村に屋根つき市場があると +2）と、どの市場にもある鉄インゴット・金インゴット・革で、どれが並ぶかは市場の種類（地域・次元）と規模（レベル）で抽選されます。肉と魚は生のものだけを扱います（焼いた物は扱いません）。ほかに毎日1〜2品、その市場がふだん扱わない商品が「本日の掘り出し物」として並びます。\n\n';
out += '- **買値／売値** は平常時（相場のずれが0）の目安です。実際の価格は市場ごとのばらつき（±15%）、地域の価格倍率、品不足、村の流行、商会の動き、天気（雨続き）、売買による相場の動きで変わります。\n';
out += '- 金のニンジン・パンプキンパイ・盾・本のように**いくつかの素材を組み合わせて作る品**は、素材の合計の約 1.25 倍の値段なので、素材のまま売るより作って売るほうが儲かります（パン・ガラス・防具のように1種類の素材から作る品は儲かりません）。\n';
out += '- **在庫** は平常時の在庫（目標在庫）です。上限はその2倍（ダイヤの剣・エメラルド貨は個別に設定）。\n';
out += '- **消耗品** は在庫と相場が早く戻る商品です（README の「[相場のしくみ](../README.md#相場のしくみ)」）。\n';
out += '- **並ぶ市場** の「オーバーワールドの全市場」は、どの地域の市場でも抽選の候補になる日用品・高級品です。「（レベルN〜）」はその規模以上の市場だけで並ぶことを表します。地元の特産として、ほかより低いレベルから並ぶ地域は個別に書いています。\n';
out += '- **遺物** は遺跡で手に入る品で、見つかる土地の近くの市場が買い取るだけです。在庫の上限が3なので、続けて売るとすぐ値が下がります。交易画面の売却タブ・掲示板には、持っている遺物の行だけが出ます。図鑑には入りません。\n';
out += '- **遠征の野営地**（AK Spare Earth の資源ワールドにできる）は、パン・リンゴ・金のニンジン・松明・矢と遠征の許可証・保険証を売り、鉱石・原木・モンスターの落とし物など24種を安く買い取ります。下の表の「並ぶ市場」には書いていません。\n';
out += '- 値は設定の `goods` や `/aktradeex goods set` で変えられます。ここに載っているのは既定値です。\n\n';
const seen = new Set();
for (const cat of categories) {
  const ids = cat.ids.filter(id => goods[id] && !seen.has(id));
  if (!ids.length) continue;
  out += `## ${cat.title}（${ids.length}種）\n\n| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |\n|---|---|---|---|---|---|---|\n`;
  for (const id of ids) {
    seen.add(id);
    const g = goods[id];
    const s = g.spread ?? 0.4;
    const unit = g.unit && g.unit > 1 ? `（${g.unit}個あたり）` : '';
    const buy = g.buy === false ? '買えない' : fmt(price(g.base_price, s, true)) + 'c';
    const sell = g.sell === false ? '売れない' : fmt(price(g.base_price, s, false)) + 'c';
    out += `| ${manualNames[id] || id} | \`${g.item}\` | ${fmt(g.base_price)}c${unit} | ${buy} / ${sell} | ${g.target_stock} | ${isConsumable(g.item) ? '○' : ''} | ${markets(id)} |\n`;
  }
  out += '\n';
}
const missing = Object.keys(goods).filter(id => !seen.has(id));
if (missing.length) throw new Error('not categorized: ' + missing.join(', '));
{
  // The working copy may use CRLF (core.autocrlf); keep the line endings the file already has.
  const file = root + '/docs/goods-list.md';
  const crlf = fs.existsSync(file) && fs.readFileSync(file, 'utf8').includes('\r\n');
  fs.writeFileSync(file, crlf ? out.replace(/\n/g, '\r\n') : out);
}
console.log('ok', seen.size, 'goods');
