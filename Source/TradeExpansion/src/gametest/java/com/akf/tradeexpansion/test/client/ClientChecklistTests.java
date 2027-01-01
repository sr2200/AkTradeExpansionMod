package com.akf.tradeexpansion.test.client;

import com.akf.tradeexpansion.client.MarketScreen;
import com.akf.tradeexpansion.client.config.ConfigScreen;
import com.akf.tradeexpansion.core.PriceModel;
import com.akf.tradeexpansion.currency.WalletService;
import com.akf.tradeexpansion.market.Market;
import com.akf.tradeexpansion.market.MarketClock;
import com.akf.tradeexpansion.market.MarketNames;
import com.akf.tradeexpansion.market.MarketRegistry;
import com.akf.tradeexpansion.network.BoardS2C;
import com.akf.tradeexpansion.network.MarketSnapshotS2C;
import com.akf.tradeexpansion.registry.ModBlocks;
import com.akf.tradeexpansion.test.AutotestReport;
import com.akf.tradeexpansion.test.CaseResult;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.akf.tradeexpansion.test.client.ClientUtil.*;

/**
 * Client game test (runClientGameTest, entrypoint "fabric-client-gametest"): a real client window, in Japanese
 * (screens are checked as Japanese players see them). Fabric stops at the first failing test, so this one test runs
 * every case itself, records each result (build/autotest/client-results.json) and fails at the end if any case failed.
 * Cases that need a world share one singleplayer world with a small village and a stall placed with the use key.
 * Screenshots go to build/autotest/screenshots for a person to look at. The cases are in this class,
 * {@link ClientTradeCases}, {@link ClientDisplayCases}, {@link ClientListCases}, {@link ClientItemCases}, {@link ClientWindowCases}, {@link ClientLongTextCases} and {@link ClientConfigCases}.
 * System properties: {@code ak.autotest.only} as for the server cases; {@code ak.autotest.variant} for the runs with
 * other mods left out: {@code minimal} (without Mod Menu and YACL, runClientGameTestMinimal: the startup and trade
 * cases), {@code modmenu-only} (runClientGameTestModMenuOnly) and {@code yacl-only} (runClientGameTestYaclOnly), each
 * with results in client-<variant>-results.json; and for the runs with one more mod: {@code jei}, {@code rei}
 * (runClientGameTestJei / Rei: the recipe viewer pages), {@code journeymap} (runClientGameTestJourneyMap) {@code xaero}
 * (runClientGameTestXaero: Xaero's Minimap and World Map) and {@code spareearth} (runClientGameTestSpareEarth); {@code looks}
 * (runClientGameTestLooks) takes the pictures of the buildings.
 */
public class ClientChecklistTests implements FabricClientGameTest {
	/** The language the screens are checked in; English is checked once more for the layout only. */
	static final String LANGUAGE = "ja_jp";

	@FunctionalInterface
	interface Body {
		void run(Session session, CaseResult.Builder result, CaseResult.Builder also) throws Exception;
	}

	@FunctionalInterface
	interface SimpleBody {
		void run(Session session, CaseResult.Builder result) throws Exception;
	}

	/**
	 * One case. {@code alsoChecklist} / {@code alsoPartial}: items the case covers too, recorded as a second result
	 * (with the same outcome, unless the case throws {@link AlsoFailed} for the second one only).
	 */
	record ClientCase(String name, List<String> checklist, String partial, boolean world, Body body, List<String> alsoChecklist, String alsoPartial) {
		ClientCase(String name, List<String> checklist, String partial, boolean world, SimpleBody body) {
			this(name, checklist, partial, world, (s, r, a) -> body.run(s, r), List.of(), null);
		}

		ClientCase(String name, List<String> checklist, String partial, boolean world, SimpleBody body, List<String> alsoChecklist, String alsoPartial) {
			this(name, checklist, partial, world, (s, r, a) -> body.run(s, r), alsoChecklist, alsoPartial);
		}
	}

	/** Thrown by a case when only its second item ({@code alsoChecklist}) failed: the first is recorded as passed. */
	static class AlsoFailed extends RuntimeException {
		AlsoFailed(Throwable cause) {
			super(cause.getMessage(), cause);
		}
	}

	/** The test context and, while world cases run, the shared world and the stall in it. */
	static final class Session {
		final ClientGameTestContext context;
		TestSingleplayerContext world;
		BlockPos stall;

		Session(ClientGameTestContext context) {
			this.context = context;
		}
	}

	private static List<ClientCase> cases() {
		List<ClientCase> cases = new ArrayList<>();
		cases.add(new ClientCase("startup_with_modmenu_yacl", List.of("1-2"), null, false, (ses, r) -> {
			startup(ses, r);
			ClientItemCases.modList(ses, r);
		}));
		cases.add(new ClientCase("config_screen_tabs", List.of("1-3"), "設定画面が開き、各タブに切り替えられることのみ（表示は画像で確認）",
				false, ClientChecklistTests::configScreen));
		cases.add(new ClientCase("layout_config_screen", List.of("1-3"), "タイトル画面から開いた設定画面の各タブの文字が重ならず、画面からはみ出さず、翻訳キーがそのまま出ないこと（日本語と英語、854×480 と 1920×1080）。タイトル画面では「追加の商品と消耗品」が押せないこと",
				false, ClientConfigCases::layout));
		cases.add(new ClientCase("stall_place_and_open", List.of("2-8"), null, true, ClientChecklistTests::stallScreen));
		cases.add(new ClientCase("creative_tab", List.of("1-4"), null, true, ClientItemCases::creativeTab));
		cases.add(new ClientCase("item_tooltips", List.of("1-5"), null, true, ClientItemCases::tooltips));
		cases.add(new ClientCase("cargo_tooltip", List.of("21-2"), "荷箱の説明に中身・届け先・場所（ネザーなら「（ネザー）」）・報酬と保証金・依頼元・残り時間が出ること",
				true, ClientItemCases::cargoTooltip, List.of("21-8"), "期限を過ぎた荷箱の説明が赤い「期限切れ（届けられません）」になり、残り時間が消えること"));
		cases.add(new ClientCase("placement_hint", List.of("2-2"), null, true, ClientTradeCases::placementHint));
		cases.add(new ClientCase("buy_with_screen_buttons", List.of("3-10"), null, true, ClientChecklistTests::buyWithButtons,
				List.of("2-9", "2-10"), "交易画面のボタン（数量 1・8＋・64、購入する）で、合計が数量で変わり、表示どおりの額で買えること（「最大」・財布へのお釣りは見ていない）"));
		cases.add(new ClientCase("price_arrows", List.of("3-1"), null, true, ClientTradeCases::priceArrows));
		cases.add(new ClientCase("balance_display", List.of("3-4"), null, true, ClientTradeCases::balance));
		cases.add(new ClientCase("balance_position_setting", List.of("3-5"), null, true, ClientListCases::balancePosition));
		cases.add(new ClientCase("row_states", List.of("3-8", "3-9"), null, true, ClientTradeCases::rowStates,
				List.of("3-7", "23-11"), null));
		cases.add(new ClientCase("row_meter_and_graph", List.of("3-2", "3-3"), null, true, ClientListCases::meterAndGraph));
		cases.add(new ClientCase("row_rival_and_trend_tooltips", List.of("23-2", "24-2"), null, true, ClientListCases::rivalAndTrendTooltips));
		cases.add(new ClientCase("max_with_exact_money", List.of("3-11"), null, true, ClientTradeCases::maxWithExactMoney));
		cases.add(new ClientCase("max_and_change", List.of("2-9", "2-10"), null, true, ClientBuySellCases::maxAndChange));
		cases.add(new ClientCase("shift_confirm_all", List.of("2-14"), null, true, ClientBuySellCases::shiftConfirm));
		cases.add(new ClientCase("special_and_emerald_rows", List.of("5-7"), "本日の掘り出し物の行の名前に★が付いて水色になり、ツールチップに説明が出ること（入れ替わり・レベルごとの数はサーバーのテストで見ている）",
				true, ClientBuySellCases::specialsAndEmeralds, List.of("5-2"), "売却タブのエメラルド貨の行が「4c/10」のように10枚あたりの値段で、選ぶと数量が「1 (10)」と10枚単位になること（ネザー・エンド・前のバージョンの市場は見ていない）"));
		cases.add(new ClientCase("other_player_buys", List.of("14-2"), "サーバーに足した2人目のプレイヤー（同じ屋台の画面を開いている）が10個買うと、開いたままの画面の行の値段と在庫がすぐ変わること（本物の2人では見ていない）",
				true, ClientBuySellCases::otherPlayerBuys));
		cases.add(new ClientCase("regular_customer_prices", List.of("16-3"), null, true, ClientBuySellCases::regularCustomer));
		cases.add(new ClientCase("price_changed_message", List.of("23-10"), "選んだ品の値段をサーバーで変えてから（日をまたいで商会や流行が動いた時の代わり）表示どおりの額で買うと、赤い「価格が変動しました…」が出て、品もお金も動かず、画面が最新の値段になること",
				true, ClientBuySellCases::priceChanged));
		cases.add(new ClientCase("sell_slot_selects_good", List.of("2-13"), null, true, ClientTradeCases::sellSlot));
		cases.add(new ClientCase("shift_click_sell_slot", List.of("2-19"), null, true, ClientWindowCases::shiftClick));
		cases.add(new ClientCase("title_reputation_trends", List.of("16-1", "24-1"), null, true, ClientDisplayCases::titleRow));
		cases.add(new ClientCase("trend_position_setting", List.of("24-1b"), null, true, ClientDisplayCases::trendPosition));
		cases.add(new ClientCase("debug_tooltip", List.of("16-11"), null, true, ClientDisplayCases::debugTooltip));
		cases.add(new ClientCase("help_panel", List.of("66-1", "66-2", "66-3", "66-4", "66-5"), null, true, ClientHelpCases::help));
		cases.add(new ClientCase("board_news_and_markets", List.of("23-3", "23-4", "24-4"), null, true, ClientDisplayCases::board,
				List.of("9-1"), "市場の行に名前と方角・距離が出て、ニュースから開いた市場の商品の一覧に列の見出し（列とずれていない、マウスで説明）があり、ホイールで最後の商品まで見えること（市場一覧の並び・買値以外の説明は見ていない）"));
		cases.add(new ClientCase("board_deals", List.of("9-1b"), null, true, ClientDisplayCases::boardDeals));
		cases.add(new ClientCase("map_coordinates_to_chat", List.of("20-5"), "JourneyMap なしで「この市場の座標」が掲示板の市場の一覧に出て、押すとこの市場の名前と座標が自分のチャットに出る（クリックでコピー）こと。市場を選ぶと消えること（近くに市場が無い時は見ていない）",
				true, ClientScreenCases::coordinates, List.of("20-1"), "JourneyMap なしで、選んだ市場の「座標を表示」を押すと、市場名と座標が自分のチャットに出て、クリックで座標がコピーされること（マルチの他のプレイヤーは見ていない）"));
		cases.add(new ClientCase("list_scrollbars", List.of("19-4"), null, true, ClientScreenCases::scrollbars));
		cases.add(new ClientCase("board_market_list", List.of("9-1"), null, true, ClientBoardCases::marketList,
				List.of("10-1"), "サーバーで付けた市場の名前（名札と同じ処理）が、ほかの村の掲示板の市場の行と、選んだ市場の題に出ること（名札を使う操作・チャット・名札が減ることはサーバーのテストで見ている）"));
		cases.add(new ClientCase("board_theater_trends", List.of("29-11"), "野外劇場の村の流行の倍率（人気は 1+(m−1)×1.5、余り気味は 1−(1−m)÷1.5）が、ほかの村の掲示板の市場の行のツールチップと、その村の交易画面の「流行」のツールチップに出ること（値段への効きはサーバーのテストで見ている）",
				true, ClientBoardCases::theaterTrends));
		cases.add(new ClientCase("board_no_markets", List.of("20-5"), "近くに市場が無い時（board.radius 150）も「この市場の座標」が出て、押すとこの市場の名前と座標が自分のチャットに出ること（JourneyMap なし）",
				true, ClientBoardCases::noMarkets, List.of("35-2"), "1人用の世界で、近くに市場が無い時の「半径 ◯ ブロック以内にほかの市場はありません」の数字が board.radius で、酒場のある村ではサーバーが使った半径（tavernBoardMultiplier 倍）になること（サーバーと自分の設定が違う時は見ていない）"));
		cases.add(new ClientCase("board_market_event", List.of("47-2", "47-3"), "この市場で進んでいるイベントと、400 ブロック東の市場の明日からのイベント（予報）が、掲示板のお知らせの上のほうに近い順に並び、見出し（値下がりは緑・値上がりは赤）と「この市場 あと N 日」予報の「東 400m」（「明日から」は書かない）が重ならずに出て、ツールチップに名前・説明・中心の倍率・「始まってから3日かけて…」・この市場の値段も動くこと・クリックで開けることが出て、クリックでその市場の商品が開くこと。交易画面のイベントの品の行のツールチップに「豊作：基準価格 ×0.9x（あと N 日）」が色つきで出ること。日本語と英語、854×480 と 1920×1080 の GUI 1〜4 で掲示板の文字が重ならず、はみ出さず、ツールチップが画面に収まること（品のアイコンの見た目・前の日のチャット・中心から離れた市場の倍率は見ていない。チャットと倍率はサーバーのテストで見ている）",
				true, ClientEventCases::board));
		cases.add(new ClientCase("shortage_left_and_vigor", List.of("9-5"), "5個売った品不足の品の行のツールチップに、オレンジの品不足の行の下に灰色で「あと N 個売ると品不足が満たされ、村が育つ」が出ること（売って満たすこと・チャットはサーバーのテストで見ている）",
				true, ClientScreenMoreCases::shortageAndVigor, List.of("9-6"), "「発展」タブの上の行に「元気 N」が点数と段階の間に重ならずに出て、80 は緑・30 は黄・10 は赤になり、マウスで元気・50 より下の時だけ「貯まる発展度が ×0.9N」・満たした回数とあと何回で村人が来るか・説明が出ること（元気が下がること・上がることはサーバーのテストで見ている）"));
		cases.add(new ClientCase("school_outlook", List.of("39-9"), "学舎のある村の交易画面で、品不足の品と流行の品の行のツールチップ、「流行」のツールチップに「学舎の見立て：…はあと N 日で入れ替わります」が出て（日本語と英語、854×480 と 1920×1080 の GUI 1〜4 で画面に収まる）、品を決めた運び屋を雇う時の行き先（品不足と流行の村）のツールチップに「学舎の見立て（行き先の相場）：」と品不足・流行の倍率と残り日数が出ること（商会の動きの行は見ていない）",
				true, ClientScreenMoreCases::schoolOutlook));
		cases.add(new ClientCase("goods_names", List.of("30-1"), "交易画面と掲示板に並ぶ品（このワールドの市場の品と、市場に足した新しい商品：エリトラ・トライデント・ダイヤのツルハシとチェストプレート）の名前が翻訳されていて、正しいアイテムで、耐久値のある品が新品で並ぶこと（アイコンの見た目は画像で見る。JEI／REI は viewer_new_goods で見る）",
				true, ClientScreenCases::goodsNames));
		cases.add(new ClientCase("staff_needs_reputation", List.of("26-2"), null, true, ClientScreenCases::staffNeedsReputation));
		cases.add(new ClientCase("sell_all_box", List.of("18-1", "31-2"), null, true, ClientDisplayCases::sellAll,
				List.of("18-2"), "行のクリックで除外が切り替わって合計が変わり、開き直しても残ること（道具・防具が最初から除外なのは、市場が買い取る道具・防具がある時だけ見る）"));
		cases.add(new ClientCase("sell_all_tools_and_sale", List.of("18-2", "18-3"), null, true, ClientSellAllCases::toolsAndSale));
		cases.add(new ClientCase("sell_all_limits_and_other_player", List.of("18-4", "18-5"), null, true, ClientSellAllCases::limitsAndOtherPlayer));
		cases.add(new ClientCase("goods_order", List.of("31-1"), null, true, ClientDisplayCases::goodsOrder));
		cases.add(new ClientCase("town_tab", List.of("22-20", "22-21", "31-3"), null, true, ClientDisplayCases::townTab,
				List.of("28-1", "29-1", "34-1", "34-2"), "噴水広場・公園を含む25種類の建物が出て、入りきらない時はホイールでスクロールでき、スクロールした後もクリックで正しい建物が選ばれること。行のツールチップに大きさ、選んだ建物の名前の右に大きさが出て、マウスで詳しい大きさが出ること（倉庫で。砂漠と平原の高さの違い・行の見え方は画像で見る）"));
		cases.add(new ClientCase("exchange_tab", List.of("8-6"), null, true, ClientDisplayCases::exchange));
		cases.add(new ClientCase("wallet_screen", List.of("7-4"), null, true, ClientDisplayCases::wallet));
		cases.add(new ClientCase("wallet_offhand_and_limits", List.of("7-12"), null, true, ClientWindowCases::wallet));
		cases.add(new ClientCase("notebook_screen", List.of("40-12", "40-15"), "1週間分の記録（長い名前の品6つ）と価格メモを入れた手帳が使うキーで開き、「今日」に今日の売上、「昨日」に昨日の売上が出て（「昨日」に日報のボタンは無い）、4つのタブ（雇い人は除く）とも文字が重ならず、ボタンに重ならず、手帳の紙からはみ出さないこと（日本語と英語、854×480 と 1920×1080 の GUI 2・4・自動）。ツールチップは見ていない",
				true, ClientNotebookCases::screen, List.of("40-2"), "手帳を使うキー（右クリック）で手帳の画面が開くこと（タブの切り替えの見え方は画像で見る）"));
		cases.add(new ClientCase("notebook_rank_encyclopedia", List.of("53-3", "53-5", "54-4"), "分類「古銭・骨董品」が出て、まだの骨董品のツールチップに見つかる遺跡が出ること。行商人で図鑑にいくつか（長い名前の品と建材のすべて）記録した手帳の「位」に「商人の位：行商人」と取引高が、「図鑑」に「図鑑 N／M」が出て、"
				+ "2つのタブとも文字が重ならず、ボタンに重ならず、手帳の紙からはみ出さないこと（日本語と英語、854×480 と 1920×1080 の GUI 2・4・自動）。ツールチップは見ていない",
				true, ClientNotebookCases::rankAndEncyclopedia));
		cases.add(new ClientCase("notebook_survey", List.of("63-64", "63-65"), "売られた土地を2,400チャンク入れた手帳の「地図」に「地図が売られた土地（オーバーワールド）：2400チャンク」と近くの土地が出て、売られた土地とまだの土地でツールチップが変わり、ホイールで拡大し、文字が重ならず、ボタンに重ならず、手帳の紙からはみ出さないこと（日本語と英語、854×480 と 1920×1080 の GUI 2・4・自動）。書見台から開いた時・ネザーは見ていない",
				true, ClientNotebookCases::surveyMap));
		cases.add(new ClientCase("notebook_spots", List.of("65-15", "65-16"), "許可状を持って開いた手帳の「地図」に緑の印と凡例が出て、印のツールチップに座標と理由が出ること、`adventure.surveyMaps` が OFF でも印の地図が出て、許可状が無ければ説明だけになること、文字が重ならず凡例が切れないこと（日本語と英語、854×480 と 1920×1080 の GUI 2・4・自動）。書見台から開いた時は見ていない",
				true, ClientNotebookCases::spots));
		cases.add(new ClientCase("notebook_price_notes", List.of("40-9"), "2つの市場（ここで安く、もう1つで高い品がある）の値段を書き留めた手帳の価格メモで、左の品が差の大きい順に並び、品を選ぶと緑の「いちばん安い所で買って高い所で売ると +N」、市場ごとの買値・売値（いちばん安い買値だけ青、いちばん高い売値だけ緑）、市場の名前と方角・距離が出て、行のツールチップに「書き留めた時の値段です…」と、いちばん安い・高い市場の行だけその説明が出ること。日本語と英語、854×480 と 1920×1080 の GUI 1〜4 で文字が重ならず、はみ出さないこと（交易画面を開いた時に書き留めること・別の次元はサーバーのテストで見る）",
				true, ClientScreenMoreCases::priceNotes));
		cases.add(new ClientCase("trader_opens_market", List.of("6-3"), null, true, ClientDisplayCases::traderOpens));
		cases.add(new ClientCase("advancements_screen", List.of("27-1"), null, true, (ses, r, a) -> ClientScreenCases.advancements(ses, r, a),
				List.of("27-11"), null));
		cases.add(new ClientCase("clock_advance_updates_open_screen", List.of("13-10"),
				"開いたままの交易画面に新しい時計が届き、依頼の残り時間の表示がすぐ減ること（建設・雇い人の残り時間は clock_advance_staff_and_town で見る）", true, ClientChecklistTests::clockAdvance));
		cases.add(new ClientCase("villager_payment_lines", List.of("12-14", "57-1", "57-2", "57-7", "57-9"),
				"村人の取引画面の支払い欄の下の「カードで払う（口座）」（口座 12,345,678c）と「エメラルドで払う」（足りないと赤）、「支払い」ボタンが、日本語・英語の4つの画面の大きさで、枠からはみ出さず、ほかの文字と重ならないこと。ボタンでエメラルドが支払い欄に入り、もう一度で戻ること、パンでは押せないこと、一覧の代金のツールチップ",
				true, ClientScreenCases::villagerPaymentLines));
		cases.add(new ClientCase("villager_coin_prices", List.of("12-1"), null, true, ClientScreenCases::villagerPrices,
				List.of("12-4"), "支払い欄の下の「代金（所持）」が、所持金が足りない時は赤、足りる時は灰色になること（品物が出ない・取れないはサーバーのテストで見ている）"));
		cases.add(new ClientCase("bank_card_buttons", List.of("7-8", "7-9"), null, true, ClientBankQuestCases::cardButtons));
		cases.add(new ClientCase("screen_size_by_gui_scale", List.of("19-1", "19-2"), null, true, ClientListCases::sizeByGuiScale));
		cases.add(new ClientCase("resize_open_screen", List.of("19-5"), null, true, ClientWindowCases::resizeOpen));
		cases.add(new ClientCase("long_names_big_numbers", List.of("19-6"), null, true, ClientLongTextCases::longTexts));
		cases.add(new ClientCase("layout_market_screen_ja", List.of("3-6", "19-1", "19-2", "19-3", "22-1", "26-1"),
				"交易画面の各タブ（掲示板で市場を選んだ状態・依頼と輸送依頼を選んだ状態・発展タブで建物を選んだ状態・「まとめて売る」の枠・カードを持っていて支払いのボタンがある状態も）の文字が重ならず、画面と枠からはみ出さず、翻訳キーがそのまま出ないこと（日本語、854×480 と 1920×1080、GUIの大きさ 1〜4）。一覧の行数・スクロールバーは見ていない",
				true, (s, r) -> layout(s, r, LANGUAGE)));
		cases.add(new ClientCase("layout_market_screen_en", List.of("26-1"), "英語でも交易画面の各タブ（日本語と同じ状態）の文字が重ならず、はみ出さず、翻訳キーがそのまま出ないこと",
				true, (s, r) -> layout(s, r, "en_us")));
		cases.add(new ClientCase("config_basic_and_all", List.of("13-12"), null, true, ClientConfigCases::basicAndAll));
		cases.add(new ClientCase("config_save_applies", List.of("13-1"), null, true, ClientConfigCases::saveApplies));
		cases.add(new ClientCase("special_settings", List.of("33-3"), "設定画面の「市場」タブに2つの設定があり、変えて保存するとすぐ設定とファイルに入ること（次の日の掘り出し物は見ていない）",
				true, ClientConfigCases::specialSettings));
		cases.add(new ClientCase("layout_goods_manager", List.of("1-3"), "「追加の商品と消耗品」画面（3つのモード）の文字が重ならず、画面からはみ出さず、翻訳キーがそのまま出ないこと（ワールドの中で開く。日本語と英語、854×480 と 1920×1080）",
				true, ClientConfigCases::goodsManagerLayout));
		cases.add(new ClientCase("goods_manager", List.of("13-6", "13-8", "13-9"), null, true, ClientConfigCases::goodsManager));
		cases.add(new ClientCase("bank_tab_by_level", List.of("5-4"), null, true, ClientBankQuestCases::bankTabByLevel,
				List.of("22-30"), "銀行の建物があればレベル1でも銀行タブが出て、そこで預けると利息の行が「200,000c まで・〇〇の銀行に登録」になること（カード払いの手数料は見ていない）"));
		cases.add(new ClientCase("bank_tab", List.of("7-7"), "銀行タブのボタン（預け入れ 1,000c・引き出し 100c・全額）で残高と現金が増減し、残高の行が変わること（死んだ時は見ていない）",
				true, ClientBankQuestCases::bankTab, List.of("16-13"), "銀行タブの利息の行「利息：1日 0.03%（100,000c まで）」（利息が付くことは見ていない）"));
		cases.add(new ClientCase("trade_refused_messages", List.of("2-18"), null, true, ClientRefusalCases::trades));
		cases.add(new ClientCase("bank_refused_messages", List.of("7-11"), null, true, ClientRefusalCases::bank));
		cases.add(new ClientCase("lottery_tab", List.of("58-1"), null, true, ClientLotteryCases::lotteryTab, // X
				List.of("58-2"), "銀行タブの宝くじの「1枚」で 100c 減って券が1枚入ること（10枚・ツールチップ・お金が足りない時は見ていない）"));
		cases.add(new ClientCase("stocks_tab", List.of("59-1", "59-8"), null, true, ClientStockCases::stocksTab, // Y
				List.of("59-2", "59-3", "59-10"), "銀行タブの株で商会を選んで「1株買う」と株価と手数料が減って1株持ち、「1,000c分買う」で手数料込みで 1,000c に収まるだけの株が増え、「全部売る」で持ち株が無くなること（10株・上限・お金が足りない時・押せない時のツールチップは見ていない）"));
		cases.add(new ClientCase("company_page", List.of("71-1", "71-17", "71-23", "71-35"), "「商会」タブで創業のページ（条件・費用）が出て、名前を打つ間は E で閉じず、「創業」で 5,000c 減って商会ができ、名前・紋・資金・村の順位が出て、「+1,000c」で資金が増え、支店の一覧・名前の変更・「たたむ」の確認に切り替わり、どれも3つの大きさ×日本語・英語で重ならないこと。商会の一覧と掲示板の先頭の勝負の行を押すと勝負のページが開き、「受ける」で参加費が減り、両方の売上が出ること。格が題の右に出て、「次の流行」と「方針」の行を押すと品の種類を選ぶページになり、選ぶと行に出て、依頼タブに「注文」の行が出ること。格が「地域一番」なら「記念像を作る」の行が出て、確かめてから 50,000c で像が手に入ること（位は切って見た。支店を出す・本店を移すボタンは見ていない）",
				true, ClientCompanyCases::companyPage, // AF (v1.99)
				List.of("71-9"), "掲示板の「お知らせ」の先頭に勝負の行が出て（「村の勢力」の行は無い）、押すと勝負のページが開き、手帳の「商会」のページに支店の一覧が出て、どちらも重ならないこと（朝の日報は見ていない）"));
		cases.add(new ClientCase("company_hall_pictures", List.of("71-34"), "平原の見た目の「商会の本店」を建てて、正面・中の壁の額縁・記念像の画像を撮り、額縁が勝った商会8つと本店の分あり、看板を使うと商会のページが開くこと（形と見た目は人が画像で見る。Lv2・Lv3 とほかの村の見た目は建物の画像にある）",
				true, ClientCompanyCases::companyHall)); // AF-10 (v2.03)
		cases.add(new ClientCase("board_news_stocks", List.of("59-15"), null, true, ClientStockCases::boardNewsStocks)); // Y (v1.32)
		cases.add(new ClientCase("exchange_refused_and_fee", List.of("8-7"), null, true, ClientRefusalCases::exchange));
		cases.add(new ClientCase("exchange_fee_from_server", List.of("35-1"),
				"自分の設定の手数料が 0% の時に、サーバーから手数料 30% の設定（ConfigSyncS2C）が届くと、両替タブの「手数料 ◯%」が 30% になること（テストのサーバーとクライアントは同じプロセスで設定を共有するので、サーバーの設定ファイルを自分と違えた時は見ていない）",
				true, ClientRefusalCases::serverFee));
		cases.add(new ClientCase("quest_tab", List.of("9-2"), null, true, ClientBankQuestCases::requests,
				List.of("16-5"), null));
		cases.add(new ClientCase("quest_locked", List.of("16-4"), null, true, ClientBankQuestCases::lockedRequest, List.of("16-7"), null));
		cases.add(new ClientCase("transport_request", List.of("21-1", "21-5", "21-7"), null, true, ClientBankQuestCases::transport,
				List.of("21-2"), "「荷箱を受け取る」で保証金が引かれて荷箱が手に入り、ボタンが「受け取り済み」になること（荷箱の説明は見ていない）"));
		cases.add(new ClientCase("transport_taken_by_other", List.of("21-4"), "ほかの人が受け取った輸送依頼（受けた人をサーバーで足したもの）が一覧で灰色の「運送中」になり、受け取るボタンが出ないこと（本物の2人では見ていない）",
				true, ClientBankQuestCases::transportTaken));
		cases.add(new ClientCase("town_donations", List.of("22-2", "22-3", "22-4"), null, true, ClientTownCases::donations, List.of("28-8"), null));
		cases.add(new ClientCase("town_other_player_donates", List.of("22-10"),
				"サーバーに足した2人目のプレイヤー（同じ屋台の画面を開いている）が寄付すると、開いたままの発展タブの発展度と、寄付した人の名前の並び（多い順）がすぐ変わること（本物の2人では見ていない）",
				true, ClientTownCases::otherPlayerDonates));
		cases.add(new ClientCase("town_effect_text", List.of("22-21b"), null, true, ClientTownCases::effectText));
		cases.add(new ClientCase("town_residents", List.of("60-13"), null, true, ClientResidentCases::list));
		cases.add(new ClientCase("quest_resident_favour", List.of("60-12"), "友だちの住人の頼みごと（サーバーで足した依頼）が依頼タブに「○○の頼み：△△ ×N」と桃色で出て報酬があり、選ぶと右の欄に「○○の頼みごと」が出て（説明はツールチップ）、5つの大きさ×日本語・英語で文字が重ならないこと（贈り物で頼みごとが出ること・届けた時は見ていない）",
				true, ClientResidentMoreCases::favour));
		cases.add(new ClientCase("board_resident_moves", List.of("60-8"), "引っ越しの記録（サーバーで足した、今日ここへ・2日前に東の市場へ）が掲示板のお知らせに新しい順に並び、「○○がBへ引っ越し」が水色で、右に方角と距離・「今日」「2日前」が重ならずに出て、ツールチップに「○○がAからBへ引っ越しました」・引っ越す理由・開ける案内が出て、クリックで行き先の市場が開き、5つの大きさ×日本語・英語で文字とツールチップが重ならず画面に収まること（「お知らせへ」でお知らせに戻ること。3日で消えること・本当に引っ越した時は見ていない）",
				true, ClientResidentMoreCases::moves));
		cases.add(new ClientCase("board_auction", List.of("9-10", "67-2", "67-3", "67-7", "67-9"), "掲示板が「市場」で開き、「競り 1」のボタンが受け取り待ちの品がある時だけ金色で、押すと、サーバーで足した競り（エリトラ、商会が 3,300c）が出て、ツールチップに選び方と、値打ち・商会が競ってくる幅が出て、クリックで選ぶと（市場の品の一覧は開かない）右の欄に最高値・値打ちと「入札 3,630c」のボタンが出て、3つの大きさ×日本語・英語で文字とツールチップが重ならず、「入札」を押すとサーバーで自分がいちばん高くなること（上回られた時・締め切り・日報は見ていない）",
				true, ClientAuctionCases::board));
		cases.add(new ClientCase("auction_notice", List.of("67-12"), "上回られると、いちばん長い名前の品でも、ホットバーの上の文が画面の幅に入り、チャットの行が消えた後も出ていること（日本語・英語、854×480。画像あり。鐘の音は聞いていない）",
				true, ClientAuctionCases::notice));
		cases.add(new ClientCase("staff_explorer", List.of("68-1"), "「探検家を雇う」で遺跡の一覧（日数・成功の見込み、ツールチップに給金）が出て、遺跡を選ぶと説明と「雇う（500c）」が出て、押すと探検家を雇え、雇う欄・遺跡の一覧・説明・探検家の欄が3つの大きさ×日本語・英語で重ならないこと（出かけて帰る所・村人の姿は見ていない）",
				true, ClientExplorerCases::hire));
		cases.add(new ClientCase("staff_explorer_extras", List.of("68-8", "68-9", "68-10"), "遺跡の一覧で、近くにある遺跡に「約 1,300 ブロック」のツールチップ、まだ探していない遺跡に「調べている…」、無い遺跡に灰色の「近くに無い」が出て、無い遺跡は押しても選べず、探検家の欄の「食料」で手持ちのパンを1回分預けると「食料 ×16」になり、一覧のツールチップに腕前と預かった食料が出て、「変更」の遺跡の一覧で腕前の分だけ成功の見込みが上がり、3つの大きさ×日本語・英語で重ならないこと（近くの遺跡はテストで決めた場所）",
				true, ClientExplorerCases::extras));
		cases.add(new ClientCase("staff_special_orders", List.of("55-1", "55-5"), "番頭の「注文」から「＋ 注文を足す」→ 品 → 「注文する」で注文が1件入り、一覧の行に数と上限が出て、ボタンが「注文(1)」になり、ボタン・一覧・品の一覧・数と上限の設定の文字が日本語と英語・画面の大きさ3種で重ならない・はみ出さないこと。staff.clerkOrders が 0 だと「注文」のボタンが出ないこと（今日の掘り出し物の水色の行・運び屋に出ないこと・残った注文の取り消しは見ていない）",
				true, ClientStaffPageCases::orders));
		cases.add(new ClientCase("staff_figure_page", List.of("56-1", "56-2"), "番頭の名前の右の「姿」のボタンで姿のページが開き、「姿を隠す」「場所を選ぶ」「自動の場所に戻す」「戻る」があり、「姿を隠す」でボタンが「姿を出す」に変わり、文字が日本語と英語・画面の大きさ3種で重ならない・はみ出さないこと（ほかの市場・辞めた雇い人に出ないことは見ていない）",
				true, ClientStaffPageCases::figure));
		cases.add(new ClientCase("staff_share_orders", List.of("59-16"), "番頭の「注文」に「＋ 株を買う注文を足す」「＋ 株を売る注文を足す」が出て、商会を選ぶと株数・値段・手数料と給金こみの額の説明が出て、「注文する」で注文が一覧に出ること（クリックして変える所・雇い人の一覧のツールチップも）。注文の一覧・商会の一覧・説明・右の欄が3つの大きさ×日本語・英語で重ならないこと（画面のボタンで取り消す所は見ていない）",
				true, ClientShareOrderCases::orders));
		cases.add(new ClientCase("quest_survey", List.of("63-49", "63-50", "63-52", "63-62"), "製図家を入れた市場で、依頼タブの最後の行に「測量した地図の買い取り」が出て、選ぶと右の欄に値段（100チャンクで50c・1枚1,000cまで）と、持っている市場から約1,500ブロックの全部埋めた地図の見積もり（1枚・64チャンク・遠さと次元で約1.75倍・約56c）が出て、「地図を売る」を押すと地図が無くなり「買い取れる地図を持っていない」になり、行と右の欄が3つの大きさ×日本語・英語で重ならないこと（本当に歩いて埋めた地図・写し・重なった地図は見ていない）",
				true, ClientSurveyCases::survey));
		cases.add(new ClientCase("quest_antiques", List.of("63-57", "63-60"), "司書の仕事を入れた市場（学びの村）で、依頼タブの最後の行に「骨董品の鑑定」が出て、選ぶと右の欄に「3品そろいで1.5倍」・今日の残り・持っている3品の見積もり（3個・そろい1組・1,912c）が出て、「骨董品を売る」を押すと3品が無くなり、行と右の欄（売れる時・持っていない時・今日はもう買わない時）が3つの大きさ×日本語・英語で重ならないこと（博物館のある村・出土の記録のある品は見ていない）",
				true, ClientAntiqueCases::appraisal));
		cases.add(new ClientCase("settlement_title", List.of("65-8"), "サーバーで開拓地にした市場で、タイトルに「開拓地」、ツールチップに村人とベッドの今の数と要る数が出て、3つの大きさ・日本語と英語ではみ出さないこと（前線の市場・村の特徴の行が一緒に出る時は見ていない）",
				true, ClientSettlementCases::title));
		cases.add(new ClientCase("quest_adventure", List.of("63-1", "63-7", "63-8", "63-10", "63-13", "63-14", "63-16", "63-17", "63-18", "63-63", "69-26"), "冒険の依頼（サーバーで足した、果たした探検と受けていない懸賞）が依頼タブに題名で黄色く出て報酬があり、選ぶと右の欄に「果たした！報告できる」・地図の場所で倒す数の案内が出て、救援の依頼（12 / 40 届いたもの）が「救援：○○ ×28」と緑で出て、選ぶと集まった数と自分の数が出て、収集家の依頼（鍛冶型）が「収集家：」で始まり報酬があり、受けた遺跡の品の依頼で「持っている数：0 / 1」が出て、遠征の依頼で受ける前も後も許可証での入り方が右の欄とツールチップに出て、掲示板に5種類の冒険のニュース（測量も）・救援の呼びかけ・遠くの市場のうわさが出て、5つの大きさ×日本語・英語で文字とツールチップが重ならないこと（本当に生まれた依頼・地図・報告・届ける所は見ていない）",
				true, ClientAdventureCases::requests));
		cases.add(new ClientCase("villager_friend_discount", List.of("60-11"), "村人（12-1 の農民）を住人にして仲を顔なじみ（段階1）にすると、取引画面のコインの値段が、市場の商品でない鐘は 5% 安く（切り上げ）なって金色で出て、市場の商品のパンは変わらず、エメラルドをもらう取引には値段が出ないこと（屋台のおまけは見ていない）",
				true, ClientResidentMoreCases::discount));
		cases.add(new ClientCase("shop_screen", List.of("61-3", "61-9"), "店の棚（サーバーで置いて品と売上を入れたもの）を開くと、右の欄に選んだ品の相場「相場：1個 ○c」と売上が出て、「早く売る」「ふつう」「高く売る」のボタンに相場の 95%・105%・120% の値段が出て、「高く売る」を押すとサーバーの値段がその値段になって値段の欄にも入り、5つの大きさ×日本語・英語で文字が重ならないこと（値段の入力・村人の客が買う所・受け取るボタンは見ていない）",
				true, ClientShopCases::screen));
		cases.add(new ClientCase("shop_shelf_look", List.of("61-1"), "店の棚（サーバーで置いてプレイヤーの方に向けたもの）が専用のテクスチャ（天板・正面の緑の布と金貨・側面・奥の日よけ・並べた品）で描かれ、モデルが見つからない形になっていないこと（画像は人が見る。レシピは見ていない）",
				true, ClientShopCases::look));
		cases.add(new ClientCase("shop_buy_screen", List.of("61-10", "61-13"), "ほかのプレイヤーの店の棚（サーバーで置いて品を2つ入れたもの）を開くと買う画面が開き、左の一覧に品と「○c・残りN」、右に「1個 ○c」が出て、「1個買う」を押すとサーバーの棚が1個減って一覧の残りも減り、5つの大きさ×日本語・英語で文字が重ならないこと（まとめて買う・数の入力・カードでの支払いは見ていない）",
				true, ClientShopCases::buyScreen));
		cases.add(new ClientCase("rail_screen", List.of("73-8"), null, true, ClientRailBuilderCases::screen));
		cases.add(new ClientCase("coach_screen", List.of("51-6"), null, true, ClientCoachCases::screen));
		cases.add(new ClientCase("town_build_reasons", List.of("22-22", "22-25"), null, true, ClientTownCases::buildReasons,
				List.of("22-23b"), "資材が足りない時に「建てる」のツールチップが「資材があと N 個必要です」になり（資材が4種類の建物でも、右の欄に4つとも数が出て、ツールチップに足りない資材ごとの数が出る）、development.requireMaterials を OFF にすると押せること（資材の数の倍率は見ていない）"));
		cases.add(new ClientCase("town_materials_and_stake", List.of("22-23"), "「資材を寄付（N）」の数が持っている資材の数で、押すと資材が減り、発展度が増え、残りの数が減ること（上限まで寄付した後は見ていない）",
				true, ClientTownCases::materialsAndStake, List.of("22-35"), "「杭をもらう」で杭が手に入り、持っている時はもらえないこと（置いた時は見ていない）"));
		cases.add(new ClientCase("town_material_cap", List.of("22-23"), null, true, ClientTownCases::materialCap,
				List.of("22-23b"), null));
		cases.add(new ClientCase("town_row_states", List.of("22-24", "22-26", "22-33", "29-13"),
				"発展タブの行の「建設中 約N分」「✔ 完成」「壊れた（建て直しの発展度）」「✔ 今日は祭り／祭りまでN日」（建物はサーバーで直接作る。建設・完成・壊す流れは見ていない）",
				true, ClientTownCases::rowStates));
		cases.add(new ClientCase("town_size_by_style", List.of("34-2"), null, true, ClientTownCases::sizeByStyle));
		cases.add(new ClientCase("town_levels", List.of("44-1", "44-8"), null, true, ClientTownCases::levels, List.of("44-4"),
				"Lv2 の宿屋で「Lv3 に上げる」を押すと段階上げの工事が始まること（以前は「その建物はもうあります」で断られていた）")); // v0.86
		cases.add(new ClientCase("facility_sign_opens_tab", List.of("22-32"), null, true, ClientTownCases::signOpensTab));
		cases.add(new ClientCase("mint_panel", List.of("37-2"),
				"鋳造所の看板で両替タブが開き、右に鋳造所（銅ブロックの数・「9個→96c」・鉄は「設定で無効」）が重ならずに出て、「9個」で銅ブロックが9個減り 96c 増えること（建物はサーバーで直接作る。「全部」は見ていない）",
				true, ClientTownCases::mintPanel, List.of("37-1"), "鋳造所の看板を右クリックすると両替タブが開くこと（建物の見た目・建てる流れは見ていない）"));
		cases.add(new ClientCase("tabs_turned_off", List.of("26-20"), null, true, ClientTownCases::tabsTurnedOff,
				List.of("22-9", "24-7"),
				"設定を OFF にすると画面を開き直した時に「発展」タブが消えること。流行の数を 0 にすると次の期間に「流行」が出ないこと（取引しても発展度が増えないことは見ていない）"));
		// The staff cases share their employees (in this order); staff_layout lets them go.
		cases.add(new ClientCase("staff_hire_carrier", List.of("26-4", "26-37"), null, true, ClientStaffCases::hireCarrier,
				List.of("26-3"), "品の一覧の先頭が「おまかせ（売れる品を何種類も）」で、各行に「見込み +○c/往復」か「今は利益なし」が出て見込みの大きい順に並び、ツールチップにおすすめの行き先と数が出ること（宝箱のアイコンは画像で見る）"));
		cases.add(new ClientCase("staff_carrier_trip", List.of("26-9"), null, true, ClientStaffCases::carrierTrip,
				List.of("26-6", "26-7", "26-14"),
				"運び屋の行の「資金不足」「→運送 N分」「←帰路 N分」「休み」、Shift で +1,000c／+10,000c になり10倍入ること、出かけている間は「解雇する」「変更」が押せないこと、「休止」が「再開」になること、往復の後にツールチップのログに往復が出ること（「利益なし」は見ていない）"));
		cases.add(new ClientCase("staff_clerk", List.of("26-13"), null, true, ClientStaffCases::clerk,
				List.of("26-11"), "番頭の品の一覧（手持ちのある品が先・「1日 約○c・手持ち○」・おすすめのツールチップ）、下限の初期値がおすすめ（売値の85%）、雇うと品が預けられること（少しずつ売れ続けるのは見ていない）"));
		cases.add(new ClientCase("staff_limit_and_other_market", List.of("26-15", "26-17"), null, true, ClientStaffCases::limitAndOtherMarket,
				List.of("26-5"), "おまかせを選ぶと設定が「1回に運ぶ数」だけになり、画面から雇えること"));
		cases.add(new ClientCase("staff_skill", List.of("71-27"), null, true, ClientStaffCases::skill));
		cases.add(new ClientCase("staff_layout", List.of("26-25"), null, true, ClientStaffCases::layout));
		// Each starts without employees; staff_accident puts the settings back.
		cases.add(new ClientCase("staff_carrier_change", List.of("26-23"), null, true, ClientStaffMoreCases::carrierChange,
				List.of("26-27", "26-28", "26-16"), "売れ残りと帰り荷を持って戻った運び屋の右パネルが「荷 ×○個・帰り荷 ×○個」になり、ツールチップのログに帰り荷の仕入れが出ること。「変更」でおまかせに変えると、設定の画面に「今持っている荷 ×○個は手元に戻ります」が出て、売れ残りと帰り荷が手元に戻ること。画面の「解雇する」で、所持金と、売れ残りと2種類の帰り荷（サーバーで持たせる）が種類ごとに数どおり戻り、一覧から消えること（帰り荷の売れた文・「引取」での帰り荷は見ていない）"));
		cases.add(new ClientCase("staff_clerk_change", List.of("26-24", "26-12"), null, true, ClientStaffMoreCases::clerkChange,
				List.of("26-16"), "番頭を画面の「解雇する」で解雇すると所持金が戻り、一覧から消えること（運び屋の売れ残りは staff_carrier_change で見る）"));
		cases.add(new ClientCase("staff_auto_carrier", List.of("26-8", "26-27"), null, true, ClientStaffMoreCases::autoCarrier,
				List.of("26-28"), "売れ残りと帰り荷を持って戻った運び屋の「引取」で、荷と帰り荷の品が種類ごとに数どおり手元に戻ること（「変更」「解雇する」は staff_carrier_change で見る）"));
		cases.add(new ClientCase("staff_harbor_watchtower", List.of("35-3"),
				"港のある村では行き先のツールチップと設定の画面の「片道 約◯分」が harborTravelMultiplier の分だけ短く、雇った運び屋の出発時に決まる着く時刻もその時間になること。見張り塔のある村では行き先のツールチップの「事故の確率」が watchtowerAccidentMultiplier 倍になること（建物はサーバーで直接作る。着いたところまでは見ていない）",
				true, ClientStaffMoreCases::harborWatchtower));
		cases.add(new ClientCase("clock_advance_staff_and_town", List.of("13-10"),
				"交易画面を開いたまま clock advance すると、雇い人タブの運び屋の「→運送 N分」と発展タブの「建設中 約N分」が開き直さずにすぐ減ること（建物はサーバーで直接作る）",
				true, ClientStaffMoreCases::clockAdvance));
		cases.add(new ClientCase("staff_backhaul_hint", List.of("26-26"), null, true, ClientBackhaulCases::hint,
				List.of("26-30"), "staff.carrierBackhaul を OFF にすると、雇う画面の行き先の見込みに帰り荷の分が入らず、ツールチップと設定の画面に帰り荷の説明が出ないこと（帰り荷を仕入れない・空荷で出かけないはサーバーのテストで見ている）"));
		cases.add(new ClientCase("staff_empty_trip", List.of("26-29"), null, true, ClientBackhaulCases::emptyTrip));
		cases.add(new ClientCase("staff_kept_cargo", List.of("26-34"), null, true, ClientBackhaulCases::kept));
		cases.add(new ClientCase("staff_carrier_moves_price", List.of("26-22"), null, true, ClientBackhaulCases::carrierMovesPrice));
		cases.add(new ClientCase("staff_roam_and_auto", List.of("43-1"), "行き先が2か所の品の運び屋を雇う時、行き先の一覧の先頭が「毎回選ぶ（今なら○○）」で、ツールチップに「出かけるたびに、近くの4 か所の市場から…」が出て、それを選んで雇うと雇い人タブに「毎回選ぶ（今は○○）」と出ること（往復ごとに行き先を変えること・ログはサーバーのテストで見ている）",
				true, ClientScreenMoreCases::staffScreens, List.of("43-3", "43-7", "43-9"), "品を決めた運び屋の右パネルに「おまかせ」が文字が切れずに出て、マウスで説明が出て、押すとおまかせになりボタンが消えること（番頭に出ないこと・出かけている時は見ていない）。市場の近くに立つ雇い人に話しかけると交易画面がその雇い人を選んだ「雇い人」タブで開くこと（見た目・ほかの人は見ていない）。商人の手帳の「雇い人」タブにその運び屋が2段（役・品・行き先／＠長い名前の雇った村は「…」で切れる・所持金）で出て、ツールチップに所持金と「お金や品の出し入れ・設定は…」が出て、日本語と英語、854×480 と 1920×1080 の GUI 1〜4 で文字が重ならないこと"));
		cases.add(new ClientCase("staff_accident", List.of("26-10"), null, true, ClientStaffMoreCases::accident,
				List.of("26-6"), "行き先で高く売れない時に運び屋の行が「利益なし」になり、仕入れずに出かけないこと"));
		cases.add(new ClientCase("market_gone_while_open", List.of("2-20"), null, true, ClientWindowCases::marketGone));
		cases.add(new ClientCase("reopen_world_keeps_market",List.of("4-3"), null, true, ClientTradeCases::reopenWorld));
		cases.add(new ClientCase("reopen_world_keeps_town_and_staff", List.of("22-11", "22-40", "23-8", "24-8"), null, true, ClientReopenCases::townAndStaff,
				List.of("26-18"), "運び屋（運送中）と、おまかせの運び屋（2種類の荷と帰り荷、休止中）の所持金・荷（種類ごと）・様子・ログが保存データでも雇い人タブでも同じで、運送中の運び屋が続きから行き先に着くこと（番頭は見ていない）"));
		cases.add(new ClientCase("reopen_world_keeps_crest_and_figures", List.of("62-4"),
				"Lv2 の銀行に掲げた商人の紋（黄地に赤十字・黒枠）が、ワールドを閉じて開き直しても建物の記録とすべての旗に残り、外すと建物の元の旗に戻ること（7つの見た目は looksLevel=2c の画像で見る）",
				true, ClientReopenCases::crestAndFigures, List.of("56-2"),
				"姿を隠した番頭がワールドを開き直しても隠れたままで、立つ場所を決めた番頭は同じ場所に立ち、雇い人タブの表示も同じこと"));
		cases.add(new ClientCase("where_show_lines", List.of("11-2"),
				"where show で、黄（同じ市場の範囲）・赤（新しい市場を作れない範囲）・青（数える範囲）の点がそれぞれの円の上に、地面（いちばん上のブロック＋0.3）に届き、where hide と30秒で止まること（緑の村の範囲は where_show_natural_village で見る。見やすさは画像で確認）",
				true, ClientParticleCases::whereShow));
		cases.add(new ClientCase("construction_effects", List.of("22-24b"),
				"建設中の場所（サーバーで直接作った 7×7 の建物）に、床の高さのオレンジの点が枠の上に、木くず（オークの板）が範囲の中に、工事の音が範囲の中で届き、音の字幕が「工事の音」であること。48 ブロックより離れた時・constructionEffects を OFF にして reload した時・完成した後は届かないこと（見え方と、字幕が画面に出るところは見ていない）",
				true, ClientParticleCases::constructionEffects));
		cases.add(new ClientCase("stall_facing_and_shape", List.of("2-6"),
				"使うキーでプレイヤーの東西南北に置いた交易所が、それぞれプレイヤーの方を向くこと（見た目は画像で確認）", true, ClientTraderCases::stallFacing,
				List.of("2-7"), "交易所が隣のブロックの面を隠さず（透けたり黒くなったりしない）、当たり判定が1ブロックいっぱいでも空でもないこと（形どおりかは画像で確認）"));
		cases.add(new ClientCase("trader_robe_colours", List.of("6-10b"),
				"/summon で出した24人の商人の服の色がばらばら（8色のうち6色以上）で、クライアントにも同じ色が届き、遠くへ行ってチャンクごと保存・読み込みし直しても、リソースの再読み込み（F3+T）の後も色が変わらず、色を変えたテクスチャが残ること（スポーンエッグ・ワールドの入り直し・肌と縁取りの色は見ていない。見た目は画像で確認）",
				true, ClientTraderCases::robeColours));
		cases.add(new ClientCase("trader_name_tag_and_eggs", List.of("6-10"),
				"名札を使うと商人に名前が付き、クライアントにも名前が見えること（村人の形と行商人の服は画像で見る）", true, ClientTraderCases::nameTagAndEggs,
				List.of("6-10b"), "スポーンエッグを地面に使って出した12人の商人の服の色がばらばら（4色以上）で、クライアントにも同じ色が届き、ワールドを閉じて開き直しても色と名札の名前が変わらないこと（肌と縁取りの色は画像で見る）"));
		cases.add(new ClientCase("wallet_picks_up_coins", List.of("7-2"), null, true, ClientMoreCases::walletPickup));
		cases.add(new ClientCase("stake_outlines", List.of("22-36b"),
				"杭を右クリックすると（サーバーでプレイヤーの右クリックを呼ぶ）、チャットに全部の建物が大きさつきで並び、大きさごとに1つ、その大きさの枠（四隅の柱）が、建てられる大きさは緑・建てられない大きさは赤で、杭を正面の真ん中にして届き、30秒で止まること（市場の建物は一時的に外す。杭を置いた時・もう1本置いた時・完成した建物の枠が出ないことは見ていない）",
				true, ClientParticleCases::stakeOutlines, List.of("28-10"), "杭を右クリックすると、噴水広場（11×11）・公園（13×13）もチャットに並び、その枠も緑／赤で届くこと"));
		cases.add(new ClientCase("stake_placed", List.of("22-36b"),
				"杭を置くと（使うキーと同じくサーバーで杭を使う。setPlacedBy）、チャットには何も出ずにすぐ枠が届き、その杭を右クリックすると建物の一覧がチャットに出て、完成した建物（依頼所）は一覧に出ないこと。もう1本置いて右クリックすると「先に置いた杭（先の杭の座標）がある間は、そちらに建ちます」と出ること（杭の右クリックと枠の形・色・30秒は stake_outlines で見る）",
				true, ClientParticleCases::stakePlaced));
		cases.add(new ClientCase("sold_out_and_not_buying", List.of("2-11"), null, true, ClientMoreCases::soldOutAndFull, List.of("2-12"), null));
		cases.add(new ClientCase("debug_tooltip_warehouse_and_consumables", List.of("22-27"), null, true, ClientMoreCases::debugStorageAndConsumables,
				List.of("30-7", "32-2"), null));
		cases.add(new ClientCase("died_with_wallet", List.of("7-6"), null, true, ClientMoreCases::diedWithWallet,
				List.of("7-7"), "財布を持って死んで生き返った後も、銀行タブの残高が変わらないこと（預け入れ・引き出しは bank_tab で見る）"));
		// Screens that only show after days of play, for a person to look at (854x480 GUI 4, Japanese and English)
		cases.add(new ClientCase("picture_stocks", List.of("59-4", "59-8", "59-21"), "30日分の値動きを入れた株の一覧（クライアントで作ったデータ）で、グラフ・▲▼・持ち株・損益が 854×480・GUI 4 の日本語と英語で重ならず、行のツールチップが画面に収まること（見た目は画像）",
				true, ClientPictureCases::stocks));
		cases.add(new ClientCase("picture_bank_buttons", List.of("63-29"), "銀行タブのカードの発行と古い金貨の換金のボタンの文字が、854×480・GUI 4 の日本語と英語で切れずに全部出ること",
				true, ClientPictureCases::bankButtons));
		cases.add(new ClientCase("picture_board_routes", List.of("49-1", "49-2", "63-29"), "掲示板に道標・鉄道・弱まった鉄道の市場と今週の収集家の品（いちばん長い名前）を並べて（クライアントで作ったデータ）、854×480・GUI 4 の日本語と英語で文字が重ならず、ツールチップに交易路の文が出ること（見た目は画像）",
				true, ClientPictureCases::board));
		cases.add(new ClientCase("picture_requests", List.of("49-5", "63-31"), "イベントの依頼と、長い名前のおまけの付いた探検の依頼（受ける前・受けた後・果たした後）を選んだ時に、854×480・GUI 4 の日本語と英語で文字が重ならないこと（読める大きさかは画像）",
				true, ClientPictureCases::requests));
		cases.add(new ClientCase("picture_help", List.of("66-6", "66-7"), "使い方の全部の章が 854×480・GUI 4 の日本語と英語で重ならず、設定で発展と雇い人を OFF にするとその章が出ないこと（ネザーの市場は見ていない）",
				true, ClientPictureCases::help));
		cases.add(new ClientCase("picture_lectern", List.of("40-14"), "書見台の手帳を使うキーで開くと「書見台から取る」が出て、854×480・GUI 4 の日本語と英語で日報のボタンとぶつからず、アドベンチャーではそのボタンが出ないこと（書見台の本の見た目は画像）",
				true, ClientPictureCases::lectern));
		cases.add(new ClientCase("shrunk_screen_slots", List.of("19-5"), "1920×1080 で開いて小さくした交易画面で、見えている所をマウスでクリックすると、松明を売却枠に入れて、インベントリに戻せること",
				true, ClientPictureCases::shrunkSlots));
		cases.add(new ClientCase("picture_work_goal", List.of("64-12"), "6つの作業目標の欄（何も渡していない目標1つと、途中まで渡した Lv3 の目標5つ）と、名前・資材のツールチップが、854×480・GUI 4 の日本語と英語で重ならず、画面に収まること。見た目は画像で見る",
				true, ClientVillagePictureCases::workGoal));
		cases.add(new ClientCase("picture_village_life", List.of("64-1", "64-5"), "仕事・買い物・雨の行がそろった商品のツールチップと、村の特徴（全部の種類）・荷車のタイトルのツールチップ（クライアントで作ったデータ）が、854×480・GUI 4 の日本語と英語で画面に収まり、文が全部出ること",
				true, ClientVillagePictureCases::villageLife));
		cases.add(new ClientCase("picture_stock_events", List.of("59-11", "59-12"), "いちばん長い名前の市場イベント2つ（続いているもの・予告）と買い付けの重なった株のツールチップ（クライアントで作ったデータ）が、854×480・GUI 4 の日本語と英語で画面に収まること",
				true, ClientVillagePictureCases::stockEvents));
		cases.add(new ClientCase("picture_small_items", List.of("58-3", "63-34"), "10枚の番号の宝くじの券・スクラッチ・骨董品12個のツールチップが、854×480・GUI 4 の日本語と英語で画面に収まること。絵は画像で見る",
				true, ClientVillagePictureCases::smallItems));
		cases.add(new ClientCase("picture_notebook_day", List.of("40-11", "40-16"), "手帳の「日ごと」の行のツールチップ（その日のもうかった品）が 854×480・GUI 4 の日本語と英語で画面に収まり、朝の日報がチャットに出ること。日報の見た目は画像で見る",
				true, ClientVillagePictureCases::notebookDay));
		cases.add(new ClientCase("villager_trades_scrolled", List.of("12-15"), "取引が12個ある村人の一覧を、ホイールで下まで動かした時と、キーボードで下の取引を選んだ時に、見えているコインの値段がどれも自分の取引の行の上にあること",
				true, ClientVillagePictureCases::villagerList));
		cases.add(new ClientCase("keyboard_focus_visible", List.of("19-7"), "交易画面のどのタブでも、Tab と矢印キーを72回押しても、選ばれるのは見えている枠とボタンだけで（隠れたタブの部品に移らない）、持ち物の枠にも移れること",
				true, ClientVillagePictureCases::keyboard));
		// Breaks the stall: the last case of the world.
		cases.add(new ClientCase("screen_closes_when_away", List.of("2-16"), null, true, ClientTradeCases::closesWhenAway));
		cases.add(new ClientCase("dedicated_server_one_player", List.of("14-1", "14-5"),
				"専用サーバー（このプロセスの中で起動）に1人で接続し、村に交易所を置いて交易画面を開け、買う・売るが1往復できること。サーバーで clock advance と設定（同じプロセスなので設定は共有）を変えた後に切断すると、設定が自分の設定ファイルの値に、市場の時計のずれが 0 に戻ること（2人と、切断の後に1人用の世界に入るところは見ていない）", false,
				ClientConfigCases::dedicatedServer, List.of("13-2"), null));
		cases.add(new ClientCase("version_mismatch", List.of("14-6"),
				"専用サーバー（このプロセスの中で起動）に、通信の版を1つ上にして答えるクライアントで接続すると、入る前に切断され、切断の画面にサーバーの版とクライアントの版が出ること（本当に別の版の jar で入るところ・Mod が入っていないクライアントは見ていない）", false,
				ClientVersionCases::mismatch));
		// Worlds of their own: after the cases sharing one (which would be closed)
		cases.add(new ClientCase("explorer_real_sites", List.of("68-9", "63-68", "63-72", "63-74"), "普通の世界（決まったシード）で、既定の8つの遺跡を近く（3,000 ブロック）から探すと、見つかった場所に本当にその構造物があり、広さの中にあること、冒険の依頼と地図屋の目的地がどれも市場から 3,000 ブロック以内であること、前に出した場所は、ゲーム本体が地図の印を忘れた後でも避けて別の場所になること、近くに無い種類ばかりの中に近くにある種類を1つ混ぜても、探検の依頼が10日とも出ること（遊びながら探した時の重さは見ていない）",
				false, ClientExplorerCases::realSites));
		cases.add(new ClientCase("rail_normal_world", List.of("73-7"), "決まったシードの普通の世界で、4つの向きに約350ブロックの線路を敷き、3本以上が駅まで届き、届かない時は線路を使わないこと（届いた数・線路の長さ・いちばん遅い tick はログに出る。画像あり）",
				false, ClientRailBuilderCases::normalWorld));
		cases.add(new ClientCase("rail_options_world", List.of("73-15", "73-17", "73-19"), "決まったシードの普通の世界で、木を切る・松明をずらす・山を掘る・高い橋・松明で照らすをすべてオンにして、4つの向きに約350ブロックの線路を敷き、3本以上が駅まで届き、敷いた線路が1つも外れていないこと（要る物の見積もりと使った数はログに出る。画像あり）",
				false, ClientRailBuilderCases::options));
		cases.add(new ClientCase("rail_long_world", List.of("73-11"), "決まったシードの普通の世界で、約1,400ブロック先の駅へ、急な坂を下る所から始まる線路を1本、途中で止まらずに最後まで敷くこと（チェストの材料は足し続ける。見た目は画像で確認）",
				false, ClientRailBuilderCases::longWay));
		cases.add(new ClientCase("picture_normal_world", List.of("65-17", "64-14", "22-54", "22-59"), "決まったシードの普通の世界で、おすすめの場所が水の中でないこと。村の屋台のまわりに木組みの家と作業場の飾りを置けること（場所・手帳の地図・家の外と中・飾りの見た目は画像で見る）",
				false, ClientVillagePictureCases::normalWorld));
		cases.add(new ClientCase("where_show_natural_village", List.of("11-2"),
				"決まったシードの普通の世界で、生成された村の中で where show をすると、緑の点（村の範囲）が村の構造物の枠の辺の上に、地面（いちばん上のブロック＋0.3）に届くこと（見やすさは画像で確認）",
				false, ClientVillageCases::naturalVillage, List.of("6-1", "6-2"),
				"決まったシードの世界で、スポーンの近くの村（最大7つ）のどれかに生成された屋台の建物があり、交易所のまわりに樽・干し草・ランタン・柵があり、建物の床（7×7）の上に草や花が無いこと。交易所の正面が建物の入口に向き、交易所と入口の間に通れないブロックが無く、入口の外に村の道（土の道）があること（村の種類ごとには見ていない。建物が道や家と自然につながって見えるかは画像で確認）"));
		return cases;
	}

	/** The run without Mod Menu and YACL (checklist 1-1). */
	/** The run with Mod Menu but without YACL (checklist 1-6). */
	private static List<ClientCase> modMenuOnlyCases() {
		return List.of(new ClientCase("startup_modmenu_without_yacl", List.of("1-6"), null, false, ClientItemCases::modMenuWithoutYacl));
	}

	/** The run with YACL but without Mod Menu (checklist 1-7). */
	private static List<ClientCase> yaclOnlyCases() {
		return List.of(new ClientCase("startup_yacl_without_modmenu", List.of("1-7"), null, false, ClientConfigCases::yaclWithoutModMenu));
	}

	/** The run with JEI or REI (runClientGameTestJei / Rei, checklist 25-2〜25-8, 30-1). */
	private static List<ClientCase> viewerCases(String viewer) {
		boolean jei = viewer.equals("JEI");
		List<ClientCase> cases = new ArrayList<>();
		cases.add(new ClientCase("viewer_keys", List.of(jei ? "25-2" : "25-7"), jei ? null
				: "REI で、R と U のどちらでも「市場の相場」のページが出て、岩盤には出ないこと（25-2 の分）",
				true, ClientViewerCases::keys, jei ? List.of("25-6") : List.of(), null));
		cases.add(new ClientCase("viewer_page", List.of(jei ? "25-3" : "25-7"),
				jei ? "近い順に5つの市場の名前・方角と距離・買値・売値・在庫、値段が屋台の画面と同じ（評判 300 点の割引）、品不足の市場の名前がオレンジ、行のツールチップに市場名と品不足の注意が出ること（売り切れ・買い取りの上限・何個ずつの取引かの注意は見ていない）"
						: "REI で、25-3 のページの中身（近い順に5つ、屋台と同じ値段、品不足のオレンジとツールチップ）が出ること",
				true, ClientViewerCases::page, List.of(jei ? "25-4" : "25-7"),
				jei ? "ページを開いたまま、屋台の値段をサーバーで動かすと（相場の押しを変える。実際の売買ではない）、数秒で新しい値段になること"
						: "REI で、ページを開いたまま値段が変わると数秒で新しくなること（25-4 の分。サーバーで相場の押しを変える）"));
		cases.add(new ClientCase("viewer_page_none", List.of(jei ? "25-5" : "25-7"), jei
				? "board.radius を 16 にして市場から 40 ブロック離れた所で開くと「近くにこの品を扱う市場はありません…」と出て、ヘッダーの半径が 16 になること（512 ブロックの既定では見ていない）"
				: "REI で、近くに市場が無い時に「近くにこの品を扱う市場はありません…」が出ること（25-5 の分。board.radius を 16 にした）",
				true, ClientViewerCases::none));
		cases.add(new ClientCase("viewer_reload", List.of(jei ? "25-8" : "25-7"), jei ? null
				: "REI で、/aktradeex goods で品を外す・戻す、設定ファイルで品を足して /aktradeex reload すると、ページが消える・出ること（25-8 の分）",
				true, ClientViewerCases::reload));
		cases.add(new ClientCase("viewer_new_goods", List.of("30-1"), viewer + " で、新しい商品（エリトラ・トライデント・ダイヤのツルハシとチェストプレート）に「市場の相場」のページがあり、ページの品が耐久値の減っていない新品であること（アイコンの見た目は画像で見る）",
				true, ClientViewerCases::newGoods));
		return cases;
	}

	/** The pictures of the buildings (runClientGameTestLooks; a person looks at them). */
	private static List<ClientCase> looksCases() {
		return List.of(new ClientCase("building_looks", List.of("22-50", "22-52", "22-53", "22-54", "22-55", "22-56", "28-2", "28-3", "28-4", "28-5", "28-6", "29-2", "29-14"),
				"25種類の建物を7種類の見た目で、完成の時と同じく構造物を置いて、正面の斜め上から撮った画像（175枚、look_<見た目>_<建物>.png）があり、どの建物にも看板があること（材料と形の見た目・扉や窓や屋根の向き・水の張り方は画像で見る。向きは1つ。鐘を鳴らせる・寝られる・村人が来るは見ていない）",
				true, ClientLookCases::buildings));
	}

	/** The run with JourneyMap (runClientGameTestJourneyMap, checklist 20-3, 20-5). */
	private static List<ClientCase> journeyMapCases() {
		return List.of(new ClientCase("journeymap_waypoints", List.of("20-3"), null, true, ClientJourneyMapCases::waypointButtons,
				List.of("20-5"), "JourneyMap がある時、掲示板の市場の一覧の「この市場を登録」で今いる市場の金色の家の形の地点が JourneyMap に追加され（チャットには出ない）、もう一度押しても増えないこと（近くに市場が無い時は JourneyMap なしでだけ見た）"));
	}

	/** The run with Xaero's Minimap and World Map (runClientGameTestXaero, checklist 20-2). */
	private static List<ClientCase> xaeroCases() {
		return List.of(new ClientCase("xaero_share_line", List.of("20-2"), "Xaero's Minimap と World Map を入れて、掲示板の「この市場の座標」を押すと、Xaero's が共有の行を自分のメッセージに変え、その「追加」で Xaero's の地点の追加画面が今いる市場の名前・中心の座標・金色・地上で開き、確定すると地点が1つ増えること。ネザーの市場の共有の行（名前に「-」「_」「:」を含む）ではネザーの地点として名前が変わらずに開くこと（ネザーの行はチャットに直接出した。World Map の地図の上の表示は見ていない）",
				true, ClientXaeroCases::shareLine));
	}

	/** The run with AK Spare Earth (runClientGameTestSpareEarth, checklist 69). */
	private static List<ClientCase> spareEarthCases() {
		return List.of(new ClientCase("spare_earth_expedition", List.of("69-3", "69-4", "69-5", "69-9", "69-10", "69-12", "69-13", "69-17", "69-18", "69-22"), "本物の AK Spare Earth を入れて（必ず遺跡の世代になる設定）：入った所の近くに野営地ができて交易画面が開く、遠征の許可証を使うキーで使うと資源ワールドに入って1枚減り、滞在時間が 90+30 分になる、市場イベント「遺跡の世代」が始まる、"
				+ "受けた遠征の依頼（市場に直接入れた）の試練の間の地図がもらえる、もう1枚で30分延びる、本当の試練の間の中に立つと依頼を果たして発見の報酬200c、"
				+ "戻ると市場の掲示板のニュースになること。もう一度入って保険証を持って死ぬと、市場の依頼タブで無料で全部受け取れ、持たずに死ぬと、離れて読み込まれていない所から回収され、手数料を払って受け取れる（行と右の欄は日本語・英語×3つの大きさではみ出さない）。探検家の行き先に、本当にその世代にある遺跡が「資源ワールドの○○」として出て、選んで雇えること（世代が作り直された後・資源ネザー・歩いて行く所は見ていない）", true, ClientSpareEarthCases::expedition));
	}

	private static List<ClientCase> minimalCases() {
		return List.of(new ClientCase("startup_without_modmenu_yacl", List.of("1-1"), null, false, ClientChecklistTests::startupMinimal),
				new ClientCase("trade_without_modmenu_yacl", List.of("15-3"),
						"Mod Menu・YACL を外した開発用の起動構成（テスト用の Mod は入っている）で、新しいワールドに入って村に交易所を置き、交易画面で1つ買い1つ売れることのみ（配布 jar だけの起動構成では見ていない）",
						true, ClientChecklistTests::tradeMinimal));
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		String variant = System.getProperty("ak.autotest.variant", "");
		setLanguage(context, LANGUAGE);
		// nobody touches the mouse: after 10 minutes the game would draw 10 frames a second, and a test does one tick a frame
		context.runOnClient(client -> client.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED));
		if (Boolean.getBoolean("ak.autotest.shots")) {
			// shots.bat (runClientGameTestShots): only the screenshots for the download page, no checklist results.
			PostScreenshots.run(context);
			backToTitle(context);
			return;
		}
		Session session = new Session(context);
		List<CaseResult> results = new ArrayList<>();
		List<ClientCase> run = switch (variant) {
			case "minimal" -> minimalCases();
			case "modmenu-only" -> modMenuOnlyCases();
			case "yacl-only" -> yaclOnlyCases();
			case "jei" -> viewerCases("JEI");
			case "rei" -> viewerCases("REI");
			case "journeymap" -> journeyMapCases();
			case "xaero" -> xaeroCases();
			case "spareearth" -> spareEarthCases();
			case "looks" -> looksCases();
			default -> filter(cases());
		};
		for (ClientCase c : run) {
			CaseResult.Builder result = new CaseResult.Builder(c.name(), c.checklist(), c.partial());
			CaseResult.Builder also = new CaseResult.Builder(c.name(), c.alsoChecklist(), c.alsoPartial());
			try {
				if (c.world() && session.world == null) openWorld(session);
				if (!c.world() && session.world != null) closeWorld(session);
				if (c.world()) steady(session);
				c.body().run(session, result, also);
				results.add(result.pass());
				if (!c.alsoChecklist().isEmpty()) results.add(also.pass());
			} catch (Throwable t) {
				AutotestReport.LOGGER.error("Case {} failed", c.name(), t);
				if (t instanceof AlsoFailed) {
					// Only the second item failed.
					results.add(result.pass());
					results.add(also.fail(t.getCause()));
				} else {
					results.add(result.fail(t));
					if (!c.alsoChecklist().isEmpty()) results.add(also.fail(t));
				}
			}
			if (session.world != null) {
				context.setScreen(() -> null);
			} else {
				backToTitle(context);
			}
		}
		if (session.world != null) closeWorld(session);
		backToTitle(context);
		AutotestReport.write(variant.isEmpty() ? "client" : "client-" + variant, results);
		long failed = results.stream().filter(r -> !r.ok()).count();
		if (failed > 0) throw new AssertionError(failed + " of " + results.size() + " client checklist results failed (see build/autotest/client-results.json)");
	}

	private static List<ClientCase> filter(List<ClientCase> cases) {
		String only = System.getProperty("ak.autotest.only");
		if (only == null || only.isBlank()) return cases;
		List<String> words = List.of(only.split("[,+]"));
		return cases.stream().filter(c -> words.stream().map(String::trim).filter(w -> !w.isEmpty())
				.anyMatch(w -> c.name().contains(w) || c.checklist().contains(w) || c.alsoChecklist().contains(w))).toList();
	}

	/** Fabric requires every test to end on the title screen with no world open. */
	private static void backToTitle(ClientGameTestContext context) {
		boolean inWorld = context.computeOnClient(client -> client.level != null);
		if (!inWorld && !(context.computeOnClient(client -> client.gui.screen()) instanceof TitleScreen)) {
			context.setScreen(() -> new TitleScreen());
		}
	}

	static void setLanguage(ClientGameTestContext context, String code) {
		if (code.equals(context.computeOnClient(client -> client.getLanguageManager().getSelected()))) return;
		var reload = context.computeOnClient(client -> {
			client.getLanguageManager().setSelected(code);
			client.options.languageCode = code;
			return client.reloadResourcePacks();
		});
		context.waitFor(client -> reload.isDone(), 2400);
		// The loading overlay fades out after the reload and takes the input until it is gone.
		context.waitFor(client -> client.gui.overlay() == null, 2400);
		context.waitTicks(5);
	}

	// ---- the shared world

	private static void openWorld(Session s) {
		ClientGameTestContext context = s.context;
		// The expeditions need structures: the resource worlds of AK Spare Earth take that setting from the world.
		boolean structures = "spareearth".equals(System.getProperty("ak.autotest.variant", ""));
		s.world = context.worldBuilder().adjustSettings(creator -> {
			if (structures) creator.setGenerateStructures(true);
		}).create();
		s.world.getConnection().waitForChunksRender();
		s.world.getServer().runCommand("gamemode survival @a");
		applyTestConfig(s.world.getServer());
		s.stall = villageAndStall(s.world.getServer());
		context.waitTicks(5);
	}

	private static void closeWorld(Session s) {
		s.context.setScreen(() -> null);
		s.world.close();
		s.world = null;
		s.stall = null;
	}

	/** Opens the stall's trade screen with the use key (placing the stall first when no case did yet). */
	static MarketScreen openStall(Session s) {
		ClientGameTestContext context = s.context;
		if (context.computeOnClient(client -> client.gui.screen()) instanceof MarketScreen screen) return screen;
		context.setScreen(() -> null);
		ensureStall(s);
		steady(s);
		context.getInput().lookAt(s.stall);
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitForScreen(MarketScreen.class);
		context.waitTicks(10);
		return (MarketScreen) context.computeOnClient(client -> client.gui.screen());
	}

	private static boolean stallPlaced(Session s) {
		BlockPos target = s.stall;
		return s.world.getServer().computeOnServer(server -> server.overworld().getBlockState(target).is(ModBlocks.MARKET_STALL));
	}

	/** Places the shared stall with the use key (aiming at the ground in front) when no case did yet. */
	static void ensureStall(Session s) {
		if (stallPlaced(s)) return;
		ClientGameTestContext context = s.context;
		context.setScreen(() -> null);
		s.world.getServer().runOnServer(server -> holdStall(player(server)));
		context.getInput().lookAt(s.stall.below());
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		check(stallPlaced(s), "the stall was not placed with the use key at %s", s.stall);
	}

	// ---- cases

	private static void startup(Session s, CaseResult.Builder result) {
		check(FabricLoader.getInstance().isModLoaded("modmenu"), "Mod Menu is not loaded");
		check(FabricLoader.getInstance().isModLoaded("yet_another_config_lib_v3"), "YACL is not loaded");
		s.context.waitForScreen(TitleScreen.class);
		screenshot(s.context, result, "1-2_title");
	}

	/** 1-1: Fabric API only (Mod Menu and YACL left out by Fabric Loader): the title screen comes up. */
	private static void startupMinimal(Session s, CaseResult.Builder result) {
		check(FabricLoader.getInstance().isModLoaded("ak_trade_expansion"), "AK Trade Expansion is not loaded");
		check(!FabricLoader.getInstance().isModLoaded("modmenu"), "Mod Menu is loaded (the run should leave it out)");
		check(!FabricLoader.getInstance().isModLoaded("yet_another_config_lib_v3"), "YACL is loaded (the run should leave it out)");
		s.context.waitForScreen(TitleScreen.class);
		screenshot(s.context, result, "1-1_title_without_modmenu_yacl");
	}

	/** 15-3 (part) without Mod Menu and YACL: into a new world, place a stall, buy one and sell one with the screen's buttons. */
	private static void tradeMinimal(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ensureStall(s);
		s.world.getServer().runOnServer(server -> WalletService.give(player(server), 100_000));
		context.waitTicks(3);
		MarketScreen screen = openStall(s);
		MarketSnapshotS2C snapshot = snapshot(context, screen);
		check(snapshot != null, "the trade screen got no snapshot");
		MarketSnapshotS2C.GoodView buy = snapshot.goods().stream()
				.filter(v -> v.buy() && v.unit() == 1 && v.patch().isEmpty() && !v.special() && v.stock() >= 2)
				.findFirst().orElseThrow(() -> new AssertionError("no good to buy"));
		int had = serverCount(s, buy.goods());
		ClientUtil.buyWithButtons(s, screen, buy.goods(), "1");
		check(serverCount(s, buy.goods()) == had + 1, "buying one %s gave %d items", buy.goods(), serverCount(s, buy.goods()) - had);
		screenshot(context, result, "15-3_bought_without_modmenu_yacl");

		MarketSnapshotS2C.GoodView sell = snapshot(context, screen).goods().stream()
				.filter(v -> v.sell() && v.unit() == 1 && v.patch().isEmpty() && !v.special() && !v.goods().equals(buy.goods())
						&& context.computeOnClient(client -> client.player.getInventory().countItem(itemOf(v))) == 0)
				.findFirst().orElseThrow(() -> new AssertionError("no good to sell"));
		net.minecraft.world.item.Item item = itemOf(sell);
		context.setScreen(() -> null);
		s.world.getServer().runOnServer(server -> giveItems(player(server), item, 1));
		check(waitClient(context, client -> client.player.getInventory().countItem(item) == 1, 40), "the item to sell did not reach the client");
		screen = openStall(s);
		putInSellSlot(context, screen, item);
		context.waitTicks(3);
		long money = serverMoney(s);
		context.clickScreenButton("screen.ak_trade_expansion.confirm.sell");
		long after = money;
		for (int i = 0; i < 40 && after == money; i++) {
			context.waitTick();
			after = serverMoney(s);
		}
		check(after > money, "selling one %s paid nothing", sell.goods());
		check(serverCount(s, sell.goods()) == 0, "the sold %s is still in the inventory", sell.goods());
	}

	private static final List<String> CONFIG_TABS = List.of("currency", "price", "goods", "recovery", "distance", "market", "wallet",
			"notebook", "bank", "trade", "other", "village", "reputation", "development", "staff", "client");

	private static void configScreen(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		context.setScreen(() -> ConfigScreen.create(new TitleScreen()));
		context.waitTicks(5);
		Screen screen = context.computeOnClient(client -> client.gui.screen());
		check(screen != null && !(screen instanceof TitleScreen), "the config screen did not open (%s)", screen);
		// YACL's tabs are a TabNavigationBar, not buttons: select each tab through it.
		List<String> titles = context.computeOnClient(client -> tabTitles(tabBar(client.gui.screen())));
		List<String> expected = CONFIG_TABS.stream().map(t -> Component.translatable("config.ak_trade_expansion.category." + t).getString()).toList();
		List<String> missing = expected.stream().filter(t -> !titles.contains(t)).toList();
		check(missing.isEmpty(), "config tabs not found: %s (tabs: %s)", missing, titles);
		for (int i = 0; i < titles.size(); i++) {
			int index = i;
			context.runOnClient(client -> tabBar(client.gui.screen()).selectTab(index, false));
			context.waitTicks(3);
			screenshot(context, result, String.format("1-3_config_%02d", i + 1));
		}
	}

	private static net.minecraft.client.gui.components.tabs.TabNavigationBar tabBar(Screen screen) {
		return screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.tabs.TabNavigationBar)
				.map(c -> (net.minecraft.client.gui.components.tabs.TabNavigationBar) c).findFirst()
				.orElseThrow(() -> new AssertionError("the config screen has no tab bar"));
	}

	private static void stallScreen(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		BlockPos target = s.stall;
		// Place it with the use key, aiming at the ground in front.
		context.getInput().lookAt(target.below());
		context.waitTicks(2);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(5);
		check(stallPlaced(s), "the stall was not placed with the use key at %s", target);
		String name = s.world.getServer().computeOnServer(server -> {
			Market market = MarketRegistry.get(server).nearestWithin(server.overworld().dimension(), target, 64);
			return market == null ? null : MarketNames.name(market).getString();
		});
		check(name != null, "placing the stall founded no market");
		// Open it with the use key.
		openStall(s);
		String title = context.computeOnClient(client -> client.gui.screen().getTitle().getString());
		check(title.contains(name), "the screen title \"%s\" does not show the market name \"%s\"", title, name);
		mouseAway(context);
		screenshot(context, result, "2-8_trade_screen");
	}

	/**
	 * 2-9 / 2-10 / 3-10 with the screen's own buttons: the quantity buttons change the total, 16 and 64 show the bulk
	 * discount, and "buy" takes exactly the shown total (the server refuses any other total: trade.priceTolerance 0).
	 */
	private static void buyWithButtons(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ensureStall(s);
		s.world.getServer().runOnServer(server -> WalletService.give(player(server), 1_000_000));
		context.waitTicks(3);
		MarketScreen screen = openStall(s);
		context.clickScreenButton("screen.ak_trade_expansion.tab.buy");
		context.waitTicks(2);
		// The most expensive good with stock for 1 + 16 + 64 (cheap goods hide the bulk discount in rounding).
		MarketSnapshotS2C snapshot = snapshot(context, screen);
		Identifier good = snapshot.goods().stream()
				.filter(v -> v.buy() && v.unit() == 1 && v.stock() >= 82 && v.patch().isEmpty())
				.max(Comparator.comparingDouble(v -> v.params().basePrice()))
				.orElseThrow(() -> new AssertionError("no good with stock for 81")).goods();
		context.runOnClient(client -> {
			set(screen, "selected", good);
			call(screen, "updateButtons");
		});
		String bulkLabel = Language.getInstance().getOrDefault("screen.ak_trade_expansion.bulk_discount").split("%s")[0];
		long previous = -1;
		for (int qty : new int[] {1, 16, 64}) {
			switch (qty) {
				case 1 -> clickWidget(context, "1");
				case 16 -> {
					clickWidget(context, "8");
					for (int i = 0; i < 8; i++) clickWidget(context, "+");
				}
				default -> clickWidget(context, "64");
			}
			mouseAway(context);
			int shownQty = context.computeOnClient(client -> (Integer) get(screen, "quantity"));
			check(shownQty == qty, "the quantity buttons set %d instead of %d", shownQty, qty);
			long shown = context.computeOnClient(client -> (Long) call(screen, "previewTotal", view(context, screen, good), qty));
			check(shown > previous, "the total did not grow with the quantity (%d -> %d at %d)", previous, shown, qty);
			previous = shown;
			List<TextRecorder.Text> texts = TextRecorder.capture(context);
			boolean discountShown = texts.stream().anyMatch(t -> t.text().startsWith(bulkLabel));
			check(discountShown == (qty >= 16), "the bulk discount line is %s at %d (texts: %s)", discountShown ? "shown" : "missing", qty, strings(texts));
			if (qty == 64) screenshot(context, result, "3-10_bulk_64");
			long before = serverMoney(s);
			int itemsBefore = serverCount(s, good);
			// Read again: the price recovers with time, and the screenshot above took some.
			shown = context.computeOnClient(client -> (Long) call(screen, "previewTotal", view(context, screen, good), qty));
			context.clickScreenButton("screen.ak_trade_expansion.confirm.buy");
			long after = before;
			for (int i = 0; i < 40 && after == before; i++) {
				context.waitTick();
				after = serverMoney(s);
			}
			check(before - after == shown, "buying %d took %dc, the screen showed %dc", qty, before - after, shown);
			int got = serverCount(s, good) - itemsBefore;
			check(got == qty, "buying %d gave %d items", qty, got);
			context.waitTicks(3); // the new snapshot
		}
	}

	/**
	 * 13-10: {@code /aktradeex clock advance} while the trade screen is open. The client gets the new clock offset and a
	 * fresh snapshot, and the time left of the selected request shrinks by the advanced time at once.
	 */
	private static void clockAdvance(Session s, CaseResult.Builder result) {
		ClientGameTestContext context = s.context;
		ensureStall(s);
		MarketScreen screen = openStall(s);
		context.clickScreenButton("screen.ak_trade_expansion.tab.quest");
		context.waitTicks(2);
		MarketSnapshotS2C before = snapshot(context, screen);
		// The request with the most time left (a request lasts quest.durationDays, 3 days by default).
		MarketSnapshotS2C.RequestView request = before.requests().stream()
				.max(Comparator.comparingLong(r -> r.request().deadline()))
				.orElseThrow(() -> new AssertionError("the market has no request"));
		context.runOnClient(client -> {
			set(screen, "selectedRequest", request.request().id());
			call(screen, "updateButtons");
		});
		mouseAway(context);
		long left0 = timeLeft(context);
		check(left0 > 15, "the request has only %d minutes left", left0);

		s.world.getServer().runCommand("aktradeex clock advance 0.5"); // = 10 minutes of the time left
		MarketSnapshotS2C after = newSnapshot(context, screen, before);
		check(after.gameTime() - before.gameTime() >= PriceModel.TICKS_PER_DAY / 2, "the snapshot's market time moved by %d ticks",
				after.gameTime() - before.gameTime());
		long serverOffset = s.world.getServer().computeOnServer(server -> MarketRegistry.get(server).clockOffset());
		long clientOffset = context.computeOnClient(client -> MarketClock.offset(client.level));
		check(clientOffset == serverOffset, "the client's clock offset is %d, the server's %d", clientOffset, serverOffset);
		context.waitTicks(2);
		long left1 = timeLeft(context);
		check(left0 - left1 >= 9 && left0 - left1 <= 11, "the time left went %d -> %d minutes (expected 10 less)", left0, left1);
		screenshot(context, result, "13-10_quest_after_clock_advance");
	}

	/** Minutes of "残り約%s分" on the screen. */
	private static long timeLeft(ClientGameTestContext context) {
		String[] parts = Language.getInstance().getOrDefault("screen.ak_trade_expansion.quest.time_left").split("%s", -1);
		List<TextRecorder.Text> texts = TextRecorder.capture(context);
		for (TextRecorder.Text t : texts) {
			String text = t.text();
			if (text.startsWith(parts[0]) && text.endsWith(parts[1])) {
				String number = text.substring(parts[0].length(), text.length() - parts[1].length()).replace(",", "").trim();
				if (number.matches("\\d+")) return Long.parseLong(number);
			}
		}
		throw new AssertionError("no time left on the screen (texts: " + strings(texts) + ")");
	}

	/** Window sizes and GUI scales (0 = auto, the largest that fits) the layout is checked at. */
	private static final int[][] SIZES = {{854, 480, 0}, {854, 480, 1}, {1920, 1080, 1}, {1920, 1080, 2}, {1920, 1080, 3}, {1920, 1080, 0}};

	/**
	 * Every tab of the trade screen, at every size: no texts on top of each other, none outside the screen or panel.
	 * The board is checked again with a market selected (the second market of {@link ClientTradeCases#placementHint}),
	 * the requests with a request and a transport request selected, the development tab with a building selected, and
	 * the sell tab with the "sell all" box open. The player carries a bank card: the payment button shows on the tabs.
	 */
	private static void layout(Session s, CaseResult.Builder result, String language) {
		ClientGameTestContext context = s.context;
		ensureStall(s);
		// Goods to sell, for the "sell all" box.
		MarketScreen first = openStall(s);
		MarketSnapshotS2C snapshot = snapshot(context, first);
		List<MarketSnapshotS2C.GoodView> sellable = snapshot.goods().stream().filter(v -> v.sell() && v.unit() == 1 && v.patch().isEmpty()).limit(4).toList();
		context.setScreen(() -> null);
		s.world.getServer().runOnServer(server -> sellable.forEach(v -> giveItems(player(server), itemOf(v), 8)));
		ClientBankQuestCases.giveCard(s);
		int transport = ClientBankQuestCases.addTransport(s, null);
		context.waitTicks(3);
		setLanguage(context, language);
		openStall(s);
		List<String> problems = new ArrayList<>();
		boolean[] seen = new boolean[5]; // board market, request, sell all, transport, building
		try {
			for (int[] size : SIZES) {
				context.getInput().resizeWindow(size[0], size[1]);
				context.runOnClient(client -> {
					client.options.guiScale().set(size[2]);
					client.resizeGui();
				});
				context.waitTicks(3);
				List<String> tabs = context.computeOnClient(client -> visibleTabs(client.gui.screen()));
				check(!tabs.isEmpty(), "no tab buttons on the trade screen");
				for (String tab : tabs) {
					context.clickScreenButton(tab);
					String where = String.format("%s %dx%d GUI %s %s", language, size[0], size[1], size[2] == 0 ? "auto" : size[2],
							tab.substring(tab.lastIndexOf('.') + 1));
					// Japanese at the first size: every tab, for a person to look at; otherwise the first problem of a size.
					boolean everyTab = language.equals(LANGUAGE) && size == SIZES[0];
					checkLayout(context, result, where, everyTab, problems, null);
					MarketScreen screen = screen(context);
					switch (tab.substring(tab.lastIndexOf('.') + 1)) {
						case "board" -> {
							BoardS2C board = context.computeOnClient(client -> (BoardS2C) get(screen, "board"));
							if (board != null) {
								for (String view : List.of("AUCTIONS", "NEWS", "MARKETS")) { // v2.31
									ClientDisplayCases.boardView(context, screen, view);
									if (!view.equals("MARKETS")) checkLayout(context, result, where + "(" + view + ")", everyTab, problems, null);
								}
							}
							if (board != null && !board.markets().isEmpty()) {
								setOnScreen(context, screen, "boardMarket", board.markets().getFirst().id());
								checkLayout(context, result, where + "(market)", everyTab, problems, null);
								setOnScreen(context, screen, "boardMarket", -1L);
								seen[0] = true;
							}
						}
						case "quest" -> {
							MarketSnapshotS2C now = snapshot(context, screen);
							var plain = now.requests().stream().filter(r -> r.transport().isEmpty()).findFirst();
							if (plain.isPresent()) {
								setOnScreen(context, screen, "selectedRequest", plain.get().request().id());
								checkLayout(context, result, where + "(request)", everyTab, problems, null);
								seen[1] = true;
							}
							if (now.requests().stream().anyMatch(r -> r.request().id() == transport)) {
								setOnScreen(context, screen, "selectedRequest", transport);
								checkLayout(context, result, where + "(transport)", everyTab, problems, null);
								seen[3] = true;
							}
							setOnScreen(context, screen, "selectedRequest", -1);
						}
						case "town" -> {
							MarketSnapshotS2C now = snapshot(context, screen);
							if (!now.development().facilities().isEmpty()) {
								setOnScreen(context, screen, "selectedFacility", now.development().facilities().getLast().id());
								checkLayout(context, result, where + "(building)", everyTab, problems, null);
								setOnScreen(context, screen, "selectedFacility", null);
								seen[4] = true;
							}
						}
						case "sell" -> {
							clickVisibleButton(context, "screen.ak_trade_expansion.sell_all");
							context.waitTicks(2);
							int[] box = context.computeOnClient(client -> {
								int x = leftPos(screen) + constant(MarketScreen.class, "SELL_ALL_X");
								int y = topPos(screen) + constant(MarketScreen.class, "SELL_ALL_Y");
								return new int[] {x, y, x + (Integer) get(screen, "sellAllW"), y + (Integer) get(screen, "sellAllH")};
							});
							check(context.computeOnClient(client -> (Boolean) get(screen, "sellAllOpen")), "the \"sell all\" box did not open");
							checkLayout(context, result, where + "(sell all)", everyTab, problems, box);
							context.clickScreenButton("gui.cancel");
							context.waitTicks(2);
							seen[2] = true;
						}
						default -> {
						}
					}
				}
			}
		} finally {
			context.getInput().resizeWindow(854, 480);
			context.runOnClient(client -> {
				client.options.guiScale().set(0);
				client.resizeGui();
			});
			setLanguage(context, LANGUAGE);
			context.setScreen(() -> null);
			ClientBankQuestCases.takeCards(s);
			s.world.getServer().runOnServer(server -> {
				Market market = market(server, s.stall);
				market.requests().removeIf(r -> r.id() == transport);
				MarketRegistry.get(server).setDirty();
			});
		}
		problems.forEach(p -> AutotestReport.LOGGER.info("LAYOUT {}", p));
		check(problems.isEmpty(), "%d layout problems, e.g. %s", problems.size(), String.join(" | ", problems.subList(0, Math.min(8, problems.size()))));
		check(seen[0], "the board listed no other market to select (the case placement_hint founds one)");
		check(seen[1], "the market has no request to select");
		check(seen[2], "the sell tab was not checked with the \"sell all\" box");
		check(seen[3], "the transport request was not listed");
		check(seen[4], "the development tab listed no building");
	}

	private static void setOnScreen(ClientGameTestContext context, MarketScreen screen, String field, Object value) {
		context.runOnClient(client -> {
			set(screen, field, value);
			set(screen, "scroll", 0);
			call(screen, "updateButtons");
		});
	}

	/**
	 * Checks the texts of the screen as it is now. {@code box}: the "sell all" box drawn over the list (x0, y0, x1,
	 * y1): the list texts under it are left out.
	 */
	static void checkLayout(ClientGameTestContext context, CaseResult.Builder result, String where, boolean screenshotAlways,
			List<String> problems, int[] box) {
		mouseAway(context);
		// Toasts (advancements) slide in from outside the screen: not part of the screen's layout.
		context.runOnClient(client -> client.gui.toastManager().clear());
		context.waitTicks(4);
		List<TextRecorder.Text> all = TextRecorder.capture(context);
		List<TextRecorder.Text> texts = box == null ? all
				: all.stream().filter(t -> t.afterMark() || !t.inside(box[0], box[1], box[2], box[3])).toList();
		List<String> found = context.computeOnClient(client -> layoutProblems(client, where, texts, panel(client.gui.screen())));
		String size = where.substring(0, where.lastIndexOf(' '));
		if (screenshotAlways || !found.isEmpty() && problems.stream().noneMatch(p -> p.startsWith(size))) {
			screenshot(context, result, "layout_" + where);
		}
		problems.addAll(found);
	}

	static List<String> visibleTabs(Screen screen) {
		List<String> keys = new ArrayList<>();
		for (var child : screen.children()) {
			if (child instanceof AbstractWidget w && w.isVisible() && w.getMessage().getContents() instanceof TranslatableContents t
					&& t.getKey().startsWith("screen.ak_trade_expansion.tab.")) {
				keys.add(t.getKey());
			}
		}
		return keys;
	}

	/**
	 * The layout problems of the texts of the screen open now (on the client thread): {@link LayoutCheck#check} and
	 * the texts under a widget ({@link LayoutCheck#underWidgets}).
	 */
	static List<String> layoutProblems(net.minecraft.client.Minecraft client, String where, List<TextRecorder.Text> texts, LayoutCheck.Panel panel) {
		List<String> p = new ArrayList<>(LayoutCheck.check(where, texts,
				client.getWindow().getGuiScaledWidth(), client.getWindow().getGuiScaledHeight(), panel));
		if (client.gui.screen() != null) p.addAll(LayoutCheck.underWidgets(where, texts, widgets(client.gui.screen())));
		return p;
	}

	/**
	 * The visible widgets of the screen with their labels. A widget that holds others (a list, a tab bar) is not one:
	 * the widgets in it are. An edit box's label is its value too.
	 */
	static List<LayoutCheck.Widget> widgets(Screen screen) {
		List<LayoutCheck.Widget> widgets = new ArrayList<>();
		addWidgets(screen.children(), widgets);
		return widgets;
	}

	private static void addWidgets(List<? extends net.minecraft.client.gui.components.events.GuiEventListener> children, List<LayoutCheck.Widget> widgets) {
		for (var child : children) {
			if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler holder) {
				if (!(child instanceof AbstractWidget w) || w.isVisible()) addWidgets(holder.children(), widgets);
			} else if (child instanceof AbstractWidget w && w.isVisible() && w.getWidth() > 0 && w.getHeight() > 0) {
				String label = w.getMessage().getString();
				if (w instanceof net.minecraft.client.gui.components.EditBox box) label = box.getValue() + " " + label;
				widgets.add(new LayoutCheck.Widget(w.getX(), w.getY(), w.getX() + w.getWidth(), w.getY() + w.getHeight(), label));
			}
		}
	}

	static LayoutCheck.Panel panel(Screen screen) {
		if (!(screen instanceof AbstractContainerScreen<?> c)) return null;
		int left = leftPos(c);
		int top = topPos(c);
		int w = (Integer) get(c, AbstractContainerScreen.class, "imageWidth");
		int h = (Integer) get(c, AbstractContainerScreen.class, "imageHeight");
		return new LayoutCheck.Panel(left, top, left + w, top + h);
	}

}
