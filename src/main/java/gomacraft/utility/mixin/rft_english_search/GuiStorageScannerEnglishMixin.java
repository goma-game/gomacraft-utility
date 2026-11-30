package gomacraft.utility.mixin.rft_english_search;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.Features;
import gomacraft.utility.emirft.EmiRftFeatures;
import gomacraft.utility.emirft.client.RftEnglishSearch;
import java.util.Locale;
import java.util.function.Predicate;
import mcjty.lib.gui.widgets.TextField;
import mcjty.rftoolsstorage.modules.scanner.client.GuiStorageScanner;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * RFTools Storage のスキャナーの画面の検索で、名前の検索に英語名も引かせる(#132)。
 *
 * <p>スキャナーの画面は、一覧を作り直すたびに、検索欄の語(小文字)から RFTools の判定
 * ({@code StorageScannerTileEntity#getMatcher})を作り、品ごとに {@code Predicate#test} で絞る
 * ({@code GuiStorageScanner#updateContentsList}。在庫の品と「作れる」品の 2 か所。RFTools Storage 1.21-6.0.5 の jar で
 * 確かめた)。ここではその判定が外れた品だけ、語ごとに英語名でも当て直す({@link RftEnglishSearch#matchesEnglish})。
 *
 * <p>⚠ 判定の元({@code getMatcher})はスキャナーの部品の static で、サーバの側の倉庫の探し({@code performSearch})も
 * 使う。だから元には当てず、画面の側の呼び出しだけを包む(検索欄が空のときは、画面は判定を呼ばない)。
 */
@Mixin(GuiStorageScanner.class)
public abstract class GuiStorageScannerEnglishMixin {
    @Shadow
    private TextField searchField;

    @Group(name = "gomacraft_utility$rft_english_search$match_english", min = 1)
    @WrapOperation(method = "updateContentsList",
            at = @At(value = "INVOKE", target = "Ljava/util/function/Predicate;test(Ljava/lang/Object;)Z"),
            require = 0)
    private boolean gomacraftUtility$matchEnglish(Predicate<Object> matcher, Object item, Operation<Boolean> original) {
        boolean matched = original.call(matcher, item);
        if (matched || !Features.registry().isOn(EmiRftFeatures.ENGLISH_SEARCH) || !(item instanceof ItemStack stack)) {
            return matched;
        }
        return Features.guard(EmiRftFeatures.ENGLISH_SEARCH, () -> {
            TextField field = searchField;
            String text = field == null ? null : field.getText();
            if (text == null || text.isBlank()) {
                return false;
            }
            // 画面と同じく小文字にする(RFTools は toLowerCase() —— 既定の地域。英語名の側は Locale.ROOT で比べる)
            return RftEnglishSearch.matchesEnglish(text.toLowerCase(Locale.ROOT), stack);
        }, false);
    }
}
