# AK Trade Expansion 商品一覧

同梱の商品は160種（名産品12種を含む）と、補助コインのエメラルド貨、買うだけの開拓の許可状・遠征の許可証・遠征の保険証、売るだけの遺物84種です。1つの市場が扱うのはこのうち10〜20種（村に屋根つき市場があると +2）と、どの市場にもある鉄インゴット・金インゴット・革で、どれが並ぶかは市場の種類（地域・次元）と規模（レベル）で抽選されます。肉と魚は生のものだけを扱います（焼いた物は扱いません）。ほかに毎日1〜2品、その市場がふだん扱わない商品が「本日の掘り出し物」として並びます。

- **買値／売値** は平常時（相場のずれが0）の目安です。実際の価格は市場ごとのばらつき（±15%）、地域の価格倍率、品不足、村の流行、商会の動き、天気（雨続き）、売買による相場の動きで変わります。
- 金のニンジン・パンプキンパイ・盾・本のように**いくつかの素材を組み合わせて作る品**は、素材の合計の約 1.25 倍の値段なので、素材のまま売るより作って売るほうが儲かります（パン・ガラス・防具のように1種類の素材から作る品は儲かりません）。
- **在庫** は平常時の在庫（目標在庫）です。上限はその2倍（ダイヤの剣・エメラルド貨は個別に設定）。
- **消耗品** は在庫と相場が早く戻る商品です（README の「[相場のしくみ](../README.md#相場のしくみ)」）。
- **並ぶ市場** の「オーバーワールドの全市場」は、どの地域の市場でも抽選の候補になる日用品・高級品です。「（レベルN〜）」はその規模以上の市場だけで並ぶことを表します。地元の特産として、ほかより低いレベルから並ぶ地域は個別に書いています。
- **遺物** は遺跡で手に入る品で、見つかる土地の近くの市場が買い取るだけです。在庫の上限が3なので、続けて売るとすぐ値が下がります。交易画面の売却タブ・掲示板には、持っている遺物の行だけが出ます。図鑑には入りません。
- **遠征の野営地**（AK Spare Earth の資源ワールドにできる）は、パン・リンゴ・金のニンジン・松明・矢と遠征の許可証・保険証を売り、鉱石・原木・モンスターの落とし物など24種を安く買い取ります。下の表の「並ぶ市場」には書いていません。
- 値は設定の `goods` や `/aktradeex goods set` で変えられます。ここに載っているのは既定値です。

## 食料（22種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| 小麦 | `minecraft:wheat` | 7c | 9c / 5c | 64 | ○ | 平原・サバンナ・既定 |
| パン | `minecraft:bread` | 20c | 24c / 16c | 16 | ○ | オーバーワールドの全市場・エンド |
| ニンジン | `minecraft:carrot` | 5c | 6c / 4c | 64 | ○ | オーバーワールドの全市場 |
| ジャガイモ | `minecraft:potato` | 5c | 6c / 4c | 64 | ○ | オーバーワールドの全市場 |
| リンゴ | `minecraft:apple` | 12c | 15c / 9c | 32 | ○ | オーバーワールドの全市場 |
| 生の牛肉 | `minecraft:beef` | 16c | 20c / 12c | 32 | ○ | オーバーワールドの全市場・エンド |
| 生の豚肉 | `minecraft:porkchop` | 16c | 20c / 12c | 32 | ○ | オーバーワールドの全市場・ネザー |
| 生の鶏肉 | `minecraft:chicken` | 10c | 12c / 8c | 32 | ○ | オーバーワールドの全市場 |
| 生鱈 | `minecraft:cod` | 8c | 10c / 6c | 32 | ○ | オーバーワールドの全市場 |
| 生鮭 | `minecraft:salmon` | 10c | 12c / 8c | 32 | ○ | オーバーワールドの全市場 |
| 金のニンジン | `minecraft:golden_carrot` | 95c | 114c / 76c | 16 |  | オーバーワールドの全市場（レベル3〜）・ネザー（レベル3〜） |
| 金のリンゴ | `minecraft:golden_apple` | 800c | 960c / 640c | 4 |  | オーバーワールドの全市場（レベル4〜）・ネザー（レベル4〜）・エンド（レベル4〜） |
| 生の羊肉 | `minecraft:mutton` | 14c | 17c / 11c | 32 | ○ | オーバーワールドの全市場 |
| 生の兎肉 | `minecraft:rabbit` | 14c | 17c / 11c | 32 | ○ | 砂漠・雪原・タイガ |
| カボチャ | `minecraft:pumpkin` | 10c | 12c / 8c | 32 | ○ | 平原・タイガ |
| スイカの薄切り | `minecraft:melon_slice` | 3c | 4c / 2c | 64 | ○ | 平原・サバンナ・ジャングル |
| ビートルート | `minecraft:beetroot` | 4c | 5c / 3c | 64 | ○ | 平原 |
| 卵 | `minecraft:egg` | 5c | 6c / 4c | 64 | ○ | オーバーワールドの全市場 |
| 茶色の卵 | `minecraft:brown_egg` | 5c | 6c / 4c | 64 | ○ | 砂漠・サバンナ・ジャングル |
| 青い卵 | `minecraft:blue_egg` | 5c | 6c / 4c | 64 | ○ | 雪原・タイガ |
| パンプキンパイ | `minecraft:pumpkin_pie` | 25c | 30c / 20c | 16 | ○ | 平原・タイガ |
| ハチミツ入りの瓶 | `minecraft:honey_bottle` | 30c | 36c / 24c | 16 | ○ | 平原 |

## 植物・地域の特産（8種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| サボテン | `minecraft:cactus` | 4c | 5c / 3c | 64 | ○ | 砂漠 |
| スイートベリー | `minecraft:sweet_berries` | 6c | 8c / 4c | 32 | ○ | 雪原・タイガ |
| カカオ豆 | `minecraft:cocoa_beans` | 8c | 10c / 6c | 32 | ○ | ジャングル |
| スイレンの葉 | `minecraft:lily_pad` | 5c | 6c / 4c | 32 | ○ | 沼地 |
| 氷 | `minecraft:ice` | 6c | 8c / 4c | 32 | ○ | 雪原 |
| サトウキビ | `minecraft:sugar_cane` | 5c | 6c / 4c | 64 | ○ | オーバーワールドの全市場 |
| 氷塊 | `minecraft:packed_ice` | 55c | 66c / 44c | 16 |  | 雪原 |
| つらら | `minecraft:icicle` | 6c | 8c / 4c | 32 |  | 雪原 |

## 木材（10種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| オークの原木 | `minecraft:oak_log` | 8c | 10c / 6c | 64 | ○ | 平原・開拓地・既定 |
| トウヒの原木 | `minecraft:spruce_log` | 8c | 10c / 6c | 64 | ○ | 雪原・タイガ |
| アカシアの原木 | `minecraft:acacia_log` | 8c | 10c / 6c | 64 | ○ | サバンナ |
| ジャングルの原木 | `minecraft:jungle_log` | 8c | 10c / 6c | 64 | ○ | ジャングル |
| マングローブの原木 | `minecraft:mangrove_log` | 8c | 10c / 6c | 64 | ○ | 沼地 |
| シラカバの原木 | `minecraft:birch_log` | 8c | 10c / 6c | 64 | ○ | 平原・開拓地・既定 |
| ダークオークの原木 | `minecraft:dark_oak_log` | 8c | 10c / 6c | 64 | ○ | 平原・開拓地・既定 |
| サクラの原木 | `minecraft:cherry_log` | 8c | 10c / 6c | 64 | ○ | 平原・開拓地・既定 |
| ペールオークの原木 | `minecraft:pale_oak_log` | 8c | 10c / 6c | 64 | ○ | 平原・開拓地・既定 |
| ポプラの原木 | `minecraft:poplar_log` | 8c | 10c / 6c | 64 | ○ | 平原・開拓地・既定 |

## 建材（6種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| 丸石 | `minecraft:cobblestone` | 2c | 3c / 1c | 128 | ○ | オーバーワールドの全市場 |
| 砂 | `minecraft:sand` | 4c | 5c / 3c | 64 | ○ | 砂漠・海辺 |
| 砂岩 | `minecraft:sandstone` | 16c | 20c / 12c | 32 | ○ | 砂漠 |
| ガラス | `minecraft:glass` | 4c | 5c / 3c | 64 | ○ | 砂漠・開拓地 |
| 粘土玉 | `minecraft:clay_ball` | 5c | 6c / 4c | 64 | ○ | 沼地・開拓地 |
| 砂利 | `minecraft:gravel` | 3c | 4c / 2c | 128 | ○ | 開拓地・既定 |

## 鉱物（9種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| 石炭 | `minecraft:coal` | 8c | 10c / 6c | 64 | ○ | オーバーワールドの全市場・ネザー・エンド |
| 銅インゴット | `minecraft:copper_ingot` | 8c | 10c / 6c | 64 |  | オーバーワールドの全市場 |
| 鉄インゴット | `minecraft:iron_ingot` | 60c | 72c / 48c | 16 |  | オーバーワールドの全市場（レベル2〜）・開拓地・エンド |
| 金インゴット | `minecraft:gold_ingot` | 80c | 96c / 64c | 16 |  | オーバーワールドの全市場（レベル2〜）・ネザー・エンド |
| ラピスラズリ | `minecraft:lapis_lazuli` | 15c | 18c / 12c | 32 |  | オーバーワールドの全市場（レベル3〜）・エンド（レベル3〜） |
| レッドストーンダスト | `minecraft:redstone` | 10c | 12c / 8c | 32 |  | オーバーワールドの全市場（レベル2〜）・エンド（レベル2〜） |
| ダイヤモンド | `minecraft:diamond` | 420c | 504c / 336c | 4 |  | オーバーワールドの全市場（レベル4〜）・エンド（レベル4〜） |
| 黒曜石 | `minecraft:obsidian` | 30c | 36c / 24c | 16 |  | オーバーワールドの全市場（レベル3〜）・ネザー・エンド |
| 火打石 | `minecraft:flint` | 3c | 4c / 2c | 64 |  | 開拓地 |

## モブの素材（15種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| 革 | `minecraft:leather` | 20c | 24c / 16c | 32 |  | オーバーワールドの全市場・ネザー |
| 白色の羊毛 | `minecraft:white_wool` | 12c | 15c / 9c | 32 |  | オーバーワールドの全市場 |
| 糸 | `minecraft:string` | 4c | 5c / 3c | 64 |  | オーバーワールドの全市場・ネザー・エンド |
| 骨 | `minecraft:bone` | 3c | 4c / 2c | 64 |  | オーバーワールドの全市場・ネザー・エンド |
| 火薬 | `minecraft:gunpowder` | 15c | 18c / 12c | 32 |  | オーバーワールドの全市場・ネザー |
| スライムボール | `minecraft:slime_ball` | 25c | 30c / 20c | 16 |  | 沼地 |
| 腐った肉 | `minecraft:rotten_flesh` | 2c | 買えない / 1c | 64 |  | オーバーワールドの全市場・ネザー・エンド |
| 羽根 | `minecraft:feather` | 4c | 5c / 3c | 64 |  | オーバーワールドの全市場 |
| クモの目 | `minecraft:spider_eye` | 5c | 6c / 4c | 32 |  | 沼地 |
| ウサギの皮 | `minecraft:rabbit_hide` | 6c | 8c / 4c | 32 |  | 砂漠・雪原・タイガ |
| ハニカム | `minecraft:honeycomb` | 15c | 18c / 12c | 32 |  | 平原 |
| ファントムの皮膜 | `minecraft:phantom_membrane` | 40c | 48c / 32c | 16 |  | オーバーワールドの全市場（レベル2〜）・エンド（レベル2〜） |
| アルマジロのウロコ | `minecraft:armadillo_scute` | 30c | 36c / 24c | 16 |  | サバンナ |
| ブリーズロッド | `minecraft:breeze_rod` | 60c | 72c / 48c | 8 |  | オーバーワールドの全市場（レベル3〜） |
| 氷玉 | `minecraft:ice_ball` | 8c | 10c / 6c | 32 |  | 雪原 |

## 道具・装備・日用品（27種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| 松明 | `minecraft:torch` | 3c | 4c / 2c | 128 | ○ | オーバーワールドの全市場・エンド |
| 本 | `minecraft:book` | 44c | 53c / 35c | 16 |  | オーバーワールドの全市場（レベル2〜） |
| 弓 | `minecraft:bow` | 19c | 23c / 15c | 8 |  | オーバーワールドの全市場（レベル2〜） |
| 盾 | `minecraft:shield` | 90c | 108c / 72c | 8 |  | オーバーワールドの全市場（レベル2〜） |
| 鉄の剣 | `minecraft:iron_sword` | 130c | 156c / 104c | 4 |  | オーバーワールドの全市場（レベル3〜） |
| ダイヤの剣 | `minecraft:diamond_sword` | 900c | 1,080c / 720c | 8 |  | オーバーワールドの全市場（レベル5〜） |
| ダイヤのヘルメット | `minecraft:diamond_helmet` | 2,250c | 2,700c / 1,800c | 4 |  | オーバーワールドの全市場（レベル5〜） |
| ダイヤのチェストプレート | `minecraft:diamond_chestplate` | 3,600c | 4,320c / 2,880c | 4 |  | オーバーワールドの全市場（レベル5〜） |
| ダイヤのレギンス | `minecraft:diamond_leggings` | 3,150c | 3,780c / 2,520c | 4 |  | オーバーワールドの全市場（レベル5〜） |
| ダイヤのブーツ | `minecraft:diamond_boots` | 1,800c | 2,160c / 1,440c | 4 |  | オーバーワールドの全市場（レベル5〜） |
| ダイヤのツルハシ | `minecraft:diamond_pickaxe` | 1,350c | 1,620c / 1,080c | 8 |  | オーバーワールドの全市場（レベル4〜） |
| ダイヤの斧 | `minecraft:diamond_axe` | 1,350c | 1,620c / 1,080c | 8 |  | オーバーワールドの全市場（レベル4〜） |
| ダイヤのクワ | `minecraft:diamond_hoe` | 900c | 1,080c / 720c | 8 |  | オーバーワールドの全市場（レベル4〜） |
| ダイヤのシャベル | `minecraft:diamond_shovel` | 450c | 540c / 360c | 8 |  | オーバーワールドの全市場（レベル4〜） |
| 鞍 | `minecraft:saddle` | 150c | 180c / 120c | 2 |  | オーバーワールドの全市場（レベル3〜） |
| 白色のベッド | `minecraft:white_bed` | 52c | 63c / 41c | 8 |  | オーバーワールドの全市場 |
| 鉄のツルハシ | `minecraft:iron_pickaxe` | 195c | 234c / 156c | 4 |  | オーバーワールドの全市場（レベル2〜） |
| 鉄の斧 | `minecraft:iron_axe` | 195c | 234c / 156c | 4 |  | オーバーワールドの全市場（レベル2〜） |
| 鉄のシャベル | `minecraft:iron_shovel` | 65c | 78c / 52c | 4 |  | オーバーワールドの全市場（レベル2〜） |
| 鉄のヘルメット | `minecraft:iron_helmet` | 320c | 384c / 256c | 4 |  | オーバーワールドの全市場（レベル3〜） |
| 鉄のチェストプレート | `minecraft:iron_chestplate` | 515c | 618c / 412c | 4 |  | オーバーワールドの全市場（レベル3〜） |
| 鉄のレギンス | `minecraft:iron_leggings` | 450c | 540c / 360c | 4 |  | オーバーワールドの全市場（レベル3〜） |
| 鉄のブーツ | `minecraft:iron_boots` | 255c | 306c / 204c | 4 |  | オーバーワールドの全市場（レベル3〜） |
| バケツ | `minecraft:bucket` | 192c | 231c / 153c | 8 |  | オーバーワールドの全市場（レベル2〜） |
| ハサミ | `minecraft:shears` | 128c | 154c / 102c | 8 |  | オーバーワールドの全市場（レベル2〜） |
| 矢 | `minecraft:arrow` | 2.5c | 3c / 2c | 128 | ○ | オーバーワールドの全市場・ネザー・エンド |
| 不死のトーテム | `minecraft:totem_of_undying` | 1,200c | 1,440c / 960c | 2 |  | オーバーワールドの全市場（レベル5〜） |

## 特殊（1種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| 経験値ボトル | `minecraft:experience_bottle` | 40c | 48c / 32c | 16 |  | オーバーワールドの全市場（レベル3〜）・エンド（レベル3〜） |

## ネザー（15種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| ネザークォーツ | `minecraft:quartz` | 12c | 15c / 9c | 32 |  | ネザー |
| グロウストーンダスト | `minecraft:glowstone_dust` | 10c | 12c / 8c | 32 |  | ネザー |
| ネザーウォート | `minecraft:nether_wart` | 8c | 10c / 6c | 32 | ○ | ネザー |
| マグマクリーム | `minecraft:magma_cream` | 70c | 84c / 56c | 16 |  | ネザー（レベル2〜） |
| ブレイズロッド | `minecraft:blaze_rod` | 60c | 72c / 48c | 8 |  | ネザー（レベル2〜）・エンド（レベル2〜） |
| ガストの涙 | `minecraft:ghast_tear` | 150c | 180c / 120c | 4 |  | ネザー（レベル3〜） |
| 金塊 | `minecraft:gold_nugget` | 9c | 11c / 7c | 32 |  | ネザー |
| ネザライトの欠片 | `minecraft:netherite_scrap` | 1,600c | 1,920c / 1,280c | 2 |  | ネザー（レベル5〜） |
| 真紅の幹 | `minecraft:crimson_stem` | 8c | 10c / 6c | 64 | ○ | ネザー |
| 歪んだ幹 | `minecraft:warped_stem` | 8c | 10c / 6c | 64 | ○ | ネザー |
| ソウルサンド | `minecraft:soul_sand` | 4c | 5c / 3c | 64 | ○ | ネザー |
| ブラックストーン | `minecraft:blackstone` | 3c | 4c / 2c | 64 | ○ | ネザー |
| 玄武岩 | `minecraft:basalt` | 3c | 4c / 2c | 64 | ○ | ネザー |
| マグマブロック | `minecraft:magma_block` | 20c | 24c / 16c | 32 |  | ネザー |
| シュルームライト | `minecraft:shroomlight` | 20c | 24c / 16c | 16 |  | ネザー（レベル2〜） |

## エンド（9種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| エンダーパール | `minecraft:ender_pearl` | 60c | 72c / 48c | 8 |  | オーバーワールドの全市場（レベル4〜）・ネザー（レベル3〜）・エンド |
| シュルカーの殻 | `minecraft:shulker_shell` | 400c | 480c / 320c | 4 |  | エンド（レベル3〜） |
| コーラスフルーツ | `minecraft:chorus_fruit` | 5c | 6c / 4c | 32 | ○ | エンド |
| エンダーアイ | `minecraft:ender_eye` | 112c | 135c / 89c | 8 |  | エンド（レベル2〜） |
| エンドストーン | `minecraft:end_stone` | 4c | 5c / 3c | 64 | ○ | エンド |
| コーラスフラワー | `minecraft:chorus_flower` | 30c | 36c / 24c | 8 |  | エンド（レベル2〜） |
| エンドロッド | `minecraft:end_rod` | 20c | 24c / 16c | 16 |  | エンド（レベル2〜） |
| ドラゴンブレス | `minecraft:dragon_breath` | 150c | 180c / 120c | 4 |  | エンド（レベル4〜） |
| エリトラ | `minecraft:elytra` | 4,800c | 5,760c / 3,840c | 2 |  | エンド（レベル5〜） |

## 花（20種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| タンポポ | `minecraft:dandelion` | 3c | 4c / 2c | 64 | ○ | 平原・既定 |
| ポピー | `minecraft:poppy` | 3c | 4c / 2c | 64 | ○ | 平原・既定 |
| フランスギク | `minecraft:oxeye_daisy` | 4c | 5c / 3c | 64 | ○ | 平原 |
| ヒナソウ | `minecraft:azure_bluet` | 4c | 5c / 3c | 64 | ○ | 平原 |
| ヤグルマギク | `minecraft:cornflower` | 4c | 5c / 3c | 64 | ○ | 平原 |
| 赤いチューリップ | `minecraft:red_tulip` | 4c | 5c / 3c | 64 | ○ | 平原・タイガ |
| 橙色のチューリップ | `minecraft:orange_tulip` | 4c | 5c / 3c | 64 | ○ | 平原・タイガ |
| 白いチューリップ | `minecraft:white_tulip` | 4c | 5c / 3c | 64 | ○ | 平原・タイガ |
| ピンクのチューリップ | `minecraft:pink_tulip` | 4c | 5c / 3c | 64 | ○ | 平原・タイガ |
| スズラン | `minecraft:lily_of_the_valley` | 5c | 6c / 4c | 32 | ○ | 雪原・タイガ |
| ヒスイラン | `minecraft:blue_orchid` | 6c | 8c / 4c | 32 | ○ | 沼地 |
| アリウム | `minecraft:allium` | 6c | 8c / 4c | 32 | ○ | 平原 |
| サボテンの花 | `minecraft:cactus_flower` | 5c | 6c / 4c | 32 | ○ | 砂漠・サバンナ |
| ヒマワリ | `minecraft:sunflower` | 6c | 8c / 4c | 32 | ○ | 平原（レベル2〜）・サバンナ（レベル2〜） |
| ライラック | `minecraft:lilac` | 6c | 8c / 4c | 32 | ○ | 平原（レベル2〜）・サバンナ（レベル2〜） |
| バラの低木 | `minecraft:rose_bush` | 6c | 8c / 4c | 32 | ○ | 平原（レベル2〜）・サバンナ（レベル2〜） |
| ボタン | `minecraft:peony` | 6c | 8c / 4c | 32 | ○ | 平原（レベル2〜）・サバンナ（レベル2〜） |
| トーチフラワー | `minecraft:torchflower` | 40c | 48c / 32c | 8 |  | オーバーワールドの全市場（レベル3〜） |
| ウツボカズラ | `minecraft:pitcher_plant` | 40c | 48c / 32c | 8 |  | オーバーワールドの全市場（レベル3〜） |
| ウィザーローズ | `minecraft:wither_rose` | 60c | 72c / 48c | 4 |  | オーバーワールドの全市場（レベル4〜）・ネザー（レベル2〜） |

## 海の品（6種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| イカスミ | `minecraft:ink_sac` | 6c | 8c / 4c | 32 |  | 海辺 |
| 輝くイカスミ | `minecraft:glow_ink_sac` | 15c | 18c / 12c | 32 |  | 海辺（レベル2〜） |
| プリズマリンの欠片 | `minecraft:prismarine_shard` | 8c | 10c / 6c | 32 |  | 海辺 |
| オウムガイの殻 | `minecraft:nautilus_shell` | 80c | 96c / 64c | 8 |  | オーバーワールドの全市場（レベル3〜） |
| 海洋の心 | `minecraft:heart_of_the_sea` | 800c | 960c / 640c | 2 |  | オーバーワールドの全市場（レベル5〜）・海辺（レベル4〜） |
| トライデント | `minecraft:trident` | 1,800c | 2,160c / 1,440c | 2 |  | オーバーワールドの全市場（レベル5〜） |

## 名産品（12種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| 香辛料 | `ak_trade_expansion:spice` | 30c | 36c / 24c | 16 |  | 砂漠の村で売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠） |
| チーズ | `ak_trade_expansion:cheese` | 24c | 29c / 19c | 16 |  | 平原の村で売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠） |
| 草木染めの布 | `ak_trade_expansion:dyed_cloth` | 28c | 34c / 22c | 16 |  | サバンナの村で売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠） |
| 毛皮 | `ak_trade_expansion:fur` | 32c | 39c / 25c | 16 |  | 雪原の村で売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠） |
| ベリーのジャム | `ak_trade_expansion:berry_jam` | 22c | 27c / 17c | 16 |  | タイガの村で売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠） |
| コーヒー豆 | `ak_trade_expansion:coffee_beans` | 26c | 32c / 20c | 16 |  | ジャングルの市場で売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠） |
| 薬草 | `ak_trade_expansion:herbs` | 20c | 24c / 16c | 16 |  | 沼地の市場で売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠） |
| 真珠 | `ak_trade_expansion:pearl` | 60c | 72c / 48c | 16 |  | 海辺の市場で売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠） |
| 火炎唐辛子 | `ak_trade_expansion:blaze_pepper` | 80c | 96c / 64c | 16 |  | default_the_netherで売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠） |
| 深紅のトリュフ | `ak_trade_expansion:crimson_truffle` | 110c | 132c / 88c | 16 |  | default_the_netherで売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠） |
| コーラスの砂糖漬け | `ak_trade_expansion:chorus_candy` | 120c | 144c / 96c | 16 |  | default_the_endで売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠） |
| 虚空のガラス細工 | `ak_trade_expansion:ender_glass` | 160c | 192c / 128c | 16 |  | default_the_endで売る。オーバーワールドのほかの市場は買い取るだけ（商品数とは別枠） |

## 遺物（84種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| 射手の壺の欠片 | `minecraft:archer_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 砂漠の村・砂漠・荒野の市場が買い取るだけ（商品数とは別枠） |
| 鉱夫の壺の欠片 | `minecraft:miner_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 砂漠の村・砂漠・荒野の市場が買い取るだけ（商品数とは別枠） |
| 宝物の壺の欠片 | `minecraft:prize_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 砂漠の村・砂漠・荒野の市場が買い取るだけ（商品数とは別枠） |
| 頭蓋骨の壺の欠片 | `minecraft:skull_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 砂漠の村・砂漠・荒野の市場が買い取るだけ（商品数とは別枠） |
| 両腕を上げた人の壺の欠片 | `minecraft:arms_up_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 砂漠の村・砂漠・荒野の市場が買い取るだけ（商品数とは別枠） |
| 醸造家の壺の欠片 | `minecraft:brewer_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 砂漠の村・砂漠・荒野の市場が買い取るだけ（商品数とは別枠） |
| 釣り人の壺の欠片 | `minecraft:angler_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 海辺の市場が買い取るだけ（商品数とは別枠） |
| 剣の壺の欠片 | `minecraft:blade_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 海辺の市場が買い取るだけ（商品数とは別枠） |
| 探検家の壺の欠片 | `minecraft:explorer_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 海辺の市場が買い取るだけ（商品数とは別枠） |
| 哀悼者の壺の欠片 | `minecraft:mourner_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 海辺の市場が買い取るだけ（商品数とは別枠） |
| 富の壺の欠片 | `minecraft:plenty_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 海辺の市場が買い取るだけ（商品数とは別枠） |
| 木陰の壺の欠片 | `minecraft:shelter_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 海辺の市場が買い取るだけ（商品数とは別枠） |
| 鼻を鳴らす動物の壺の欠片 | `minecraft:snort_pottery_sherd` | 80c | 買えない / 64c | 0 |  | 海辺の市場が買い取るだけ（商品数とは別枠） |
| 炎の壺の欠片 | `minecraft:burn_pottery_sherd` | 100c | 買えない / 80c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 脅威の壺の欠片 | `minecraft:danger_pottery_sherd` | 100c | 買えない / 80c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 友の壺の欠片 | `minecraft:friend_pottery_sherd` | 100c | 買えない / 80c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 心の壺の欠片 | `minecraft:heart_pottery_sherd` | 100c | 買えない / 80c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 傷心の壺の欠片 | `minecraft:heartbreak_pottery_sherd` | 100c | 買えない / 80c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 遠吠えの壺の欠片 | `minecraft:howl_pottery_sherd` | 100c | 買えない / 80c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 麦束の壺の欠片 | `minecraft:sheaf_pottery_sherd` | 100c | 買えない / 80c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 渦巻きの壺の欠片 | `minecraft:flow_pottery_sherd` | 90c | 買えない / 72c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| 風巻く者の壺の欠片 | `minecraft:guster_pottery_sherd` | 90c | 買えない / 72c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| 斧の壺の欠片 | `minecraft:scrape_pottery_sherd` | 90c | 買えない / 72c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（砂丘風の装飾） | `minecraft:dune_armor_trim_smithing_template` | 200c | 買えない / 160c | 0 |  | 砂漠の村・砂漠・荒野の市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（海洋風の装飾） | `minecraft:coast_armor_trim_smithing_template` | 200c | 買えない / 160c | 0 |  | 海辺の市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（潮流風の装飾） | `minecraft:tide_armor_trim_smithing_template` | 400c | 買えない / 320c | 0 |  | 海辺の市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（大自然風の装飾） | `minecraft:wild_armor_trim_smithing_template` | 200c | 買えない / 160c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（ヴェックス風の装飾） | `minecraft:vex_armor_trim_smithing_template` | 400c | 買えない / 320c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（先駆者風の装飾） | `minecraft:wayfinder_armor_trim_smithing_template` | 200c | 買えない / 160c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（主人風の装飾） | `minecraft:host_armor_trim_smithing_template` | 200c | 買えない / 160c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（牧者風の装飾） | `minecraft:raiser_armor_trim_smithing_template` | 200c | 買えない / 160c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（職人風の装飾） | `minecraft:shaper_armor_trim_smithing_template` | 200c | 買えない / 160c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（監獄風の装飾） | `minecraft:ward_armor_trim_smithing_template` | 400c | 買えない / 320c | 0 |  | 山・雪原の市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（静寂の装飾） | `minecraft:silence_armor_trim_smithing_template` | 600c | 買えない / 480c | 0 |  | 山・雪原の市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（略奪者風の装飾） | `minecraft:sentry_armor_trim_smithing_template` | 200c | 買えない / 160c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（エンダーアイ風の装飾） | `minecraft:eye_armor_trim_smithing_template` | 400c | 買えない / 320c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（旋風の装飾） | `minecraft:flow_armor_trim_smithing_template` | 200c | 買えない / 160c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（ネジ止め風の装飾） | `minecraft:bolt_armor_trim_smithing_template` | 200c | 買えない / 160c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（あばら模様の装飾） | `minecraft:rib_armor_trim_smithing_template` | 200c | 買えない / 160c | 0 |  | ネザーの市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（ブタの鼻風の装飾） | `minecraft:snout_armor_trim_smithing_template` | 200c | 買えない / 160c | 0 |  | ネザーの市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（ネザライト強化） | `minecraft:netherite_upgrade_smithing_template` | 300c | 買えない / 240c | 0 |  | ネザーの市場が買い取るだけ（商品数とは別枠） |
| 鍛冶型（尖塔風の装飾） | `minecraft:spire_armor_trim_smithing_template` | 400c | 買えない / 320c | 0 |  | エンドの市場が買い取るだけ（商品数とは別枠） |
| レコード（C418 - 13） | `minecraft:music_disc_13` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（C418 - cat） | `minecraft:music_disc_cat` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（C418 - blocks） | `minecraft:music_disc_blocks` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（C418 - chirp） | `minecraft:music_disc_chirp` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（C418 - far） | `minecraft:music_disc_far` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（C418 - mall） | `minecraft:music_disc_mall` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（C418 - mellohi） | `minecraft:music_disc_mellohi` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（C418 - stal） | `minecraft:music_disc_stal` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（C418 - strad） | `minecraft:music_disc_strad` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（C418 - ward） | `minecraft:music_disc_ward` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（C418 - 11） | `minecraft:music_disc_11` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（C418 - wait） | `minecraft:music_disc_wait` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（Lena Raine - otherside） | `minecraft:music_disc_otherside` | 250c | 買えない / 200c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（Lena Raine - Creator） | `minecraft:music_disc_creator` | 250c | 買えない / 200c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（Lena Raine - Creator（オルゴール）） | `minecraft:music_disc_creator_music_box` | 250c | 買えない / 200c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（Aaron Cherof - Precipice） | `minecraft:music_disc_precipice` | 250c | 買えない / 200c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（fingerspit - Bounce） | `minecraft:music_disc_bounce` | 250c | 買えない / 200c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（Hyper Potions - Flurry） | `minecraft:music_disc_flurry` | 250c | 買えない / 200c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（Hyper Potions - Lava Chicken） | `minecraft:music_disc_lava_chicken` | 250c | 買えない / 200c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| レコード（Aaron Cherof - Relic） | `minecraft:music_disc_relic` | 250c | 買えない / 200c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| レコード（Samuel Åberg - 5） | `minecraft:music_disc_5` | 250c | 買えない / 200c | 0 |  | 山・雪原の市場が買い取るだけ（商品数とは別枠） |
| レコードの破片 | `minecraft:disc_fragment_5` | 40c | 買えない / 32c | 0 |  | 山・雪原の市場が買い取るだけ（商品数とは別枠） |
| レコード（Lena Raine - Pigstep） | `minecraft:music_disc_pigstep` | 250c | 買えない / 200c | 0 |  | ネザーの市場が買い取るだけ（商品数とは別枠） |
| レコード（Amos Roddy - Tears） | `minecraft:music_disc_tears` | 250c | 買えない / 200c | 0 |  | ネザーの市場が買い取るだけ（商品数とは別枠） |
| 試練の鍵 | `minecraft:trial_key` | 25c | 買えない / 20c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| 不吉な試練の鍵 | `minecraft:ominous_trial_key` | 120c | 買えない / 96c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| ヘビーコア | `minecraft:heavy_core` | 700c | 買えない / 560c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| メイス | `minecraft:mace` | 900c | 買えない / 720c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| エンチャントされた金のリンゴ | `minecraft:enchanted_golden_apple` | 1,500c | 買えない / 1,200c | 0 |  | オーバーワールドの全市場が買い取るだけ（商品数とは別枠） |
| 残響の欠片 | `minecraft:echo_shard` | 60c | 買えない / 48c | 0 |  | 山・雪原の市場が買い取るだけ（商品数とは別枠） |
| 砂の王の杯 | `ak_trade_expansion:antique_goblet` | 250c | 買えない / 200c | 0 |  | 砂漠の村・砂漠・荒野の市場が買い取るだけ（商品数とは別枠） |
| 海の民の首飾り | `ak_trade_expansion:antique_necklace` | 250c | 買えない / 200c | 0 |  | 海辺の市場が買い取るだけ（商品数とは別枠） |
| 旅路の土偶 | `ak_trade_expansion:antique_figurine` | 300c | 買えない / 240c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 深き都の仮面 | `ak_trade_expansion:antique_mask` | 400c | 買えない / 320c | 0 |  | 山・雪原の市場が買い取るだけ（商品数とは別枠） |
| 砂の王の護符 | `ak_trade_expansion:antique_scarab` | 300c | 買えない / 240c | 0 |  | 砂漠の村・砂漠・荒野の市場が買い取るだけ（商品数とは別枠） |
| 砂の王の石板 | `ak_trade_expansion:antique_tablet` | 300c | 買えない / 240c | 0 |  | 砂漠の村・砂漠・荒野の市場が買い取るだけ（商品数とは別枠） |
| 海の民の法螺貝 | `ak_trade_expansion:antique_conch` | 300c | 買えない / 240c | 0 |  | 海辺の市場が買い取るだけ（商品数とは別枠） |
| 海の民の羅針盤 | `ak_trade_expansion:antique_compass` | 300c | 買えない / 240c | 0 |  | 海辺の市場が買い取るだけ（商品数とは別枠） |
| 旅路の鈴 | `ak_trade_expansion:antique_bell` | 350c | 買えない / 280c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 旅路の灯火皿 | `ak_trade_expansion:antique_lamp` | 350c | 買えない / 280c | 0 |  | 森・タイガ・ジャングルの市場が買い取るだけ（商品数とは別枠） |
| 深き都の鍵 | `ak_trade_expansion:antique_key` | 450c | 買えない / 360c | 0 |  | 山・雪原の市場が買い取るだけ（商品数とは別枠） |
| 深き都の宝珠 | `ak_trade_expansion:antique_orb` | 450c | 買えない / 360c | 0 |  | 山・雪原の市場が買い取るだけ（商品数とは別枠） |

## 補助コイン（2種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| エメラルド貨 | `ak_trade_expansion:emerald_coin` | 5c（10個あたり） | 買えない / 4c | 0 |  | すべての市場（商品数とは別枠） |
| 古い金貨 | `ak_trade_expansion:ancient_coin` | 60c | 買えない / 48c | 0 |  | すべての市場（商品数とは別枠） |

## 許可状（3種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| 開拓の許可状 | `ak_trade_expansion:settlement_permit` | 1,250c | 1,500c / 売れない | 2 |  | すべての市場（商品数とは別枠） |
| 遠征の許可証 | `ak_trade_expansion:expedition_permit` | 300c | 360c / 売れない | 4 |  | AK Spare Earth を入れている時、すべての市場（商品数とは別枠） |
| 遠征の保険証 | `ak_trade_expansion:expedition_insurance` | 250c | 300c / 売れない | 4 |  | AK Spare Earth を入れている時、すべての市場（商品数とは別枠） |

