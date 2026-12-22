# gomacraft-utility

gomacraft サーバー向けのユーティリティ Mod です。NeoForge 版（ATM10 環境向け、オリジナル）と、バニラベースのサーバー向けに一部機能を移植した Fabric 版を提供しています。新しいブロック・アイテム・ワールドデータなどの追加は行いません。

## 主な機能

- **ストレージ・EMI 連携と検索（NeoForge 版）**: Applied Energistics 2・Refined Storage・Integrated Terminals・Ars Nouveau・Mekanism QIO・Occultism・Create Stock Keeper・RFTools Storage に対応した英語名検索、共有検索履歴、F キー検索・検索同期切替、EMI 上での在庫数表示や取り出し・クラフト・注文連携など。Nature's Compass / Explorer's Compass の検索拡張にも対応しています
- **Discord 連携・チャット機能（NeoForge / Fabric 共通）**: スクリーンショットの Discord 投稿（ボタンを押して投稿。設定で、撮影時に自動で投稿することもできます）、チャット内の Discord 画像プレビュー・ゲーム内拡大表示、チャット内 URL（http / https）のリンク化
- **座標の共有（NeoForge / Fabric 共通）**: JourneyMap の座標をチャットで共有すると、コピーしやすい座標と、Web の地図（BlueMap）があればそのリンクを付けます。今いる場所を共有するキーもあります（既定では割り当てなし）。ネザーと他のディメンションをまたいで共有したときは、JourneyMap の座標が今いるディメンションの値に換算されるため、何も付けません。地図の URL は、サーバー側の設定（`map_links` 機能と `config/gomacraft_utility-map_links.toml`）で指定します
- **軽量化・不具合修正（NeoForge 版）**: AE2 ターミナルの並べ替え最適化、EMI / JEI 読み込みのキャッシュ最適化、Refined Storage のツールチップエラー修正、TTF フォント読み込み保護など

## Fabric 版（`fabric/`）

バニラベース環境（Minecraft の版は `fabric/gradle.properties`）向けに、NeoForge 版から Discord 連携・チャット関連機能（スクリーンショット投稿・Discord 画像表示・URL リンク化・座標の共有）のみを移植した版です。

- 配布ファイルは `gomacraft_utility-fabric-<バージョン>.jar` として GitHub Release に公開します（NeoForge 版の `gomacraft_utility-<バージョン>.jar` とは別タグで管理します）。

## 方針

- ローダー（NeoForge / Fabric）ごとにサーバー・クライアント共通の単一 jar として配布します。通信処理はオプショナルなため、本 Mod を導入していないクライアントからも接続できます。
- 各機能は対象 Mod の有無やバージョン適合性に応じて動作し、設定画面から個別に切り替えられます（既定で無効な機能もあります）。対象 Mod がない場合やエラーが発生した場合でも該当機能のみが停止し、ゲームの起動自体は妨げません。
- 起動時に各機能の状態をログへ 1 行で出力します（例: `gomacraft_utility: features ae2_search=on compass=off(mod missing: compass)`）。
- Minecraft およびローダー（NeoForge / Fabric）のバージョンは各サーバーの構成に合わせます。

## 配布

ビルド済みの jar と sha256 チェックサムはタグごとの GitHub Release に公開します。

## ライセンス

MIT ライセンス（[LICENSE](LICENSE)）の下で公開しています。一部に他 Mod から移植した処理を含んでおり、該当箇所のソースコードに出典・バージョン・ライセンスを明記しています(たとえば AE2 から移植した描画の処理は、元の LGPL-3.0 のままです)。
