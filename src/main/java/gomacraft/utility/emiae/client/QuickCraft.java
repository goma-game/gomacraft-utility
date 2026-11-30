package gomacraft.utility.emiae.client;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.me.crafting.CraftAmountScreen;
import appeng.client.gui.widgets.NumberEntryWidget;
import appeng.helpers.InventoryAction;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.common.IClientRepo;
import appeng.menu.me.common.MEStorageMenu;
import appeng.menu.me.items.CraftingTermMenu;
import com.mojang.blaze3d.platform.InputConstants;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiStackInteraction;
import dev.emi.emi.runtime.EmiFavorite;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.EmiAeFeatures;
import gomacraft.utility.emiae.QuickCraftSettings;
import gomacraft.utility.mixin.emi_ae_quick_craft.CraftAmountScreenAccessor;
import gomacraft.utility.mixin.emi_ae_quick_craft.NumberEntryWidgetAccessor;
import gomacraft.utility.search.client.SearchHistoryOverlay;
import gomacraft.utility.settings.Settings;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * EMI の一覧のアイテムを、AE のターミナルを開いたまま 1 回の操作で手元へ・作る(持ち主の決定)。
 * 操作は操作の設定で変えられ、キーボードのキーに割り当て直してもよい(そのときはアイテムの上でそのキーを押す)。
 *
 * <ul>
 *   <li><b>中クリック</b>({@link #AMOUNT_KEY}。AE2 のターミナルと同じ): 作れるアイテムなら、AE2 のクラフトの数の画面を開く
 *       (数を決めて確定すると計画の画面へ)。</li>
 *   <li><b>Alt + クリック</b>({@link #KEY}): アイテムの在庫があれば 1 スタックをインベントリへ。無くて作れるなら、数の画面を開き、
 *       1 個を入れて止める(入力欄に焦点があり、すぐ打ち替えられる。Enter で計画の画面へ進むのは AE2 のまま)。</li>
 *   <li><b>Alt + Shift + クリック</b>: 作れるなら数の画面を開き、1 スタック分を入れて止める。作れなくて在庫があれば取り出す。</li>
 *   <li>Alt + クリック・Alt + Shift + クリックは、設定 {@link QuickCraftSettings#ALT_CLICK}(既定は入)が入のときだけ効く。</li>
 *   <li>設定 {@link QuickCraftSettings#SKIP_CONFIRM}(既定は切)を入にしたときだけ、数の画面も計画の画面も飛ばして
 *       「すぐ始める」で作る(材料が足りなければ計画の画面が残る)。</li>
 *   <li>パターンが無く、作業台のレシピで材料が揃うアイテムは {@link GridCraft}(クラフト端末の枠に並べる。設定で作るところまで)。</li>
 *   <li>EMI の欄(クラフト履歴・作れるもの・お気に入り)のレシピの項目も、動きは同じ。{@link GridCraft} に並べるところだけ、
 *       先にその項目のレシピで試す(機能 {@code emi_ae_sidebar_craft})。</li>
 * </ul>
 *
 * <p>通信は AE2 自身のもの({@code MEInteractionPacket}・{@code ConfirmAutoCraftPacket})だけを使う。サーバの
 * 側の確かめ(ターミナルにつながっているか・電力)は AE2 がする。⚠ EMI の手持ち(EmiPlayerInventory)には何も入れない。
 * ⚠ EMI の既定の操作で中クリックを使うのは Ctrl + 中クリック(チートの 1 個をカーソルへ)だけで、素の中クリックとは
 * ぶつからない(EMI 1.1.24 の {@code EmiConfig})。
 */
public final class QuickCraft {
    /** キーは Refined Storage の側と共有する({@link QuickCraftKeys})。 */
    public static final KeyMapping KEY = QuickCraftKeys.KEY;
    /** 数を決めて作る(AE2 の端末の中クリックと同じ)。 */
    public static final KeyMapping AMOUNT_KEY = QuickCraftKeys.AMOUNT_KEY;

    /** 依頼してから数の画面が開くまで待つ時間。 */
    private static final long PENDING_MS = 3000;

    /**
     * 依頼の待ち。{@code screen} は、依頼の後に最初に見た数の画面(その画面のアイテムが違えば、手で開いた別の画面なので諦める。
     * 依頼の後に開いた画面だけを押す)。{@code autoStart} が偽なら、数を入れて数の画面で止まる(人が確定する)。
     */
    private record Pending(AEKey key, int amount, boolean autoStart, long deadline, CraftAmountScreen screen) {
        Pending seen(CraftAmountScreen s) {
            return new Pending(key, amount, autoStart, deadline, s);
        }
    }

    private enum Gesture {
        /** 中クリック: 数の画面を開くだけ。 */
        AMOUNT,
        /** Alt + クリック(Shift の有無は押したときに見る)。 */
        QUICK
    }

    private static Pending pending;

    private QuickCraft() {
    }

    /** 機能の初期化(画面の側だけ)。 */
    public static void init(IEventBus modBus) {
        Settings.client().register(QuickCraftSettings.ALT_CLICK);
        Settings.client().register(QuickCraftSettings.SKIP_CONFIRM);
        modBus.addListener(RegisterKeyMappingsEvent.class,
                event -> Features.guard(EmiAeFeatures.QUICK_CRAFT, () -> QuickCraftKeys.register(event)));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
                event -> Features.guard(EmiAeFeatures.QUICK_CRAFT, QuickCraft::tick));
        // 設定の画面で止めた: 数の画面への数の入れの待ちを捨てる(止めている間は tick が走らず、期限で捨てられない)
        Features.registry().onActiveChange(EmiAeFeatures.QUICK_CRAFT, active -> pending = null);
    }

    /** EMI がクリックを扱う前に呼ばれる(mixin)。この操作で扱ったら true(EMI には渡さない)。 */
    public static boolean onMouseClicked(double mouseX, double mouseY, int button) {
        // 検索語の履歴のウィンドウの上は、そちらの操作(中クリックでお気に入り、など)。EMI の入口の中の順に依らずに譲る
        if (SearchHistoryOverlay.isOverShownWindow(mouseX, mouseY)) {
            return false;
        }
        Gesture gesture = gestureOf(InputConstants.Type.MOUSE.getOrCreate(button));
        return gesture != null && handle(EmiApi.getHoveredStack((int) mouseX, (int) mouseY, false), gesture);
    }

    /** EMI がキーを扱う前に呼ばれる(mixin)。キーボードに割り当て直したとき用。扱ったら true。 */
    public static boolean onKeyPressed(int keyCode, int scanCode) {
        if (SearchHistoryOverlay.isMouseOverShownWindow()) {
            return false;
        }
        Gesture gesture = gestureOf(InputConstants.getKey(keyCode, scanCode));
        return gesture != null && handle(EmiApi.getHoveredStack(false), gesture);
    }

    /** 押されたものがどの操作か(どれでもなければ null)。修飾キーの付く Alt + クリックを先に見る。 */
    private static Gesture gestureOf(InputConstants.Key key) {
        if (KEY.isActiveAndMatches(key)) {
            // 切のときは、Alt + クリックを EMI へそのまま通す(下の中クリックの割り当てにも当てない)
            return Settings.client().get(QuickCraftSettings.ALT_CLICK) ? Gesture.QUICK : null;
        }
        // 修飾キー無しの割り当ては、Ctrl などを押している間は当たらない(Ctrl + 中クリックは EMI のチートに残る)
        if (AMOUNT_KEY.isActiveAndMatches(key)) {
            return Gesture.AMOUNT;
        }
        return null;
    }

    private static boolean handle(EmiStackInteraction hovered, Gesture gesture) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof MEStorageMenu menu)) {
            return false;
        }
        if (hovered == null || hovered.isEmpty()) {
            return false;
        }
        AEKey key = StockBadges.keyOf(hovered.getStack());
        IClientRepo repo = menu.getClientRepo();
        if (key == null || repo == null) {
            return false;
        }
        GridInventoryEntry entry = find(repo, key);
        boolean stored = entry != null && entry.getStoredAmount() > 0;
        boolean craftable = entry != null && entry.isCraftable();

        // 前の Alt + クリックの待ち(数の画面へ数を入れて確定する)を捨てる。残すと、この操作で開いた数の画面へ
        // 前の数が入って確定してしまう
        pending = null;
        // 作業台のレシピで作った 1 回分を持ち物へ移している途中は、次の操作を断る(待ちを捨てると品がカーソルに残る)。
        // それ以外の GridCraft の待ち(出来上がりの待ち)は捨てる(残すと、この操作の後で前の操作が作ってしまう)
        if (Features.guard(EmiAeFeatures.GRID_CRAFT, GridCraft::refuseWhileMoving, false)) {
            return true;
        }
        Features.guard(EmiAeFeatures.GRID_CRAFT, GridCraft::cancelPending);
        if (gesture == Gesture.AMOUNT) {
            if (craftable) {
                // AE2 の端末の中クリックと同じ: 数の画面 → 確定で計画の画面
                menu.handleInteraction(entry.getSerial(), InventoryAction.AUTO_CRAFT);
            } else {
                say(mc, "gomacraft_utility.ae_quick_craft.no_pattern", key);
            }
            return true;
        }

        boolean bulk = Screen.hasShiftDown();
        // AE2 の Shift + クリックはアイテムにしか効かない(液体などは黙って飲まれる)
        boolean canTake = stored && key instanceof AEItemKey;
        if (canTake && (!bulk || !craftable)) {
            menu.handleInteraction(entry.getSerial(), InventoryAction.SHIFT_CLICK);
            return true;
        }
        if (craftable) {
            int amount = bulk ? stackSize(key) : unit(key);
            boolean autoStart = Settings.client().get(QuickCraftSettings.SKIP_CONFIRM);
            pending = new Pending(key, amount, autoStart, System.currentTimeMillis() + PENDING_MS, null);
            menu.handleInteraction(entry.getSerial(), InventoryAction.AUTO_CRAFT);
            return true;
        }
        // パターンは無いが、作業台のレシピで材料が揃うなら、クラフト端末の枠で作る(GridCraft)
        if (!stored && menu instanceof CraftingTermMenu craftingMenu
                && Features.guard(EmiAeFeatures.GRID_CRAFT, () -> gridCraft(craftingMenu, hovered), false)) {
            return true;
        }
        say(mc, stored ? "gomacraft_utility.ae_quick_craft.not_an_item" : "gomacraft_utility.ae_quick_craft.unavailable",
                key);
        return true;
    }

    /**
     * 作業台のレシピで枠に並べる。EMI の欄(クラフト履歴・作れるもの・お気に入り)のレシピの項目なら、先にその項目の
     * レシピで試す(機能 {@code emi_ae_sidebar_craft})。並べられなければ、出来上がりの品からレシピを探す(一覧と同じ)。
     */
    private static boolean gridCraft(CraftingTermMenu menu, EmiStackInteraction hovered) {
        // EMI は欄の項目を、項目({@code EmiFavorite})そのままで渡す(EMI 1.1.24 の
        // {@code EmiScreenManager#getHoveredStack} の SidebarEmiStackInteraction)。木の一括の項目は除く
        if (hovered.getStack() instanceof EmiFavorite favorite && !(favorite instanceof EmiFavorite.Synthetic)
                && favorite.getRecipe() != null) {
            EmiRecipe recipe = favorite.getRecipe();
            if (Features.guard(EmiAeFeatures.SIDEBAR_CRAFT, () -> GridCraft.tryRecipe(menu, recipe), false)) {
                return true;
            }
        }
        return GridCraft.tryStart(menu, hovered.getStack());
    }

    private static void say(Minecraft mc, String translationKey, AEKey key) {
        mc.player.displayClientMessage(Component.translatable(translationKey, key.getDisplayName()), true);
    }

    /**
     * 依頼したアイテムの数の画面が開いたら、数を入れる。{@code autoStart} が偽なら、確定せずに数の画面で止まり
     * (入力欄に焦点を置く。人が打ち替えて確定する)、真なら確定して「すぐ始める」で作り始める。
     */
    private static void tick() {
        Pending p = pending;
        if (p == null) {
            return;
        }
        if (System.currentTimeMillis() > p.deadline()) {
            pending = null;
            return;
        }
        if (!(Minecraft.getInstance().screen instanceof CraftAmountScreen screen)) {
            return;
        }
        if (p.screen() == null) {
            p = p.seen(screen);
            pending = p;
        } else if (p.screen() != screen) {
            // 依頼の後に見た画面とは別の数の画面(閉じて手で開き直した): 押さない
            pending = null;
            return;
        }
        GenericStack what = screen.getMenu().getWhatToCraft();
        // 数の画面の中身はサーバから少し遅れて届く。届くまで待ち、アイテムが違えば諦める
        if (what == null) {
            return;
        }
        if (!p.key().equals(what.what())) {
            pending = null;
            return;
        }
        if (!p.autoStart()) {
            // AE2 は描画のときに初めの数を入れる(1 回だけ)。その前に入れると上書きされるので、入れ終わるまで待つ
            CraftAmountScreenAccessor access = (CraftAmountScreenAccessor) screen;
            if (!access.gomacraftUtility$amountInitialized()) {
                return;
            }
            pending = null;
            NumberEntryWidget entry = access.gomacraftUtility$amountToCraft();
            entry.setLongValue(p.amount());
            screen.setFocused(((NumberEntryWidgetAccessor) entry).gomacraftUtility$textField());
            return;
        }
        pending = null;
        screen.getMenu().confirm(p.amount(), false, true);
    }

    private static GridInventoryEntry find(IClientRepo repo, AEKey key) {
        for (GridInventoryEntry entry : repo.getAllEntries()) {
            if (key.equals(entry.getWhat())) {
                return entry;
            }
        }
        return null;
    }

    /** 1 個(液体などは 1 単位 = バケツ 1 杯。AE2 の数の画面の初めの値と同じ)。 */
    private static int unit(AEKey key) {
        return Math.max(1, (int) Math.min(Integer.MAX_VALUE, key.getAmountPerUnit()));
    }

    /** 1 スタック(液体などは 64 単位)。 */
    private static int stackSize(AEKey key) {
        if (key instanceof AEItemKey item) {
            return Math.max(1, item.getMaxStackSize());
        }
        return (int) Math.min(Integer.MAX_VALUE, 64L * unit(key));
    }
}
