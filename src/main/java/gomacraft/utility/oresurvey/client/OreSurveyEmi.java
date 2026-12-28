package gomacraft.utility.oresurvey.client;

import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import dev.emi.emi.runtime.EmiHidden;
import dev.emi.emi.runtime.EmiReloadManager;
import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.oresurvey.OreCharts;
import gomacraft.utility.oresurvey.OreSurvey;
import gomacraft.utility.oresurvey.OreTally;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/** 数えた鉱石の EMI の分類。1 ページ = ディメンション 1 つと鉱石 1 種類。 */
public final class OreSurveyEmi {
    private static final int WIDTH = 160;
    private static final int HEIGHT = 111;
    private static final int SLOT = 18;
    /** 上の行に並べる鉱石の数(右端はツルハシの場所)。 */
    private static final int MAX_SLOTS = 7;
    private static final int CHART_TOP = 55;
    private static final int CHART_BOTTOM = 99;
    private static final int TEXT = 0xFF404040;
    /** 標本が少ない間の、チャンクの数の色。 */
    private static final int FEW_TEXT = 0xFFB04A00;
    /** これより少ない間は、標本が少ないと見せる。 */
    private static final int FEW_CHUNKS = 256;
    private static final int AXIS = 0xFF8B8B8B;
    private static final int BAR = 0xFF6F9A6F;
    private static final int BEST_BAR = 0xFF2F6F3F;

    /** 掘れるツルハシを調べる順(弱い順)。 */
    private static final List<Item> PICKAXES = List.of(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE,
            Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE);

    private static final EmiRecipeCategory CATEGORY = new EmiRecipeCategory(
            ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, OreSurvey.ID),
            EmiStack.of(Items.DEEPSLATE_DIAMOND_ORE));

    private OreSurveyEmi() {
    }

    /** EMI の読み直しのたびに呼ばれる。 */
    public static void register(EmiRegistry registry) {
        registry.addCategory(CATEGORY);
        // 全部の plugin の後に組む: EMI は、無効にされた品を 1 つでも持つページを丸ごと消すので、先に外す
        registry.addDeferredRecipes(add -> Features.guard(OreSurvey.ID, () -> {
            for (OreCharts.Chart chart : OreSurveyClient.charts()) {
                Page page = new Page(chart);
                if (!page.blocks.isEmpty()) {
                    add.accept(page);
                }
            }
        }));
    }

    static void reload() {
        EmiReloadManager.reload();
    }

    private static final class Page implements EmiRecipe {
        private final OreCharts.Chart chart;
        private final ResourceLocation id;
        private final List<EmiStack> blocks = new ArrayList<>();
        private final List<EmiStack> outputs = new ArrayList<>();

        Page(OreCharts.Chart chart) {
            this.chart = chart;
            // 頭の「/」は、レシピのファイルが無い(組み立てた)ページの印(EMI の決まり)
            this.id = ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID,
                    "/" + OreSurvey.ID + "/" + path(chart.dimension()) + "/" + path(chart.kind()));
            for (String block : chart.blocks()) {
                EmiStack stack = EmiStack.of(BuiltInRegistries.BLOCK.get(ResourceLocation.parse(block)));
                if (!stack.isEmpty() && !EmiHidden.isDisabled(stack)) {
                    blocks.add(stack);
                }
            }
            outputs.addAll(blocks);
            for (String drop : chart.drops()) {
                EmiStack stack = EmiStack.of(BuiltInRegistries.ITEM.get(ResourceLocation.parse(drop)));
                if (!stack.isEmpty() && !EmiHidden.isDisabled(stack) && !outputs.contains(stack)) {
                    outputs.add(stack);
                }
            }
        }

        private static String path(String id) {
            return id.replace(':', '/');
        }

        @Override
        public EmiRecipeCategory getCategory() {
            return CATEGORY;
        }

        @Override
        public ResourceLocation getId() {
            return id;
        }

        @Override
        public List<EmiIngredient> getInputs() {
            return List.of();
        }

        /** 鉱石の「使い道」からも来られるように。 */
        @Override
        public List<EmiIngredient> getCatalysts() {
            return List.copyOf(blocks);
        }

        @Override
        public List<EmiStack> getOutputs() {
            return outputs;
        }

        @Override
        public boolean supportsRecipeTree() {
            return false;
        }

        /** 作るものではないので、「作れるもの」の一覧に出さない。 */
        @Override
        public boolean hideCraftable() {
            return true;
        }

        @Override
        public int getDisplayWidth() {
            return WIDTH;
        }

        @Override
        public int getDisplayHeight() {
            return HEIGHT;
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
            for (int i = 0; i < Math.min(blocks.size(), MAX_SLOTS); i++) {
                // 溢れる分は、最後の 1 枠で順に替わる
                EmiIngredient shown = i == MAX_SLOTS - 1 && blocks.size() > MAX_SLOTS
                        ? EmiIngredient.of(blocks.subList(i, blocks.size())) : blocks.get(i);
                widgets.addSlot(shown, i * SLOT, 0).recipeContext(this);
            }
            ItemStack pickaxe = pickaxe();
            if (!pickaxe.isEmpty()) {
                widgets.addSlot(EmiStack.of(pickaxe), WIDTH - SLOT, 0).drawBack(false);
            }
            Component dimension = dimensionName(chart.dimension());
            Component amount = Component.translatable("gomacraft_utility.ore_survey.per_chunk", number(chart.total()));
            Component best = Component.translatable("gomacraft_utility.ore_survey.best",
                    bottom(chart.bestBin()), top(chart.bestBin()));
            Component sampled = Component.translatable("gomacraft_utility.ore_survey.sampled", chart.chunks());
            Font font = Minecraft.getInstance().font;
            // 個数は右に寄せ、ディメンションの名前は残りの幅に切り詰める(全部は、当てると出る)
            int amountWidth = font.width(amount);
            widgets.addText(amount, WIDTH - amountWidth, 21, TEXT, false);
            widgets.addText(Component.literal(fit(font, dimension, WIDTH - amountWidth - 6)), 0, 21, TEXT, false);
            widgets.addText(Component.literal(fit(font, best, WIDTH)), 0, 32, TEXT, false);
            // 何チャンクの平均かは、いつも出す(新しい地形しか数えないので、少ないままのワールドがある)
            widgets.addText(Component.literal(fit(font, sampled, WIDTH)), 0, 43,
                    chart.chunks() < FEW_CHUNKS ? FEW_TEXT : TEXT, false);
            widgets.addTooltipText(List.of(dimension, amount, best, sampled), 0, 20, WIDTH, 33);
            widgets.addDrawable(0, CHART_TOP, WIDTH, HEIGHT - CHART_TOP, this::drawChart).tooltip(this::barTooltip);
        }

        private void drawChart(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int bins = chart.perChunk().size();
            int best = chart.bestBin() - chart.firstBin();
            float peak = chart.perChunk().get(best);
            int height = CHART_BOTTOM - CHART_TOP;
            for (int i = 0; i < bins; i++) {
                float value = chart.perChunk().get(i);
                if (value <= 0 || peak <= 0) {
                    continue;
                }
                int left = i * WIDTH / bins;
                int right = Math.max(left + 1, (i + 1) * WIDTH / bins - (WIDTH / bins > 3 ? 1 : 0));
                // 少しでも在る高さは 1 ドット残す
                int bar = Math.max(1, Math.round(value / peak * height));
                graphics.fill(left, height - bar, right, height, i == best ? BEST_BAR : BAR);
            }
            graphics.fill(0, height, WIDTH, height + 1, AXIS);
            Font font = Minecraft.getInstance().font;
            String low = "Y " + bottom(chart.firstBin());
            String high = "Y " + top(chart.firstBin() + bins - 1);
            graphics.drawString(font, low, 0, height + 3, TEXT, false);
            graphics.drawString(font, high, WIDTH - font.width(high), height + 3, TEXT, false);
        }

        private List<ClientTooltipComponent> barTooltip(int mouseX, int mouseY) {
            int bins = chart.perChunk().size();
            // 描く側の分け方(i * WIDTH / bins)の逆。端数で隣の棒を指さないよう、同じ式で探す
            int i = Math.clamp((long) mouseX * bins / WIDTH, 0, bins - 1);
            while (i + 1 < bins && (i + 1) * WIDTH / bins <= mouseX) {
                i++;
            }
            int bin = chart.firstBin() + i;
            return List.of(ClientTooltipComponent.create(Component.translatable("gomacraft_utility.ore_survey.bar",
                    bottom(bin), top(bin), number(chart.at(bin))).getVisualOrderText()));
        }

        /** 全部の鉱石を掘れる、一番弱いツルハシ。無ければ空(ふつうのツルハシでは掘れない鉱石)。 */
        private ItemStack pickaxe() {
            for (Item item : PICKAXES) {
                ItemStack stack = new ItemStack(item);
                boolean all = true;
                for (String name : chart.blocks()) {
                    Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(name));
                    all &= stack.isCorrectToolForDrops(block.defaultBlockState());
                }
                if (all) {
                    return stack;
                }
            }
            return ItemStack.EMPTY;
        }
    }

    private static int bottom(int bin) {
        return bin * OreTally.BIN;
    }

    private static int top(int bin) {
        return bin * OreTally.BIN + OreTally.BIN - 1;
    }

    private static String fit(Font font, Component text, int width) {
        String s = text.getString();
        return font.width(s) <= width ? s
                : font.plainSubstrByWidth(s, Math.max(0, width - font.width("…"))) + "…";
    }

    /** 1 チャンクあたりの数。小さい数ほど細かく出す。 */
    private static String number(float value) {
        if (value >= 10) {
            return String.format(Locale.ROOT, "%.0f", value);
        }
        if (value >= 0.1F) {
            return String.format(Locale.ROOT, "%.1f", value);
        }
        return value >= 0.001F ? String.format(Locale.ROOT, "%.3f", value) : "< 0.001";
    }

    private static Component dimensionName(String dimension) {
        ResourceLocation id = ResourceLocation.parse(dimension);
        if (id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) {
            // バニラには名前の訳が無いので、この Mod の持つ名前を使う(座標の共有と同じ)
            return Component.translatableWithFallback("gomacraft_utility.location." + id.getPath(), id.toString());
        }
        return Component.translatableWithFallback(id.toLanguageKey("dimension"), words(id.getPath()));
    }

    /** 訳の無いディメンションの名前: {@code the_other} → {@code The Other}。 */
    private static String words(String path) {
        StringBuilder out = new StringBuilder();
        for (String word : path.substring(path.lastIndexOf('/') + 1).split("_")) {
            if (!word.isEmpty()) {
                out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word, 1, word.length());
            }
        }
        return out.isEmpty() ? path : out.toString();
    }
}
