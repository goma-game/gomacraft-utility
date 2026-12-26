/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * 在庫の札の描き方を Applied Energistics 2(neoforge/v19.2.18)から移植し、この Mod のために変えた(2026 年)。
 * Copyright (c) 2013 - 2014, AlgorithmX2
 * Copyright (c) 2026 gomagom
 * 許諾の全文は licenses/(jar の中では META-INF/licenses/)。
 */
package gomacraft.utility.emiae.client;

import gomacraft.utility.emiae.BadgeLayout;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;

/**
 * 札の字を、影と字の 2 回で、まとめて描く口へ描く(どの端末の札も、ここを呼ぶ)。
 *
 * <p>⚠ 写したもの: AE2 の {@code StackSizeRenderer#renderSizeLabel} の描く部分(出典と版は {@link BadgeLayout})。LGPL の
 * 部分を小さく保つため、端末ごとのクラスへは写さない。
 */
public final class BadgeText {
    private BadgeText() {
    }

    /** @param drawX 倍率を掛けた座標({@link BadgeLayout#labelX} など) */
    public static void drawText(Font font, MultiBufferSource.BufferSource buffer, Matrix4f matrix, String text,
            int drawX, int drawY) {
        font.drawInBatch(text, drawX + 1, drawY + 1, BadgeLayout.COLOR_SHADOW, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, BadgeLayout.FULL_BRIGHT);
        font.drawInBatch(text, drawX, drawY, BadgeLayout.COLOR_TEXT, false, matrix, buffer,
                Font.DisplayMode.NORMAL, 0, BadgeLayout.FULL_BRIGHT);
    }
}
