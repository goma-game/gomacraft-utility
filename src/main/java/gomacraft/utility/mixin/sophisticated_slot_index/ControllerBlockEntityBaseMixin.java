package gomacraft.utility.mixin.sophisticated_slot_index;

import gomacraft.utility.features.sophisticated_slot_index.SlotIndex;
import gomacraft.utility.features.sophisticated_slot_index.SophisticatedSlotIndex;
import java.util.List;
import net.p3pp3rf1y.sophisticatedcore.controller.ControllerBlockEntityBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** スロットの番号から倉庫を探す処理の頭で、前の答えの近くを先に見る(理由は {@link SophisticatedSlotIndex})。 */
@Mixin(ControllerBlockEntityBase.class)
public abstract class ControllerBlockEntityBaseMixin {
    @Shadow
    private List<Integer> baseIndexes;

    /** 前の答え(倉庫の番号)。使う前に毎回確かめるので、倉庫が増減しても消さなくてよい。 */
    @Unique
    private int gomacraftUtility$lastStorage;

    @Group(name = "gomacraft_utility$sophisticated_slot_index$near", min = 1)
    @Inject(method = "getIndexForSlot", at = @At("HEAD"), cancellable = true, require = 0)
    private void gomacraftUtility$near(int slot, CallbackInfoReturnable<Integer> cir) {
        int found = SophisticatedSlotIndex.near(baseIndexes, slot, gomacraftUtility$lastStorage);
        if (found != SlotIndex.MISS) {
            gomacraftUtility$lastStorage = found;
            cir.setReturnValue(found);
        }
    }

    /** 元の処理が答えたとき(近道で返した回は通らない)。見つからなかった(-1)は覚えない。 */
    @Group(name = "gomacraft_utility$sophisticated_slot_index$found", min = 1)
    @Inject(method = "getIndexForSlot", at = @At("RETURN"), require = 0)
    private void gomacraftUtility$found(int slot, CallbackInfoReturnable<Integer> cir) {
        int found = cir.getReturnValueI();
        if (found >= 0) {
            gomacraftUtility$lastStorage = found;
        }
    }
}
