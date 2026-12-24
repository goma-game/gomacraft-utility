package gomacraft.utility.mixin.vanilla_server_join_filter_lock;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import gomacraft.utility.Features;
import gomacraft.utility.features.vanilla_server_join_filter_lock.VanillaServerJoinFilterLock;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.filters.NetworkFilters;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * 通信の絞りの「外す → 足す」を、接続ごとに 1 つずつ行う(理由は {@code VanillaServerJoinFilterLock})。
 *
 * <p>掛けるのは、クライアントの側の、相手が NeoForge でない接続だけ。lock は接続そのもので取る(vanilla・NeoForge・netty は
 * 接続を lock に使わない。中の処理はほかの thread を待たないので、互いに待ち合って止まることは無い)。
 *
 * <p>⚠ 元の処理を {@code Features.guard} の中に入れない(guard が元の処理の例外を飲む)。機能が有効でないときは、lock を
 * 取らずに元の処理だけを呼ぶ。
 */
@Mixin(NetworkFilters.class)
public abstract class NetworkFiltersLockMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join_filter_lock$inject_filters", min = 1)
    @WrapMethod(method = "injectIfNecessary(Lnet/minecraft/network/Connection;)V", require = 0)
    private static void gomacraftUtility$lockInjectFilters(Connection manager, Operation<Void> original) {
        if (!Features.registry().isOn(VanillaServerJoinFilterLock.ID)
                || manager.getReceiving() != PacketFlow.CLIENTBOUND
                || ChannelAttributes.getConnectionType(manager) != ConnectionType.OTHER) {
            original.call(manager);
            return;
        }
        synchronized (manager) {
            original.call(manager);
        }
    }
}
