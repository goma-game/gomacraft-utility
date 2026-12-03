package gomacraft.utility.mixin.vanilla_server_join;

import gomacraft.utility.features.vanilla_server_join.VanillaTags;
import gomacraft.utility.features.vanilla_server_join.client.VanillaBlockStateIds;
import net.minecraft.tags.TagNetworkSerialization;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * NeoForge でないサーバとつないでいる間、受け取ったタグの中身から、同じ要素の重なりを除く(#161。除き方は
 * {@link VanillaTags})。
 *
 * <p>なぜ要るか: 新しい版のサーバを古い版の形へ訳して送る層は、古い版に無い要素(新しい板材など)を、在る要素に置き換えて
 * タグへ入れる。そのため、同じ要素がタグに 2 回入ることがある。素のクライアントは気にしないが、タグを回して物を並べる Mod
 * (クリエイティブの欄に同じ物を 2 回並べようとして例外を出す、など)が落ちる。
 *
 * <p>タグを読む口(設定の段の終わりと、遊びの段のタグの更新)は、どちらもここを通る。NeoForge でないサーバとつないでいる
 * 間かは {@link VanillaBlockStateIds#vanillaSession} で決める(設定の段の終わりの、タグを読む前に立つ)。
 * ⚠ {@code Features.guard} を通さず、機能の有効でも分けない: NeoForge でないサーバとつないでいる間かは接続の印の側で決まり、
 * 機能を切った・FAILED になった後も、訳す層が重ねたタグは届き続ける(guard で止めると、Mod が落ちる形に戻る)。除きは
 * 投げない(除けなければログを残し、受け取った中身のまま読む。{@link VanillaTags#distinct})。
 */
@Mixin(TagNetworkSerialization.class)
public abstract class TagNetworkSerializationVanillaJoinMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$tags_dedupe", min = 1)
    @ModifyVariable(method = "deserializeTagsFromNetwork", at = @At("HEAD"), argsOnly = true, require = 0)
    private static TagNetworkSerialization.TagOutput<?> gomacraftUtility$dedupeTags(TagNetworkSerialization.TagOutput<?> output) {
        return VanillaBlockStateIds.vanillaSession() ? VanillaTags.distinct(output) : output;
    }
}
