package gomacraft.utility.features.chunk_save_pacing;

import gomacraft.utility.feature.Feature;

/**
 * 誰も居ない間だけ、中身(ブロックエンティティのデータ)しか変わっていないチャンクの保存を、10 秒ごとから 300 秒ごとにする。
 *
 * <p>なぜ: 進み具合・残り時間・電力を毎 tick 書く機械は、そのたびにチャンクへ「保存が要る」の印を付ける。バニラの
 * {@code ChunkMap.saveChunkIfNeeded} は印の付いたチャンクを 10 秒ごとに書くので、常時ロードの拠点は、誰も居なくても
 * 同じチャンクを書き続ける。保存の時刻を見て描き直す Web の地図は、そのたびに同じタイルを作り直す。
 *
 * <p>形: バニラが覚えた「次に保存してよい時刻」を読む所で、延ばしてよいときだけ時刻を足す({@link SavePacing})。
 * 覚えた値は書き換えない。次のどれかなら足さない:
 * <ul>
 *   <li>サーバに 1 人でも居る。最後の人が抜けてから 60 秒も(人が変えた物は、今までどおり 10 秒のうちに書く)</li>
 *   <li>前の保存の後にブロックが変わった({@link BlockChangeMark})</li>
 *   <li>この読み込みの間に、まだ 1 度も保存していない</li>
 *   <li>頼まれた保存({@code save-all} のコマンドなど、{@code saveEverything} の {@code forced})の間</li>
 * </ul>
 * 人が入ったら、待っていたチャンクはバニラの順番(1 tick に 20 個まで)で書かれる。1 つのチャンクにつき 1 回で、
 * バニラの 10 秒ごとの 1 周と同じ量なので、入った瞬間だけ重くなることはない。
 *
 * <p>ゲームの中の値は変えない。チャンクのアンロード・停止・{@code save-all flush} は {@code ChunkMap.save} を直に
 * 呼び、間隔を見ない。5 分ごとの自動の保存は間隔を見るので、延ばした間隔に従う。
 *
 * <p>⚠ 引き換え: 誰も居ない間に強制終了・電源断が起きたとき、機械の中身が戻る幅が最大 10 秒から約 300 秒に広がる。
 *
 * <p>専用サーバだけ({@link #serverOnly}。mixin は設定の {@code server} の一覧)。保存の経路を作り替える Mod と並べて
 * 当て先が消えたら FAILED になり、その Mod の保存のまま動く。
 *
 * <p>⚠ このクラスは mixin を当てる前(機能の一覧を作る時点)に読まれるので、当て先の型を使う中身は置かない
 * ({@link ChunkSaveHooks} に置く)。置くと、JVM の検証が {@code LevelChunk} を先に読み込み、mixin が当たらなくなる。
 */
public final class ChunkSavePacing implements Feature {
    public static final String ID = "chunk_save_pacing";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean serverOnly() {
        return true;
    }
}
