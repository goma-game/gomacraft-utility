/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * 在庫の札の描き方・数の書き方を Applied Energistics 2(neoforge/v19.2.18)から移植し、この Mod のために変えた(2026 年)。
 * Copyright (c) 2013 - 2015, AlgorithmX2
 * Copyright (c) 2026 gomagom
 * 許諾の全文は licenses/(jar の中では META-INF/licenses/)。
 */
package gomacraft.utility.emiae;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 在庫数バッジ描画の位置計算とフォーマット済み数量文字列のキャッシュ(Minecraft / OpenGL 非依存)。
 *
 * <p>座標式は AE2 の {@code StackSizeRenderer} と同一に保つ。
 *
 * <p>⚠ 写したもの: 座標の式・倍率(0.85 / 0.666)・z の 200・影と字の色は、AE2 の
 * {@code appeng.client.gui.me.common.StackSizeRenderer#renderSizeLabel} を写した(写した元の版は AE2 19.2.18 ——
 * {@code gradle.properties} の {@code ae2_version}。ライセンスは AE2 のコードの LGPL-3.0)。AE2 を上げて描き方が
 * 変われば、ここも見直す(AE2 とずれても何も赤くならない)。写してよいことは、持ち主の決定
 * (2026-11-28)。
 */
public final class BadgeLayout {
    public static final float SCALE_LARGE = 0.85f;
    public static final float SCALE_SMALL = 0.666f;
    public static final float Z_OFFSET = 200.0f;
    public static final int COLOR_SHADOW = 0x413F54;
    public static final int COLOR_TEXT = 0xFFFFFF;
    public static final int FULL_BRIGHT = 0xF000F0;

    private BadgeLayout() {
    }

    public static float scale(boolean largeFonts) {
        return largeFonts ? SCALE_LARGE : SCALE_SMALL;
    }

    public static int labelX(float xPos, int textWidth, boolean largeFonts) {
        float s = scale(largeFonts);
        int offset = largeFonts ? 0 : -1;
        return (int) ((xPos + offset + 16.0f + 2.0f - textWidth * s) * (1.0f / s));
    }

    public static int labelY(float yPos, boolean largeFonts) {
        float s = scale(largeFonts);
        int offset = largeFonts ? 0 : -1;
        return (int) ((yPos + offset + 16.0f - 5.0f * s) * (1.0f / s));
    }

    /**
     * 右上の札(#58)の右端: 品の左端 {@code x} からの距離。下の右の札(小さな字)と同じ右端で、品の枠(18 × 18)の
     * 右の縁の内側。ここから下は、この Mod が足したもの(AE2 には右上の札が無い)。
     */
    public static final float CORNER_RIGHT = 17.0f;
    /** 右上の札と、左上の「+」の間を空ける幅。 */
    public static final float CORNER_GAP = 1.0f;

    /**
     * 左上の小さな「+」({@code labelX(x - 11, …, false)} で描くもの)の右端。字の影(右へ 1)を含む。
     *
     * @param plusWidth {@code font.width("+")}
     */
    public static float plusRight(float x, int plusWidth) {
        return (labelX(x - 11.0f, plusWidth, false) + plusWidth) * SCALE_SMALL;
    }

    /**
     * EMI がお気に入りのレシピの印(4 × 4)を描く左端: 品の左端 {@code x} からの距離
     * ({@code EmiRenderHelper#renderRecipeFavorite} が {@code (x + 12, y)} に描く —— EMI 1.1.24)。
     */
    public static final float FAVORITE_MARK_LEFT = 12.0f;

    /** 上の帯の札の右の限り。お気に入りのレシピでは EMI の印の手前、ほかは枠の右の縁の内側。 */
    public static float cornerRight(float x, boolean beforeFavoriteMark) {
        return beforeFavoriteMark ? x + FAVORITE_MARK_LEFT - CORNER_GAP : x + CORNER_RIGHT;
    }

    /**
     * 上の帯の札の倍率。小さな字の倍率を上限に、札が影ごと {@code [left, right]} に収まるまで縮める。
     *
     * @param left      札の左の限り(左上に「+」があれば {@link #plusRight} + {@link #CORNER_GAP}、無ければ品の左端)
     * @param right     札の右の限り({@link #cornerRight})
     * @param textWidth {@code font.width(札)}(字の後ろの 1 の空きを含む)
     */
    public static float cornerScale(float left, float right, int textWidth) {
        float room = Math.max(0.0f, right - left);
        // 右へ寄せるときの切り捨て(倍率 1 つ分)も含めて収める
        return Math.min(SCALE_SMALL, room / (textWidth + 1));
    }

    /** 上の帯の札の x(倍率を掛けた座標)。影の右端が {@code right} を越えない。 */
    public static int cornerX(float right, int textWidth, float scale) {
        return (int) Math.floor(right / scale - textWidth);
    }

    /** 右上の札の y(倍率を掛けた座標)。品の上端より上に出ない。 */
    public static int cornerY(float y, float scale) {
        return (int) Math.ceil(y / scale);
    }

    /**
     * 左下の札(EMI ができる数を右下に出す欄、#71)の右の限り。EMI は右下にできる数を、右の縁の内側({@link #CORNER_RIGHT})
     * へ右寄せで描くので、その左端({@code countWidth} は EMI のできる数の幅)から {@link #CORNER_GAP} 手前まで。
     * 左の限りは品の左端 {@code x}(左下は EMI が何も描かない)。縮め方は {@link #cornerScale} と同じ。
     */
    public static float bottomLeftRight(float x, int countWidth) {
        return x + CORNER_RIGHT - countWidth - CORNER_GAP;
    }

    /** 左下の札の倍率。 */
    public static float bottomLeftScale(float x, int countWidth, int textWidth) {
        return cornerScale(x, bottomLeftRight(x, countWidth), textWidth);
    }

    /**
     * 読める大きさの下限(目安)。AE2 の小さな字({@link #SCALE_SMALL})の約 4 分の 3。これを下回ると 8 px の字が 4 px
     * 台になり、#63 の画面の確かめでも読めるか怪しかった。持ち主の決定の「左下に幅が無い」は、この大きさで収まる幅が
     * 無いことと読む。
     */
    public static final float MIN_READABLE_SCALE = 0.5f;

    /** 在庫の数の置き場所と倍率({@code scale} が 0 なら描かない)。 */
    public record StockPlacement(boolean bottomLeft, float scale) {
    }

    /**
     * EMI が右下にできる数を出す欄の、在庫の数の置き場所(#71)。左下の倍率が {@link #MIN_READABLE_SCALE} 以上なら左下。
     * 下回るときは右上(左上の「+」とお気に入りの印を避ける)へ逃がし、右上も下回るなら、大きいほう(同じなら左下)に
     * 描く。
     *
     * @param countWidth {@link #emiCountWidth} を通した、EMI のできる数の幅
     */
    public static StockPlacement placeStock(float x, int countWidth, boolean craftable, int plusWidth,
            boolean beforeFavoriteMark, int textWidth) {
        float bottom = bottomLeftScale(x, countWidth, textWidth);
        if (bottom >= MIN_READABLE_SCALE) {
            return new StockPlacement(true, bottom);
        }
        float left = craftable ? plusRight(x, plusWidth) + CORNER_GAP : x;
        float top = cornerScale(left, cornerRight(x, beforeFavoriteMark), textWidth);
        if (top >= MIN_READABLE_SCALE || top > bottom) {
            return new StockPlacement(false, top);
        }
        return new StockPlacement(true, bottom);
    }

    /**
     * EMI が右下に描くできる数の幅。EMI 1.1.24 は品のできる数を {@code "" + amount} の字で、幅を 14 までに抑えて右寄せ
     * ({@code EmiRenderHelper#renderAmount})で描く。
     */
    public static int emiCountWidth(int textWidth) {
        return Math.min(14, textWidth);
    }

    /** 左下の札の x(倍率を掛けた座標)。影を含めて左の限り {@code left} より左に出ない。 */
    public static int bottomLeftX(float left, float scale) {
        return (int) Math.ceil(left / scale);
    }

    /** 左下の札の y(倍率を掛けた座標)。影ごと品の下端({@code y + 16})を越えない。字の高さは影を含めて 8。 */
    public static int bottomLeftY(float y, float scale) {
        return (int) Math.floor((y + 16.0f) / scale - 8.0f);
    }

    /** 描画フレーム間で {@code formatAmount} の文字列生成を使い回す上限付きキャッシュ。 */
    public static final class AmountLabelCache<K> {
        private record CachedEntry(long stored, boolean largeFonts, String label) {
        }

        private final int limit;
        private final Map<K, CachedEntry> entries = new HashMap<>();

        public AmountLabelCache(int limit) {
            if (limit < 1) {
                throw new IllegalArgumentException("limit: " + limit);
            }
            this.limit = limit;
        }

        public String getOrFormat(K key, long stored, boolean largeFonts, Supplier<String> formatter) {
            CachedEntry cached = entries.get(key);
            if (cached != null && cached.stored() == stored && cached.largeFonts() == largeFonts) {
                return cached.label();
            }
            String formatted = formatter.get();
            if (entries.size() >= limit) {
                entries.clear();
            }
            entries.put(key, new CachedEntry(stored, largeFonts, formatted));
            return formatted;
        }

        public void clear() {
            entries.clear();
        }

        public int size() {
            return entries.size();
        }
    }
}
