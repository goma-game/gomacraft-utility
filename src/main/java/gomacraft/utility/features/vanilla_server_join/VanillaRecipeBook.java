package gomacraft.utility.features.vanilla_server_join;

import java.util.Arrays;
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
 * (欠けたままだと、レシピ帳の設定を写すところ({@code replaceFrom})で落ちる)。
 */
public final class VanillaRecipeBook {
    private VanillaRecipeBook() {
    }

    /** NeoForge でない相手との遊びの段の通信か(buffer が接続の種類を持たないときは false = 今までどおり読む)。 */
    public static boolean isVanillaConnection(FriendlyByteBuf buf) {
        return buf instanceof RegistryFriendlyByteBuf registry && registry.getConnectionType().isOther();
    }

    /** 素の種類の数(Mod が足した種類は、enum の後ろに並ぶ)。拡張が無ければ全部。 */
    public static int vanillaTypeCount() {
        ExtensionInfo info = RecipeBookType.getExtensionInfo();
        // ⚠ 拡張が無いときの vanillaCount は 0 なので使わない(NeoForge の ClientHooks と同じ決め方)
        return info.extended() ? info.vanillaCount() : RecipeBookType.values().length;
    }

    /** 素の種類か(NeoForge でないサーバが番号を知っている種類か)。 */
    public static boolean isVanillaType(RecipeBookType type) {
        return type.ordinal() < vanillaTypeCount();
    }

    /** NeoForge でない相手から来たレシピ帳の設定を読む。素の種類の分だけ読み、Mod の種類は既定の値のまま。 */
    public static RecipeBookSettings read(FriendlyByteBuf buf) {
        RecipeBookSettings settings = new RecipeBookSettings();
        for (RecipeBookType type : typesToRead(RecipeBookType.values(), vanillaTypeCount())) {
            settings.setOpen(type, buf.readBoolean());
            settings.setFiltering(type, buf.readBoolean());
        }
        return settings;
    }

    /** 読む種類(前から {@code vanillaCount} 個)。試験のため、種類の型によらない形で持つ。 */
    static <T> T[] typesToRead(T[] all, int vanillaCount) {
        return Arrays.copyOfRange(all, 0, Math.min(all.length, Math.max(0, vanillaCount)));
    }
}
