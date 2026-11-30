package gomacraft.utility.emiit.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.EmiStackInteraction;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.client.QuickCraftKeys;
import gomacraft.utility.emiit.EmiItFeatures;
import gomacraft.utility.emiit.ItQuickCraftSettings;
import gomacraft.utility.search.client.SearchHistoryOverlay;
import gomacraft.utility.settings.Settings;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.cyclops.commoncapabilities.api.ingredient.IIngredientMatcher;
import org.cyclops.commoncapabilities.api.ingredient.IngredientComponent;
import org.cyclops.integratedterminals.api.terminalstorage.TerminalClickType;
import org.cyclops.integratedterminals.core.client.gui.CraftingOptionGuiData;
import org.cyclops.integratedterminals.core.terminalstorage.TerminalStorageLatencySimulation;
import org.cyclops.integratedterminals.core.terminalstorage.TerminalStorageTabIngredientComponentClient;
import org.cyclops.integratedterminals.core.terminalstorage.crafting.HandlerWrappedTerminalCraftingOption;
import org.cyclops.integratedterminals.inventory.container.ContainerTerminalStorageBase;
import org.cyclops.integratedterminals.network.packet.TerminalStorageIngredientSlotClickPacket;

/**
 * EMI の一覧のアイテムを、Integrated Terminals の端末を開いたまま 1 回の操作で手元へ・作る(#94)。操作は AE2・Refined
 * Storage の側({@code emiae.client.QuickCraft}・{@code emirs.client.RsQuickCraft})と同じで、キーも共有する
 * ({@link QuickCraftKeys})。どれが動くかは開いている端末で決まる。
 *
 * <ul>
 *   <li><b>中クリック</b>: 作れるアイテムなら、Integrated Terminals の数を決める画面を開く(端末の中で作れる品を押したときと同じ)。</li>
 *   <li><b>Alt + クリック</b>: 在庫があれば 1 スタックをインベントリへ(端末の Shift + クリックと同じ取り出し)。無くて作れるなら、
 *       1 回分の計画の画面を開く(足りない材料が見える。端末の中で作れる品を Shift + クリックしたときと同じ)。</li>
 *   <li><b>Alt + Shift + クリック</b>: 作れるなら数を決める画面を開く。作れなくて在庫があれば取り出す。</li>
 *   <li>在庫もクラフトの候補も無く、作業台のレシピで材料がそろう品は {@link ItGridCraft}(作業台つきのタブの格子に並べる。
 *       設定で作るところまで。#106)。</li>
 *   <li>Alt + クリックは設定 {@link ItQuickCraftSettings#ALT_CLICK} が入のときだけ。</li>
 * </ul>
 *
 * <p>通信は Integrated Terminals 自身のもの(端末の欄のクリック・クラフトの画面を開く依頼)だけを使い、端末が選んでいる
 * チャンネルで頼む。サーバの側の確かめ(端末がネットワークにつながっているか)は Integrated Terminals がする。
 * ⚠ 取り出しのクリックは、端末の先読み(画面の側の数をすぐ減らす)をしない。数はサーバからの差分で揃う。クリックの番号は
 * 端末が使う番号(0 から増える)と重ならない負の数にする(返事は、どの先読みにも当たらずに捨てられる)。
 * ⚠ Integrated Terminals の EMI の統合は、EMI の一覧のクリックを使わない(レシピの「+」・端末の品の引き当て・検索の同期
 * だけ)ので、操作は重ならない。
 */
public final class ItQuickCraft {
    private static int nextClickId = Integer.MIN_VALUE;

    private enum Gesture {
        AMOUNT,
        QUICK
    }

    private ItQuickCraft() {
    }

    public static void init(IEventBus modBus) {
        Settings.client().register(ItQuickCraftSettings.ALT_CLICK);
        modBus.addListener(RegisterKeyMappingsEvent.class,
                event -> Features.guard(EmiItFeatures.QUICK_CRAFT, () -> QuickCraftKeys.register(event)));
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
            return Settings.client().get(ItQuickCraftSettings.ALT_CLICK) ? Gesture.QUICK : null;
        }
        if (QuickCraftKeys.AMOUNT_KEY.isActiveAndMatches(key)) {
            return Gesture.AMOUNT;
        }
        return null;
    }

    private static boolean handle(EmiStackInteraction hovered, Gesture gesture) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof ContainerTerminalStorageBase<?> menu)) {
            return false;
        }
        if (hovered == null || hovered.isEmpty()) {
            return false;
        }
        EmiStack stack = singleStack(hovered.getStack());
        if (stack == null) {
            return false;
        }
        ItStockBadges.Target<?> target = ItStockBadges.targetOf(menu, stack);
        if (target == null) {
            // その種類のタブが無効(つながっていない・その種類の保管もレシピも無い・写しがまだ届いていない)ときは、Refined Storage の格子が無効の間と同じく
            // 何もしない(操作は EMI へも渡さない)。品・液体でない枠は、端末の側の話ではないので EMI に任せる
            Object key = stack.getKey();
            return key instanceof Item || key instanceof Fluid;
        }
        return handle(mc, menu, target, gesture, hovered);
    }

    private static <T> boolean handle(Minecraft mc, ContainerTerminalStorageBase<?> menu, ItStockBadges.Target<T> target,
            Gesture gesture, EmiStackInteraction hovered) {
        TerminalStorageTabIngredientComponentClient<T, ?> tab = target.tab();
        IngredientComponent<T, ?> component = tab.getIngredientComponent();
        IIngredientMatcher<T, ?> matcher = component.getMatcher();
        int channel = menu.getSelectedChannel();
        long stored;
        HandlerWrappedTerminalCraftingOption<T> option;
        synchronized (tab) {
            stored = tab.getRawUnfilteredIngredientsView(channel).getQuantity(target.prototype());
            option = craftingOption(tab, channel, matcher, target.prototype());
        }
        // 前の操作の出来上がりの待ちを捨てる(残すと、この操作の後で前の操作が作ってしまう)
        Features.guard(EmiItFeatures.GRID_CRAFT, ItGridCraft::cancelPending);
        if (gesture == Gesture.AMOUNT) {
            if (option != null) {
                openAmount(mc, menu, tab, channel, option);
            } else {
                say(mc, "gomacraft_utility.it_quick_craft.no_pattern", hovered);
            }
            return true;
        }
        boolean bulk = Screen.hasShiftDown();
        // 持ち物へ取り出せるのはアイテムだけ(液体は入れ物が要る)
        boolean canTake = stored > 0 && component == IngredientComponent.ITEMSTACK;
        if (canTake && (!bulk || option == null)) {
            extract(mc, tab, channel, matcher, target.prototype(), stored);
            return true;
        }
        if (option != null) {
            if (bulk) {
                openAmount(mc, menu, tab, channel, option);
            } else {
                openPlan(mc, menu, tab, channel, option);
            }
            return true;
        }
        // 在庫もクラフトの候補も無いが、作業台のレシピで材料がそろうなら、作業台つきのタブの格子に並べる(ItGridCraft)
        if (stored <= 0 && component == IngredientComponent.ITEMSTACK
                && Features.guard(EmiItFeatures.GRID_CRAFT, () -> ItGridCraft.tryStart(menu, hovered.getStack()), false)) {
            return true;
        }
        say(mc, stored > 0 ? "gomacraft_utility.it_quick_craft.not_an_item"
                : "gomacraft_utility.it_quick_craft.unavailable", hovered);
        return true;
    }

    /** そのチャンネルで、その品を出すクラフトの候補(無ければ null。タブの錠の中で呼ぶ)。 */
    private static <T> HandlerWrappedTerminalCraftingOption<T> craftingOption(
            TerminalStorageTabIngredientComponentClient<T, ?> tab, int channel, IIngredientMatcher<T, ?> matcher,
            T prototype) {
        Collection<HandlerWrappedTerminalCraftingOption<T>> options = tab.getCraftingOptions(channel);
        if (options == null) {
            return null;
        }
        for (HandlerWrappedTerminalCraftingOption<T> option : options) {
            Iterator<T> outputs = option.getCraftingOption().getOutputs();
            while (outputs.hasNext()) {
                if (sameIgnoringQuantity(matcher, outputs.next(), prototype)) {
                    return option;
                }
            }
        }
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <T> boolean sameIgnoringQuantity(IIngredientMatcher<T, ?> matcher, T a, T b) {
        IIngredientMatcher raw = matcher;
        return raw.matches(a, b, raw.getExactMatchNoQuantityCondition());
    }

    /** 端末の Shift + クリックと同じ取り出し(1 スタック分。持ち物に入るだけ)。 */
    private static <T> void extract(Minecraft mc, TerminalStorageTabIngredientComponentClient<T, ?> tab, int channel,
            IIngredientMatcher<T, ?> matcher, T prototype, long stored) {
        long amount = Math.min(stored, Math.max(1, ((ItemStack) prototype).getMaxStackSize()));
        T instance = matcher.withQuantity(prototype, amount);
        int clickId = nextClickId++;
        if (nextClickId >= 0) {
            nextClickId = Integer.MIN_VALUE;
        }
        TerminalStorageLatencySimulation.sendToServer(new TerminalStorageIngredientSlotClickPacket<>(
                mc.player.level().registryAccess(), tab.getName().toString(), tab.getIngredientComponent(),
                TerminalClickType.STORAGE_QUICK_MOVE, channel, instance, -1, 0L, matcher.getEmptyInstance(), false,
                Map.of(), clickId));
    }

    /** 数を決める画面(端末の中で作れる品を押したときと同じ)。 */
    private static <T> void openAmount(Minecraft mc, ContainerTerminalStorageBase<?> menu,
            TerminalStorageTabIngredientComponentClient<T, ?> tab, int channel,
            HandlerWrappedTerminalCraftingOption<T> option) {
        menu.sendOpenCraftingJobAmountGuiPacketToServer(mc.player.level().registryAccess(),
                guiData(menu, tab, channel, option));
    }

    /** 1 回分の計画の画面(端末の中で作れる品を Shift + クリックしたときと同じ)。 */
    private static <T> void openPlan(Minecraft mc, ContainerTerminalStorageBase<?> menu,
            TerminalStorageTabIngredientComponentClient<T, ?> tab, int channel,
            HandlerWrappedTerminalCraftingOption<T> option) {
        menu.sendOpenCraftingPlanGuiPacketToServer(mc.player.level().registryAccess(),
                guiData(menu, tab, channel, option));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <T> CraftingOptionGuiData guiData(ContainerTerminalStorageBase<?> menu,
            TerminalStorageTabIngredientComponentClient<T, ?> tab, int channel,
            HandlerWrappedTerminalCraftingOption<T> option) {
        ContainerTerminalStorageBase raw = menu;
        return new CraftingOptionGuiData((IngredientComponent) tab.getIngredientComponent(), tab.getName().toString(),
                channel, option, 1, null, raw.getLocation(), raw.getLocationInstance());
    }

    private static EmiStack singleStack(EmiIngredient ingredient) {
        if (ingredient == null) {
            return null;
        }
        List<EmiStack> stacks = ingredient.getEmiStacks();
        return stacks.size() == 1 ? stacks.get(0) : null;
    }

    private static void say(Minecraft mc, String translationKey, EmiStackInteraction hovered) {
        mc.player.displayClientMessage(
                Component.translatable(translationKey, hovered.getStack().getEmiStacks().get(0).getName()), true);
    }
}
