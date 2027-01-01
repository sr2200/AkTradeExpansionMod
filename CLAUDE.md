# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 概要

Minecraft Java Edition 26.4.1 向けの Fabric Mod「AK Trade Expansion」（Mod ID `ak_trade_expansion`、パッケージ `com.akf.tradeexpansion`）。コインと屋台で取引する、相場が動く経済を追加する。Java 25、Fabric Loader 0.20.1、Fabric API。Minecraft 26.4.1 は難読化されていないので Mixin の refmap は無い（`-proc:none`）。

Gradle プロジェクトは `Source/TradeExpansion/` にある。リポジトリ直下には文書だけがある。

**ユーザーへの返答は必ず日本語で書く**（ユーザーは英語が読めない）。

## コマンド（`Source/TradeExpansion/` で実行）

| コマンド | 内容 |
|---|---|
| `build.bat` | 普段のビルド。`gradlew build`（テスト＋jar）を実行する。版は上げない（開発中の版が自動で付く。下の「版の付け方」）。`build.bat gametest` ならサーバーのゲーム内自動テスト（画面なし、約1分）も実行してチェックリストに記録する |
| `release.bat patch` / `minor` / `major` | 公開用。版を上げ（下の「版の付け方」）、`docs/release/CHANGES.md`・`CHANGES-short.md` の「未リリース」を版と日付にし、jar と `build/distributions/AKTradeExpansion-<版>.zip` を作る（`-Prelease`）。`release.bat nobump` は版を上げずに作り直す。続けて投稿ページの下書き（`docs/release/post-draft.md` のバージョンと商品・建物・進捗の数、`tools/release/postdraft.js`）、投稿用のスクリーンショット（`shots.bat`）も作り直す（ゲームのウィンドウが数分開く）。**ユーザーに確認してから実行する** |
| `shots.bat` | 投稿ページ用のスクリーンショット7枚（村の全景・村の屋台と商人・交易画面・掲示板・博物館・競り・自分の商会、1920×1080）を `docs/release/Screenshot/auto/` に撮る（`runClientGameTestShots`、テストの `PostScreenshots`。決まったシードの普通の世界で村を探して撮る。ゲームのウィンドウが約5分開く、操作しない）。`release.bat` が呼ぶ |
| `node tools/playlog/playlog.js` | ユーザーが本当に遊んだゲーム（Prism Launcher でこの Mod を入れて最後に遊んだもの）のログと保存データを読み、機能ごとの集計を `build/playlog/report.md` に書く（読むだけ。遊んでいる最中でもよい）。「遊んだ記録を見て」と頼まれたら `docs/release/playlog.md` の手順で判定する |
| `wiki.bat` | README（使い方）と商品一覧・設定値一覧（`docs/goods-list.md`・`docs/config.md`）と設計書2つを GitHub の Wiki に写す。Wiki のリポジトリを `build/wiki` に clone（あれば pull）し、`tools/wiki/genwiki.js` で章ごとのページ（`Home`・`_Sidebar` と、README の `遊び方` と設計書の `2. 推奨仕様` は `###` ごと）に作り直して commit と push をする。`wiki.bat nopush` なら push しない。**push するので、ユーザーに確認してから実行する** |
| `./gradlew test` | 単体テストだけ実行（ゲームは起動しない） |
| `./gradlew test --tests com.akf.tradeexpansion.core.PriceModelTest` | 1クラスだけ実行 |
| `./gradlew runClient` / `runServer` | 開発用のクライアント／サーバー（ユーザーが操作するもの） |
| `autotest.bat` | ゲーム内の自動テスト（サーバー → クライアント → 他の Mod を外したクライアント3つ：Mod Menu・YACL なし、Mod Menu だけ、YACL だけ → JEI・REI・JourneyMap・Xaero's Minimap（World Map も）をそれぞれ足したクライアント4つ）を実行し、結果を `docs/release/ingame-checklist.md` と `autotest-report.md` に書き込む。`autotest.bat server` / `client` / `minimal`（Mod Menu・YACL なし）/ `variants`（外したもの3つ）/ `mods`（JEI・REI・JourneyMap・Xaero's）でそれだけ。`autotest.bat looks` は建物25種類×見た目7種類の画像（175枚、人が見る）を撮る（全体の実行には入らない）。クライアントはゲームのウィンドウが開く（数分、操作しない）。`-Pautotest.only=2-10+stall` で項目番号かテスト名で絞る。クライアントは既定で OpenGL で動く（Vulkan だと、Fabric API 0.170.1 より前のテスト用 API の不具合で、ウィンドウを大きくすると落ちる。`-Pautotest.graphics=vulkan` で Vulkan） |

- Git Bash（Bash ツール）から .bat を実行するときは、フルパスで `cmd` に渡す（`build.bat` とだけ書くと中の `gradlew.bat` が見つからず失敗する）。例：`Source/TradeExpansion` で `cmd //c "$(cygpath -w "$PWD/build.bat") --offline -q"`。`gradlew` を直接使うときも同じ形（`cmd //c "$(cygpath -w "$PWD/gradlew.bat") test --offline -q"`）。
- 版の付け方（2026-12-04 に変えた。テンプレート `../_ModTemplate` と同じ）：
  - 版は `大.中.小+Minecraft の版`（例 `0.5.0+26.4.1`）。`+` から後ろは版の比べ方に使われない
  - 小は直しだけ（`release.bat patch`）、中は機能を足した・変えた（`release.bat minor`）、大はワールド・設定・データパックの形や API が変わる（`release.bat major`）。`0.x` はベータ版で、`1.0.0` にする時はユーザーが決める
  - `gradle.properties` の `version` は**最後に公開した版**。変えるのは `release.bat`（`tools/version/bump.ps1`）だけ。手で書きかえない
  - 開発中のビルドは `build.gradle` が自動で `<次の小の版>-dev.<タグ v<版> からのコミット数>+26.4.1` にする（例 `0.4.1-dev.3+26.4.1`）。公開用は `-Prelease` を付ける（`release.bat` が付ける）
  - 公開したら、コミットしてからタグ `v<版>`（例 `v0.5.0`。Minecraft の版は付けない）を付けて push する（ユーザーに確認してから）
  - GitHub の Release には、配布 zip と一緒に API の jar `build/libs/ak_trade_expansion-<版>-api.jar` も付ける（`gh release upload v<版> build/libs/ak_trade_expansion-<版>-api.jar`）。AK Garden Breeding の GitHub Actions（release.yml）が、ここから API を落としてビルドする（2026-12-12。v0.5.0 には後から付けた）
  - `gradlew publishToMavenLocal` で出す API の版も同じ形になる。Garden Breeding などに使わせる時は `gradlew publishToMavenLocal -Prelease`（`0.4.1+26.4.1` のような形）にし、使う側の版の指定もそれに合わせる
- Gradle は JDK 25 で動かす。JDK の場所はリポジトリではなく、ユーザーの `~/.gradle/gradle.properties` の `org.gradle.java.home` に書く（PC ごとに違うため。2026-12-17 に `gradle.properties` から移した）。
- OneDrive の同期フォルダで `Failed to clean up stale outputs` が出たら `build` フォルダを消して再実行する。
- 商品一覧 `docs/goods-list.md`（README からリンク）は生成物。商品データを変えたら、リポジトリ直下で `node Source/TradeExpansion/tools/docs/goodslist.js .` を実行して作り直す。遺物の商品（72種の `goods/*.json`・商品グループ・品のタグ `relics`）は `tools/relics/genrelics.js`（表を直して `Source/TradeExpansion` で実行し、続けて商品一覧も作り直す）、村の屋台の構造物 NBT は `tools/structures/genstall.js`、村の発展の建物の NBT は `tools/structures/genfacility.js`、進捗の JSON と言語ファイルの訳は `tools/advancements/genadv.js`（表を直して `Source/TradeExpansion` で実行）、Mod のアイコンは `tools/icon/genicon.js`、荷箱のテクスチャは `tools/icon/gencrate.js`、商人の手帳のテクスチャは `tools/icon/gennotebook.js`、遠征の許可証のテクスチャは `tools/icon/genexpedition.js`、遠征の保険証のテクスチャは `tools/icon/geninsurance.js`、古い金貨・骨董品・宝くじ・開拓の許可状・名産品・送り状のテクスチャは `tools/icon/` の `genancientcoin.js`・`genantiques.js`・`genlottery.js`・`genpermit.js`・`genspecialty.js`・`genwaybill.js`、店の棚のテクスチャは `tools/icon/genshopshelf.js`（出力先に `textures/block` のフォルダを渡す）、公開ページ用のサムネイル（バージョンを入れていないので、リリースごとには作り直さない。見た目や機能の紹介を変えた時だけ）は `tools/thumbnail/genthumb.ps1` で生成する（pwsh で実行する。Windows PowerShell 5 では日本語が化ける）。
- .bat ファイルは CRLF で保存する。バックスラッシュを含むスクリプトをシェルのヒアドキュメントで書くと崩れることがあるので、ファイルに書いてから実行する。

## アーキテクチャ

- **ソースセットの分割**（`splitEnvironmentSourceSets`）：`src/main` はサーバーとクライアントの共通コード、`src/client` はクライアント専用コード（画面、描画、JourneyMap／JEI／REI／Mod Menu／YACL の連携）。`src/main` からクライアントのクラスを参照してはいけない。YACL・Mod Menu・JourneyMap・JEI・REI は compileOnly の任意依存。連携先の型は `client/compat/<mod>/` だけで使い、その Mod の entrypoint（`fabric.mod.json`）から読み込ませる（入っていない時はクラスが読み込まれない）。
- **`core/` は Minecraft に依存しない純粋な計算**（価格モデル、距離による減衰、コイン、利息、評判、依頼、市場レベル、商品の抽選）。単体テストはほぼここに対するもの（`src/test`）。新しい計算式はまずここに置いてテストを書く。
- **サーバーが正、クライアントはプレビュー**：取引の成否と状態の変更はすべてサーバーで行う。`MarketSnapshotS2C` は価格そのものではなく計算に使うパラメータ（B・τ・X・S など）を送り、クライアントは同じ `PriceModel` で価格と時間による回復を計算して表示する。確定時にサーバーが計算し直し、期待額と違えば `PRICE_CHANGED` を返す。そのため価格の式を変えるときは、サーバーとクライアントの両方の挙動に影響する。スナップショットは見ている人ごとに作る（評判の効果が入るため）。
- **パケット**は `network/` にまとめ、`ModPayloads` で登録する（C2S は要求、S2C は結果・スナップショット）。受け取った処理で、画面の市場 ID、屋台までの距離、数量の範囲を必ず検証する（市場が消えた・画面の市場か・距離・クリエイティブの4つは `MarketMenu.access` にまとめてある）。一覧は設計書 F-2。パケットの形（項目・順・enum の値）を変えた・足した・消した時は `VersionCheck.PROTOCOL` を1つ上げる（入る時にサーバーとクライアントで比べ、違えば両方の版を出して断る。1.0 から）。
- **保存**：`SavedData` は12個。`ak_trade_expansion:markets`（`MarketRegistry`：全次元の市場、商品の状態、依頼、品不足、市場名）、`ak_trade_expansion:bank`（`bank/BankAccounts`：口座）、`ak_trade_expansion:ledger`（`notebook/Ledger`：プレイヤーごとの商人の手帳の帳簿・価格メモ）、`ak_trade_expansion:starting_money`（`currency/StartingMoney`：初めの所持金を渡した人）、`ak_trade_expansion:lottery`（`lottery/LotteryData`）、`ak_trade_expansion:stocks`（`stocks/StockData`）、`ak_trade_expansion:companies`（`company/CompanyData`：自分の商会）、`ak_trade_expansion:surveys`（`adventure/SurveyData`：売った地図の土地）、`ak_trade_expansion:expeditions`（`adventure/ExpeditionData`：資源ワールドの世代ごとの発見）、`ak_trade_expansion:recoveries`（`adventure/RecoveryData`：資源ワールドの落とし物と、預かっている品物）、`ak_trade_expansion:adventure_targets`（`adventure/TargetData`：冒険の依頼と買った地図が指した場所。30日は避ける）、`ak_trade_expansion:rail_works`（`railway/RailWorks`：線路の杭と、駅が引いている線路）。Codec の保存項目名は snake_case。新しく足す項目は省略可能にし、無いときは既定値にして互換を保つ（`schema_version` は簡単には上げない）。1.0 で保存の形はこのまま固めた（項目を消したり名前・意味を変えたりしない。設計書 F-1）。財布の残高はアイテムのデータコンポーネントに持つ。
- **他 Mod 向けの API**（`api/`、設計書 S章）：1.0 からパッケージ `api` の公開のものはすべて約束する。1.x の間は消したり引数・意味を変えたりしない（足すのはよく、`@since` を書く）。変えるなら大の版上げ。
- **相場は遅延評価**：時間による回復は、市場に触れたときに経過時間からまとめて計算する。市場の時計は設定 `recovery.clock`（`MarketClock`）による。
- **市場**：半径64ブロック以内の交易所は1つの市場になる。新しい市場の作成条件は `SettlementRule` と `MarketFactory`、相場の波及は `Propagation`。
- **データ駆動**：商品の定義と市場プロファイル（条件、抽選プール、価格倍率）、商品グループ・商会・建物・雨で安くなる品（`rain_goods`、設計書 U章）・市場イベント（`market_event`、設計書 V章）は `src/main/resources/data/ak_trade_expansion/ak_trade_expansion/{goods,market_profile}/` のデータパック。読み込みは `data/`。同梱データの読み込みは `BundledDataTest` で検証する。
- **AK Spare Earth との連携**（設計書 AB-22）：`compat/sparearth/`（サーバー側なので `src/main`）。相手の API（`com.akf.sparearth.api`）を使うのは `SpareEarthBridge` だけで、Mod がある時だけリフレクションで読み込む。ほかからは `Expeditions` を通す。コンパイルには `Source/TradeExpansion/libs/ak_spare_earth-api.jar` を使う（コミットしてある。相手の API が変わったら、相手の `build/libs/ak_spare_earth-<版>-api.jar` をこの名前で写す）。本物を入れたクライアントのテストは `autotest.bat spareearth`（隣の `../AkSpareEarthMod` を先にビルドする。全体の実行には入らない）。
- **設定**：`config/ak_trade_expansion.json`（`config/`）。設定画面はよく使う設定だけを先に出す（設計書 G-3）。設定を足したら、よく使うものかを決めて `config/SettingGuide` の `BASIC` に入れ（`docs/config.md` には ★）、入れない時も見出し（`section`）に入るかを見る（`SettingGuideTest` が調べる）。表示に必要な値は `ConfigSyncS2C` でクライアントに同期する。設定を足したら `TradeExpansionConfig`（Codec）と `ConfigValidator`（範囲の補正）に加えて、設定値一覧 `docs/config.md`（README の「設定」には書き方だけを置く）、設計書 G章、YACL の画面（`src/client/.../config`）、言語ファイルも合わせて直す。
- **言語ファイル**：`assets/ak_trade_expansion/lang/` の `ja_jp.json` と `en_us.json` の両方に同じキーを足す。
- **ゲーム内の自動テスト**（`src/gametest`、別の Mod `ak_trade_expansion_test`。配布 jar には入らない）：Loom の `fabricApi.configureTests` で `runGameTest`（サーバー、`server/ServerCases.java`。章ごとのケースは `ServerChapterCases`・`ServerWorldCases` にも）と `runClientGameTest`（クライアント、`client/ClientChecklistTests.java`。ケースは `ClientTradeCases`・`ClientConfigCases` にも）を作る。JEI・REI・JourneyMap・Xaero's Minimap と World Map の本体は `localRuntime` でクラスパスにあり、それぞれの `runClientGameTestJei`・`Rei`・`JourneyMap`・`Xaero` 以外（`runClient` も）では `fabric.debug.disableModIds` で読み込まない（`build.gradle` の `viewerMods`）。`runClientGameTestMinimal` は Mod Menu・YACL を外したクライアント（`build.gradle` で追加、チェックリスト 1-1・15-3。Mod Menu だけ・YACL だけの `runClientGameTestModMenuOnly`・`runClientGameTestYaclOnly` も、1-6・1-7）で、YACL を使うケースは `ClientConfigCases` にまとめてある（YACL なしでも `ClientChecklistTests` を読み込めるように）。各テストは `ingame-checklist.md` の項目番号と、一部だけ確かめる時はその範囲（日本語）を持ち、結果は `build/autotest/*-results.json` → `tools/checklist/record.js` でチェックリストに書き込む。サーバーの項目は1つのゲームテストの中で順に実行する（市場がワールド全体で共有されるため）。Minecraft 標準の仮プレイヤーはクリエイティブ固定なので `ServerCtx.player` を使う。クライアントのテストは日本語で実行し、画面の文字の重なり・はみ出しを自動で判定する（`TextRecorder`・`LayoutCheck`）。サーバーのテストは仮のプレイヤーに届いたパケットで結果コードやチャットを判定でき、不正な要求のテスト（`ServerRequestCases`）もある。方針・章ごとの対応表・書く時の注意（左クリックは SDL の 1 など）は `docs/release/autotest-plan.md`。`runGameTest` は Loom の既定では `check` に入るが、`build.gradle` で外している

## 文書と運用ルール

- 仕様の正本は `docs/trade-mod-design.md`（章 A〜AF、`v0.xx` の版表記は設計書の版で、Mod のバージョンとは別）と `docs/goods-design.md`。仕様を変えたら設計書も更新する（先頭の版と、付録B の改版履歴も）。README は遊ぶ人向けの説明で、ソースと一致させる（長い表の商品一覧・設定値一覧は `docs/goods-list.md`・`docs/config.md` に分けてある。2026-12-19）。GitHub の Wiki の使い方と設計書は `wiki.bat` で作る写しで、Wiki では直接編集しない（正本はいつも README と `docs/`。Wiki のページは作り直すたびに全部消える）。章の見出し（`##`、README の遊び方と推奨仕様の中は `###`）がページ名になるので、見出しを変えると Wiki のページ名も変わる。
- TODO は `TODO.todo`（Todo+ 書式：`☐` と `✔ ... @done(yy-mm-dd HH:MM)`）、拡張案は `docs/ideas.md` に書く。README や設計書には TODO を書かない。書き方は下の「TODO.todo の更新」。
- 0.1.0 より後に入れた、遊ぶ人に見える変更は `docs/release/CHANGES.md` の「未リリース」に、遊ぶ人向けの言葉で書く（追加、変更、修正。設定を足したら設定名も書く。公開前の機能を直した時は、その機能の「追加」の説明を書き直す）。短い版 `docs/release/CHANGES-short.md`（投稿ページの更新履歴用、1つの変更を1行）も合わせて直す。`release.bat` を実行したら、両方の「未リリース」の見出しをそのバージョンと日付に変え、新しい「未リリース」を上に作る。同時に投稿ページの下書き `docs/release/post-draft.md` も直す：「更新履歴」の先頭に、そのバージョンの `CHANGES-short.md` を1行にまとめて足し、機能を足した時は「できること」も直す（バージョン・数・スクリーンショットは `release.bat` が更新済み。撮った7枚は見て、おかしければ伝える）。
- ユーザーは遊びながらチェックリストを確かめない（2026-12-26）。遊んで確かめる項目は、ログと保存データ・自動テストの画像で判定できる形にする。機能を足す時は、使われたことと金額が分かるログ（`TradeExpansionConfig.logPlay`）も足し、`tools/playlog/playlog.js` に集計を足す
- ゲーム内で確認が必要な項目は `docs/release/ingame-checklist.md` に足す（番号は重ねない。記録スクリプトが番号で行を探す）。自動で確かめられるものはテストも足し、`autotest-plan.md` の表を直す。チェックリストの〔自動 ✔〕〔一部自動 ✔〕〔自動 ✘〕の注記は `record.js` が書くので手で直さない。`autotest-report.md` は生成物
- 作業の終わりは `build.bat` → コミット（push はしない）。機能の追加はブランチにコミットする（下の「作業の流れ（ブランチと PR）」）。`release.bat` は聞いてから実行する。
- ビルドとコミットのたびに新しいセッションで続ける運用なので、やり残したことや次の作業は会話ではなく `TODO.todo` に残す。
- 文書とコミットメッセージは日本語で書く。コードのコメントは英語で書く（既存のコードに合わせる）。

### TODO.todo の更新

2026-12-31 に決めた。古い記録と新しい記録が食いちがったり、置き場所をまちがえたりしたため。全部の Mod で同じ決まりで、正本は `../_ModTemplate/template/CLAUDE.md`（ここには、この Mod の道具の名前だけを足してある）。

- **置き場所は「残っている確かめ方」で決める**（項目の名前や、もともとあった場所では決めない）：
  - 記録で判定：ログと保存データの数値で決まる。「数値を見て判定できる」（もう決められる）と「データ不足で判定できない」に分ける。後ろの方には「足りないもの」（何の記録が、あとどれだけ要るか）を必ず書く
  - 画像で判定：画像だけで決まるもの。動き・重さ・音・値段のつり合いは入れない
  - 動かして判定：ゲームを動かして Claude が確かめる。感想待ち：ユーザーの好みで決まる。1人ではできない：2人か別のサーバーが要る
- 確かめ方が2つ以上残る項目は、項目を分ける。1つだけ残ったら、その場所へ移す
- 一部が済んだら、題名から済んだ部分を消して「→ 済み：」に短く書く。題名には残っていることだけを書く。タグ（`@画像`・`@感想` など）も済んだら外す
- 記録の行（→）は書き足さず、今の結論に**書きかえる**（前の数値や「まだ0回」を残さない）。判定した日か版を書く
- 「集計がまだ無い」「まだ使っていない」と書く前に、`tools/playlog/playlog.js` の集計とログを確かめる
- ユーザーが決めたことは、日付と一緒に「決めたこと」と書き、同じ問いを残さない。問題を見つけて直すか決まっていない時は「次にすること」に書く
- 終わった項目は `✔` と `@done` を付けて、すぐ `Archives` の先頭へ移す。PR をマージしたら、項目の中の「マージした後に」やブランチ名も直す
- 更新したら、同じ機能の名前で `TODO.todo` を検索し、ほかの項目と食いちがっていないかを見る

## 作業の流れ（ブランチと PR）

2026-12-12 に決めた（AK Evolving Blueprints と同じ）。

| 場面 | すること |
| --- | --- |
| 小さな直し（文書・1か所の直し） | `main` に直接コミットしてよい（push はユーザーに確かめてから） |
| 機能の追加・大きな直し | 始める前に `main` からブランチ（例：`feature/merchant-rank`・`fix/crash-on-join`）を作り、そこにコミットする（`main` には直接コミットしない）。できたら push して PR にし、手元で `build.bat` が通ったことを確かめてから（PR で動く CI は無い）マージする。PR の本文は日本語で、変えたことと確かめたこと（ビルド・テスト）を書く |
| Issue を直す | コミットか PR の本文に `Closes #<番号>` と書く（マージした時に Issue が閉じる） |

- Minecraft の版ごとのブランチ（2026-12-30）：`main` は 26.4.1。26.4 向けの直しは `mc-26.4`（26.4.1 に上げる直前の `main` から作った）で行い、両方に要る直しは `main` でコミットしてから `git cherry-pick` で `mc-26.4` に写す（`main` を `mc-26.4` にマージしない）。`mc-26.4` でビルドすると `my_mods` の jar が 26.4 用に入れ替わる（`-PnoCopyMyMods` で止められる）
- 作業を始める時は今のブランチを確かめる（`git branch --show-current`）。続きの作業は、`TODO.todo` やブランチ名を見て、そのブランチで行う
- ブランチの push・PR を作ること・PR のマージ・ブランチの削除・Issue を閉じることは、ユーザーに言われた時だけ行う
- 公開（`release.bat`・タグ `v<版>`）は、PR をマージした後の `main` で行う
- Claude Code の `/ship`（コミット・push・PR 作り・CI の見張り）を使ってもよい。ユーザーが打った時だけ動く
