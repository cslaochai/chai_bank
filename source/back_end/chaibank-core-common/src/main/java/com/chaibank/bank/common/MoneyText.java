package com.chaibank.common;

import java.math.BigDecimal;

/**
 * 金额大写：回单与凭证上必须同时给出阿拉伯数字与大写。
 *
 * <p>只处理到亿位，够银行回单用；角分都为零写「整」，只有角非零写「X角整」。</p>
 */
public final class MoneyText {

    /** 数字大写。 */
    private static final String[] DIGITS = {"零", "壹", "贰", "叁", "肆", "伍", "陆", "柒", "捌", "玖"};

    /** 位权，从个位起每四位一节。 */
    private static final String[] UNITS = {"", "拾", "佰", "仟"};

    /** 节权，从个位起每四位一节。 */
    private static final String[] SECTIONS = {"", "万", "亿", "万亿"};

    private MoneyText() {
    }

    /**
     * 分转大写，负号单独标出。
     *
     * @param minor 金额（分）
     * @return 大写金额，如「壹万贰仟叁佰肆拾伍元陆角柒分」
     */
    public static String of(long minor) {
        if (minor == 0) {
            return "零元整";
        }
        StringBuilder sb = new StringBuilder();
        long abs = Math.abs(minor);
        if (minor < 0) {
            sb.append("负");
        }
        long yuan = abs / 100;
        int jiao = (int) (abs % 100 / 10);
        int fen = (int) (abs % 10);

        if (yuan > 0) {
            sb.append(integerPart(yuan)).append("元");
        } else {
            sb.append("零元");
        }
        if (jiao == 0 && fen == 0) {
            sb.append("整");
        } else {
            if (jiao > 0) {
                sb.append(DIGITS[jiao]).append("角");
            } else if (yuan > 0) {
                sb.append("零");
            }
            if (fen > 0) {
                sb.append(DIGITS[fen]).append("分");
            }
        }
        return sb.toString();
    }

    /**
     * 整数部分：先把元拆成四位一节，再从高节往低节拼。
     *
     * <p>节间补「零」有两种情况：上一节带尾零（如 100万），或本节不足四位（如 0100 元），
     * 都是中间隔着零，按财务大写规范要补一个「零」。</p>
     */
    private static String integerPart(long yuan) {
        int[] parts = new int[4];
        int count = 0;
        long rest = yuan;
        while (rest > 0 && count < parts.length) {
            parts[count++] = (int) (rest % 10000);
            rest /= 10000;
        }
        StringBuilder sb = new StringBuilder();
        int prev = 0;
        for (int i = count - 1; i >= 0; i--) {
            int part = parts[i];
            if (part == 0) {
                prev = 0;
                continue;
            }
            boolean needZero = sb.length() > 0 && (prev % 10 == 0 || part < 1000);
            if (needZero) {
                sb.append("零");
            }
            sb.append(sectionText(part)).append(SECTIONS[Math.min(i, SECTIONS.length - 1)]);
            prev = part;
        }
        return sb.toString();
    }

    /** 一节四位以内，内部零压缩成一个「零」，末尾零不带位权。 */
    private static String sectionText(int part) {
        StringBuilder sb = new StringBuilder();
        boolean zero = false;
        for (int i = 3; i >= 0; i--) {
            int d = part / (int) Math.pow(10, i) % 10;
            if (d == 0) {
                if (sb.length() > 0) {
                    zero = true;
                }
            } else {
                if (zero) {
                    sb.append("零");
                    zero = false;
                }
                sb.append(DIGITS[d]).append(UNITS[i]);
            }
        }
        return sb.toString();
    }

    /** 分转元字符串，保留两位。 */
    public static String yuan(long minor) {
        return BigDecimal.valueOf(minor).divide(BigDecimal.valueOf(100)).setScale(2, java.math.RoundingMode.UNNECESSARY).toString();
    }
}