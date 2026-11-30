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
import gomacraft.utility.emiae.SlotAmounts;
import gomacraft.utility.emiae.client.StockClaims;
import gomacraft.utility.emiocc.EmiOccFeatures;
import it.unimi.dsi.fastutil.objects.Object2LongOpenCustomHashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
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
 * <p>ほかの仕組みと同じ所に描かない決まりは {@link StockClaims}(この側は端末を開いている間だけ描き、その間はほかの側が
 * 描かない)。⚠ EMI の「手持ち」には何も入れない。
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

    private OccStockBadges() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiOccFeatures.STOCK, OccStockBadges::resetCaches));
        Features.registry().onActiveChange(EmiOccFeatures.STOCK, active -> {
            if (!active) {
                resetCaches();
            }
        });
        // ほかの側へ、端末を開いている間はそちらの閉じた間の数を描かないよう名乗る
        // (ほかの側の guard の中で呼ばれるので、こちらの例外でほかの機能を止めないよう、こちらの guard で包む)
        StockClaims.addOtherTerminal(() -> Features.guard(EmiOccFeatures.STOCK, () -> openMenu() != null, false));
    }

    private static void resetCaches() {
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
        StorageControllerContainerBase menu = openMenu();
        if (menu == null) {
            // 端末を閉じた: 覚えた答えを捨てる(閉じたままの間は何もしない)
            if (source != null) {
                resetCaches();
            }
            return;
        }
        select(stacks(menu));
        if (STOCK.isEmpty()) {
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
