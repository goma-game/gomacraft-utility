# gomacraft-utility エージェント向け作業規則

共通の規則(応答・Issue 駆動・作業の心得・PR とマージの流れ)は、持ち主の非公開の作業場のリポジトリ(手元ではこのリポジトリの親)の `AGENTS.md` と、その続きが正。ここにはこのリポジトリ固有のことだけを書く。

このリポジトリだけを開いたセッション(作業場を一緒に開いていない clone や、規則をこのリポジトリの根までしか読まないエージェント)には、その規則・スキル・入口が届かないので、作業の前にそちらの規則を読む。

この文書では、サーバとクライアントへこの Mod を配る持ち主の非公開のリポジトリを「配布側」と呼ぶ(配布の宣言・起動の検証・スクショの取り出しを持つ)。

## このリポジトリの位置づけ

- gomacraft(ATM10)のための自作のユーティリティ Mod(id は `gomacraft_utility`)を作るところまでを持つ(build・試験・GitHub Release への jar の配置)。サーバとクライアントへ配るのは配布側(台帳に release を宣言する側)。
- 計画・配り方・機能の順番の決定と経緯は、配布側の計画の Issue が正。設計と違うことをしたくなったら、実装せずにそこへ提案する。
- Minecraft・NeoForge・JDK の版は gomacraft に合わせる。Minecraft の版の正は配布側の宣言、NeoForge の版はパック(ATM10)が決める(配布側は宣言しない)。組み立てに使う版は `gradle.properties` の 1 か所に置き、上げるときはサーバが実際に積む版を見てから上げる(ここに数字を写さない)。

## 作りの原則(持ち主の決定)

- jar は 1 つ。サーバとクライアントの両方に、同じ版の宣言から入れる。
- 新しい要素を足さない: ブロック・アイテム・レジストリ・ワールドのデータを足さない(いつでも外せる形を保つ)。
- 通信は optional(この Mod の無いクライアントも入れる)。
- 機能ごとに、対象の Mod の有無と版で有効を決め、設定で個別に切れる。mixin の当て先が無い・壊れたら、その機能だけが止まり、起動は止めない。起動時に機能ごとの状態を 1 行ログに出す(配布側の起動の検証がこの行を読む)。
- 他の Mod のコードは、ライセンスが許す範囲で写してよい。写すときは出典・元の版・ライセンスをコメントに書く(持ち主の決定、2026-11-28)。この Mod のライセンスは MIT。写したものの著作権の表示は `licenses/NOTICE.txt` に足し、LGPL のものは、ファイルの冒頭に SPDX の印(`SPDX-License-Identifier: LGPL-3.0-or-later`)も付ける(印のあるファイルのソースを jar に入れる。例: `emiae/BadgeLayout`)。
- 訳の中身は Mod の外(訳のパック)に置く。これは他の Mod のハードコードの英語を訳す辞書の話で、この Mod 自身の文(操作の名前・知らせの文)の訳は jar の `assets/gomacraft_utility/lang` に置く。

## 公開のリポジトリであること

- このリポジトリは public。秘密(token・鍵・パスワード)を jar にもリポジトリにも入れない。
- 内部のホスト名・IP・手元のパス・Discord の ID など、自宅の環境の内部の値を書かない。
- 非公開のリポジトリの名前と Issue・PR の番号(`owner/repo#N` の形も、番号だけも)、内部のホスト名・番地・箱やサーバの系統の名前、運用の細部(承認・release の段取り・フック・エージェントの役の名前)、持ち主の発言の引用を、ファイル(コードのコメントを含む)・コミットのメッセージ・PR・Issue・release の本文に書かない。
  - なぜ: このリポジトリは誰でも読め、書いたものは履歴と GitHub の編集の履歴に残り続ける(消せない)。非公開の側の名前と番号は外の読み手には辿れず、持ち主の環境の形だけを外へ見せる。
  - 代わりの書き方: 配布する仕組みは「配布側」、計画や決定の出どころは「配布側の計画の Issue」「持ち主の決定」と書き、理由の文そのものを残す。このリポジトリの Issue は `#N` で指してよい。ほかの Mod の出典(URL・版・ライセンス)と、上流の公開のリポジトリの Issue(`owner/repo#N`)は書いてよい(上流のリポジトリは、検査の通す一覧 `ALLOWED_REPOS` に足してから)。
  - CI(`.github/workflows/public-scan.yml`)が、ファイルと、PR のときはコミットのメッセージ・PR の題と本文・枝の名前を形で見る(題と本文を書き換えたときも見直す。何を見るかの正は `.github/scripts/check-public.py`)。Issue と release の本文は CI が見ないので、書くときに確かめる。
  - 非公開の名前は、このリポジトリでは見ない(一覧を置くと、ハッシュにしても、それ自体が漏れになる)。持ち主の作業場の側で、push の前に照らす。公開のリポジトリは push した時点で中身が見えるので、CI で止めても遅い。

## 記録の置き場

- この Mod の中の仕事・決定は、このリポジトリの Issue と PR に書く。配布側へ書くのは、配布側のファイルを触る境界の出来事(配布の宣言・起動の検証)と全体の計画だけ。
- 決定はラベル `decision` の Issue に残す。

## 作業規則

- main へ直接コミットしない。`.githooks/pre-commit` が拒否する。クラウドのセッションでは `.githooks/pre-push` が既定の枝と production への push・強制 push・ref の削除などを断る(断る範囲の正は `.githooks/pre-push` の冒頭。中身は作業場の `.githooks/pre-push` と同じで、直すときは作業場から全リポジトリへ)。
  - 新しい clone では `git config core.hooksPath .githooks` が要る。
- `.claude/settings.json` と `.claude/hooks/cloud-session-start.sh` は、ほかの作業リポジトリと同じ中身で置く(揃いは作業場の検査が見る。ここだけ直さない)。このうち `cloud-session-start.sh` と `.githooks/pre-push` は作業場の名前を含むので、上の「公開のリポジトリであること」の検査(`public-scan`)はこの 2 つだけを外して見る(扱いは作業場で決める)。
- 検査の正は CI(流れの正は作業場の規則の「仕事の進め方」)。手元では変更したところの速い検査だけ回す。
  - CI(`.github/workflows/build.yml`)は、組み立てと JUnit・配る jar の中身・起動の自己検査(gametest のサーバ)を回す。何を確かめるかの正は `.github/scripts/check-build.sh`。
  - 起動の自己検査は、わざと壊した機能(`Features.SELFTEST_FEATURES`。自己検査のときだけ一覧に入る)の mixin が当て損ねても、それぞれの機能だけが FAILED になって起動が続き、最初の 1 行に間に合うことを見る。壊し方は 3 つ(当て先のメソッドが無い・`@At` が合わない・当て先のクラスが無い)。機能の枠(`gomacraft.utility.feature`・`mixinsupport`)を変えたら、ここが落ちないことを確かめる。
  - 手元に JDK 21 が無ければ、Docker の `gradle:<版>-jdk21` の箱で `./gradlew build runGameTestServer` を回す(手元の JDK は 21 と限らない)。
- 機能の足し方:
  - `Feature` を実装して `Features.catalog` に足す。mixin は `gomacraft.utility.mixin.<機能の名前>` の包みに置いて `gomacraft_utility.mixins.json` に並べる。
    - クライアントの画面などに当てる機能は、`Feature#clientOnly` を true にし(専用サーバでは `off(client only)` になる)、mixin は `client` の欄に置く(サーバには当て先のクラスが無い)。機能の定義(名前・対象の Mod)のクラスはサーバでも読まれるので、クライアントのクラスを名前で持たせず、中身は `init` から呼ぶ別のクラスに置く(例: `search/SearchFeatures` と `search/client/`)。
    - 当てる先の Mod は `build.gradle` の `compileOnly`(と当て先の試験のための `testRuntimeOnly`)に足し、版は `gradle.properties` の 1 か所に置く(パックが積む版。上げるときはパックの jar を見てから)。
    - L1 の `MixinTargetsTest` が、当て先のクラス・メソッド・`@At` の呼び出しと field・`@Shadow`・`@Accessor` が組み立ての版の jar に在るかを見る。読める `@At` は HEAD・RETURN・TAIL・INVOKE・FIELD だけで、ほかは落とす(見方を足すまで通さない)。クライアントの機能が実際に当たったかは、gametest のサーバでは見られず、配布側のクライアントの起動の検証が起動時の 1 行で見る。
  - injector(`@Inject`・`@Redirect`・`@ModifyArg`、MixinExtras の `@WrapOperation` など)は全部 `require = 0` と `@Group(name = "gomacraft_utility$<機能>$<injector の名前>", min = 1)` で書く。group の名前は injector ごとに分ける。
    - field の書き込みは包まない(`@WrapOperation`・`@Redirect` は書き込みを別のメソッドへ移し、final の field だと JVM が `IllegalAccessError` を投げて起動ごと落ちる)。値を替えたいときは、その field を読む所を `@ModifyExpressionValue` で包む(L1 の `MixinContractTest` が書き込みを当て先にする形を断る)。
    - `require` の不足は Mixin が Error を投げて起動ごと止まり、この Mod では拾えない。group の不足は、その機能だけの FAILED に落とせる。
    - group は中の成功を合計で数えるので、2 つの injector で共有すると、片方が当て損ねても `on` のままになる。
    - L1 の `MixinContractTest` が、書き忘れと group の名前の重なりを落とす。mixin と MixinExtras の注釈は、`@At`・`@Slice`・`@Group` などの決まった部品を除いて、全部 injector として見る(知らない注釈を素通りさせない)。
  - mixin の中身と event の listener は `Features.guard("<機能>", () -> …)` で包む。有効でない機能は走らず、例外を投げた機能は FAILED になって、以後はその機能のどの部分も走らない(FAILED の機能の、当たってしまった残りの mixin を止める)。
    - 起動のときに有効になった機能は、設定の画面から遊んでいる間に止める・動かし直せる(`FeatureRegistry#setActive`。起動の 1 行は変えず、FAILED にもしない)。だから `isOn` の答えを覚えて使い回さず、毎回問う。止めている間に溜まる古い作り置き・途中の操作の待ちは `onActiveChange` で捨てる。後から何度も呼ばれる登録の口(EMI の plugin・クライアントのコマンド)は、止めていても登録する `guardLoaded` で包み、中身を `guard` で分ける(止めている間に登録を飛ばすと、動かし直しても効かない)。別の機能の mixin(accessor など)が当たっているかを問うときは `isLoaded` で問う(`isOn` だと、その機能を止めただけで、こちらの機能まで黙って止まる)。起動のときに切ってあった機能は mixin が当たっていないので、入にしたら起動し直す(画面が「完了」のときに知らせる)。
    - 設定の画面の並び(タブと木)は `settings/SettingsLayout` に置く。機能・項目を足したら、そこへ置く(置き忘れは「その他」のタブに並ぶ)。
    - ⚠ 元の処理を包む mixin(`@WrapMethod`・`@WrapOperation` の `original.call`)は、`original.call` を guard の中に入れない(guard が例外を飲み、元の処理の例外まで隠す)。`Features.registry().isOn("<機能>")` が偽なら足した処理をせずに `original.call` だけを呼ぶ形で分ける(例: `ttf_glyph_lock`)。
    - 例外: 接続の印で動く mixin。`vanilla_server_join` が NeoForge の断りを通した接続に付ける印で動く部分(送る前の絞り・レシピ帳の読み方など)は、`isOn` でも `guard` でも分けない。入った後に機能を切った・FAILED になったときに止めると、その接続のまま Mod の通信が呼び手ごと落ちるか、読みがずれて切断される。判定は自分で例外を受け、1 行出す(どの mixin が当たるかと理由は、各 mixin の class の doc)。NeoForge でない接続に向けて足した手当てで、切ったときにこれまでどおりの切断へ戻るだけのもの(`vanilla_server_join_send_guard`・`vanilla_server_join_read_guard`・`vanilla_server_join_filter_lock`)は、`isOn` で分ける(送る側は印と接続の種類を見る。ほかの 2 つは印を見ず、接続の種類だけで決める)。
  - 当て先のクラスは、起動時の 1 行の前に読み込ませる(`GomacraftMixinPlugin.preloadTargets`。初期化はしない)。クラスを読み込んだだけで副作用のあるものに当てるなら、先にここで困らないかを確かめる。
  - 自己検査(gametest のサーバ)で当てる先の Mod を動かすときは `localRuntime` に足す(公式の maven が無い Mod は cursemaven —— 配布側と同じ取得元)。
  - 専用サーバだけで要る直し(クライアントの部品をサーバで呼ぶ不具合など)は、mixin の設定の `server` の一覧に置く(シングルプレイの内蔵サーバには当てない)。
  - 通信を足すときは payload を全部 `optional()` にし、送る前に相手がその channel を持つかを確かめる(`hasChannel`。この Mod の無い相手もいる)。
- 起動時の状態の 1 行の形(`StatusLine`)は配布側の起動の検証との約束。変えるときは配布側の読み手(クライアントとサーバの起動のログを読む部品)と同時に変える(見本の文字列を両方の試験に置いてある)。jar の名前(`gomacraft_utility-<mod_version>.jar`)も約束(`check-build.sh jar` が固定する)。
- 版の上げ方(持ち主の決定、2026-12-05 —— #177):
  - 版は `a.b.c` の形で、c をパッチ、b をマイナー、a をメジャーと呼ぶ。
  - パッチ: 不具合の直しと小さな変更(機能や設定の項目を足しも消しもしないもの —— 訳の直し・内部の作り替えなど)。
  - マイナー(c を 0 に戻す): 機能の追加(機能・設定の項目・言語を足すもの)。1.0 より前は、機能や設定の項目を消す・意味を変える変更と、約束(起動の 1 行の形・jar の名前・通信の口など)を変える変更も、マイナー。
  - メジャー: 1.0.0 は正式版にするとき(いつにするかは持ち主が決める)。以後は、大きな機能の追加や仕様の変更で上げる。
  - 1 つの release に当てはまる段が複数あれば、高いほうの段を上げる。出した版を作り直さないことは、下の release の項のとおり。
- release: `gradle.properties` の `mod_version` を上げた PR をマージしてから、main の commit に `v<mod_version>` の tag を付けて `git push origin refs/tags/v<mod_version>` で押す(`git push origin v<mod_version>` の形は、作業場のフックが恒久の枝への push として止める)。release の workflow が検査を回し、jar と sha256 を GitHub Release に置く(同じ tag の作り直しはしない —— 配布側が sha256 をピンする)。release の本文にも、上の「公開のリポジトリであること」の線が掛かる。

## fabric 版(`fabric/`)

- 位置づけ: forge 版(リポジトリの根。NeoForge)が元で、fabric 版はバニラの土台の gomacraft のサーバ(fabric のサーバ)向けに、一部の便利な機能を移したもの(持ち主の決定、2026-11-28)。forge と fabric で Minecraft の版が違うので、「jar は 1 つ」はローダごとに 1 つと読む。機能を足すときは forge 版で作ってから移す。
- 組み立ては `fabric/` の中で閉じる(wrapper・`gradle.properties`・`build.gradle` を別に持ち、根の組み立てとは読み合わない。例外は 1 つ: ふつうの絵文字の名前の表と日本語の辞書だけは、`fabric/` の resources に在る 1 組を根の組み立ても jar に入れる —— #216)。版の正は `fabric/gradle.properties`(fabric のサーバが積む Minecraft・Loader・Fabric API に合わせる)。JDK の版は Minecraft の版が決める(手元に無ければ Docker の `gradle:<版>-jdk<版>` の箱で `./gradlew build runSelftestServer` を `fabric/` で回す)。
- 写し方: forge 版のコードを同じ包み・同じ名前で `fabric/src` に写す(共有の置き場は持たない —— 片方の変更で、もう片方の組み立てが黙って壊れないように)。直さずに写したファイルは中身が同じで、その一覧は `check-fabric-build.sh` の `COPIES`(`copies` が `cmp` で比べ、`build-fabric.yml` は forge 版の `src/**` の変更でも回る)。forge 版の写しの元を直したら、同じ PR で fabric 版も揃える(揃えないと build-fabric が赤になる)。fabric 版だけ違う形にするファイルは一覧から外し、冒頭のコメントに「fabric 版:」で違いを書く。
- 約束は forge 版と同じ: mod id(`gomacraft_utility`)・設定のファイルの名前・起動時の 1 行の形・mixin の書き方(`require = 0` と `@Group`)・スクショの置き場の形とログの 1 行・通信の channel の名前。違うのは次だけ。
  - jar の名前は `gomacraft_utility-fabric-<mod_version>.jar`(`check-fabric-build.sh jar` が固定する)。
  - 版の範囲(`Requirement`)は Fabric の書き方(`>=1.2 <2`)で、Fabric Loader の部品が読む(`ModLookup#matches`)。
  - event と通信の口は Fabric API。Fabric の payload は、もともと optional で、送る前に `canSend` で相手の受け口を確かめる(受け手を登録した channel だけが相手に名乗られる)。
- CI は `.github/workflows/build-fabric.yml`(`fabric/` を触ったときだけ。組み立てと JUnit・配る jar・起動の自己検査)。起動の自己検査は Fabric API の gametest のサーバ(`runSelftestServer`)で、わざと壊した 3 つの機能が最初の 1 行で FAILED になることを見る(forge 版と同じ壊し方。何を確かめるかの正は `.github/scripts/check-fabric-build.sh`)。クライアントの mixin が当たったかは、forge 版と同じく配布側のクライアントの起動の検証が見る。
- 版の上げ方は forge 版と同じ決まりで、forge 版とは別に数える。
- release: `fabric/gradle.properties` の `mod_version` を上げた PR をマージしてから、main の commit に `fabric-v<mod_version>` の tag を付けて `git push origin refs/tags/fabric-v<mod_version>` で押す(`release-fabric.yml`。forge 版の `v*` の release とは別。公開は GitHub の Release だけ)。

## Paper 版(`paper/`)

- 位置づけ: Mod を積めない Paper のサーバから、クライアントの Mod へ「サーバが決める値」を渡すだけのプラグイン(#199)。画像を受ける口・ゲームの中身を変える機能は持たない。
- 組み立ては `paper/` の中で閉じる(fabric 版と同じ)。手元では `paper/` で `./gradlew build`(JDK 25)。
- 渡す物を足すとき: 入ったときに 1 回渡すだけの物は、設定のファイル 1 つを通信 1 つにして、`GomacraftUtilityPlugin.GIFTS` に 1 行足す。通信の中身は文字列 1 つにして設定の文をそのまま入れ、形はクライアントが確かめる形にすると、Paper の側は中身を知らなくてよい。
- 通信の並びは、forge 版の `CODEC` と同じ物を自分で作る。forge 版・fabric 版・Paper 版の `PayloadWireTest` が同じ見本を持つ(ずれると、Paper のサーバに入ったクライアントが切断される)。
- 切符と設定の読み方は forge 版からの写しで、`check-paper-build.sh copies` がずれを止める(CI は `build-paper.yml`)。写しの元を直したら、同じ PR で揃える。
- 約束: jar の名前は `gomacraft_utility-paper-<mod_version>.jar`、プラグインの名前は `gomacraft_utility`(設定の置き場 `plugins/gomacraft_utility/` になる)。起動時の 1 行の形は forge 版と同じ。
- ⚠ 受ける口(incoming)を登録しない。クライアントは、サーバが画像の切れ端の口を名乗るかで「サーバを通して送れるか」を決める。
- 版の上げ方は forge 版と同じ決まりで、別に数える。release は `paper/gradle.properties` の `mod_version` を上げた PR をマージしてから、main の commit に `paper-v<mod_version>` の tag を付けて `git push origin refs/tags/paper-v<mod_version>` で押す(`release-paper.yml`)。
