# gomacraft-utility

gomacraft サーバー向けのユーティリティ Mod です。NeoForge 版（ATM10 環境向け、オリジナル）と、バニラベースのサーバー向けに一部機能を移植した Fabric 版を提供しています。新しいブロック・アイテム・ワールドデータなどの追加は行いません。

## 主な機能

- **ストレージ・EMI 連携と検索（NeoForge 版）**: Applied Energistics 2・Refined Storage・Integrated Terminals・Ars Nouveau・Mekanism QIO・Occultism・Create Stock Keeper・RFTools Storage に対応した英語名検索、共有検索履歴、F キー検索・検索同期切替、EMI 上での在庫数表示や取り出し・クラフト・注文連携など。Nature's Compass / Explorer's Compass の検索拡張にも対応しています
- **Discord 連携・チャット機能（NeoForge / Fabric 共通）**: スクリーンショットの Discord 投稿（チャット上のボタンから手動投稿、確認画面での拡大・コメント追加・投稿先選択、または撮影時の自動投稿）、チャット内の Discord 画像プレビュー・ゲーム内拡大表示、URL（http / https）のリンク化
- **座標共有（NeoForge / Fabric 共通）**: JourneyMap で座標をチャット共有した際に、コピーしやすい形式の座標と Web マップ（BlueMap）のリンクを付与します（ネザーと他ディメンションをまたぐ共有には付きません）。操作設定からキーを割り当てれば、現在地の座標をチャット欄へ入力することも可能です。マップリンクを使うには、サーバー側で `map_links` 機能を有効にし、`config/gomacraft_utility-map_links.toml` に URL を設定してください。
- **軽量化・不具合修正（NeoForge 版）**: AE2 ターミナルの並べ替え最適化、EMI / JEI 読み込みのキャッシュ最適化、Refined Storage のツールチップエラー修正、TTF フォント読み込み保護など

## スクリーンショット投稿の送り先

投稿ボタンを押した画像、または「撮影時に自動投稿」を有効にして撮影した画像だけを送信します。送り方は接続先のサーバー設定で決まります。

`Ctrl` キー（設定で `Alt` に変更可）を押しながら投稿ボタンを押すと、画像を拡大確認しながらコメントや絵文字を付けたり、投稿先のチャンネルを選んだりできる確認画面が開きます（設定でクリック時や自動投稿前にいつも開くようにもできます）。

- **サーバー経由（既定）**: 画像はゲームの通信でサーバーへ送られ、サーバー外の Bot が Discord へ投稿します（`screenshot_inbox`）。
- **中継サービス経由**: 画像はサーバーを通らず、サーバーが指定する中継サービス（Cloudflare 上の受け口）へ HTTPS で直接送られ、そのまま Discord へ投稿されます。このとき中継サービスには、画像・コメント（付けた場合）・送信元の IP アドレス・プレイヤー名・UUID・スキンの ID・行き先の種類が伝わります。画像は保存しません。中継サービスに接続できないときは、自動でサーバー経由に切り替わります。
  - **画像の形式とサイズ**: 上限に収まる場合は撮影した PNG のまま送信します。収まらない場合はまず画質を変えずに圧縮し、それでも収まらないときや回線が非常に遅いときは JPEG に変換して送信します。
  - **サーバー管理者向け**: `screenshot_upload` 機能を有効にし、`config/gomacraft_utility-screenshot_upload.toml` に `url`・`server`・`key` を設定してください（`url` が空なら使いません、`key` は公開しないでください）。中継サービスが受け取れる 1 枚の上限が 8 MiB と異なる場合のみ、`max_mib = "19"` のように MiB 単位で指定します。

## Fabric 版（`fabric/`）

バニラベース環境（Minecraft の版は `fabric/gradle.properties`）向けに、NeoForge 版から Discord 連携・チャット関連機能（スクリーンショット投稿・Discord 画像表示・URL リンク化・座標共有）を移植した版です。

- **チャットの絵文字（Fabric 版のみ）**: Emojiful のない環境向けに、Discord のカスタム絵文字と通常の Unicode 絵文字をチャットやコメント欄で表示・入力できます（日本語での絵文字検索に対応）。入力欄・コメント欄の中でも入力した `:名前:` がその場で絵文字として表示され、送信される文字列は `:名前:` のままです。
  - **サーバー管理者向け**: 機能名は `emoji_list`（既定は無効）です。`config/gomacraft_utility-emoji_list.json` に `{"サーバー名": {"smile": "<:Smile:123456789012345678>"}}` の形式で一覧を置いてください（アニメーション絵文字は `<a:名前:ID>`）。
- **スクショのクリップボードコピー（Fabric 版のみ）**: Windows 環境では、F2 で撮ったスクリーンショットを PC へ保存すると同時にクリップボードへもコピーします（既定はオン、設定で無効化可）。撮影のたびにクリップボードの前の内容は画像に置き換わります。
- **遠景の混在防止**: サーバー間の移動で Distant Horizons の遠景に前のサーバーの地形が混ざる不具合の対策も、NeoForge 版と同じものが入っています。

- 配布ファイルは `gomacraft_utility-fabric-<バージョン>.jar` として GitHub Release に公開します（NeoForge 版の `gomacraft_utility-<バージョン>.jar` とは別タグで管理します）。

## Paper 版（`paper/`）

Mod を導入できない Paper サーバー向けの小さなプラグインです。Mod を導入したクライアントへ、サーバーが決める値だけを渡します。画像は受け取りません。

- 対応する機能: `map_links`（Web マップのリンク）、`emoji_list`（絵文字の一覧）、`screenshot_upload`（中継サービス経由の投稿）。設定ファイルは `plugins/gomacraft_utility/` に、Mod のサーバー側と同じ名前・同じ形式で置きます。ファイルがない機能は動作しません。
- 配布ファイルは `gomacraft_utility-paper-<バージョン>.jar` として GitHub Release に公開します（タグは `paper-v<バージョン>`）。
- Paper サーバーには「サーバー経由」の投稿がないため、中継サービスに接続できないときは投稿できません。

## 方針

- ローダー（NeoForge / Fabric）ごとにサーバー・クライアント共通の単一 jar として配布します。通信処理はオプショナルなため、本 Mod を導入していないクライアントからも接続できます。
- 各機能は対象 Mod の有無やバージョン適合性に応じて動作し、設定画面から個別に切り替えられます（既定で無効な機能もあります）。対象 Mod がない場合やエラーが発生した場合でも該当機能のみが停止し、ゲームの起動自体は妨げません。
- 起動時に各機能の状態をログへ 1 行で出力します（例: `gomacraft_utility: features ae2_search=on compass=off(mod missing: compass)`）。
- Minecraft およびローダー（NeoForge / Fabric）のバージョンは各サーバーの構成に合わせます。

## 配布

ビルド済みの jar と sha256 チェックサムはタグごとの GitHub Release に公開します。

## ライセンス

MIT ライセンス（[LICENSE](LICENSE)）の下で公開しています。一部に他 Mod から移植した処理を含んでおり、該当箇所のソースコードに出典・バージョン・ライセンスを明記しています。AE2 から移植した、在庫数の表示の描画を含むファイルは LGPL-3.0-or-later です。NeoForge 版の jar には、著作権の表示と許諾の全文、LGPL の部分のソースコードを `META-INF/licenses/` に入れています（[licenses/](licenses)）。

NeoForge 版と Fabric 版の jar には、絵文字の名前の表として [emoji-data](https://github.com/iamcal/emoji-data)（MIT）を、日本語の名前として [Unicode CLDR](https://github.com/unicode-org/cldr)（Unicode License v3）を加工したものを含んでいます。Fabric 版の jar には、絵文字の画像として [Twemoji](https://github.com/jdecked/twemoji)（[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)）を分類ごとにまとめて減色したものも含んでいます。バージョンと著作権の表示は [NOTICE.txt](fabric/src/main/resources/gomacraft_utility/unicode_emoji/NOTICE.txt) を参照してください。
