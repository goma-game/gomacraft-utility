package gomacraft.utility.features.idle_chunk_autosave;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;

/**
 * 誰も居ない間は、チャンクを 10 秒ごとに書くのをやめ、5 分ごとの自動の保存だけに任せる。
 *
 * <p>なぜ: 進み具合・残り時間・電力を毎 tick 書く機械は、そのたびにチャンクへ「保存が要る」の印を付ける。バニラは
 * tick ごとの処理({@code ChunkMap.processUnloads})で、印の付いたチャンクを 10 秒ごとに書くので、常時ロードの拠点は、
 * 誰も居なくても同じチャンクを書き続ける。保存の時刻を見て描き直す Web の地図は、そのたびに同じタイルを作り直す。
 *
 * <p>形: {@code processUnloads} の中の {@code saveChunkIfNeeded} の呼び出しだけを見送る。保存の間隔の覚えにも、ほかの
 * 保存の道(自動の保存・{@code save-all}・{@code save-all flush}・停止・アンロード)にも触らない。
 *
 * <p>間隔をチャンクごとに延ばす形にしない理由: 隣のチャンクと保存の時刻が何分もずれ、強制終了したときに、境目を
 * またいで運ばれた品が増える・消える幅が広がる。自動の保存に任せれば、読み込まれているチャンク・エンティティ・ワールドの
 * 共通のデータ({@code SavedData})が同じ tick に書かれるので、ほぼ同じ時点へ戻る(例外は下の「引き換え」)。
 *
 * <p>最後の人が抜けたときに保存を待っていたチャンクは控えておき({@link OwedChunks})、それぞれ 1 回、バニラの順番で
 * 書く。抜けた人の持ち物はその場で保存されるので、直前に触ったチェストの中身と離れないように。保存を止めている間
 * ({@code save-off})は、再開してから控える。ワールドの保存が 10 分ぶんの tick の間来なければ、見送りをやめる。
 *
 * <p>⚠ 引き換え: 誰も居ない間に強制終了・電源断が起きると、ワールドが最大で約 5 分前に戻る(バニラは約 10 秒)。
 * 次のものは一緒に戻らず、品が増える・消えることがある:
 * <ul>
 *   <li>チャンクとは別の時機に自分のファイルへ書く Mod の中身</li>
 *   <li>誰も居ない間にアンロードされたチャンク(その場で書かれるので、隣と最大で約 5 分ずれる。チャンクを移りながら
 *       掘る機械など)</li>
 *   <li>自動の保存の書き出しの最中の電源断(書けた物と書けていない物が混ざる)</li>
 * </ul>
 *
 * <p>専用サーバだけ({@link #serverOnly}。mixin は設定の {@code server} の一覧)。保存の経路を作り替える Mod と並べて
 * 当て先が消えたら FAILED になり、その Mod の保存のまま動く。
 *
 * <p>⚠ このクラスは mixin を当てる前(機能の一覧を作る時点)に読まれるので、当て先の型を使う中身は置かない
 * ({@link IdleSaveHooks} に置く)。
 */
public final class IdleChunkAutosave implements Feature {
    public static final String ID = "idle_chunk_autosave";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean serverOnly() {
        return true;
    }

    @Override
    public void init(FeatureContext context) {
        IdleSaveHooks.init();
    }
}
