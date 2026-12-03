package gomacraft.utility.mixin.vanilla_server_join;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import gomacraft.utility.Features;
import gomacraft.utility.features.vanilla_server_join.VanillaRecipeBook;
import gomacraft.utility.features.vanilla_server_join.VanillaServerJoin;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.stats.RecipeBookSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * NeoForge でないサーバから来たレシピ帳の設定を、素の種類の分だけ読む(理由は {@link VanillaRecipeBook}、#155)。
 *
 * <p>決めるのは通信の buffer が持つ接続の種類で、手元のプレイヤーの有無によらない(NeoForge の絞りはプレイヤーの接続を見るので、
 * 入った直後の読み取りで効かないことがある)。NeoForge のサーバとの接続・シングルプレイ(通信を符号にしない)では今までどおり読む。
 *
 * <p>⚠ 元の処理({@code original.call})は guard の中に入れない。機能が有効でない(切った・FAILED)ときと、相手が NeoForge の
 * ときは、元の処理だけを呼ぶ。読み取りの例外は、元の処理と同じく呼び手(通信の読み取り)へそのまま投げる。
 */
@Mixin(RecipeBookSettings.class)
public abstract class RecipeBookSettingsVanillaReadMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$recipe_book_read", min = 1)
    @WrapMethod(method = "read(Lnet/minecraft/network/FriendlyByteBuf;)Lnet/minecraft/stats/RecipeBookSettings;", require = 0)
    private static RecipeBookSettings gomacraftUtility$readVanillaTypes(FriendlyByteBuf buf,
            Operation<RecipeBookSettings> original) {
        if (!Features.registry().isOn(VanillaServerJoin.ID) || !VanillaRecipeBook.isVanillaConnection(buf)) {
            return original.call(buf);
        }
        return VanillaRecipeBook.read(buf);
    }
}
