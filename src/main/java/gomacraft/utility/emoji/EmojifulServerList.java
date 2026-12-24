package gomacraft.utility.emoji;

import gomacraft.utility.Features;
import gomacraft.utility.emoji.client.EmojifulEmojis;
import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.FeatureRegistry;
import gomacraft.utility.feature.Requirement;
import java.util.List;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * サーバの渡す絵文字の一覧({@link EmojiListPayload})を、Emojiful の表へ入れる(#206)。
 *
 * <p>なぜ: Emojiful は Discord の絵文字を、データパックの独自の種類のレシピとして受ける。NeoForge でないサーバ(Paper・
 * Fabric)はこの種類を送れないので、そこに居る間は絵文字が出ない。中身は {@code client/EmojifulEmojis}。
 *
 * <p>クライアントだけの機能。遊ぶ人には見せない(Emojiful の側に入り切りが在る)。設定のファイルでは切れる。
 */
public final class EmojifulServerList implements Feature {
    public static final String ID = "emojiful_server_list";

    @Override
    public String id() {
        return ID;
    }

    /** 版は問わない: Emojiful の形が変わっていれば、使ったときにこの機能だけが FAILED になる。 */
    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("emojiful"));
    }

    @Override
    public boolean clientOnly() {
        return true;
    }

    @Override
    public boolean shownInClientSettings() {
        return false;
    }

    @Override
    public void init(FeatureContext context) {
        if (!context.dist().isClient()) {
            return;
        }
        context.modBus().addListener(RegisterPayloadHandlersEvent.class, event -> {
            // ⚠ mod bus の listener の例外は Mod の読み込みごと止める。機能の FAILED に落とす
            try {
                event.registrar("1").optional().playToClient(EmojiListPayload.TYPE, EmojiListPayload.CODEC,
                        (payload, networkContext) -> Features.guard(ID, () -> EmojifulEmojis.onList(payload.json())));
            } catch (Throwable t) {
                Features.registry().markFailed(ID, FeatureRegistry.describe(t));
            }
        });
        EmojifulEmojis.init();
    }
}
