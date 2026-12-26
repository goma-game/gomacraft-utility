/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * 在庫の札の描き方・数の書き方を Applied Energistics 2(neoforge/v19.2.18)から移植し、この Mod のために変えた(2026 年)。
 * Copyright (c) 2013 - 2015, AlgorithmX2
 * Copyright (c) 2026 gomagom
 * 許諾の全文は licenses/(jar の中では META-INF/licenses/)。
 */
package gomacraft.utility.emiit.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.ItemEmiStack;
import dev.emi.emi.config.SidebarType;
import dev.emi.emi.runtime.EmiDrawContext;
import dev.emi.emi.runtime.EmiFavorite;
import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.BadgeLayout;
import gomacraft.utility.emiae.SlotAmounts;
import gomacraft.utility.emiae.StockIndex;
import gomacraft.utility.emiae.client.StockClaims;
import gomacraft.utility.emiit.EmiItFeatures;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.fluids.FluidStack;
import org.cyclops.commoncapabilities.api.ingredient.IngredientComponent;
import org.cyclops.cyclopscore.ingredient.collection.IIngredientCollapsedCollectionMutable;
import org.cyclops.cyclopscore.ingredient.collection.IngredientCollectionHelpers;
import org.cyclops.integratedterminals.api.terminalstorage.ITerminalStorageTabClient;
import org.cyclops.integratedterminals.core.terminalstorage.TerminalStorageTabIngredientComponentClient;
import org.cyclops.integratedterminals.core.terminalstorage.crafting.HandlerWrappedTerminalCraftingOption;
import org.cyclops.integratedterminals.inventory.container.ContainerTerminalStorageBase;
import org.joml.Matrix4f;

/**
 * EMI の一覧の品に、Integrated Terminals の端末が見せているネットワークの在庫数と「クラフト可」の印を描く(#94)。置き場・
 * 字の大きさ・印・数の書き方は AE2 の側({@code emiae.client.StockBadges})と同じ規則({@link BadgeLayout}・{@link SlotAmounts})。
 *
 * <p>数は、端末(置いた端末・持ち運ぶ端末)を開いている間だけ、その画面の側の写しから引く: 品・液体のタブの、今選んでいる
 * チャンネルの表({@code getRawUnfilteredIngredientsView} の {@code getQuantity}。表を引くだけ)と、そのチャンネルのクラフトの
 * 候補({@code getCraftingOptions}。Integrated Crafting が出す)の出力。
 *
 * <p>⚠ Integrated Terminals は設定で、写しへの差分を通信の糸で入れる({@code onChange}・{@code addCraftingOptions} はタブの
 * {@code synchronized})。ここも写しを読むときは同じタブの錠を取る。答えは写しが変わるまで覚えておき(変わったかは
 * {@code getLastChangeId}・クラフトの候補の集まりの実体と数・チャンネルで見る)、描くたびに表を引き直さない。
 *
 * <p>AE2・Refined Storage と同じ所に描かない決まりは {@link StockClaims}(この側は端末を開いている間だけ描き、その間は
 * ほかの側が描かない)。⚠ EMI の「手持ち」には何も入れない。
 */
public final class ItStockBadges {
    private static final int CACHE_LIMIT = 16384;
    /** 在庫も印も無い品の答え(覚えておく値に null を使わない)。 */
    private static final StockIndex.Stock NONE = new StockIndex.Stock(0, false);

    private static final Snapshot<ItemStack> ITEMS = new Snapshot<>();
    private static final Snapshot<FluidStack> FLUIDS = new Snapshot<>();
    private static final BadgeLayout.AmountLabelCache<EmiStack> AMOUNT_LABELS =
            new BadgeLayout.AmountLabelCache<>(CACHE_LIMIT);
    /** 上の帯・左下の札の数の書き方(短い方)。ほかの側と同じく、一覧の札と取り合わないよう別に持つ。 */
    private static final BadgeLayout.AmountLabelCache<EmiStack> CORNER_LABELS =
            new BadgeLayout.AmountLabelCache<>(CACHE_LIMIT);

    private ItStockBadges() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiItFeatures.STOCK, ItStockBadges::resetCaches));
        Features.registry().onActiveChange(EmiItFeatures.STOCK, active -> {
            if (!active) {
                resetCaches();
            }
        });
        // AE2・Refined Storage の側へ、端末を開いている間はそちらの閉じた間の数を描かないよう名乗る
        // ⚠ この関数は AE2・Refined Storage の側の guard の中で呼ばれるので、ここの例外がそちらの機能を止めないよう、
        // こちらの guard で包む(切ってある・止まっている間は偽)
        StockClaims.addOtherTerminal(() -> Features.guard(EmiItFeatures.STOCK, () -> openMenu() != null, false));
    }

    private static void resetCaches() {
        ITEMS.clear();
        FLUIDS.clear();
        AMOUNT_LABELS.clear();
        CORNER_LABELS.clear();
    }

    /** {@code EmiScreenManager.ScreenSpace#render} の最後から呼ばれる(mixin)。 */
    public static void render(EmiScreenManager.ScreenSpace space, EmiDrawContext context, int startIndex) {
        if (space.pageSize <= 0 || space.getType() == SidebarType.CHESS) {
            return;
        }
        ContainerTerminalStorageBase<?> menu = openMenu();
        if (menu == null) {
            // 端末を閉じた: 覚えた答えを捨てる(閉じたままの間は何もしない)
            if (ITEMS.ready() || FLUIDS.ready()) {
                resetCaches();
            }
            return;
        }
        int channel = menu.getSelectedChannel();
        ITEMS.select(tabFor(menu, IngredientComponent.ITEMSTACK), channel);
        FLUIDS.select(tabFor(menu, IngredientComponent.FLUIDSTACK), channel);
        if (!ITEMS.ready() && !FLUIDS.ready()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        GuiGraphics graphics = context.raw();
        PoseStack pose = graphics.pose();
        List<? extends EmiIngredient> stacks = space.getStacks();
        int i = startIndex;
        MultiBufferSource.BufferSource buffer = null;
        Matrix4f mainMatrix = null;
        Matrix4f smallMatrix = null;
        Matrix4f base = null;
        Matrix4f cornerMatrix = null;
        boolean blendDisabled = false;
        pose.pushPose();
        try {
            outer:
            for (int yo = 0; yo < space.th; yo++) {
                for (int xo = 0; xo < space.getWidth(yo); xo++) {
                    if (i >= stacks.size()) {
                        break outer;
                    }
                    EmiIngredient ingredient = stacks.get(i++);
                    EmiStack stack = singleStack(ingredient);
                    if (stack == null) {
                        continue;
                    }
                    StockIndex.Stock stock = lookup(stack);
                    if (stock == null || (stock.stored() <= 0 && !stock.craftable())) {
                        continue;
                    }
                    if (buffer == null) {
                        base = new Matrix4f(pose.last().pose()).translate(0.0f, 0.0f, BadgeLayout.Z_OFFSET);
                        float mainScale = BadgeLayout.scale(false);
                        mainMatrix = new Matrix4f(base).scale(mainScale, mainScale, mainScale);
                        smallMatrix = mainMatrix;
                        cornerMatrix = new Matrix4f();
                        buffer = mc.renderBuffers().bufferSource();
                        RenderSystem.disableBlend();
                        blendDisabled = true;
                    }
                    // EMI は品を (cx + 1, cy + 1) に 16 × 16 で描く
                    int x = space.getX(xo, yo) + 1;
                    int y = space.getY(xo, yo) + 1;
                    int band = topBand(ingredient);
                    if (band != NO_BAND) {
                        drawCornerBadge(font, buffer, base, cornerMatrix, smallMatrix, stack, x, y, stock,
                                (EmiFavorite) ingredient, band == BEFORE_FAVORITE_MARK);
                    } else {
                        drawBadge(font, buffer, mainMatrix, smallMatrix, stack, x, y, stock);
                    }
                }
            }
        } finally {
            try {
                if (buffer != null) {
                    buffer.endBatch();
                }
            } finally {
                if (blendDisabled) {
                    RenderSystem.enableBlend();
                }
                pose.popPose();
            }
        }
    }

    /** 開いている Integrated Terminals の端末(開いていなければ null)。 */
    private static ContainerTerminalStorageBase<?> openMenu() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof ContainerTerminalStorageBase<?> menu)) {
            return null;
        }
        return menu;
    }

    /**
     * その種類(品・液体)の写しを持つタブ。今選んでいるタブがその種類なら、それを使う(作業台つきのタブも品のタブ)。
     * 写しがまだ届いていないタブは使わない。
     */
    @SuppressWarnings("unchecked")
    private static <T> TerminalStorageTabIngredientComponentClient<T, ?> tabFor(ContainerTerminalStorageBase<?> menu,
            IngredientComponent<T, ?> component) {
        if (component == null) {
            return null;
        }
        String selected = menu.getSelectedTab();
        Map<String, ITerminalStorageTabClient<?>> tabs = menu.getTabsClient();
        ITerminalStorageTabClient<?> preferred = selected == null ? null : tabs.get(selected);
        if (preferred instanceof TerminalStorageTabIngredientComponentClient<?, ?> tab
                && tab.getIngredientComponent() == component && tab.isEnabled()) {
            return (TerminalStorageTabIngredientComponentClient<T, ?>) tab;
        }
        for (ITerminalStorageTabClient<?> candidate : tabs.values()) {
            if (candidate instanceof TerminalStorageTabIngredientComponentClient<?, ?> tab
                    && tab.getIngredientComponent() == component && tab.isEnabled()) {
                return (TerminalStorageTabIngredientComponentClient<T, ?>) tab;
            }
        }
        return null;
    }

    /** 開いている端末の、その品の種類のタブと、そのタブで引く形の品(数は 1)。 */
    record Target<T>(TerminalStorageTabIngredientComponentClient<T, ?> tab, T prototype) {
    }

    /** EMI の品を、開いている端末のタブで引く形にする(品・液体でない・写しがまだ無いなら null)。 */
    static Target<?> targetOf(ContainerTerminalStorageBase<?> menu, EmiStack stack) {
        Object key = stack.getKey();
        if (key instanceof Item) {
            TerminalStorageTabIngredientComponentClient<ItemStack, ?> tab = tabFor(menu, IngredientComponent.ITEMSTACK);
            ItemStack item = stack.getItemStack();
            return tab == null || item.isEmpty() ? null : new Target<>(tab, item.copyWithCount(1));
        }
        if (key instanceof Fluid fluid) {
            TerminalStorageTabIngredientComponentClient<FluidStack, ?> tab = tabFor(menu, IngredientComponent.FLUIDSTACK);
            DataComponentPatch patch = stack.getComponentChanges();
            return tab == null ? null : new Target<>(tab, new FluidStack(fluid.builtInRegistryHolder(), 1,
                    patch == null ? DataComponentPatch.EMPTY : patch));
        }
        return null;
    }

    private static StockIndex.Stock lookup(EmiStack stack) {
        Object key = stack.getKey();
        if (key instanceof Item) {
            return ITEMS.get(stack, () -> {
                ItemStack item = stack.getItemStack();
                return item.isEmpty() ? null : item.copyWithCount(1);
            });
        }
        if (key instanceof Fluid fluid) {
            return FLUIDS.get(stack, () -> {
                DataComponentPatch patch = stack.getComponentChanges();
                return new FluidStack(fluid.builtInRegistryHolder(), 1,
                        patch == null ? DataComponentPatch.EMPTY : patch);
            });
        }
        return null;
    }

    /**
     * 1 つの種類(品・液体)の、開いている端末のタブとチャンネルの答えの覚え。写しが変わったら捨てる。描画の糸だけが触る。
     */
    private static final class Snapshot<T> {
        private TerminalStorageTabIngredientComponentClient<T, ?> tab;
        private int channel;
        private int changeId;
        private Collection<?> craftingOptions;
        private int craftingOptionCount;
        private IIngredientCollapsedCollectionMutable<T, ?> craftable;
        private final Map<EmiStack, StockIndex.Stock> answers = new IdentityHashMap<>();

        /** 今のタブとチャンネルを選ぶ。写しが前と違えば、覚えた答えを捨てる。 */
        void select(TerminalStorageTabIngredientComponentClient<T, ?> next, int nextChannel) {
            if (next == null) {
                clear();
                return;
            }
            synchronized (next) {
                Collection<?> options = next.getCraftingOptions(nextChannel);
                int optionCount = options == null ? 0 : options.size();
                int nextChangeId = next.getLastChangeId();
                if (next == tab && nextChannel == channel && nextChangeId == changeId && options == craftingOptions
                        && optionCount == craftingOptionCount) {
                    return;
                }
                // クラフトの候補(とタブ・チャンネル)が同じなら、作れる品の表は残す(在庫だけが動いたときに、全部の候補から
                // 組み直さない)
                if (next != tab || nextChannel != channel || options != craftingOptions
                        || optionCount != craftingOptionCount) {
                    craftable = null;
                }
                tab = next;
                channel = nextChannel;
                changeId = nextChangeId;
                craftingOptions = options;
                craftingOptionCount = optionCount;
                answers.clear();
            }
        }

        boolean ready() {
            return tab != null;
        }

        void clear() {
            tab = null;
            craftingOptions = null;
            craftable = null;
            answers.clear();
        }

        StockIndex.Stock get(EmiStack stack, java.util.function.Supplier<T> instance) {
            if (tab == null) {
                return null;
            }
            StockIndex.Stock answer = answers.get(stack);
            if (answer == null) {
                if (answers.size() >= CACHE_LIMIT) {
                    answers.clear();
                }
                T prototype = instance.get();
                answer = prototype == null ? NONE : read(prototype);
                answers.put(stack, answer);
            }
            return answer == NONE ? null : answer;
        }

        private StockIndex.Stock read(T prototype) {
            synchronized (tab) {
                long stored = tab.getRawUnfilteredIngredientsView(channel).getQuantity(prototype);
                boolean canCraft = craftableIndex().getQuantity(prototype) > 0;
                return stored > 0 || canCraft ? new StockIndex.Stock(stored, canCraft) : NONE;
            }
        }

        /** そのチャンネルのクラフトの候補の出力を、写しと同じ形の表にまとめる(候補が変わるまで使い回す。錠の中で呼ぶ)。 */
        @SuppressWarnings("unchecked")
        private IIngredientCollapsedCollectionMutable<T, ?> craftableIndex() {
            if (craftable == null) {
                IngredientComponent<T, ?> component = tab.getIngredientComponent();
                IIngredientCollapsedCollectionMutable<T, ?> index =
                        IngredientCollectionHelpers.createCollapsedCollection(component);
                Collection<HandlerWrappedTerminalCraftingOption<T>> options = tab.getCraftingOptions(channel);
                if (options != null) {
                    for (HandlerWrappedTerminalCraftingOption<T> option : options) {
                        Iterator<T> outputs = option.getCraftingOption().getOutputs();
                        while (outputs.hasNext()) {
                            T output = outputs.next();
                            if (!component.getMatcher().isEmpty(output)) {
                                index.add(output);
                            }
                        }
                    }
                }
                craftable = index;
            }
            return craftable;
        }
    }

    /** 一覧の 1 枠の品(品・液体の 1 つだけの枠。タグなど複数の品の枠は null)。 */
    private static EmiStack singleStack(EmiIngredient ingredient) {
        if (ingredient instanceof EmiFavorite favorite) {
            ingredient = favorite.getStack();
        }
        if (ingredient == null) {
            return null;
        }
        List<EmiStack> stacks = ingredient.getEmiStacks();
        return stacks.size() == 1 ? stacks.get(0) : null;
    }

    /**
     * 札の字。EMI の一覧の札は、仕組みをまたいで同じ読み方にそろえる(AE2・Refined Storage の側と同じ {@link SlotAmounts}。
     * 液体はバケツの数)。⚠ Integrated Terminals の端末の画面は液体を mB のまま書くが、EMI の一覧では同じ品の数が
     * 仕組みによって 1000 倍に読めないよう、そちらには合わせない。
     */
    private static String format(EmiStack key, long amount, int width) {
        return SlotAmounts.format(amount, key.getKey() instanceof Fluid ? BUCKET : 1, width);
    }

    /** 液体の 1 バケツの量(mB)。 */
    private static final long BUCKET = 1000;

    /** 右下の数と左上の「+」(AE2 の側の {@code drawBadge} と同じ並び)。 */
    private static void drawBadge(Font font, MultiBufferSource.BufferSource buffer, Matrix4f mainMatrix,
            Matrix4f smallMatrix, EmiStack key, int x, int y, StockIndex.Stock stock) {
        if (stock.stored() <= 0) {
            if (stock.craftable()) {
                drawBatchText(font, buffer, mainMatrix, x, y, "+");
            }
            return;
        }
        String label = AMOUNT_LABELS.getOrFormat(key, stock.stored(), false,
                () -> format(key, stock.stored(), SlotAmounts.SLOT));
        drawBatchText(font, buffer, mainMatrix, x, y, label);
        if (stock.craftable()) {
            drawBatchText(font, buffer, smallMatrix, x - 11, y - 11, "+");
        }
    }

    private static final int NO_BAND = 0;
    private static final int TOP_RIGHT = 1;
    private static final int BEFORE_FAVORITE_MARK = 2;

    /** EMI が右下にできる数を出す欄か(AE2 の側の {@code StockBadges#topBand} と同じ分け方)。 */
    private static int topBand(EmiIngredient ingredient) {
        if (!(ingredient instanceof EmiFavorite favorite) || favorite instanceof EmiFavorite.Synthetic
                || favorite.getRecipe() == null) {
            return NO_BAND;
        }
        if (!(favorite.getStack() instanceof ItemEmiStack stack) || stack.getAmount() == 1) {
            return NO_BAND;
        }
        return favorite instanceof EmiFavorite.Craftable ? TOP_RIGHT : BEFORE_FAVORITE_MARK;
    }

    /** できる数が右下に出る欄: 在庫の数は左下(幅が無ければ右上)、作れる印は左上の小さな「+」(AE2 の側と同じ)。 */
    private static void drawCornerBadge(Font font, MultiBufferSource.BufferSource buffer, Matrix4f base,
            Matrix4f cornerMatrix, Matrix4f smallMatrix, EmiStack key, int x, int y, StockIndex.Stock stock,
            EmiFavorite favorite, boolean beforeFavoriteMark) {
        if (stock.craftable()) {
            drawBatchText(font, buffer, smallMatrix, x - 11, y - 11, "+");
        }
        if (stock.stored() <= 0) {
            return;
        }
        String label = CORNER_LABELS.getOrFormat(key, stock.stored(), true,
                () -> format(key, stock.stored(), SlotAmounts.SLOT_LARGE_FONT));
        int width = font.width(label);
        long amount = ((ItemEmiStack) favorite.getStack()).getAmount();
        int countWidth = BadgeLayout.emiCountWidth(font.width(Long.toString(amount)));
        BadgeLayout.StockPlacement place = BadgeLayout.placeStock(x, countWidth, stock.craftable(),
                font.width("+"), beforeFavoriteMark, width);
        float scale = place.scale();
        if (scale <= 0.0f) {
            return;
        }
        cornerMatrix.set(base).scale(scale, scale, scale);
        if (place.bottomLeft()) {
            drawText(font, buffer, cornerMatrix, label, BadgeLayout.bottomLeftX(x, scale),
                    BadgeLayout.bottomLeftY(y, scale));
        } else {
            drawText(font, buffer, cornerMatrix, label,
                    BadgeLayout.cornerX(BadgeLayout.cornerRight(x, beforeFavoriteMark), width, scale),
                    BadgeLayout.cornerY(y, scale));
        }
    }

    /** 札を、影と字の 2 回でまとめて描く口へ描く(描き方の出典は {@link BadgeLayout})。 */
    private static void drawBatchText(Font font, MultiBufferSource.BufferSource buffer, Matrix4f matrix,
            float x, float y, String text) {
        drawText(font, buffer, matrix, text, BadgeLayout.labelX(x, font.width(text), false),
                BadgeLayout.labelY(y, false));
    }

    private static void drawText(Font font, MultiBufferSource.BufferSource buffer, Matrix4f matrix, String text,
            int drawX, int drawY) {
        font.drawInBatch(text, drawX + 1, drawY + 1, BadgeLayout.COLOR_SHADOW, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, BadgeLayout.FULL_BRIGHT);
        font.drawInBatch(text, drawX, drawY, BadgeLayout.COLOR_TEXT, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, BadgeLayout.FULL_BRIGHT);
    }
}
