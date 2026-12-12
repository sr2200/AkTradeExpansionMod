# ゲーム内の自動テストの結果

`autotest.bat`（`Source/TradeExpansion`）が作る生成物です。手で直さないでください。結果はチェックリスト（`ingame-checklist.md`）の各項目にも書き込まれます。

- サーバー：バージョン 0.5.1-dev.3+26.4、2026-12-12 14:03、5 件中 0 件失敗
- クライアント：バージョン 0.4.1-dev.14+26.4、2026-12-12 07:41、162 件中 2 件失敗
- クライアント（Mod Menu・YACL なし）：バージョン 0.4.1-dev.14+26.4、2026-12-12 07:26、3 件中 0 件失敗
- クライアント（Mod Menu だけ）：バージョン 0.4.1-dev.14+26.4、2026-12-12 07:26、2 件中 0 件失敗
- クライアント（YACL だけ）：バージョン 0.4.1-dev.14+26.4、2026-12-12 07:26、2 件中 0 件失敗
- クライアント（JEI）：バージョン 0.4.1-dev.14+26.4、2026-12-12 07:27、8 件中 0 件失敗
- クライアント（Xaero's Minimap）：バージョン 0.4.1-dev.14+26.4、2026-12-12 07:26、2 件中 0 件失敗
- クライアント（建物の画像）：バージョン 0.3.17、2026-11-23 16:05、2 件中 0 件失敗
- チェックリスト 467 項目のうち、今回 自動で完了 123・一部を確認 116・失敗 3

## 失敗した項目

- 14-1・14-5 `dedicated_server_one_player`（クライアント）：after disconnecting, trade.maxPerTransaction is 48, not the client's own 64
- 13-2 `dedicated_server_one_player`（クライアント）：after disconnecting, trade.maxPerTransaction is 48, not the client's own 64

## すべての項目

| 項目 | テスト | 側 | 結果 | 確認した範囲 |
|---|---|---|---|---|
| 48-7 | `station_building_is_a_station` | サーバー | ✔ | 駅舎が建つと、その敷地の中のチェスト付きトロッコを駅として数え（出発の市場がその市場になる）、建つ前は数えないこと（駅舎のホームのレールを実際に走らせてはいない） |
| 48-2・48-3・48-4・48-5・48-6・48-8・48-9・48-10・49-2・49-3 | `railway` | サーバー | ✔ | 2つの市場（600ブロック、遠い方の端を 400 にした設定で連動 0%）で、Aの市場の中に駅を置くと「駅：市場名」と作り方が出て、市場の外では「市場の範囲の外」と出て、プレイヤーが乗ったトロッコが駅の横に来ると「出ました」とAが記録され、Bの駅に着いたことにすると「鉄道の交易路ができました」と出て進捗「鉄路」が付き、Aで売った相場の変化の 85% がBに伝わり、Aの掲示板に（半径 512 より遠い）Bが鉄道（85%・あと 14 日）つきで出て、駅のしゃがんで右クリックと market info に鉄道が出て、保存データを書き出して読み直しても残り、人が乗らない普通のトロッコは数えず、チェスト付きトロッコは数え、時間がかかりすぎた走行は「時間がかかりすぎた」で数えず、市場の時計を 10.5 日進めると連動が 67.5% に弱まり（しゃがんで右クリックで黄色の行）、もう一度走ると 85% に戻り、14 日進めると鉄道がなくなり、交易路の上限を 1 本にしても鉄道は残り、0 本にすると「上限を超える」となり、route.enabled を OFF にすると駅が働かないこと（Bの駅は置かず、着いたことは RailService.pass で起こした。実際の線路を走らせてはいない） |
| 50-2・50-3・50-4・50-5・50-6・50-7・50-8 | `waybill` | サーバー | ✔ | 2つの市場（600ブロック）で、送り状を右クリックすると名前が書かれ、ほかの人の送り状は書き換えられず、送り状を持ってBの駅を右クリックすると行き先がBになり、しゃがんで右クリックで行き先が消え、チェスト付きトロッコ（送り状・Bあての荷箱・品）をAの駅からBの駅に着いたことにすると、荷箱がなくなって報酬と保証金が口座に入り、Bが買い取る品が手数料 5% を引いた額で売れて口座に入り、付加情報のある品は残り、チャットに「【送り状】」が出て、Bの駅に止まったままのトロッコはもう売らず、行き先のない送り状では荷箱だけ届けて品を売らず、送り状のないトロッコは何もせず、オフライン（いないプレイヤー）の送り状でもその人の口座に入り、期限切れの荷箱は届けず、freight.waybill を OFF にすると何もしないこと（着いたことは RailService.pass で起こした。実際の線路は走らせていない） |
| 51-1・51-2・51-3・51-4・51-5・51-7 | `coach` | サーバー | ✔ | 鉄道でつながった2つの市場（600ブロック）に駅を置き、Aの駅を右クリックすると乗合馬車の画面にB（鉄道・運賃 40c）が出て、しゃがんで右クリックするとチャットに鉄道の説明が出て、「乗る」でお金が 40c 減ってBの駅の横に着き、チャットに「着きました」が出て、すぐにもう一度乗ろうとすると「少し待って」になり、商品を持つと運賃が上がって前の運賃では「値段が変わった」になり、シュルカーボックスの中の荷箱でも乗れず、駅から離れると「遠い」、お金が足りないと乗れず、保存データを書き出して読み直しても駅の位置が残り、Bの駅のブロックを壊すとBが行き先から消え、鉄道がなくなると行き先がなくなり、freight.coach を OFF にすると右クリックで鉄道の説明が出ること |
| 14-4 | `log_has_no_mod_errors` | サーバー | ✔ | テスト用サーバー（専用サーバーではない）のログに本 Mod のエラーが出ないことのみ |
| 1-2 | `startup_with_modmenu_yacl` | クライアント | ✔ | 全部 |
| 1-3 | `config_screen_tabs` | クライアント | ✔ | 設定画面が開き、各タブに切り替えられることのみ（表示は画像で確認） |
| 1-3 | `layout_config_screen` | クライアント | ✔ | タイトル画面から開いた設定画面の各タブの文字が重ならず、画面からはみ出さず、翻訳キーがそのまま出ないこと（日本語と英語、854×480 と 1920×1080）。タイトル画面では「追加の商品と消耗品」が押せないこと |
| 2-8 | `stall_place_and_open` | クライアント | ✔ | 全部 |
| 1-4 | `creative_tab` | クライアント | ✔ | 全部 |
| 1-5 | `item_tooltips` | クライアント | ✔ | 全部 |
| 21-2 | `cargo_tooltip` | クライアント | ✔ | 荷箱の説明に中身・届け先・場所（ネザーなら「（ネザー）」）・報酬と保証金・依頼元・残り時間が出ること |
| 21-8 | `cargo_tooltip` | クライアント | ✔ | 期限を過ぎた荷箱の説明が赤い「期限切れ（届けられません）」になり、残り時間が消えること |
| 2-2 | `placement_hint` | クライアント | ✔ | 全部 |
| 3-10 | `buy_with_screen_buttons` | クライアント | ✔ | 全部 |
| 2-9・2-10 | `buy_with_screen_buttons` | クライアント | ✔ | 交易画面のボタン（数量 1・8＋・64、購入する）で、合計が数量で変わり、表示どおりの額で買えること（「最大」・財布へのお釣りは見ていない） |
| 3-1 | `price_arrows` | クライアント | ✔ | 全部 |
| 3-4 | `balance_display` | クライアント | ✔ | 全部 |
| 3-5 | `balance_position_setting` | クライアント | ✔ | 全部 |
| 3-8・3-9 | `row_states` | クライアント | ✔ | 全部 |
| 3-7・23-11 | `row_states` | クライアント | ✔ | 全部 |
| 3-2・3-3 | `row_meter_and_graph` | クライアント | ✔ | 全部 |
| 23-2・24-2 | `row_rival_and_trend_tooltips` | クライアント | ✔ | 全部 |
| 3-11 | `max_with_exact_money` | クライアント | ✔ | 全部 |
| 2-9・2-10 | `max_and_change` | クライアント | ✔ | 全部 |
| 2-14 | `shift_confirm_all` | クライアント | ✔ | 全部 |
| 5-7 | `special_and_emerald_rows` | クライアント | ✔ | 本日の掘り出し物の行の名前に★が付いて水色になり、ツールチップに説明が出ること（入れ替わり・レベルごとの数はサーバーのテストで見ている） |
| 5-2 | `special_and_emerald_rows` | クライアント | ✔ | 売却タブのエメラルド貨の行が「4c/10」のように10枚あたりの値段で、選ぶと数量が「1 (10)」と10枚単位になること（ネザー・エンド・前のバージョンの市場は見ていない） |
| 14-2 | `other_player_buys` | クライアント | ✔ | サーバーに足した2人目のプレイヤー（同じ屋台の画面を開いている）が10個買うと、開いたままの画面の行の値段と在庫がすぐ変わること（本物の2人では見ていない） |
| 16-3 | `regular_customer_prices` | クライアント | ✔ | 全部 |
| 23-10 | `price_changed_message` | クライアント | ✔ | 選んだ品の値段をサーバーで変えてから（日をまたいで商会や流行が動いた時の代わり）表示どおりの額で買うと、赤い「価格が変動しました…」が出て、品もお金も動かず、画面が最新の値段になること |
| 2-13 | `sell_slot_selects_good` | クライアント | ✔ | 全部 |
| 2-19 | `shift_click_sell_slot` | クライアント | ✔ | 全部 |
| 16-1・24-1 | `title_reputation_trends` | クライアント | ✔ | 全部 |
| 24-1b | `trend_position_setting` | クライアント | ✔ | 全部 |
| 16-11 | `debug_tooltip` | クライアント | ✔ | 全部 |
| 23-3・23-4・24-4 | `board_news_and_markets` | クライアント | ✔ | 全部 |
| 9-1 | `board_news_and_markets` | クライアント | ✔ | 市場の行に名前と方角・距離が出て、ニュースから開いた市場の商品の一覧に列の見出し（列とずれていない、マウスで説明）があり、ホイールで最後の商品まで見えること（市場一覧の並び・買値以外の説明は見ていない） |
| 9-1b | `board_deals` | クライアント | ✔ | 全部 |
| 20-5 | `map_coordinates_to_chat` | クライアント | ✔ | JourneyMap なしで「この市場の座標」が掲示板の市場の一覧に出て、押すとこの市場の名前と座標が自分のチャットに出る（クリックでコピー）こと。市場を選ぶと消えること（近くに市場が無い時は見ていない） |
| 20-1 | `map_coordinates_to_chat` | クライアント | ✔ | JourneyMap なしで、選んだ市場の「座標を表示」を押すと、市場名と座標が自分のチャットに出て、クリックで座標がコピーされること（マルチの他のプレイヤーは見ていない） |
| 19-4 | `list_scrollbars` | クライアント | ✔ | 全部 |
| 9-1 | `board_market_list` | クライアント | ✔ | 全部 |
| 10-1 | `board_market_list` | クライアント | ✔ | サーバーで付けた市場の名前（名札と同じ処理）が、ほかの村の掲示板の市場の行と、選んだ市場の題に出ること（名札を使う操作・チャット・名札が減ることはサーバーのテストで見ている） |
| 29-11 | `board_theater_trends` | クライアント | ✔ | 野外劇場の村の流行の倍率（人気は 1+(m−1)×1.5、余り気味は 1−(1−m)÷1.5）が、ほかの村の掲示板の市場の行のツールチップと、その村の交易画面の「流行」のツールチップに出ること（値段への効きはサーバーのテストで見ている） |
| 20-5 | `board_no_markets` | クライアント | ✔ | 近くに市場が無い時（board.radius 150）も「この市場の座標」が出て、押すとこの市場の名前と座標が自分のチャットに出ること（JourneyMap なし） |
| 35-2 | `board_no_markets` | クライアント | ✔ | 1人用の世界で、近くに市場が無い時の「半径 ◯ ブロック以内にほかの市場はありません」の数字が board.radius で、酒場のある村ではサーバーが使った半径（tavernBoardMultiplier 倍）になること（サーバーと自分の設定が違う時は見ていない） |
| 47-2・47-3 | `board_market_event` | クライアント | ✔ | この市場で進んでいるイベントと、400 ブロック東の市場の明日からのイベント（予報）が、掲示板の一番上に近い順に並び、見出し（値下がりは緑・値上がりは赤）と「この市場 あと N 日」「東 400m 明日から」が重ならずに出て、ツールチップに名前・説明・中心の倍率・「始まってから3日かけて…」・この市場の値段も動くこと・クリックで開けることが出て、クリックでその市場の商品が開くこと。交易画面のイベントの品の行のツールチップに「豊作：基準価格 ×0.9x（あと N 日）」が色つきで出ること。日本語と英語、854×480 と 1920×1080 の GUI 1〜4 で掲示板の文字が重ならず、はみ出さず、ツールチップが画面に収まること（品のアイコンの見た目・前の日のチャット・中心から離れた市場の倍率は見ていない。チャットと倍率はサーバーのテストで見ている） |
| 9-5 | `shortage_left_and_vigor` | クライアント | ✔ | 5個売った品不足の品の行のツールチップに、オレンジの品不足の行の下に灰色で「あと N 個売ると品不足が満たされ、村が育つ」が出ること（売って満たすこと・チャットはサーバーのテストで見ている） |
| 9-6 | `shortage_left_and_vigor` | クライアント | ✔ | 「発展」タブの上の行に「元気 N」が点数と段階の間に重ならずに出て、80 は緑・30 は黄・10 は赤になり、マウスで元気・50 より下の時だけ「貯まる発展度が ×0.9N」・満たした回数とあと何回で村人が来るか・説明が出ること（元気が下がること・上がることはサーバーのテストで見ている） |
| 39-9 | `school_outlook` | クライアント | ✔ | 学舎のある村の交易画面で、品不足の品と流行の品の行のツールチップ、「流行」のツールチップに「学舎の見立て：…はあと N 日で入れ替わります」が出て（日本語と英語、854×480 と 1920×1080 の GUI 1〜4 で画面に収まる）、品を決めた運び屋を雇う時の行き先（品不足と流行の村）のツールチップに「学舎の見立て（行き先の相場）：」と品不足・流行の倍率と残り日数が出ること（商会の動きの行は見ていない） |
| 30-1 | `goods_names` | クライアント | ✔ | 交易画面と掲示板に並ぶ品（このワールドの市場の品と、市場に足した新しい商品：エリトラ・トライデント・ダイヤのツルハシとチェストプレート）の名前が翻訳されていて、正しいアイテムで、耐久値のある品が新品で並ぶこと（アイコンの見た目は画像で見る。JEI／REI は viewer_new_goods で見る） |
| 26-2 | `staff_needs_reputation` | クライアント | ✔ | 全部 |
| 18-1・31-2 | `sell_all_box` | クライアント | ✔ | 全部 |
| 18-2 | `sell_all_box` | クライアント | ✔ | 行のクリックで除外が切り替わって合計が変わり、開き直しても残ること（道具・防具が最初から除外なのは、市場が買い取る道具・防具がある時だけ見る） |
| 18-2・18-3 | `sell_all_tools_and_sale` | クライアント | ✔ | 全部 |
| 18-4・18-5 | `sell_all_limits_and_other_player` | クライアント | ✔ | 全部 |
| 31-1 | `goods_order` | クライアント | ✔ | 全部 |
| 22-20・22-21・31-3 | `town_tab` | クライアント | ✔ | 全部 |
| 28-1・29-1・34-1・34-2 | `town_tab` | クライアント | ✔ | 噴水広場・公園を含む23種類の建物が出て、入りきらない時はホイールでスクロールでき、スクロールした後もクリックで正しい建物が選ばれること。行のツールチップに大きさ、選んだ建物の名前の右に大きさが出て、マウスで詳しい大きさが出ること（倉庫で。砂漠と平原の高さの違い・行の見え方は画像で見る） |
| 8-6 | `exchange_tab` | クライアント | ✔ | 全部 |
| 7-4 | `wallet_screen` | クライアント | ✔ | 全部 |
| 7-12 | `wallet_offhand_and_limits` | クライアント | ✔ | 全部 |
| 40-12・40-15 | `notebook_screen` | クライアント | ✔ | 1週間分の記録（長い名前の品6つ）と価格メモを入れた手帳が使うキーで開き、「今日」に今日の売上、「昨日」に昨日の売上が出て（「昨日」に日報のボタンは無い）、4つのタブ（雇い人は除く）とも文字が重ならず、ボタンに重ならず、手帳の紙からはみ出さないこと（日本語と英語、854×480 と 1920×1080 の GUI 2・4・自動）。ツールチップは見ていない |
| 40-2 | `notebook_screen` | クライアント | ✔ | 手帳を使うキー（右クリック）で手帳の画面が開くこと（タブの切り替えの見え方は画像で見る） |
| 40-9 | `notebook_price_notes` | クライアント | ✔ | 2つの市場（ここで安く、もう1つで高い品がある）の値段を書き留めた手帳の価格メモで、左の品が差の大きい順に並び、品を選ぶと緑の「いちばん安い所で買って高い所で売ると +N」、市場ごとの買値・売値（いちばん安い買値だけ青、いちばん高い売値だけ緑）、市場の名前と方角・距離が出て、行のツールチップに「書き留めた時の値段です…」と、いちばん安い・高い市場の行だけその説明が出ること。日本語と英語、854×480 と 1920×1080 の GUI 1〜4 で文字が重ならず、はみ出さないこと（交易画面を開いた時に書き留めること・別の次元はサーバーのテストで見る） |
| 6-3 | `trader_opens_market` | クライアント | ✔ | 全部 |
| 27-1 | `advancements_screen` | クライアント | ✔ | 全部 |
| 27-11 | `advancements_screen` | クライアント | ✔ | 全部 |
| 13-10 | `clock_advance_updates_open_screen` | クライアント | ✔ | 開いたままの交易画面に新しい時計が届き、依頼の残り時間の表示がすぐ減ること（建設・雇い人の残り時間は clock_advance_staff_and_town で見る） |
| 12-1 | `villager_coin_prices` | クライアント | ✔ | 全部 |
| 12-4 | `villager_coin_prices` | クライアント | ✔ | 支払い欄の下の「代金（所持）」が、所持金が足りない時は赤、足りる時は灰色になること（品物が出ない・取れないはサーバーのテストで見ている） |
| 7-8・7-9 | `bank_card_buttons` | クライアント | ✔ | 全部 |
| 19-1・19-2 | `screen_size_by_gui_scale` | クライアント | ✔ | 全部 |
| 19-5 | `resize_open_screen` | クライアント | ✔ | 全部 |
| 19-6 | `long_names_big_numbers` | クライアント | ✔ | 全部 |
| 3-6・19-1・19-2・19-3・22-1・26-1 | `layout_market_screen_ja` | クライアント | ✔ | 交易画面の各タブ（掲示板で市場を選んだ状態・依頼と輸送依頼を選んだ状態・発展タブで建物を選んだ状態・「まとめて売る」の枠・カードを持っていて支払いのボタンがある状態も）の文字が重ならず、画面と枠からはみ出さず、翻訳キーがそのまま出ないこと（日本語、854×480 と 1920×1080、GUIの大きさ 1〜4）。一覧の行数・スクロールバーは見ていない |
| 26-1 | `layout_market_screen_en` | クライアント | ✔ | 英語でも交易画面の各タブ（日本語と同じ状態）の文字が重ならず、はみ出さず、翻訳キーがそのまま出ないこと |
| 13-1 | `config_save_applies` | クライアント | ✔ | 全部 |
| 33-3 | `special_settings` | クライアント | ✔ | 設定画面の「市場」タブに2つの設定があり、変えて保存するとすぐ設定とファイルに入ること（次の日の掘り出し物は見ていない） |
| 1-3 | `layout_goods_manager` | クライアント | ✔ | 「追加の商品と消耗品」画面（3つのモード）の文字が重ならず、画面からはみ出さず、翻訳キーがそのまま出ないこと（ワールドの中で開く。日本語と英語、854×480 と 1920×1080） |
| 13-6・13-8・13-9 | `goods_manager` | クライアント | ✔ | 全部 |
| 5-4 | `bank_tab_by_level` | クライアント | ✔ | 全部 |
| 22-30 | `bank_tab_by_level` | クライアント | ✔ | 銀行の建物があればレベル1でも銀行タブが出て、そこで預けると利息の行が「200,000c まで・〇〇の銀行に登録」になること（カード払いの手数料は見ていない） |
| 7-7 | `bank_tab` | クライアント | ✔ | 銀行タブのボタン（預け入れ 1,000c・引き出し 100c・全額）で残高と現金が増減し、残高の行が変わること（死んだ時は見ていない） |
| 16-13 | `bank_tab` | クライアント | ✔ | 銀行タブの利息の行「利息：1日 0.03%（100,000c まで）」（利息が付くことは見ていない） |
| 2-18 | `trade_refused_messages` | クライアント | ✔ | 全部 |
| 7-11 | `bank_refused_messages` | クライアント | ✔ | 全部 |
| 8-7 | `exchange_refused_and_fee` | クライアント | ✔ | 全部 |
| 35-1 | `exchange_fee_from_server` | クライアント | ✔ | 自分の設定の手数料が 0% の時に、サーバーから手数料 30% の設定（ConfigSyncS2C）が届くと、両替タブの「手数料 ◯%」が 30% になること（テストのサーバーとクライアントは同じプロセスで設定を共有するので、サーバーの設定ファイルを自分と違えた時は見ていない） |
| 9-2 | `quest_tab` | クライアント | ✔ | 全部 |
| 16-5 | `quest_tab` | クライアント | ✔ | 全部 |
| 16-4 | `quest_locked` | クライアント | ✔ | 全部 |
| 16-7 | `quest_locked` | クライアント | ✔ | 全部 |
| 21-1・21-5・21-7 | `transport_request` | クライアント | ✔ | 全部 |
| 21-2 | `transport_request` | クライアント | ✔ | 「荷箱を受け取る」で保証金が引かれて荷箱が手に入り、ボタンが「受け取り済み」になること（荷箱の説明は見ていない） |
| 21-4 | `transport_taken_by_other` | クライアント | ✔ | ほかの人が受け取った輸送依頼（受けた人をサーバーで足したもの）が一覧で灰色の「運送中」になり、受け取るボタンが出ないこと（本物の2人では見ていない） |
| 22-2・22-3・22-4 | `town_donations` | クライアント | ✔ | 全部 |
| 28-8 | `town_donations` | クライアント | ✔ | 全部 |
| 22-10 | `town_other_player_donates` | クライアント | ✔ | サーバーに足した2人目のプレイヤー（同じ屋台の画面を開いている）が寄付すると、開いたままの発展タブの発展度と、寄付した人の名前の並び（多い順）がすぐ変わること（本物の2人では見ていない） |
| 22-22・22-25 | `town_build_reasons` | クライアント | ✔ | 全部 |
| 22-23b | `town_build_reasons` | クライアント | ✔ | 資材が足りない時に「建てる」のツールチップが「資材があと N 個必要です」になり、development.requireMaterials を OFF にすると押せること（資材の数の倍率は見ていない） |
| 22-23 | `town_materials_and_stake` | クライアント | ✔ | 「資材を寄付（N）」の数が持っている資材の数で、押すと資材が減り、発展度が増え、残りの数が減ること（上限まで寄付した後は見ていない） |
| 22-35 | `town_materials_and_stake` | クライアント | ✔ | 「杭をもらう」で杭が手に入り、持っている時はもらえないこと（置いた時は見ていない） |
| 22-23 | `town_material_cap` | クライアント | ✔ | 全部 |
| 22-23b | `town_material_cap` | クライアント | ✔ | 全部 |
| 22-24・22-26・22-33・29-13 | `town_row_states` | クライアント | ✔ | 発展タブの行の「建設中 約N分」「✔ 完成」「壊れた（建て直しの発展度）」「✔ 今日は祭り／祭りまでN日」（建物はサーバーで直接作る。建設・完成・壊す流れは見ていない） |
| 34-2 | `town_size_by_style` | クライアント | ✔ | 全部 |
| 44-1・44-8 | `town_levels` | クライアント | ✔ | 全部 |
| 44-4 | `town_levels` | クライアント | ✔ | Lv2 の宿屋で「Lv3 に上げる」を押すと段階上げの工事が始まること（以前は「その建物はもうあります」で断られていた） |
| 22-32 | `facility_sign_opens_tab` | クライアント | ✔ | 全部 |
| 37-2 | `mint_panel` | クライアント | ✔ | 鋳造所の看板で両替タブが開き、右に鋳造所（銅ブロックの数・「9個→96c」・鉄は「設定で無効」）が重ならずに出て、「9個」で銅ブロックが9個減り 96c 増えること（建物はサーバーで直接作る。「全部」は見ていない） |
| 37-1 | `mint_panel` | クライアント | ✔ | 鋳造所の看板を右クリックすると両替タブが開くこと（建物の見た目・建てる流れは見ていない） |
| 26-20 | `tabs_turned_off` | クライアント | ✔ | 全部 |
| 22-9・24-7 | `tabs_turned_off` | クライアント | ✔ | 設定を OFF にすると画面を開き直した時に「発展」タブが消えること。流行の数を 0 にすると次の期間に「流行」が出ないこと（取引しても発展度が増えないことは見ていない） |
| 26-4 | `staff_hire_carrier` | クライアント | ✔ | 全部 |
| 26-3 | `staff_hire_carrier` | クライアント | ✔ | 品の一覧の先頭が「おまかせ（売れる品を何種類も）」で、各行に「見込み +○c/往復」か「今は利益なし」が出て見込みの大きい順に並び、ツールチップにおすすめの行き先と数が出ること（宝箱のアイコンは画像で見る） |
| 26-9 | `staff_carrier_trip` | クライアント | ✔ | 全部 |
| 26-6・26-7・26-14 | `staff_carrier_trip` | クライアント | ✔ | 運び屋の行の「資金不足」「→運送 N分」「←帰路 N分」「休み」、Shift で +1,000c／+10,000c になり10倍入ること、出かけている間は「解雇する」「変更」が押せないこと、「休止」が「再開」になること、往復の後にツールチップのログに往復が出ること（「利益なし」は見ていない） |
| 26-13 | `staff_clerk` | クライアント | ✔ | 全部 |
| 26-11 | `staff_clerk` | クライアント | ✔ | 番頭の品の一覧（手持ちのある品が先・「1日 約○c・手持ち○」・おすすめのツールチップ）、下限の初期値がおすすめ（売値の85%）、雇うと品が預けられること（少しずつ売れ続けるのは見ていない） |
| 26-15・26-17 | `staff_limit_and_other_market` | クライアント | ✔ | 全部 |
| 26-5 | `staff_limit_and_other_market` | クライアント | ✔ | おまかせを選ぶと設定が「1回に運ぶ数」だけになり、画面から雇えること |
| 26-25 | `staff_layout` | クライアント | ✔ | 全部 |
| 26-23 | `staff_carrier_change` | クライアント | ✔ | 全部 |
| 26-27・26-28・26-16 | `staff_carrier_change` | クライアント | ✔ | 売れ残りと帰り荷を持って戻った運び屋の右パネルが「荷 ×○個・帰り荷 ×○個」になり、ツールチップのログに帰り荷の仕入れが出ること。「変更」でおまかせに変えると、設定の画面に「今持っている荷 ×○個は手元に戻ります」が出て、売れ残りと帰り荷が手元に戻ること。画面の「解雇する」で、所持金と、売れ残りと2種類の帰り荷（サーバーで持たせる）が種類ごとに数どおり戻り、一覧から消えること（帰り荷の売れた文・「引取」での帰り荷は見ていない） |
| 26-24・26-12 | `staff_clerk_change` | クライアント | ✔ | 全部 |
| 26-16 | `staff_clerk_change` | クライアント | ✔ | 番頭を画面の「解雇する」で解雇すると所持金が戻り、一覧から消えること（運び屋の売れ残りは staff_carrier_change で見る） |
| 26-8・26-27 | `staff_auto_carrier` | クライアント | ✔ | 全部 |
| 26-28 | `staff_auto_carrier` | クライアント | ✔ | 売れ残りと帰り荷を持って戻った運び屋の「引取」で、荷と帰り荷の品が種類ごとに数どおり手元に戻ること（「変更」「解雇する」は staff_carrier_change で見る） |
| 35-3 | `staff_harbor_watchtower` | クライアント | ✔ | 港のある村では行き先のツールチップと設定の画面の「片道 約◯分」が harborTravelMultiplier の分だけ短く、雇った運び屋の出発時に決まる着く時刻もその時間になること。見張り塔のある村では行き先のツールチップの「事故の確率」が watchtowerAccidentMultiplier 倍になること（建物はサーバーで直接作る。着いたところまでは見ていない） |
| 13-10 | `clock_advance_staff_and_town` | クライアント | ✔ | 交易画面を開いたまま clock advance すると、雇い人タブの運び屋の「→運送 N分」と発展タブの「建設中 約N分」が開き直さずにすぐ減ること（建物はサーバーで直接作る） |
| 26-26 | `staff_backhaul_hint` | クライアント | ✔ | 全部 |
| 26-30 | `staff_backhaul_hint` | クライアント | ✔ | staff.carrierBackhaul を OFF にすると、雇う画面の行き先の見込みに帰り荷の分が入らず、ツールチップと設定の画面に帰り荷の説明が出ないこと（帰り荷を仕入れない・空荷で出かけないはサーバーのテストで見ている） |
| 26-29 | `staff_empty_trip` | クライアント | ✔ | 全部 |
| 26-22 | `staff_carrier_moves_price` | クライアント | ✔ | 全部 |
| 43-1 | `staff_roam_and_auto` | クライアント | ✔ | 行き先が2か所の品の運び屋を雇う時、行き先の一覧の先頭が「毎回選ぶ（今なら○○）」で、ツールチップに「出かけるたびに、近くの4 か所の市場から…」が出て、それを選んで雇うと雇い人タブに「毎回選ぶ（今は○○）」と出ること（往復ごとに行き先を変えること・ログはサーバーのテストで見ている） |
| 43-3・43-7・43-9 | `staff_roam_and_auto` | クライアント | ✔ | 品を決めた運び屋の右パネルに「おまかせ」が文字が切れずに出て、マウスで説明が出て、押すとおまかせになりボタンが消えること（番頭に出ないこと・出かけている時は見ていない）。市場の近くに立つ雇い人に話しかけると交易画面がその雇い人を選んだ「雇い人」タブで開くこと（見た目・ほかの人は見ていない）。商人の手帳の「雇い人」タブにその運び屋が2段（役・品・行き先／＠長い名前の雇った村は「…」で切れる・所持金）で出て、ツールチップに所持金と「お金や品の出し入れ・設定は…」が出て、日本語と英語、854×480 と 1920×1080 の GUI 1〜4 で文字が重ならないこと |
| 26-10 | `staff_accident` | クライアント | ✔ | 全部 |
| 26-6 | `staff_accident` | クライアント | ✔ | 行き先で高く売れない時に運び屋の行が「利益なし」になり、仕入れずに出かけないこと |
| 2-20 | `market_gone_while_open` | クライアント | ✔ | 全部 |
| 4-3 | `reopen_world_keeps_market` | クライアント | ✔ | 全部 |
| 22-11・22-40・23-8・24-8 | `reopen_world_keeps_town_and_staff` | クライアント | ✔ | 全部 |
| 26-18 | `reopen_world_keeps_town_and_staff` | クライアント | ✔ | 運び屋（運送中）と、おまかせの運び屋（2種類の荷と帰り荷、休止中）の所持金・荷（種類ごと）・様子・ログが保存データでも雇い人タブでも同じで、運送中の運び屋が続きから行き先に着くこと（番頭は見ていない） |
| 11-2 | `where_show_lines` | クライアント | ✔ | where show で、黄（同じ市場の範囲）・赤（新しい市場を作れない範囲）・青（数える範囲）の点がそれぞれの円の上に、地面（いちばん上のブロック＋0.3）に届き、where hide と30秒で止まること（緑の村の範囲は where_show_natural_village で見る。見やすさは画像で確認） |
| 22-24b | `construction_effects` | クライアント | ✔ | 建設中の場所（サーバーで直接作った 7×7 の建物）に、床の高さのオレンジの点が枠の上に、木くず（オークの板）が範囲の中に、工事の音が範囲の中で届き、音の字幕が「工事の音」であること。48 ブロックより離れた時・constructionEffects を OFF にして reload した時・完成した後は届かないこと（見え方と、字幕が画面に出るところは見ていない） |
| 2-6 | `stall_facing_and_shape` | クライアント | ✔ | 使うキーでプレイヤーの東西南北に置いた交易所が、それぞれプレイヤーの方を向くこと（見た目は画像で確認） |
| 2-7 | `stall_facing_and_shape` | クライアント | ✔ | 交易所が隣のブロックの面を隠さず（透けたり黒くなったりしない）、当たり判定が1ブロックいっぱいでも空でもないこと（形どおりかは画像で確認） |
| 6-10b | `trader_robe_colours` | クライアント | ✔ | /summon で出した24人の商人の服の色がばらばら（8色のうち6色以上）で、クライアントにも同じ色が届き、遠くへ行ってチャンクごと保存・読み込みし直しても、リソースの再読み込み（F3+T）の後も色が変わらず、色を変えたテクスチャが残ること（スポーンエッグ・ワールドの入り直し・肌と縁取りの色は見ていない。見た目は画像で確認） |
| 6-10 | `trader_name_tag_and_eggs` | クライアント | ✔ | 名札を使うと商人に名前が付き、クライアントにも名前が見えること（村人の形と行商人の服は画像で見る） |
| 6-10b | `trader_name_tag_and_eggs` | クライアント | ✔ | スポーンエッグを地面に使って出した12人の商人の服の色がばらばら（4色以上）で、クライアントにも同じ色が届き、ワールドを閉じて開き直しても色と名札の名前が変わらないこと（肌と縁取りの色は画像で見る） |
| 7-2 | `wallet_picks_up_coins` | クライアント | ✔ | 全部 |
| 22-36b | `stake_outlines` | クライアント | ✔ | 杭を右クリックすると（サーバーでプレイヤーの右クリックを呼ぶ）、チャットに全部の建物が大きさつきで並び、大きさごとに1つ、その大きさの枠（四隅の柱）が、建てられる大きさは緑・建てられない大きさは赤で、杭を正面の真ん中にして届き、30秒で止まること（市場の建物は一時的に外す。杭を置いた時・もう1本置いた時・完成した建物の枠が出ないことは見ていない） |
| 28-10 | `stake_outlines` | クライアント | ✔ | 杭を右クリックすると、噴水広場（11×11）・公園（13×13）もチャットに並び、その枠も緑／赤で届くこと |
| 22-36b | `stake_placed` | クライアント | ✔ | 杭を置くと（使うキーと同じくサーバーで杭を使う。setPlacedBy）、チャットには何も出ずにすぐ枠が届き、その杭を右クリックすると建物の一覧がチャットに出て、完成した建物（依頼所）は一覧に出ないこと。もう1本置いて右クリックすると「先に置いた杭（先の杭の座標）がある間は、そちらに建ちます」と出ること（杭の右クリックと枠の形・色・30秒は stake_outlines で見る） |
| 2-11 | `sold_out_and_not_buying` | クライアント | ✔ | 全部 |
| 2-12 | `sold_out_and_not_buying` | クライアント | ✔ | 全部 |
| 22-27 | `debug_tooltip_warehouse_and_consumables` | クライアント | ✔ | 全部 |
| 30-7・32-2 | `debug_tooltip_warehouse_and_consumables` | クライアント | ✔ | 全部 |
| 7-6 | `died_with_wallet` | クライアント | ✔ | 全部 |
| 7-7 | `died_with_wallet` | クライアント | ✔ | 財布を持って死んで生き返った後も、銀行タブの残高が変わらないこと（預け入れ・引き出しは bank_tab で見る） |
| 2-16 | `screen_closes_when_away` | クライアント | ✔ | 全部 |
| 14-1・14-5 | `dedicated_server_one_player` | クライアント | ✘ | 専用サーバー（このプロセスの中で起動）に1人で接続し、村に交易所を置いて交易画面を開け、買う・売るが1往復できること。サーバーで clock advance と設定（同じプロセスなので設定は共有）を変えた後に切断すると、設定が自分の設定ファイルの値に、市場の時計のずれが 0 に戻ること（2人と、切断の後に1人用の世界に入るところは見ていない） |
| 13-2 | `dedicated_server_one_player` | クライアント | ✘ | 全部 |
| 11-2 | `where_show_natural_village` | クライアント | ✔ | 決まったシードの普通の世界で、生成された村の中で where show をすると、緑の点（村の範囲）が村の構造物の枠の辺の上に、地面（いちばん上のブロック＋0.3）に届くこと（見やすさは画像で確認） |
| 6-1・6-2 | `where_show_natural_village` | クライアント | ✔ | 決まったシードの世界で、スポーンの近くの村（最大7つ）のどれかに生成された屋台の建物があり、交易所のまわりに樽・干し草・ランタン・柵があり、建物の床（7×7）の上に草や花が無いこと。交易所の正面が建物の入口に向き、交易所と入口の間に通れないブロックが無く、入口の外に村の道（土の道）があること（村の種類ごとには見ていない。建物が道や家と自然につながって見えるかは画像で確認） |
| 20-4・25-1 | `log_has_no_mod_errors` | クライアント | ✔ | 全部 |
| 1-1 | `startup_without_modmenu_yacl` | クライアント（Mod Menu・YACL なし） | ✔ | 全部 |
| 15-3 | `trade_without_modmenu_yacl` | クライアント（Mod Menu・YACL なし） | ✔ | Mod Menu・YACL を外した開発用の起動構成（テスト用の Mod は入っている）で、新しいワールドに入って村に交易所を置き、交易画面で1つ買い1つ売れることのみ（配布 jar だけの起動構成では見ていない） |
| 1-1 | `log_has_no_mod_errors` | クライアント（Mod Menu・YACL なし） | ✔ | 全部 |
| 1-6 | `startup_modmenu_without_yacl` | クライアント（Mod Menu だけ） | ✔ | 全部 |
| 1-6 | `log_has_no_mod_errors` | クライアント（Mod Menu だけ） | ✔ | 全部 |
| 1-7 | `startup_yacl_without_modmenu` | クライアント（YACL だけ） | ✔ | 全部 |
| 1-7 | `log_has_no_mod_errors` | クライアント（YACL だけ） | ✔ | 全部 |
| 25-2 | `viewer_keys` | クライアント（JEI） | ✔ | 全部 |
| 25-6 | `viewer_keys` | クライアント（JEI） | ✔ | 全部 |
| 25-3 | `viewer_page` | クライアント（JEI） | ✔ | 近い順に5つの市場の名前・方角と距離・買値・売値・在庫、値段が屋台の画面と同じ（評判 300 点の割引）、品不足の市場の名前がオレンジ、行のツールチップに市場名と品不足の注意が出ること（売り切れ・買い取りの上限・何個ずつの取引かの注意は見ていない） |
| 25-4 | `viewer_page` | クライアント（JEI） | ✔ | ページを開いたまま、屋台の値段をサーバーで動かすと（相場の押しを変える。実際の売買ではない）、数秒で新しい値段になること |
| 25-5 | `viewer_page_none` | クライアント（JEI） | ✔ | board.radius を 16 にして市場から 40 ブロック離れた所で開くと「近くにこの品を扱う市場はありません…」と出て、ヘッダーの半径が 16 になること（512 ブロックの既定では見ていない） |
| 25-8 | `viewer_reload` | クライアント（JEI） | ✔ | 全部 |
| 30-1 | `viewer_new_goods` | クライアント（JEI） | ✔ | JEI で、新しい商品（エリトラ・トライデント・ダイヤのツルハシとチェストプレート）に「市場の相場」のページがあり、ページの品が耐久値の減っていない新品であること（アイコンの見た目は画像で見る） |
| 25-2 | `log_has_no_mod_errors` | クライアント（JEI） | ✔ | JEI を入れたクライアントのログに本 Mod のエラー・警告が出ないことのみ |
| 20-2 | `xaero_share_line` | クライアント（Xaero's Minimap） | ✔ | Xaero's Minimap と World Map を入れて、掲示板の「この市場の座標」を押すと、Xaero's が共有の行を自分のメッセージに変え、その「追加」で Xaero's の地点の追加画面が今いる市場の名前・中心の座標・金色・地上で開き、確定すると地点が1つ増えること。ネザーの市場の共有の行（名前に「-」「_」「:」を含む）ではネザーの地点として名前が変わらずに開くこと（ネザーの行はチャットに直接出した。World Map の地図の上の表示は見ていない） |
| 20-2 | `log_has_no_mod_errors` | クライアント（Xaero's Minimap） | ✔ | Xaero's Minimap と World Map を入れたクライアントのログに本 Mod のエラー・警告が出ないことのみ |
| 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 | `building_looks` | クライアント（建物の画像） | ✔ | 23種類の建物を7種類の見た目で、完成の時と同じく構造物を置いて、正面の斜め上から撮った画像（161枚、look_<見た目>_<建物>.png）があり、どの建物にも看板があること（材料と形の見た目・扉や窓や屋根の向き・水の張り方は画像で見る。向きは1つ。鐘を鳴らせる・寝られる・村人が来るは見ていない） |
| 29-2 | `log_has_no_mod_errors` | クライアント（建物の画像） | ✔ | 建物の画像を撮ったクライアントのログに本 Mod のエラー・警告が出ないことのみ |

## 見て確かめる画像

見た目（文字の重なり・はみ出し・色）は人が判断します。画像は `Source/TradeExpansion/build/autotest/screenshots/` にあります（リポジトリには入れない）。

- 1-2 `startup_with_modmenu_yacl`：[1-2_title.png](../../Source/TradeExpansion/build/autotest/screenshots/1-2_title.png)
- 1-2 `startup_with_modmenu_yacl`：[1-2_mod_list.png](../../Source/TradeExpansion/build/autotest/screenshots/1-2_mod_list.png)
- 1-3 `config_screen_tabs`：[1-3_config_01.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_01.png)
- 1-3 `config_screen_tabs`：[1-3_config_02.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_02.png)
- 1-3 `config_screen_tabs`：[1-3_config_03.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_03.png)
- 1-3 `config_screen_tabs`：[1-3_config_04.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_04.png)
- 1-3 `config_screen_tabs`：[1-3_config_05.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_05.png)
- 1-3 `config_screen_tabs`：[1-3_config_06.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_06.png)
- 1-3 `config_screen_tabs`：[1-3_config_07.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_07.png)
- 1-3 `config_screen_tabs`：[1-3_config_08.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_08.png)
- 1-3 `config_screen_tabs`：[1-3_config_09.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_09.png)
- 1-3 `config_screen_tabs`：[1-3_config_10.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_10.png)
- 1-3 `config_screen_tabs`：[1-3_config_11.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_11.png)
- 1-3 `config_screen_tabs`：[1-3_config_12.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_12.png)
- 1-3 `config_screen_tabs`：[1-3_config_13.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_13.png)
- 1-3 `config_screen_tabs`：[1-3_config_14.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_14.png)
- 1-3 `config_screen_tabs`：[1-3_config_15.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_15.png)
- 1-3 `config_screen_tabs`：[1-3_config_16.png](../../Source/TradeExpansion/build/autotest/screenshots/1-3_config_16.png)
- 2-8 `stall_place_and_open`：[2-8_trade_screen.png](../../Source/TradeExpansion/build/autotest/screenshots/2-8_trade_screen.png)
- 1-4 `creative_tab`：[1-4_creative_tab.png](../../Source/TradeExpansion/build/autotest/screenshots/1-4_creative_tab.png)
- 1-5 `item_tooltips`：[1-5_copper_coin.png](../../Source/TradeExpansion/build/autotest/screenshots/1-5_copper_coin.png)
- 1-5 `item_tooltips`：[1-5_gold_coins.png](../../Source/TradeExpansion/build/autotest/screenshots/1-5_gold_coins.png)
- 1-5 `item_tooltips`：[1-5_wallet.png](../../Source/TradeExpansion/build/autotest/screenshots/1-5_wallet.png)
- 1-5 `item_tooltips`：[1-5_card.png](../../Source/TradeExpansion/build/autotest/screenshots/1-5_card.png)
- 21-2 `cargo_tooltip`：[21-2_cargo_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/21-2_cargo_tooltip.png)
- 21-8 `cargo_tooltip`：[21-8_cargo_expired.png](../../Source/TradeExpansion/build/autotest/screenshots/21-8_cargo_expired.png)
- 2-2 `placement_hint`：[2-2_hint_join.png](../../Source/TradeExpansion/build/autotest/screenshots/2-2_hint_join.png)
- 2-2 `placement_hint`：[2-2_hint_refused.png](../../Source/TradeExpansion/build/autotest/screenshots/2-2_hint_refused.png)
- 2-2 `placement_hint`：[2-2_hint_new.png](../../Source/TradeExpansion/build/autotest/screenshots/2-2_hint_new.png)
- 3-10 `buy_with_screen_buttons`：[3-10_bulk_64.png](../../Source/TradeExpansion/build/autotest/screenshots/3-10_bulk_64.png)
- 3-1 `price_arrows`：[3-1_price_up.png](../../Source/TradeExpansion/build/autotest/screenshots/3-1_price_up.png)
- 3-1 `price_arrows`：[3-1_price_down.png](../../Source/TradeExpansion/build/autotest/screenshots/3-1_price_down.png)
- 3-4 `balance_display`：[3-4_balance_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/3-4_balance_tooltip.png)
- 3-5 `balance_position_setting`：[3-5_below_sell_slot.png](../../Source/TradeExpansion/build/autotest/screenshots/3-5_below_sell_slot.png)
- 3-5 `balance_position_setting`：[3-5_top_right.png](../../Source/TradeExpansion/build/autotest/screenshots/3-5_top_right.png)
- 3-5 `balance_position_setting`：[3-5_top_right_long_name.png](../../Source/TradeExpansion/build/autotest/screenshots/3-5_top_right_long_name.png)
- 3-8・3-9 `row_states`：[3-7_shortage_orange.png](../../Source/TradeExpansion/build/autotest/screenshots/3-7_shortage_orange.png)
- 3-8・3-9 `row_states`：[3-7_shortage_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/3-7_shortage_tooltip.png)
- 3-8・3-9 `row_states`：[3-8_sold_out_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/3-8_sold_out_tooltip.png)
- 3-8・3-9 `row_states`：[3-8_not_buying_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/3-8_not_buying_tooltip.png)
- 3-8・3-9 `row_states`：[3-9_not_buying_sell_slot.png](../../Source/TradeExpansion/build/autotest/screenshots/3-9_not_buying_sell_slot.png)
- 3-2・3-3 `row_meter_and_graph`：[3-2_meters.png](../../Source/TradeExpansion/build/autotest/screenshots/3-2_meters.png)
- 3-2・3-3 `row_meter_and_graph`：[3-3_price_graph_line.png](../../Source/TradeExpansion/build/autotest/screenshots/3-3_price_graph_line.png)
- 23-2・24-2 `row_rival_and_trend_tooltips`：[23-2_rival_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/23-2_rival_tooltip.png)
- 23-2・24-2 `row_rival_and_trend_tooltips`：[24-2_trend_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/24-2_trend_tooltip.png)
- 3-11 `max_with_exact_money`：[3-11_max_exact_money.png](../../Source/TradeExpansion/build/autotest/screenshots/3-11_max_exact_money.png)
- 2-9・2-10 `max_and_change`：[2-9_max.png](../../Source/TradeExpansion/build/autotest/screenshots/2-9_max.png)
- 2-14 `shift_confirm_all`：[2-14_shift.png](../../Source/TradeExpansion/build/autotest/screenshots/2-14_shift.png)
- 5-7 `special_and_emerald_rows`：[5-7_special.png](../../Source/TradeExpansion/build/autotest/screenshots/5-7_special.png)
- 5-2 `special_and_emerald_rows`：[5-2_emerald_coin.png](../../Source/TradeExpansion/build/autotest/screenshots/5-2_emerald_coin.png)
- 14-2 `other_player_buys`：[14-2_other_player_bought.png](../../Source/TradeExpansion/build/autotest/screenshots/14-2_other_player_bought.png)
- 16-3 `regular_customer_prices`：[16-3_regular_customer.png](../../Source/TradeExpansion/build/autotest/screenshots/16-3_regular_customer.png)
- 23-10 `price_changed_message`：[23-10_price_changed.png](../../Source/TradeExpansion/build/autotest/screenshots/23-10_price_changed.png)
- 2-13 `sell_slot_selects_good`：[2-13_sell_slot.png](../../Source/TradeExpansion/build/autotest/screenshots/2-13_sell_slot.png)
- 2-19 `shift_click_sell_slot`：[2-19_shift_click_in.png](../../Source/TradeExpansion/build/autotest/screenshots/2-19_shift_click_in.png)
- 16-1・24-1 `title_reputation_trends`：[24-1_title_row.png](../../Source/TradeExpansion/build/autotest/screenshots/24-1_title_row.png)
- 16-1・24-1 `title_reputation_trends`：[16-1_reputation_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/16-1_reputation_tooltip.png)
- 16-1・24-1 `title_reputation_trends`：[24-1_trends_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/24-1_trends_tooltip.png)
- 16-1・24-1 `title_reputation_trends`：[16-1_long_name.png](../../Source/TradeExpansion/build/autotest/screenshots/16-1_long_name.png)
- 24-1b `trend_position_setting`：[24-1b_title_right.png](../../Source/TradeExpansion/build/autotest/screenshots/24-1b_title_right.png)
- 24-1b `trend_position_setting`：[24-1b_status_row.png](../../Source/TradeExpansion/build/autotest/screenshots/24-1b_status_row.png)
- 16-11 `debug_tooltip`：[16-11_debug_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/16-11_debug_tooltip.png)
- 23-3・23-4・24-4 `board_news_and_markets`：[23-3_board_news.png](../../Source/TradeExpansion/build/autotest/screenshots/23-3_board_news.png)
- 23-3・23-4・24-4 `board_news_and_markets`：[24-4_board_market_trends.png](../../Source/TradeExpansion/build/autotest/screenshots/24-4_board_market_trends.png)
- 23-3・23-4・24-4 `board_news_and_markets`：[23-4_news_opens_market.png](../../Source/TradeExpansion/build/autotest/screenshots/23-4_news_opens_market.png)
- 23-3・23-4・24-4 `board_news_and_markets`：[9-1_board_market_scrolled.png](../../Source/TradeExpansion/build/autotest/screenshots/9-1_board_market_scrolled.png)
- 9-1b `board_deals`：[9-1b_board_deals.png](../../Source/TradeExpansion/build/autotest/screenshots/9-1b_board_deals.png)
- 9-1b `board_deals`：[9-1b_board_cheap.png](../../Source/TradeExpansion/build/autotest/screenshots/9-1b_board_cheap.png)
- 9-1b `board_deals`：[9-1b_board_dear.png](../../Source/TradeExpansion/build/autotest/screenshots/9-1b_board_dear.png)
- 20-5 `map_coordinates_to_chat`：[20-5_here_coords.png](../../Source/TradeExpansion/build/autotest/screenshots/20-5_here_coords.png)
- 20-5 `map_coordinates_to_chat`：[20-1_board_coords.png](../../Source/TradeExpansion/build/autotest/screenshots/20-1_board_coords.png)
- 20-5 `map_coordinates_to_chat`：[20-1_chat.png](../../Source/TradeExpansion/build/autotest/screenshots/20-1_chat.png)
- 19-4 `list_scrollbars`：[19-4_buy_list.png](../../Source/TradeExpansion/build/autotest/screenshots/19-4_buy_list.png)
- 19-4 `list_scrollbars`：[19-4_board_market.png](../../Source/TradeExpansion/build/autotest/screenshots/19-4_board_market.png)
- 19-4 `list_scrollbars`：[19-4_sell_all.png](../../Source/TradeExpansion/build/autotest/screenshots/19-4_sell_all.png)
- 9-1 `board_market_list`：[9-1_board_nearest_first.png](../../Source/TradeExpansion/build/autotest/screenshots/9-1_board_nearest_first.png)
- 9-1 `board_market_list`：[9-1_board_selected_scrolled.png](../../Source/TradeExpansion/build/autotest/screenshots/9-1_board_selected_scrolled.png)
- 10-1 `board_market_list`：[10-1_board_renamed.png](../../Source/TradeExpansion/build/autotest/screenshots/10-1_board_renamed.png)
- 29-11 `board_theater_trends`：[29-11_board_theater_trends.png](../../Source/TradeExpansion/build/autotest/screenshots/29-11_board_theater_trends.png)
- 29-11 `board_theater_trends`：[29-11_screen_theater_trends.png](../../Source/TradeExpansion/build/autotest/screenshots/29-11_screen_theater_trends.png)
- 20-5 `board_no_markets`：[35-2_board_no_markets.png](../../Source/TradeExpansion/build/autotest/screenshots/35-2_board_no_markets.png)
- 20-5 `board_no_markets`：[20-5_no_markets_coords.png](../../Source/TradeExpansion/build/autotest/screenshots/20-5_no_markets_coords.png)
- 35-2 `board_no_markets`：[35-2_board_tavern.png](../../Source/TradeExpansion/build/autotest/screenshots/35-2_board_tavern.png)
- 47-2・47-3 `board_market_event`：[47-2_event_row_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/47-2_event_row_tooltip.png)
- 47-2・47-3 `board_market_event`：[47-3_board_event_running.png](../../Source/TradeExpansion/build/autotest/screenshots/47-3_board_event_running.png)
- 47-2・47-3 `board_market_event`：[47-3_board_event_forecast.png](../../Source/TradeExpansion/build/autotest/screenshots/47-3_board_event_forecast.png)
- 47-2・47-3 `board_market_event`：[47-3_event_opens_market.png](../../Source/TradeExpansion/build/autotest/screenshots/47-3_event_opens_market.png)
- 47-2・47-3 `board_market_event`：[47-3_board_events_en.png](../../Source/TradeExpansion/build/autotest/screenshots/47-3_board_events_en.png)
- 9-5 `shortage_left_and_vigor`：[9-5_shortage_left.png](../../Source/TradeExpansion/build/autotest/screenshots/9-5_shortage_left.png)
- 9-6 `shortage_left_and_vigor`：[9-6_vigor_80.png](../../Source/TradeExpansion/build/autotest/screenshots/9-6_vigor_80.png)
- 9-6 `shortage_left_and_vigor`：[9-6_vigor_30.png](../../Source/TradeExpansion/build/autotest/screenshots/9-6_vigor_30.png)
- 9-6 `shortage_left_and_vigor`：[9-6_vigor_10.png](../../Source/TradeExpansion/build/autotest/screenshots/9-6_vigor_10.png)
- 39-9 `school_outlook`：[39-9_outlook_row_cobblestone_ja_jp.png](../../Source/TradeExpansion/build/autotest/screenshots/39-9_outlook_row_cobblestone_ja_jp.png)
- 39-9 `school_outlook`：[39-9_outlook_row_torch_ja_jp.png](../../Source/TradeExpansion/build/autotest/screenshots/39-9_outlook_row_torch_ja_jp.png)
- 39-9 `school_outlook`：[39-9_outlook_row_cobblestone_en_us.png](../../Source/TradeExpansion/build/autotest/screenshots/39-9_outlook_row_cobblestone_en_us.png)
- 39-9 `school_outlook`：[39-9_outlook_row_torch_en_us.png](../../Source/TradeExpansion/build/autotest/screenshots/39-9_outlook_row_torch_en_us.png)
- 39-9 `school_outlook`：[39-9_outlook_destination.png](../../Source/TradeExpansion/build/autotest/screenshots/39-9_outlook_destination.png)
- 30-1 `goods_names`：[30-1_goods.png](../../Source/TradeExpansion/build/autotest/screenshots/30-1_goods.png)
- 30-1 `goods_names`：[30-1_new_goods.png](../../Source/TradeExpansion/build/autotest/screenshots/30-1_new_goods.png)
- 26-2 `staff_needs_reputation`：[26-2_staff_needs_reputation.png](../../Source/TradeExpansion/build/autotest/screenshots/26-2_staff_needs_reputation.png)
- 18-1・31-2 `sell_all_box`：[18-1_sell_all.png](../../Source/TradeExpansion/build/autotest/screenshots/18-1_sell_all.png)
- 18-1・31-2 `sell_all_box`：[18-2_excluded.png](../../Source/TradeExpansion/build/autotest/screenshots/18-2_excluded.png)
- 18-2・18-3 `sell_all_tools_and_sale`：[18-2_tool_excluded.png](../../Source/TradeExpansion/build/autotest/screenshots/18-2_tool_excluded.png)
- 18-2・18-3 `sell_all_tools_and_sale`：[18-3_sold_all.png](../../Source/TradeExpansion/build/autotest/screenshots/18-3_sold_all.png)
- 18-4・18-5 `sell_all_limits_and_other_player`：[18-4_partial_and_not_buying.png](../../Source/TradeExpansion/build/autotest/screenshots/18-4_partial_and_not_buying.png)
- 18-4・18-5 `sell_all_limits_and_other_player`：[18-5_box_updated.png](../../Source/TradeExpansion/build/autotest/screenshots/18-5_box_updated.png)
- 18-4・18-5 `sell_all_limits_and_other_player`：[18-5_price_changed.png](../../Source/TradeExpansion/build/autotest/screenshots/18-5_price_changed.png)
- 31-1 `goods_order`：[31-1_sell_order.png](../../Source/TradeExpansion/build/autotest/screenshots/31-1_sell_order.png)
- 22-20・22-21・31-3 `town_tab`：[22-20_town_tab.png](../../Source/TradeExpansion/build/autotest/screenshots/22-20_town_tab.png)
- 22-20・22-21・31-3 `town_tab`：[29-1_town_scrolled.png](../../Source/TradeExpansion/build/autotest/screenshots/29-1_town_scrolled.png)
- 22-20・22-21・31-3 `town_tab`：[22-21_warehouse_selected.png](../../Source/TradeExpansion/build/autotest/screenshots/22-21_warehouse_selected.png)
- 8-6 `exchange_tab`：[8-6_exchange_down.png](../../Source/TradeExpansion/build/autotest/screenshots/8-6_exchange_down.png)
- 7-4 `wallet_screen`：[7-4_wallet_screen.png](../../Source/TradeExpansion/build/autotest/screenshots/7-4_wallet_screen.png)
- 7-12 `wallet_offhand_and_limits`：[7-12_wallet_offhand.png](../../Source/TradeExpansion/build/autotest/screenshots/7-12_wallet_offhand.png)
- 40-12・40-15 `notebook_screen`：[40-2_notebook_today.png](../../Source/TradeExpansion/build/autotest/screenshots/40-2_notebook_today.png)
- 40-12・40-15 `notebook_screen`：[40-15_notebook_yesterday_next_day.png](../../Source/TradeExpansion/build/autotest/screenshots/40-15_notebook_yesterday_next_day.png)
- 40-12・40-15 `notebook_screen`：[40-15_notebook_yesterday.png](../../Source/TradeExpansion/build/autotest/screenshots/40-15_notebook_yesterday.png)
- 40-12・40-15 `notebook_screen`：[layout_notebook_today_ja_jp_854x480_GUI_auto.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_notebook_today_ja_jp_854x480_GUI_auto.png)
- 40-12・40-15 `notebook_screen`：[layout_notebook_yesterday_ja_jp_854x480_GUI_auto.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_notebook_yesterday_ja_jp_854x480_GUI_auto.png)
- 40-12・40-15 `notebook_screen`：[layout_notebook_days_ja_jp_854x480_GUI_auto.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_notebook_days_ja_jp_854x480_GUI_auto.png)
- 40-12・40-15 `notebook_screen`：[layout_notebook_prices_ja_jp_854x480_GUI_auto.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_notebook_prices_ja_jp_854x480_GUI_auto.png)
- 40-12・40-15 `notebook_screen`：[layout_notebook_today_en_us_854x480_GUI_auto.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_notebook_today_en_us_854x480_GUI_auto.png)
- 40-12・40-15 `notebook_screen`：[layout_notebook_yesterday_en_us_854x480_GUI_auto.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_notebook_yesterday_en_us_854x480_GUI_auto.png)
- 40-12・40-15 `notebook_screen`：[layout_notebook_days_en_us_854x480_GUI_auto.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_notebook_days_en_us_854x480_GUI_auto.png)
- 40-12・40-15 `notebook_screen`：[layout_notebook_prices_en_us_854x480_GUI_auto.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_notebook_prices_en_us_854x480_GUI_auto.png)
- 40-9 `notebook_price_notes`：[40-9_price_notes.png](../../Source/TradeExpansion/build/autotest/screenshots/40-9_price_notes.png)
- 40-9 `notebook_price_notes`：[40-9_price_notes_cheapest_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/40-9_price_notes_cheapest_tooltip.png)
- 6-3 `trader_opens_market`：[6-3_trader_opens.png](../../Source/TradeExpansion/build/autotest/screenshots/6-3_trader_opens.png)
- 27-1 `advancements_screen`：[27-1_advancements_tab.png](../../Source/TradeExpansion/build/autotest/screenshots/27-1_advancements_tab.png)
- 27-11 `advancements_screen`：[27-11_advancements_en.png](../../Source/TradeExpansion/build/autotest/screenshots/27-11_advancements_en.png)
- 13-10 `clock_advance_updates_open_screen`：[13-10_quest_after_clock_advance.png](../../Source/TradeExpansion/build/autotest/screenshots/13-10_quest_after_clock_advance.png)
- 12-1 `villager_coin_prices`：[12-1_villager_coin_prices.png](../../Source/TradeExpansion/build/autotest/screenshots/12-1_villager_coin_prices.png)
- 12-4 `villager_coin_prices`：[12-4_villager_price_short.png](../../Source/TradeExpansion/build/autotest/screenshots/12-4_villager_price_short.png)
- 7-8・7-9 `bank_card_buttons`：[7-8_card_issued.png](../../Source/TradeExpansion/build/autotest/screenshots/7-8_card_issued.png)
- 7-8・7-9 `bank_card_buttons`：[7-9_pay_by_card.png](../../Source/TradeExpansion/build/autotest/screenshots/7-9_pay_by_card.png)
- 7-8・7-9 `bank_card_buttons`：[7-9_pay_by_cash.png](../../Source/TradeExpansion/build/autotest/screenshots/7-9_pay_by_cash.png)
- 19-1・19-2 `screen_size_by_gui_scale`：[19-1_gui_1920x1080_scale_1.png](../../Source/TradeExpansion/build/autotest/screenshots/19-1_gui_1920x1080_scale_1.png)
- 19-1・19-2 `screen_size_by_gui_scale`：[19-1_gui_1920x1080_scale_2.png](../../Source/TradeExpansion/build/autotest/screenshots/19-1_gui_1920x1080_scale_2.png)
- 19-1・19-2 `screen_size_by_gui_scale`：[19-1_gui_1920x1080_scale_3.png](../../Source/TradeExpansion/build/autotest/screenshots/19-1_gui_1920x1080_scale_3.png)
- 19-1・19-2 `screen_size_by_gui_scale`：[19-1_gui_1920x1080_scale_4.png](../../Source/TradeExpansion/build/autotest/screenshots/19-1_gui_1920x1080_scale_4.png)
- 19-1・19-2 `screen_size_by_gui_scale`：[19-1_gui_854x480_scale_2.png](../../Source/TradeExpansion/build/autotest/screenshots/19-1_gui_854x480_scale_2.png)
- 19-5 `resize_open_screen`：[19-5_back_854x480.png](../../Source/TradeExpansion/build/autotest/screenshots/19-5_back_854x480.png)
- 19-5 `resize_open_screen`：[19-5_back_1920x1080.png](../../Source/TradeExpansion/build/autotest/screenshots/19-5_back_1920x1080.png)
- 19-6 `long_names_big_numbers`：[layout_long_ja_jp_854x480_GUI_auto_buy.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_ja_jp_854x480_GUI_auto_buy.png)
- 19-6 `long_names_big_numbers`：[layout_long_ja_jp_854x480_GUI_auto_sell.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_ja_jp_854x480_GUI_auto_sell.png)
- 19-6 `long_names_big_numbers`：[layout_long_ja_jp_854x480_GUI_auto_bank.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_ja_jp_854x480_GUI_auto_bank.png)
- 19-6 `long_names_big_numbers`：[layout_long_ja_jp_854x480_GUI_auto_board.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_ja_jp_854x480_GUI_auto_board.png)
- 19-6 `long_names_big_numbers`：[layout_long_ja_jp_854x480_GUI_auto_board_market_.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_ja_jp_854x480_GUI_auto_board_market_.png)
- 19-6 `long_names_big_numbers`：[layout_long_ja_jp_854x480_GUI_auto_quest.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_ja_jp_854x480_GUI_auto_quest.png)
- 19-6 `long_names_big_numbers`：[layout_long_ja_jp_854x480_GUI_auto_exchange.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_ja_jp_854x480_GUI_auto_exchange.png)
- 19-6 `long_names_big_numbers`：[layout_long_ja_jp_854x480_GUI_auto_town.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_ja_jp_854x480_GUI_auto_town.png)
- 19-6 `long_names_big_numbers`：[layout_long_ja_jp_854x480_GUI_auto_town_building_.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_ja_jp_854x480_GUI_auto_town_building_.png)
- 19-6 `long_names_big_numbers`：[layout_long_ja_jp_854x480_GUI_auto_staff.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_ja_jp_854x480_GUI_auto_staff.png)
- 19-6 `long_names_big_numbers`：[layout_long_ja_jp_854x480_GUI_auto_wallet.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_ja_jp_854x480_GUI_auto_wallet.png)
- 19-6 `long_names_big_numbers`：[layout_long_en_us_854x480_GUI_auto_buy.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_en_us_854x480_GUI_auto_buy.png)
- 19-6 `long_names_big_numbers`：[layout_long_en_us_854x480_GUI_auto_sell.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_en_us_854x480_GUI_auto_sell.png)
- 19-6 `long_names_big_numbers`：[layout_long_en_us_854x480_GUI_auto_bank.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_en_us_854x480_GUI_auto_bank.png)
- 19-6 `long_names_big_numbers`：[layout_long_en_us_854x480_GUI_auto_board.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_en_us_854x480_GUI_auto_board.png)
- 19-6 `long_names_big_numbers`：[layout_long_en_us_854x480_GUI_auto_board_market_.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_en_us_854x480_GUI_auto_board_market_.png)
- 19-6 `long_names_big_numbers`：[layout_long_en_us_854x480_GUI_auto_quest.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_en_us_854x480_GUI_auto_quest.png)
- 19-6 `long_names_big_numbers`：[layout_long_en_us_854x480_GUI_auto_exchange.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_en_us_854x480_GUI_auto_exchange.png)
- 19-6 `long_names_big_numbers`：[layout_long_en_us_854x480_GUI_auto_town.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_en_us_854x480_GUI_auto_town.png)
- 19-6 `long_names_big_numbers`：[layout_long_en_us_854x480_GUI_auto_town_building_.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_en_us_854x480_GUI_auto_town_building_.png)
- 19-6 `long_names_big_numbers`：[layout_long_en_us_854x480_GUI_auto_staff.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_en_us_854x480_GUI_auto_staff.png)
- 19-6 `long_names_big_numbers`：[layout_long_en_us_854x480_GUI_auto_wallet.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_long_en_us_854x480_GUI_auto_wallet.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_buy.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_buy.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_sell.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_sell.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_sell_sell_all_.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_sell_sell_all_.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_bank.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_bank.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_board.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_board.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_board_market_.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_board_market_.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_quest.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_quest.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_quest_request_.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_quest_request_.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_quest_transport_.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_quest_transport_.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_exchange.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_exchange.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_town.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_town.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_town_building_.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_town_building_.png)
- 3-6・19-1・19-2・19-3・22-1・26-1 `layout_market_screen_ja`：[layout_ja_jp_854x480_GUI_auto_staff.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_staff.png)
- 13-1 `config_save_applies`：[13-1_max_per_transaction_48.png](../../Source/TradeExpansion/build/autotest/screenshots/13-1_max_per_transaction_48.png)
- 33-3 `special_settings`：[33-3_market_tab.png](../../Source/TradeExpansion/build/autotest/screenshots/33-3_market_tab.png)
- 13-6・13-8・13-9 `goods_manager`：[13-6_goods_added.png](../../Source/TradeExpansion/build/autotest/screenshots/13-6_goods_added.png)
- 13-6・13-8・13-9 `goods_manager`：[13-9_already_goods.png](../../Source/TradeExpansion/build/autotest/screenshots/13-9_already_goods.png)
- 13-6・13-8・13-9 `goods_manager`：[13-8_consumable_remove.png](../../Source/TradeExpansion/build/autotest/screenshots/13-8_consumable_remove.png)
- 5-4 `bank_tab_by_level`：[5-4_level2_no_bank.png](../../Source/TradeExpansion/build/autotest/screenshots/5-4_level2_no_bank.png)
- 5-4 `bank_tab_by_level`：[5-4_level3_bank.png](../../Source/TradeExpansion/build/autotest/screenshots/5-4_level3_bank.png)
- 22-30 `bank_tab_by_level`：[22-30_bank_building.png](../../Source/TradeExpansion/build/autotest/screenshots/22-30_bank_building.png)
- 7-7 `bank_tab`：[7-7_bank_tab.png](../../Source/TradeExpansion/build/autotest/screenshots/7-7_bank_tab.png)
- 7-7 `bank_tab`：[7-7_bank_after.png](../../Source/TradeExpansion/build/autotest/screenshots/7-7_bank_after.png)
- 2-18 `trade_refused_messages`：[2-18_insufficient_funds.png](../../Source/TradeExpansion/build/autotest/screenshots/2-18_insufficient_funds.png)
- 2-18 `trade_refused_messages`：[2-18_stock_full.png](../../Source/TradeExpansion/build/autotest/screenshots/2-18_stock_full.png)
- 7-11 `bank_refused_messages`：[7-11_withdraw_too_much.png](../../Source/TradeExpansion/build/autotest/screenshots/7-11_withdraw_too_much.png)
- 7-11 `bank_refused_messages`：[7-11_deposit_too_much.png](../../Source/TradeExpansion/build/autotest/screenshots/7-11_deposit_too_much.png)
- 8-7 `exchange_refused_and_fee`：[8-7_exchange_refused.png](../../Source/TradeExpansion/build/autotest/screenshots/8-7_exchange_refused.png)
- 8-7 `exchange_refused_and_fee`：[8-7_exchange_fee.png](../../Source/TradeExpansion/build/autotest/screenshots/8-7_exchange_fee.png)
- 35-1 `exchange_fee_from_server`：[35-1_server_exchange_fee.png](../../Source/TradeExpansion/build/autotest/screenshots/35-1_server_exchange_fee.png)
- 9-2 `quest_tab`：[9-2_request_selected.png](../../Source/TradeExpansion/build/autotest/screenshots/9-2_request_selected.png)
- 9-2 `quest_tab`：[9-2_delivered.png](../../Source/TradeExpansion/build/autotest/screenshots/9-2_delivered.png)
- 16-5 `quest_tab`：[16-5_accepted.png](../../Source/TradeExpansion/build/autotest/screenshots/16-5_accepted.png)
- 16-5 `quest_tab`：[16-5_reputation_after_delivery.png](../../Source/TradeExpansion/build/autotest/screenshots/16-5_reputation_after_delivery.png)
- 16-4 `quest_locked`：[16-4_locked.png](../../Source/TradeExpansion/build/autotest/screenshots/16-4_locked.png)
- 16-7 `quest_locked`：[16-7_reward_level3.png](../../Source/TradeExpansion/build/autotest/screenshots/16-7_reward_level3.png)
- 21-1・21-5・21-7 `transport_request`：[21-1_transport_selected.png](../../Source/TradeExpansion/build/autotest/screenshots/21-1_transport_selected.png)
- 21-1・21-5・21-7 `transport_request`：[21-5_deliver_button.png](../../Source/TradeExpansion/build/autotest/screenshots/21-5_deliver_button.png)
- 21-2 `transport_request`：[21-2_crate_taken.png](../../Source/TradeExpansion/build/autotest/screenshots/21-2_crate_taken.png)
- 21-4 `transport_taken_by_other`：[21-4_taken_by_other.png](../../Source/TradeExpansion/build/autotest/screenshots/21-4_taken_by_other.png)
- 22-2・22-3・22-4 `town_donations`：[22-2_town_donations.png](../../Source/TradeExpansion/build/autotest/screenshots/22-2_town_donations.png)
- 22-2・22-3・22-4 `town_donations`：[22-3_donated.png](../../Source/TradeExpansion/build/autotest/screenshots/22-3_donated.png)
- 22-2・22-3・22-4 `town_donations`：[22-4_not_enough.png](../../Source/TradeExpansion/build/autotest/screenshots/22-4_not_enough.png)
- 28-8 `town_donations`：[28-8_park_donation.png](../../Source/TradeExpansion/build/autotest/screenshots/28-8_park_donation.png)
- 22-10 `town_other_player_donates`：[22-10_other_player_donated.png](../../Source/TradeExpansion/build/autotest/screenshots/22-10_other_player_donated.png)
- 22-22・22-25 `town_build_reasons`：[22-22_reputation.png](../../Source/TradeExpansion/build/autotest/screenshots/22-22_reputation.png)
- 22-22・22-25 `town_build_reasons`：[22-23b_materials.png](../../Source/TradeExpansion/build/autotest/screenshots/22-23b_materials.png)
- 22-22・22-25 `town_build_reasons`：[22-25_limit.png](../../Source/TradeExpansion/build/autotest/screenshots/22-25_limit.png)
- 22-23 `town_materials_and_stake`：[22-23_materials_donated.png](../../Source/TradeExpansion/build/autotest/screenshots/22-23_materials_donated.png)
- 22-35 `town_materials_and_stake`：[22-35_stake.png](../../Source/TradeExpansion/build/autotest/screenshots/22-35_stake.png)
- 22-23 `town_material_cap`：[22-23_material_cap.png](../../Source/TradeExpansion/build/autotest/screenshots/22-23_material_cap.png)
- 22-23b `town_material_cap`：[22-23b_multiplier_2.png](../../Source/TradeExpansion/build/autotest/screenshots/22-23b_multiplier_2.png)
- 22-23b `town_material_cap`：[22-23b_all_donated.png](../../Source/TradeExpansion/build/autotest/screenshots/22-23b_all_donated.png)
- 22-24・22-26・22-33・29-13 `town_row_states`：[22-24_rows.png](../../Source/TradeExpansion/build/autotest/screenshots/22-24_rows.png)
- 34-2 `town_size_by_style`：[34-2_desert_sizes.png](../../Source/TradeExpansion/build/autotest/screenshots/34-2_desert_sizes.png)
- 44-1・44-8 `town_levels`：[layout_ja_jp_854x480_GUI_auto_level1.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_level1.png)
- 44-1・44-8 `town_levels`：[44-1_directions.png](../../Source/TradeExpansion/build/autotest/screenshots/44-1_directions.png)
- 44-1・44-8 `town_levels`：[layout_ja_jp_854x480_GUI_auto_level2.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_level2.png)
- 22-32 `facility_sign_opens_tab`：[22-32_sign_quest_hall.png](../../Source/TradeExpansion/build/autotest/screenshots/22-32_sign_quest_hall.png)
- 22-32 `facility_sign_opens_tab`：[22-32_sign_bank.png](../../Source/TradeExpansion/build/autotest/screenshots/22-32_sign_bank.png)
- 22-32 `facility_sign_opens_tab`：[22-32_sign_warehouse.png](../../Source/TradeExpansion/build/autotest/screenshots/22-32_sign_warehouse.png)
- 22-32 `facility_sign_opens_tab`：[22-32_sign_inn.png](../../Source/TradeExpansion/build/autotest/screenshots/22-32_sign_inn.png)
- 37-2 `mint_panel`：[layout_mint_exchange.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_mint_exchange.png)
- 37-2 `mint_panel`：[37-2_mint.png](../../Source/TradeExpansion/build/autotest/screenshots/37-2_mint.png)
- 26-20 `tabs_turned_off`：[22-9_no_town_tab.png](../../Source/TradeExpansion/build/autotest/screenshots/22-9_no_town_tab.png)
- 26-20 `tabs_turned_off`：[26-20_staff_tab_kept.png](../../Source/TradeExpansion/build/autotest/screenshots/26-20_staff_tab_kept.png)
- 26-20 `tabs_turned_off`：[26-20_staff_tab_gone.png](../../Source/TradeExpansion/build/autotest/screenshots/26-20_staff_tab_gone.png)
- 26-20 `tabs_turned_off`：[24-7_no_trends.png](../../Source/TradeExpansion/build/autotest/screenshots/24-7_no_trends.png)
- 26-4 `staff_hire_carrier`：[26-3_carrier_goods.png](../../Source/TradeExpansion/build/autotest/screenshots/26-3_carrier_goods.png)
- 26-4 `staff_hire_carrier`：[26-4_destinations.png](../../Source/TradeExpansion/build/autotest/screenshots/26-4_destinations.png)
- 26-4 `staff_hire_carrier`：[26-4_setup.png](../../Source/TradeExpansion/build/autotest/screenshots/26-4_setup.png)
- 26-4 `staff_hire_carrier`：[26-4_hired.png](../../Source/TradeExpansion/build/autotest/screenshots/26-4_hired.png)
- 26-9 `staff_carrier_trip`：[26-6_wait_funds.png](../../Source/TradeExpansion/build/autotest/screenshots/26-6_wait_funds.png)
- 26-9 `staff_carrier_trip`：[26-6_outbound.png](../../Source/TradeExpansion/build/autotest/screenshots/26-6_outbound.png)
- 26-9 `staff_carrier_trip`：[26-7_returning.png](../../Source/TradeExpansion/build/autotest/screenshots/26-7_returning.png)
- 26-9 `staff_carrier_trip`：[26-7_back_paused.png](../../Source/TradeExpansion/build/autotest/screenshots/26-7_back_paused.png)
- 26-9 `staff_carrier_trip`：[26-9_wait_price.png](../../Source/TradeExpansion/build/autotest/screenshots/26-9_wait_price.png)
- 26-13 `staff_clerk`：[26-11_clerk_goods.png](../../Source/TradeExpansion/build/autotest/screenshots/26-11_clerk_goods.png)
- 26-13 `staff_clerk`：[26-13_unpaid.png](../../Source/TradeExpansion/build/autotest/screenshots/26-13_unpaid.png)
- 26-15・26-17 `staff_limit_and_other_market`：[26-5_auto_setup.png](../../Source/TradeExpansion/build/autotest/screenshots/26-5_auto_setup.png)
- 26-15・26-17 `staff_limit_and_other_market`：[26-17_limit.png](../../Source/TradeExpansion/build/autotest/screenshots/26-17_limit.png)
- 26-15・26-17 `staff_limit_and_other_market`：[26-15_other_market.png](../../Source/TradeExpansion/build/autotest/screenshots/26-15_other_market.png)
- 26-25 `staff_layout`：[26-25_ja_jp_854x480_GUI_auto_staff__-1.png](../../Source/TradeExpansion/build/autotest/screenshots/26-25_ja_jp_854x480_GUI_auto_staff__-1.png)
- 26-25 `staff_layout`：[26-25_ja_jp_854x480_GUI_auto_staff__2.png](../../Source/TradeExpansion/build/autotest/screenshots/26-25_ja_jp_854x480_GUI_auto_staff__2.png)
- 26-25 `staff_layout`：[26-25_ja_jp_854x480_GUI_auto_staff__3.png](../../Source/TradeExpansion/build/autotest/screenshots/26-25_ja_jp_854x480_GUI_auto_staff__3.png)
- 26-25 `staff_layout`：[26-25_ja_jp_854x480_GUI_auto_staff__4.png](../../Source/TradeExpansion/build/autotest/screenshots/26-25_ja_jp_854x480_GUI_auto_staff__4.png)
- 26-25 `staff_layout`：[26-25_en_us_854x480_GUI_auto_staff__-1.png](../../Source/TradeExpansion/build/autotest/screenshots/26-25_en_us_854x480_GUI_auto_staff__-1.png)
- 26-25 `staff_layout`：[26-25_en_us_854x480_GUI_auto_staff__2.png](../../Source/TradeExpansion/build/autotest/screenshots/26-25_en_us_854x480_GUI_auto_staff__2.png)
- 26-25 `staff_layout`：[26-25_en_us_854x480_GUI_auto_staff__3.png](../../Source/TradeExpansion/build/autotest/screenshots/26-25_en_us_854x480_GUI_auto_staff__3.png)
- 26-25 `staff_layout`：[26-25_en_us_854x480_GUI_auto_staff__4.png](../../Source/TradeExpansion/build/autotest/screenshots/26-25_en_us_854x480_GUI_auto_staff__4.png)
- 26-23 `staff_carrier_change`：[26-27_return_cargo.png](../../Source/TradeExpansion/build/autotest/screenshots/26-27_return_cargo.png)
- 26-23 `staff_carrier_change`：[26-23_change_setup.png](../../Source/TradeExpansion/build/autotest/screenshots/26-23_change_setup.png)
- 26-23 `staff_carrier_change`：[26-23_changed.png](../../Source/TradeExpansion/build/autotest/screenshots/26-23_changed.png)
- 26-24・26-12 `staff_clerk_change`：[26-24_change_setup.png](../../Source/TradeExpansion/build/autotest/screenshots/26-24_change_setup.png)
- 26-24・26-12 `staff_clerk_change`：[26-12_sold_out.png](../../Source/TradeExpansion/build/autotest/screenshots/26-12_sold_out.png)
- 26-8・26-27 `staff_auto_carrier`：[26-8_auto_outbound.png](../../Source/TradeExpansion/build/autotest/screenshots/26-8_auto_outbound.png)
- 26-8・26-27 `staff_auto_carrier`：[26-27_auto_back.png](../../Source/TradeExpansion/build/autotest/screenshots/26-27_auto_back.png)
- 26-8・26-27 `staff_auto_carrier`：[26-28_before_withdraw.png](../../Source/TradeExpansion/build/autotest/screenshots/26-28_before_withdraw.png)
- 26-8・26-27 `staff_auto_carrier`：[26-12_withdrawn.png](../../Source/TradeExpansion/build/autotest/screenshots/26-12_withdrawn.png)
- 35-3 `staff_harbor_watchtower`：[35-3_harbor_destination.png](../../Source/TradeExpansion/build/autotest/screenshots/35-3_harbor_destination.png)
- 35-3 `staff_harbor_watchtower`：[35-3_watchtower_destination.png](../../Source/TradeExpansion/build/autotest/screenshots/35-3_watchtower_destination.png)
- 13-10 `clock_advance_staff_and_town`：[13-10_staff_after_clock_advance.png](../../Source/TradeExpansion/build/autotest/screenshots/13-10_staff_after_clock_advance.png)
- 13-10 `clock_advance_staff_and_town`：[13-10_town_after_clock_advance.png](../../Source/TradeExpansion/build/autotest/screenshots/13-10_town_after_clock_advance.png)
- 26-26 `staff_backhaul_hint`：[26-26_return_cargo_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/26-26_return_cargo_tooltip.png)
- 26-26 `staff_backhaul_hint`：[26-26_return_cargo_setup.png](../../Source/TradeExpansion/build/autotest/screenshots/26-26_return_cargo_setup.png)
- 26-26 `staff_backhaul_hint`：[26-26_setup_scrolled.png](../../Source/TradeExpansion/build/autotest/screenshots/26-26_setup_scrolled.png)
- 26-29 `staff_empty_trip`：[26-29_empty_trip_return_cargo.png](../../Source/TradeExpansion/build/autotest/screenshots/26-29_empty_trip_return_cargo.png)
- 26-22 `staff_carrier_moves_price`：[26-22_carrier_moved_price.png](../../Source/TradeExpansion/build/autotest/screenshots/26-22_carrier_moved_price.png)
- 43-1 `staff_roam_and_auto`：[43-1_roam_row.png](../../Source/TradeExpansion/build/autotest/screenshots/43-1_roam_row.png)
- 43-1 `staff_roam_and_auto`：[43-1_roam_hired.png](../../Source/TradeExpansion/build/autotest/screenshots/43-1_roam_hired.png)
- 43-3・43-7・43-9 `staff_roam_and_auto`：[43-3_to_auto_button.png](../../Source/TradeExpansion/build/autotest/screenshots/43-3_to_auto_button.png)
- 43-3・43-7・43-9 `staff_roam_and_auto`：[43-7_talk_opens_staff.png](../../Source/TradeExpansion/build/autotest/screenshots/43-7_talk_opens_staff.png)
- 43-3・43-7・43-9 `staff_roam_and_auto`：[43-9_notebook_staff.png](../../Source/TradeExpansion/build/autotest/screenshots/43-9_notebook_staff.png)
- 26-10 `staff_accident`：[26-6_no_margin.png](../../Source/TradeExpansion/build/autotest/screenshots/26-6_no_margin.png)
- 26-10 `staff_accident`：[26-10_resting.png](../../Source/TradeExpansion/build/autotest/screenshots/26-10_resting.png)
- 26-10 `staff_accident`：[26-10_quit.png](../../Source/TradeExpansion/build/autotest/screenshots/26-10_quit.png)
- 2-20 `market_gone_while_open`：[2-20_good_left.png](../../Source/TradeExpansion/build/autotest/screenshots/2-20_good_left.png)
- 2-20 `market_gone_while_open`：[2-20_market_deleted.png](../../Source/TradeExpansion/build/autotest/screenshots/2-20_market_deleted.png)
- 4-3 `reopen_world_keeps_market`：[4-3_reopened.png](../../Source/TradeExpansion/build/autotest/screenshots/4-3_reopened.png)
- 22-11・22-40・23-8・24-8 `reopen_world_keeps_town_and_staff`：[22-40_reopened_town.png](../../Source/TradeExpansion/build/autotest/screenshots/22-40_reopened_town.png)
- 22-11・22-40・23-8・24-8 `reopen_world_keeps_town_and_staff`：[26-18_reopened_staff.png](../../Source/TradeExpansion/build/autotest/screenshots/26-18_reopened_staff.png)
- 22-11・22-40・23-8・24-8 `reopen_world_keeps_town_and_staff`：[22-40_completed_after_reopen.png](../../Source/TradeExpansion/build/autotest/screenshots/22-40_completed_after_reopen.png)
- 11-2 `where_show_lines`：[11-2_where_show_at_stall.png](../../Source/TradeExpansion/build/autotest/screenshots/11-2_where_show_at_stall.png)
- 11-2 `where_show_lines`：[11-2_where_show_red.png](../../Source/TradeExpansion/build/autotest/screenshots/11-2_where_show_red.png)
- 22-24b `construction_effects`：[22-24b_site_under_construction.png](../../Source/TradeExpansion/build/autotest/screenshots/22-24b_site_under_construction.png)
- 2-6 `stall_facing_and_shape`：[2-6_stall_facing_north.png](../../Source/TradeExpansion/build/autotest/screenshots/2-6_stall_facing_north.png)
- 2-6 `stall_facing_and_shape`：[2-6_stall_facing_east.png](../../Source/TradeExpansion/build/autotest/screenshots/2-6_stall_facing_east.png)
- 2-6 `stall_facing_and_shape`：[2-6_stall_facing_south.png](../../Source/TradeExpansion/build/autotest/screenshots/2-6_stall_facing_south.png)
- 2-6 `stall_facing_and_shape`：[2-6_stall_facing_west.png](../../Source/TradeExpansion/build/autotest/screenshots/2-6_stall_facing_west.png)
- 6-10b `trader_robe_colours`：[6-10b_robe_colours.png](../../Source/TradeExpansion/build/autotest/screenshots/6-10b_robe_colours.png)
- 6-10b `trader_robe_colours`：[6-10b_robe_colours_after_reload.png](../../Source/TradeExpansion/build/autotest/screenshots/6-10b_robe_colours_after_reload.png)
- 6-10 `trader_name_tag_and_eggs`：[6-10_spawn_eggs_and_name.png](../../Source/TradeExpansion/build/autotest/screenshots/6-10_spawn_eggs_and_name.png)
- 22-36b `stake_outlines`：[22-36b_stake_outlines.png](../../Source/TradeExpansion/build/autotest/screenshots/22-36b_stake_outlines.png)
- 22-36b `stake_placed`：[22-36b_stake_placed.png](../../Source/TradeExpansion/build/autotest/screenshots/22-36b_stake_placed.png)
- 2-11 `sold_out_and_not_buying`：[2-11_price_rose.png](../../Source/TradeExpansion/build/autotest/screenshots/2-11_price_rose.png)
- 2-11 `sold_out_and_not_buying`：[2-11_sold_out.png](../../Source/TradeExpansion/build/autotest/screenshots/2-11_sold_out.png)
- 2-12 `sold_out_and_not_buying`：[2-12_price_fell.png](../../Source/TradeExpansion/build/autotest/screenshots/2-12_price_fell.png)
- 2-12 `sold_out_and_not_buying`：[2-12_not_buying.png](../../Source/TradeExpansion/build/autotest/screenshots/2-12_not_buying.png)
- 22-27 `debug_tooltip_warehouse_and_consumables`：[22-27_warehouse_stock_limit.png](../../Source/TradeExpansion/build/autotest/screenshots/22-27_warehouse_stock_limit.png)
- 30-7・32-2 `debug_tooltip_warehouse_and_consumables`：[30-7_consumable_debug_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/30-7_consumable_debug_tooltip.png)
- 7-6 `died_with_wallet`：[7-6_cash_before_dying.png](../../Source/TradeExpansion/build/autotest/screenshots/7-6_cash_before_dying.png)
- 7-6 `died_with_wallet`：[7-6_cash_after_dying.png](../../Source/TradeExpansion/build/autotest/screenshots/7-6_cash_after_dying.png)
- 7-7 `died_with_wallet`：[7-7_bank_after_dying.png](../../Source/TradeExpansion/build/autotest/screenshots/7-7_bank_after_dying.png)
- 14-1・14-5 `dedicated_server_one_player`：[14-1_dedicated_trade_screen.png](../../Source/TradeExpansion/build/autotest/screenshots/14-1_dedicated_trade_screen.png)
- 13-2 `dedicated_server_one_player`：[13-2_settings_on_server.png](../../Source/TradeExpansion/build/autotest/screenshots/13-2_settings_on_server.png)
- 11-2 `where_show_natural_village`：[11-2_where_show_village.png](../../Source/TradeExpansion/build/autotest/screenshots/11-2_where_show_village.png)
- 6-1・6-2 `where_show_natural_village`：[6-1_generated_stall.png](../../Source/TradeExpansion/build/autotest/screenshots/6-1_generated_stall.png)
- 1-1 `startup_without_modmenu_yacl`：[1-1_title_without_modmenu_yacl.png](../../Source/TradeExpansion/build/autotest/screenshots/1-1_title_without_modmenu_yacl.png)
- 15-3 `trade_without_modmenu_yacl`：[15-3_bought_without_modmenu_yacl.png](../../Source/TradeExpansion/build/autotest/screenshots/15-3_bought_without_modmenu_yacl.png)
- 1-6 `startup_modmenu_without_yacl`：[1-2_mod_list.png](../../Source/TradeExpansion/build/autotest/screenshots/1-2_mod_list.png)
- 1-6 `startup_modmenu_without_yacl`：[1-6_mod_list_without_yacl.png](../../Source/TradeExpansion/build/autotest/screenshots/1-6_mod_list_without_yacl.png)
- 1-7 `startup_yacl_without_modmenu`：[1-7_title_without_modmenu.png](../../Source/TradeExpansion/build/autotest/screenshots/1-7_title_without_modmenu.png)
- 1-7 `startup_yacl_without_modmenu`：[1-7_settings_without_modmenu.png](../../Source/TradeExpansion/build/autotest/screenshots/1-7_settings_without_modmenu.png)
- 25-2 `viewer_keys`：[25-2_JEI_R.png](../../Source/TradeExpansion/build/autotest/screenshots/25-2_JEI_R.png)
- 25-2 `viewer_keys`：[25-2_JEI_U.png](../../Source/TradeExpansion/build/autotest/screenshots/25-2_JEI_U.png)
- 25-6 `viewer_keys`：[25-6_JEI_stall_uses.png](../../Source/TradeExpansion/build/autotest/screenshots/25-6_JEI_stall_uses.png)
- 25-3 `viewer_page`：[25-3_JEI_page.png](../../Source/TradeExpansion/build/autotest/screenshots/25-3_JEI_page.png)
- 25-3 `viewer_page`：[25-3_JEI_shortage_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/25-3_JEI_shortage_tooltip.png)
- 25-4 `viewer_page`：[25-4_JEI_new_price.png](../../Source/TradeExpansion/build/autotest/screenshots/25-4_JEI_new_price.png)
- 25-5 `viewer_page_none`：[25-5_JEI_none.png](../../Source/TradeExpansion/build/autotest/screenshots/25-5_JEI_none.png)
- 25-8 `viewer_reload`：[25-8_JEI_added_good.png](../../Source/TradeExpansion/build/autotest/screenshots/25-8_JEI_added_good.png)
- 30-1 `viewer_new_goods`：[30-1_JEI_elytra.png](../../Source/TradeExpansion/build/autotest/screenshots/30-1_JEI_elytra.png)
- 30-1 `viewer_new_goods`：[30-1_JEI_trident.png](../../Source/TradeExpansion/build/autotest/screenshots/30-1_JEI_trident.png)
- 30-1 `viewer_new_goods`：[30-1_JEI_diamond_pickaxe.png](../../Source/TradeExpansion/build/autotest/screenshots/30-1_JEI_diamond_pickaxe.png)
- 30-1 `viewer_new_goods`：[30-1_JEI_diamond_chestplate.png](../../Source/TradeExpansion/build/autotest/screenshots/30-1_JEI_diamond_chestplate.png)
- 20-2 `xaero_share_line`：[20-2_xaero_chat.png](../../Source/TradeExpansion/build/autotest/screenshots/20-2_xaero_chat.png)
- 20-2 `xaero_share_line`：[20-2_xaero_add.png](../../Source/TradeExpansion/build/autotest/screenshots/20-2_xaero_add.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_quest_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_quest_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_warehouse_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_warehouse_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_inn_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_inn_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_bank_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_bank_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_fountain_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_fountain_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_park_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_park_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_clock_tower_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_clock_tower_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_watchtower_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_watchtower_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_tavern_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_tavern_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_market_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_market_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_harbor_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_harbor_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_theater_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_theater_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_hot_spring_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_hot_spring_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_festival_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_festival_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_mint_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_mint_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_station_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_station_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_appraiser_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_appraiser_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_wholesaler_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_wholesaler_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_guild_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_guild_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_chapel_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_chapel_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_town_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_town_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_workshop_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_workshop_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_savanna_school_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_savanna_school_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_quest_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_quest_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_warehouse_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_warehouse_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_inn_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_inn_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_bank_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_bank_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_fountain_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_fountain_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_park_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_park_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_clock_tower_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_clock_tower_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_watchtower_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_watchtower_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_tavern_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_tavern_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_market_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_market_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_harbor_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_harbor_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_theater_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_theater_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_hot_spring_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_hot_spring_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_festival_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_festival_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_mint_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_mint_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_station_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_station_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_appraiser_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_appraiser_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_wholesaler_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_wholesaler_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_guild_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_guild_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_chapel_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_chapel_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_town_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_town_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_workshop_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_workshop_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_snowy_school_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_snowy_school_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_quest_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_quest_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_warehouse_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_warehouse_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_inn_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_inn_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_bank_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_bank_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_fountain_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_fountain_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_park_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_park_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_clock_tower_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_clock_tower_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_watchtower_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_watchtower_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_tavern_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_tavern_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_market_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_market_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_harbor_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_harbor_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_theater_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_theater_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_hot_spring_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_hot_spring_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_festival_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_festival_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_mint_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_mint_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_station_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_station_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_appraiser_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_appraiser_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_wholesaler_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_wholesaler_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_guild_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_guild_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_chapel_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_chapel_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_town_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_town_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_workshop_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_workshop_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_taiga_school_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_taiga_school_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_quest_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_quest_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_warehouse_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_warehouse_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_inn_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_inn_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_bank_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_bank_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_fountain_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_fountain_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_park_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_park_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_clock_tower_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_clock_tower_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_watchtower_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_watchtower_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_tavern_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_tavern_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_market_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_market_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_harbor_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_harbor_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_theater_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_theater_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_hot_spring_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_hot_spring_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_festival_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_festival_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_mint_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_mint_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_station_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_station_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_appraiser_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_appraiser_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_wholesaler_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_wholesaler_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_guild_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_guild_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_chapel_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_chapel_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_town_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_town_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_workshop_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_workshop_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_nether_school_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_nether_school_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_quest_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_quest_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_warehouse_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_warehouse_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_inn_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_inn_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_bank_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_bank_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_fountain_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_fountain_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_park_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_park_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_clock_tower_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_clock_tower_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_watchtower_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_watchtower_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_tavern_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_tavern_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_market_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_market_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_harbor_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_harbor_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_theater_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_theater_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_hot_spring_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_hot_spring_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_festival_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_festival_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_mint_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_mint_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_station_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_station_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_appraiser_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_appraiser_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_wholesaler_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_wholesaler_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_guild_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_guild_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_chapel_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_chapel_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_town_hall_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_town_hall_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_workshop_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_workshop_lv3t.png)
- 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 `building_looks`：[look_end_school_lv3t.png](../../Source/TradeExpansion/build/autotest/screenshots/look_end_school_lv3t.png)
