# AK Trade Expansion 商品一覧

同梱の商品は159種（名産品12種を含む）と、補助コインのエメラルド貨です。1つの市場が扱うのはこのうち10〜20種（村に屋根つき市場があると +2）で、どれが並ぶかは市場の種類（地域・次元）と規模（レベル）で抽選されます。肉と魚は生のものだけを扱います（焼いた物は扱いません）。ほかに毎日1〜2品、その市場がふだん扱わない商品が「本日の掘り出し物」として並びます。

- **買値／売値** は平常時（相場のずれが0）の目安です。実際の価格は市場ごとのばらつき（±15%）、地域の価格倍率、品不足、村の流行、商会の動き、天気（雨続き）、売買による相場の動きで変わります。
- 金のニンジン・パンプキンパイ・盾・本のように**いくつかの素材を組み合わせて作る品**は、素材の合計の約 1.25 倍の値段なので、素材のまま売るより作って売るほうが儲かります（パン・ガラス・防具のように1種類の素材から作る品は儲かりません）。
- **在庫** は平常時の在庫（目標在庫）です。上限はその2倍（ダイヤの剣・エメラルド貨は個別に設定）。
- **消耗品** は在庫と相場が早く戻る商品です（README の「[相場のしくみ](../README.md#相場のしくみ)」）。
- **並ぶ市場** の「オーバーワールドの全市場」は、どの地域の市場でも抽選の候補になる日用品・高級品です。「（レベルN〜）」はその規模以上の市場だけで並ぶことを表します。地元の特産として、ほかより低いレベルから並ぶ地域は個別に書いています。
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

## 植物・地域の特産（7種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| サボテン | `minecraft:cactus` | 4c | 5c / 3c | 64 | ○ | 砂漠 |
| スイートベリー | `minecraft:sweet_berries` | 6c | 8c / 4c | 32 | ○ | 雪原・タイガ |
| カカオ豆 | `minecraft:cocoa_beans` | 8c | 10c / 6c | 32 | ○ | ジャングル |
| スイレンの葉 | `minecraft:lily_pad` | 5c | 6c / 4c | 32 | ○ | 沼地 |
| 氷 | `minecraft:ice` | 6c | 8c / 4c | 32 | ○ | 雪原 |
| サトウキビ | `minecraft:sugar_cane` | 5c | 6c / 4c | 64 | ○ | オーバーワールドの全市場 |
| 氷塊 | `minecraft:packed_ice` | 55c | 66c / 44c | 16 |  | 雪原 |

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

## 補助コイン（2種）

| 名前 | ID | 基準 | 買値 / 売値 | 在庫 | 消耗品 | 並ぶ市場 |
|---|---|---|---|---|---|---|
| エメラルド貨 | `ak_trade_expansion:emerald_coin` | 5c（10個あたり） | 買えない / 4c | 0 |  | すべての市場（商品数とは別枠） |
| 古い金貨 | `ak_trade_expansion:ancient_coin` | 60c | 買えない / 48c | 0 |  | すべての市場（商品数とは別枠） |

