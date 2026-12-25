package gomacraft.utility.screenshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gomacraft.utility.screenshot.ScreenshotRules.Target;
import org.junit.jupiter.api.Test;

class ShareDraftsTest {
    /** 断られた 1 枚は続きから書け、通った 1 枚の書きかけは残らない。 */
    @Test
    void aDraftStaysUntilThePostSucceeds() {
        ShareDrafts drafts = new ShareDrafts(2);
        assertFalse(drafts.differs("a", Target.CHAT));
        drafts.keep("a", Target.BOTH, "夕焼け");
        drafts.keep("b", Target.SCREENSHOT, "");
        assertEquals("夕焼け", drafts.comment("a"));
        assertEquals(Target.BOTH, drafts.target("a", Target.CHAT));
        assertTrue(drafts.differs("b", Target.CHAT));
        drafts.keep("b", null, "");
        assertTrue(drafts.differs("b", Target.CHAT), "どちらも外していた 1 枚は、確かめなしに出さない");
        drafts.keep("b", Target.SCREENSHOT, "");
        drafts.posted("a");
        assertEquals("", drafts.comment("a"));
        assertEquals(Target.CHAT, drafts.target("a", Target.CHAT));
        assertFalse(drafts.differs("a", Target.CHAT));
        assertEquals(Target.SCREENSHOT, drafts.target("b", Target.CHAT));
    }
}
