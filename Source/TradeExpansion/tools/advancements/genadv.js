// Generates the advancements of the mod (design R) and their titles / descriptions in the language files.
// Edit the ADVANCEMENTS table below, then run (in Source/TradeExpansion): node tools/advancements/genadv.js
// - writes src/main/resources/data/ak_trade_expansion/advancement/<id>.json (old files there are removed first)
// - replaces every "advancements.ak_trade_expansion.*" key in assets/ak_trade_expansion/lang/{ja_jp,en_us}.json
// Criteria use the vanilla triggers where they fit and ak_trade_expansion:trade_event otherwise
// (event names: com.akf.tradeexpansion.advancement.TradeAdvancements).
const fs = require('fs');
const path = require('path');

const NS = 'ak_trade_expansion';
const ROOT = path.join(__dirname, '..', '..', 'src', 'main', 'resources');
const OUT = path.join(ROOT, 'data', NS, 'advancement');
const LANG = path.join(ROOT, 'assets', NS, 'lang');

const COINS = ['copper_coin', 'iron_coin', 'gold_coin', 'diamond_coin', 'netherite_coin'].map(c => `${NS}:${c}`);

const event = (name, min) => ({ trigger: `${NS}:trade_event`, conditions: min === undefined ? { event: name } : { event: name, min } });
const has = items => ({ trigger: 'minecraft:inventory_changed', conditions: { items: [{ items }] } });
const placed = block => ({
  trigger: 'minecraft:placed_block',
  conditions: { location: { type: 'minecraft:match_block', blocks: block } },
});

// frame: task / goal / challenge. xp: experience reward.
const ADVANCEMENTS = [
  { id: 'root', icon: `${NS}:gold_coin`, criterion: has(COINS), root: true,
    ja: ['商いの始まり', 'コインを手に入れる'], en: ['The Start of Trade', 'Get a coin'] },
  { id: 'open_shop', parent: 'root', icon: `${NS}:market_stall`, criterion: placed(`${NS}:market_stall`), xp: 10,
    ja: ['店開き', '交易所を置く'], en: ['Open for Business', 'Place a market stall'] },
  { id: 'first_trade', parent: 'root', icon: `${NS}:copper_coin`, criterion: event('trade'), xp: 10,
    ja: ['初めての商い', '市場で品物を売るか買う'], en: ['First Deal', 'Buy or sell something at a market'] },
  { id: 'big_deal', parent: 'first_trade', icon: `${NS}:gold_coin`, criterion: event('trade', 1000), xp: 20,
    ja: ['大口取引', '1回の取引で1,000c以上の売り買いをする'], en: ['Big Deal', 'Buy or sell for 1,000c or more in one trade'] },
  { id: 'bulk_buy', parent: 'first_trade', icon: 'minecraft:chest', criterion: event('bulk_buy', 64), xp: 20,
    ja: ['まとめ買い', '1回に64個以上まとめて買う'], en: ['Buying in Bulk', 'Buy 64 or more at once'] },
  { id: 'market_flood', parent: 'first_trade', icon: 'minecraft:barrel', criterion: event('sell_stopped'), frame: 'goal', hidden: true, xp: 30,
    ja: ['市場をあふれさせる', '売りすぎて、市場の買取を止めてしまう'], en: ['Flooding the Market', 'Sell so much that the market stops buying'] },
  { id: 'shortage', parent: 'first_trade', icon: 'minecraft:hay_block', criterion: event('shortage_sold'), xp: 20,
    ja: ['渡りに船', '品不足の商品を売る'], en: ['Just What We Needed', 'Sell a good the market is short of'] },
  { id: 'rival', parent: 'first_trade', icon: 'minecraft:iron_ingot', criterion: event('rival_sold'), frame: 'goal', xp: 30,
    ja: ['商会の裏をかく', '商会が買い集めている商品を、値上がりしている市場で売る'], en: ['Outfoxing the Guild', 'Sell a good a guild is buying up, where its price is up'] },
  { id: 'peddler', parent: 'first_trade', icon: 'minecraft:map', criterion: event('markets', 3), xp: 20,
    ja: ['行商', '3つの市場で取引する'], en: ['Peddler', 'Trade at 3 markets'] },
  { id: 'traveling_merchant', parent: 'peddler', icon: 'minecraft:compass', criterion: event('markets', 10), frame: 'challenge', xp: 100,
    ja: ['旅商人', '10の市場で取引する'], en: ['Traveling Merchant', 'Trade at 10 markets'] },
  { id: 'nether_market', parent: 'peddler', icon: 'minecraft:gold_ingot', criterion: event('trade_nether'), frame: 'goal', xp: 30,
    ja: ['地底の商談', 'ネザーの市場で取引する'], en: ['Business Below', 'Trade at a market in the Nether'] },
  { id: 'end_market', parent: 'peddler', icon: 'minecraft:chorus_fruit', criterion: event('trade_end'), frame: 'goal', xp: 50,
    ja: ['果ての商談', 'エンドの市場で取引する'], en: ['Business at the End', 'Trade at a market in the End'] },
  // v1.06 (C-5 / C-6): trade routes and railways
  { id: 'trade_route', parent: 'peddler', icon: `${NS}:signpost`, criterion: event('route_opened'), xp: 20,
    ja: ['道をつなぐ', '道標を並べて、2つの市場を交易路でつなぐ'], en: ['Paving the Way', 'Connect two markets with a trade route of signposts'] },
  { id: 'railway', parent: 'trade_route', icon: `${NS}:station`, criterion: event('railway_run'), frame: 'goal', xp: 50,
    ja: ['鉄路', 'トロッコに乗って、駅から別の市場の駅まで走る'], en: ['Iron Road', 'Ride a minecart from a station to the station of another market'] },
  { id: 'trade_hub', parent: 'trade_route', icon: 'minecraft:lodestone', criterion: event('routes', 4), frame: 'challenge', xp: 100,
    ja: ['交易の要', '1つの市場を4本の交易路でつなぐ'], en: ['Trade Hub', 'Connect one market with four trade routes'] },
  { id: 'first_quest', parent: 'first_trade', icon: 'minecraft:writable_book', criterion: event('quest_delivered', 1), xp: 20,
    ja: ['頼れる人', '市場の依頼を納める'], en: ['Someone to Count On', 'Deliver a market request'] },
  { id: 'hard_quest', parent: 'first_quest', icon: 'minecraft:book', criterion: event('quest_delivered', 3), frame: 'goal', xp: 50,
    ja: ['腕利き', '★3の依頼を納める'], en: ['Seasoned Hand', 'Deliver a 3-star request'] },
  { id: 'cargo', parent: 'first_quest', icon: `${NS}:cargo_crate`, criterion: event('cargo_delivered'), xp: 30,
    ja: ['長い旅路', '輸送依頼の荷箱を届ける'], en: ['The Long Road', 'Deliver the crate of a transport request'] },
  { id: 'acquaintance', parent: 'first_trade', icon: 'minecraft:emerald', criterion: event('reputation', 1), xp: 20,
    ja: ['顔見知り', 'どこかの村で評判を「顔見知り」にする'], en: ['Familiar Face', 'Become an Acquaintance in a village'] },
  { id: 'valued_customer', parent: 'acquaintance', icon: 'minecraft:emerald_block', criterion: event('reputation', 3), frame: 'goal', xp: 50,
    ja: ['お得意様', 'どこかの村で評判を「お得意様」にする'], en: ['Valued Customer', 'Become a Valued customer in a village'] },
  { id: 'notable', parent: 'valued_customer', icon: 'minecraft:bell', criterion: event('reputation', 5), frame: 'challenge', xp: 100,
    ja: ['名士', 'どこかの村で評判を「名士」にする'], en: ['Pillar of the Community', 'Become a Notable in a village'] },
  { id: 'employer', parent: 'acquaintance', icon: 'minecraft:lead', criterion: event('staff_hired'), xp: 30,
    ja: ['人を使う身', '運び屋か番頭を雇う'], en: ['Employer', 'Hire a carrier or a clerk'] },
  { id: 'away_profit', parent: 'employer', icon: 'minecraft:saddle', criterion: event('staff_profit', 1), frame: 'goal', xp: 50,
    ja: ['留守を任せて', '運び屋の往復で利益を出す'], en: ['Minding the Store', 'Make a profit on a carrier\'s round trip'] },
  { id: 'investor', parent: 'first_trade', icon: 'minecraft:oak_planks', criterion: event('donated'), xp: 20,
    ja: ['村への投資', '交易画面の「発展」タブで寄付する'], en: ['Investing in the Village', 'Donate in the Development tab of a trade screen'] },
  { id: 'builder', parent: 'investor', icon: 'minecraft:scaffolding', criterion: event('facilities', 1), frame: 'goal', xp: 50,
    ja: ['槌音', '発展度を入れた村に、建物が完成する'], en: ['Sound of Hammers', 'See a building completed in a village you helped develop'] },
  { id: 'village_revival', parent: 'builder', icon: 'minecraft:lectern', criterion: event('facility_kinds', 8), frame: 'challenge', xp: 100,
    ja: ['村おこし', '発展度を入れた1つの村に、8種類以上の建物がそろう'],
    en: ['Village Revival', 'Have eight or more kinds of buildings in one village you helped develop'] },
  // v0.87 (N-11): the levels of the buildings
  { id: 'renovation', parent: 'builder', icon: 'minecraft:bricks', criterion: event('facility_level', 2), xp: 30,
    ja: ['普請', '発展度を入れた村の建物を Lv2 にする'], en: ['Renovation', 'Raise a building to level 2 in a village you helped develop'] },
  { id: 'upper_storey', parent: 'renovation', icon: 'minecraft:ladder', criterion: event('facility_tall'), frame: 'goal', xp: 50,
    ja: ['二階建て', '発展度を入れた村の建物を Lv3 にして、2階建て（高い形）にする'],
    en: ['Up a Storey', 'Raise a building to level 3 with its second storey (or higher shape) in a village you helped develop'] },
  { id: 'grand_village', parent: 'upper_storey', icon: 'minecraft:beacon', criterion: event('facilities_max_level', 5), frame: 'challenge', xp: 100,
    ja: ['立派な村', '発展度を入れた1つの村で、5つ以上ある建物をすべて Lv3 にする'],
    en: ['A Grand Village', 'Have five or more buildings, all of them at level 3, in one village you helped develop'] },
  // v1.34 (N-14): the merchant's crest
  { id: 'merchant_crest', parent: 'builder', icon: 'minecraft:white_banner', criterion: event('crest_raised'), xp: 20,
    ja: ['わが紋', '自分が建てた建物の看板を旗で右クリックして、商人の紋を掲げる'],
    en: ['My Own Crest', 'Right-click the sign of a building you built with a banner to put up your merchant\'s crest'] },
  { id: 'wallet', parent: 'root', icon: `${NS}:wallet`, criterion: has([`${NS}:wallet`]), xp: 10,
    ja: ['財布の紐', '財布を手に入れる'], en: ['Purse Strings', 'Get a wallet'] },
  { id: 'savings', parent: 'wallet', icon: 'minecraft:gold_block', criterion: event('bank_deposit', 1), xp: 20,
    ja: ['堅実な蓄え', '銀行に預け入れる'], en: ['Nest Egg', 'Deposit money in a bank'] },
  { id: 'card', parent: 'savings', icon: `${NS}:bank_card`, criterion: event('card_issued'), xp: 20,
    ja: ['顔パス', 'クレジットカードを発行する'], en: ['Card Carrier', 'Get a credit card issued'] },
  { id: 'well_off', parent: 'wallet', icon: `${NS}:diamond_coin`, criterion: event('wealth', 10000), frame: 'goal', xp: 50,
    ja: ['小金持ち', '現金と銀行の合計で 10,000c を持つ'], en: ['Well-Off', 'Have 10,000c in cash and the bank together'] },
  { id: 'merchant_prince', parent: 'well_off', icon: `${NS}:netherite_coin`, criterion: event('wealth', 100000), frame: 'challenge', xp: 100,
    ja: ['豪商', '現金と銀行の合計で 100,000c を持つ'], en: ['Merchant Prince', 'Have 100,000c in cash and the bank together'] },
  { id: 'fireproof', parent: 'wallet', icon: `${NS}:netherite_coin`, criterion: has([`${NS}:netherite_coin`]), frame: 'goal', xp: 30,
    ja: ['燃えない財産', 'ネザライト貨を手に入れる'], en: ['Fireproof Fortune', 'Get a netherite coin'] },
  // v1.09 (W): the merchant's rank, the encyclopedia and the specialties
  { id: 'rank_peddler', parent: 'first_trade', icon: `${NS}:merchant_notebook`, criterion: event('rank', 1), xp: 20,
    ja: ['行商人になる', '商人の位を「行商人」に上げる'], en: ['Peddler by Trade', 'Rise to the rank of Peddler'] },
  { id: 'rank_merchant', parent: 'rank_peddler', icon: 'minecraft:emerald', criterion: event('rank', 2), xp: 30,
    ja: ['一人前の商人', '商人の位を「商人」に上げる'], en: ['A Merchant in Full', 'Rise to the rank of Merchant'] },
  { id: 'rank_wealthy', parent: 'rank_merchant', icon: 'minecraft:gold_block', criterion: event('rank', 3), frame: 'goal', xp: 50,
    ja: ['のれんの重み', '商人の位を「豪商」に上げる'], en: ['A Name to Trust', 'Rise to the rank of Wealthy Merchant'] },
  { id: 'rank_great', parent: 'rank_wealthy', icon: 'minecraft:emerald_block', criterion: event('rank', 4), frame: 'challenge', xp: 100,
    ja: ['天下の大商人', '商人の位を「大商人」に上げる'], en: ['Great Merchant of the Realm', 'Rise to the rank of Great Merchant'] },
  { id: 'encyclopedia_start', parent: 'first_trade', icon: 'minecraft:book', criterion: event('encyclopedia', 10), xp: 20,
    ja: ['品物を知る', '図鑑に10品を記録する'], en: ['Knowing the Goods', 'Record 10 goods in the encyclopedia'] },
  { id: 'encyclopedia_category', parent: 'encyclopedia_start', icon: 'minecraft:bookshelf', criterion: event('encyclopedia_categories', 1), frame: 'goal', xp: 50,
    ja: ['ひとそろい', '図鑑の分類を1つそろえる'], en: ['A Full Set', 'Complete one page of the encyclopedia'] },
  { id: 'encyclopedia_complete', parent: 'encyclopedia_category', icon: 'minecraft:chiseled_bookshelf', criterion: event('encyclopedia_complete'), frame: 'challenge', xp: 100,
    ja: ['万物の目利き', '図鑑のすべての品を記録する'], en: ['Connoisseur of Everything', 'Record every goods in the encyclopedia'] },
  { id: 'far_specialty', parent: 'peddler', icon: `${NS}:spice`, criterion: event('specialty_sold', 150), frame: 'goal', xp: 50,
    ja: ['遠くの名産', '名産品を、値段が1.5倍以上になる遠くの市場で売る'], en: ['Exotic Wares', 'Sell a specialty at a market so far away it pays 1.5 times as much'] },
  // v1.40 (W-3): specialties of the Nether and the End
  { id: 'other_dimension_specialty', parent: 'far_specialty', icon: `${NS}:blaze_pepper`, criterion: event('specialty_other_dimension'), frame: 'goal', xp: 50,
    ja: ['異界の名産', 'ネザーかエンドの名産品を、オーバーワールドの市場で売る'], en: ['Otherworldly Wares', 'Sell a Nether or End specialty at an Overworld market'] },
  // v1.31 (AA): the player's shop shelf
  { id: 'shopkeeper', parent: 'first_trade', icon: `${NS}:shop_shelf`, criterion: event('shop_takings', 1), xp: 20,
    ja: ['いらっしゃいませ', '自分の店の棚で品が売れる'], en: ['Open for Business', 'Sell something from your own shop shelf'] },
  { id: 'shop_customer', parent: 'shopkeeper', icon: 'minecraft:player_head', criterion: event('shop_customer', 1), xp: 30,
    ja: ['お客さまは旅の商人', 'ほかのプレイヤーが自分の店で買う'], en: ['A Fellow Trader', 'Have another player buy from your shop'] },
  { id: 'thriving_shop', parent: 'shopkeeper', icon: 'minecraft:emerald_block', criterion: event('shop_takings', 10000), frame: 'goal', xp: 50,
    ja: ['商売繁盛', '自分の店の売上の合計を 10,000c にする'], en: ['Business Is Booming', 'Take 10,000c in total at your shop'] },
  // v1.32 (Y): guild shares
  { id: 'shareholder', parent: 'savings', icon: 'minecraft:paper', criterion: event('shares_bought', 1), xp: 20,
    ja: ['株主', '銀行タブで商会の株を買う'], en: ['Shareholder', 'Buy shares of a guild on the bank tab'] },
  { id: 'stock_profit', parent: 'shareholder', icon: 'minecraft:gold_ingot', criterion: event('stock_profit', 1), frame: 'goal', xp: 30,
    ja: ['売り抜け', '商会の株を、手数料を引いても買った時より高く売る'], en: ['Selling High', 'Sell guild shares for more than you paid, fees included'] },
  // v1.33 (X): the lottery
  { id: 'lottery', parent: 'savings', icon: `${NS}:lottery_ticket`, criterion: event('lottery_bought', 1), xp: 10,
    ja: ['夢を買う', '銀行タブで宝くじかスクラッチを買う'], en: ['Buying a Dream', 'Buy a lottery ticket or a scratch card on the bank tab'] },
  { id: 'lottery_won', parent: 'lottery', icon: `${NS}:scratch_card`, criterion: event('lottery_won', 1), xp: 20,
    ja: ['当たり！', '宝くじかスクラッチで賞金をもらう'], en: ['A Winner!', 'Win a prize with a lottery ticket or a scratch card'] },
  { id: 'lottery_jackpot', parent: 'lottery_won', icon: 'minecraft:gold_block', criterion: event('lottery_first_prize'), frame: 'challenge', hidden: true, xp: 100,
    ja: ['大当たり', '宝くじかスクラッチで1等を当てる'], en: ['Jackpot', 'Win the first prize of the lottery or a scratch card'] },
  // v1.35 (AB): adventures
  { id: 'village_found', parent: 'peddler', icon: 'minecraft:compass', criterion: event('village_found', 1), xp: 20,
    ja: ['新しい村', '村の屋台を初めて使って、新しい市場を開く'], en: ['A New Village', 'Open a village stall nobody used yet, founding its market'] },
  { id: 'pathfinder', parent: 'village_found', icon: 'minecraft:recovery_compass', criterion: event('village_found', 5), frame: 'challenge', xp: 100,
    ja: ['開拓者', '5つの村を見つける'], en: ['Pathfinder', 'Find 5 villages'] },
  { id: 'explored', parent: 'first_quest', icon: 'minecraft:filled_map', criterion: event('explored'), xp: 30,
    ja: ['地図の先へ', '探検の依頼を果たして報告する'], en: ['Beyond the Map', 'Report an exploration request'] },
  { id: 'bounty_done', parent: 'first_quest', icon: 'minecraft:crossbow', criterion: event('bounty_done'), frame: 'goal', xp: 50,
    ja: ['賞金稼ぎ', '討伐の懸賞を果たして報告する'], en: ['Bounty Hunter', 'Report a bounty'] },
  { id: 'raid_defended', parent: 'first_quest', icon: 'minecraft:shield', criterion: event('raid_defended'), frame: 'goal', xp: 50,
    ja: ['村の守り手', '市場のある村を襲撃から守る'], en: ['Guardian of the Market', 'Defend a village with a market from a raid'] },
  // v1.36 (AB-7): relief
  { id: 'relief_given', parent: 'first_quest', icon: 'minecraft:hay_block', criterion: event('relief_given'), xp: 20,
    ja: ['救いの手', '救援を求める村に品を届ける'], en: ['A Helping Hand', 'Bring goods to a village calling for relief'] },
  // v1.40 (AB-11 / AB-12): frontier markets and museums
  // v1.54 (AD): settlements
  { id: 'settlement_founded', parent: 'peddler', icon: 'ak_trade_expansion:settlement_permit', criterion: event('settlement_founded'), xp: 20,
    ja: ['開拓の旗', '開拓の許可状を使って、だれも住んでいない場所に開拓地を作る'], en: ['Breaking Ground', 'Found a settlement where nobody lives with a settlement permit'] },
  { id: 'settlement_grown', parent: 'settlement_founded', icon: 'minecraft:bell', criterion: event('settlement_grown'), frame: 'goal', xp: 50,
    ja: ['ゼロからの村', '自分が作った開拓地を、本当の市場に育てる'], en: ['From Nothing', 'Grow a settlement you founded into a market'] },
  { id: 'frontier_supplied', parent: 'first_quest', icon: 'minecraft:torch', criterion: event('frontier_supplied'), xp: 30,
    ja: ['前線への補給', '前線の市場で補給品を売る'], en: ['Supply Line', 'Sell supplies at a frontier market'] },
  { id: 'museum_donated', parent: 'first_quest', icon: 'minecraft:decorated_pot', criterion: event('museum_donated', 1), xp: 20,
    ja: ['学芸員', '博物館に遺物を寄贈する'], en: ['Curator', 'Donate a relic to a museum'] },
  { id: 'museum_collection', parent: 'museum_donated', icon: 'minecraft:item_frame', criterion: event('museum_collection'), frame: 'challenge', xp: 100,
    ja: ['収蔵品の完成', '博物館の展示の1つの部門をすべてそろえる'], en: ['Complete Collection', 'Complete one section of a museum'] },
  // v2.03 (AF-10): the player's own company
  { id: 'company_founded', parent: 'rank_peddler', icon: 'minecraft:writable_book', criterion: event('company_rank', 1), xp: 30,
    ja: ['のれんを掲げる', '自分の商会を興す'], en: ['Hanging Out a Sign', 'Found your own company'] },
  { id: 'company_match_won', parent: 'company_founded', icon: 'minecraft:goat_horn', criterion: event('company_beaten', 1), frame: 'goal', xp: 50,
    ja: ['商売がたき', '商会との勝負に勝つ'], en: ['Friendly Competition', 'Win a match against a guild'] },
  { id: 'company_hall', parent: 'company_founded', icon: 'minecraft:gold_block', criterion: event('company_hall'), frame: 'goal', xp: 50,
    ja: ['本店の構え', '商会の本店の建物を建てる'], en: ['A House of Our Own', 'Build your company\'s hall'] },
  { id: 'company_top', parent: 'company_hall', icon: `${NS}:company_statue`, criterion: event('company_rank', 4), frame: 'challenge', xp: 200,
    ja: ['地域一番の商会', '自分の商会の格を「地域一番」に上げる'], en: ['Best in the Region', 'Raise your company to the top rank'] },
  { id: 'company_all_beaten', parent: 'company_match_won', icon: 'minecraft:golden_sword', criterion: event('company_all_beaten'), frame: 'challenge', xp: 200,
    ja: ['向かうところ敵なし', 'すべての商会に、1回ずつ勝負で勝つ'], en: ['Unrivalled', 'Beat every guild in a match'] },
];

const key = (id, part) => `advancements.${NS}.${id}.${part}`;

function advancement(a) {
  const display = {
    icon: { id: a.icon },
    title: { translate: key(a.id, 'title') },
    description: { translate: key(a.id, 'description') },
  };
  if (a.frame && a.frame !== 'task') display.frame = a.frame;
  if (a.root) {
    display.background = 'minecraft:block/spruce_planks';
    display.announce_to_chat = false;
  }
  if (a.hidden) display.hidden = true;
  const json = {};
  if (a.parent) json.parent = `${NS}:${a.parent}`;
  json.criteria = { done: a.criterion };
  json.display = display;
  json.requirements = [['done']];
  if (a.xp) json.rewards = { experience: a.xp };
  return json;
}

// sanity checks: unique ids, parents defined before children
const seen = new Set();
for (const a of ADVANCEMENTS) {
  if (seen.has(a.id)) throw new Error(`duplicate id ${a.id}`);
  if (a.parent && !seen.has(a.parent)) throw new Error(`${a.id}: parent ${a.parent} must come first`);
  seen.add(a.id);
}

fs.mkdirSync(OUT, { recursive: true });
for (const f of fs.readdirSync(OUT)) if (f.endsWith('.json')) fs.unlinkSync(path.join(OUT, f));
for (const a of ADVANCEMENTS) {
  fs.writeFileSync(path.join(OUT, `${a.id}.json`), JSON.stringify(advancement(a), null, 2) + '\n');
}

for (const [file, lang] of [['ja_jp.json', 'ja'], ['en_us.json', 'en']]) {
  const p = path.join(LANG, file);
  const entries = JSON.parse(fs.readFileSync(p, 'utf8'));
  for (const k of Object.keys(entries)) if (k.startsWith(`advancements.${NS}.`)) delete entries[k];
  for (const a of ADVANCEMENTS) {
    entries[key(a.id, 'title')] = a[lang][0];
    entries[key(a.id, 'description')] = a[lang][1];
  }
  fs.writeFileSync(p, JSON.stringify(entries, null, 2) + '\n');
}
console.log(`${ADVANCEMENTS.length} advancements written to ${OUT}`);
