package gomacraft.utility.emoji.client;

import com.hrznstudio.emojiful.CommonClass;
import com.hrznstudio.emojiful.datapack.EmojiRecipe;
import com.hrznstudio.emojiful.platform.Services;
import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emoji.EmojiTable;
import gomacraft.utility.emoji.EmojifulServerList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.LoggerFactory;

/**
 * サーバの渡した一覧を、Emojiful がデータパックの絵文字を読む入口({@code CommonClass#onRecipesUpdated})へ、同じ種類の
 * レシピの形で渡す。この入口は、前のデータパックの絵文字を全部外してから入れ直すので、二重にならない。
 *
 * <p>主スレッドだけが触る。Emojiful の形が変わっていれば、呼び手の guard がこの機能だけを止める。
 */
public final class EmojifulEmojis {
    /** 名前の無いまとまりの見出し(まとまりに分けない一覧)。⚠ {@code Discord} は Emojiful が元から持つまとまりと混ざる。 */
    private static final String UNNAMED = "Server";

    /** 今の接続のサーバが渡した一覧(絵文字のレシピ)と、その接続。無ければ空と null。 */
    private static List<RecipeHolder<EmojiRecipe>> recipes = List.of();
    private static ClientPacketListener owner;

    private EmojifulEmojis() {
    }

    public static void init() {
        // サーバがレシピを送り直すと、Emojiful は表を組み直してこちらの分を外す。その後で入れ直す
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, RecipesUpdatedEvent.class,
                event -> Features.guard(EmojifulServerList.ID, () -> {
                    if (owner != null && owner == Minecraft.getInstance().getConnection()) {
                        CommonClass.onRecipesUpdated(new Emojis(owner.registryAccess()));
                    }
                }));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
                event -> Features.guard(EmojifulServerList.ID, EmojifulEmojis::tick));
    }

    /** サーバの一覧を受けた(入ったとき)。空なら、サーバのレシピのままにする。 */
    public static void onList(String json) {
        EmojiTable table;
        try {
            table = EmojiTable.parse(json);
        } catch (IllegalArgumentException e) {
            LoggerFactory.getLogger(GomacraftUtility.MOD_ID)
                    .warn("gomacraft_utility: サーバの渡した絵文字の一覧を使わない: {}", e.getMessage());
            return;
        }
        if (table.isEmpty()) {
            return;
        }
        List<RecipeHolder<EmojiRecipe>> made = new ArrayList<>();
        // Emojiful は、後に来たまとまりを上に並べる。一覧の順に見せるため、逆から渡す
        for (EmojiTable.Group group : table.groups().reversed()) {
            String category = group.name().isEmpty() ? UNNAMED : group.name();
            for (EmojiTable.Emoji emoji : group.emojis()) {
                // ⚠ 動く絵文字は .gif(Emojiful は URL の終わりで見分ける)。データパックの絵文字と同じ書き方にして、
                // Emojiful が名前ごとに持つ画像の作り置きを使い回す
                String url = "https://cdn.discordapp.com/emojis/" + emoji.id() + (emoji.animated() ? ".gif" : ".png");
                made.add(new RecipeHolder<>(
                        ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "emoji/" + made.size()),
                        new EmojiRecipe(category, emoji.name(), url)));
            }
        }
        recipes = List.copyOf(made);
        owner = Minecraft.getInstance().getConnection();
        if (owner != null) {
            CommonClass.onRecipesUpdated(new Emojis(owner.registryAccess()));
        }
    }

    /** 接続が替わったら、新しいサーバのレシピで組み直す(前のサーバの絵文字を残さない)。 */
    private static void tick() {
        ClientPacketListener now = Minecraft.getInstance().getConnection();
        if (owner == null || now == null || now == owner) {
            return;
        }
        owner = null;
        recipes = List.of();
        CommonClass.onRecipesUpdated(now.getRecipeManager());
    }

    /** Emojiful に見せる、絵文字のレシピだけを持つレシピの表(ゲームのレシピの表には何も足さない)。 */
    private static final class Emojis extends RecipeManager {
        Emojis(HolderLookup.Provider registries) {
            super(registries);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <I extends RecipeInput, T extends Recipe<I>> List<RecipeHolder<T>> getAllRecipesFor(RecipeType<T> type) {
            return type == Services.PLATFORM.getRecipeType() ? (List<RecipeHolder<T>>) (List<?>) recipes : List.of();
        }
    }
}
