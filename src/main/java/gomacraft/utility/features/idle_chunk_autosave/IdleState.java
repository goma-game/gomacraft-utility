package gomacraft.utility.features.idle_chunk_autosave;

/**
 * 「誰も居ない」の決め方だけ(Minecraft に依らない。試験はここを見る)。理由は {@link IdleChunkAutosave}。
 *
 * <p>人の数は毎 tick の終わりに見る。保存の判定が走ったときだけ見ると、保存を止めている間に入って抜けた人を見落とす。
 */
public final class IdleState {
    private boolean idle;

    /**
     * 毎 tick の終わり。人が居た状態(か、起動の直後・機能を動かし直した直後)から、誰も居ない状態に変わる tick に 1 回だけ、
     * そのとき保存を待っているチャンクを控える({@code markOwed})。
     */
    public void tick(int players, Runnable markOwed) {
        if (players > 0) {
            idle = false;
        } else if (!idle) {
            markOwed.run();
            idle = true;
        }
    }

    /** tick ごとの保存を見送ってよい状態か。人が入ったら、tick の終わりを待たずに見送りをやめる。 */
    public boolean idle(int players) {
        return idle && players == 0;
    }

    /** 機能を止めた・動かし直した: 控えを取り直すまで見送らない。 */
    public void reset() {
        idle = false;
    }
}
