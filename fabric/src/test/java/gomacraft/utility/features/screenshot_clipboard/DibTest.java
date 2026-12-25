package gomacraft.utility.features.screenshot_clipboard;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

class DibTest {
    /** 並びを間違えると、何も壊れたと分からないまま、逆さや色違いの絵が貼られる。 */
    @Test
    void rowsGoFromTheBottomInBlueGreenRedAndArePadded() {
        BufferedImage image = new BufferedImage(3, 2, BufferedImage.TYPE_INT_ARGB);
        int[] argb = {0xFF010203, 0xFF040506, 0xFF070809, 0xFF111213, 0xFF141516, 0xFF171819};
        image.setRGB(0, 0, 3, 2, argb, 0, 3);
        assertArrayEquals(new byte[] {
                40, 0, 0, 0, 3, 0, 0, 0, 2, 0, 0, 0, 1, 0, 24, 0, 0, 0, 0, 0, 24, 0, 0, 0,
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                0x13, 0x12, 0x11, 0x16, 0x15, 0x14, 0x19, 0x18, 0x17, 0, 0, 0,
                3, 2, 1, 6, 5, 4, 9, 8, 7, 0, 0, 0,
        }, Dib.of(image));
    }
}
