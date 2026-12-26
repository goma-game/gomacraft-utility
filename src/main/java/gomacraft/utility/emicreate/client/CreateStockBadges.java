/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * 在庫の札の描き方・数の書き方を Applied Energistics 2(neoforge/v19.2.18)から移植し、この Mod のために変えた(2026 年)。
 * Copyright (c) 2013 - 2015, AlgorithmX2
 * Copyright (c) 2026 gomagom
 * 許諾の全文は licenses/(jar の中では META-INF/licenses/)。
 */
package gomacraft.utility.emicreate.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.packager.InventorySummary;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestMenu;
import com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity;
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
import gomacraft.utility.emiae.client.StockClaims;
import gomacraft.utility.emicreate.EmiCreateFeatures;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;

/**
 * EMI の一覧の品に、開いている Create の Stock Keeper の画面(在庫の要求の画面)が見せている在庫数を描く(#125)。置き場・
 * 字の大きさ・字の書き方は AE2 の側({@code emiae.client.StockBadges})・QIO の側({@code emiqio.client.QioStockBadges})と
 * 同じ規則({@link BadgeLayout}・{@link SlotAmounts})。「+」は描かない({@link EmiCreateFeatures} の「足さないもの」)。
 *
 * <p>数は、Stock Keeper の画面を開いている間だけ、Stock Ticker の画面の側の写し
 * ({@code StockTickerBlockEntity#getLastClientsideStockSnapshotAsSummary}。網の全部の品。画面は開いている間おおむね
 * 1 秒ごとにサーバへ問い合わせ、答えが揃うたびに写しを新しい実体に置き換える —— Create 6.0.10 の jar で確かめた)から引く。
 * 写しの実体が替わったら覚えた答えを捨てる(mixin は要らない)。
 *
 * <p>⚠ 画面を開き直したとき、Create は品の一覧の写しだけを捨てて、数の写しは前のものを残す(画面の作りの中で
 * {@code lastClientsideStockSnapshot} だけを null にする)。古い数を描かないよう、一覧の写しが揃うまでは描かない。
 *
 * <p>ほかの仕組みと同じ所に描かない決まりは {@link StockClaims}(この側は Stock Keeper の画面を開いている間だけ描き、その間は
 * ほかの側が描かない)。⚠ EMI の「手持ち」には何も入れない。
 */
public final class CreateStockBadges {
    private static final int CACHE_LIMIT = 16384;
    /** 無限の在庫(Create の「無限」の数。創造モードの在庫など)の札。 */
    private static final String INFINITE = "∞";

    /** 答えを覚えた元の写し(実体で比べる)。 */
    private static InventorySummary source;
    /** EMI の品 → 在庫の数。品の実体は一覧の中で使い回されるので、実体で覚える。写しが替わるたびに捨てる。 */
    private static final Map<EmiStack, Integer> ANSWERS = new IdentityHashMap<>();
    private static final BadgeLayout.AmountLabelCache<EmiStack> AMOUNT_LABELS =
            new BadgeLayout.AmountLabelCache<>(CACHE_LIMIT);
    /** 上の帯・左下の札の数の書き方(短い方)。AE2 の側と同じく、一覧の札と取り合わないよう別に持つ。 */
    private static final BadgeLayout.AmountLabelCache<EmiStack> CORNER_LABELS =
            new BadgeLayout.AmountLabelCache<>(CACHE_LIMIT);

    private CreateStockBadges() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiCreateFeatures.STOCK, CreateStockBadges::resetCaches));
        Features.registry().onActiveChange(EmiCreateFeatures.STOCK, active -> resetCaches());
        // ほかの側へ、Stock Keeper の画面を開いている間はそちらの閉じた間の数を描かないよう名乗る
        // (ほかの側の guard の中で呼ばれるので、こちらの例外でほかの機能を止めないよう、こちらの guard で包む)
        StockClaims.addOtherTerminal(() -> Features.guard(EmiCreateFeatures.STOCK, () -> openTicker() != null, false));
    }

    private static void resetCaches() {
        source = null;
        ANSWERS.clear();
        AMOUNT_LABELS.clear();
        CORNER_LABELS.clear();
    }

    /** {@code EmiScreenManager.ScreenSpace#render} の最後から呼ばれる(mixin)。 */
    public static void render(EmiScreenManager.ScreenSpace space, EmiDrawContext context, int startIndex) {
        if (space.pageSize <= 0 || space.getType() == SidebarType.CHESS) {
            return;
        }
        InventorySummary summary = openSummary();
        if (summary != source) {
            // 画面を閉じた・写しが替わった: 覚えた答えを捨てる
            ANSWERS.clear();
            source = summary;
        }
        if (summary == null || summary.isEmpty()) {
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
                    int stored = lookup(summary, stack);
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
                                () -> label(stored, SlotAmounts.SLOT));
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
    }

    private static String label(int stored, int width) {
        return stored >= BigItemStack.INF ? INFINITE : SlotAmounts.format(stored, width);
    }

    /** 開いている Stock Keeper の画面の Stock Ticker(開いていなければ null)。 */
    static StockTickerBlockEntity openTicker() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof StockKeeperRequestMenu menu)) {
            return null;
        }
        return menu.contentHolder;
    }

    /** 開いている画面の在庫の写し(開いていない・まだ届いていなければ null)。 */
    static InventorySummary openSummary() {
        StockTickerBlockEntity ticker = openTicker();
        if (ticker == null || ticker.getClientStockSnapshot() == null) {
            return null;
        }
        return ticker.getLastClientsideStockSnapshotAsSummary();
    }

    /** 写しの中のその品の数(Create の比べ方と同じく、品と付加のデータで比べる)。 */
    static int countOf(InventorySummary summary, ItemStack item) {
        return summary.getCountOf(item);
    }

    private static int lookup(InventorySummary summary, EmiStack stack) {
        Integer answer = ANSWERS.get(stack);
        if (answer == null) {
            if (ANSWERS.size() >= CACHE_LIMIT) {
                ANSWERS.clear();
            }
            int count = 0;
            if (stack.getKey() instanceof Item) {
                ItemStack item = stack.getItemStack();
                if (!item.isEmpty()) {
                    count = countOf(summary, item);
                }
            }
            answer = count;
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
            Matrix4f cornerMatrix, EmiStack key, int x, int y, int stored, EmiFavorite favorite,
            boolean beforeFavoriteMark) {
        String label = CORNER_LABELS.getOrFormat(key, stored, true, () -> label(stored, SlotAmounts.SLOT_LARGE_FONT));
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
