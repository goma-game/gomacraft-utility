package gomacraft.utility.search.client;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;

/**
 * AE2 の端末と同じ検索の機能(F キー・EMI との同期の一時反転・検索語の履歴 —— #116)を足す、AE2 でない端末の形。
 * Refined Storage の格子・Integrated Terminals のストレージターミナル・Ars Nouveau の保管の書見台・Mekanism の QIO の画面・
 * Occultism の倉庫の端末・Create の Stock Keeper が持つ({@link RsSearchTerminal}・{@link ItSearchTerminal}・
 * {@link ArsSearchTerminal}・{@link QioSearchTerminal}・{@link OccSearchTerminal}・{@link CreateSearchTerminal})。
 *
 * <p>機能は端末ごとに 3 つに分ける(AE2 の 3 つと同じ単位。同期の反転だけが mixin を持つので、それが当て損ねても
 * F キーと履歴を残す)。
 */
interface SearchTerminal {
    /** F キーの機能の名前。 */
    String keyFeature();

    /** 同期の一時反転の機能の名前。 */
    String syncFeature();

    /** 検索語の履歴の機能の名前。 */
    String historyFeature();

    /** この画面の端末の検索欄(この端末の画面でなければ null)。 */
    EditBox field(Screen screen);

    /**
     * 検索欄で入力しているか(F キーを止める・履歴のウィンドウを出す契機)。ふつうは欄の focus。Ars Nouveau の書見台は
     * 欄に focus を置いたまま、入力中かを欄の {@code active} で分ける。
     */
    default boolean typing(EditBox field) {
        return field.isFocused();
    }

    /**
     * 検索履歴のウィンドウを出す契機(ふつうは {@link #typing} と同じ)。Ars Nouveau の書見台は検索欄をクリックした直後も
     * {@code active} が偽のままなので、欄をクリックで開いた履歴も出す。
     */
    default boolean historyFocused(EditBox field) {
        return typing(field);
    }

    /** {@code frame} の座標範囲にマウスが乗っているか({@code AbstractWidget#isMouseOver} と違い {@code active} を見ない)。 */
    static boolean contains(Rect2i frame, double mouseX, double mouseY) {
        return frame != null
                && mouseX >= frame.getX() && mouseX < frame.getX() + frame.getWidth()
                && mouseY >= frame.getY() && mouseY < frame.getY() + frame.getHeight();
    }

    /**
     * その位置が、端末の画面の上に重なった窓(Mekanism の画面の窓など)に覆われているか。覆われていれば、検索欄・一覧の上と
     * しては扱わない(窓の下の品や欄を拾わない)。ふつうの端末は窓を持たない。
     */
    default boolean covered(Screen screen, double mouseX, double mouseY) {
        return false;
    }

    /**
     * 検索欄の、見えている枠(画面の背景の絵か欄が描く、検索語を囲む箱)の位置と大きさ(枠の線を含む)。同期を反転している
     * あいだの縁は、AE2 の端末と同じく、この 1 つ外に描く({@link SearchFrame})。欄の当たりの大きさと見えている枠は、
     * 端末ごとに違う(枠は背景の絵にあり、欄はその内側の字の場所だけを持つ)ので、端末ごとに背景の絵と欄の置き方を読んで
     * 決める。ふつうは欄の当たりの大きさをそのまま使う。
     */
    default Rect2i frame(EditBox field) {
        return new Rect2i(field.getX(), field.getY(), field.getWidth(), field.getHeight());
    }

    /** 検索欄に語を入れて、端末の一覧を絞り直す。 */
    void apply(Screen screen, EditBox field, String text);

    /**
     * マウスの下の、端末そのものの一覧の品から作る検索語(一覧の品の上でなければ null。一覧の品の上だが語を作れない
     * 品なら空の文字 —— 何もしない。ほかの品の検索へ落とさない)。
     *
     * @param modId true なら {@code @<名前空間>}、false なら今の言語の表示名
     */
    String hoveredListText(AbstractContainerScreen<?> screen, boolean modId);

    /** 端末そのものの「EMI と同期する」設定が入か(一時反転の前の値)。 */
    boolean nativeSynced(Screen screen);
}
