package gomacraft.utility.emoji.client;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexConsumer;
import gomacraft.utility.Features;
import gomacraft.utility.emoji.EmojiFeatures;
import gomacraft.utility.feature.FeatureRegistry;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.PlainTextRenderable;
import net.minecraft.client.gui.font.SingleSpriteSource;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.util.ARGB;
import org.joml.Matrix4fc;

/**
 * 絵文字を、文の中の 1 字として描く。
 *
 * <p>バニラの 26.x がチャットの中のプレイヤーの顔を描く形({@code FontDescription.PlayerSprite} →
 * {@code PlayerGlyphProvider})と同じ: 文の書体({@link EmojiFont})が「この絵文字」を指し、書体を引く所が 1 枚の絵を
 * 返す。幅・折り返し・薄れ方・マウスの当たりは、ふつうの字と同じ道でゲームが扱う。
 */
public final class EmojiGlyphs {
    /** チャットの 1 行の高さいっぱい(GUI の単位)。 */
    private static final int SIZE = 9;
    /** 絵 1 つの幅(次の字までの空きを含む)。 */
    static final int ADVANCE = SIZE + 1;
    private static final GlyphInfo INFO = GlyphInfo.simple(ADVANCE);
    /** 書体の中の字。どの字でも同じ絵になる(バニラの絵の部品と同じ「物の代わりの字」を使う)。 */
    static final String CHARACTER = "\uFFFC";

    /**
     * 絵文字 1 つだけの書体。
     *
     * @param line チャットの行か(「チャットの文字の大きさ」の設定で縮む。入力欄は縮まない)
     */
    public record EmojiFont(String id, boolean animated, boolean line) implements FontDescription {
    }

    private static final Map<EmojiFont, GlyphSource> SOURCES = new HashMap<>();

    private EmojiGlyphs() {
    }

    public static GlyphSource source(EmojiFont font) {
        return SOURCES.computeIfAbsent(font, f -> new SingleSpriteSource(new Glyph(f)));
    }

    private record Glyph(EmojiFont font) implements BakedGlyph {
        @Override
        public GlyphInfo info() {
            return INFO;
        }

        /** 絵がまだ無ければ null(場所だけを空ける)。影は付けず、文の色も掛けない(薄れ方だけを引き継ぐ)。 */
        @Override
        public TextRenderable.Styled createGlyph(float x, float y, int color, int shadowColor, Style style,
                float boldOffset, float shadowOffset) {
            Minecraft mc = Minecraft.getInstance();
            int size = Math.max(1, (int) Math.round(
                    SIZE * mc.getWindow().getGuiScale() * (font.line() ? mc.options.chatScale().get() : 1)));
            EmojiImages.Scaled image;
            try {
                image = EmojiImages.get(font.id(), font.animated(), size);
            } catch (RuntimeException e) {
                // ここは描画の途中なので、例外を外へ出すとゲームごと落ちる。機能を止めて、行を文字に戻す
                Features.registry().markFailed(EmojiFeatures.CHAT, FeatureRegistry.describe(e));
                EmojiClient.relayoutChat();
                return null;
            }
            return image == null ? null : new Instance(image, x, y, ARGB.color(ARGB.alpha(color), 0xFFFFFF), style);
        }
    }

    private record Instance(EmojiImages.Scaled image, float x, float y, int color, Style style)
            implements PlainTextRenderable {
        @Override
        public void renderSprite(Matrix4fc pose, VertexConsumer buffer, int light, float offsetX, float offsetY,
                float z, int argb) {
            float x0 = offsetX + left();
            float x1 = offsetX + right();
            float y0 = offsetY + top();
            float y1 = offsetY + bottom();
            float v0 = image.top();
            float v1 = v0 + image.height();
            buffer.addVertex(pose, x0, y0, z).setUv(0, v0).setColor(argb).setLight(light);
            buffer.addVertex(pose, x0, y1, z).setUv(0, v1).setColor(argb).setLight(light);
            buffer.addVertex(pose, x1, y1, z).setUv(1, v1).setColor(argb).setLight(light);
            buffer.addVertex(pose, x1, y0, z).setUv(1, v0).setColor(argb).setLight(light);
        }

        @Override
        public float width() {
            return SIZE;
        }

        @Override
        public float height() {
            return SIZE;
        }

        @Override
        public int shadowColor() {
            return 0;
        }

        @Override
        public float shadowOffset() {
            return 0;
        }

        @Override
        public RenderType renderType(Font.DisplayMode mode) {
            return image.renderTypes().select(mode);
        }

        @Override
        public RenderPipeline guiPipeline() {
            return image.renderTypes().guiPipeline();
        }

        @Override
        public GpuTextureView textureView() {
            return image.texture().getTextureView();
        }
    }
}
