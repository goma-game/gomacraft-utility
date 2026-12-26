/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * 在庫の札の描き方・数の書き方を Applied Energistics 2(neoforge/v19.2.18)から移植し、この Mod のために変えた(2026 年)。
 * Copyright (c) 2013 - 2015, AlgorithmX2
 * Copyright (c) 2026 gomagom
 * 許諾の全文は licenses/(jar の中では META-INF/licenses/)。
 */
package gomacraft.utility.emirft.client;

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
import gomacraft.utility.emirft.EmiRftFeatures;
import gomacraft.utility.emirft.net.RftStockPayloads;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import mcjty.rftoolsstorage.modules.scanner.blocks.StorageScannerContainer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

/**
 * EMI の一覧の品に、開いている RFTools Storage のストレージ スキャナーの在庫数と「クラフト可」の印を描く(#132)。置き場・
 * 字の大きさ・印は Refined Storage の側({@code emirs.client.RsStockBadges})と同じ規則({@link BadgeLayout}・
 * {@link SlotAmounts})。
 *
 * <p>スキャナーの画面は全体の写しを持たないので、数はいつもサーバへ問い合わせた答え({@link RftRemoteStock})から引く。
 * どのスキャナーを数えるかはサーバが決める(画面を開いていればそのスキャナー、閉じていれば持っているタブレットの
 * スキャナー —— {@code emirft.net.RftServerStock} の冒頭)。問いの口({@link EmiRftFeatures#STOCK_QUERY})が切れている・
 * サーバに無いときは描かない。
 *
 * <p>ほかの仕組みと同じ所に描かない決まりは {@link StockClaims}: スキャナーの画面を開いている間はこの側だけが描き、閉じて
 * いる間は閉じた間の順の最後({@link StockClaims#ORDER_RFTOOLS})で、先の仕組みが描かない品だけを描く。⚠ EMI の「手持ち」
 * には何も入れない。
 */
public final class RftStockBadges {
    private static final int CACHE_LIMIT = 16384;
    /** EMI の品 → 鍵。品の実体は一覧の中で使い回されるので、実体で覚える。 */
    private static final Map<EmiStack, Optional<RftStockPayloads.Key>> KEYS = new IdentityHashMap<>();
    private static final BadgeLayout.AmountLabelCache<RftStockPayloads.Key> AMOUNT_LABELS =
            new BadgeLayout.AmountLabelCache<>(CACHE_LIMIT);
    /** 上の帯・左下の札の数の書き方(短い方)。ほかの側と同じく、一覧の札と取り合わないよう別に持つ。 */
    private static final BadgeLayout.AmountLabelCache<RftStockPayloads.Key> CORNER_LABELS =
            new BadgeLayout.AmountLabelCache<>(CACHE_LIMIT);

    /** このフレームで数を引いた区画があったか(送るのはフレームの終わりに 1 回。ほかの側と同じ理由)。 */
    private static boolean drawn;
    /** 前のフレームで開いていた画面(替わったら答えを捨てる —— 別のスキャナーの数を出さない)。 */
    private static StorageScannerContainer lastMenu;

    private RftStockBadges() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiRftFeatures.STOCK, RftStockBadges::resetCaches));
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class,
                event -> Features.guard(EmiRftFeatures.STOCK, RftStockBadges::flushAfterFrame));
        Features.registry().onActiveChange(EmiRftFeatures.STOCK, active -> resetCaches());
        // ほかの側へ、スキャナーの画面を開いている間はそちらの閉じた間の数を描かないよう名乗る
        // (ほかの側の guard の中で呼ばれるので、こちらの例外でほかの機能を止めないよう、こちらの guard で包む)
        StockClaims.addOtherTerminal(() -> Features.guard(EmiRftFeatures.STOCK, () -> openMenu() != null, false));
        // 閉じた間の順で後の仕組みへ、品ごとにスキャナーが描くかを名乗る(RFTools は最後 —— 持ち主の決定の順の後ろに足す)
        StockClaims.setClaim(StockClaims.ORDER_RFTOOLS, (ingredient, now) -> Features.guard(EmiRftFeatures.STOCK,
                () -> claims(ingredient, now), StockClaims.Answer.NONE));
    }

    private static void flushAfterFrame() {
        if (!drawn) {
            return;
        }
        drawn = false;
        if (Features.registry().isOn(EmiRftFeatures.STOCK_QUERY)) {
            RftRemoteStock.flush(Util.getMillis());
        }
    }

    private static void resetCaches() {
        drawn = false;
        lastMenu = null;
        KEYS.clear();
        AMOUNT_LABELS.clear();
        CORNER_LABELS.clear();
        RftRemoteStock.clear();
    }

    /** {@code EmiScreenManager.ScreenSpace#render} の最後から呼ばれる(mixin)。 */
    public static void render(EmiScreenManager.ScreenSpace space, EmiDrawContext context, int startIndex) {
        if (space.pageSize <= 0 || space.getType() == SidebarType.CHESS) {
            return;
        }
        StorageScannerContainer menu = openMenu();
        if (menu != lastMenu) {
            // 開いた・閉じた・別のスキャナーへ替わった: 前の答えを捨てる(閉じた後に届いた「届かない」の答えも、ここで捨てる)
            RftRemoteStock.clear();
            lastMenu = menu;
        }
        if (!Features.registry().isOn(EmiRftFeatures.STOCK_QUERY)) {
            return;
        }
        // 画面を閉じている間は、持っているタブレットのスキャナーの数(サーバが決める)。ほかの仕組みの端末を開いている間は
        // そちらだけが描く
        boolean closed = menu == null;
        if (closed && StockClaims.otherTerminalOpen()) {
            return;
        }
        boolean askedAny = !closed;
        long now = Util.getMillis();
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
                    RftStockPayloads.Key key = keyOf(ingredient);
                    if (key == null) {
                        continue;
                    }
                    StockClaims.Answer claim = StockClaims.Answer.NONE;
                    if (closed) {
                        // 先の仕組み(AE2・Refined Storage・QIO など)が描く品は飛ばし、問いもしない。答えを待っている品は、
                        // 数だけ引いておく(問う品に溜まる —— ほかの仕組みの側と同じ)
                        claim = StockClaims.claimedBefore(StockClaims.ORDER_RFTOOLS, ingredient, now);
                        if (claim == StockClaims.Answer.AE) {
                            continue;
                        }
                        askedAny = true;
                    }
                    StockIndex.Stock stock = RftRemoteStock.get(key, now);
                    if (claim == StockClaims.Answer.WAIT || stock == null
                            || (stock.stored() <= 0 && !stock.craftable())) {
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
                    if (band != NONE) {
                        drawCornerBadge(font, buffer, base, cornerMatrix, smallMatrix, key, x, y, stock,
                                (EmiFavorite) ingredient, band == BEFORE_FAVORITE_MARK);
                    } else {
                        drawBadge(font, buffer, mainMatrix, smallMatrix, key, x, y, stock);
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
        if (askedAny) {
            prefetchNeighbours(space, stacks, startIndex, now);
            drawn = true;
        }
    }

    /**
     * スキャナーが閉じた間にこの品に数か「+」を描くか(閉じた間の順の後の仕組みへ名乗る —— {@link StockClaims})。先の仕組みが
     * 描く品は、後の仕組みが先の答えを先に見るので、ここでは問わない。スキャナーの画面を開いていれば、後の仕組みは
     * {@link StockClaims#otherTerminalOpen} で描かない。
     */
    private static StockClaims.Answer claims(EmiIngredient ingredient, long now) {
        if (openMenu() != null || !Features.registry().isOn(EmiRftFeatures.STOCK_QUERY)
                || StockClaims.otherTerminalOpen() || !RftRemoteStock.serverAnswers()) {
            // サーバに問い合わせの口が無ければ答えが来ないので、待たせない
            return StockClaims.Answer.NONE;
        }
        RftStockPayloads.Key key = keyOf(ingredient);
        if (key == null) {
            return StockClaims.Answer.NONE;
        }
        StockIndex.Stock stock = RftRemoteStock.get(key, now);
        if (stock != null && (stock.stored() > 0 || stock.craftable())) {
            return StockClaims.Answer.AE;
        }
        return RftRemoteStock.answered(key, now) || RftRemoteStock.unreachable()
                ? StockClaims.Answer.NONE : StockClaims.Answer.WAIT;
    }

    /** 前後のページの品を先読みに溜める(ほかの側と同じ)。 */
    private static void prefetchNeighbours(EmiScreenManager.ScreenSpace space, List<? extends EmiIngredient> stacks,
            int startIndex, long now) {
        int[] r = NeighbourPages.ranges(startIndex, space.pageSize, stacks.size());
        for (int j = r[0]; j < r[1]; j++) {
            RftRemoteStock.prefetch(keyOf(stacks.get(j)), now);
        }
        for (int j = r[2]; j < r[3]; j++) {
            RftRemoteStock.prefetch(keyOf(stacks.get(j)), now);
        }
    }

    /** 開いているスキャナーの画面(開いていなければ null。携帯のタブレットで開いた画面も同じ型)。 */
    static StorageScannerContainer openMenu() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof StorageScannerContainer menu)) {
            return null;
        }
        return menu;
    }

    /** 右下の数と左上の「+」(ほかの側の {@code drawBadge} と同じ並び)。 */
    private static void drawBadge(Font font, MultiBufferSource.BufferSource buffer, Matrix4f mainMatrix,
            Matrix4f smallMatrix, RftStockPayloads.Key key, int x, int y, StockIndex.Stock stock) {
        if (stock.stored() <= 0) {
            if (stock.craftable()) {
                drawBatchText(font, buffer, mainMatrix, x, y, "+");
            }
            return;
        }
        String label = AMOUNT_LABELS.getOrFormat(key, stock.stored(), false,
                () -> SlotAmounts.format(stock.stored(), SlotAmounts.SLOT));
        drawBatchText(font, buffer, mainMatrix, x, y, label);
        if (stock.craftable()) {
            drawBatchText(font, buffer, smallMatrix, x - 11, y - 11, "+");
        }
    }

    private static final int NONE = 0;
    private static final int TOP_RIGHT = 1;
    private static final int BEFORE_FAVORITE_MARK = 2;

    /** EMI が右下にできる数を出す欄か(ほかの側の {@code topBand} と同じ分け方)。 */
    private static int topBand(EmiIngredient ingredient) {
        if (!(ingredient instanceof EmiFavorite favorite) || favorite instanceof EmiFavorite.Synthetic
                || favorite.getRecipe() == null) {
            return NONE;
        }
        if (!(favorite.getStack() instanceof ItemEmiStack stack) || stack.getAmount() == 1) {
            return NONE;
        }
        return favorite instanceof EmiFavorite.Craftable ? TOP_RIGHT : BEFORE_FAVORITE_MARK;
    }

    /** できる数が右下に出る欄: 在庫の数は左下(幅が無ければ右上)、作れる印は左上の小さな「+」(ほかの側と同じ)。 */
    private static void drawCornerBadge(Font font, MultiBufferSource.BufferSource buffer, Matrix4f base,
            Matrix4f cornerMatrix, Matrix4f smallMatrix, RftStockPayloads.Key key, int x, int y,
            StockIndex.Stock stock, EmiFavorite favorite, boolean beforeFavoriteMark) {
        if (stock.craftable()) {
            drawBatchText(font, buffer, smallMatrix, x - 11, y - 11, "+");
        }
        if (stock.stored() <= 0) {
            return;
        }
        String label = CORNER_LABELS.getOrFormat(key, stock.stored(), true,
                () -> SlotAmounts.format(stock.stored(), SlotAmounts.SLOT_LARGE_FONT));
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

    private static void drawBatchText(Font font, MultiBufferSource.BufferSource buffer, Matrix4f matrix,
            float x, float y, String text) {
        drawText(font, buffer, matrix, text, BadgeLayout.labelX(x, font.width(text), false),
                BadgeLayout.labelY(y, false));
    }

    /** 札を影と字の 2 回でまとめて描く口へ描く(描き方の出典は {@link BadgeLayout})。 */
    private static void drawText(Font font, MultiBufferSource.BufferSource buffer, Matrix4f matrix, String text,
            int drawX, int drawY) {
        font.drawInBatch(text, drawX + 1, drawY + 1, BadgeLayout.COLOR_SHADOW, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, BadgeLayout.FULL_BRIGHT);
        font.drawInBatch(text, drawX, drawY, BadgeLayout.COLOR_TEXT, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, BadgeLayout.FULL_BRIGHT);
    }

    /** 一覧の 1 枠の品(1 つだけの品の枠。タグなど複数の品の枠・液体は null)。 */
    static EmiStack singleStack(EmiIngredient ingredient) {
        if (ingredient instanceof EmiFavorite favorite) {
            ingredient = favorite.getStack();
        }
        if (ingredient == null) {
            return null;
        }
        List<EmiStack> stacks = ingredient.getEmiStacks();
        return stacks.size() == 1 && stacks.get(0).getKey() instanceof Item ? stacks.get(0) : null;
    }

    /** 一覧の 1 枠を鍵にする(品の 1 つだけの枠。ほかは null)。 */
    static RftStockPayloads.Key keyOf(EmiIngredient ingredient) {
        EmiStack stack = singleStack(ingredient);
        if (stack == null) {
            return null;
        }
        Optional<RftStockPayloads.Key> cached = KEYS.get(stack);
        if (cached == null) {
            if (KEYS.size() >= CACHE_LIMIT) {
                KEYS.clear();
            }
            cached = Optional.ofNullable(RftStockPayloads.Key.of(stack.getItemStack()));
            KEYS.put(stack, cached);
        }
        return cached.orElse(null);
    }
}
