package gomacraft.utility.features.sophisticated_slot_index;

import gomacraft.utility.Features;
import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * Sophisticated 系のコントローラで、スロットの番号から倉庫を探す処理({@code getIndexForSlot})を軽くする。
 *
 * <p>なぜ: サーバの spark のプロファイルで、この処理が tick の 3〜10% を使っていた。コントローラは、つながった倉庫の
 * スロットを 1 本の並びに見せるために、呼ばれるたびに倉庫の一覧を頭から見る。AE2 のストレージバスのように全部の
 * スロットを順に読む相手がいると、スロットの数 × 倉庫の数だけ比べることになる。
 *
 * <p>形: 前の答えの倉庫か、その次の倉庫に収まるかを先に確かめる({@link SlotIndex#near})。順に読む相手なら、
 * ほぼいつもここで決まる。外れたら元の処理。答えは元の処理と同じ。
 *
 * <p>専用サーバだけ({@link #serverOnly}。mixin は設定の {@code server} の一覧)。
 */
public final class SophisticatedSlotIndex implements Feature {
    public static final String ID = "sophisticated_slot_index";

    @Override
    public String id() {
        return ID;
    }

    /** コントローラの中の並び(倉庫ごとの終わりのスロット)を読むので、系列の版に限る。 */
    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("sophisticatedcore", "[1.5.35,1.6)"));
    }

    @Override
    public boolean serverOnly() {
        return true;
    }

    /** mixin から: 近道で決まれば倉庫の番号、決まらなければ {@link SlotIndex#MISS}。 */
    public static int near(List<Integer> ends, int slot, int hint) {
        return Features.guard(ID, () -> SlotIndex.near(ends, slot, hint), SlotIndex.MISS);
    }
}
