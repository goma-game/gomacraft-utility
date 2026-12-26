/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * 在庫の札の描き方・数の書き方を Applied Energistics 2(neoforge/v19.2.18)から移植し、この Mod のために変えた(2026 年)。
 * Copyright (c) 2013 - 2015, AlgorithmX2
 * Copyright (c) 2026 gomagom
 * 許諾の全文は licenses/(jar の中では META-INF/licenses/)。
 */
package gomacraft.utility.emiqio.client;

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
import gomacraft.utility.emiqio.EmiQioFeatures;
import gomacraft.utility.mixin.emi_qio_stock.QIOItemViewerContainerStockAccessor;
import gomacraft.utility.netlist.NetworkListChannel;
import net.minecraft.core.component.DataComponentPatch;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import mekanism.common.inventory.container.QIOItemViewerContainer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

/**
 * EMI の一覧の品に、開いている Mekanism の QIO の画面(QIO ダッシュボード・携帯の QIO)が見せている在庫数を描く(#121)。置き場・
 * 字の大きさ・字の書き方は AE2 の側({@code emiae.client.StockBadges})と同じ規則({@link BadgeLayout}・{@link SlotAmounts})。
 * QIO には自動クラフトが無いので「+」は描かない。
 *
 * <p>数は、QIO の画面を開いている間だけ、その画面の側の写し({@code QIOItemViewerContainer#cachedInventory}。検索欄で絞る前の
 * 全部の品)から引く。品 → 写しの 1 行の表を作り、数は描くたびに行から読む(Mekanism は数を同じ行の中で書き換える)。品の
 * 増減は表を作り直す(写しが変わった印は {@code QIOItemViewerContainerStockMixin} が付ける。画面の大きさを変えると Mekanism は
 * 画面の写しを作り直すので、実体が替わっても作り直す)。品の比べ方は品と付加のデータ(Mekanism の {@code HashedItem} と同じ)。
 *
 * <p>QIO の画面を閉じている間は、持ち物か Curios の欄に持つ携帯の QIO の周波数の数を、サーバへ問い合わせた答え
 * ({@link QioRemoteStock}。機能 {@code qio_stock_query})から引く。問い方・先読み・フレームの終わりに送る形は Refined Storage
 * の側と同じ。
 *
 * <p>ほかの仕組みと同じ所に描かない決まりは {@link StockClaims}: QIO の画面を開いている間はこの側だけが描く。閉じている間は
 * 閉じた間の順(AE2 → Refined Storage → QIO)で、先の仕組みが描く品を飛ばす。⚠ EMI の「手持ち」には何も入れない。
 */
public final class QioStockBadges {
    private static final int CACHE_LIMIT = 16384;
    /** 写しに無い品の答え(覚えておく値に null を使わない)。 */
    private static final Object NO_ROW = new Object();

    /** 表を作った元の画面の写し(実体で比べる)。null なら表は無い。 */
    private static QIOItemViewerContainer source;
    /** 写しが変わったか(表を作り直す)。 */
    private static boolean changed = true;
    private static final Object2ObjectOpenCustomHashMap<ItemStack, QIOItemViewerContainer.ItemSlotData> ROWS =
            new Object2ObjectOpenCustomHashMap<>(ItemStackLinkedSet.TYPE_AND_TAG);
    /** EMI の品 → 写しの行(無ければ {@link #NO_ROW})。品の実体は一覧の中で使い回されるので、実体で覚える。表を作り直すたびに捨てる。 */
    private static final Map<EmiStack, Object> ANSWERS = new IdentityHashMap<>();
    private static final BadgeLayout.AmountLabelCache<EmiStack> AMOUNT_LABELS =
            new BadgeLayout.AmountLabelCache<>(CACHE_LIMIT);
    /** 上の帯・左下の札の数の書き方(短い方)。AE2 の側と同じく、一覧の札と取り合わないよう別に持つ。 */
    private static final BadgeLayout.AmountLabelCache<EmiStack> CORNER_LABELS =
            new BadgeLayout.AmountLabelCache<>(CACHE_LIMIT);

    /** EMI の品 → 閉じた間の問い合わせの鍵(品の実体は一覧の中で使い回されるので、実体で覚える)。 */
    private static final Map<EmiStack, Object> KEYS = new IdentityHashMap<>();
    /** このフレームで、閉じた間の数を引いた区画があったか(送るのはフレームの終わりに 1 回。Refined Storage の側と同じ)。 */
    private static boolean remoteDrawn;

    private QioStockBadges() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiQioFeatures.STOCK, QioStockBadges::resetCaches));
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class,
                event -> Features.guard(EmiQioFeatures.STOCK, QioStockBadges::flushAfterFrame));
        // 止めている間は写しの変わった印を付けないので、止める・動かし直すたびに捨てる
        Features.registry().onActiveChange(EmiQioFeatures.STOCK, active -> resetCaches());
        // ほかの側へ、QIO の画面を開いている間はそちらの閉じた間の数を描かないよう名乗る
        // (ほかの側の guard の中で呼ばれるので、こちらの例外でほかの機能を止めないよう、こちらの guard で包む)
        StockClaims.addOtherTerminal(() -> Features.guard(EmiQioFeatures.STOCK, () -> openMenu() != null, false));
        // 閉じた間の順で後の仕組みへ、品ごとに QIO が描くかを名乗る
        StockClaims.setClaim(StockClaims.ORDER_QIO, (ingredient, now) -> Features.guard(EmiQioFeatures.STOCK,
                () -> claims(ingredient, now), StockClaims.Answer.NONE));
    }

    /** 写しが変わった(mixin から)。 */
    public static void markChanged() {
        changed = true;
    }

    private static void resetCaches() {
        resetOpenCaches();
        remoteDrawn = false;
        KEYS.clear();
        QioRemoteStock.clear();
    }

    /** 開いている間の表だけを捨てる(閉じた間の答えは残す)。 */
    private static void resetOpenCaches() {
        source = null;
        changed = true;
        ROWS.clear();
        ROWS.trim();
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
        QIOItemViewerContainer menu = openMenu();
        boolean remote = false;
        if (menu == null) {
            // 画面を閉じた: 開いている間の表を捨てる
            if (source != null) {
                resetOpenCaches();
            }
            if (StockClaims.otherTerminalOpen() || !Features.registry().isOn(EmiQioFeatures.STOCK_QUERY)) {
                // ほかの仕組みの端末を開いている(その間はそちらだけが描く)・閉じた間の問い合わせを切ってある
                return;
            }
            remote = true;
        } else {
            select(menu);
            if (ROWS.isEmpty()) {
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
                        // 先の仕組み(AE2・Refined Storage)が描く品は飛ばし、問いもしない。答えを待っている品は、数だけ
                        // 引いておく(問う品に溜まる。先の返事を待ってから問うと、返事を順に待つ —— Refined Storage の側と同じ)
                        StockClaims.Answer claim = StockClaims.claimedBefore(StockClaims.ORDER_QIO, ingredient, now);
                        if (claim == StockClaims.Answer.AE) {
                            continue;
                        }
                        askedAny = true;
                        StockIndex.Stock answer = QioRemoteStock.get(key, now);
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

    /** 前後のページの品を先読みに溜める(Refined Storage の側と同じ)。 */
    private static void prefetchNeighbours(EmiScreenManager.ScreenSpace space, List<? extends EmiIngredient> stacks,
            int startIndex, long now) {
        int[] r = NeighbourPages.ranges(startIndex, space.pageSize, stacks.size());
        for (int j = r[0]; j < r[1]; j++) {
            QioRemoteStock.prefetch(keyOf(singleStack(stacks.get(j))), now);
        }
        for (int j = r[2]; j < r[3]; j++) {
            QioRemoteStock.prefetch(keyOf(singleStack(stacks.get(j))), now);
        }
    }

    private static void flushAfterFrame() {
        if (!remoteDrawn) {
            return;
        }
        remoteDrawn = false;
        if (Features.registry().isOn(EmiQioFeatures.STOCK_QUERY)) {
            QioRemoteStock.flush(Util.getMillis());
        }
    }

    /**
     * QIO が閉じた間にこの品に数を描くか(閉じた間の順の後の仕組みへ名乗る —— {@link StockClaims})。先の仕組みが描く品は、後の
     * 仕組みが先の答えを先に見るので、ここでは問わない。QIO の画面を開いていれば、後の仕組みは
     * {@link StockClaims#otherTerminalOpen} で描かない。
     */
    private static StockClaims.Answer claims(EmiIngredient ingredient, long now) {
        if (openMenu() != null || !Features.registry().isOn(EmiQioFeatures.STOCK_QUERY)
                || StockClaims.otherTerminalOpen() || !QioRemoteStock.serverAnswers()) {
            // サーバに問い合わせの口が無ければ答えが来ないので、待たせない
            return StockClaims.Answer.NONE;
        }
        NetworkListChannel.ItemKey key = keyOf(singleStack(ingredient));
        if (key == null) {
            return StockClaims.Answer.NONE;
        }
        StockIndex.Stock stock = QioRemoteStock.get(key, now);
        if (stock != null && stock.stored() > 0) {
            return StockClaims.Answer.AE;
        }
        return QioRemoteStock.answered(key, now) ? StockClaims.Answer.NONE : StockClaims.Answer.WAIT;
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

    /** 開いている QIO の画面(開いていなければ null)。 */
    static QIOItemViewerContainer openMenu() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof QIOItemViewerContainer menu)) {
            return null;
        }
        return menu;
    }

    /** 画面の写しが前と違う・変わったなら、表を作り直す。 */
    private static void select(QIOItemViewerContainer menu) {
        if (menu == source && !changed) {
            return;
        }
        source = menu;
        changed = false;
        ROWS.clear();
        ANSWERS.clear();
        Map<?, QIOItemViewerContainer.ItemSlotData> rows =
                ((QIOItemViewerContainerStockAccessor) menu).gomacraftUtility$cachedInventory();
        if (rows == null) {
            return;
        }
        for (QIOItemViewerContainer.ItemSlotData row : rows.values()) {
            if (row == null) {
                continue;
            }
            ItemStack stack = row.getInternalStack();
            if (stack != null && !stack.isEmpty()) {
                ROWS.put(stack, row);
            }
        }
    }

    private static long lookup(EmiStack stack) {
        Object answer = ANSWERS.get(stack);
        if (answer == null) {
            if (ANSWERS.size() >= CACHE_LIMIT) {
                ANSWERS.clear();
            }
            QIOItemViewerContainer.ItemSlotData row = null;
            if (stack.getKey() instanceof Item) {
                ItemStack item = stack.getItemStack();
                if (!item.isEmpty()) {
                    row = ROWS.get(item);
                }
            }
            answer = row == null ? NO_ROW : row;
            ANSWERS.put(stack, answer);
        }
        return answer instanceof QIOItemViewerContainer.ItemSlotData row ? row.count() : 0;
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
