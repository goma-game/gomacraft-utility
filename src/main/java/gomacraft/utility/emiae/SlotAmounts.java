/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * 在庫の札の描き方・数の書き方を Applied Energistics 2(neoforge/v19.2.18)から移植し、この Mod のために変えた(2026 年)。
 * Copyright (c) 2013 - 2015, AlgorithmX2
 * Copyright (c) 2026 gomagom
 * 許諾の全文は licenses/(jar の中では META-INF/licenses/)。
 */
package gomacraft.utility.emiae;

import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;

/**
 * 品の枠に収まる短い数の書き方(AE2 の札と同じ。AE2 のクラスには依らない —— Refined Storage の札が使う、#89)。
 *
 * <p>⚠ 写したもの(元の版は AE2 19.2.18 —— {@code gradle.properties} の {@code ae2_version}):
 * {@code appeng.util.ReadableNumberConverter#format(long, int)}・{@code #format(double, int)}(LGPL-3.0-or-later)と、
 * {@code appeng.api.stacks.AEKeyType#formatShortAmount}(単位あたりの量で割ってから書く。AE2 の API なので MIT。
 * Copyright (c) 2013 AlgorithmX2)。幅は AE2 と同じで、普通の字は {@link #SLOT}、大きな字と上の帯の札は {@link #SLOT_LARGE_FONT}。AE2 を上げて書き方が変われば、ここも見直す。
 */
public final class SlotAmounts {
    /** 普通の字の幅(AE2 の {@code AmountFormat.SLOT})。 */
    public static final int SLOT = 4;
    /** 大きな字の幅(AE2 の {@code AmountFormat.SLOT_LARGE_FONT})。 */
    public static final int SLOT_LARGE_FONT = 3;

    private static final int DIVISION_BASE = 1000;
    private static final char[] POSTFIXES = "KMGTPE".toCharArray();

    private SlotAmounts() {
    }

    /**
     * @param amountPerUnit 1 単位の量(品は 1、液体は 1 バケツの量)。1 より大きければ単位の数で書く
     */
    public static String format(long amount, long amountPerUnit, int width) {
        if (amountPerUnit > 1) {
            return format(amount / (double) amountPerUnit, width);
        }
        return format(amount, width);
    }

    /** 整数を幅に収める(AE2 の {@code ReadableNumberConverter#format(long, int)})。 */
    public static String format(long number, int width) {
        if (number < 0) {
            throw new IllegalArgumentException("number: " + number);
        }
        String numberString = Long.toString(number);
        int numberSize = numberString.length();
        if (numberSize <= width) {
            return numberString;
        }
        long base = number;
        double last = base * 1000;
        int exponent = -1;
        String postFix = "";
        while (numberSize > width) {
            last = base;
            base /= DIVISION_BASE;
            exponent++;
            numberSize = Long.toString(base).length() + 1;
            postFix = String.valueOf(POSTFIXES[exponent]);
        }
        String withPrecision = decimalFormat().format(last / DIVISION_BASE) + postFix;
        String withoutPrecision = base + postFix;
        return withPrecision.length() <= width ? withPrecision : withoutPrecision;
    }

    /** 小数を幅に収める(AE2 の {@code ReadableNumberConverter#format(double, int)})。 */
    public static String format(double number, int width) {
        if (number < 0) {
            throw new IllegalArgumentException("number: " + number);
        }
        int integerDigits = (int) Math.max(0, Math.log10(number) + 1);
        int fractionalDigits = width - integerDigits - 1;
        double minFractional = Math.pow(10, -fractionalDigits);
        double fractional = number - Math.floor(number);
        if (fractional < 1e-9 || integerDigits > width - 1) {
            return format((long) number, width);
        }
        if (fractional + 1e-9 < minFractional && integerDigits - 1 <= width) {
            return "~" + format((long) number, width - 1);
        }
        DecimalFormat format = decimalFormat();
        format.setMaximumFractionDigits(fractionalDigits);
        return format.format(number);
    }

    private static DecimalFormat decimalFormat() {
        DecimalFormat format = new DecimalFormat(".#;0.#");
        format.setDecimalSeparatorAlwaysShown(false);
        format.setDecimalFormatSymbols(DecimalFormatSymbols.getInstance());
        format.setRoundingMode(RoundingMode.DOWN);
        return format;
    }
}
