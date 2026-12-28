package gomacraft.utility.features.chunk_save_pacing;

import gomacraft.utility.Features;
import gomacraft.utility.feature.Feature;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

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
 */
public final class ChunkSavePacing implements Feature {
    public static final String ID = "chunk_save_pacing";

    /** 自己検査では、人が抜けた後の待ちを無くす(時計を待たずに確かめる)。 */
    private static final SavePacing PACING =
            new SavePacing(Boolean.getBoolean(Features.SELFTEST_PROPERTY) ? 0 : SavePacing.QUIET_MILLIS);

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean serverOnly() {
        return true;
    }

    /** mixin から(保存してよいかを決める所): 次に保存してよい時刻。 */
    public static long readyAt(long stored, ChunkAccess chunk) {
        return Features.guard(ID, () -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            BlockChangeMark mark = mark(chunk);
            if (server == null || mark == null) {
                return stored;
            }
            return PACING.readyAt(stored, mark.gomacraftUtility$blockChanged(), server.getPlayerCount(),
                    System.nanoTime() / 1_000_000L);
        }, stored);
    }

    /** mixin から(保存した所): 印を消す。 */
    public static void saved(ChunkAccess chunk) {
        BlockChangeMark mark = mark(chunk);
        if (mark != null) {
            mark.gomacraftUtility$setBlockChanged(false);
        }
    }

    /** mixin から({@code saveEverything} の頭と終わり)。 */
    public static void forced(boolean value) {
        PACING.forced(value);
    }

    /** 遊べるチャンクだけ(生成の途中のチャンクは null = バニラのまま)。 */
    private static BlockChangeMark mark(ChunkAccess chunk) {
        ChunkAccess real = chunk instanceof ImposterProtoChunk imposter ? imposter.getWrapped() : chunk;
        return real instanceof BlockChangeMark mark ? mark : null;
    }
}
