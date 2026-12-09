# ゲーム内の自動テストの結果

`autotest.bat`（`Source/TradeExpansion`）が作る生成物です。手で直さないでください。結果はチェックリスト（`ingame-checklist.md`）の各項目にも書き込まれます。

- サーバー：バージョン 0.4.1-dev.3+26.4、2026-12-09 09:37、240 件中 0 件失敗
- クライアント：バージョン 0.3.34、2026-12-03 20:46、3 件中 0 件失敗
- クライアント（Mod Menu・YACL なし）：バージョン 0.3.31、2026-12-02 18:59、3 件中 0 件失敗
- クライアント（Mod Menu だけ）：バージョン 0.3.31、2026-12-02 18:58、2 件中 0 件失敗
- クライアント（YACL だけ）：バージョン 0.3.31、2026-12-02 18:58、2 件中 0 件失敗
- クライアント（JEI）：バージョン 0.3.33、2026-12-02 20:40、8 件中 0 件失敗
- クライアント（REI）：バージョン 0.3.33、2026-12-02 20:40、7 件中 0 件失敗
- クライアント（JourneyMap）：バージョン 0.3.33、2026-12-02 20:40、3 件中 0 件失敗
- クライアント（Xaero's Minimap）：バージョン 0.4.1-dev.4+26.4、2026-12-09 18:09、2 件中 0 件失敗
- クライアント（建物の画像）：バージョン 0.3.17、2026-11-23 16:05、2 件中 0 件失敗
- チェックリスト 434 項目のうち、今回 自動で完了 109・一部を確認 199・失敗 0

## すべての項目

| 項目 | テスト | 側 | 結果 | 確認した範囲 |
|---|---|---|---|---|
| 2-1 | `stall_recipe` | サーバー | ✔ | 全部 |
| 2-3 | `stall_in_village` | サーバー | ✔ | 全部 |
| 2-4 | `stall_outside_village` | サーバー | ✔ | 全部 |
| 2-5 | `stall_too_close` | サーバー | ✔ | 全部 |
| 2-8 | `stall_opens_menu` | サーバー | ✔ | サーバー側で交易画面が開くことのみ |
| 2-10 | `buy_pays_total` | サーバー | ✔ | 品が手に入り、所持金が合計額どおり減ることのみ（財布へのお釣りは見ていない） |
| 2-11 | `buy_raises_price_until_sold_out` | サーバー | ✔ | 買うたびに値段が上がり、在庫が0になると買えないこと（「売り切れ」「入荷まで」の表示は見ていない） |
| 2-12 | `sell_pays_and_lowers_price_until_full` | サーバー | ✔ | 所持金が増えて値段が下がり、在庫が上限で売れないこと（「買取停止」の表示は見ていない） |
| 2-14 | `shift_all_beyond_limit` | サーバー | ✔ | 上限（64）を超える数量の Shift 取引をサーバーが受け付けることのみ（最大数は画面側で計算） |
| 2-15 | `change_drops_when_full` | サーバー | ✔ | 全部 |
| 2-17 | `creative_cannot_trade` | サーバー | ✔ | 全部 |
| — | `buy_without_money` | サーバー | ✔ | 全部 |
| — | `sell_without_items` | サーバー | ✔ | 全部 |
| — | `price_changed_is_refused` | サーバー | ✔ | 全部 |
| — | `card_without_card` | サーバー | ✔ | 全部 |
| — | `unknown_or_missing_good` | サーバー | ✔ | 全部 |
| 3-10 | `snapshot_totals_match` | サーバー | ✔ | 画面と同じ計算（スナップショットの値）で 1・16・64 個とも確定できること（割引の表示は見ていない） |
| 16-3 | `reputation_prices_match` | サーバー | ✔ | 評判「お得意様」で買値が下がり売値が上がり、表示どおりに確定できること（評判の名前の表示は見ていない） |
| 4-1 | `advance_recovers_half` | サーバー | ✔ | 全部 |
| 7-1 | `wallet_recipe` | サーバー | ✔ | 全部 |
| 8-3 | `minting_copper_not_iron` | サーバー | ✔ | 全部 |
| 8-4 | `emerald_coin_stonecutter` | サーバー | ✔ | 全部 |
| 14-3 | `two_players_buy_the_last_one` | サーバー | ✔ | 同じ屋台を開いた仮のプレイヤー2人が、残り1個の品を同じティックのうちに同じ相場（どちらも買える見込みの合計額）で買おうとすると、先の人だけが買え、後の人は断られて所持金も持ち物も変わらず、在庫が二重に減らないこと（本物の2人の画面は見ていない） |
| 17-1 | `starting_money` | サーバー | ✔ | 全部 |
| 4-2 | `propagation_by_distance` | サーバー | ✔ | 全部 |
| 4-4 | `consumables_come_back` | サーバー | ✔ | 全部 |
| 4-5 | `goods_set_base_price` | サーバー | ✔ | 全部 |
| 7-2 | `wallet_picks_up_coins` | サーバー | ✔ | 財布を持って拾ったコインが財布に入り、インベントリに出ないこと（拾う音・表示は見ていない） |
| 7-5 | `wallet_capacity` | サーバー | ✔ | 全部 |
| 7-6・7-7 | `bank_deposit_withdraw_death` | サーバー | ✔ | 預け入れ・引き出しで残高が増減し、死ぬと財布ごと落ちて銀行の残高は減らないこと（画面の表示は見ていない） |
| 7-8・7-9 | `card_issue_and_pay` | サーバー | ✔ | 全部 |
| 7-10 | `card_reissue_and_other_player` | サーバー | ✔ | 全部 |
| 18-3 | `sell_all_leaves_hotbar` | サーバー | ✔ | 表示どおりの合計を受け取り、ホットバーの品は残ること（確認の枠・除外の操作は見ていない） |
| 18-4 | `sell_all_stock_limit` | サーバー | ✔ | 上限を超える数では全体が中止され、売れる分だけなら売れること（「40個（64個中）」の表示は見ていない） |
| 18-5 | `sell_all_price_changed` | サーバー | ✔ | ほかのプレイヤーが先に売ると「価格が変わった」で中止され、新しい相場が届くこと（画面の更新は見ていない） |
| 9-2 | `quest_deliver` | サーバー | ✔ | 品を持って納品すると品が減り、報酬が入ること（一覧の表示は見ていない） |
| 9-3 | `quests_expire_and_refill` | サーバー | ✔ | 全部 |
| 9-4 | `shortages_pay_more_and_rotate` | サーバー | ✔ | 全部 |
| 9-5・9-6・9-7 | `shortage_fulfill_grows_village` | サーバー | ✔ | 品不足の品を満たす数（テストでは4）だけ売ると品不足が終わり、発展度のおまけが入ってチャットが届き、画面に送る「あと N 個」が正しいこと。満たすと元気が上がり、満たさずに期間が終わると下がり、元気25で発展度が0.95倍になること。ベッドが空いていないと村人は来ず、空いていれば1人来ること（ツールチップと「発展」タブの表示、3回で村人が来る既定値は見ていない） |
| 9-8 | `vigor_partly_sold_recovers_and_trades` | サーバー | ✔ | 全部 |
| 21-1・21-2・21-5・21-6・21-7 | `transport_take_and_deliver` | サーバー | ✔ | 輸送依頼が1件あり、受け取ると保証金が引かれ荷箱が手に入り、出した市場では届けられず、届け先で報酬＋保証金を受け取って両方の評判が上がること（一覧・荷箱の説明の表示は見ていない） |
| 21-4 | `transport_taken_by_other_player` | サーバー | ✔ | ほかのプレイヤー（サーバーに足した2人目）が、受け取られた輸送依頼を受け取ろうとすると「受け取り済み」で断られ、保証金も引かれず荷箱も増えず、依頼は最初の人のままであること（本物の2人の画面は見ていない） |
| 21-3 | `transport_deposit_funds_and_card` | サーバー | ✔ | 所持金が保証金より少ないと受け取れず、カード払いなら口座から引かれること |
| 21-8 | `transport_expires` | サーバー | ✔ | 期限を過ぎると届け先で「期限が切れています」になり、出した市場の評判が下がること（荷箱の説明の表示は見ていない） |
| 21-9 | `transport_per_market_zero` | サーバー | ✔ | 全部 |
| 21-10 | `transport_needs_another_market` | サーバー | ✔ | 全部 |
| 26-2 | `staff_needs_reputation` | サーバー | ✔ | 評判「よそ者」では雇えないこと（ボタンと説明の表示は見ていない） |
| 26-5・26-6・26-7・26-14・26-22・26-30 | `carrier_round_trip` | サーバー | ✔ | おまかせを雇い、資金不足 → 所持金を入れると仕入れて出かけ、行き先で売って戻り、歩合が利益の2割になること。出かけている間は解雇できず、休ませると戻ってから止まること。仕入れで相場が1個 0.35 動くこと。帰り荷 OFF では帰り荷を仕入れないこと（画面の表示は見ていない） |
| 26-27・26-29 | `carrier_return_cargo` | サーバー | ✔ | 行きに儲からなくても帰り荷の見込みで空荷で出かけ、行き先で帰り荷を仕入れ、戻って売ると歩合に帰り荷の利益も入ること（ログの文と右パネルは見ていない） |
| 26-30 | `carrier_backhaul_off_no_empty_trip` | サーバー | ✔ | 帰り荷 OFF では、行きに儲からない時に空荷で出かけないこと（見込みの表示は見ていない） |
| 26-11・26-12 | `clerk_sells_and_sold_out` | サーバー | ✔ | 番頭を雇うと品が預けられ、売れて「売り切れ」になり、預けると再開し、引取で品が戻ること（一覧の見込みの表示は見ていない） |
| 26-18 | `clerk_saved` | サーバー | ✔ | 番頭（品を預けて休止中、所持金入り）の所持金・預かった品・様子・ログ・設定が、保存データの書き出しと読み直しで同じこと（ワールドを実際に開き直すのは運び屋だけ見た） |
| 26-20 | `staff_turned_off` | サーバー | ✔ | staff.enabled を OFF にすると、運送中の運び屋が止まり（日が進んでも着かない）、雇う・所持金を入れる・休ませる・品を変えるは断られ、出金・引取・解雇は運送中でもでき、所持金と荷が手元に戻ること。ON に戻すと止まっていた運び屋が続きから着くこと（タブの表示は tabs_turned_off で見る） |
| 26-16・26-17 | `staff_dismiss_and_limit` | サーバー | ✔ | 解雇で所持金と品が戻って一覧から消えること、3人まで雇えて4人目は断られること |
| 26-19 | `staff_pay_by_card` | サーバー | ✔ | カード払いで雇う・所持金を入れると口座から引かれ（手数料つき）、カードで出金すると口座に入ること |
| 26-21 | `staff_home_market_deleted` | サーバー | ✔ | 全部 |
| 13-10 | `clock_advance_moves_everything` | サーバー | ✔ | 市場の時計だけが進み、依頼の入れ替え・預金の利息・相場の回復がまとめて進むこと（画面の表示の更新は見ていない） |
| 43-1 | `carrier_roams_to_the_best` | サーバー | ✔ | 「毎回選ぶ」で雇った運び屋が、出かけるたびに今いちばん儲かる行き先へ行き、儲かる行き先が変わると次の往復で行き先を変えること（行き先の一覧の「毎回選ぶ」の行は見ていない） |
| 9-9 | `carrier_fulfills_shortage` | サーバー | ✔ | 全部 |
| 43-2・43-3 | `fixed_carrier_told_and_made_auto` | サーバー | ✔ | 品を決めた運び屋が1日儲からないとログとチャットで一度だけ知らせ、「おまかせ」への変更で行き先と1回に運ぶ数はそのままおまかせになること（ボタンの表示は見ていない） |
| 43-4・43-5 | `clerk_paid_by_share_and_faster` | サーバー | ✔ | 全部 |
| 43-6 | `staff_market_daily_limit` | サーバー | ✔ | 全部 |
| 43-7・43-8 | `employees_stand_at_home` | サーバー | ✔ | 番頭と、雇った村にいる運び屋が村人として市場の近くに立ち（名前つき）、持ち主が話しかけると交易画面が雇い人タブで開き、ほかの人には開かないこと。運び屋が出かけると消え、解雇すると消えること（村人の見た目は見ていない） |
| 5-1 | `profiles_differ_by_region` | サーバー | ✔ | 同梱の市場プロファイルで、砂漠の村に砂・サボテン、沼地にヒスイランがあり、平原の村には無いこと（実際の村の地形での抽選は見ていない） |
| 5-1b | `raw_meat_and_fish` | サーバー | ✔ | 同梱の市場プロファイルに生の肉（牛・豚・鶏）と生の魚（鱈・鮭）が並び、焼いた肉・魚の商品が無いこと（並んだ画面は見ていない） |
| 5-2 | `emerald_coin_always_sells` | サーバー | ✔ | 村の市場の売却タブにエメラルド貨があり、10枚で 4c のまま70回続けて売れること（ネザー・エンド・前のバージョンの市場は見ていない） |
| 5-3・5-3b・5-4・5-6 | `market_grows_and_shrinks` | サーバー | ✔ | ベッドだけ増やすと村人の数で止まり、村人も増やして1日たつと「成長しました」と出て商品が増え（レベル3以上で銀行が使える。レベル2では使えない）、ベッドを減らすと「縮小しました」と出て減り、戻すと同じ商品が同じ状態で戻ること（銀行タブの表示は見ていない） |
| 5-7 | `specials_rotate_daily` | サーバー | ✔ | レベル1の市場に本日の掘り出し物が1品あり、日が変わると入れ替わること（レベル3以上で2品は market_grows_and_shrinks で確かめる。★と水色の表示は見ていない） |
| 5-8 | `diamond_gear_levels` | サーバー | ✔ | 同梱のプロファイルでダイヤの道具はレベル4以上・防具はレベル5でだけ並び、エンチャント付きのダイヤのツルハシは売れず、無しなら売れること（並んだ画面は見ていない） |
| 5-9 | `plains_logs` | サーバー | ✔ | 同梱の平原の村・開拓地（自分で置いた交易所）のプロファイルにシラカバ・ダークオーク・サクラ・ペールオーク・ポプラの原木があること（並んだ画面は見ていない） |
| 6-4 | `natural_stall_protected` | サーバー | ✔ | 全部 |
| 6-5・6-6・6-7 | `trader_spawns_once_and_stays` | サーバー | ✔ | 開くと正面に商人が1体だけ出て、攻撃・溶岩で死なず、押されず、遠くでも消えない扱いで、交易所を壊すと消えること（時間がたつ様子は見ていない） |
| 6-8・6-11 | `summoned_trader_opens_market` | サーバー | ✔ | 全部 |
| 6-9 | `trader_without_market` | サーバー | ✔ | 全部 |
| 7-3 | `coins_stacked_onto_wallet` | サーバー | ✔ | 全部 |
| 8-1・8-2 | `mobs_drop_coins_to_players` | サーバー | ✔ | プレイヤーが倒したゾンビは銅貨を落とし（ドロップ増加 III で増える）、プレイヤー以外に倒されたゾンビは落とさず、オーバーワールドでは金貨を落とさないこと（鉄貨のまれな確率は見ていない） |
| 8-2c | `raid_captains_drop_gold_coins` | サーバー | ✔ | 全部 |
| 8-8 | `recipe_unlocks` | サーバー | ✔ | 全部 |
| 8-3b | `iron_minting_switch` | サーバー | ✔ | 全部 |
| 8-5 | `sneak_use_breaks_coin` | サーバー | ✔ | 全部 |
| 10-1・10-3・10-4 | `name_tag_names_market` | サーバー | ✔ | 名付け親が名札を使うと名前が変わって名札が1枚減り、画面の題に名前が入り、ほかの人は変えられず（理由が出て名札は減らない）、コマンドで自動の名前に戻ること（掲示板の表示は見ていない） |
| 10-2 | `named_stall_names_new_market` | サーバー | ✔ | 全部 |
| 11-0 | `enough_beds_allow_more_villagers` | サーバー | ✔ | 全部 |
| 11-1 | `where_describes_spot` | サーバー | ✔ | 村の範囲・一番近い市場・ベッドと村人の数・ここに作った場合の規模・置いた時の結果の行が出て、数と結果が正しいこと（チャットの見た目は見ていない） |
| 11-3 | `new_market_requires_modes` | サーバー | ✔ | 全部 |
| 12-2・12-3・12-4・12-5 | `villager_coin_trades` | サーバー | ✔ | 取引を選ぶと支払い欄が空のまま結果欄に品が出て、取ると所持金が減り、Shift でお金が尽きるまで買え、足りないと品が出ず、支払い欄のエメラルドは使われないこと（「代金（所持）」の赤い表示は見ていない） |
| 12-6・12-7 | `villager_other_costs` | サーバー | ✔ | 全部 |
| 12-8 | `villager_bread_above_market` | サーバー | ✔ | パン6個の代金が、市場の売値と基準価格×1.4 より安くないこと（農民の本物の取引表は見ていない） |
| 12-10・12-11 | `coin_trade_switches` | サーバー | ✔ | 全部 |
| 12-12 | `villager_discount_lowers_coins` | サーバー | ✔ | 村の英雄の効果で村人が値引きすると、コインの代金も安くなること（評判を上げる・ゾンビ村人を治すは見ていない） |
| 16-1b | `reputation_decays` | サーバー | ✔ | 全部 |
| 16-2 | `reputation_from_trades` | サーバー | ✔ | 全部 |
| 16-4 | `hard_request_needs_reputation` | サーバー | ✔ | 評判が足りないと★3の依頼が「納品不可」で送られ、納品が断られ、レベル3で納品できること（灰色の★と右の欄の文は見ていない） |
| 16-5 | `accepted_request_more_points` | サーバー | ✔ | 依頼を受けると受付済みとして送られ、受けた依頼の納品で受けていない依頼の倍率分だけ多く評判が増えること（一覧の ✔ は見ていない） |
| 16-6 | `expired_request_costs_points` | サーバー | ✔ | 全部 |
| 16-7 | `reward_grows_with_reputation` | サーバー | ✔ | 交易画面に送る依頼の報酬が、レベル0とレベル3で報酬の倍率どおりに違うこと（画面の表示は見ていない） |
| 16-8 | `villagers_and_reputation` | サーバー | ✔ | 全部 |
| 16-9・16-10 | `reputation_per_player` | サーバー | ✔ | 評判レベル4の人とレベル0の人に、それぞれの評判で交易画面のデータ（追加の掘り出し物・値段・評判）が送られること（本物の2人のクライアントでの表示は見ていない） |
| 16-12 | `change_owner_only` | サーバー | ✔ | 全部 |
| 16-13 | `bank_interest_over_days` | サーバー | ✔ | 10日で 10,000c が約 10,030c になり、market advance では利息が付かないこと（銀行タブの「利息」の表示は見ていない） |
| 23-1 | `rivals_start_command` | サーバー | ✔ | rivals start で中心の市場に動きが1件始まり、始まった知らせと rivals の一覧の行がチャットに出ること（文の中身は見ていない） |
| 23-2 | `rivals_move_prices` | サーバー | ✔ | 買い集めで値段が上がり、売りさばきで下がり、交易画面に送る商品に商会の動き（向き・あと何日）が付くこと（ツールチップとグラフは見ていない） |
| 23-5 | `rivals_reach` | サーバー | ✔ | 全部 |
| 23-6 | `rivals_grow_then_fade` | サーバー | ✔ | 全部 |
| 23-7 | `rivals_start_by_themselves` | サーバー | ✔ | 全部 |
| 23-8・24-8 | `rivals_and_trends_saved` | サーバー | ✔ | 保存データ（markets）を書き出して読み直すと、商会の動き・値段のずれ・流行が同じであること（実際にワールドを開き直してはいない） |
| 23-9 | `rivals_off` | サーバー | ✔ | 全部 |
| 23-10 | `price_changed_across_day` | サーバー | ✔ | 開いた時の合計額で日をまたいでから買うと PRICE_CHANGED が返り、品もお金も動かないこと（メッセージの文は見ていない） |
| 23-11 | `shortage_multiplier_sent` | サーバー | ✔ | 品不足の商品に、市場の品不足の倍率と、その倍率を掛けた基準価格が送られること（ツールチップの文は見ていない） |
| 24-2 | `trend_raises_base_price` | サーバー | ✔ | 人気の分野の商品に流行と倍率が送られ、基準価格がその倍率だけ上がっていること（ツールチップと market info の表示は見ていない） |
| 24-3 | `no_trend_on_specials` | サーバー | ✔ | 全部 |
| 24-5 | `trends_change_with_period` | サーバー | ✔ | 全部 |
| 24-6 | `reroll_rerolls_trends` | サーバー | ✔ | 全部 |
| 24-7 | `trends_off` | サーバー | ✔ | 流行の数を両方 0 にすると次の期間から流行が無くなり、交易画面に送る流行も空になること（設定はファイルの再読み込みでなくその場で変えた。画面の表示は見ていない） |
| 27-2 | `advancements_first_trades` | サーバー | ✔ | 全部 |
| 27-3 | `advancements_selling` | サーバー | ✔ | 全部 |
| 27-4 | `advancements_three_markets` | サーバー | ✔ | 3つの市場で取引すると「行商」が付くこと（ネザー・エンドの市場は見ていない） |
| 27-5 | `advancements_requests` | サーバー | ✔ | 全部 |
| 27-6 | `advancements_reputation_and_hiring` | サーバー | ✔ | 全部 |
| 27-7 | `advancements_donation` | サーバー | ✔ | 「発展」タブでコインを寄付すると「村への投資」が付くこと（建物の完成の「槌音」「村おこし」は見ていない） |
| 27-8 | `advancements_money` | サーバー | ✔ | 全部 |
| 27-9 | `advancements_after_joining_again` | サーバー | ✔ | 全部 |
| 27-10 | `advancements_survive_death` | サーバー | ✔ | 全部 |
| 22-2 | `development_tab_view` | サーバー | ✔ | 交易画面を開くと、発展度 0・寄付した人なし・自分の値 0 と建物の一覧が送られること（画面の表示は見ていない） |
| 22-3 | `donate_coins` | サーバー | ✔ | 100c を寄付すると所持金が 100c 減り、発展度が 100 増え、寄付した人に自分の名前が出て、評判のポイントが 3 増えること（画面の表示は見ていない） |
| 22-4 | `donate_without_money` | サーバー | ✔ | 所持金より多い額の寄付は「所持金が足りない」で断られ、何も変わらないこと（画面の文は見ていない） |
| 22-5 | `donate_by_card` | サーバー | ✔ | 全部 |
| 22-6 | `development_from_requests` | サーバー | ✔ | 全部 |
| 22-7 | `development_from_trades` | サーバー | ✔ | 全部 |
| 22-8 | `development_command` | サーバー | ✔ | 全部 |
| 22-9 | `development_off` | サーバー | ✔ | 設定 development.enabled を OFF にすると、発展のタブが送られず、取引しても発展度が増えず、寄付も断られること（/aktradeex reload での読み直しは見ていない） |
| 22-10 | `development_two_players` | サーバー | ✔ | 仮のプレイヤー2人で寄付すると、多い順に2人の名前が並び、画面を開いているもう1人にも新しい発展度が送られること（画面の表示は見ていない） |
| 22-11・22-40 | `development_saved` | サーバー | ✔ | 保存データ（markets）を書き出して読み直すと、発展度・寄付した人・建設中／完成／壊れた建物と寄付した資材が同じで、読み直した後も建設中の建物は期日が来ると完成すること（実際にワールドを開き直してはいない） |
| 22-22 | `build_needs_reputation` | サーバー | ✔ | 評判が足りないと「選べない」として送られ、建てる要求が「評判が足りない」で断られること（ボタンとツールチップは見ていない） |
| 22-23 | `donate_materials` | サーバー | ✔ | 丸石を寄付すると丸石が減り（512個まで）、発展度と評判が増え、寄付した数が送られ、512個の後や資材を持っていない時は「寄付できる物がない」で断られること（ボタンの状態は見ていない） |
| 22-23b | `materials_required` | サーバー | ✔ | 資材が足りないと「資材が足りない」で建てられず、資材の数は4倍で、全部寄付すると建てられること。requireMaterials を OFF にすると資材なしで建てられ、materialCountMultiplier を 2 にすると必要数が半分になること（ボタンとツールチップは見ていない） |
| 22-24・22-25・22-26・22-27 | `build_warehouse` | サーバー | ✔ | 建てると発展度が減り、四隅に足場・正面に看板が立ち、看板で「建設中」が出る。建設中はほかの建物を建てられない。development complete で足場が消えて建物が建ち、完成の知らせが届き、在庫の上限と回復の速さが上がること（画面の一覧と土台は見ていない） |
| 22-28 | `quest_hall_more_requests` | サーバー | ✔ | 依頼所が完成すると依頼が5件まで出ること（輸送依頼の2件は見ていない） |
| 22-29 | `inn_brings_villagers` | サーバー | ✔ | 宿屋が完成すると村人が2人来て、市場の周りのベッドが4つ増えること（market info の表示は見ていない） |
| 22-30 | `bank_building` | サーバー | ✔ | 銀行が完成すると、レベル1の市場でも銀行が使え、カード払いの手数料がなく、預け入れでその銀行に登録されて利息の上限が2倍になること（銀行タブの表示は見ていない） |
| 22-31・22-32 | `facilities_raise_level` | サーバー | ✔ | 建物2つで市場の規模が1つ上がって「市場が成長しました」が届き、4つで2つ上がること。完成した建物の看板を右クリックすると、その建物のタブで交易画面が開くこと（画面の表示は見ていない） |
| 22-33・22-34 | `facility_destroyed_and_rebuilt` | サーバー | ✔ | 看板以外を壊しても効果は消えず、看板を壊すと「壊れました」が届いて効果が消え、半分の発展度で別の場所に建て直せて、宿屋は建て直しても村人が来ないこと（一覧の表示は見ていない） |
| 22-37 | `no_site` | サーバー | ✔ | 全部 |
| 22-37b | `site_radius_by_level` | サーバー | ✔ | 全部 |
| 22-37c | `site_search_time` | サーバー | ✔ | 既定の設定（半径32＋レベルごとに8）の市場レベル5で、半径64の中が杭で全部埋まっている時に「建てる場所がありません」になり、その場所探しにかかった時間をログに出すこと（重さの判定はしない。混んだ本物の村では測っていない） |
| 22-57 | `tall_buildings_among_trees` | サーバー | ✔ | 屋台から7ブロックの所から14ブロックおきに木（幹5段・葉の幅5・高さ7。葉と葉の間は9ブロック）が生えた村（既定の設定、市場レベル1）でも、9×9の倉庫と宿屋、背の高い見張り塔（高さ21）と時計塔（高さ22）が「建てる場所がありません」にならずに建ち、木の幹と葉を1つも壊さないこと（本物の村の木や家の近くでは見ていない） |
| 22-39 | `protect_facilities` | サーバー | ✔ | 全部 |
| 22-35 | `site_stakes` | サーバー | ✔ | 「杭をもらう」で杭が1本手に入り、持っている時はもらえない。市場の近くに置くと建設予定地になり、遠くに置くと建設予定地にならないこと。置いた時はチャットに何も出ず、杭を右クリックすると建物の一覧（遠い杭は「市場がありません」）が届くこと（パーティクルの枠は見ていない） |
| 22-36 | `build_at_stake` | サーバー | ✔ | 全部 |
| 22-38 | `site_ground_kinds` | サーバー | ✔ | 全部 |
| 28-7 | `fountain_reputation` | サーバー | ✔ | 全部 |
| 28-8 | `park_points` | サーバー | ✔ | 公園がある村で 1,000c 寄付すると発展度が 1,250 増え（結果のパケットの値。チャットの文は見ていない）、評判の増え方は公園が無い時と同じで、噴水広場もあればその分だけ増えること |
| 28-9・27-7 | `eight_kinds` | サーバー | ✔ | 全部 |
| 29-3 | `watchtower_ladder_and_height` | サーバー | ✔ | 見張り塔（高さ21）と時計塔（高さ22）が建ち、見張り塔には床から見張り台までつながったはしごがあること。杭の上の高い所（20ブロック上）にブロックがあると「空間がありません」で断られること（本物のプレイヤーが上れるかは見ていない） |
| 29-4 | `harbor_at_the_shore` | サーバー | ✔ | 陸だけの所の杭では「奥側が水の上にありません」で断られ、岸の杭では手前（6列）が陸・奥が水の上に建ち、桟橋の下が水底まで埋まること（自動の場所探しは harbor_effects で見る。形は見ていない） |
| 29-6 | `clock_tower_recovery` | サーバー | ✔ | 全部 |
| 29-7 | `watchtower_effects` | サーバー | ✔ | 見張り塔の村では、商会の動きの割合（重み）が半分になり、そこを行き来する運び屋の事故の倍率が 0.5 になること（事故の回数・値動きの大きさは数えていない。倍率で確かめる） |
| 29-7 | `watchtower_accident_count` | サーバー | ✔ | staff.accidentBase を 0.5 にして、運び屋の往復の終わりの事故の判定を見張り塔の無い時とある時に 400 回ずつ行うと（運び屋の事故の処理そのものを呼ぶ）、ある時の回数がおよそ半分（確率どおり）になること。商会の動きを同じ品・同じ強さ・同じ時刻で1日分押すと、見張り塔のある市場の相場の押しが、見張り塔の効き目を設定で 1 にした時の半分になること（交易画面の値動きは見ていない） |
| 29-8 | `tavern_board` | サーバー | ✔ | 全部 |
| 29-9 | `market_hall_goods` | サーバー | ✔ | 全部 |
| 29-11 | `theater_trends` | サーバー | ✔ | 野外劇場の村では、人気の分野の倍率が 1+(m−1)×1.5、余り気味の分野が 1−(1−m)÷1.5 になって商品の値段に効き、交易画面にもその倍率が送られること（掲示板の流行の表示は見ていない） |
| 29-13 | `festival_days` | サーバー | ✔ | 祭りの間隔 2日で、祭りの日に交易画面を開くと「今日は〇〇の祭りの日です」が届き、寄付の発展度と評判が2倍（公園があればさらに1.25倍）、発展のタブに「今日は祭り」（0日）、次の日は「祭りまで1日」で普通に戻ること（タブの文は見ていない） |
| 29-4・29-10 | `harbor_effects` | サーバー | ✔ | 自動の場所探しで岸が見つかって港が建つこと。港のある村の新しい輸送依頼の報酬が 1.25 倍になり、そこを行き来する運び屋の移動時間の倍率が 0.75 になり、実際に出かけた運び屋が、距離の時間の 0.75 倍で着くこと（その200ティック前はまだ運送中、200ティック後には着いている） |
| 29-12 | `hot_spring_rest` | サーバー | ✔ | 温泉のある村で雇った運び屋が事故に遭うと、療養の時間が半分（0.25日）になること（辞める確率は見ていない。既定では辞めない） |
| 39-2 | `station_routes` | サーバー | ✔ | 2つの市場（600ブロック、遠い方の端を 400 にした設定）の間に道標を並べた交易路で、Aで売った相場の変化がBに 50% 伝わり、Aに駅舎が建つと 75% 伝わり、Aの交易路の上限が 4 + 2 = 6 本になること（道標は保存データに登録した。5本目より多い交易路を実際につないではいない） |
| 39-3 | `appraiser_specials` | サーバー | ✔ | 目利きの店が建つと、日の入れ替えで本日の掘り出し物が1つ増え、掘り出し物の基準価格の倍率が「掘り出し物の価格倍率」（1.2）ではなく目利きの店の倍率（1.0）になり、その倍率を 2 にすると掘り出し物の基準価格が2倍になること（画面の★の表示は見ていない） |
| 39-4 | `wholesaler_shortages` | サーバー | ✔ | 問屋が建つと、品不足の入れ替えで品不足になる品が1つ増えること（品不足を満たした時の発展度の倍率は見ていない） |
| 39-5 | `guild_hall_clerks` | サーバー | ✔ | 商人組合の会館が建つと、その市場の番頭の給金（売上の歩合、v0.83）が 0.75 倍（雇い人タブの説明にも同じ割合）になり、番頭の売り1個が相場を動かす量が 1 ÷ 1.5 になること（番頭を雇って実際に売れた数は見ていない） |
| 39-6 | `chapel_reputation` | サーバー | ✔ | 全部 |
| 39-7 | `town_hall_materials` | サーバー | ✔ | 全部 |
| 39-8 | `workshop_villagers` | サーバー | ✔ | 全部 |
| 39-9 | `school_outlook` | サーバー | ✔ | 学舎が建つと、交易画面のスナップショットに品不足・流行の残り日数（1日以上、それぞれの入れ替えの日数以下）が入り、雇い人タブの行き先（品を決めた運び屋）に、行き先の品不足の倍率と残り日数が入ること。学舎が無い時はどちらも入らない（画面の文の表示は見ていない） |
| 44-2・44-3・44-5 | `facility_upgrade_level2` | サーバー | ✔ | 完成した倉庫を「大きな蔵」で Lv2 に上げると、建てる時と同じ発展度が減って工事中になり、工事中も効果が続き、終わると「Lv2 になりました」が届いて Lv2 になること。建物の飾りが増え、チェストに入れた物は残り、在庫の上限の倍率が 1.5 → 1.875、補充の速さが 1.5 → 1.625 になること（画面の表示と見た目そのものは見ていない） |
| 44-4・44-5・45-8 | `facility_upgrade_level3_tall` | サーバー | ✔ | 宿屋を「大部屋」で Lv2・Lv3 に上げると、そのたびに村人が増え（2人 → 4人 → 5人の分）、上が空いている Lv3 は2階建てになって建物の高さが 4 増えること。Lv2 で進捗「普請」、2階建てで進捗「二階建て」が取れること（「立派な村」は見ていない）。上をふさいだ倉庫は2階なしで Lv3 になり、そのことがチャットに出ること。Lv3 はそれ以上上げられないこと（2階の見た目そのものは見ていない） |
| 44-2・44-7 | `facility_upgrade_checks` | サーバー | ✔ | 建っていない建物は「完成した建物だけ」で上げられず、評判・同時の工事の数・発展度が足りないと建てる時と同じ理由で上げられず、Lv1 の方向は 0 か 1 だけなこと。噴水を「にぎわう広場」にすると、噴水の評判の倍率は少し、発展度は +15% になること。upgradeEnabled を OFF にすると上げられず、効果は Lv1 と同じになること（ボタンの表示は見ていない） |
| 44-6 | `facility_rebuilt_at_level` | サーバー | ✔ | Lv2 の倉庫の看板を壊すと壊れ、建て直す費用は建てた分と Lv2 に上げた分の合計の半分で、建て直すと Lv2 のまま、Lv2 の見た目で建つこと（見た目そのものは見ていない） |
| 45-8 | `facility_grand_village` | サーバー | ✔ | 村の5つの建物（依頼所・倉庫・宿屋・酒場・噴水広場）を4つまで Lv3 にしても進捗「立派な村」は取れず、5つ目を Lv3 にすると取れること（進捗の画面での並びは見ていない） |
| 28-2 | `fountain_water_stays` | サーバー | ✔ | 平原の村で噴水広場を建てると、水盤と柱の上に水（水源と流れ）が張り、水盤の底に明るさ10以上の光るブロックがあり、ランダムティックを速めて600ティック進めても、水が建物の外に出ず、建物のブロックが変わらないこと（ブロックの下の草が土になるのは除く。左右2本の流れの形・夜の見え方は画像で見る） |
| 28-4 | `park_stays` | サーバー | ✔ | 公園を建てると、生け垣と木の葉・池・サトウキビ・スイレンの葉・柵・ベンチ（階段）があり、ランダムティックを速めて600ティック進めても、葉が消えず、池の水が外に流れ出ず、サトウキビ・スイレンの葉も含めて建物のブロックが変わらないこと（ブロックの下の草が土になる・サトウキビが伸びるのは除く。池の下が低い地面の時は見ていない。見た目は画像で見る） |
| 29-5 | `hot_spring_and_festival_water_stay` | サーバー | ✔ | 温泉の湯船の底にソウルサンドがあって泡（泡の柱）が上がり、温泉と祭りの広場をランダムティックを速めて600ティック進めても、水が建物の外に出ず、建物のブロックが変わらないこと（ブロックの下の草が土になるのは除く。見た目は画像で見る） |
| 28-3 | `snow_does_not_freeze` | サーバー | ✔ | 全部 |
| 29-5 | `snow_hot_spring_does_not_freeze` | サーバー | ✔ | 雪原の村の温泉（雪原の見た目）の水が、ゲームの凍らせる処理（雪の降る時と同じく、どの列にも降水の処理を何度も呼ぶ）でも凍らず、同じ場所の村の外の水は凍ること |
| 28-5 | `snow_park_pond_may_freeze` | サーバー | ✔ | 雪原の村の公園は雪原の見た目（トウヒ）で建ち、池が凍ってもスイレンの葉が残ること（ほかの見た目と材料は画像で見る） |
| 29-2・22-50 | `buildings_stand_every_way` | サーバー | ✔ | 23種類の建物を7種類の見た目（平原・砂漠・サバンナ・雪原・タイガ・ネザー・エンド）と4つの向きで、完成の時と同じく構造物をブロックの更新つきで石の床に置くと、落ちて物になる部品（ボタン・旗・松明・はしご・吊り看板・ろうそく・ケーキなど）が無く、ランダムティックを速めて30ティック進めてもブロックが変わらず（火が付かない。時計塔の避雷針は蝋引きで錆びない。ブロックの下の草と菌糸が土とネザーラックになる・つる・サトウキビ・竹が伸びるのは除く）、水と溶岩が建物の外に流れ出ないこと（材料と形の見た目は画像で見る。村の家や木の近くでは見ていない） |
| 45-1 | `raised_buildings_stand` | サーバー | ✔ | Lv3 の見た目（23種類の建物の2階建て・高い形（礼拝堂・駅舎・噴水・時計塔・見張り塔・公園・市場・港・劇場・温泉・祭りの広場）を4つの向きで、2階なしの Lv3 を北向きで、7種類の見た目それぞれ）を、Lv1 と同じく構造物をブロックの更新つきで石の床に置くと、落ちて物になる部品が無く、30ティック進めてもブロックが変わらず、水と溶岩が建物の外に流れ出ないこと（Lv2 の飾りと方向 b の旗は Lv3 に含まれるので置いていない。見た目そのものは画像で見る） |
| 45-3 | `upstairs_reachable` | サーバー | ✔ | 2階建ての Lv3（木組みの家8種・銀行・鋳造所・商人組合の会館・村役場・依頼所）を7種類の見た目と4つの向きで置き、プレイヤーと同じ大きさの箱（幅 0.6・高さ 1.8）を、段差は 0.6 まで歩いて・1.25 まで跳んで動かすと、入口から2階の床まで行けること（階段の途中で頭がつかえない。依頼所ははしご）。宿屋の2階にもベッドがあること（村の見た目。寝られるか・本当に歩いて上がれるかはゲームの中で見る） |
| 29-14・22-52・22-53・22-55・22-56・28-6 | `building_parts_by_style` | サーバー | ✔ | 7種類の見た目それぞれに23種類の建物の構造物があり（平原に代わらない）、看板（建物の目印）が1つずつあること。宿屋は村の見た目でベッド4つ・ネザーとエンドはベッドなしでカーペット、煙突に火の付いた焚き火（エンドはエンドロッド）。依頼所と時計塔に鐘、時計塔にボタンと避雷針、見張り塔にはしご・旗・松明、酒場に吊り看板とろうそく、市場にハチの巣（bee_nest）と飾り壺、劇場と祭りの広場に旗、祭りの広場にろうそくのケーキ、銀行に鉄格子、温泉にソウルサンド、鋳造所に溶鉱炉・金床・鍛冶台と煙突の火（エンドはエンドロッド）、駅舎にレールと鐘、目利きの店にアメジストの塊・模様入りの本棚・書見台、問屋に樽・チェスト・干し草、商人組合の会館にエメラルドブロック・旗・ろうそく、礼拝堂に鐘・ろうそく・色付きガラス、村役場に旗・書見台・本棚、職人の工房に金床・作業台・石切台と煙突の火、学舎に本棚・書見台・ろうそく。噴水広場はネザーで溶岩・ほかは水、公園はネザーで真紅のキノコと溶岩・エンドでコーラスとエンドロッド・村で葉（材料の見た目、鐘を鳴らせる・寝られる・村人が来るは見ていない） |
| 22-51 | `look_by_biome` | サーバー | ✔ | 全部 |
| — | `goods_with_components` | サーバー | ✔ | 全部 |
| 30-7・32-2 | `consumable_goods` | サーバー | ✔ | 真紅の幹・歪んだ幹・ハチミツ入りの瓶・サトウキビ・矢・茶色の卵・青い卵が消耗品で、相場の戻り（半減期）と在庫の減りが消耗品の速さになること（画面の表示は見ていない） |
| 36-1 | `consumables_review` | サーバー | ✔ | 砂利・粘土玉・砂岩・氷・サボテン・スイレンの葉・ネザーウォート・ソウルサンド・ブラックストーン・玄武岩・エンドストーンが消耗品で、トーチフラワー・ウツボカズラ・ウィザーローズ・金のニンジン・腐った肉は消耗品でないこと（コマンドの表示は見ていない） |
| 32-1 | `brown_and_blue_eggs` | サーバー | ✔ | 茶色の卵・青い卵の値段が卵と同じ 6c／4c で、茶色の卵は砂漠・サバンナの村とジャングル、青い卵は雪原・タイガの村の品揃えの候補にあること（実際の村での並び方とアイコンは見ていない） |
| 30-5 | `snowy_ice_prices` | サーバー | ✔ | 雪原の村で氷と氷塊の両方に ×0.7 が掛かり、氷塊1個の買値が氷9個の買値より安いこと（市場ごとのばらつき ±15% の両端でも）（実際の村では見ていない） |
| 30-6 | `savanna_saddle_price` | サーバー | ✔ | サバンナの村の鞍の基準価格が 135c（150c × 0.9、goods-design v0.12）で、革3つと鉄インゴットを買って作って売っても儲からないこと（実際の村では見ていない） |
| 33-1 | `specials_of_a_small_market` | サーバー | ✔ | 全部 |
| 12-9 | `audit_villagers` | サーバー | ✔ | 全部 |
| 13-3 | `config_file_reload` | サーバー | ✔ | 全部 |
| 13-4 | `consumable_and_goods_commands` | サーバー | ✔ | 全部 |
| 13-5 | `audit_simulate_market_info` | サーバー | ✔ | 全部 |
| 13-7 | `added_goods_as_special` | サーバー | ✔ | 全部 |
| 30-2 | `damaged_goods_price` | サーバー | ✔ | 全部 |
| 30-3 | `coast_market` | サーバー | ✔ | 浜辺のバイオーム（/fillbiome で変えた）に交易所を置くと、市場の種類が「海辺の市場」になって生鱈が並ぶこと。村の品揃えの優先度が海辺の市場より高いこと（データ。テストの世界に村の構造物が無いので、浜辺の村そのものは見ていない） |
| 33-2 | `specials_of_a_large_market` | サーバー | ✔ | 全部 |
| 33-3 | `special_settings_next_day` | サーバー | ✔ | 「掘り出し物を市場の規模に合わせる」を OFF にすると、その日の掘り出し物は変わらず、次の日から市場のレベルより高い品も出ること。「高い掘り出し物の出にくさ」を上げると高い品が出にくくなること（設定画面はクライアントのテストで見ている） |
| 5-5・17-4 | `nether_market_goods` | サーバー | ✔ | 全部 |
| 17-2・17-3 | `nether_prices_follow_overworld` | サーバー | ✔ | 全部 |
| 27-4 | `advancements_nether_and_end` | サーバー | ✔ | 全部 |
| 30-4 | `level5_nether_and_end_goods` | サーバー | ✔ | 村人24人（レベル5）のネザー・エンドの市場で、並ぶ商品が候補の一部だけで（すべての候補が並ぶことはない）、market reroll の後も同じ数の候補の一部であること。同じ市場で reroll を繰り返すと品揃えが変わり（reroll の回数を乱数に混ぜる）、ネザーの別の場所（400 ブロック離れた所）の村人24人の市場とも品揃えが違うこと |
| 8-2b | `nether_mobs_drop_gold_coins` | サーバー | ✔ | 全部 |
| — | `request_trade` | サーバー | ✔ | 全部 |
| — | `request_sell_all` | サーバー | ✔ | 全部 |
| — | `request_bank` | サーバー | ✔ | 全部 |
| — | `request_exchange` | サーバー | ✔ | 全部 |
| — | `request_quest_accept` | サーバー | ✔ | 全部 |
| — | `request_quest_deliver` | サーバー | ✔ | 全部 |
| — | `request_cargo_deliver` | サーバー | ✔ | 全部 |
| — | `request_development` | サーバー | ✔ | 全部 |
| — | `request_staff` | サーバー | ✔ | 全部 |
| — | `request_board` | サーバー | ✔ | 全部 |
| — | `request_wallet_withdraw` | サーバー | ✔ | 全部 |
| — | `request_market_gone` | サーバー | ✔ | 全部 |
| 37-2・37-3・37-4・37-5 | `mint_coins` | サーバー | ✔ | 鋳造所の無い村では鋳造できず（NO_MINT）、鋳造所が建つと銅ブロック9個ずつが 96c 分のコインになり（2回で 192c、ブロックが18個減る）、持っている数より多い・65回以上の鋳造は断られて何も減らず、鉄ブロックは既定では「設定で無効」・鉄の鋳造を ON にすると9個で 960c、倍率を 2 にすると銅ブロック9個で 128c になること。看板が両替タブを開く種類であること（画面のボタンと表示は見ていない） |
| 38-2・38-3・38-4・38-5・38-6・38-7 | `signpost_route` | サーバー | ✔ | 2つの市場（600ブロック、遠い方の端を 400 にした設定で連動 0%）の間に60ブロックおきに道標を並べると、最後の1本で「交易路ができました」と出て、Aで売った相場の変化の 50% がBに伝わり、道標の右クリックで道標の数・市場・交易路が出て、market info に相手が出て、保存データを書き出して読み直しても道標が残り、上限を 0 にすると「上限を超える」と出てつながらず、途中の道標を壊すとBに伝わらなくなること（道標は1本だけ実際に置き、ほかは保存データに登録した。道の見た目・音は見ていない） |
| 40-1 | `notebook_recipe` | サーバー | ✔ | 全部 |
| 40-2 | `notebook_opens` | サーバー | ✔ | 手帳を使うと、サーバーから「画面を開く」の印のついた手帳の中身が届くこと（画面とタブの表示は見ていない） |
| 40-3 | `notebook_profit` | サーバー | ✔ | 市場で4個買って、自分で集めた2個と合わせて6個売ると、手帳の「今日」の売上・仕入れが取引の額になり、利益が「売った額 − 買った4個の値段」（集めた2個は仕入れ0）になり、よく儲かった品にその品が6個で出ること（画面の表示は見ていない） |
| 40-6・40-7・40-8 | `morning_report` | サーバー | ✔ | 売り買いした次の朝（/time add で1日進めた）にチャットに日報（見出し・売上と利益・手帳の作り方の案内）が出て、何もしなかった日の次の朝は出ないこと。手帳の「受け取らない」の要求の後は売っても次の朝に出ず、「受け取る」に戻して3日進めると「この3日間の商い」でまとめて出ること（日が昇った時・寝て起きた時の見え方と、設定 OFF の時のボタンは見ていない） |
| 40-9・40-10 | `price_notes` | サーバー | ✔ | 交易画面を開くと、その市場の買値・売値（評判の効果込み、取引画面と同じ値）が今日の日付で手帳の価格メモの先頭に入り、同じ市場をもう一度開いても1件のままで、notebook.priceNotes を 0 にすると書き留めないこと（画面の表示・色・方角は見ていない） |
| 40-14 | `notebook_lectern` | サーバー | ✔ | 手帳を持って書見台を使うと置かれ、手ぶらで使うと（置いた人でも別の人でも）「書見台から」の印のついた、使った人の手帳の中身が届き、手帳を持っていなくても日報の切り替えができること。「書見台から取る」で手帳がインベントリに戻り書見台が空になり、離れていると取れないこと（書見台の本の見た目と画面のボタンは見ていない） |
| 23-12 | `rival_center_near_visits` | サーバー | ✔ | 商会の動きの中心が、最近プレイヤーが交易画面を開いた市場の近く（board.radius 以内）から選ばれ、最近開かれた市場が無い時は全部の市場から選ばれること（rivals start と同じ選び方を5回ずつ。日ごとの抽選そのものは見ていない） |
| 41-1・41-2・41-4 | `weather_rain_crops` | サーバー | ✔ | 今日と前の2日の雨が合わせて1日分になると、オーバーワールドの市場の作物の基準価格が ×0.85 になり（交易画面のスナップショットの倍率と B）、作物でない品は変わらず、雨続きが始まった・終わった時にチャットで知らせ、雨が足りない時・weather.enabled が OFF の時は元の値段のままなこと（ツールチップの表示は見ていない） |
| 41-3・41-5 | `weather_storm_cargo` | サーバー | ✔ | 雷雨の間に荷箱を届けると、輸送の報酬が ×1.5（切り上げ）になり、保証金はそのまま戻り、チャットに雷雨の配達の行が出ること。雷雨が始まった時に荷箱を持っていると知らせが出ること（雷雨の見え方は見ていない。雷雨は天気の値を直接変えて作った） |
| 47-1・47-2・47-3・47-4・47-5 | `market_event` | サーバー | ✔ | 豊作のイベントを中心の市場で始めると、その品の基準価格が1日目は倍率のずれの 1/3（3日目から全部）だけ下がり（スナップショットの倍率と B）、300 ブロック先の市場には距離で弱めた分だけ効き、終わった日・events.enabled が OFF の時は元に戻ること。日が変わると次の日のイベントが予報として選ばれ、中心の近くのプレイヤーに予報と始まりがチャットで届き、掲示板のニュースの一覧に入ること。イベントの品は品不足と商会の動きに選ばれないこと（掲示板の画面の表示・ツールチップは見ていない） |
| 46-1 | `api_staff_and_request_events` | サーバー | ✔ | 番頭が品を売ると STAFF_TRADE が来て（持ち主・番頭・売り・市場・品、合計が番頭の売上と同じ）、依頼を納品すると REQUEST_COMPLETED（GOODS・市場・品・数・報酬・現金）が来ること（運び屋と荷箱の配達は見ていない） |
| 46-2 | `api_external_trade` | サーバー | ✔ | recordExternalTrade で買ったことにすると値段が上がって在庫が減り、売ったことにすると値段が下がって在庫が増え、MARKETS_CHANGED にその市場が入ること。在庫より多くは買えず（在庫の数だけ）、扱っていない品・無い市場は 0、数が範囲の外なら例外になること（周りの市場への波及は見ていない） |
| 46-6 | `api_request_provider` | サーバー | ✔ | 依頼の種類（RequestProvider）を登録すると、市場の依頼にその種類の依頼（題・絵のアイテム・数）が出て、受け付ける品だけで納品でき、報酬が払われて REQUEST_COMPLETED が来ること。登録を外すと、次に依頼を見直した時に消えること（交易画面の表示は見ていない） |
| 46-7 | `api_external_facility` | サーバー | ✔ | ほかの Mod の建物の種類（データの kind が名前空間つきの ID、設計書 N-12）が完成すると、bonus の価格倍率が B に掛かり、依頼の枠が増え、看板の見た目は other、開くタブは定義の tab、保存の名前は ID のままで、API の facilityLevel が段階を返すこと。取り壊すと元に戻ること（建てる・資材・見た目の構造物・Lv2 以上は見ていない） |
| 46-5 | `api_item_valuation` | サーバー | ✔ | 値付け（ItemValuation）を登録した商品で、ぴったりの品は1倍、値付けの品は倍率どおりの値段で、倍率の高い品から売れること。市場のほかの商品にぴったりの品は値付けの商品で数えないこと（まとめて売る・売却スロット・クライアントのプレビューは見ていない） |
| 46-3 | `api_money` | サーバー | ✔ | deposit で口座が増え、withdraw は残高まで引けて、足りなければ false で変わらず、giveCash・takeCash で財布と硬貨が増減し、足りなければ false で変わらないこと。オフラインのプレイヤーの口座にも入れられること（利息の扱いは見ていない） |
| 14-4 | `log_has_no_mod_errors` | サーバー | ✔ | テスト用サーバー（専用サーバーではない）のログに本 Mod のエラーが出ないことのみ |
| 44-1・44-8 | `town_levels` | クライアント | ✔ | 全部 |
| 44-4 | `town_levels` | クライアント | ✔ | Lv2 の宿屋で「Lv3 に上げる」を押すと段階上げの工事が始まること（以前は「その建物はもうあります」で断られていた） |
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
| 25-7 | `viewer_keys` | クライアント（REI） | ✔ | REI で、R と U のどちらでも「市場の相場」のページが出て、岩盤には出ないこと（25-2 の分） |
| 25-7 | `viewer_page` | クライアント（REI） | ✔ | REI で、25-3 のページの中身（近い順に5つ、屋台と同じ値段、品不足のオレンジとツールチップ）が出ること |
| 25-7 | `viewer_page` | クライアント（REI） | ✔ | REI で、ページを開いたまま値段が変わると数秒で新しくなること（25-4 の分。サーバーで相場の押しを変える） |
| 25-7 | `viewer_page_none` | クライアント（REI） | ✔ | REI で、近くに市場が無い時に「近くにこの品を扱う市場はありません…」が出ること（25-5 の分。board.radius を 16 にした） |
| 25-7 | `viewer_reload` | クライアント（REI） | ✔ | REI で、/aktradeex goods で品を外す・戻す、設定ファイルで品を足して /aktradeex reload すると、ページが消える・出ること（25-8 の分） |
| 30-1 | `viewer_new_goods` | クライアント（REI） | ✔ | REI で、新しい商品（エリトラ・トライデント・ダイヤのツルハシとチェストプレート）に「市場の相場」のページがあり、ページの品が耐久値の減っていない新品であること（アイコンの見た目は画像で見る） |
| 25-7 | `log_has_no_mod_errors` | クライアント（REI） | ✔ | REI を入れたクライアントのログに本 Mod のエラー・警告が出ないことのみ |
| 20-3 | `journeymap_waypoints` | クライアント（JourneyMap） | ✔ | 全部 |
| 20-5 | `journeymap_waypoints` | クライアント（JourneyMap） | ✔ | JourneyMap がある時、掲示板の市場の一覧の「この市場を登録」で今いる市場の金色の家の形の地点が JourneyMap に追加され（チャットには出ない）、もう一度押しても増えないこと（近くに市場が無い時は JourneyMap なしでだけ見た） |
| 20-3 | `log_has_no_mod_errors` | クライアント（JourneyMap） | ✔ | JourneyMap を入れたクライアントのログに本 Mod のエラー・警告が出ないことのみ |
| 20-2 | `xaero_share_line` | クライアント（Xaero's Minimap） | ✔ | Xaero's Minimap と World Map を入れて、掲示板の「この市場の座標」を押すと、Xaero's が共有の行を自分のメッセージに変え、その「追加」で Xaero's の地点の追加画面が今いる市場の名前・中心の座標・金色・地上で開き、確定すると地点が1つ増えること。ネザーの市場の共有の行（名前に「-」「_」「:」を含む）ではネザーの地点として名前が変わらずに開くこと（ネザーの行はチャットに直接出した。World Map の地図の上の表示は見ていない） |
| 20-2 | `log_has_no_mod_errors` | クライアント（Xaero's Minimap） | ✔ | Xaero's Minimap と World Map を入れたクライアントのログに本 Mod のエラー・警告が出ないことのみ |
| 22-50・22-52・22-53・22-54・22-55・22-56・28-2・28-3・28-4・28-5・28-6・29-2・29-14 | `building_looks` | クライアント（建物の画像） | ✔ | 23種類の建物を7種類の見た目で、完成の時と同じく構造物を置いて、正面の斜め上から撮った画像（161枚、look_<見た目>_<建物>.png）があり、どの建物にも看板があること（材料と形の見た目・扉や窓や屋根の向き・水の張り方は画像で見る。向きは1つ。鐘を鳴らせる・寝られる・村人が来るは見ていない） |
| 29-2 | `log_has_no_mod_errors` | クライアント（建物の画像） | ✔ | 建物の画像を撮ったクライアントのログに本 Mod のエラー・警告が出ないことのみ |

## 見て確かめる画像

見た目（文字の重なり・はみ出し・色）は人が判断します。画像は `Source/TradeExpansion/build/autotest/screenshots/` にあります（リポジトリには入れない）。

- 44-1・44-8 `town_levels`：[layout_ja_jp_854x480_GUI_auto_level1.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_level1.png)
- 44-1・44-8 `town_levels`：[44-1_directions.png](../../Source/TradeExpansion/build/autotest/screenshots/44-1_directions.png)
- 44-1・44-8 `town_levels`：[layout_ja_jp_854x480_GUI_auto_level2.png](../../Source/TradeExpansion/build/autotest/screenshots/layout_ja_jp_854x480_GUI_auto_level2.png)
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
- 25-7 `viewer_keys`：[25-2_REI_R.png](../../Source/TradeExpansion/build/autotest/screenshots/25-2_REI_R.png)
- 25-7 `viewer_keys`：[25-2_REI_U.png](../../Source/TradeExpansion/build/autotest/screenshots/25-2_REI_U.png)
- 25-7 `viewer_page`：[25-3_REI_page.png](../../Source/TradeExpansion/build/autotest/screenshots/25-3_REI_page.png)
- 25-7 `viewer_page`：[25-3_REI_shortage_tooltip.png](../../Source/TradeExpansion/build/autotest/screenshots/25-3_REI_shortage_tooltip.png)
- 25-7 `viewer_page`：[25-4_REI_new_price.png](../../Source/TradeExpansion/build/autotest/screenshots/25-4_REI_new_price.png)
- 25-7 `viewer_page_none`：[25-5_REI_none.png](../../Source/TradeExpansion/build/autotest/screenshots/25-5_REI_none.png)
- 25-7 `viewer_reload`：[25-8_REI_added_good.png](../../Source/TradeExpansion/build/autotest/screenshots/25-8_REI_added_good.png)
- 30-1 `viewer_new_goods`：[30-1_REI_elytra.png](../../Source/TradeExpansion/build/autotest/screenshots/30-1_REI_elytra.png)
- 30-1 `viewer_new_goods`：[30-1_REI_trident.png](../../Source/TradeExpansion/build/autotest/screenshots/30-1_REI_trident.png)
- 30-1 `viewer_new_goods`：[30-1_REI_diamond_pickaxe.png](../../Source/TradeExpansion/build/autotest/screenshots/30-1_REI_diamond_pickaxe.png)
- 30-1 `viewer_new_goods`：[30-1_REI_diamond_chestplate.png](../../Source/TradeExpansion/build/autotest/screenshots/30-1_REI_diamond_chestplate.png)
- 20-3 `journeymap_waypoints`：[20-3_journeymap_board.png](../../Source/TradeExpansion/build/autotest/screenshots/20-3_journeymap_board.png)
- 20-5 `journeymap_waypoints`：[20-5_journeymap_here.png](../../Source/TradeExpansion/build/autotest/screenshots/20-5_journeymap_here.png)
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
