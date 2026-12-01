package gomacraft.utility.emiae.net;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * Curios の枠に着けたワイヤレスの端末も拾う(ae2wtlib は端末を Curios の枠に着けられる)。Refined Storage のワイヤレスの格子にも使う(#89)。
 *
 * <p>⚠ Curios が入っているときだけ呼ぶ(このクラスは Curios のクラスを引く)。サーバの人にも、画面の側の自分
 * ({@code HeldItems}。Curios は着けた品を本人へ同期する)にも使う。
 */
public final class CuriosStacks {
    private CuriosStacks() {
    }

    public static List<ItemStack> of(Player player) {
        List<ItemStack> stacks = new ArrayList<>();
        CuriosApi.getCuriosInventory(player).ifPresent(handler -> {
            var equipped = handler.getEquippedCurios();
            for (int i = 0; i < equipped.getSlots(); i++) {
                stacks.add(equipped.getStackInSlot(i));
            }
        });
        return stacks;
    }
}
