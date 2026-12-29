# gomacraft-utility

gomacraft サーバー向けのユーティリティ Mod です。NeoForge 版（ATM10 環境向け、オリジナル）と、バニラベースのサーバー向けに一部機能を移植した Fabric 版を提供しています。新しいブロック・アイテム・ワールドデータなどの追加は行いません。

## 主な機能

- **ストレージ・EMI 連携と検索（NeoForge 版）**: Applied Energistics 2・Refined Storage・Integrated Terminals・Ars Nouveau・Mekanism QIO・Occultism・Create Stock Keeper・RFTools Storage に対応した英語名検索、共有検索履歴、F キー検索・検索同期切替、EMI 上での在庫数表示や取り出し・クラフト・注文連携など。Nature's Compass / Explorer's Compass の検索拡張にも対応しています
- **鉱石の実測**: 新しいチャンクでサーバーが実測した鉱石の平均量と高度分布を EMI に表示します（NeoForge 版・サーバー側にも導入が必要）。
- **Discord 連携・チャット機能（NeoForge / Fabric 共通）**: スクリーンショットの Discord 投稿（チャット上のボタンから手動投稿、または設定による撮影時の自動投稿）、チャット内の Discord 画像プレビュー・ゲーム内拡大表示、URL（http / https）のリンク化
- **座標共有（NeoForge / Fabric 共通）**: JourneyMap で座標をチャット共有した際に、コピーしやすい形式の座標と Web マップ（BlueMap）のリンクを付与します（ネザーと他ディメンションをまたぐ共有には付きません）。操作設定からキーを割り当てれば、現在地の座標をチャット欄へ入力することも可能です。マップリンクを使うには、サーバー側で `map_links` 機能を有効にし、`config/gomacraft_utility-map_links.toml` に URL を設定してください。
- **軽量化・不具合修正（NeoForge 版）**: AE2 ターミナルの並べ替え最適化、EMI / JEI 読み込みのキャッシュ最適化、Refined Storage のツールチップエラー修正、TTF フォント読み込み保護、Sophisticated 系コントローラーに AE2 等を接続した際のスロット探索軽量化、Sodium 環境で Draconic Evolution のリアクターコアや Draconic Additions の偽コアが見えない不具合の修正、無人時は約 10 秒ごとのチャンク保存を停止（5 分ごとの自動保存のみ、プレイヤーがいる間は変更なし）など
  - **サーバー管理者向け**: 専用サーバーでは無人時のチャンク保存停止が最初から有効になっており、誰もいない間の強制終了や停電で最大約 5 分の巻き戻りが発生します（未導入時は約 10 秒）。その際、EnderDrives など独自ファイルへ保存する Mod のデータや、無人の間に読み込みが外れたチャンク（移動する掘削機などで隣接チャンクと最大約 5 分のずれが生じる場合）は同時に巻き戻らず、アイテムが増減する恐れがあります。自動保存の書き出し中に電源が落ちた場合も同様です。無効化する場合は、`config/gomacraft_utility-features.toml` の `[features]` にある `idle_chunk_autosave = true` を `false` に書き換えて再起動してください（行がなければ追記）。

## スクリーンショット投稿の送り先

送信するのは、チャット上の投稿ボタンを押した画像、または「撮影時に自動投稿」をオンにして撮った画像だけです。どの経路で送るかはサーバーの設定によって決まります。

`Ctrl` キーを押しながら投稿ボタンを押すと、送信前の確認画面が開きます（設定で毎回開くようにもできます）。確認画面では画像の拡大チェック、コメントや絵文字の入力、投稿先チャンネルの選択ができます。絵文字一覧は、NeoForge 版では Emojiful が入っているときに利用でき、Fabric 版ではほかの Mod が不要な代わりに、サーバー側で `emoji_list` が有効なときだけ使えます（無効なサーバーではボタンも表示されません）。

- **サーバー経由（既定）**: ゲーム通信でサーバーに画像を送り、サーバー外部の Bot から Discord へ投稿します（`screenshot_inbox`）。
- **中継サービス経由**: サーバーを通さず、サーバーが指定した中継サービス（Cloudflare 上のエンドポイント）へ HTTPS で直接送信し、そのまま Discord へ投稿します。中継サービスには画像、コメント（入力した場合）、IP アドレス、プレイヤー名、UUID、スキン ID、投稿先の種類、接続元サーバーが渡されます。画像は保存されず、接続できないときは自動でサーバー経由に切り替わります。
  - **画像形式**: 上限に収まるなら PNG のまま、超える場合は無劣化で圧縮し、それでも収まらないときや回線が極端に遅いときは JPEG へ変換して送ります。
  - **サーバー管理者向け**: `screenshot_upload` 機能を有効にし、`config/gomacraft_utility-screenshot_upload.toml` に `url`・`server`・`key` を設定してください（`url` が空なら使われません）。`key` は公開しないでください。1 枚の上限が 8 MiB と異なる場合のみ、`max_mib = "19"` のように指定します。

## Fabric 版（`fabric/`）

バニラベースの環境（Minecraft の版は `fabric/gradle.properties`）向けに、NeoForge 版から Discord 連携とチャット関連機能（スクリーンショット投稿、Discord 画像表示、URL リンク化、座標共有）を移植した版です。

- **チャットの絵文字**: Discord のカスタム絵文字と通常の絵文字をチャットに表示します。チャット入力欄やコメント欄でも入力中に絵文字として見え、送信されるテキスト自体は変わりません。`:名前:` の表示、日本語検索に対応した絵文字一覧、`:` による入力候補はサーバー側で `emoji_list` を有効にしたときだけ使えますが、😄 のような絵文字そのものの表示はどのサーバーでも有効です。
  - **サーバー管理者向け**: `emoji_list` 機能（既定は無効）を有効にし、`config/gomacraft_utility-emoji_list.json` に `{"サーバー名": {"smile": "<:Smile:123456789012345678>"}}` の形式で定義してください（動く絵文字は `<a:名前:ID>`）。
- **F2 でクリップボードにコピー**: Windows 環境では、F2 キーで撮ったスクリーンショットをクリップボードにも入れます（既定で有効）。以前入っていた内容は置き換わり、PC へのファイル保存は今までどおり行われます。
- **Distant Horizons の遠景対策**: 同じプロキシ内でサーバーを移動したあと、前のサーバーの地形が遠景に混ざるのを防ぐ処理を NeoForge 版と同等に入れています。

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

NeoForge 版と Fabric 版の jar には、絵文字の名前の表として [emoji-data](https://github.com/iamcal/emoji-data)（MIT）を、日本語の名前として [Unicode CLDR](https://github.com/unicode-org/cldr)（Unicode License v3）を加工したものを含んでいます。Fabric 版の jar には、絵文字の画像として [Twemoji](https://github.com/jdecked/twemoji)（[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)）を分類ごとにまとめて減色したものも含んでいます。版と著作権の表示は [NOTICE.txt](fabric/src/main/resources/gomacraft_utility/unicode_emoji/NOTICE.txt) にあります。
