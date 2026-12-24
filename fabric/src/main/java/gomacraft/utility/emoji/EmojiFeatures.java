package gomacraft.utility.emoji;

import gomacraft.utility.emoji.client.EmojiClient;
import gomacraft.utility.emoji.server.EmojiListServer;
import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

/**
 * チャットで Discord のカスタム絵文字を使う(#201)。fabric 版だけの機能(NeoForge 版のサーバには Emojiful が在る)。
 */
public final class EmojiFeatures {
    /** クライアント: チャットの {@code :名前:} を絵で出す・選び口と候補。 */
    public static final String CHAT = "chat_emoji";
    /** サーバ: 絵文字の一覧をクライアントへ渡す。⚠ 既定は切(一覧を置いたサーバだけが設定で入れる)。 */
    public static final String LIST = "emoji_list";

    private EmojiFeatures() {
    }

    public static List<Feature> all() {
        return List.of(new Chat(), new EmojiList());
    }

    /** 片方の側では 1 つの機能だけが呼ぶ(クライアントは CHAT、専用サーバは LIST)。 */
    private static void registerType() {
        PayloadTypeRegistry.clientboundPlay().register(EmojiListPayload.TYPE, EmojiListPayload.CODEC);
    }

    private static final class Chat implements Feature {
        @Override
        public String id() {
            return CHAT;
        }

        @Override
        public boolean clientOnly() {
            return true;
        }

        @Override
        public void init(FeatureContext context) {
            if (context.client()) {
                registerType();
                EmojiClient.init();
            }
        }
    }

    private static final class EmojiList implements Feature {
        @Override
        public String id() {
            return LIST;
        }

        @Override
        public boolean enabledByDefault() {
            return false;
        }

        @Override
        public boolean serverOnly() {
            return true;
        }

        @Override
        public void init(FeatureContext context) throws Exception {
            if (context.dedicatedServer()) {
                // 一覧を読めなければ例外で、この機能だけが FAILED になる(入にしたのに、黙って一覧なしで動かない)
                registerType();
                EmojiListServer.init();
            }
        }
    }
}
