/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * 在庫の札の描き方・数の書き方を Applied Energistics 2(neoforge/v19.2.18)から移植し、この Mod のために変えた(2026 年)。
 * Copyright (c) 2013 - 2015, AlgorithmX2
 * Copyright (c) 2026 gomagom
 * 許諾の全文は licenses/(jar の中では META-INF/licenses/)。
 */
package gomacraft.utility.emirs.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.refinedmods.refinedstorage.api.resource.repository.ResourceRepository;
import com.refinedmods.refinedstorage.common.Platform;
import com.refinedmods.refinedstorage.common.api.grid.view.GridResource;
import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;
import com.refinedmods.refinedstorage.common.grid.AbstractGridContainerMenu;
import com.refinedmods.refinedstorage.common.support.resource.FluidResource;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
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
import gomacraft.utility.emiae.NeighbourPages;
import gomacraft.utility.emiae.StockIndex;
import gomacraft.utility.emiae.client.StockClaims;
import gomacraft.utility.emirs.EmiRsFeatures;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

/**
 * EMI の一覧の品に、Refined Storage のネットワークの在庫数と「クラフト可」の印を描く(#89)。置き場・字の大きさ・印は
 * AE2 の側({@code emiae.client.StockBadges})と同じ規則({@link BadgeLayout}): 数は右下(EMI ができる数を右下に出す欄では
 * 左下、幅が無ければ右上)、作れる印は左上の小さな「+」(在庫が無くて作れるなら右下に「+」だけ)。
 *
 * <p>数は、格子の端末を開いている間はその手元の写し({@code AbstractGridContainerMenu#getRepository} の {@code getAmount} と
 * {@code isSticky}。どちらも表を引くだけ)から、閉じている間はサーバへ問い合わせた答え({@link RsRemoteStock})から引く。
 * 字の書き方も AE2 の札と同じ幅({@link SlotAmounts}。液体はバケツの数)。格子を開いていても無効(電力切れ・範囲の外)
 * なら描かない。AE2 と同じ所に描かない決まりは {@link StockClaims}。⚠ EMI の「手持ち」には何も入れない。
 */
public final class RsStockBadges {
    /** EMI の品 → Refined Storage の鍵。品の実体は一覧の中で使い回されるので、実体で覚える。 */
    private static final Map<EmiStack, Optional<PlatformResourceKey>> KEYS = new IdentityHashMap<>();
    private static final int KEY_CACHE_LIMIT = 16384;
    private static final BadgeLayout.AmountLabelCache<PlatformResourceKey> AMOUNT_LABELS =
            new BadgeLayout.AmountLabelCache<>(KEY_CACHE_LIMIT);
    /** 上の帯・左下の札の数の書き方(短い方)。AE2 の側と同じく、一覧と履歴で取り合わないよう別に持つ。 */
    private static final BadgeLayout.AmountLabelCache<PlatformResourceKey> CORNER_LABELS =
            new BadgeLayout.AmountLabelCache<>(KEY_CACHE_LIMIT);
    /** 液体の 1 バケツの量(Refined Storage の液体の量は NeoForge の量 —— AE2 の液体の札と同じ単位で書く)。 */
    private static final long BUCKET = 1000;

    /** このフレームで、閉じた間の数を引いた区画があったか(送るのはフレームの終わりに 1 回。AE2 の側と同じ理由 —— #107)。 */
    private static boolean remoteDrawn;

    private RsStockBadges() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiRsFeatures.STOCK, RsStockBadges::resetCaches));
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class,
                event -> Features.guard(EmiRsFeatures.STOCK, RsStockBadges::flushAfterFrame));
        Features.registry().onActiveChange(EmiRsFeatures.STOCK, active -> {
            if (!active) {
                resetCaches();
            }
        });
        // AE2 の側へ、格子の端末を開いている間は AE2 の閉じた間の数を描かないよう名乗る
        // (格子が電力切れ・範囲の外で無効でも、開いている間は AE2 には描かせない)
        // (AE2 の guard の中で呼ばれるので、こちらの例外で AE2 の機能を止めないよう、こちらの guard で包む)
        StockClaims.addOtherTerminal(() -> Features.guard(EmiRsFeatures.STOCK, () -> openMenu() != null, false));
        // 閉じた間の順で後の仕組み(QIO)へ、品ごとに Refined Storage が描くかを名乗る(#121)
        StockClaims.setClaim(StockClaims.ORDER_RS, (ingredient, now) -> Features.guard(EmiRsFeatures.STOCK,
                () -> claims(ingredient, now), StockClaims.Answer.NONE));
    }

    /**
     * Refined Storage が格子を閉じている間にこの品に数か印を描くか({@link #render} の閉じた間の分かれ方と同じ。AE2 が描く品
     * は、後の仕組みが AE2 の答えを先に見るので、ここでは問わない)。格子を開いていれば、後の仕組みは
     * {@link StockClaims#otherTerminalOpen} で描かない。
     */
    private static StockClaims.Answer claims(EmiIngredient ingredient, long now) {
        if (openMenu() != null || !Features.registry().isOn(EmiRsFeatures.STOCK_QUERY)
                || StockClaims.otherTerminalOpen() || !RsRemoteStock.serverAnswers()) {
            // サーバに問い合わせの口が無ければ答えが来ないので、待たせない
            return StockClaims.Answer.NONE;
        }
        PlatformResourceKey key = keyOf(ingredient);
        if (key == null) {
            return StockClaims.Answer.NONE;
        }
        StockIndex.Stock stock = RsRemoteStock.get(key, now);
        if (stock != null && (stock.stored() > 0 || stock.craftable())) {
            return StockClaims.Answer.AE;
        }
        return RsRemoteStock.answered(key, now) ? StockClaims.Answer.NONE : StockClaims.Answer.WAIT;
    }

    private static void flushAfterFrame() {
        if (!remoteDrawn) {
            return;
        }
        remoteDrawn = false;
        if (Features.registry().isOn(EmiRsFeatures.STOCK_QUERY)) {
            RsRemoteStock.flush(Util.getMillis());
        }
    }

    private static void resetCaches() {
        remoteDrawn = false;
        KEYS.clear();
        AMOUNT_LABELS.clear();
        CORNER_LABELS.clear();
        RsRemoteStock.clear();
    }

    /** {@code EmiScreenManager.ScreenSpace#render} の最後から呼ばれる(mixin)。 */
    public static void render(EmiScreenManager.ScreenSpace space, EmiDrawContext context, int startIndex) {
        if (space.pageSize <= 0 || space.getType() == SidebarType.CHESS) {
            return;
        }
        long now = Util.getMillis();
        AbstractGridContainerMenu menu = openMenu();
        ResourceRepository<GridResource> repository = menu == null ? null : menu.getRepository();
        Function<PlatformResourceKey, StockIndex.Stock> lookup;
        boolean remote = false;
        if (menu != null && (repository == null || !menu.isActive())) {
            // 格子を開いているが無効(電力切れ・範囲の外。Refined Storage の格子も枠を無効の表示にする): 何も描かない。
            // 写しは無効になっても消えない(消えるのは invalidate のときだけ)ので、古い数を出さない
            return;
        } else if (repository != null) {
            // 格子の端末を開いている: Refined Storage が端末へ送っている写しから(サーバへは問わない)
            lookup = key -> {
                long amount = repository.getAmount(key);
                boolean craftable = repository.isSticky(key);
                return amount > 0 || craftable ? new StockIndex.Stock(amount, craftable) : null;
            };
        } else if (StockClaims.otherTerminalOpen()) {
            // ほかの仕組み(Integrated Terminals など)の端末を開いている: その間はそちらだけが描く(#94)
            return;
        } else if (Features.registry().isOn(EmiRsFeatures.STOCK_QUERY)) {
            lookup = key -> RsRemoteStock.get(key, now);
            remote = true;
        } else {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        boolean largeFonts = Platform.INSTANCE.getConfig().getGrid().isLargeFont();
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
        // 閉じた間に、AE2 が描かない品が 1 つでも在ったか(全部を AE2 が描くなら、先読みもしない)
        boolean askedAny = false;
        pose.pushPose();
        try {
            outer:
            for (int yo = 0; yo < space.th; yo++) {
                for (int xo = 0; xo < space.getWidth(yo); xo++) {
                    if (i >= stacks.size()) {
                        break outer;
                    }
                    EmiIngredient ingredient = stacks.get(i++);
                    PlatformResourceKey key = keyOf(ingredient);
                    if (key == null) {
                        continue;
                    }
                    // 格子を閉じているときは、AE2 が描く品と、AE2 の答えを待っている品を飛ばす(AE2 の端末を開いている
                    // 間は、全部を AE2 が描く)。AE2 が描く品は問いもしない。答えを待っている品は、数だけ引いておく
                    // (閉じた間は、これで問う品に溜まる。AE2 の返事を待ってから問うと、返事を順に待つ —— #107)
                    if (repository == null) {
                        StockClaims.Answer claim = StockClaims.aeClaims(ingredient, now);
                        if (claim == StockClaims.Answer.AE) {
                            continue;
                        }
                        askedAny = true;
                        if (claim == StockClaims.Answer.WAIT) {
                            lookup.apply(key);
                            continue;
                        }
                    }
                    StockIndex.Stock stock = lookup.apply(key);
                    if (stock == null || (stock.stored() <= 0 && !stock.craftable())) {
                        continue;
                    }
                    if (buffer == null) {
                        base = new Matrix4f(pose.last().pose()).translate(0.0f, 0.0f, BadgeLayout.Z_OFFSET);
                        float mainScale = BadgeLayout.scale(largeFonts);
                        mainMatrix = new Matrix4f(base).scale(mainScale, mainScale, mainScale);
                        smallMatrix = largeFonts
                                ? new Matrix4f(base)
                                        .scale(BadgeLayout.SCALE_SMALL, BadgeLayout.SCALE_SMALL, BadgeLayout.SCALE_SMALL)
                                : mainMatrix;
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
                        drawBadge(font, buffer, mainMatrix, smallMatrix, largeFonts, key, x, y, stock);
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

    /** 前後のページの品を先読みに溜める(AE2 の側と同じ —— #107)。 */
    private static void prefetchNeighbours(EmiScreenManager.ScreenSpace space, List<? extends EmiIngredient> stacks,
            int startIndex, long now) {
        int[] r = NeighbourPages.ranges(startIndex, space.pageSize, stacks.size());
        for (int j = r[0]; j < r[1]; j++) {
            RsRemoteStock.prefetch(keyOf(stacks.get(j)), now);
        }
        for (int j = r[2]; j < r[3]; j++) {
            RsRemoteStock.prefetch(keyOf(stacks.get(j)), now);
        }
    }

    /** 開いている格子の端末(開いていなければ null)。 */
    private static AbstractGridContainerMenu openMenu() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof AbstractGridContainerMenu menu)) {
            return null;
        }
        return menu;
    }

    /** AE2 の札と同じ短い書き方(幅は {@link SlotAmounts})。液体はバケツの数で書く。 */
    private static String format(PlatformResourceKey key, long amount, int width) {
        return SlotAmounts.format(amount, key instanceof FluidResource ? BUCKET : 1, width);
    }

    /** 右下の数と左上の「+」(AE2 の側の {@code drawBadge} と同じ並び)。 */
    private static void drawBadge(Font font, MultiBufferSource.BufferSource buffer, Matrix4f mainMatrix,
            Matrix4f smallMatrix, boolean largeFonts, PlatformResourceKey key, int x, int y, StockIndex.Stock stock) {
        if (stock.stored() <= 0) {
            if (stock.craftable()) {
                drawBatchText(font, buffer, mainMatrix, x, y, "+", largeFonts);
            }
            return;
        }
        String label = AMOUNT_LABELS.getOrFormat(key, stock.stored(), largeFonts,
                () -> format(key, stock.stored(), largeFonts ? SlotAmounts.SLOT_LARGE_FONT : SlotAmounts.SLOT));
        drawBatchText(font, buffer, mainMatrix, x, y, label, largeFonts);
        if (stock.craftable()) {
            drawBatchText(font, buffer, smallMatrix, x - 11, y - 11, "+", false);
        }
    }

    private static final int NONE = 0;
    private static final int TOP_RIGHT = 1;
    private static final int BEFORE_FAVORITE_MARK = 2;

    /** EMI が右下にできる数を出す欄か(AE2 の側の {@code StockBadges#topBand} と同じ分け方。EMI 1.1.24 の jar で確かめた形)。 */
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

    /** できる数が右下に出る欄: 在庫の数は左下(幅が無ければ右上)、作れる印は左上の小さな「+」(AE2 の側と同じ)。 */
    private static void drawCornerBadge(Font font, MultiBufferSource.BufferSource buffer, Matrix4f base,
            Matrix4f cornerMatrix, Matrix4f smallMatrix, PlatformResourceKey key, int x, int y,
            StockIndex.Stock stock, EmiFavorite favorite, boolean beforeFavoriteMark) {
        if (stock.craftable()) {
            drawBatchText(font, buffer, smallMatrix, x - 11, y - 11, "+", false);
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
            float x, float y, String text, boolean largeFonts) {
        drawText(font, buffer, matrix, text, BadgeLayout.labelX(x, font.width(text), largeFonts),
                BadgeLayout.labelY(y, largeFonts));
    }

    private static void drawText(Font font, MultiBufferSource.BufferSource buffer, Matrix4f matrix, String text,
            int drawX, int drawY) {
        font.drawInBatch(text, drawX + 1, drawY + 1, BadgeLayout.COLOR_SHADOW, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, BadgeLayout.FULL_BRIGHT);
        font.drawInBatch(text, drawX, drawY, BadgeLayout.COLOR_TEXT, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, BadgeLayout.FULL_BRIGHT);
    }

    /** 一覧の 1 枠を Refined Storage の鍵にする(品・液体の 1 つだけの枠。タグなど複数の品の枠は null)。 */
    static PlatformResourceKey keyOf(EmiIngredient ingredient) {
        if (ingredient instanceof EmiFavorite favorite) {
            ingredient = favorite.getStack();
        }
        if (ingredient == null) {
            return null;
        }
        List<EmiStack> stacks = ingredient.getEmiStacks();
        if (stacks.size() != 1) {
            return null;
        }
        EmiStack stack = stacks.get(0);
        Optional<PlatformResourceKey> cached = KEYS.get(stack);
        if (cached == null) {
            if (KEYS.size() >= KEY_CACHE_LIMIT) {
                KEYS.clear();
            }
            cached = Optional.ofNullable(toKey(stack));
            KEYS.put(stack, cached);
        }
        return cached.orElse(null);
    }

    private static PlatformResourceKey toKey(EmiStack stack) {
        Object key = stack.getKey();
        if (key instanceof Item) {
            return ItemResource.ofItemStack(stack.getItemStack());
        }
        if (key instanceof Fluid fluid) {
            DataComponentPatch patch = stack.getComponentChanges();
            return new FluidResource(fluid, patch == null ? DataComponentPatch.EMPTY : patch);
        }
        return null;
    }
}
