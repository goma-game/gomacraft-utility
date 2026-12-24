package gomacraft.utility.screenshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScreenshotCommentTest {
    /** 受け口の側の試験と同じ見本。 */
    @Test
    void theHeaderMatchesTheAgreedSample() {
        assertEquals("5aSV54S844GRX-OBjeOCjOOBhCBodHRwczovL2V4YW1wbGUuY29tL2FfYg",
                ScreenshotComment.header("夕焼け_きれい https://example.com/a_b"));
    }

    @Test
    void cleaningAlwaysGivesAnAcceptableLine() {
        assertEquals("a b", ScreenshotComment.clean("  a\nb\u2028 "));
        assertEquals("", ScreenshotComment.clean(" \t\u3000"));
        String[] hard = {"x\uD83D", "\uDE00x", "a".repeat(400), "a" + "\uD83D\uDE00".repeat(200),
                "a".repeat(299) + " " + "b".repeat(9)};
        for (String raw : hard) {
            String text = ScreenshotComment.clean(raw);
            assertTrue(ScreenshotComment.valid(text) && !text.isEmpty() && text.equals(text.strip()));
            assertTrue(ScreenshotComment.header(text).length() <= 1200);
        }
    }

    @Test
    void controlCharactersHalfPairsAndLongTextAreRefused() {
        assertTrue(ScreenshotComment.valid(""));
        assertTrue(ScreenshotComment.valid("\uD83D\uDE00".repeat(150)));
        for (String bad : new String[] {"a\nb", "a\u0000", "a\u0085", "a\u2029", "\uD83D", "a".repeat(301)}) {
            assertFalse(ScreenshotComment.valid(bad));
        }
    }
}
