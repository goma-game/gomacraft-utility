package gomacraft.utility.mixin.vanilla_server_join;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import gomacraft.utility.features.vanilla_server_join.VanillaRecipeBook;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.stats.RecipeBookSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * NeoForge でないサーバから来たレシピ帳の設定を、素の種類の分だけ読む(理由は {@link VanillaRecipeBook}、#155)。
 *
 * <p>決めるのは通信の buffer が持つ接続の種類({@link VanillaRecipeBook#readsVanillaOnly})だけで、手元のプレイヤーの有無によらない
 * (NeoForge の絞りはプレイヤーの接続を見るので、入った直後の読み取りで効かないことがある)。NeoForge のサーバとの接続・
 * シングルプレイ(通信を符号にしない)では今までどおり読む。
 *
 * <p>⚠ 機能の有効({@code isOn})では分けず、{@code Features.guard} も通さない(機能の規則の例外。送る側の絞り
 * {@code ClientCommonPacketListenerVanillaJoinMixin} と同じ理由)。NeoForge でないサーバへ入った後に機能を切った・FAILED に
 * なったときに NeoForge の読み方へ戻すと、ログインの前なら読みがずれ、後なら Mod の種類が欠けた設定を写すところ
 * ({@code RecipeBookSettings#replaceFrom})で落ち、どちらでも切断される。だから、当たっている限り接続の種類だけで動く。
 * 読み取りの例外は、元の処理と同じく呼び手(通信の読み取り)へそのまま投げる。元の処理({@code original.call})はそのまま呼ぶ。
 */
@Mixin(RecipeBookSettings.class)
public abstract class RecipeBookSettingsVanillaReadMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$recipe_book_read", min = 1)
    @WrapMethod(method = "read(Lnet/minecraft/network/FriendlyByteBuf;)Lnet/minecraft/stats/RecipeBookSettings;", require = 0)
    private static RecipeBookSettings gomacraftUtility$readVanillaTypes(FriendlyByteBuf buf,
            Operation<RecipeBookSettings> original) {
        if (!VanillaRecipeBook.readsVanillaOnly(buf)) {
            return original.call(buf);
        }
        return VanillaRecipeBook.read(buf);
    }
}
