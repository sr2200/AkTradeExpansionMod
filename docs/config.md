# AK Trade Expansion 設定値一覧

AK Trade Expansion のすべての設定項目です。設定ファイル `config/ak_trade_expansion.json` の場所・書き方・ゲーム内での変え方は、README の「[設定](../README.md#設定)」にあります。

カテゴリの見出しの「タブ」は、ゲーム内の設定画面でそのカテゴリがあるタブです。「設定例」は、そのカテゴリの `{ }` の中に書く形です（例：`"currency": { "exchangeFee": 0.02 }`）。計算方法や背景は、設計書の G章を参照してください。

**★ は、よく使う設定です。** ゲーム内の設定画面は、はじめは ★ の項目だけを出します。それ以外は、各タブのいちばん下の「ほかの設定」→「すべて表示…」で、見出しごとに開いて変えられます。ふつうに遊ぶ時は、★ のない項目を変える必要はありません。

## 通貨（currency）

タブ：通貨

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `currency.allowMinting` | `true` | true / false | 銅ブロック×9 → 銅貨の鋳造レシピ（鉄ブロックは下の `allowIronMinting` も必要）。反映は再起動か `/reload` の後 | `"allowMinting": false`（鋳造を禁止） |
| ★ `currency.allowIronMinting` | `false` | true / false | 鉄ブロック×9 → 鉄貨の鋳造レシピ。アイアンゴーレムトラップで鉄がいくらでも手に入り、お金が無限に増えるため既定は OFF。`allowMinting` も ON の時だけ有効。反映は再起動か `/reload` の後 | `"allowIronMinting": true`（鉄の鋳造を許可） |
| `currency.changeOwnerOnly` | `false` | true / false | インベントリに入りきらずに足元に落ちたお釣りを、取引した本人だけが拾えるようにする。OFF なら誰でも拾える | `"changeOwnerOnly": true` |
| `currency.emeraldCoinFixedPrice` | `true` | true / false | エメラルド貨の値段を固定し（売っても値下がりせず、どの市場でも10枚で4c）、いくらでも買い取る（買取停止にならない）。OFF で相場によって動き、在庫上限（640枚）まで | `"emeraldCoinFixedPrice": false` |
| ★ `currency.exchangeFee` | `0.0` | 0〜0.5 | 両替タブの手数料の割合 | `"exchangeFee": 0.02`（2%） |
| ★ `currency.startingMoney` | `240` | 0〜1,000,000,000 | ワールドに初めて入った時に一度だけ渡す金額（c）。既定はパン10個分。財布があれば財布に、無ければコインで渡す。0 で渡さない | `"startingMoney": 1000` |
| ★ `currency.mobDropCoins` | `true` | true / false | プレイヤーが倒した敵対モブがコインを落とす（銅貨0〜2枚、まれに鉄貨。ネザーではごくまれに金貨も。襲撃者の旗持ちは 75% で金貨） | `"mobDropCoins": false` |
| `currency.sneakUseExchange` | `true` | true / false | コインを持ってスニーク＋右クリックで、1枚を下位のコインに崩す | `"sneakUseExchange": false` |
| `currency.emeraldCoinsPerBlock` | `1` | 0〜64 | エメラルドブロック1個から石切台で作れるエメラルド貨の枚数。0 でレシピ無効。反映は再起動か `/reload` の後 | `"emeraldCoinsPerBlock": 2` |

## 価格（price）

タブ：価格

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `price.defaultSpread` | `0.4` | 0.05〜0.9 | 買値と売値の差の割合（商品定義に無い時の既定）。0.4 なら買値＝基準×1.2、売値＝基準×0.8 | `"defaultSpread": 0.3` |
| `price.defaultElasticity` | `32` | 3〜10000 | 大きいほど売買しても値崩れしにくい（商品定義に無い時の既定） | `"defaultElasticity": 64` |
| `price.minMultiplier` | `0.25` | 0.01〜1 | 売られすぎても、基準価格のこの倍率より下がらない | `"minMultiplier": 0.5` |
| `price.maxMultiplier` | `3.0` | 1〜100 | 買われすぎても、基準価格のこの倍率より上がらない | `"maxMultiplier": 2.0` |
| `price.jitter` | `0.15` | 0〜0.5 | 新しい市場の基準価格のばらつき（±15%）。既存の市場は変わらない | `"jitter": 0.3`（地域差を大きく） |
| `price.defaultMaxStockMultiplier` | `2.0` | 1〜10 | 商品定義に `max_stock` が無い時の在庫上限＝目標在庫×この値 | `"defaultMaxStockMultiplier": 4.0` |
| ★ `price.globalMultiplier` | `1.0` | 0.01〜100 | すべての価格に掛ける倍率。既存の市場の価格もすぐ変わる | `"globalMultiplier": 2.0`（全部2倍） |

## 回復（recovery）

タブ：回復

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `recovery.halfLifeDays` | `2.0` | 0.05〜100 | 相場のずれがゲーム内何日で半分元に戻るか | `"halfLifeDays": 1.0` |
| ★ `recovery.restockMultiplier` | `1.0` | 0〜100 | 在庫の補充・消費の速さの全体倍率 | `"restockMultiplier": 2.0` |
| ★ `recovery.clock` | `"GAME_TIME"` | "GAME_TIME" / "DAY_TIME" | GAME_TIME：寝ても回復は進まない／DAY_TIME：寝て飛ばした時間も数える | `"clock": "DAY_TIME"` |
| `recovery.consumableMultiplier` | `1.0` | 0〜10 | 消耗品（食料・松明・原木など）が在庫過多の時に1日に使われる量＝目標在庫×この値。1.0 なら1日で目標に戻る | `"consumableMultiplier": 0.5`（2日で戻る） |
| `recovery.consumableHalfLifeDays` | `1.0` | 0.05〜100 | 消耗品の相場の半減期（日） | `"consumableHalfLifeDays": 0.5` |

## 消耗品（consumables）

タブ：商品 →「追加の商品と消耗品」

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| `consumables.add` | `[]` | アイテムIDの一覧 | タグ `#ak_trade_expansion:consumables` に無くても消耗品として扱うアイテム。`/aktradeex consumable add` や設定画面の「追加の商品と消耗品」でも追加できる | `"add": ["minecraft:white_wool", "minecraft:string"]` |
| `consumables.remove` | `[]` | アイテムIDの一覧 | タグや `add` にあっても消耗品として扱わないアイテム。`/aktradeex consumable remove` でも指定できる | `"remove": ["minecraft:cobblestone"]` |

## 商品ごとの値（goods）

タブ：商品 →「追加の商品と消耗品」（追加した商品）。値の上書きは設定ファイルか `/aktradeex goods set`

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| `goods` | `{}` | 商品ID → 値 | 商品定義（データパック）の値を商品ごとに上書きする。書ける項目は `base_price`（基準価格）・`elasticity`（弾力性）・`target_stock`（目標在庫）・`max_stock`（在庫上限）・`restock_per_day`（補充速度）・`consume_per_day`（消費量）・`half_life_days`（相場の半減期）・`spread`（スプレッド）・`buy`・`sell`。`buy` と `sell` を両方 `false` にするとその商品を扱わなくなる。名前空間を省くと `ak_trade_expansion:`。`/aktradeex goods set` でも変更できる。データパックに無い商品IDに `item`（アイテムID）と `base_price` を書くと**商品を追加**する（設定画面の「追加の商品と消耗品」でアイコンから追加できる） | `"goods": { "dandelion": { "base_price": 5 }, "melon": { "item": "minecraft:melon", "base_price": 12 } }` |

## 距離（distance）

タブ：距離

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| `distance.mergeRadius` | `64` | 8〜512 | この距離（ブロック）以内の交易所は同じ市場になる | `"mergeRadius": 96` |
| `distance.nearRadius` | `128` | mergeRadius〜100000 | この距離以内の市場は相場が100%連動する | `"nearRadius": 256` |
| ★ `distance.farRadius` | `1536` | nearRadius+1〜100000 | この距離より遠い市場には相場の変化が伝わらない | `"farRadius": 3000` |
| `distance.falloffExponent` | `2.0` | 0.5〜5 | 距離による影響の減り方。1＝直線、2＝近場を出た直後に大きく下がる | `"falloffExponent": 1.0` |
| ★ `distance.linkNetherToOverworld` | `true` | true / false | ネザー座標×8 をオーバーワールド座標とみなして、近くの市場どうしの相場を連動させる（両方で扱う商品だけ）。OFF でネザーは独立 | `"linkNetherToOverworld": false` |
| ★ `distance.minNewMarketDistance` | `256` | 0〜10000 | クラフトした交易所で新しい市場を作れるのは、既存の市場からこの距離以上離れた場所だけ | `"minNewMarketDistance": 128` |

## 交易路（route）

タブ：距離

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `route.enabled` | `true` | true / false | 道標でつないだ交易路を使う。OFF にすると道標は置けるが何もつながらない | `"enabled": false` |
| `route.signpostSpacing` | `64` | 16〜256 | この距離（ブロック、水平）以内の道標どうしが1本の道になる | `"signpostSpacing": 96` |
| `route.roadWeight` | `0.5` | 0〜1 | 交易路でつながった市場に、少なくとも伝わる相場の変化の割合 | `"roadWeight": 0.8` |
| `route.maxRoutesPerMarket` | `4` | 0〜16 | 1つの市場が持てる交易路の数（鉄道を先に、短い交易路から残る。0 で交易路なし） | `"maxRoutesPerMarket": 2` |
| `route.signpostHintRange` | `128` | 0〜1024 | 道標を手に持った時、この距離（ブロック、水平）以内に道標があれば、いちばん近い道標までの距離を出す。0 で出さない | `"signpostHintRange": 256` |
| `route.railWeight` | `0.85` | 0〜1 | 鉄道でつながった市場に、少なくとも伝わる相場の変化の割合 | `"railWeight": 1.0` |
| `route.railFadeDays` | `14` | 0〜365 | 最後にトロッコが走ってから、鉄道が弱まり始めるまでの日数 | `"railFadeDays": 7` |
| `route.railExpireDays` | `30` | 1〜365 | 最後にトロッコが走ってから、鉄道が無くなるまでの日数 | `"railExpireDays": 60` |
| `route.railMinSpeed` | `2.0` | 0〜8 | 駅から駅まで、平均してこの速さ（ブロック／秒）以上で走った時だけ鉄道にする。0 で速さを見ない | `"railMinSpeed": 0` |
| `route.railBuilder` | `true` | true / false | 駅の「線路を引く」を使う | `"railBuilder": false` |
| `route.railBuildSpeed` | `4` | 1〜20 | 「線路を引く」で1秒に敷く線路の数 | `"railBuildSpeed": 10` |
| `route.railBuildMaxDistance` | `3000` | 100〜20000 | 「線路を引く」の行き先に選べる駅までの距離（ブロック、直線） | `"railBuildMaxDistance": 5000` |

## 送り状と乗合馬車（freight）

タブ：距離

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| `freight.waybill` | `true` | true / false | 送り状を入れたチェスト付きトロッコが、駅で荷箱を届け、送り状の行き先の市場で品を売る | `"waybill": false` |
| `freight.sellFee` | `0.05` | 0〜0.5 | 送り状のトロッコが品を売った時に、代金から引く割合 | `"sellFee": 0.1` |
| ★ `freight.coach` | `true` | true / false | 駅のブロックの右クリックで乗合馬車を使える | `"coach": false` |
| ★ `freight.coachBaseFare` | `20` | 0〜1,000,000 | 乗合馬車の1回ごとの運賃（c） | `"coachBaseFare": 50` |
| `freight.coachFarePer100Blocks` | `10` | 0〜10,000 | 市場の中心どうしの距離 100 ブロックごとに足す運賃（c） | `"coachFarePer100Blocks": 20` |
| `freight.coachRailMultiplier` | `0.5` | 0〜1 | 鉄道でつながった市場へ行く時の、距離の運賃の倍率 | `"coachRailMultiplier": 1.0` |
| `freight.coachCargoRate` | `0.05` | 0〜1 | 持っている商品の値段のうち、運賃に足す割合（不死のトーテムは1個まで数えない） | `"coachCargoRate": 0.25` |
| `freight.coachCooldownSeconds` | `10` | 0〜3600 | 乗ってから次に乗れるまでの秒数 | `"coachCooldownSeconds": 60` |

## 市場（market）

タブ：市場

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `market.minGoods` | `10` | 1〜100 | レベル1の市場が扱う商品数（`market.staples` の品は別） | `"minGoods": 8` |
| ★ `market.maxGoods` | `20` | minGoods〜100 | レベル5の市場が扱う商品数（`market.staples` の品は別） | `"maxGoods": 30` |
| `market.levelThresholds` | `[5, 10, 20, 40]` | 昇順の整数4つ | レベル2〜5になるベッドの数（オーバーワールド） | `"levelThresholds": [3, 8, 15, 30]` |
| `market.villagerThresholds` | `[3, 6, 12, 24]` | 昇順の整数4つ | レベル2〜5になる村人の人数（ネザー・エンド。`levelUsesVillagers` が ON ならオーバーワールドでも） | `"villagerThresholds": [2, 4, 8, 16]` |
| `market.levelUsesVillagers` | `true` | true / false | オーバーワールドのレベルを、ベッドで測ったレベルと村人で測ったレベルの低い方にする。OFF にするとベッドの数だけで測る | `"levelUsesVillagers": false` |
| `market.levelRadius` | `64` | 16〜256 | ベッド・村人を数える水平半径 | `"levelRadius": 96` |
| `market.levelCheckIntervalDays` | `1.0` | 0〜100 | 画面を開いた時、前回からこの日数以上たっていればレベルを測り直す | `"levelCheckIntervalDays": 0.5` |
| ★ `market.shrinkOnLevelDown` | `true` | true / false | レベルが下がった時に品揃えを減らす（外した商品はレベルが戻ると元の値段・在庫で戻る）。OFF にするとレベルは最高到達値のまま | `"shrinkOnLevelDown": false` |
| `market.specialGoods` | `[1, 1, 2, 2, 2]` | 0〜10 の整数5つ | レベル1〜5の市場に毎日並ぶ「本日の掘り出し物」の数。0 で並ばない | `"specialGoods": [0, 1, 1, 2, 3]` |
| `market.specialPriceMultiplier` | `1.2` | 0.5〜5 | 掘り出し物の基準価格に掛ける倍率 | `"specialPriceMultiplier": 1.5` |
| `market.specialStockRatio` | `0.5` | 0.01〜1 | 掘り出し物の最初の在庫（目標在庫に対する割合、最低1個） | `"specialStockRatio": 0.25` |
| `market.specialUseGrade` | `true` | true / false | 掘り出し物を市場の規模に見合う商品（ふだん並び始めるレベルが、その市場のレベル以下の品）から選ぶ | `"specialUseGrade": false` |
| `market.specialPriceExponent` | `0.3` | 0〜2 | 高い品の掘り出し物への出にくさ。大きいほど出にくい（0.5 なら値段が4倍の品は半分の確率）。0 でどの品も同じ確率 | `"specialPriceExponent": 0.5` |
| ★ `market.newMarketRequires` | `"BEDS_AND_VILLAGERS"` | `"VILLAGE"` / `"BEDS"` / `"VILLAGERS"` / `"BEDS_AND_VILLAGERS"` | クラフトした交易所で新しい市場を作れる場所。1 VILLAGE＝村の構造物の中だけ、2 BEDS＝ベッドが一定数以上、3 VILLAGERS＝村人が一定数以上、4 BEDS_AND_VILLAGERS＝村人が一定数以上かつベッドが一定数以上で、ベッド≧村人（ベッドが `newMarketEnoughBeds` 個以上ならベッド＜村人でもよい）。既存の市場に加わる時と村の屋台には関係しない。ネザー・エンドではベッドの条件を外す | `"newMarketRequires": "VILLAGE"` |
| `market.newMarketMinBeds` | `3` | 0〜1000 | 新しい市場に必要なベッドの数（規模を測る半径の中） | `"newMarketMinBeds": 5` |
| `market.newMarketMinVillagers` | `3` | 0〜1000 | 新しい市場に必要な村人の数（規模を測る半径の中） | `"newMarketMinVillagers": 1` |
| `market.newMarketEnoughBeds` | `5` | 0〜1000 | 条件が `BEDS_AND_VILLAGERS` の時、ベッドがこの数以上あれば村人の方が多くても新しい市場を作れる。0 にすると常に「ベッド≧村人」が必要 | `"newMarketEnoughBeds": 8` |
| `market.excludedDimensions` | `["ak_spare_earth:resource", "ak_spare_earth:resource_nether", "ak_spare_earth:resource_end"]` | 次元の ID のリスト | 市場を作らない次元（設定ファイルだけで直せます）。既定は AK Spare Earth の作り直される世界。ここの交易所と商人は取引しません | `"excludedDimensions": []` |
| `market.staples` | `["ak_trade_expansion:iron_ingot", "ak_trade_expansion:gold_ingot", "ak_trade_expansion:leather"]` | 商品 ID のリスト | どの市場でも必ず扱う品（設定ファイルだけで直せます）。抽選で並ぶ品のほかに足されます。空の `[]` で無し | `"staples": ["iron_ingot", "coal"]` |
| ★ `market.renamePermission` | `"NAMER_OR_OP"` | "ANYONE" / "NAMER_OR_OP" / "OP_ONLY" | 市場名を変えられる人。NAMER_OR_OP＝名付けた人と管理者（名前の無い市場は誰でも） | `"renamePermission": "OP_ONLY"` |

## 財布（wallet）

タブ：財布

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `wallet.capacity` | `20000` | 1000〜1,000,000,000 | 財布1つに入る金額（c） | `"capacity": 50000` |
| ★ `wallet.autoCollect` | `true` | true / false | 財布を持っている間、拾ったコインを自動で財布に入れる | `"autoCollect": false` |

## 商人の手帳（notebook）

タブ：商人の手帳

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `notebook.dailyReport` | `true` | true / false | 朝（日が昇った時・寝て起きた時）に、前の日の売上・利益・いちばん儲かった品・雇い人の稼ぎをチャットで知らせる。各プレイヤーは商人の手帳で止められる | `"dailyReport": false` |
| `notebook.keepDays` | `7` | 1〜30 | 商人の手帳に残す日数。何日か遊ばなかった後の日報も、この日数までをまとめる | `"keepDays": 14` |
| `notebook.priceNotes` | `16` | 0〜64 | 商人の手帳の価格メモに残す市場の数（最近交易画面を開いた順）。0 で書き留めない | `"priceNotes": 32` |

## 商人の位と名産品（merchant）

タブ：商人の手帳

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `merchant.ranks` | `true` | true / false | 商人の位と、位ごとの特典。OFF にすると全員が見習い扱いで特典もない（数は記録し続ける） | `"ranks": false` |
| ★ `merchant.rankRequirementMultiplier` | `1.0` | 0.01〜100 | 位の条件（取引高・依頼・市場・図鑑）すべてに掛ける倍率 | `"rankRequirementMultiplier": 2.0` |
| `merchant.cargoRewardBonus` | `0.1` | 0〜10 | 行商人から：荷箱を届けた報酬に足す割合 | `"cargoRewardBonus": 0.2` |
| `merchant.extraStaff` | `1` | 0〜50 | 商人から：雇い人の上限（`staff.maxPerPlayer`）に足す人数 | `"extraStaff": 2` |
| `merchant.requestRewardBonus` | `0.1` | 0〜10 | 豪商から：納品依頼の報酬に足す割合 | `"requestRewardBonus": 0.2` |
| `merchant.interestCapMultiplier` | `1.5` | 1〜100 | 大商人：銀行の利息がつく残高の上限の倍率 | `"interestCapMultiplier": 2.0` |
| `merchant.specialtyBonusPer1000` | `0.3` | 0〜10 | 名産品を産地の市場から 1,000 ブロック離れた市場で売る時に、値段に足す割合 | `"specialtyBonusPer1000": 0.5` |
| `merchant.specialtyMaxMultiplier` | `2.0` | 1〜10 | 名産品の距離による値段の倍率の上限 | `"specialtyMaxMultiplier": 3.0` |
| `merchant.specialtyOtherDimensionMultiplier` | `2.5` | 1〜10 | ネザー・エンドの名産品をオーバーワールドの市場で売る時の値段の倍率（距離によらない） | `"specialtyOtherDimensionMultiplier": 3.0` |

## 銀行（bank）

タブ：銀行

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `bank.minMarketLevel` | `3` | 1〜5 | このレベル以上の市場の交易画面に銀行タブが出る | `"minMarketLevel": 1`（どの市場でも銀行） |
| ★ `bank.interestRatePerDay` | `0.0003` | 0〜0.01 | 預金の利率（ゲーム内1日あたり、毎日複利。0.0003 で 0.03%、10日で約 0.3%）。0 で利息なし | `"interestRatePerDay": 0.001` |
| ★ `bank.interestMaxBalance` | `100000` | 0〜1,000,000,000,000 | 利息が付く残高の上限（超えた分には付かない）。0 で上限なし | `"interestMaxBalance": 1000000` |
| `bank.ancientCoinPrice` | `40` | 0〜1,000,000 | 銀行タブで古い金貨を1枚この値（c）で引き取り、口座に入れる。何枚でも値段は変わらない（0 で引き取らない） |
| `bank.cardFee` | `100` | 0〜1,000,000 | カード発行・再発行の手数料（c、口座から） | `"cardFee": 0` |
| `bank.cardTransactionFee` | `0.0` | 0〜0.1 | カードで買う時、1回ごとに代金に上乗せする手数料の割合 | `"cardTransactionFee": 0.01`（1%） |

## 宝くじ（lottery）

タブ：銀行

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `lottery.enabled` | `true` | true / false | 銀行タブで宝くじ（定期くじとスクラッチ）を買える。OFF でも、持っている券の引き換えとスクラッチは使える | `"enabled": false` |
| `lottery.ticketPrice` | `100` | 1〜1,000,000 | 定期くじ1枚の値段（c）。2等・3等の賞金と1等の積み立てもこれに比例する | `"ticketPrice": 1000` |
| `lottery.scratchPrice` | `100` | 1〜1,000,000 | スクラッチ1枚の値段（c）。賞金もこれに比例する | `"scratchPrice": 500` |
| `lottery.payoutRate` | `0.5` | 0.05〜1 | 売上のうち賞金に回す割合（0.5 で 50%）。残りは消える | `"payoutRate": 0.8` |
| `lottery.drawIntervalDays` | `7` | 1〜100 | 定期くじの抽選の間隔（日）。抽選は朝 | `"drawIntervalDays": 3` |
| `lottery.jackpotSeed` | `10000` | 0〜100,000,000 | 定期くじの1等の賞金の最初の額（c）。1等が出た後もここから積み直す | `"jackpotSeed": 50000` |

## 商会の株（stocks）

タブ：銀行

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `stocks.enabled` | `true` | true / false | 銀行タブで商会の株を買える（`rivals.enabled` が ON の時だけ）。OFF でも、持っている株は売れる | `"enabled": false` |
| `stocks.initialPrice` | `100` | 1〜1,000,000 | 株価の基準（c）。株価はこの 0.1〜10 倍の間で動く | `"initialPrice": 1000` |
| `stocks.tradeFee` | `0.01` | 0〜0.5 | 株を買う時と売る時の手数料の割合（0.01 で 1%、切り上げ） | `"tradeFee": 0.05` |
| `stocks.maxSharesPerGuild` | `100` | 1〜100,000 | 1人が1つの商会について持てる株の数 | `"maxSharesPerGuild": 1000` |
| `stocks.campaignSensitivity` | `1.0` | 0〜10 | 商会の動きの成否で株価がどれだけ動くか（0 で動かない） | `"campaignSensitivity": 2.0` |
| `stocks.maxCampaignMove` | `0.15` | 0〜2 | 1つの動きの成否の点数の上限（株価の対数で。0.15 なら約 1.16 倍・0.86 倍まで） | `"maxCampaignMove": 0.3` |
| ★ `stocks.dailyVolatility` | `0.03` | 0〜0.5 | 株価が毎日でたらめに動く大きさ（株価の対数で。0.03 なら1日に約 3%） | `"dailyVolatility": 0` |
| `stocks.eventSensitivity` | `1.0` | 0〜10 | 市場イベントが株価をどれだけ動かすか（イベントの定義の `stocks` に掛ける。0 で動かない） | `"eventSensitivity": 2.0` |
| `stocks.volumeSensitivity` | `0.05` | 0〜1 | 商会の品がふだんより多く・少なく売り買いされた日に、株価が動く最大の大きさ（株価の対数で。0.05 なら1日に約 5% まで。0 で動かない） | `"volumeSensitivity": 0` |
| `stocks.dividendRate` | `0.01` | 0〜0.5 | 配当の日に、持っている株の実力（株価が戻っていく先）のこの割合が口座に入る（0.01 で 1%。0 で配当なし）。手数料の2倍より小さくしておくと、配当の直前だけ買うと損になる | `"dividendRate": 0` |
| `stocks.dividendDays` | `7` | 1〜100 | 配当と配当の間の日数 | `"dividendDays": 14` |

## 村の住人（residents）

タブ：村の発展

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `residents.enabled` | `true` | true / false | 宿屋・品不足で村にやって来た村人に名前を付け、近くのプレイヤーに誰が来たかを知らせる（OFF なら引っ越しもしない） | `"enabled": false` |
| `residents.moving` | `true` | true / false | 名前の付いた住人（取引をしていない人）が、近くのにぎやかな村へ引っ越す | `"moving": false` |
| `residents.moveChancePerDay` | `0.25` | 0〜1 | 1日に、世界のどこかで住人が1人引っ越す確率 | `"moveChancePerDay": 0.5` |
| `residents.moveRadius` | `512` | 64〜10,000 | 引っ越し先の市場までの最大の距離（市場の中心どうし、ブロック） | `"moveRadius": 1024` |
| `residents.friendship` | `true` | true / false | なじみの村人：住人に好きな品を渡して仲良くなれる（OFF ならしゃがんで右クリックも今までどおり） | `"friendship": false` |
| `residents.giftPoints` | `10` | 0〜100 | 好きな品を1回渡した時・頼みごとを届けた時に深まる仲の点（10・30・60 点で段階が上がる） | `"giftPoints": 20` |
| `residents.friendshipHalfLifeDays` | `30` | 0〜1000 | 仲の点が半分に減る日数（0 で減らない） | `"friendshipHalfLifeDays": 0` |
| `residents.tradeDiscountPerLevel` | `0.05` | 0〜0.3 | 仲の段階1つにつき、その住人との取引が安くなる割合 | `"tradeDiscountPerLevel": 0.1` |
| `residents.stallBonusPerLevel` | `0.01` | 0〜0.1 | 仲の段階1つにつき、その住人の村の屋台で評判の値引きに足す割合 | `"stallBonusPerLevel": 0.02` |

## 開拓地（settlement）

タブ：村の発展

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `settlement.enabled` | `true` | true / false | 「開拓の許可状」で、村人のいない場所に開拓地を作れる（`market.newMarketRequires` が `VILLAGE` の時は作れない。OFF でも今ある開拓地は残り、旅の人だけ来なくなる） | `"enabled": false` |
| `settlement.goods` | `5` | 1〜100 | 開拓地に並ぶ商品の数（本当の市場になると、ふつうの数に増える） | `"goods": 8` |
| `settlement.settlerChancePerDay` | `0.5` | 0〜1 | 空いたベッドがある開拓地に、1日に旅の人が1人来る確率 | `"settlerChancePerDay": 1` |
| `settlement.settlerChancePerFacility` | `0.15` | 0〜1 | 完成した建物1つごとに、旅の人が来る確率に足す分 | `"settlerChancePerFacility": 0.3` |
| `settlement.abandonDays` | `30` | 0〜10,000 | 住人も建物もなく、この日数だれも屋台を使わなかった開拓地はなくなる（0 でなくならない） | `"abandonDays": 0` |
| `settlement.growReputation` | `100` | 0〜10,000 | 開拓地が本当の市場になった時に、作った人がもらう評判の点 | `"growReputation": 200` |

## 自分の店（shop）

タブ：取引

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `shop.enabled` | `true` | true / false | 店の棚を使えるようにし、村人の客が買いに来る（OFF でも棚は開けて、品と売上はそのまま） | `"enabled": false` |
| ★ `shop.dailyBudget` | `100` | 0〜1,000,000 | 相場の値段の品1枠に、客が1日に使う額（c、レベル2の市場）。安い品はたくさん、高い品は少し売れる | `"dailyBudget": 200` |
| `shop.feeRate` | `0.05` | 0〜0.9 | 売れた額のうち手数料として引かれる割合（引いた分は消える） | `"feeRate": 0` |
| `shop.maxPriceRatio` | `1.5` | 1.05〜10 | 相場のこの倍率以上の値段だと、村人の客は買わない | `"maxPriceRatio": 2.0` |

## 取引（trade）

タブ：取引

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `trade.maxDistance` | `8` | 2〜32 | 交易所（商人）からこの距離以内でないと取引できない | `"maxDistance": 12` |
| ★ `trade.acceptDamaged` | `false` | true / false | 耐久が減った品を残り耐久の割合で安く買い取る（商品定義の `accept_damaged` が優先） | `"acceptDamaged": true` |
| `trade.priceTolerance` | `0.0` | 0〜0.2 | 確定時の価格がプレビューからこの割合以上ずれたら中止する。0 なら1cでも違えば中止 | `"priceTolerance": 0.05` |
| ★ `trade.maxPerTransaction` | `64` | 1〜2304 | 1回の取引で選べる最大の数量 | `"maxPerTransaction": 128` |
| `trade.allowShiftAll` | `true` | true / false | Shift＋確定で、できる最大の数量（最大2,304）までまとめて取引する | `"allowShiftAll": false` |
| `trade.showPlacementHint` | `true` | true / false | 交易所を手に持っている間、置いた時の結果（市場に加わる／新しい市場ができる／置けない理由）を画面下に出す | `"showPlacementHint": false` |
| `trade.bulkDiscounts` | 16個以上 5%、64個以上 10% | 個数 2〜2304、割引率 0〜0.5 | まとめ買い割引の段階（購入だけ）。売り戻して儲からないよう、商品ごとに割引率の上限が自動で付く。`[]` で割引なし | `"bulkDiscounts": [{"minQuantity": 32, "rate": 0.05}, {"minQuantity": 128, "rate": 0.15}]` |
| ★ `trade.allowCreative` | `false` | true / false | クリエイティブモードでの取引・銀行・両替を許可する | `"allowCreative": true`（テスト用） |

## 村の屋台（worldgen）

タブ：その他

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `worldgen.spawnStallsInVillages` | `true` | true / false | 新しく生成される村に屋台の建物を建てる。反映はサーバー（ワールド）の再起動後 | `"spawnStallsInVillages": false` |
| ★ `worldgen.protectNaturalStalls` | `false` | true / false | 村の交易所をサバイバルで壊せなくする | `"protectNaturalStalls": true` |
| `worldgen.spawnTraderNpc` | `true` | true / false | 村の屋台の建物に商人NPCを置く | `"spawnTraderNpc": false` |

## 商人（trader）

タブ：掲示板・依頼・需要

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| `trader.spawnOnOpen` | `true` | true / false | 交易所を開いた時、紐付いた商人がいなければ交易所の前に出す | `"spawnOnOpen": false` |

## 掲示板（board）

タブ：掲示板・依頼・需要

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `board.radius` | `512` | 64〜4096 | 掲示板に載せる市場の水平距離 | `"radius": 1024` |
| `board.dealThreshold` | `0.1` | 0.01〜1 | 掲示板で、今いる市場よりこの割合以上安く買える・高く売れる品をお買い得として表示する（0.1＝10%） | `"dealThreshold": 0.2` |
| `board.maxMarkets` | `20` | 1〜100 | 掲示板に載せる市場の最大数（近い順） | `"maxMarkets": 10` |

## 依頼（quest）

タブ：掲示板・依頼・需要

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `quest.maxPerMarket` | `3` | 0〜10 | 1つの市場に同時に出る依頼の最大数。0 で依頼なし | `"maxPerMarket": 5` |
| `quest.refreshDays` | `1.0` | 0.1〜30 | この日数ごとに空いた枠へ新しい依頼が出る | `"refreshDays": 0.5` |
| ★ `quest.durationDays` | `3.0` | 0.5〜30 | 依頼の期限（ゲーム内日） | `"durationDays": 5.0` |
| `quest.rewardMultipliers` | `[1.2, 1.5, 2.0]` | 各 0.1〜10（3つ） | ★1〜★3 の報酬倍率（報酬＝基準価格×数量×倍率） | `"rewardMultipliers": [1.1, 1.3, 1.6]` |
| `quest.difficultyThresholds` | `[200, 1000]` | 昇順の整数2つ | ★2・★3 になる依頼の金額（c） | `"difficultyThresholds": [300, 1500]` |
| ★ `quest.transportPerMarket` | `1` | 0〜5 | 1つの市場に出る輸送依頼の最大数（普通の依頼とは別）。0 で輸送依頼なし | `"transportPerMarket": 2` |
| `quest.transportMinDistance` | `300` | 0〜100000 | 届け先の市場までの最短距離（ブロック） | `"transportMinDistance": 500` |
| `quest.transportMaxDistance` | `2000` | 0〜100000 | 届け先の市場までの最長距離（ブロック。ネザーは座標×8） | `"transportMaxDistance": 4000` |
| `quest.transportBaseMultiplier` | `0.2` | 0〜10 | 輸送依頼の報酬倍率の基本（報酬＝品の値段×倍率。保証金は別に戻る） | `"transportBaseMultiplier": 0.5` |
| `quest.transportPerThousandBlocks` | `0.8` | 0〜10 | 距離1000ブロックごとに報酬倍率へ足す値 | `"transportPerThousandBlocks": 1.0` |
| `quest.transportMaxMultiplier` | `2.0` | 0〜10 | 輸送依頼の報酬倍率の上限 | `"transportMaxMultiplier": 3.0` |
| ★ `quest.transportAmbushes` | `1` | 0〜10 | 荷箱を運ぶ途中で略奪者が襲う回数（道のりに等しく散らす。0 で襲わない） | `"transportAmbushes": 2` |
| `quest.transportAmbushRaiders` | `3` | 1〜10 | 荷箱を狙う1回の略奪者の数 | `"transportAmbushRaiders": 5` |
| `quest.transportAmbushReward` | `0.25` | 0〜5 | 襲撃1回につき輸送依頼の報酬が増える割合（0.25 で +25%） | `"transportAmbushReward": 0.5` |

## 冒険（adventure）

タブ：掲示板・依頼・需要（依頼の設定の後）。構造物のリスト（`exploreStructures`・`bountyStructures`・`frontierStructures`・`expeditionStructures`）は設定ファイルで直す。設計書 AB章

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `adventure.requests` | `true` | true / false | 市場が討伐の懸賞と探検の依頼を出す | `"requests": false` |
| `adventure.requestsPerMarket` | `1` | 0〜10 | 1つの市場が出す冒険の依頼の数。普通の依頼（`quest.maxPerMarket`）・輸送依頼とは別に数える。0 で出さない | `"requestsPerMarket": 2` |
| `adventure.requestChance` | `0.6` | 0〜1 | 依頼を入れ替える時（`quest.refreshDays` ごと）に、空いた冒険の依頼の枠が埋まる確率 | `"requestChance": 1.0` |
| `adventure.bountyShare` | `0.4` | 0〜1 | 冒険の依頼のうち討伐の懸賞になる割合（残りは探検）。どちらかの構造物がその次元に無ければ、もう片方になる | `"bountyShare": 0.5` |
| `adventure.durationDays` | `5.0` | 0.25〜100 | 冒険の依頼の期限（ゲーム内の日数） | `"durationDays": 7` |
| `adventure.searchesPerDay` | `8` | 0〜1000 | サーバー全体で1日（市場の時計）に構造物を探す回数の上限。探す処理は重いので回数を抑える。0 で冒険の依頼を出さない | `"searchesPerDay": 4` |
| `adventure.searchRadiusChunks` | `50` | 4〜200 | 構造物を探す広さ。チャンク数ではなく、その構造物の配置間隔（種類により約20〜80チャンク）いくつ分まで探すか（見つかった所でやめる） | `"searchRadiusChunks": 80` |
| `adventure.minDistance` | `150` | 0〜3000 | これより市場に近い構造物は目的地にしない（ブロック） | `"minDistance": 300` |
| `adventure.maxDistance` | `3000` | 500〜30000 | これより市場から遠い構造物は、冒険の依頼と地図屋の地図の目的地にしない（ブロック） | `"maxDistance": 5000` |
| `adventure.exploreStructures` | 砂漠のピラミッドなど14種類 | 構造物の ID のリスト | 探検の依頼の目的地にする構造物。市場と同じ次元で生成されるものだけを使う。既定：`desert_pyramid`・`jungle_pyramid`・`igloo`・`swamp_hut`・`shipwreck`・`ocean_ruin_cold`・`ocean_ruin_warm`・`trail_ruins`・`trial_chambers`・`ancient_city`・`monument`・`mansion`（以上オーバーワールド）・`fortress`・`bastion_remnant`（ネザー）。名前空間を省くと `minecraft` | `"exploreStructures": ["minecraft:ancient_city"]` |
| `adventure.bountyStructures` | `["minecraft:pillager_outpost"]` | 構造物の ID のリスト | 討伐の懸賞の目的地にする構造物 | `"bountyStructures": []`（懸賞を出さない） |
| `adventure.bountyKills` | `5` | 1〜100 | 懸賞を果たすのに、目的地の近くで倒す略奪者（襲撃者の仲間：ピリジャー・ヴィンディケーター・エヴォーカー・ラヴェジャー・ウィッチなど）の数 | `"bountyKills": 10` |
| `adventure.bountyRadius` | `80` | 16〜512 | 目的地からこの範囲（ブロック、水平）で倒した略奪者を数える | `"bountyRadius": 64` |
| `adventure.exploreReward` | `150` | 0〜1,000,000 | 探検の依頼の報酬のもと（c）。報酬 = もと ×（1 ＋ `rewardPerThousandBlocks` × 距離 ÷ 1000、上限 `rewardMaxMultiplier`） | `"exploreReward": 300` |
| `adventure.bountyReward` | `250` | 0〜1,000,000 | 討伐の懸賞の報酬のもと（c） | `"bountyReward": 400` |
| `adventure.rewardPerThousandBlocks` | `1.0` | 0〜10 | 目的地までの距離 1000 ブロックごとに報酬に足す倍率 | `"rewardPerThousandBlocks": 0.5` |
| `adventure.rewardMaxMultiplier` | `3.0` | 1〜20 | 距離で増える報酬の倍率の上限 | `"rewardMaxMultiplier": 2.0` |
| `adventure.raidReward` | `300` | 0〜1,000,000 | 市場の近くで襲撃に勝った人（村の英雄）それぞれがもらうお礼のコイン（c）。0 で出さない | `"raidReward": 0` |
| `adventure.raidReputation` | `100` | 0〜100,000 | 襲撃に勝った時に、その市場で上がる評判のポイント | `"raidReputation": 200` |
| `adventure.raidDevelopment` | `300` | 0〜1,000,000 | 襲撃に勝った時に、その市場に入る発展度のポイント（村の発展が有効な時） | `"raidDevelopment": 0` |
| ★ `adventure.discovery` | `true` | true / false | 村の屋台を初めて使って市場ができた時、その人を発見者にして報酬を出す（クラフトした屋台では出ない） | `"discovery": false` |
| `adventure.discoveryReward` | `100` | 0〜1,000,000 | 村を見つけた報酬のもと（c） | `"discoveryReward": 200` |
| `adventure.discoveryPerThousandBlocks` | `100` | 0〜1,000,000 | いちばん近いほかの市場から 1000 ブロック離れるごとに足す報酬（c） | `"discoveryPerThousandBlocks": 200` |
| `adventure.discoveryMaxReward` | `600` | 0〜1,000,000 | 村を見つけた報酬の上限（c）。その次元にほかの市場が無い時はこの額 | `"discoveryMaxReward": 1000` |
| `adventure.discoveryReputation` | `50` | 0〜100,000 | 見つけた村の市場で上がる評判のポイント | `"discoveryReputation": 100` |
| ★ `adventure.relief` | `true` | — | 村人が亡くなった村が救援を求め、食料・材木の救援の依頼を出す | `"relief": false`（救援なし） |
| `adventure.reliefDeaths` | `2` | 1〜100 | 1日（ゲーム内）にこの数の村人が市場の近くで亡くなると救援を求める。プレイヤーが倒した村人は数えない | `"reliefDeaths": 4` |
| `adventure.reliefGoods` | `2` | 1〜5 | 1回の救援で求める品の数（品ごとに救援の依頼が1つ） | `"reliefGoods": 1` |
| `adventure.reliefValue` | `1500` | 10〜1,000,000 | 救援の依頼1つの量。基準価格でこの値打ち（c）になる数にする（8〜128個）。128個でもこの半分に届かない安い品は、ほかに品がある限り選ばれない | `"reliefValue": 3000`（多めに求める） |
| `adventure.reliefDays` | `3.0` | 0.25〜100 | 救援を求める日数（ゲーム内日） | `"reliefDays": 5.0` |
| `adventure.reliefCooldownDays` | `7.0` | 0〜1000 | 救援を届けた後、同じ市場がまた救援を求めるまでの日数（ゲーム内日）。`0` で待たない | `"reliefCooldownDays": 3.0` |
| `adventure.reliefRewardRatio` | `1.2` | 0〜10 | 届けた1個の報酬 ＝ その品の基準価格 × この値 | `"reliefRewardRatio": 1.0` |
| `adventure.reliefReputationMultiplier` | `3.0` | 0〜100 | 届けた時に上がる評判を、同じ額を売った時のこの倍にする | `"reliefReputationMultiplier": 5.0` |
| `adventure.reliefDevelopmentRatio` | `1.0` | 0〜100 | 救援の依頼が集まった時の発展度 ＝ 品の値打ち × この値（届けた人に、届けた数の割合で分ける） | `"reliefDevelopmentRatio": 2.0` |
| `adventure.reliefVigor` | `20` | 0〜100 | 救援の依頼が集まった時に戻る村の元気 | `"reliefVigor": 30` |
| `adventure.rumors` | `true` | — | 掲示板に、遠くのまだ取引していない市場の品不足のうわさを出す | `"rumors": false`（うわさなし） |
| `adventure.rumorRadius` | `2000` | 100〜100,000 | この距離（ブロック）までの、掲示板の半径より遠い市場のうわさを出す | `"rumorRadius": 4000` |
| `adventure.rumorCount` | `2` | 0〜5 | 1つの掲示板に出すうわさの数 | `"rumorCount": 3` |
| ★ `adventure.collector` | `true` | — | 市場の依頼に、収集家が商品ではない珍しい品（古い金貨・土器の破片・鍛冶型・レコード）を求める依頼を出す | `"collector": false` |
| `adventure.collectorChance` | `0.2` | 0〜1 | 依頼の空きが収集家の依頼になる確率（1つの市場に同時に1件まで） | `"collectorChance": 0.5` |
| `adventure.collectorValue` | `1.0` | 0.01〜100 | 収集家が求める品の値打ちの倍率。報酬はこの値打ちから決まる | `"collectorValue": 2.0` |
| `adventure.collectorWeeklyItems` | `3` | 0〜5 | 7日ごとに、どの市場の収集家も特に欲しがる品の数。掲示板のニュースに出て、収集家の依頼の半分はこの中から出る（0 で無し） |
| `adventure.collectorWeeklyMultiplier` | `1.5` | 1〜10 | 今週の品を求める収集家の依頼の値打ちの倍率（報酬はこの値打ちから決まる） |
| `adventure.relicShare` | `0.5` | 0〜1 | 探検の依頼のうち、構造物の品（鍛冶型・試練の鍵など）を持ち帰る依頼にする割合（品のある構造物だけ） | `"relicShare": 0` |
| `adventure.relicReward` | `300` | 0〜1,000,000 | 遺跡の品の依頼の報酬のもと（c）。品ごとの倍率を掛け、遠いほど増える | `"relicReward": 500` |
| `adventure.exploreBonusShare` | `0.5` | 0〜10 | 探検の依頼のおまけの品を納めた時の上乗せ（探検の報酬 × この値 × 品ごとの倍率）。0 でおまけを付けない | `"exploreBonusShare": 1.0` |
| ★ `adventure.mapShop` | `true` | — | 地図屋。交易画面の依頼タブで、近くの遺跡（`exploreStructures` の構造物）への地図をコインで売る | `"mapShop": false` |
| `adventure.mapOffers` | `2` | 0〜5 | 1つの市場が1日に売る地図の数（構造物の種類はそれぞれ違う）。0 で売らない | `"mapOffers": 3` |
| `adventure.mapPrice` | `80` | 1〜1,000,000 | 地図の値段（銅貨）。探検の報酬と同じく、遠いほど上がる（`rewardPerThousandBlocks`・`rewardMaxMultiplier`。既定では 80c〜240c） | `"mapPrice": 150` |
| `adventure.mapSearchesPerDay` | `16` | 0〜1000 | 地図屋の品をそろえるために、サーバー全体で1日に構造物を探す回数の上限（冒険の依頼の `searchesPerDay` とは別）。重い時は下げる | `"mapSearchesPerDay": 8` |
| `adventure.frontier` | `true` | — | 危険な構造物の近くの市場を前線の市場にし、食料・松明・矢などの補給品を高く買い取らせる | `"frontier": false` |
| `adventure.frontierStructures` | ネザー要塞など4種類 | 構造物の ID のリスト | 前線の市場にする構造物。既定：`fortress`・`bastion_remnant`（ネザー）・`ancient_city`・`mansion`（オーバーワールド）。名前空間を省くと `minecraft` | `"frontierStructures": ["minecraft:fortress"]` |
| `adventure.frontierRadius` | `160` | 16〜1024 | 市場の中心からこのブロック数以内に構造物があれば前線の市場になる（市場ができた時に1回だけ調べる） | `"frontierRadius": 256` |
| `adventure.frontierMultiplier` | `1.5` | 1〜10 | 前線の市場での補給品の基準価格の倍率（売り買いとも） | `"frontierMultiplier": 2.0` |
| `adventure.frontierExtraGoods` | `2` | 0〜10 | 前線の市場が、ふつうの品の数に加えて扱う補給品の数 | `"frontierExtraGoods": 4` |
| `adventure.museumDevelopment` | `40` | 0〜100,000 | 博物館に新しい品を寄贈した人が、その村に入れる発展度 | `"museumDevelopment": 100` |
| `adventure.museumReputation` | `10` | 0〜1,000 | 博物館に新しい品を寄贈した時に上がる、その市場の評判 | `"museumReputation": 20` |
| `adventure.museumCollectionMultiplier` | `10` | 1〜100 | 博物館の部門（土器の破片・鍛冶型・レコード・古銭と骨董品・そのほかの遺物）の最後の1つを寄贈した時の、発展度と評判の倍率 | `"museumCollectionMultiplier": 5` |
| `adventure.museumFamePerExhibit` | `0.01` | 0〜1 | 博物館の名声：展示1つごとに、その村で上がる評判が増える割合（0.01 で 1%） | `"museumFamePerExhibit": 0.02` |
| `adventure.museumFameMax` | `0.5` | 0〜10 | 博物館の名声で評判の上がり方が増える割合の上限（0.5 で +50%。0 で名声なし） | `"museumFameMax": 0.3` |
| `adventure.haul` | `true` | true/false | 持ち帰りの得意品：ネザーへの門の近くの市場はネザーの品を、博物館のある市場は遺物を、前線の市場はモブの素材を高く売り買いする | `"haul": false` |
| `adventure.haulPortalRadius` | `128` | 0〜512 | 地上の市場の中心からこのブロック数以内に火の付いたネザーへの門があると、ネザーの品が高くなる（0 で門の得意品なし） | `"haulPortalRadius": 64` |
| `adventure.haulNetherMultiplier` | `1.3` | 1〜10 | 門の近くの市場での、ネザーの品の基準価格の倍率（売り買いとも） | `"haulNetherMultiplier": 1.5` |
| `adventure.haulRelicMultiplier` | `1.25` | 1〜10 | 博物館のある市場での、遺物（骨董品を含む）の基準価格の倍率 | `"haulRelicMultiplier": 1.5` |
| `adventure.haulMobMultiplier` | `1.15` | 1〜10 | 前線の市場での、モブの素材の基準価格の倍率 | `"haulMobMultiplier": 1.2` |
| ★ `adventure.escort` | `true` | true / false | 冒険の依頼に、行商人をほかの村まで送り届ける護衛の依頼を混ぜる | `"escort": false` |
| `adventure.escortShare` | `0.3` | 0〜1 | 冒険の依頼のうち護衛の依頼になる割合（行き先の村がある時。無ければ構造物の依頼になる） | `"escortShare": 0.5` |
| `adventure.escortMinDistance` | `160` | 0〜10000 | 護衛の行き先の村までの最も近い距離（ブロック） | `"escortMinDistance": 300` |
| `adventure.escortMaxDistance` | `800` | `escortMinDistance`〜10000 | 護衛の行き先の村までの最も遠い距離（ブロック） | `"escortMaxDistance": 1500` |
| `adventure.escortReward` | `200` | 0〜100000 | 護衛の報酬のもと（c）。探検の依頼と同じく遠いほど増える | `"escortReward": 300` |
| `adventure.escortAmbushes` | `2` | 0〜10 | 道中で略奪者が行商人を襲う回数（道のりに等しく散らす。0 で襲わない） | `"escortAmbushes": 3` |
| `adventure.escortRaiders` | `3` | 1〜10 | 1回の襲撃で出る略奪者の数（ピリジャーとヴィンディケーター） | `"escortRaiders": 5` |
| `adventure.escortDiscount` | `0.5` | 0〜0.9 | 送り届けた行商人が行き先で値引きする割合（0.5 で半額、0 で値引きしない） | `"escortDiscount": 0.3` |
| `adventure.escortStayDays` | `1.0` | 0〜30 | 送り届けた行商人が行き先の村に残る日数（ゲーム内の日数） | `"escortStayDays": 3` |
| `adventure.provenance` | `false` | true / false | 遺跡で見つけた遺物に出土の記録（見つけた場所と日）を付け、遠くの市場で売るとおまけを足す。場所や日が違う品は重ねられなくなる。`false` の間は、付いている記録も持ち物と開いた箱から消える | `"provenance": true` |
| `adventure.provenancePerThousand` | `0.25` | 0〜10 | 出土した場所から 1,000 ブロック離れるごとに増える売値の割合（0.25 で 1,000 ブロック先は 1.25 倍） | `"provenancePerThousand": 0.5` |
| `adventure.provenanceMax` | `1.5` | 1〜10 | 出土の記録による売値の倍率の上限（1 でおまけなし） | `"provenanceMax": 2.0` |
| ★ `adventure.surveyMaps` | `true` | true / false | 製図家のいる市場が、歩いて埋めた地図を、まだ誰も売っていない土地の広さで買い取る（依頼タブ） | `"surveyMaps": false` |
| `adventure.surveyPricePerChunk` | `0.5` | 0〜1000 | 地図に載った新しい土地1チャンクあたりの買い取り値（c）。縮尺0の地図を全部埋めると 64 チャンク | `"surveyPricePerChunk": 1.0` |
| `adventure.surveyMaxPerMap` | `1000` | 0〜1000000 | 地図1枚の買い取り値の上限（c）。縮尺の大きい地図で稼ぎすぎないように | `"surveyMaxPerMap": 500` |
| `adventure.surveyDistancePerThousand` | `0.5` | 0〜10 | 市場から 1,000 ブロック離れるごとに、地図の買い取り値が上がる割合（0.5 で 1,000 ブロック先は 1.5 倍。0 で遠さを見ない） | `"surveyDistancePerThousand": 1.0` |
| `adventure.surveyDistanceMax` | `2.0` | 1〜10 | 遠さによる倍率の上限（1 で遠さを見ない） | `"surveyDistanceMax": 3.0` |
| `adventure.surveyNetherMultiplier` | `3.0` | 0〜100 | ネザーの地図の買い取り値の倍率（0 で買い取らない） | `"surveyNetherMultiplier": 2.0` |
| `adventure.surveyEndMultiplier` | `1.5` | 0〜100 | エンドの地図の買い取り値の倍率（0 で買い取らない） | `"surveyEndMultiplier": 3.0` |
| `adventure.relicProvenance` | `true` | true / false | `adventure.provenance` が `true` の時だけ働く。遺跡の品の依頼とおまけの品は、出土の記録が依頼の遺跡の物（その遺跡で見つけた物）だけを数える。古い金貨・試練の鍵は記録が付かないので記録が無くても数える。`false` で手に入れ方を問わない | `"relicProvenance": false` |
| `adventure.relicProvenanceRadius` | `160` | 16〜10000 | 依頼の目的地からこのブロック数以内で見つけた品を、その遺跡の品として数える | `"relicProvenanceRadius": 256` |
| `adventure.ancientCoins` | `1.0` | 0〜10 | 遺跡のチェストと怪しげな砂・砂利から古い金貨が出る確率の倍率（0 で出ない） | `"ancientCoins": 2.0` |
| `adventure.antiques` | `1.0` | 0〜10 | 遺跡のチェストと怪しげな砂・砂利から骨董品（砂の王の杯など12種）が出る確率の倍率（0 で出ない） | `"antiques": 0.5` |
| `adventure.antiqueAppraisal` | `true` | true / false | 骨董の好きな村（博物館のある村・学びの村）の目利きが、依頼タブで骨董品を買い取る | `"antiqueAppraisal": false` |
| `adventure.antiquePriceMultiplier` | `1.5` | 0〜10 | 目利きの買い取り値（骨董品の基準価格の何倍か） | `"antiquePriceMultiplier": 1.2` |
| `adventure.antiqueSetMultiplier` | `1.5` | 1〜10 | 同じ時代の3品をそろえて売った時に、さらに掛かる倍率 | `"antiqueSetMultiplier": 2.0` |
| `adventure.antiquesPerDay` | `6` | 0〜1000 | 1つの市場の目利きが1日に買い取る骨董品の数（全員の合計） | `"antiquesPerDay": 12` |
| ★ `adventure.expeditions` | `true` | true / false | AK Spare Earth の資源ワールドへの遠征（依頼・発見の報酬・許可証）。その Mod が入っていなければ何も起きない | `"expeditions": false` |
| `adventure.expeditionShare` | `0.25` | 0〜1 | 冒険の依頼のうち、遠征の依頼になる割合 | `"expeditionShare": 0.5` |
| `adventure.expeditionStructures` | 砂漠のピラミッドなど11種類 | 構造物の ID のリスト | 遠征の依頼と発見の報酬の対象にする構造物。既定：`desert_pyramid`・`jungle_pyramid`・`igloo`・`swamp_hut`・`pillager_outpost`・`trial_chambers`・`ancient_city`・`monument`・`mansion`（資源ワールド）・`fortress`・`bastion_remnant`（資源ネザー） | `"expeditionStructures": ["minecraft:ancient_city"]` |
| `adventure.expeditionReward` | `500` | 0〜1000000 | 遠征の依頼の報酬（c）。0 で依頼を出さない | `"expeditionReward": 800` |
| `adventure.expeditionDiscoveryReward` | `100` | 0〜1000000 | その世代で、その種類の構造物を初めて見つけた時の報酬（c、1人1回） | `"expeditionDiscoveryReward": 200` |
| `adventure.expeditionPermitMinutes` | `30` | 0〜1440 | 遠征の許可証1枚で延びる滞在時間（分） | `"expeditionPermitMinutes": 60` |
| `adventure.expeditionThemeEvents` | `true` | true / false | 資源ワールドにテーマ（険しい山・広い大地・遺跡・鉱脈・宝石）が付くと、数日だけ市場の値段が動く。市場イベント（`events.enabled`）が OFF なら動かない | `"expeditionThemeEvents": false` |
| `adventure.expeditionRuinsMultiplier` | `2` | 1〜10 | 「遺跡の世代」で、発見の報酬に掛ける倍率 | `"expeditionRuinsMultiplier": 3` |
| `adventure.expeditionCamp` | `true` | true / false | 資源ワールドの世代ごとに1回、最初に入った人の近くに、屋台と商人のいる遠征の野営地ができる | `"expeditionCamp": false` |
| `adventure.campSupplyMultiplier` | `1.4` | 1〜10 | 野営地で、食料・松明・矢・遠征の許可証・保険証の値段に掛ける倍率 | `"campSupplyMultiplier": 1.2` |
| `adventure.campFindMultiplier` | `0.7` | 0.1〜1 | 野営地で、見つけた物の買い取りの値段に掛ける倍率 | `"campFindMultiplier": 0.9` |
| ★ `adventure.recovery` | `true` | true / false | 資源ワールドで死んだ時、「遠征の保険証」で持ち物を預かり、無い時は市場で頼むと落とした物を回収する。`false` でも、預かっている物は受け取れる | `"recovery": false` |
| `adventure.recoveryBaseFee` | `50` | 0〜1000000 | 回収の手数料のうち、いつもかかる分 | `"recoveryBaseFee": 0` |
| `adventure.recoveryFeeRate` | `0.2` | 0〜10 | 回収した物の値打ち（基準価格の合計）のうち、手数料に足す割合 | `"recoveryFeeRate": 0.1` |
| `adventure.recoveryMaxFee` | `1000` | 0〜1000000 | 死んだ1回分の手数料の上限 | `"recoveryMaxFee": 500` |

## 競り（auction）

タブ：掲示板・依頼・需要（冒険の設定の後）。品のリスト（`items`）は設定ファイルで直す。設計書 AE章

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `auction.enabled` | `true` | true / false | 市場が珍しい品を掲示板の競りに出す（OFF でも、始まっている競りは終わりまで続く） | `"enabled": false` |
| `auction.minLevel` | `2` | 1〜5 | このレベル以上の市場だけが競りを出す | `"minLevel": 3` |
| `auction.chancePerDay` | `0.15` | 0〜1 | 競りの無い市場が1日に競りを出す確率 | `"chancePerDay": 0.3` |
| `auction.durationDays` | `3` | 1〜30 | 競りを出してから締め切りの朝までの日数 | `"durationDays": 5` |
| `auction.startRatio` | `0.5` | 0.01〜10 | 始めの値 ＝ 品の値打ち × この値 | `"startRatio": 0.3` |
| `auction.raise` | `0.1` | 0.01〜1 | 入札は、いちばん高い値をこの割合以上上回る（0.1＝10%） | `"raise": 0.05` |
| `auction.rivalMin` | `0.9` | 0〜10 | 競る商会が値を上げる上限 ＝ 品の値打ち × `rivalMin`〜`rivalMax` のどこか | `"rivalMin": 0.7` |
| `auction.rivalMax` | `1.5` | `rivalMin`〜10 | 同じく上限の倍率の最大 | `"rivalMax": 1.2` |
| `auction.items` | エリトラ 6000 ほか7品 | 文字列のリスト | 競りに出す品と値打ち（c）。`名前空間:アイテム=値打ち`、エンチャントの本は `minecraft:enchanted_book#名前空間:エンチャント=値打ち`（最大のレベル） | `"items": ["minecraft:elytra=8000", "minecraft:enchanted_book#minecraft:mending=2000"]` |

## 品不足（demand）

タブ：掲示板・依頼・需要

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `demand.maxShortages` | `2` | 0〜10 | 1つの市場で同時に品不足になる商品の最大数。0 で無効 | `"maxShortages": 0`（品不足なし） |
| `demand.durationDays` | `3.0` | 0.5〜30 | 品不足の商品を選び直す間隔（ゲーム内日） | `"durationDays": 7.0` |
| `demand.minMultiplier` | `1.5` | 1〜5 | 品不足の商品の基準価格に掛ける倍率の下限 | `"minMultiplier": 1.2` |
| `demand.maxMultiplier` | `2.0` | minMultiplier〜5 | 品不足の商品の基準価格に掛ける倍率の上限 | `"maxMultiplier": 1.5` |
| `demand.fulfillCount` | `16` | 0〜1000 | 品不足の期間のうちにこの数を売ると、その品不足が満たされて終わり、村が育つ。0 で満たせない（元気も下がらない） | `"fulfillCount": 32` |
| `demand.fulfillPointsRatio` | `1.0` | 0〜100 | 品不足を満たした時の発展度（基準価格 × 満たす数 × この値） | `"fulfillPointsRatio": 2.0` |
| `demand.villagersEvery` | `3` | 0〜100 | 品不足をこの回数満たすごとに村人が1人来る（空いたベッドがある時だけ）。0 で来ない | `"villagersEvery": 0`（村人は来ない） |
| `demand.vigorGain` | `10` | 0〜100 | 品不足を満たした時に上がる村の元気 | `"vigorGain": 20` |
| `demand.vigorLoss` | `5` | 0〜100 | 満たされないまま期間が終わった品不足1つにつき下がる元気（その期間に売った割合だけ軽くなる） | `"vigorLoss": 0`（下がらない） |
| `demand.vigorPenalty` | `0.1` | 0〜1 | 元気が50より低い時に発展度を減らす割合（元気0で「1 − この値」倍）。0 で罰なし | `"vigorPenalty": 0` |
| `demand.vigorPerPoint` | `0.05` | 0〜10 | その村での取引と依頼の納品で貯まる発展度1につき上がる元気（1,000c の取引で発展度20）。0 で上がらない | `"vigorPerPoint": 0.1` |
| `demand.vigorRecoverPerDay` | `2` | 0〜100 | 元気が50より低い時、1日に50へ向けて戻る量。0 で戻らない | `"vigorRecoverPerDay": 0`（戻らない） |

## 村の流行（trend）

タブ：掲示板・依頼・需要

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| `trend.durationDays` | `5.0` | 0.5〜60 | 村の流行を選び直す間隔（ゲーム内日。村ごとに日をずらす） | `"durationDays": 10.0` |
| ★ `trend.popularCount` | `1` | 0〜5 | 1つの村で人気になる分野の数 | `"popularCount": 2` |
| `trend.unpopularCount` | `1` | 0〜5 | 1つの村で余り気味になる分野の数（両方 0 で流行なし） | `"unpopularCount": 0` |
| `trend.popularMin` / `trend.popularMax` | `1.15` / `1.30` | 1〜5 | 人気の分野の基準価格に掛ける倍率の範囲 | `"popularMax": 1.5` |
| `trend.unpopularMin` / `trend.unpopularMax` | `0.80` / `0.90` | 0.1〜1 | 余り気味の分野の基準価格に掛ける倍率の範囲 | `"unpopularMin": 0.7` |
| `trend.minGoods` | `2` | 1〜20 | その村がこの数以上の商品を扱う分野だけが流行の候補になる | `"minGoods": 1` |

## 商会（rivals）

タブ：掲示板・依頼・需要

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `rivals.enabled` | `true` | true / false | 商会の動きを使う。OFF にすると新しく始まらず、進んでいる動きも効かない | `"enabled": false` |
| ★ `rivals.chancePerDay` | `0.5` | 0〜1 | ゲーム内1日ごとに新しい動きが始まる確率 | `"chancePerDay": 0.8` |
| `rivals.maxActive` | `3` | 0〜20 | 同時に進む動きの最大数（ワールド全体） | `"maxActive": 5` |
| `rivals.minDays` / `rivals.maxDays` | `2` / `4` | 1〜30 | 1件の動きが続く日数の範囲 | `"maxDays": 7` |
| `rivals.minImpact` / `rivals.maxImpact` | `0.15` / `0.35` | 0〜2 | 最終日に中心の市場の値段がずれる大きさ（0.25 なら 1.25 倍、または 1.25 分の1） | `"maxImpact": 0.5` |
| `rivals.nearRadius` | `128` | 0〜100000 | 中心の市場からこの距離（ブロック）までは、中心と同じだけ効く | `"nearRadius": 256` |
| `rivals.farRadius` | `640` | nearRadius〜100000 | 中心の市場からこの距離（ブロック）より遠い市場には効かない | `"farRadius": 1000` |

## 市場イベント（events）

タブ：掲示板・依頼・需要

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `events.enabled` | `true` | true / false | 市場イベントを使う。OFF にすると新しく起きず、進んでいるイベントも効かない | `"enabled": false` |
| `events.priceUp` | `true` | true / false | 値上がりのイベント（不作・鉱山の事故・山火事など）を起こす。`priceDown` と両方 OFF にすると何も起きない | `"priceUp": false` |
| `events.priceDown` | `true` | true / false | 値下がりのイベント（豊作・新しい鉱脈・大漁）を起こす | `"priceDown": false` |
| `events.forecast` | `true` | true / false | 始まる前の日に、掲示板とチャットで予報を出す | `"forecast": false` |
| ★ `events.notifyChat` | `true` | true / false | 予報と始まりを、中心の市場の近く（`board.radius` 以内）にいる人へチャットで知らせる | `"notifyChat": false` |
| `events.otherDimensions` | `true` | true / false | ネザー・エンドの市場でもイベントを起こす。OFF にするとネザーだけのイベント（砦の崩落）は起きない | `"otherDimensions": false` |
| ★ `events.chancePerDay` | `0.4` | 0〜1 | ゲーム内1日ごとに新しいイベントが決まる確率 | `"chancePerDay": 0.8` |
| `events.maxActive` | `2` | 0〜20 | 同時に進むイベントの最大数（ワールド全体） | `"maxActive": 4` |
| `events.nearRadius` | `128` | 0〜100000 | 中心の市場からこの距離（ブロック）までは、中心と同じだけ効く | `"nearRadius": 256` |
| `events.farRadius` | `640` | nearRadius〜100000 | 中心の市場からこの距離（ブロック）より遠い市場には効かない | `"farRadius": 1000` |
| ★ `events.strength` | `1.0` | 0〜2 | イベントの倍率のずれに掛ける強さ。0.5 で半分の効き（1.6 倍なら 1.3 倍） | `"strength": 0.5` |
| `events.requestChance` | `0.5` | 0〜1 | 値上がりのイベントが届いている市場が、依頼を出し直す時にイベントの品の依頼を出す確率（1つの市場に1件まで）。0 で出さない | `"requestChance": 0` |

## 天気（weather）

タブ：掲示板・依頼・需要

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `weather.enabled` | `true` | true / false | 天気で相場が動く（雨続きで作物が安くなる、雷雨の配達で報酬が上がる）。オーバーワールドの市場だけ | `"enabled": false` |
| `weather.rainDays` | `1.0` | 0.1〜3 | 今日と前の2日に降った雨の合計（日。1 ＝ ゲーム内1日分）がこれ以上で雨続きになる | `"rainDays": 0.5` |
| `weather.rainMultiplier` | `0.85` | 0.3〜1 | 雨続きの間、作物の基準価格に掛ける倍率 | `"rainMultiplier": 0.7` |
| `weather.stormRewardMultiplier` | `1.5` | 1〜5 | 雷雨の間に荷箱を届けた時、輸送の報酬に掛ける倍率（1 で上がらない） | `"stormRewardMultiplier": 2.0` |
| ★ `weather.notifyChat` | `true` | true / false | 雨続きの始まり・終わりと、雷雨の始まり（荷箱を持っている人だけ）をチャットで知らせる | `"notifyChat": false` |

## 村人（villager）

タブ：掲示板・依頼・需要

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `villager.coinTrades` | `true` | true / false | 村人から買う時の代金をコインにする（財布・コインから自動で払う。エメラルドでも払えるかは `acceptEmeralds`）。行商人は下の項目で切り替え | `"coinTrades": false` |
| `villager.wanderingTraderCoins` | `true` | true / false | `coinTrades` が ON の時、行商人から買う代金もコインにする | `"wanderingTraderCoins": false` |
| `villager.minGoodsPriceMultiplier` | `1.4` | 0〜10 | 村人・行商人が市場の商品と同じ品を売る時の代金の下限＝基準価格 × この値 × 個数（近くに市場が無くても効く）。0 で無効 | `"minGoodsPriceMultiplier": 1.2` |
| `villager.emeraldMultiplier` | `10` | 1〜64 | 村人・行商人にエメラルドで払う時、バニラのエメラルドの数の何倍を払うか（コインの代金は変わらない） | `"emeraldMultiplier": 3` |
| ★ `villager.acceptEmeralds` | `true` | true / false | コインで取引する村人・行商人にも、支払い欄に置いたエメラルドで払えるようにする（市場の商品と同じ品はコインだけ）。OFF でコインだけ | `"acceptEmeralds": false` |
| `villager.emeraldPrice` | `30` | 1〜10000 | 村人の代金をコインにする時、エメラルド1個を何cとするか。近くの市場がその品を売っていれば、市場の買値より安くはならない | `"emeraldPrice": 50` |
| ★ `villager.production` | `true` | true / false | 村の村人の職業に合う品（農民は作物、漁師は魚、鍛冶屋は鉄の道具など）の入荷が速くなり、品不足になりにくくなる。村人は市場の規模を測る時（1日に1回）に数える | `"production": false` |
| `villager.productionPerLevel` | `0.1` | 0〜1 | 職業に合う村人のレベル（見習い1〜達人5）の合計1つにつき、入荷の速さがこれだけ増える | `"productionPerLevel": 0.05` |
| `villager.productionMax` | `1.0` | 0〜5 | 村人の仕事による入荷の増え方の上限（入荷の速さは最大で 1 + この値 倍） | `"productionMax": 0.5` |
| `villager.productionPricePerLevel` | `0.01` | 0〜0.5 | 職業に合う村人のレベルの合計1つにつき、その品の基準価格がこれだけ（割合）安くなる | `"productionPricePerLevel": 0.005` |
| `villager.productionPriceMax` | `0.15` | 0〜0.9 | 村人の仕事による値下がりの上限（0.15 なら 15% 引きまで） | `"productionPriceMax": 0.1` |
| `villager.productionExtraGoods` | `3` | 0〜10 | 熟練者・達人の村人1人につき、その職業の品が市場に1つ増える。その上限（0 で増やさない） | `"productionExtraGoods": 0` |
| ★ `villager.shopping` | `true` | true / false | 村の村人が毎日の暮らしに要る品（パン・野菜・肉・魚・松明など）を市場の在庫から買う。その品は入荷が遅くなり、値段が少し上がる | `"shopping": false` |
| `villager.shoppingPerVillager` | `1.0` | 0〜10 | 村人1人が1日に買う量（パン 0.2個など）に掛ける倍率 | `"shoppingPerVillager": 0.5` |
| `villager.shoppingPriceMax` | `0.2` | 0〜2 | 村人の買い物による値上がりの上限（基準価格は最大で 1 + この値 倍） | `"shoppingPriceMax": 0.1` |
| ★ `villager.transport` | `true` | true / false | 村人のいる市場が1日に1回、余った在庫を近くの市場の足りない品へ運び、相手の余った品を持ち帰る（村の荷車） | `"transport": false` |
| `villager.transportRange` | `512` | 16〜4096 | 荷車が行く市場までのブロック数（同じディメンションの近い3つから日替わり） | `"transportRange": 1024` |
| `villager.transportPerVillager` | `1.0` | 0〜10 | 荷車が1日に運ぶ品の数＝村人の数 × この値 | `"transportPerVillager": 0.5` |
| `villager.transportMax` | `64` | 0〜1024 | 荷車が1日に運ぶ品の数の上限（行きと帰りの合計） | `"transportMax": 32` |
| `villager.transportPressure` | `0.5` | 0〜2 | 運んだ1個ごとに、余っていた市場の安値と足りなかった市場の高値がこれだけ元に戻る（0 で値段は動かさない） | `"transportPressure": 0` |
| ★ `villager.goals` | `true` | true / false | 村人のいる村が作業目標（畑を広げる・鍛冶場を直すなど）を出し、資材とコインを集めて完成させると作業場のレベルが上がる（村の作業目標） | `"goals": false` |
| `villager.goalMinVillagers` | `3` | 0〜100 | 作業目標を出す村の村人の数（無職も含む） | `"goalMinVillagers": 5` |
| `villager.goalMaxLevel` | `3` | 1〜10 | 作業場（作業目標の種類ごと）のレベルの上限 | `"goalMaxLevel": 5` |
| `villager.goalStockPerLevel` | `0.25` | 0〜2 | 作業場のレベル1つにつき、その作業場の品の目標在庫がこれだけ（割合）増える | `"goalStockPerLevel": 0.5` |
| `villager.goalRestockPerLevel` | `0.25` | 0〜2 | 作業場のレベル1つにつき、その作業場の品の入荷の速さがこれだけ（割合）増える | `"goalRestockPerLevel": 0.5` |
| `villager.goalWorkPerLevel` | `5` | 0〜50 | 作業場のレベル1つを、その系統の村人のレベルいくつ分として数えるか（村人の仕事の入荷・値段と村の特徴に効く） | `"goalWorkPerLevel": 0` |
| `villager.goalExtraGoods` | `3` | 0〜10 | 作業場のレベル1つにつき市場の品が1つ増える。その上限（0 で増やさない） | `"goalExtraGoods": 0` |
| `villager.goalExpireDays` | `14` | 0〜365 | だれも手伝わない作業目標が別の目標に替わる日数（0 で替わらない） | `"goalExpireDays": 7` |
| `villager.goalPoints` | `300` | 0〜100000 | 作業目標が完成した時の村の発展度（× 作業場のレベル。手伝った量の割合で分ける） | `"goalPoints": 500` |
| `villager.goalReputation` | `60` | 0〜10000 | 作業目標が完成した時の評判（× 作業場のレベル。手伝った量の割合で分ける） | `"goalReputation": 100` |
| `villager.goalDecor` | `true` | true / false | 作業場のレベルが上がるたびに、市場の近くの空き地に小さな飾り（畑・柵の囲い・丸太の山など）を置く。`false` で置かない（作業目標の効き目は変わらない） | `"goalDecor": false` |

## 評判（reputation）

タブ：評判

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `reputation.enabled` | `true` | true / false | 評判を使う。OFF にすると全員レベル0で、評判は上下しない | `"enabled": false` |
| `reputation.levelThresholds` | `[50, 150, 400, 1000, 2500]` | 昇順の整数5つ | レベル1〜5に必要なポイント | `"levelThresholds": [30, 100, 300, 800, 2000]` |
| ★ `reputation.halfLifeDays` | `30.0` | 0〜1000 | ポイントが半分になる日数（ゲーム内）。0 で減らない | `"halfLifeDays": 0` |
| `reputation.pointsPerCoin` | `0.01` | 0〜10 | 取引1cあたりのポイント（0.01 で 100c＝1ポイント） | `"pointsPerCoin": 0.02` |
| `reputation.shortageMultiplier` | `2.0` | 1〜10 | 品不足の商品を売った時の倍率 | `"shortageMultiplier": 3.0` |
| `reputation.questPoints` | `[10, 25, 50]` | 整数3つ | ★1〜3の依頼を納めた時のポイント | `"questPoints": [5, 20, 60]` |
| `reputation.acceptedQuestMultiplier` | `1.5` | 1〜10 | 自分が受けた依頼を納めた時の倍率 | `"acceptedQuestMultiplier": 2.0` |
| `reputation.villagerTradePoints` | `1.0` | 0〜1000 | 市場の近くの村人と1回取引するごとのポイント | `"villagerTradePoints": 0.5` |
| ★ `reputation.attackPenalty` | `20.0` | 0〜100000 | 市場の近くの村人・商人に1回ダメージを与えると減るポイント | `"attackPenalty": 50` |
| `reputation.killPenalty` | `100.0` | 0〜100000 | 市場の近くの村人・商人を倒すと減るポイント | `"killPenalty": 500` |
| `reputation.questFailPenalty` | `10.0` | 0〜100000 | 受けた依頼が期限切れになった時、★1つあたりに減るポイント | `"questFailPenalty": 0` |
| `reputation.priceBonusPerLevel` | `0.01` | 0〜0.05 | レベルごとに買値を安く・売値を高くする割合（商品ごとに上限あり） | `"priceBonusPerLevel": 0.005` |
| `reputation.rewardBonusPerLevel` | `0.04` | 0〜1 | レベルごとの依頼の報酬アップ | `"rewardBonusPerLevel": 0.1` |
| `reputation.hardQuestLevel` | `3` | 0〜5 | ★★★の依頼を納めるのに必要なレベル（0 で誰でも） | `"hardQuestLevel": 0` |
| `reputation.specialBonusLevel` | `4` | 0〜5 | 評判の掘り出し物が見えるレベル | `"specialBonusLevel": 3` |
| `reputation.specialBonusCount` | `1` | 0〜5 | 評判の高い人だけに見える掘り出し物の数 | `"specialBonusCount": 2` |

## 村の発展（development）

タブ：村の発展

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `development.enabled` | `true` | true / false | 村の発展を使う。OFF にすると「発展」タブが消え、発展度も貯まらない（建っている建物の効果は残る） | `"enabled": false` |
| `development.dimensions` | `["minecraft:overworld"]` | 次元 ID の一覧 | 村の発展を使える次元 | `"dimensions": ["minecraft:overworld", "minecraft:the_nether"]` |
| `development.pointsPerCoin` | `1.0` | 0〜100 | コインの寄付 1c あたりの発展度 | `"pointsPerCoin": 0.5` |
| ★ `development.requireMaterials` | `true` | true / false | ほしい資材を全部寄付するまで建物を建てられないようにする | `"requireMaterials": false` |
| ★ `development.materialCountMultiplier` | `4.0` | 0.1〜100 | 建物のデータの資材の数に掛ける倍率（必要な数＝データの数×倍率、切り上げ） | `"materialCountMultiplier": 2.0` |
| `development.materialMultiplier` | `1.5` | 0〜10 | 資材の寄付の発展度（基準価格×個数に掛ける） | `"materialMultiplier": 2.0` |
| `development.questRewardRatio` | `0.5` | 0〜10 | 依頼の報酬のうち発展度になる割合 | `"questRewardRatio": 1.0` |
| `development.tradePointsPerCoin` | `0.02` | 0〜1 | 取引額 1c あたりの発展度 | `"tradePointsPerCoin": 0` |
| `development.halfLifeDays` | `0` | 0〜1000 | 発展度が半分になる日数（ゲーム内）。0 で減らない | `"halfLifeDays": 60` |
| `development.reputationPerPoint` | `0.03` | 0〜10 | 寄付した発展度 1 あたりに上がる評判のポイント | `"reputationPerPoint": 0` |
| `development.levelBonusThresholds` | `[2, 4]` | 昇順の整数（1〜4、4つまで） | レベルのボーナス +1、+2 … になる完成した建物の数 | `"levelBonusThresholds": [1, 2, 3, 4]` |
| `development.buildReputationLevel` | `2` | 0〜5 | 建物を選べる評判のレベル（0 で誰でも） | `"buildReputationLevel": 0` |
| `development.maxConcurrentBuilds` | `1` | 1〜4 | 1つの市場で同時に建設中にできる数 | `"maxConcurrentBuilds": 2` |
| ★ `development.buildDays` | `2.0` | 0〜100 | 建物が完成するまでの日数（ゲーム内） | `"buildDays": 0.5` |
| `development.siteRadius` | `32` | 8〜64 | 建てる場所と杭を探す、市場の中心からの水平距離（市場レベル1の時） | `"siteRadius": 48` |
| `development.siteRadiusPerLevel` | `8` | 0〜16 | 市場レベルが1上がるごとに、上の距離が広がるブロック数（最大64） | `"siteRadiusPerLevel": 0` |
| `development.siteSearchLimit` | `4096` | 16〜4096 | 1回の場所探しで調べる地点の数 | `"siteSearchLimit": 1024` |
| `development.rebuildCostRatio` | `0.5` | 0〜1 | 壊れた建物を建て直す時の発展度の割合 | `"rebuildCostRatio": 1.0` |
| `development.constructionEffects` | `true` | true / false | 建設中の場所に点線の枠・木くず・作業の音を出す | `"constructionEffects": false` |
| ★ `development.protectFacilities` | `false` | true / false | 完成した建物をサバイバルで壊せない・爆発で壊れないようにする | `"protectFacilities": true` |
| `development.warehouseStockMultiplier` | `1.5` | 1〜10 | 倉庫：在庫上限の倍率 | `"warehouseStockMultiplier": 2.0` |
| `development.warehouseRestockMultiplier` | `1.5` | 1〜10 | 倉庫：補充の速さの倍率 | `"warehouseRestockMultiplier": 2.0` |
| `development.questHallExtraQuests` | `2` | 0〜10 | 依頼所：増える依頼の枠 | `"questHallExtraQuests": 3` |
| `development.questHallExtraTransport` | `1` | 0〜5 | 依頼所：増える輸送依頼の枠 | `"questHallExtraTransport": 2` |
| `development.innVillagers` | `2` | 0〜10 | 宿屋：最初の完成で来る村人の数 | `"innVillagers": 4` |
| `development.bankInterestMaxMultiplier` | `2.0` | 1〜100 | 銀行：登録した口座の利息の上限の倍率 | `"bankInterestMaxMultiplier": 3.0` |
| `development.fountainReputationMultiplier` | `1.25` | 1〜10 | 噴水広場：その村で上がる評判の倍率 | `"fountainReputationMultiplier": 1.5` |
| `development.parkPointsMultiplier` | `1.25` | 1〜10 | 公園：その村で貯まる発展度の倍率 | `"parkPointsMultiplier": 1.5` |
| `development.clockTowerRecoveryMultiplier` | `0.75` | 0.1〜1 | 時計塔：相場が戻るまでの時間の倍率 | `"clockTowerRecoveryMultiplier": 0.5` |
| `development.watchtowerAccidentMultiplier` | `0.5` | 0〜1 | 見張り塔：運び屋の事故の確率の倍率 | `"watchtowerAccidentMultiplier": 0` |
| `development.watchtowerRivalMultiplier` | `0.5` | 0〜1 | 見張り塔：商会で相場が動く量の倍率 | `"watchtowerRivalMultiplier": 0.25` |
| `development.tavernBoardMultiplier` | `2.0` | 1〜10 | 酒場：掲示板の範囲と数の倍率 | `"tavernBoardMultiplier": 3.0` |
| `development.marketHallExtraGoods` | `2` | 0〜10 | 屋根つき市場：増える商品の数 | `"marketHallExtraGoods": 4` |
| `development.harborRewardMultiplier` | `1.25` | 1〜10 | 港：新しい輸送依頼の報酬の倍率 | `"harborRewardMultiplier": 1.5` |
| `development.harborTravelMultiplier` | `0.75` | 0.1〜1 | 港：運び屋の移動時間の倍率 | `"harborTravelMultiplier": 0.5` |
| `development.theaterTrendMultiplier` | `1.5` | 1〜5 | 野外劇場：流行の強さ | `"theaterTrendMultiplier": 2.0` |
| `development.hotSpringRestMultiplier` | `0.5` | 0〜1 | 温泉：療養の日数の倍率 | `"hotSpringRestMultiplier": 0.25` |
| `development.hotSpringQuitMultiplier` | `0.5` | 0〜1 | 温泉：辞める確率の倍率 | `"hotSpringQuitMultiplier": 0` |
| `development.festivalIntervalDays` | `5` | 2〜100 | 祭りの広場：祭りの間隔（ゲーム内の日） | `"festivalIntervalDays": 3` |
| `development.festivalMultiplier` | `2.0` | 1〜10 | 祭りの広場：祭りの日の評判と発展度の倍率 | `"festivalMultiplier": 3.0` |
| `development.mintValueMultiplier` | `1.5` | 1〜10 | 鋳造所：両替タブで鋳造したコインの価値の、作業台の鋳造レシピに対する倍率 | `"mintValueMultiplier": 2.0` |
| `development.stationExtraRoutes` | `2` | 0〜8 | 駅舎：増える交易路の数 | `"stationExtraRoutes": 4` |
| `development.stationRoadWeight` | `0.75` | 0〜1 | 駅舎：この村につながる交易路の連動の強さ（`route.roadWeight` より大きい時だけ効く） | `"stationRoadWeight": 1.0` |
| `development.appraiserExtraSpecials` | `1` | 0〜5 | 目利きの店：増える掘り出し物の数 | `"appraiserExtraSpecials": 2` |
| `development.appraiserSpecialPriceMultiplier` | `1.0` | 0.5〜2 | 目利きの店：掘り出し物の基準価格の倍率（`market.specialPriceMultiplier` の代わり） | `"appraiserSpecialPriceMultiplier": 0.9` |
| `development.wholesalerExtraShortages` | `1` | 0〜5 | 問屋：増える品不足の数 | `"wholesalerExtraShortages": 2` |
| `development.wholesalerFulfillMultiplier` | `1.5` | 1〜10 | 問屋：品不足を満たした時のおまけの発展度の倍率 | `"wholesalerFulfillMultiplier": 2.0` |
| `development.guildHallClerkSpeedMultiplier` | `1.5` | 1〜5 | 商人組合の会館：番頭が同じ下限までに売れる数の倍率 | `"guildHallClerkSpeedMultiplier": 2.0` |
| `development.guildHallClerkWageMultiplier` | `0.75` | 0〜1 | 商人組合の会館：番頭の給金（売上の歩合）の倍率 | `"guildHallClerkWageMultiplier": 0.5` |
| `development.chapelReputationDecayMultiplier` | `0.5` | 0〜1 | 礼拝堂：評判が時間で減る速さの倍率（0 で減らない） | `"chapelReputationDecayMultiplier": 0` |
| `development.townHallMaterialMultiplier` | `0.75` | 0.1〜1 | 村役場：ほかの建物の資材の必要数の倍率 | `"townHallMaterialMultiplier": 0.5` |
| `development.workshopVillagerPriceMultiplier` | `0.9` | 0.1〜1 | 職人の工房：村人の交易のコインの値段の倍率 | `"workshopVillagerPriceMultiplier": 0.8` |
| `development.upgradeEnabled` | `true` | true / false | 建物の段階（Lv2・Lv3）。OFF にすると段階を上げられず、効果は Lv1 と同じ | `"upgradeEnabled": false` |
| `development.upgradeCostMultipliers` | `[1.0, 1.5]` | 2つ、各 0.1〜20 | Lv2・Lv3 に上げる発展度と資材の、建てる時に対する倍率 | `"upgradeCostMultipliers": [0.5, 1.0]` |
| `development.upgradeEffectSteps` | `[1.5, 2.0]` | 2つ、各 1〜5 | Lv2・Lv3 の効果の強さ（Lv1 = 1） | `"upgradeEffectSteps": [1.25, 1.5]` |
| `development.upgradePerkBonus` | `0.15` | 0〜1 | 方向で付く「評判・発展度が増える」効果の、1段階あたりの割合 | `"upgradePerkBonus": 0.1` |
| `development.lookMaxSize` | `32` | 5〜96 | 設計図の見た目（AK Evolving Blueprints）で建てる建物の、幅と奥行きの上限（ブロック）。大きい設計図では建たない | `"lookMaxSize": 48` |

## 雇い人（staff）

タブ：雇い人

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `staff.enabled` | `true` | true / false | 雇い人を使う。OFF にすると雇えず、雇い人は止まり、「雇い人」タブも出ない（まだ雇い人がいる人にも出て、所持金と品の受け取り・解雇ができる） | `"enabled": false` |
| ★ `staff.maxPerPlayer` | `3` | 0〜50 | 1人が同時に雇える人数（辞めた雇い人は数えない） | `"maxPerPlayer": 5` |
| ★ `staff.minReputationLevel` | `2` | 0〜5 | 雇うのに必要な、その村での評判のレベル（2＝常連。評判が OFF の時は条件なし） | `"minReputationLevel": 0` |
| `staff.carrierHireFee` / `staff.clerkHireFee` | `300` / `300` | 0〜100000000 | 運び屋・番頭の契約金（銅換算。固定の給金がある時は最初の1日の分を含む） | `"carrierHireFee": 1000` |
| `staff.carrierWagePerDay` / `staff.clerkWagePerDay` | `0` / `0` | 0〜100000000 | 働いた日ごとの固定の給金（雇い人の所持金から払う。足りないと休む。既定ではどちらも歩合だけ） | `"clerkWagePerDay": 10` |
| `staff.carrierCommission` | `0.2` | 0〜1 | 運び屋の歩合：往復ごとの利益（売上 − 売った品の仕入れ値）のこの割合を払う。利益が無い往復は払わない | `"carrierCommission": 0.3` |
| `staff.carrierSpreadMultiplier` | `0.6` | 0〜1 | 運び屋の問屋値：買値と売値の差をこの倍率にした値段で取引する（1 でプレイヤーと同じ） | `"carrierSpreadMultiplier": 1.0` |
| `staff.carrierPriceImpact` | `0.15` | 0.05〜1 | 運び屋が1個売り買いするごとに相場が動く量（プレイヤーは 1）。小さいほど1往復に多く運べる | `"carrierPriceImpact": 0.5` |
| `staff.carrierCapacity` | `64` | 1〜2304 | 運び屋が1回に運べる数（取引の単位で数える） | `"carrierCapacity": 128` |
| `staff.clerkCapacity` | `640` | 1〜100000 | 番頭に預けられる数（取引の単位で数える） | `"clerkCapacity": 1280` |
| `staff.carrierBlocksPerDay` | `2000` | 10〜1000000 | 運び屋がゲーム内1日に進むブロック数（1000 ブロック先まで片道約10分） | `"carrierBlocksPerDay": 4000` |
| `staff.carrierMaxDistance` | `2000` | 0〜1000000 | 運び屋の行き先にできる村までの距離（ブロック。ネザーは座標を8倍して測る） | `"carrierMaxDistance": 5000` |
| `staff.carrierMaxWaitDays` | `1.0` | 0〜30 | 行き先で仕入れ値より高く売れない時に待つ日数。過ぎたら仕入れ値を割っても売って戻る（帰り荷も同じ。品を決めた運び屋の売値の下限は守る）。`0` なら待たずに持ち帰り、仕入れ値を割っては売らない | `"carrierMaxWaitDays": 2.0` |
| `staff.accidentBase` / `staff.accidentPerThousandBlocks` / `staff.accidentMax` | `0.01` / `0` / `0.20` | 0〜1 | 荷を運ぶ片道ごとの事故の確率 ＝ 基本 ＋ 1000ブロックごとの分 × 距離 ÷ 1000（上限まで） | `"accidentBase": 0`（事故なし） |
| `staff.accidentLossMin` / `staff.accidentLossMax` | `0.1` / `0.3` | 0〜1 | 事故で失う荷の割合の範囲 | `"accidentLossMax": 0.5` |
| `staff.accidentRestDays` | `0.5` | 0〜30 | 事故のあと休む日数 | `"accidentRestDays": 1.0` |
| `staff.quitChance` | `0` | 0〜1 | 事故のあと運び屋が辞める確率（残りの荷も失う。契約金は戻らない） | `"quitChance": 0.2` |
| ★ `staff.notifyChat` | `true` | true / false | 事故・辞めた・給金が払えない・売り切れ・品を決めた運び屋が儲からなくなった、を雇った人のチャットで知らせる | `"notifyChat": false` |
| `staff.carrierBackhaul` | `true` | true / false | 運び屋の帰り荷：行き先で、雇った村で高く売れる品を自動で選んで仕入れ、帰ってから売る | `"carrierBackhaul": false` |
| `staff.clerkCommission` | `0.1` | 0〜1 | 番頭の給金：売るたびに売上のこの割合を取る（残りが所持金に入る）。商人組合の会館があると 0.75 倍 | `"clerkCommission": 0.2` |
| `staff.clerkPriceImpact` | `0.5` | 0.05〜1 | 番頭が1個売るごとに相場が動く量（プレイヤーは 1）。小さいほど同じ下限までに多く・速く売れる | `"clerkPriceImpact": 1.0` |
| `staff.carrierRoamChoices` | `4` | 1〜30 | 行き先を「毎回選ぶ」運び屋が、出かけるたびに比べる近くの村の数 | `"carrierRoamChoices": 8` |
| `staff.marketDailyUnits` | `2048` | 0〜1000000 | 1つの村で、全員の雇い人が1日に売り買いできる数の合計（取引の単位）。超えると次の日まで待つ。0 で上限なし | `"marketDailyUnits": 0` |
| `staff.noMarginNoticeDays` | `1.0` | 0〜30 | 品を決めた運び屋が、この日数のあいだ儲からないと一度チャットで知らせる。0 で知らせない | `"noMarginNoticeDays": 0` |
| `staff.clerkOrders` | `3` | 0〜10 | 番頭1人が受けられる、本日の掘り出し物の注文の数。0 で注文できない | `"clerkOrders": 5` |
| `staff.clerkStockOrders` | `3` | 0〜20 | 番頭1人が受けられる、商会の株の注文（決めた値段になったら買う・売る）の数。0 で注文できない | `"clerkStockOrders": 5` |
| `staff.clerkStockCommission` | `0.02` | 0〜1 | 番頭が株を売り買いした時に、代金のうち番頭が取る割合（株の手数料とは別）。商人組合の会館があると 0.75 倍 | `"clerkStockCommission": 0.05` |
| `staff.explorerHireFee` | `500` | 0〜100000000 | 探検家の契約金（c）。戻らない | `"explorerHireFee": 300` |
| `staff.explorerFeePerDay` | `100` | 0〜100000000 | 探検1日あたりの給金（c）。出かける時に探検家の所持金から払う | `"explorerFeePerDay": 50` |
| `staff.explorerProvisionsPerDay` | `8` | 0〜640 | 探検1日あたりに使う食料の数。預かった食料で足りない分を雇った村で買う（そのとき1個あたりいちばん安い食べ物）。0 で買わない | `"explorerProvisionsPerDay": 4` |
| `staff.explorerRestDays` | `1.0` | 0〜30 | 探検にしくじって帰った探検家が休む日数（ゲーム内の日数） | `"explorerRestDays": 0.5` |
| `staff.explorerMaxFinds` | `27` | 1〜270 | 探検家が持ち帰った品を持っておけるスタックの数。いっぱいになると、受け取るまで出かけない | `"explorerMaxFinds": 54` |
| `staff.explorerSites` | 8件（下） | 文字列のリスト | 探検家の行き先。1行が `構造物\|戦利品の表\|回数\|日数\|成功の見込み\|アイコン`（例 `minecraft:desert_pyramid\|minecraft:chests/desert_pyramid\|2\|2.0\|0.85\|minecraft:sandstone`：砂漠のピラミッドの宝箱を2回引く・2日・成功85%・砂岩の絵）。形の合わない行は捨てる。既定はほかに、ジャングルの寺院・難破船・海底遺跡（怪しげな砂利）・旅路の遺跡（怪しげな砂）・試練の間・森の洋館・古代都市 | — |
| `staff.explorerMaxFood` | `128` | 0〜2304 | 探検家が預かる食料の数の上限。預かった食料を先に使い、足りない分だけ市場で買う。0 で預からない | `"explorerMaxFood": 256` |
| `staff.explorerNearby` | `true` | true / false | 探検家が、雇った市場の近くに本当にある遺跡だけに行く。false にすると、どの市場からもすべての遺跡へ行ける | `"explorerNearby": false` |
| `staff.explorerSearchRadius` | `3000` | 200〜10000 | 「近く」とする広さ（ブロック）。広いほど、初めて探す時に重くなる | `"explorerSearchRadius": 5000` |
| `staff.explorerSkillPerSuccess` | `0.03` | 0〜1 | うまくいった探検1回ごとに、しくじる見込みが減る割合（0.03 で 3%） | `"explorerSkillPerSuccess": 0.05` |
| `staff.explorerSkillMax` | `0.45` | 0〜1 | その合計の上限（0.45 で 45%）。0 で腕は上がらない | `"explorerSkillMax": 0.6` |
| `staff.explorerExpeditions` | `true` | true / false | AK Spare Earth を入れている時、探検家を今の世代の資源ワールドの遺跡へも送れる | `"explorerExpeditions": false` |
| `staff.explorerExpeditionFee` | `1.5` | 0〜10 | 資源ワールドの遺跡へ送る時、探検家の給金に掛ける倍率 | `"explorerExpeditionFee": 2` |
| ★ `staff.showEmployees` | `true` | true / false | 番頭と、雇った村にいる運び屋を、市場の近くに村人として立たせる（話しかけると雇い人タブが開く） | `"showEmployees": false` |

## 自分の商会（company）

タブ：雇い人（雇い人の設定の後）。設計書 AF章

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `company.enabled` | `true` | true / false | 自分の商会を興し、村に支店を出せる。OFF でも、商会の資金を出す・商会をたたむことはできる | `"enabled": false` |
| ★ `company.foundingCost` | `5000` | 0〜1,000,000,000 | 商会を興す時に払う額（c） | `"foundingCost": 10000` |
| `company.minReputationLevel` | `2` | 0〜5 | 創業する村・支店を出す村で要る評判の段階（2 = 常連、0 で条件なし） | `"minReputationLevel": 1` |
| `company.branchCost` | `2000` | 0〜1,000,000,000 | 本店を除く1つ目の支店の費用（c）。2つ目からは、この額ずつ高くなる | `"branchCost": 1000` |
| ★ `company.maxBranches` | `8` | 1〜8 | 本店を含む支店の数の上限（商人の位が低いうちは、これより少ない） | `"maxBranches": 4` |
| `company.branchUpkeep` | `80` | 0〜1,000,000 | 本店以外の支店1つの1日の維持費（c）。持ち主がゲームに入った日だけかかる | `"branchUpkeep": 0` |
| `company.moveCost` | `2000` | 0〜1,000,000,000 | 本店をほかの支店へ移す費用（c） | `"moveCost": 500` |
| `company.branchesPerStaff` | `2` | 0〜8 | 本店以外の支店がこの数だけ開いているごとに、雇い人の上限が1人増える（0 で増えない） | `"branchesPerStaff": 1` |
| `company.halfLifeDays` | `10` | 0〜1000 | 村で貯めた商い点が半分に減るまでの日数（0 で減らない） | `"halfLifeDays": 20` |
| `company.dailyPoints` | `2000` | 0〜1,000,000 | 1つの村で1日に貯まる商い点の上限 | `"dailyPoints": 5000` |
| `company.rivalStrength` | `1.0` | 0〜100 | 村で勢力を争う8つの商会の点の倍率（小さいほど勢力を取りやすい） | `"rivalStrength": 0.5` |
| ★ `company.matchChancePerDay` | `0.3` | 0〜1 | 商会が勝負を挑んでくる1日の確率（0 で挑まれない） | `"matchChancePerDay": 0.1` |
| `company.matchIntervalDays` | `7` | 0〜1000 | 勝負が終わってから（申し込みを断ってから）、次に挑まれるまでの最も短い日数 | `"matchIntervalDays": 14` |
| `company.matchDays` | `7` | 1〜100 | 勝負の期間（日）。長いほど、売る額の目標も高くなる | `"matchDays": 5` |
| `company.matchFee` | `500` | 0〜1,000,000,000 | 市場のレベル1つごとの参加費（c）。目標の半分を超えない。勝つと3倍になって戻る | `"matchFee": 200` |
| ★ `company.matchDifficulty` | `1.0` | 0.01〜100 | 勝つために売る額の倍率 | `"matchDifficulty": 0.5` |
| `company.matchMinGoal` | `500` | 0〜1,000,000,000 | 目標がこの額（c）より低くなる勝負は、商会が挑んでこない（0 でどんな額でも挑む）。`matchDifficulty` を下げた時は、これも下げる | `"matchMinGoal": 0` |
| `company.hallDailyMultiplier` | `1.5` | 1〜10 | 村の建物「商会の本店」を建てた村で、本店に1日に入る商い点の上限の倍率 | `"hallDailyMultiplier": 2` |
| `company.statueCost` | `50000` | 0〜1,000,000,000 | 商会の記念像を1つ作る費用（c） | `"statueCost": 10000` |

## ログ・コマンド・バニラ（log / command / vanilla）

タブ：その他

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| `log.trades` | `true` | true / false | 誰が何をいくらで売買したか（銀行の出し入れも）と、雇い人の往復・市場イベント・遺跡の戦利品などの出来事をサーバーログに出す | `"trades": false` |
| ★ `command.permissionLevel` | `2` | 0〜4 | `/aktradeex` の管理用コマンドに必要な権限レベル（2＝OP） | `"permissionLevel": 3` |
| ★ `vanilla.disableVillagerTrades` | `false` | true / false | バニラの村人との交易をできなくする | `"disableVillagerTrades": true` |

## 表示（client）

タブ：表示。各プレイヤーのクライアントの設定で、サーバーには送られません

| キー | 既定値 | 範囲 | 説明 | 設定例 |
|---|---|---|---|---|
| ★ `client.showDebugTooltip` | `false` | true / false | 交易画面で商品の行にマウスを乗せると、基準価格・今の倍率・在庫・値段と在庫が戻るまでの時間を出す（設定画面では「相場の詳しい情報を表示」） | `"showDebugTooltip": true` |
| ★ `client.balancePosition` | `"INVENTORY_RIGHT"` | "INVENTORY_RIGHT" / "BELOW_SELL_SLOT" / "TOP_RIGHT" | 交易画面の所持金の表示位置（インベントリの右／売却枠の下／右上） | `"balancePosition": "TOP_RIGHT"` |
| ★ `client.trendPosition` | `"AFTER_REPUTATION"` | "AFTER_REPUTATION" / "TITLE_RIGHT" / "STATUS_ROW" | 交易画面の「流行」の表示位置（いちばん上の行の評判のすぐ後ろ／いちばん上の行の右端／一覧の下の状態表示の行の右端） | `"trendPosition": "STATUS_ROW"` |
| `client.sellAllExclude` | `[]` | アイテムIDの一覧 | 「まとめて売る」で売らないアイテム（確認の枠で行をクリックすると追加・削除される） | `"sellAllExclude": ["minecraft:diamond"]` |
| `client.sellAllInclude` | `[]` | アイテムIDの一覧 | 道具・防具（最初から除外）のうち、「まとめて売る」で売るアイテム | `"sellAllInclude": ["minecraft:bow"]` |
| `client.helpHint` | `true` | true / false | 交易画面の一覧の下の行に「右下の「？」で、このModの使い方を見られます」と出す（使い方を一度開くと自動で OFF になる。設定画面では「交易画面で使い方の案内を出す」） | `"helpHint": false` |

---
