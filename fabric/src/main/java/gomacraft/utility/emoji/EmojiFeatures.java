package gomacraft.utility.emoji;

import gomacraft.utility.emoji.client.EmojiClient;
import gomacraft.utility.emoji.server.EmojiListServer;
import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

/**
 * チャットで Discord のカスタム絵文字を使う(#201)。fabric 版だけの機能(NeoForge 版のサーバには Emojiful が在る)。
 */
public final class EmojiFeatures {
    /** クライアント: チャットの {@code :名前:} を絵で出す・選び口と候補。 */
    public static final String CHAT = "chat_emoji";
    /** クライアント: 入力欄の中でも、絵文字を絵で見せる(#221)。{@link #CHAT} が動いているときだけ効く。 */
    public static final String INPUT = "chat_emoji_input";
    /** クライアント: {@link #INPUT} の欄で、IMBlocker の変換中の小窓の場所を合わせる。 */
    public static final String INPUT_IMBLOCKER = "chat_emoji_input_imblocker";
    /** サーバ: 絵文字の一覧をクライアントへ渡す。⚠ 既定は切(一覧を置いたサーバだけが設定で入れる)。 */
    public static final String LIST = "emoji_list";

    private EmojiFeatures() {
    }

    public static List<Feature> all() {
        return List.of(new Chat(), new Input(), new InputImblocker(), new EmojiList());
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

    /** 中身は mixin だけ(絵文字の絵と一覧は {@link Chat} が持つ)。 */
    private static final class Input implements Feature {
        @Override
        public String id() {
            return INPUT;
        }

        @Override
        public boolean clientOnly() {
            return true;
        }
    }

    private static final class InputImblocker implements Feature {
        @Override
        public String id() {
            return INPUT_IMBLOCKER;
        }

        @Override
        public List<Requirement> requirements() {
            return List.of(Requirement.of("imblocker"));
        }

        @Override
        public boolean clientOnly() {
            return true;
        }

        @Override
        public boolean shownInClientSettings() {
            return false;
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
