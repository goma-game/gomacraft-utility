package gomacraft.utility.features.idle_chunk_autosave;

/**
 * 「誰も居ない」の決め方だけ(Minecraft に依らない。試験はここを見る)。理由は {@link IdleChunkAutosave}。
 *
 * <p>人の数は毎 tick の終わりに見る。保存の判定が走ったときだけ見ると、保存を止めている間に入って抜けた人を見落とす。
 */
public final class IdleState {
    /**
     * ワールドの保存がこの tick の間(ふつうの速さで 10 分)来なければ、見送りをやめる。自動の保存を止める Mod や設定と
     * 並んだときに、何も書かれないままにしない。時計でなく tick で数えるのは、自動の保存が tick で数えられているため
     * (重いときや、サーバを止め置いた後に、来ていないと取り違えない)。
     */
    public static final int AUTOSAVE_LIMIT_TICKS = 12_000;

    private boolean idle;
    private int lastSave;

    /**
     * 毎 tick の終わり。人が居た状態(か、起動の直後・機能を動かし直した直後)から、誰も居ない状態に変わる tick に 1 回だけ、
     * そのとき保存を待っているチャンクを控える({@code markOwed})。
     *
     * <p>保存を止めている間({@code savingOff})は控えを取らず、再開するまで待つ。先に控えると、再開した後に控えた分だけが
     * 書かれて、その間に変わった隣のチャンクは次の自動の保存まで古いまま残る。
     */
    public void tick(int players, boolean savingOff, Runnable markOwed) {
        if (players > 0) {
            idle = false;
        } else if (!idle && !savingOff) {
            markOwed.run();
            idle = true;
        }
    }

    /** tick ごとの保存を見送ってよい状態か。人が入ったら、tick の終わりを待たずに見送りをやめる。 */
    public boolean idle(int players, int now) {
        return idle && players == 0 && now - lastSave < AUTOSAVE_LIMIT_TICKS;
    }

    /** ワールドの保存(自動の保存・{@code save-all})が走った。 */
    public void saved(int now) {
        lastSave = now;
    }

    /** 最後にワールドの保存が走った tick。 */
    public int lastSave() {
        return lastSave;
    }

    /** 機能を止めた・動かし直した: 控えを取り直すまで見送らない。 */
    public void reset() {
        idle = false;
    }
}
