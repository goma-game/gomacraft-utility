package gomacraft.utility.screenshot;

import static org.junit.jupiter.api.Assertions.assertFalse;

import gomacraft.utility.settings.ClientSettings;
import org.junit.jupiter.api.Test;

/**
 * 撮ったらすぐに投稿する設定は、本人が入れたときだけ効く。⚠ 既定が黙って入になると、全員の画像が確かめなしに
 * Discord へ出る。
 */
class AutoPostDefaultTest {
    @Test
    void staysOffUnlessThePlayerTurnedItOn() {
        for (String file : new String[] {
                "",
                "[screenshot_share]\ndefault_target = \"both\"\nchooser_modifier = \"alt\"\n",
                "[screenshot_share]\nauto_post = yes\n"}) {
            ClientSettings settings = new ClientSettings();
            settings.register(ShareSettings.AUTO_POST);
            settings.parse(file);
            assertFalse(settings.get(ShareSettings.AUTO_POST), file);
        }
    }
}
