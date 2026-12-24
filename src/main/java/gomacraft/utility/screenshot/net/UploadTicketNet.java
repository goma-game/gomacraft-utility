package gomacraft.utility.screenshot.net;

import gomacraft.utility.Features;
import gomacraft.utility.feature.FeatureRegistry;
import gomacraft.utility.screenshot.ScreenshotFeatures;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * 切符の通信の口。クライアントは受けるために、専用サーバは送るために、同じ形で登録する。
 *
 * <p>⚠ 画像の切れ端の口({@link ScreenshotNet})とは分ける。クライアントは相手が切れ端の口を名乗るかで「サーバを通して
 * 送れるか」を決めるので、切符だけを配るサーバが切れ端の口まで名乗らないように。
 */
public final class UploadTicketNet {
    private UploadTicketNet() {
    }

    /** @param feature 登録を頼んだ機能(片方の側では 1 つだけ。登録が例外を投げたら、この機能だけを FAILED にする) */
    public static void register(IEventBus modBus, String feature) {
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            // ⚠ mod bus の listener の例外は Mod の読み込みごと止める。機能の FAILED に落とす
            try {
                // optional: この Mod の無い相手・前の版の相手とも接続できる(サーバは、送る前に相手の口を確かめる)
                event.registrar("1").optional().playToClient(UploadTicketPayload.TYPE, UploadTicketPayload.CODEC,
                        (payload, context) -> Features.registry().guardLoaded(ScreenshotFeatures.SHARE,
                                () -> gomacraft.utility.screenshot.client.ShareClient.onTicket(payload)));
            } catch (Throwable t) {
                Features.registry().markFailed(feature, FeatureRegistry.describe(t));
            }
        });
    }
}
