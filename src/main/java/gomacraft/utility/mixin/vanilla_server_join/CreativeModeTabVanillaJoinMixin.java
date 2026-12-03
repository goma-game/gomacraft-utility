package gomacraft.utility.mixin.vanilla_server_join;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.features.vanilla_server_join.client.VanillaCreativeTabs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * NeoForge でないサーバとつないでいる間だけ、クリエイティブのタブ 1 つの組み立てが投げた例外を受けて、そのタブは空にして
 * 続ける(#164。理由は {@link VanillaCreativeTabs})。
 *
 * <p>当て先の選び方: {@code CreativeModeTab#buildContents} の中の、NeoForge の
 * {@code EventHooks.onCreativeModeTabBuildContents} の呼び出し(タブの {@code displayItemsGenerator} と
 * {@code BuildCreativeModeTabContentsEvent} の listener を回す所)を包む。
 * <ul>
 *   <li>NeoForge はタブの中身を手元の集まりに溜め、全部の listener が終わってから組み手へ渡す。途中で投げると何も渡らず、
 *       この呼び出しの後で、空の組み手がタブの中身に入る(前の接続の中身は残らない)。メソッド全体を包むと、中身が入る前に
 *       抜けて、前の中身のまま残る。</li>
 *   <li>ModernFix(5.27.27 で読んだ。{@code perf.memoize_creative_tab_build})は {@code buildContents} を {@code @WrapMethod} で
 *       包み、元の処理が普通に返ったときだけ、組んだときの引数を覚えて次の組み立てを飛ばす。こちらは中の呼び出しを
 *       包むので、ModernFix の包みの内側で受ける(空のタブを覚えさせ、同じ接続の間に投げ直させない)。メソッド全体を
 *       こちらも包むと、包みの順で受ける場所が変わる。</li>
 *   <li>{@code CreativeModeTabs#tryRebuildTabContents} は、組む前に引数を覚える。途中のタブで投げると、後ろのタブは
 *       組まれないまま次から飛ばされる。タブ 1 つの所で受けるので、後ろのタブも組まれる。</li>
 * </ul>
 *
 * <p>⚠ 受けるのは NeoForge でないサーバとつないでいる間だけ({@link VanillaCreativeTabs#guarded})。それ以外は
 * {@code original.call} をそのまま呼び、例外は飲まない。{@code Features.guard} を通さず、機能の有効でも分けない
 * (タグの重なりの除きと同じ。入った後に機能を切っても、素のサーバに欠けたデータは変わらない)。
 */
@Mixin(CreativeModeTab.class)
public abstract class CreativeModeTabVanillaJoinMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$creative_tab_guard", min = 1)
    @WrapOperation(method = "buildContents",
            at = @At(value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/event/EventHooks;onCreativeModeTabBuildContents(Lnet/minecraft/world/item/CreativeModeTab;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/world/item/CreativeModeTab$DisplayItemsGenerator;Lnet/minecraft/world/item/CreativeModeTab$ItemDisplayParameters;Lnet/minecraft/world/item/CreativeModeTab$Output;)V"),
            require = 0)
    private void gomacraftUtility$guardTabBuild(CreativeModeTab tab, ResourceKey<CreativeModeTab> key,
            CreativeModeTab.DisplayItemsGenerator generator, CreativeModeTab.ItemDisplayParameters parameters,
            CreativeModeTab.Output output, Operation<Void> original) {
        if (!VanillaCreativeTabs.guarded()) {
            original.call(tab, key, generator, parameters, output);
            return;
        }
        try {
            original.call(tab, key, generator, parameters, output);
        } catch (RuntimeException | LinkageError e) {
            // LinkageError: タブの中身を作るクラスの static の初期化の失敗(ExceptionInInitializerError・
            // NoClassDefFoundError)は、包まれずにそのまま出る
            VanillaCreativeTabs.logFailed(key, e);
        }
    }
}
