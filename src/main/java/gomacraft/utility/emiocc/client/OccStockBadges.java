/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * 在庫の札の描き方・数の書き方を Applied Energistics 2(neoforge/v19.2.18)から移植し、この Mod のために変えた(2026 年)。
 * Copyright (c) 2013 - 2015, AlgorithmX2
 * Copyright (c) 2026 gomagom
 * 許諾の全文は licenses/(jar の中では META-INF/licenses/)。
 */
package gomacraft.utility.emiocc.client;

import com.klikli_dev.occultism.client.gui.storage.ClientStorageCache;
import com.klikli_dev.occultism.common.container.storage.StorageControllerContainerBase;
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
import gomacraft.utility.emiae.NeighbourPages;
import gomacraft.utility.emiae.SlotAmounts;
import gomacraft.utility.emiae.StockIndex;
import gomacraft.utility.emiae.client.StockClaims;
import gomacraft.utility.emiocc.EmiOccFeatures;
import gomacraft.utility.netlist.NetworkListChannel;
import it.unimi.dsi.fastutil.objects.Object2LongOpenCustomHashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

/**
 * EMI の一覧の品に、開いている Occultism の倉庫の端末(ストレージ アクチュエーター・次元の倉庫の端末・携帯の端末)の在庫数を
 * 描く(#124)。置き場・字の大きさ・字の書き方は AE2 の側({@code emiae.client.StockBadges})と同じ規則({@link BadgeLayout}・
 * {@link SlotAmounts})。「+」(自動クラフトの印)は描かない(Occultism の自動クラフトは機械への注文で、EMI の一覧からは頼めない)。
 *
 * <p>数は、端末を開いている間だけ、画面の側の写しから引く: {@code StorageControllerContainerBase#getClientStorageCache} の
 * {@code stacks()}(倉庫の全部の品。数は品の数そのもの。サーバが送るたびに Occultism が一覧を替える —— 1.227.0 の
 * {@code MessageUpdateStacks#onClientReceived} → {@code ClientStorageCache#update})。一覧の実体が替わったら、品と付加の
 * データで引く表を作り直す。
 *
 * <p>既知の限界: Occultism はサーバの更新を、今の画面が端末のときだけ写しへ入れる。EMI のレシピの画面を上に開いている間の
 * 出し入れは、端末の画面へ戻るまで数に出ない。
 *
 * <p>端末を閉じている間は、持ち物か Curios の欄に持つストレージリモートがつながる倉庫の数を、サーバへ問い合わせた答え
 * ({@link OccRemoteStock}。機能 {@code occ_stock_query})から引く。問い方・先読み・フレームの終わりに送る形は QIO の側と同じ。
 *
 * <p>ほかの仕組みと同じ所に描かない決まりは {@link StockClaims}: 端末を開いている間はこの側だけが描く。閉じている間は閉じた
 * 間の順(AE2 → Refined Storage → QIO → Occultism)で、先の仕組みが描く品を飛ばす。⚠ EMI の「手持ち」には何も入れない。
 */
public final class OccStockBadges {
    private static final int CACHE_LIMIT = 16384;
    /** 在庫の無い品の答え(覚えておく値に null を使わない)。 */
    private static final Long NONE = 0L;

    /** 表を作った元の一覧(実体で比べる)。null なら表は無い。 */
    private static List<ItemStack> source;
    private static final Object2LongOpenCustomHashMap<ItemStack> STOCK =
            new Object2LongOpenCustomHashMap<>(ItemStackLinkedSet.TYPE_AND_TAG);
    /** EMI の品 → 数(品の実体は一覧の中で使い回されるので、実体で覚える)。表を作り直すたびに捨てる。 */
    private static final Map<EmiStack, Long> ANSWERS = new IdentityHashMap<>();
    private static final BadgeLayout.AmountLabelCache<EmiStack> AMOUNT_LABELS =
            new BadgeLayout.AmountLabelCache<>(CACHE_LIMIT);
    /** 上の帯・左下の札の数の書き方(短い方)。AE2 の側と同じく、一覧の札と取り合わないよう別に持つ。 */
    private static final BadgeLayout.AmountLabelCache<EmiStack> CORNER_LABELS =
            new BadgeLayout.AmountLabelCache<>(CACHE_LIMIT);

    /** EMI の品 → 閉じた間の問い合わせの鍵(品の実体は一覧の中で使い回されるので、実体で覚える)。 */
    private static final Map<EmiStack, Object> KEYS = new IdentityHashMap<>();
    /** このフレームで、閉じた間の数を引いた区画があったか(送るのはフレームの終わりに 1 回。QIO の側と同じ)。 */
    private static boolean remoteDrawn;

    private OccStockBadges() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiOccFeatures.STOCK, OccStockBadges::resetCaches));
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class,
                event -> Features.guard(EmiOccFeatures.STOCK, OccStockBadges::flushAfterFrame));
        Features.registry().onActiveChange(EmiOccFeatures.STOCK, active -> resetCaches());
        // ほかの側へ、端末を開いている間はそちらの閉じた間の数を描かないよう名乗る
        // (ほかの側の guard の中で呼ばれるので、こちらの例外でほかの機能を止めないよう、こちらの guard で包む)
        StockClaims.addOtherTerminal(() -> Features.guard(EmiOccFeatures.STOCK, () -> openMenu() != null, false));
        // 閉じた間の順で後の仕組みへ、品ごとに Occultism が描くかを名乗る
        StockClaims.setClaim(StockClaims.ORDER_OCCULTISM, (ingredient, now) -> Features.guard(EmiOccFeatures.STOCK,
                () -> claims(ingredient, now), StockClaims.Answer.NONE));
    }

    private static void resetCaches() {
        resetOpenCaches();
        remoteDrawn = false;
        KEYS.clear();
        OccRemoteStock.clear();
    }

    /** 開いている間の表だけを捨てる(閉じた間の答えは残す)。 */
    private static void resetOpenCaches() {
        source = null;
        STOCK.clear();
        STOCK.trim();
        ANSWERS.clear();
        AMOUNT_LABELS.clear();
        CORNER_LABELS.clear();
    }

    /** {@code EmiScreenManager.ScreenSpace#render} の最後から呼ばれる(mixin)。 */
    public static void render(EmiScreenManager.ScreenSpace space, EmiDrawContext context, int startIndex) {
        if (space.pageSize <= 0 || space.getType() == SidebarType.CHESS) {
            return;
        }
        long now = Util.getMillis();
        StorageControllerContainerBase menu = openMenu();
        boolean remote = false;
        if (menu == null) {
            // 端末を閉じた: 開いている間の表を捨てる
            if (source != null) {
                resetOpenCaches();
            }
            if (StockClaims.otherTerminalOpen() || !Features.registry().isOn(EmiOccFeatures.STOCK_QUERY)) {
                // ほかの仕組みの端末を開いている(その間はそちらだけが描く)・閉じた間の問い合わせを切ってある
                return;
            }
            remote = true;
        } else {
            select(stacks(menu));
            if (STOCK.isEmpty()) {
                return;
            }
        }
        // 閉じた間に、先の仕組みが描かない品が 1 つでも在ったか(全部を先の仕組みが描くなら、先読みもしない)
        boolean askedAny = false;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        GuiGraphics graphics = context.raw();
        PoseStack pose = graphics.pose();
        List<? extends EmiIngredient> stacks = space.getStacks();
        int i = startIndex;
        MultiBufferSource.BufferSource buffer = null;
        Matrix4f mainMatrix = null;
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
                    long stored;
                    if (remote) {
                        NetworkListChannel.ItemKey key = keyOf(stack);
                        if (key == null) {
                            continue;
                        }
                        // 先の仕組み(AE2・Refined Storage・QIO)が描く品は飛ばし、問いもしない。答えを待っている品は、
                        // 数だけ引いておく(問う品に溜まる —— QIO の側と同じ)
                        StockClaims.Answer claim =
                                StockClaims.claimedBefore(StockClaims.ORDER_OCCULTISM, ingredient, now);
                        if (claim == StockClaims.Answer.AE) {
                            continue;
                        }
                        askedAny = true;
                        StockIndex.Stock answer = OccRemoteStock.get(key, now);
                        if (claim == StockClaims.Answer.WAIT || answer == null) {
                            continue;
                        }
                        stored = answer.stored();
                    } else {
                        stored = lookup(stack);
                    }
                    if (stored <= 0) {
                        continue;
                    }
                    if (buffer == null) {
                        base = new Matrix4f(pose.last().pose()).translate(0.0f, 0.0f, BadgeLayout.Z_OFFSET);
                        float mainScale = BadgeLayout.scale(false);
                        mainMatrix = new Matrix4f(base).scale(mainScale, mainScale, mainScale);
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
                        drawCornerBadge(font, buffer, base, cornerMatrix, stack, x, y, stored,
                                (EmiFavorite) ingredient, band == BEFORE_FAVORITE_MARK);
                    } else {
                        String label = AMOUNT_LABELS.getOrFormat(stack, stored, false,
                                () -> SlotAmounts.format(stored, SlotAmounts.SLOT));
                        drawText(font, buffer, mainMatrix, label, BadgeLayout.labelX(x, font.width(label), false),
                                BadgeLayout.labelY(y, false));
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
        if (remote && askedAny) {
            prefetchNeighbours(space, stacks, startIndex, now);
            remoteDrawn = true;
        }
    }

    /** 前後のページの品を先読みに溜める(QIO の側と同じ)。 */
    private static void prefetchNeighbours(EmiScreenManager.ScreenSpace space, List<? extends EmiIngredient> stacks,
            int startIndex, long now) {
        int[] r = NeighbourPages.ranges(startIndex, space.pageSize, stacks.size());
        for (int j = r[0]; j < r[1]; j++) {
            OccRemoteStock.prefetch(keyOf(singleStack(stacks.get(j))), now);
        }
        for (int j = r[2]; j < r[3]; j++) {
            OccRemoteStock.prefetch(keyOf(singleStack(stacks.get(j))), now);
        }
    }

    private static void flushAfterFrame() {
        if (!remoteDrawn) {
            return;
        }
        remoteDrawn = false;
        if (Features.registry().isOn(EmiOccFeatures.STOCK_QUERY)) {
            OccRemoteStock.flush(Util.getMillis());
        }
    }

    /**
     * Occultism が閉じた間にこの品に数を描くか(閉じた間の順の後の仕組みへ名乗る —— {@link StockClaims})。端末を開いて
     * いれば、後の仕組みは {@link StockClaims#otherTerminalOpen} で描かない。
     */
    private static StockClaims.Answer claims(EmiIngredient ingredient, long now) {
        if (openMenu() != null || !Features.registry().isOn(EmiOccFeatures.STOCK_QUERY)
                || StockClaims.otherTerminalOpen() || !OccRemoteStock.serverAnswers()) {
            // サーバに問い合わせの口が無ければ答えが来ないので、待たせない
            return StockClaims.Answer.NONE;
        }
        NetworkListChannel.ItemKey key = keyOf(singleStack(ingredient));
        if (key == null) {
            return StockClaims.Answer.NONE;
        }
        StockIndex.Stock stock = OccRemoteStock.get(key, now);
        if (stock != null && stock.stored() > 0) {
            return StockClaims.Answer.AE;
        }
        return OccRemoteStock.answered(key, now) ? StockClaims.Answer.NONE : StockClaims.Answer.WAIT;
    }

    /** 一覧の 1 枠の品を、閉じた間の問い合わせの鍵にする(品の 1 つだけの枠。液体・タグなどは null)。 */
    private static NetworkListChannel.ItemKey keyOf(EmiStack stack) {
        if (stack == null || !(stack.getKey() instanceof Item item)) {
            return null;
        }
        Object cached = KEYS.get(stack);
        if (cached == null) {
            if (KEYS.size() >= CACHE_LIMIT) {
                KEYS.clear();
            }
            DataComponentPatch patch = stack.getComponentChanges();
            cached = new NetworkListChannel.ItemKey(item, patch == null ? DataComponentPatch.EMPTY : patch);
            KEYS.put(stack, cached);
        }
        return (NetworkListChannel.ItemKey) cached;
    }

    /** 開いている Occultism の倉庫の端末(開いていなければ null)。 */
    static StorageControllerContainerBase openMenu() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof StorageControllerContainerBase menu)) {
            return null;
        }
        return menu;
    }

    /** 端末の画面の側の写し(画面を作る前なら null)。 */
    static List<ItemStack> stacks(StorageControllerContainerBase menu) {
        ClientStorageCache cache = menu.getClientStorageCache();
        return cache == null ? null : cache.stacks();
    }

    /** 端末の一覧の実体が前と違えば、表を作り直す(Occultism は届くたびに一覧を替える)。 */
    private static void select(List<ItemStack> items) {
        if (items == source) {
            return;
        }
        source = items;
        STOCK.clear();
        ANSWERS.clear();
        AMOUNT_LABELS.clear();
        CORNER_LABELS.clear();
        if (items == null) {
            return;
        }
        for (ItemStack stack : items) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            STOCK.addTo(stack, stack.getCount());
        }
    }

    private static long lookup(EmiStack stack) {
        Long answer = ANSWERS.get(stack);
        if (answer == null) {
            if (ANSWERS.size() >= CACHE_LIMIT) {
                ANSWERS.clear();
            }
            answer = NONE;
            if (stack.getKey() instanceof Item) {
                ItemStack item = stack.getItemStack();
                if (!item.isEmpty()) {
                    answer = STOCK.getLong(item);
                }
            }
            ANSWERS.put(stack, answer);
        }
        return answer;
    }

    /** 一覧の 1 枠の品(1 つだけの枠。タグなど複数の品の枠は null)。 */
    static EmiStack singleStack(EmiIngredient ingredient) {
        if (ingredient instanceof EmiFavorite favorite) {
            ingredient = favorite.getStack();
        }
        if (ingredient == null) {
            return null;
        }
        List<EmiStack> stacks = ingredient.getEmiStacks();
        return stacks.size() == 1 ? stacks.get(0) : null;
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

    /** できる数が右下に出る欄: 在庫の数は左下(幅が無ければ右上。AE2 の側と同じ)。 */
    private static void drawCornerBadge(Font font, MultiBufferSource.BufferSource buffer, Matrix4f base,
            Matrix4f cornerMatrix, EmiStack key, int x, int y, long stored, EmiFavorite favorite,
            boolean beforeFavoriteMark) {
        String label = CORNER_LABELS.getOrFormat(key, stored, true,
                () -> SlotAmounts.format(stored, SlotAmounts.SLOT_LARGE_FONT));
        int width = font.width(label);
        long amount = ((ItemEmiStack) favorite.getStack()).getAmount();
        int countWidth = BadgeLayout.emiCountWidth(font.width(Long.toString(amount)));
        BadgeLayout.StockPlacement place = BadgeLayout.placeStock(x, countWidth, false, font.width("+"),
                beforeFavoriteMark, width);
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

    /** 札を影と字の 2 回でまとめて描く口へ描く(描き方の出典は {@link BadgeLayout})。 */
    private static void drawText(Font font, MultiBufferSource.BufferSource buffer, Matrix4f matrix, String text,
            int drawX, int drawY) {
        font.drawInBatch(text, drawX + 1, drawY + 1, BadgeLayout.COLOR_SHADOW, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, BadgeLayout.FULL_BRIGHT);
        font.drawInBatch(text, drawX, drawY, BadgeLayout.COLOR_TEXT, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, BadgeLayout.FULL_BRIGHT);
    }
}
