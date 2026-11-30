package gomacraft.utility.gridcraft.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 格子に並べた後の「作る」を、端末の出来上がりの欄へのバニラのクリックで行う(Refined Storage・Ars Nouveau。#108)。
 * 動きは AE2 の側({@code emiae.client.GridCraft})と同じ。
 *
 * <ul>
 *   <li>Shift も押していれば 1 スタック分を持ち物へ: 出来上がりの欄の Shift + クリック({@code QUICK_MOVE})。端末のサーバが
 *       1 スタックまで作る(2 回目からの材料は端末が保管から足す)。</li>
 *   <li>Alt + クリックは 1 回分を持ち物へ: 1 回分を持ち物へ入れる口は端末に無いので、出来上がりの欄の左クリックでカーソルへ
 *       作り、それがカーソルに届いたら、丸ごと入る持ち物の枠を左クリックで押して置く。カーソルに品を持っているときは作らない
 *       (持ち主の品まで動かしてしまうため)。移している間の次の操作は断る。</li>
 *   <li>作れないと分かる形(カーソルに品・持ち物に入らない)は、枠を詰める前({@link #refuse})と作る直前に断る。</li>
 * </ul>
 *
 * <p>機能ごとに 1 つ持つ(待ちは機能ごと)。tick と待ちの捨て方は、持ち主の機能の guard の中から呼ぶ。
 */
public final class ResultClickCraft {
    /** 枠を詰めてから出来上がりが出るまで・作った品がカーソルに届くまで待つ時間。 */
    private static final long PENDING_MS = 3000;

    private enum Step {
        CRAFT_STACK,
        CRAFT_ONE,
        MOVE_TO_INVENTORY
    }

    private record Pending(AbstractContainerMenu menu, Slot result, ItemStack output, Step step, long deadline) {
    }

    private Pending pending;

    /** 今の操作が 1 スタック分か(Shift を押しているか)。 */
    public static boolean stackRequested() {
        return Screen.hasShiftDown();
    }

    /** 枠を詰める前に、作れないと分かる形なら知らせて true。 */
    public boolean refuse(AbstractContainerMenu menu, ItemStack output) {
        return refuse(menu, output, stackRequested() ? Step.CRAFT_STACK : Step.CRAFT_ONE);
    }

    /** 枠を詰めた後に呼ぶ。出来上がりの欄に {@code output} が出たら作る。 */
    public void start(AbstractContainerMenu menu, Slot result, ItemStack output) {
        pending = new Pending(menu, result, output.copy(), stackRequested() ? Step.CRAFT_STACK : Step.CRAFT_ONE,
                System.currentTimeMillis() + PENDING_MS);
    }

    /** 作った 1 回分を持ち物へ移している途中なら、知らせて true(その間の操作は断る)。 */
    public boolean refuseWhileMoving() {
        Pending p = pending;
        Minecraft mc = Minecraft.getInstance();
        if (p == null || p.step() != Step.MOVE_TO_INVENTORY || mc.player == null
                || mc.player.containerMenu != p.menu() || System.currentTimeMillis() > p.deadline()) {
            return false;
        }
        GridCraftSupport.say("gomacraft_utility.ae_grid_craft.moving", p.output());
        return true;
    }

    /** 詰めと出来上がりの待ちを捨てる(別の操作を始めるとき。移している途中の待ちは残す)。 */
    public void cancelPending() {
        Pending p = pending;
        if (p != null && p.step() != Step.MOVE_TO_INVENTORY) {
            pending = null;
        }
    }

    /** 全部の待ちを捨てる(機能を止めた・動かし直した)。 */
    public void reset() {
        pending = null;
    }

    /** 毎 tick。端末を閉じた・時間切れなら諦める(材料は枠に残る)。 */
    public void tick() {
        Pending p = pending;
        if (p == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null || mc.player.containerMenu != p.menu()) {
            pending = null;
            return;
        }
        if (System.currentTimeMillis() > p.deadline()) {
            pending = null;
            GridCraftSupport.say(p.step() == Step.MOVE_TO_INVENTORY ? "gomacraft_utility.ae_grid_craft.left_on_cursor"
                    : "gomacraft_utility.ae_grid_craft.timeout", p.output());
            return;
        }
        if (p.step() == Step.MOVE_TO_INVENTORY) {
            ItemStack carried = p.menu().getCarried();
            if (carried.isEmpty() || !ItemStack.isSameItemSameComponents(carried, p.output())) {
                return;
            }
            pending = null;
            Slot target = GridCraftSupport.inventorySlotFor(p.menu(), carried);
            if (target != null) {
                mc.gameMode.handleInventoryMouseClick(p.menu().containerId, target.index, 0, ClickType.PICKUP,
                        mc.player);
            } else {
                GridCraftSupport.say("gomacraft_utility.ae_grid_craft.left_on_cursor", carried);
            }
            return;
        }
        ItemStack made = p.result().getItem();
        if (made.isEmpty() || !ItemStack.isSameItemSameComponents(made, p.output())) {
            return;
        }
        pending = null;
        if (refuse(p.menu(), made, p.step())) {
            return;
        }
        if (p.step() == Step.CRAFT_STACK) {
            mc.gameMode.handleInventoryMouseClick(p.menu().containerId, p.result().index, 0, ClickType.QUICK_MOVE,
                    mc.player);
            return;
        }
        mc.gameMode.handleInventoryMouseClick(p.menu().containerId, p.result().index, 0, ClickType.PICKUP, mc.player);
        pending = new Pending(p.menu(), p.result(), made.copy(), Step.MOVE_TO_INVENTORY,
                System.currentTimeMillis() + PENDING_MS);
    }

    private static boolean refuse(AbstractContainerMenu menu, ItemStack output, Step step) {
        if (step == Step.CRAFT_ONE && !menu.getCarried().isEmpty()) {
            GridCraftSupport.say("gomacraft_utility.ae_grid_craft.cursor_busy", output);
            return true;
        }
        // 1 スタック分を作るときは、1 スタックが丸ごと入ること(設定の文の「入りきらないときは作りません」。Ars の書見台は
        // 入らない分を書見台へ、それも入らなければ足元へ落とすので、端末に任せずここで断る)
        boolean fits = step == Step.CRAFT_ONE ? GridCraftSupport.inventorySlotFor(menu, output) != null
                : GridCraftSupport.roomFor(menu, GridCraftSupport.oneStack(output));
        if (!fits) {
            GridCraftSupport.say("gomacraft_utility.ae_grid_craft.no_room", output);
            return true;
        }
        return false;
    }
}
