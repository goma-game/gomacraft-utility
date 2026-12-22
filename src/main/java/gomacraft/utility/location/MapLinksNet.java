package gomacraft.utility.location;

import gomacraft.utility.Features;
import gomacraft.utility.feature.FeatureRegistry;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** 地図の場所の通信の口。クライアントは受けるために、専用サーバは送るために、同じ形で登録する。 */
final class MapLinksNet {
    private MapLinksNet() {
    }

    /** @param feature 登録を頼んだ機能(片方の側では 1 つだけ。登録が例外を投げたら、この機能だけを FAILED にする) */
    static void register(IEventBus modBus, String feature) {
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            // ⚠ mod bus の listener の例外は Mod の読み込みごと止める。機能の FAILED に落とす
            try {
                // optional: この Mod の無い相手とも接続できる(サーバは、送る前に相手の口を確かめる)
                event.registrar("1").optional().playToClient(MapLinksPayload.TYPE, MapLinksPayload.CODEC,
                        (payload, context) -> Features.registry().guardLoaded(LocationFeatures.SHARE,
                                () -> gomacraft.utility.location.client.LocationClient.onLinks(payload)));
            } catch (Throwable t) {
                Features.registry().markFailed(feature, FeatureRegistry.describe(t));
            }
        });
    }
}
