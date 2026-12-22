package gomacraft.utility.emirs.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.refinedmods.refinedstorage.api.network.node.grid.GridExtractMode;
import com.refinedmods.refinedstorage.api.resource.ResourceAmount;
import com.refinedmods.refinedstorage.api.resource.repository.ResourceRepository;
import com.refinedmods.refinedstorage.common.api.RefinedStorageClientApi;
import com.refinedmods.refinedstorage.common.api.grid.view.GridResource;
import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;
import com.refinedmods.refinedstorage.common.grid.AbstractCraftingGridContainerMenu;
import com.refinedmods.refinedstorage.common.grid.AbstractGridContainerMenu;
import com.refinedmods.refinedstorage.common.support.packet.c2s.C2SPackets;
import com.refinedmods.refinedstorage.common.support.resource.FluidResource;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.stack.EmiStackInteraction;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.client.QuickCraftKeys;
import gomacraft.utility.emirs.EmiRsFeatures;
import gomacraft.utility.emirs.RsQuickCraftSettings;
import gomacraft.utility.search.client.SearchHistoryOverlay;
import gomacraft.utility.settings.Settings;
import java.util.List;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/**
 * EMI の一覧のアイテムを、Refined Storage の格子を開いたまま 1 回の操作で手元へ・作る(#89)。操作と動きは AE2 の側
 * ({@code emiae.client.QuickCraft})と同じで、キーも共有する({@link QuickCraftKeys})。
 *
 * <ul>
 *   <li><b>中クリック</b>: 自動クラフトできるアイテムなら、Refined Storage の自動クラフトの画面を開く(数はそこで決める)。</li>
 *   <li><b>Alt + クリック</b>: 在庫があれば 1 スタックをインベントリへ(Refined Storage の格子の Shift + クリックと同じ取り出し)。
 *       無くて作れるなら、1 個(液体は 1 バケツ)の数で自動クラフトの画面を開く。</li>
 *   <li><b>Alt + Shift + クリック</b>: 作れるなら 1 スタック分(液体は 64 バケツ)の数で自動クラフトの画面を開く。作れなくて在庫が
 *       あれば取り出す。</li>
 *   <li>在庫も自動クラフトも無く、作業台のレシピで材料がそろう品は {@link RsGridCraft}(作業台の格子に並べる。設定で作る
 *       ところまで。#108)。</li>
 *   <li>Alt + クリックは設定 {@link RsQuickCraftSettings#ALT_CLICK} が入のときだけ。設定 {@link RsQuickCraftSettings#SKIP_CONFIRM}
 *       が入なら、画面を開かずに作り始める(始められなければ画面を開く —— {@link #onResponse})。</li>
 * </ul>
 *
 * <p>通信は Refined Storage 自身のもの(格子の取り出し・自動クラフトの依頼)だけを使う。サーバの側の確かめ(格子が
 * ネットワークにつながっているか・権限)は Refined Storage がする。格子が無効(電力切れ・範囲の外)の間は何もしない。
 * ⚠ 公式の EMI の統合(Refined Storage - EMI Integration)は、EMI の一覧のクリックを使わない(レシピの「+」・格子の品の
 * 引き当て・ドラッグだけ)ので、操作は重ならない。
 */
public final class RsQuickCraft {
    /** 飛ばして作り始めた依頼(その返事で、始められなければ画面を開く)。 */
    private record Pending(UUID id, PlatformResourceKey key, long amount, long deadline) {
    }

    private static final long PENDING_MS = 10000;
    private static final long BUCKET = 1000;
    private static Pending pending;

    private enum Gesture {
        AMOUNT,
        QUICK
    }

    private RsQuickCraft() {
    }

    public static void init(IEventBus modBus) {
        Settings.client().register(RsQuickCraftSettings.ALT_CLICK);
        Settings.client().register(RsQuickCraftSettings.SKIP_CONFIRM);
        modBus.addListener(RegisterKeyMappingsEvent.class,
                event -> Features.guard(EmiRsFeatures.QUICK_CRAFT, () -> QuickCraftKeys.register(event)));
        Features.registry().onActiveChange(EmiRsFeatures.QUICK_CRAFT, active -> pending = null);
    }

    /** EMI がクリックを扱う前に呼ばれる(mixin)。扱ったら true(EMI には渡さない)。 */
    public static boolean onMouseClicked(double mouseX, double mouseY, int button) {
        if (SearchHistoryOverlay.isOverShownWindow(mouseX, mouseY)) {
            return false;
        }
        Gesture gesture = gestureOf(InputConstants.Type.MOUSE.getOrCreate(button));
        return gesture != null && handle(EmiApi.getHoveredStack((int) mouseX, (int) mouseY, false), gesture);
    }

    /** EMI がキーを扱う前に呼ばれる(mixin)。キーボードに割り当て直したとき用。 */
    public static boolean onKeyPressed(int keyCode, int scanCode) {
        if (SearchHistoryOverlay.isMouseOverShownWindow()) {
            return false;
        }
        Gesture gesture = gestureOf(InputConstants.getKey(keyCode, scanCode));
        return gesture != null && handle(EmiApi.getHoveredStack(false), gesture);
    }

    private static Gesture gestureOf(InputConstants.Key key) {
        if (QuickCraftKeys.KEY.isActiveAndMatches(key)) {
            return Settings.client().get(RsQuickCraftSettings.ALT_CLICK) ? Gesture.QUICK : null;
        }
        if (QuickCraftKeys.AMOUNT_KEY.isActiveAndMatches(key)) {
            return Gesture.AMOUNT;
        }
        return null;
    }

    private static boolean handle(EmiStackInteraction hovered, Gesture gesture) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof AbstractGridContainerMenu menu)) {
            return false;
        }
        if (hovered == null || hovered.isEmpty()) {
            return false;
        }
        PlatformResourceKey key = RsStockBadges.keyOf(hovered.getStack());
        ResourceRepository<GridResource> repository = menu.getRepository();
        if (key == null || repository == null) {
            return false;
        }
        if (!menu.isActive()) {
            // 格子が無効の間は、Refined Storage の格子と同じく何もしない(操作は EMI へも渡さない)
            return true;
        }
        boolean stored = repository.getAmount(key) > 0;
        boolean craftable = repository.isSticky(key);
        pending = null;
        // 作業台のレシピで作った 1 回分を持ち物へ移している途中は、次の操作を断る(待ちを捨てると品がカーソルに残る)。
        // それ以外の格子の待ち(出来上がりの待ち)は捨てる(残すと、この操作の後で前の操作が作ってしまう)
        if (Features.guard(EmiRsFeatures.GRID_CRAFT, RsGridCraft::refuseWhileMoving, false)) {
            return true;
        }
        Features.guard(EmiRsFeatures.GRID_CRAFT, RsGridCraft::cancelPending);
        if (gesture == Gesture.AMOUNT) {
            if (craftable) {
                openPreview(key, unit(key));
            } else {
                say(mc, "gomacraft_utility.rs_quick_craft.no_pattern", hovered);
            }
            return true;
        }
        boolean bulk = Screen.hasShiftDown();
        // 持ち物へ取り出せるのはアイテムだけ(液体は入れ物が要る)
        boolean canTake = stored && key instanceof ItemResource;
        if (canTake && (!bulk || !craftable)) {
            C2SPackets.sendGridExtract(key, GridExtractMode.ENTIRE_RESOURCE, false);
            return true;
        }
        if (craftable) {
            long amount = bulk ? stackSize(key) : unit(key);
            if (Settings.client().get(RsQuickCraftSettings.SKIP_CONFIRM)) {
                UUID id = UUID.randomUUID();
                pending = new Pending(id, key, amount, Util.getMillis() + PENDING_MS);
                C2SPackets.sendAutocraftingRequest(id, key, amount, false);
            } else {
                openPreview(key, amount);
            }
            return true;
        }
        // 在庫も自動クラフトも無いが、作業台のレシピで材料がそろうなら、作業台の格子に並べる(RsGridCraft)
        if (!stored && key instanceof ItemResource && menu instanceof AbstractCraftingGridContainerMenu craftingMenu
                && Features.guard(EmiRsFeatures.GRID_CRAFT, () -> RsGridCraft.tryStart(craftingMenu, hovered.getStack()),
                        false)) {
            return true;
        }
        say(mc, stored ? "gomacraft_utility.rs_quick_craft.not_an_item" : "gomacraft_utility.rs_quick_craft.unavailable",
                hovered);
        return true;
    }

    /**
     * Refined Storage の自動クラフトの依頼の返事の頭から呼ばれる(mixin)。飛ばして作り始めた依頼が始められなかったら、
     * その数で自動クラフトの画面を開く(足りない材料が見える)。
     */
    public static void onResponse(UUID id, boolean success) {
        Pending p = pending;
        if (p == null || !p.id().equals(id)) {
            return;
        }
        pending = null;
        if (!success && Util.getMillis() <= p.deadline()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.player.containerMenu instanceof AbstractGridContainerMenu) {
                openPreview(p.key(), p.amount());
            }
        }
    }

    private static void openPreview(PlatformResourceKey key, long amount) {
        RefinedStorageClientApi.INSTANCE.openAutocraftingPreview(List.of(new ResourceAmount(key, amount)),
                Minecraft.getInstance().screen);
    }

    private static void say(Minecraft mc, String translationKey, EmiStackInteraction hovered) {
        // 鍵にできた枠は 1 つの品だけ({@link RsStockBadges#keyOf})
        mc.player.displayClientMessage(
                Component.translatable(translationKey, hovered.getStack().getEmiStacks().get(0).getName()), true);
    }

    /** 1 個(液体は 1 バケツ)。 */
    private static long unit(PlatformResourceKey key) {
        return key instanceof FluidResource ? BUCKET : 1;
    }

    /** 1 スタック(液体は 64 バケツ)。 */
    private static long stackSize(PlatformResourceKey key) {
        if (key instanceof ItemResource item) {
            return Math.max(1, item.toItemStack().getMaxStackSize());
        }
        return 64 * BUCKET;
    }
}
