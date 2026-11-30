package gomacraft.utility.emicreate.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.packager.InventorySummary;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.EmiStackInteraction;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.client.QuickCraftKeys;
import gomacraft.utility.emicreate.EmiCreateFeatures;
import gomacraft.utility.mixin.emi_create_order.StockKeeperRequestScreenOrderAccessor;
import gomacraft.utility.search.client.SearchHistoryOverlay;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/**
 * EMI の一覧の品を、Create の Stock Keeper の画面(在庫の要求の画面)を開いたまま、1 回の操作でその画面の注文の欄へ足す(#125)。
 * 操作のキーはほかの仕組みと共有する({@link QuickCraftKeys}。既定は Alt + 左クリック)。どれが動くかは開いている画面で決まる。
 *
 * <p>Create の端末は「注文して、荷物で配達される」作りで、手元へ即時に取り出す口が無い。だからここでは注文の欄へ足すだけで、
 * <b>送らない</b>。送るのは、Create の画面の送信のボタン(か Shift + Enter)をプレイヤーが押したときだけ。宛先(住所)も
 * Create の画面の欄のまま。誤って大量に注文しないよう、足す量は Create の画面の品を左クリックしたときと同じにする。
 * <ul>
 *   <li>1 回で 1 個。Shift を押していれば 1 スタック(Create の画面の左クリックと同じ。Create の Ctrl の 10 個は、Alt と
 *       重ねると AltGr の配列で誤るので持たない)。</li>
 *   <li>足した後の数は在庫の数まで(在庫より多くは足さない)。</li>
 *   <li>注文の欄に並べられる品の種類は Create の画面の列の数まで。埋まっていれば知らせて止める。</li>
 *   <li>在庫に無い品・在庫の写しがまだ届いていないとき・在庫の数まで注文に入っているときは、それぞれ別の文で知らせて
 *       止める(EMI には渡さない)。</li>
 *   <li>クリップボードの一覧で開いた画面(注文の欄を Create が一覧から作り直す)では足さない。</li>
 * </ul>
 * 注文の欄の数を減らす・消すのは、Create の画面のまま(注文の欄の品の右クリックなど)。
 *
 * <p>足し方は Create の画面の左クリックの扱い({@code StockKeeperRequestScreen#mouseClicked} の品の枠の分岐)を写した。
 * 出典: Create(https://github.com/Creators-of-Create/Create、tag mc1.21.1-6.0.10、MIT License)。
 *
 * <p>中クリック(数を決めて作る)は扱わず、EMI に渡す(Create に自動クラフトの依頼の口は無い)。
 */
public final class CreateQuickOrder {
    private CreateQuickOrder() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class,
                event -> Features.guard(EmiCreateFeatures.ORDER, () -> QuickCraftKeys.register(event)));
    }

    /** EMI がクリックを扱う前に呼ばれる(mixin)。扱ったら true(EMI には渡さない)。 */
    public static boolean onMouseClicked(double mouseX, double mouseY, int button) {
        if (SearchHistoryOverlay.isOverShownWindow(mouseX, mouseY)
                || !QuickCraftKeys.KEY.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(button))) {
            return false;
        }
        return handle(EmiApi.getHoveredStack((int) mouseX, (int) mouseY, false));
    }

    /** EMI がキーを扱う前に呼ばれる(mixin)。キーボードに割り当て直したとき用。 */
    public static boolean onKeyPressed(int keyCode, int scanCode) {
        if (SearchHistoryOverlay.isMouseOverShownWindow()
                || !QuickCraftKeys.KEY.isActiveAndMatches(InputConstants.getKey(keyCode, scanCode))) {
            return false;
        }
        return handle(EmiApi.getHoveredStack(false));
    }

    private static boolean handle(EmiStackInteraction hovered) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.screen instanceof StockKeeperRequestScreen screen)) {
            return false;
        }
        if (hovered == null || hovered.isEmpty()) {
            return false;
        }
        EmiStack stack = CreateStockBadges.singleStack(hovered.getStack());
        if (stack == null || !(stack.getKey() instanceof Item)) {
            return false;
        }
        ItemStack wanted = stack.getItemStack();
        if (wanted.isEmpty()) {
            return false;
        }
        if (screen.isSchematicListMode()) {
            notice(mc, Component.translatable("gomacraft_utility.create_order.list_mode"));
            return true;
        }
        InventorySummary summary = CreateStockBadges.openSummary();
        if (summary == null) {
            // 画面を開いた直後で、在庫の写しがまだ届いていない(「在庫に無い」とは言えない)
            notice(mc, Component.translatable("gomacraft_utility.create_order.loading"));
            return true;
        }
        int stock = CreateStockBadges.countOf(summary, wanted);
        if (stock <= 0) {
            notice(mc, Component.translatable("gomacraft_utility.create_order.not_stored", stack.getName()));
            return true;
        }
        int transfer = Screen.hasShiftDown() ? wanted.getMaxStackSize() : 1;
        int columns = ((StockKeeperRequestScreenOrderAccessor) screen).gomacraftUtility$cols();
        add(screen.itemsToOrder, wanted, stock, transfer, columns, mc);
        return true;
    }

    /** 注文の欄へ足す(Create の画面の品の左クリックと同じ形)。 */
    private static void add(List<BigItemStack> order, ItemStack wanted, int stock, int transfer, int columns,
            Minecraft mc) {
        BigItemStack existing = null;
        for (BigItemStack entry : order) {
            if (ItemStack.isSameItemSameComponents(wanted, entry.stack)) {
                existing = entry;
                break;
            }
        }
        if (existing == null) {
            if (order.size() >= columns) {
                notice(mc, Component.translatable("gomacraft_utility.create_order.full"));
                return;
            }
            order.add(existing = new BigItemStack(wanted.copyWithCount(1), 0));
            playUiSound(mc, SoundEvents.WOOL_STEP, 0.75f, 1.2f);
            playUiSound(mc, SoundEvents.BAMBOO_WOOD_STEP, 0.75f, 0.8f);
        }
        int current = existing.count;
        int added = Math.max(0, Math.min(transfer, stock - current));
        if (added == 0) {
            // 在庫の数まで注文に入っている(黙って何もしないと、効いていないように見える)
            notice(mc, Component.translatable("gomacraft_utility.create_order.all_ordered", wanted.getHoverName()));
            return;
        }
        existing.count = current + added;
    }

    /** Create の画面の {@code playUiSound} と同じ鳴らし方。 */
    private static void playUiSound(Minecraft mc, SoundEvent sound, float volume, float pitch) {
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume * 0.25f));
    }

    private static void notice(Minecraft mc, Component text) {
        if (mc.player != null) {
            mc.player.displayClientMessage(text, true);
        }
    }
}
