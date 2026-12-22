package gomacraft.utility.emirft.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.EmiStackInteraction;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.StockIndex;
import gomacraft.utility.emiae.client.QuickCraftKeys;
import gomacraft.utility.emirft.EmiRftFeatures;
import gomacraft.utility.emirft.net.RftStockPayloads;
import gomacraft.utility.search.client.SearchHistoryOverlay;
import mcjty.lib.container.ContainerFactory;
import mcjty.lib.tileentity.GenericTileEntity;
import mcjty.rftoolsstorage.modules.scanner.blocks.StorageScannerContainer;
import mcjty.rftoolsstorage.modules.scanner.blocks.StorageScannerTileEntity;
import mcjty.rftoolsstorage.modules.scanner.network.PacketRequestItem;
import mcjty.rftoolsstorage.setup.RFToolsStorageMessages;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/**
 * EMI の一覧の品を、RFTools Storage のストレージ スキャナーの画面を開いたまま、1 回の操作で取り出す(#132)。操作のキーは
 * ほかの端末の側と共有する({@link QuickCraftKeys}。既定は Alt + 左クリック)。どれが動くかは開いている画面で決まる。
 *
 * <ol>
 *   <li>在庫に在れば、スキャナーの画面の一覧の品を押したのと同じ RFTools 自身の通信({@code PacketRequestItem})で
 *       1 スタックを取り出す。倉庫の指定は「全部」({@code (-1, -1, -1)}。サーバは経路に入れた倉庫から集める ——
 *       {@code StorageScannerTileEntity#requestStack}。画面の一覧は、選んだ倉庫が無いと取り出さないので、ここでは選びに
 *       依らない「全部」を使う)。品はスキャナーの出口の欄に出る(RFTools の設定 {@code requestStraightToInventory} が入なら、
 *       入るかぎり持ち物へ)。</li>
 *   <li>在庫に無くて、スキャナーのクラフト マネージャーが作れるなら、同じ通信の「作る」で頼む(1 個。Shift + Alt なら
 *       1 スタック)。</li>
 *   <li>どちらでもなく、作業台のレシピがあるなら、スキャナーの作業台の格子へ並べる({@link RftGridCraft})。</li>
 * </ol>
 *
 * <p>在庫と「作れる」は、在庫数の札と同じ答え({@link RftRemoteStock})で決める。答えがまだ無い品は、取り違えないよう知らせて
 * 止める。数を決めて作る操作(中クリック)は扱わず、EMI に渡す。
 *
 * <p>既知の限界: サーバは、出口の欄に別の品が在る・スキャナーの電力が足りないとき、何も言わずに取り出さない。出口の欄は画面の
 * 側で先に見て知らせるが、電力は見ない。在るかは品と付加のデータの完全一致で探す(EMI の品は付加のデータを持たないことが
 * 多いので、名前を付けた品・中身を持つ品は、EMI の一覧からは取り出せない)。
 */
public final class RftQuickTake {
    /** 「全部の倉庫」を表す位置(スキャナーの画面の「全部」の行と同じ)。 */
    static final BlockPos ALL = new BlockPos(-1, -1, -1);

    private RftQuickTake() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class,
                event -> Features.guard(EmiRftFeatures.QUICK_TAKE, () -> QuickCraftKeys.register(event)));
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
        StorageScannerContainer menu = RftStockBadges.openMenu();
        if (mc.player == null || menu == null || hovered == null || hovered.isEmpty()) {
            return false;
        }
        StorageScannerTileEntity scanner = scanner(menu);
        EmiStack stack = RftStockBadges.singleStack(hovered.getStack());
        if (scanner == null || stack == null) {
            return false;
        }
        ItemStack wanted = stack.getItemStack();
        RftStockPayloads.Key key = RftStockPayloads.Key.of(wanted);
        if (key == null) {
            return false;
        }
        long now = Util.getMillis();
        if (!queryable(mc) || RftRemoteStock.unreachable()) {
            // 在庫を問えない(在庫数・問いの口の機能を切ってある・サーバにこの Mod が無い・サーバがスキャナーに届かないと
            // 答えた): 在るかを分けられないので、取り出しだけを頼む(無ければサーバは何もしない)。出口の欄は先に見る
            if (outputBusy(menu, wanted)) {
                say("gomacraft_utility.rft_quick_take.output_busy", stack);
                return true;
            }
            request(scanner, key, false);
            return true;
        }
        StockIndex.Stock stock = RftRemoteStock.get(key, now);
        boolean answered = stock != null || RftRemoteStock.answered(key, now);
        if (stock != null && stock.stored() > 0) {
            if (outputBusy(menu, wanted)) {
                say("gomacraft_utility.rft_quick_take.output_busy", stack);
                return true;
            }
            request(scanner, key, false);
            return true;
        }
        if (stock != null && stock.craftable()) {
            request(scanner, key, true);
            return true;
        }
        if (!answered) {
            // 答えがまだ無い(画面を開いた直後など): 在るのに格子へ並べる取り違えをしない
            say("gomacraft_utility.rft_quick_take.counting", stack);
            return true;
        }
        // 在庫にも「作れる」にも無い品: 作業台のレシピで格子へ並べる
        if (Features.guard(EmiRftFeatures.GRID_CRAFT, () -> RftGridCraft.tryStart(menu, scanner, hovered.getStack()), false)) {
            return true;
        }
        say("gomacraft_utility.rft_quick_take.not_stored", stack);
        return true;
    }

    private static boolean queryable(Minecraft mc) {
        // 問いを送るのは在庫数の札の描画(emi_rft_stock)なので、その機能も要る
        return Features.registry().isOn(EmiRftFeatures.STOCK) && Features.registry().isOn(EmiRftFeatures.STOCK_QUERY)
                && mc.getConnection() != null
                && mc.getConnection().hasChannel(RftStockPayloads.Query.TYPE);
    }

    /** 画面が持つスキャナー(携帯のタブレットで開いたときは、本物の次元と位置を持つ控え)。 */
    static StorageScannerTileEntity scanner(StorageScannerContainer menu) {
        GenericTileEntity be = menu.getBe();
        return be instanceof StorageScannerTileEntity scanner ? scanner : null;
    }

    /**
     * スキャナーの画面の一覧の品を押したのと同じ通信({@code GuiStorageScanner#requestItem} と同じ形)。取り出しは 1 スタック
     * (数 -1。サーバが品の 1 スタックの数に読み替える)。作らせるのは 1 個、Shift + Alt なら 1 スタック(作る側も -1 を 1 スタック
     * に読み替える —— {@code requestCraft})。
     */
    private static void request(StorageScannerTileEntity scanner, RftStockPayloads.Key key, boolean craft) {
        int amount = craft && !Screen.hasShiftDown() ? 1 : -1;
        RFToolsStorageMessages.sendToServer(PacketRequestItem.create(scanner.getDimension(),
                scanner.getStorageScannerPos(), ALL, key.toStack(), amount, craft));
    }

    /** スキャナーの出口の欄に別の品が在るか(サーバは何も言わずに取り出さない)。 */
    private static boolean outputBusy(StorageScannerContainer menu, ItemStack wanted) {
        Slot out = menu.getSlotByInventoryAndIndex(ContainerFactory.CONTAINER_CONTAINER, StorageScannerContainer.SLOT_OUT);
        if (out == null || !out.hasItem()) {
            return false;
        }
        ItemStack held = out.getItem();
        return !ItemStack.isSameItemSameComponents(held, wanted) || held.getCount() >= held.getMaxStackSize();
    }

    private static void say(String translationKey, EmiStack stack) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.translatable(translationKey, stack.getName()), true);
        }
    }
}
