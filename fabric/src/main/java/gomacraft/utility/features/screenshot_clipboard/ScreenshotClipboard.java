package gomacraft.utility.features.screenshot_clipboard;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.screenshot.client.ScreenshotToClipboard;

/**
 * クライアント: 撮ったスクリーンショットを、自動でクリップボードに入れる(#219。fabric 版だけ —— NeoForge の環境では別の
 * Mod がする)。Windows だけで動き、ほかの OS では何もしない。中身は {@link ScreenshotToClipboard}。
 */
public final class ScreenshotClipboard implements Feature {
    public static final String ID = "screenshot_clipboard";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean clientOnly() {
        return true;
    }

    @Override
    public void init(FeatureContext context) throws Exception {
        if (context.client()) {
            ScreenshotToClipboard.init();
        }
    }
}
