/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * 在庫の札の描き方を Applied Energistics 2(neoforge/v19.2.18)から移植し、この Mod のために変えた(2026 年)。
 * Copyright (c) 2013 - 2015, AlgorithmX2
 * Copyright (c) 2026 gomagom
 * 許諾の全文は licenses/(jar の中では META-INF/licenses/)。
 */
package gomacraft.utility.emiae.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import gomacraft.utility.emiae.BadgeLayout;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;

/**
 * 1 つの区画の札をまとめて描く口(どの端末の札も、ここを呼ぶ)。{@link #begin} で始め、必ず {@link #end} で終える。
 *
 * <p>⚠ 写したもの(元の版は AE2 19.2.18。LGPL-3.0-or-later): 高さ・倍率・混ぜ描きの止め方・影と字の 2 回で描く部分は
 * {@code appeng.client.gui.me.common.StackSizeRenderer#renderSizeLabel}、数と「+」の並び({@link #drawSlot})は
 * {@code appeng.client.gui.me.common.MEStorageScreen#renderSlot}。LGPL の部分を小さく保つため、端末ごとのクラスへは
 * 写さない。
 */
public final class BadgeText {
    private static final String CRAFTABLE = "+";

    private final Font font;
    private final boolean largeFonts;
    /** 品の絵より上に描く高さ(z + 200)まで。上の帯と左下の札は、ここへ札ごとの倍率を掛ける。 */
    private final Matrix4f base;
    private final Matrix4f mainMatrix;
    private final Matrix4f smallMatrix;
    private final Matrix4f cornerMatrix = new Matrix4f();
    private final MultiBufferSource.BufferSource buffer;

    private BadgeText(Minecraft mc, PoseStack pose, boolean largeFonts) {
        this.font = mc.font;
        this.largeFonts = largeFonts;
        this.base = new Matrix4f(pose.last().pose()).translate(0.0f, 0.0f, BadgeLayout.Z_OFFSET);
        float mainScale = BadgeLayout.scale(largeFonts);
        this.mainMatrix = new Matrix4f(base).scale(mainScale, mainScale, mainScale);
        this.smallMatrix = largeFonts
                ? new Matrix4f(base).scale(BadgeLayout.SCALE_SMALL, BadgeLayout.SCALE_SMALL, BadgeLayout.SCALE_SMALL)
                : mainMatrix;
        this.buffer = mc.renderBuffers().bufferSource();
    }

    /** @param largeFonts 右下の数を大きな字で描くか(端末の Mod の設定) */
    public static BadgeText begin(Minecraft mc, PoseStack pose, boolean largeFonts) {
        BadgeText text = new BadgeText(mc, pose, largeFonts);
        RenderSystem.disableBlend();
        return text;
    }

    /** 溜めた字を描き切り、混ぜ描きを戻す。 */
    public void end() {
        try {
            buffer.endBatch();
        } finally {
            RenderSystem.enableBlend();
        }
    }

    /**
     * 端末の品の欄と同じ並びで描く。在庫が無くて作れるなら右下に「+」だけ、在庫が在れば右下に数で、作れるなら左上に
     * 小さな「+」も。
     *
     * @param label 数の字(在庫が在るときだけ呼ぶ)
     */
    public void drawSlot(int x, int y, boolean stored, boolean craftable, Supplier<String> label) {
        if (!stored) {
            if (craftable) {
                drawLabel(mainMatrix, x, y, CRAFTABLE, largeFonts);
            }
            return;
        }
        drawLabel(mainMatrix, x, y, label.get(), largeFonts);
        if (craftable) {
            drawCraftable(x, y);
        }
    }

    /** 左上の小さな「+」。 */
    public void drawCraftable(int x, int y) {
        drawLabel(smallMatrix, x - 11, y - 11, CRAFTABLE, false);
    }

    /**
     * EMI ができる数を右下に出す欄の、在庫の数(左下。幅が無ければ右上)。置き場所と倍率は {@link BadgeLayout#placeStock}。
     *
     * @param emiAmount EMI が右下に描くできる数
     */
    public void drawCorner(int x, int y, String label, long emiAmount, boolean craftable, boolean beforeFavoriteMark) {
        int width = font.width(label);
        int countWidth = BadgeLayout.emiCountWidth(font.width(Long.toString(emiAmount)));
        BadgeLayout.StockPlacement place = BadgeLayout.placeStock(x, countWidth, craftable, font.width(CRAFTABLE),
                beforeFavoriteMark, width);
        float scale = place.scale();
        if (scale <= 0.0f) {
            return;
        }
        cornerMatrix.set(base).scale(scale, scale, scale);
        if (place.bottomLeft()) {
            drawText(cornerMatrix, label, BadgeLayout.bottomLeftX(x, scale), BadgeLayout.bottomLeftY(y, scale));
        } else {
            drawText(cornerMatrix, label,
                    BadgeLayout.cornerX(BadgeLayout.cornerRight(x, beforeFavoriteMark), width, scale),
                    BadgeLayout.cornerY(y, scale));
        }
    }

    private void drawLabel(Matrix4f matrix, float x, float y, String text, boolean large) {
        drawText(matrix, text, BadgeLayout.labelX(x, font.width(text), large), BadgeLayout.labelY(y, large));
    }

    private void drawText(Matrix4f matrix, String text, int drawX, int drawY) {
        font.drawInBatch(text, drawX + 1, drawY + 1, BadgeLayout.COLOR_SHADOW, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, BadgeLayout.FULL_BRIGHT);
        font.drawInBatch(text, drawX, drawY, BadgeLayout.COLOR_TEXT, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, BadgeLayout.FULL_BRIGHT);
    }
}
