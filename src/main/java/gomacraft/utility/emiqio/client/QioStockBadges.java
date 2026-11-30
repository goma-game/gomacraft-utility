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
import gomacraft.utility.emiae.SlotAmounts;
import gomacraft.utility.emiae.client.StockClaims;
import gomacraft.utility.emiqio.EmiQioFeatures;
import gomacraft.utility.mixin.emi_qio_stock.QIOItemViewerContainerStockAccessor;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import mekanism.common.inventory.container.QIOItemViewerContainer;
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
 * <p>ほかの仕組みと同じ所に描かない決まりは {@link StockClaims}(この側は QIO の画面を開いている間だけ描き、その間はほかの
 * 側が描かない)。⚠ EMI の「手持ち」には何も入れない。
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

    private QioStockBadges() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiQioFeatures.STOCK, QioStockBadges::resetCaches));
        // 止めている間は写しの変わった印を付けないので、止める・動かし直すたびに捨てる
        Features.registry().onActiveChange(EmiQioFeatures.STOCK, active -> resetCaches());
        // ほかの側へ、QIO の画面を開いている間はそちらの閉じた間の数を描かないよう名乗る
        // (ほかの側の guard の中で呼ばれるので、こちらの例外でほかの機能を止めないよう、こちらの guard で包む)
        StockClaims.addOtherTerminal(() -> Features.guard(EmiQioFeatures.STOCK, () -> openMenu() != null, false));
    }

    /** 写しが変わった(mixin から)。 */
    public static void markChanged() {
        changed = true;
    }

    private static void resetCaches() {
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
        QIOItemViewerContainer menu = openMenu();
        if (menu == null) {
            // 画面を閉じた: 覚えた答えを捨てる(閉じたままの間は何もしない)
            if (source != null) {
                resetCaches();
            }
            return;
        }
        select(menu);
        if (ROWS.isEmpty()) {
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
                    long stored = lookup(stack);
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
