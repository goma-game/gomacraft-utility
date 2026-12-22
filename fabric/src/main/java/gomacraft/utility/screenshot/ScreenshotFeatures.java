package gomacraft.utility.screenshot;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.screenshot.client.ShareClient;
import gomacraft.utility.screenshot.net.ScreenshotNet;
import gomacraft.utility.screenshot.server.ServerInbox;
import java.util.List;

/**
 * スクショの Discord への投稿(段 4)。
 *
 * <p>同意は 1 枚ごとのクリック: 撮ったときのチャット欄の行に「投稿」の文字を足し、押したときだけその 1 枚を
 * サーバへ送る。押さなければ何も送らない。ただし、本人が設定の {@code auto_post}(既定は切)を入れている間は、撮った
 * ことを同意とみなし、撮った 1 枚をすぐに送る。サーバは受けた 1 枚を置き場へ書くだけで、Discord へ出すのは
 * サーバの外の Bot(この Mod は秘密も宛先も持たない)。
 *
 * <p>fabric 版: forge 版の同じ名前のクラスから写した。機能の名前・既定・サーバの側の約束(置き場の形とログの 1 行)は同じ。
 */
public final class ScreenshotFeatures {
    /** クライアント: 撮ったときの行に「投稿」の文字を出し、押された 1 枚を送る。出すだけでは何も送らない。 */
    public static final String SHARE = "screenshot_share";
    /** サーバ: 送られた 1 枚を受けて置き場へ書く。⚠ 既定は切(受けるサーバだけが設定で入れる)。 */
    public static final String INBOX = "screenshot_inbox";

    private ScreenshotFeatures() {
    }

    public static List<Feature> all() {
        return List.of(new Share(), new Inbox());
    }

    private static final class Share implements Feature {
        @Override
        public String id() {
            return SHARE;
        }

        @Override
        public boolean clientOnly() {
            return true;
        }

        @Override
        public void init(FeatureContext context) {
            if (context.client()) {
                ScreenshotNet.registerTypes(id());
                ShareClient.init();
            }
        }
    }

    private static final class Inbox implements Feature {
        @Override
        public String id() {
            return INBOX;
        }

        @Override
        public boolean enabledByDefault() {
            return false;
        }

        /** 受け口はサーバの宣言(配布側)が決める。手元の設定の画面には出さない。 */
        @Override
        public boolean shownInClientSettings() {
            return false;
        }

        @Override
        public void init(FeatureContext context) {
            // 口を開くのは専用サーバだけ(シングルの裏のサーバでは受けない —— 画面の側もボタンを出さない)
            if (context.dedicatedServer()) {
                ScreenshotNet.registerTypes(id());
                ServerInbox.init();
            }
        }
    }
}
