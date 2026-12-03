package gomacraft.utility.features.vanilla_server_join;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.stats.RecipeBookSettings;
import net.minecraft.world.inventory.RecipeBookType;
import net.neoforged.fml.common.asm.enumextension.ExtensionInfo;

/**
 * NeoForge でないサーバとの接続で、レシピ帳の設定({@link RecipeBookSettings})を素の種類だけで読む(#155)。
 *
 * <p>なぜ要るか: NeoForge は {@link RecipeBookType} を enum の拡張で増やせ、Mod の種類の分まで、種類ごとに真偽を 2 つずつ
 * 読み書きする。相手が NeoForge でなければ素の種類の分しか送られてこないので、NeoForge は {@code RecipeBookSettings#read}
 * で読む種類を素の分に絞る。ただし、その判定は手元のプレイヤーの接続({@code Minecraft#getConnection})を見る。プレイヤーは
 * ログインの通信をメインの thread が処理したときに作られ、通信の読み取りは Netty の thread で先に進むので、Mod の多いパックでは、
 * 入った直後のレシピの通信({@code ClientboundRecipePacket})を読む時点でプレイヤーがまだ無い。すると絞りが効かずに Mod の種類まで
 * 読み、後ろのレシピの名前のリストの読みがずれて切断される。
 *
 * <p>ここでは、通信の buffer が持つ接続の種類({@link RegistryFriendlyByteBuf#getConnectionType}。NeoForge が設定の段の終わりに
 * 決めて、遊びの段の読み取りに載せる)で決める。プレイヤーの有無によらない。読まない Mod の種類は既定の値(閉じる・絞らない)にする
 * (NeoForge の絞りのように欠けたままだと、レシピ帳の設定を写すところ({@code replaceFrom})が全部の種類を写そうとして落ちる)。
 */
public final class VanillaRecipeBook {
    private VanillaRecipeBook() {
    }

    /**
     * レシピ帳の設定を素の種類だけで読むか。遊びの段の buffer({@link RegistryFriendlyByteBuf})で、接続の種類が「NeoForge でない」
     * ときだけ true。それ以外(NeoForge の接続・{@link RegistryFriendlyByteBuf} でない buffer)は false で、NeoForge の読み方のまま。
     *
     * <p>⚠ 接続の種類を渡さない(非推奨の 2 引数の)constructor で作った {@link RegistryFriendlyByteBuf} は、NeoForge が種類を
     * 「NeoForge でない」にするので、true になる。遊びの段の通信は、NeoForge が接続の種類を渡して作る。
     */
    public static boolean readsVanillaOnly(FriendlyByteBuf buf) {
        return buf instanceof RegistryFriendlyByteBuf registry && registry.getConnectionType().isOther();
    }

    /** 素の種類の数(Mod が足した種類は、enum の後ろに並ぶ)。 */
    public static int vanillaTypeCount() {
        return vanillaTypeCount(RecipeBookType.getExtensionInfo(), RecipeBookType.values().length);
    }

    /** 拡張の情報から素の種類の数を決める。⚠ 拡張が無いときの vanillaCount は 0 なので、全部の数を使う(NeoForge の ClientHooks と同じ)。 */
    static int vanillaTypeCount(ExtensionInfo info, int total) {
        return info.extended() ? Math.min(info.vanillaCount(), total) : total;
    }

    /** 素の種類か(NeoForge でないサーバが番号を知っている種類か)。送る側の絞りが使う。 */
    public static boolean isVanillaType(RecipeBookType type) {
        return isVanillaOrdinal(type.ordinal(), vanillaTypeCount());
    }

    static boolean isVanillaOrdinal(int ordinal, int vanillaCount) {
        return ordinal < vanillaCount;
    }

    /**
     * NeoForge でない相手から来たレシピ帳の設定を読む。素の種類の分だけ読み、Mod の種類は既定の値(閉じる・絞らない)にする。
     *
     * <p>⚠ 受け入れること: Mod の種類のレシピ帳の開閉・絞りは、レシピの通信が来るたびに既定の値へ戻る(相手はその種類を知らず、
     * 値を持たない。手元で開いても、次の通信で閉じる)。
     */
    public static RecipeBookSettings read(FriendlyByteBuf buf) {
        RecipeBookSettings settings = new RecipeBookSettings();
        RecipeBookType[] types = RecipeBookType.values();
        int vanilla = vanillaTypeCount();
        for (int i = 0; i < vanilla; i++) {
            settings.setOpen(types[i], buf.readBoolean());
            settings.setFiltering(types[i], buf.readBoolean());
        }
        return settings;
    }
}
