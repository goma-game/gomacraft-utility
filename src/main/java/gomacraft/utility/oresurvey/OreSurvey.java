package gomacraft.utility.oresurvey;

import gomacraft.utility.Features;
import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.FeatureRegistry;
import gomacraft.utility.oresurvey.client.OreSurveyClient;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * 鉱石が実際にどの高さにどれだけ在るかを、EMI の分類で見せる(#237)。
 *
 * <p>サーバの側({@link OreSurveyServer}。シングルプレイの内蔵サーバも)が、読み込まれたチャンクの鉱石を少しずつ数えて、
 * 入った人へ渡す。画面の側({@code client} の包み)は、受けたものを EMI に並べる。
 *
 * <p>なぜ生成のデータから計算しないか: 高さの範囲が地表より上へ伸びる鉱石では、石の無い高さの試行が捨てられるので、
 * 計算の山が実際と大きく違う。標準の鉱脈でない生成も、数えれば同じに扱える(比べた値は #237)。
 */
public final class OreSurvey implements Feature {
    public static final String ID = "ore_survey";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void init(FeatureContext context) {
        OreSurveyServer.init();
        boolean client = context.dist().isClient();
        if (client) {
            OreSurveyClient.init();
        }
        context.modBus().addListener(RegisterPayloadHandlersEvent.class, event -> {
            // ⚠ mod bus の listener の例外は Mod の読み込みごと止める。機能の FAILED に落とす
            try {
                // optional: この Mod の無い相手・前の版の相手とも接続できる(サーバは、送る前に相手の口を確かめる)
                event.registrar("1").optional().playToClient(OreSurveyPayload.TYPE, OreSurveyPayload.CODEC,
                        (payload, ignored) -> Features.registry().guardLoaded(ID,
                                () -> OreSurveyClient.receive(payload)));
            } catch (Throwable t) {
                Features.registry().markFailed(ID, FeatureRegistry.describe(t));
            }
        });
    }
}
