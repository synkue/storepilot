package com.storepilot.common.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;

public final class NumUtil {
    public static final BigDecimal ZERO = BigDecimal.ZERO;

    private NumUtil() {}

    public static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    public static BigDecimal money(BigDecimal v) {
        return nz(v).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal qty(BigDecimal v) {
        return nz(v).setScale(3, RoundingMode.HALF_UP);
    }

    public static BigDecimal cost(BigDecimal v) {
        return nz(v).setScale(4, RoundingMode.HALF_UP);
    }

    public static BigDecimal mul(BigDecimal a, BigDecimal b, int scale) {
        return nz(a).multiply(nz(b)).setScale(scale, RoundingMode.HALF_UP);
    }

    public static boolean gt(BigDecimal a, BigDecimal b) {
        return nz(a).compareTo(nz(b)) > 0;
    }

    public static boolean lt(BigDecimal a, BigDecimal b) {
        return nz(a).compareTo(nz(b)) < 0;
    }

    public static BigDecimal max(BigDecimal a, BigDecimal b) {
        return nz(a).compareTo(nz(b)) >= 0 ? nz(a) : nz(b);
    }

    public static BigDecimal min(BigDecimal a, BigDecimal b) {
        return nz(a).compareTo(nz(b)) <= 0 ? nz(a) : nz(b);
    }

    /**
     * 按权重将金额分摊到各行（最大余数法），保证分摊合计严格等于 total（单位为分）。
     * 权重全为 0 时返回全 0。
     */
    public static BigDecimal[] allocate(BigDecimal total, BigDecimal[] weights) {
        int n = weights.length;
        BigDecimal[] result = new BigDecimal[n];
        Arrays.fill(result, BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        BigDecimal t = money(total);
        if (n == 0 || t.compareTo(BigDecimal.ZERO) == 0) {
            return result;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (BigDecimal w : weights) {
            sum = sum.add(nz(w).max(BigDecimal.ZERO));
        }
        if (sum.compareTo(BigDecimal.ZERO) <= 0) {
            return result;
        }
        long totalCents = t.movePointRight(2).longValueExact();
        long[] cents = new long[n];
        BigDecimal[] remainders = new BigDecimal[n];
        long assigned = 0;
        for (int i = 0; i < n; i++) {
            BigDecimal w = nz(weights[i]).max(BigDecimal.ZERO);
            BigDecimal exact = BigDecimal.valueOf(totalCents).multiply(w).divide(sum, 10, RoundingMode.DOWN);
            cents[i] = exact.setScale(0, RoundingMode.DOWN).longValueExact();
            remainders[i] = exact.subtract(BigDecimal.valueOf(cents[i]));
            assigned += cents[i];
        }
        long remaining = totalCents - assigned;
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> remainders[b].compareTo(remainders[a]));
        for (int i = 0; i < remaining; i++) {
            cents[order[i % n]] += 1;
        }
        for (int i = 0; i < n; i++) {
            result[i] = BigDecimal.valueOf(cents[i]).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
        }
        return result;
    }
}
