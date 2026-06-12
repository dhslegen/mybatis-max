package com.dahaoshen.mybatismax.support;

/**
 * 内部字符串工具（替代 Hutool，避免给使用方传染依赖）。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
public final class StringKit {

    private StringKit() {
        throw new IllegalStateException("Utility class");
    }

    /**
     * 判断字符序列是否为空白（null、空字符串或全空白字符均返回 true）。
     *
     * @param cs 字符序列
     * @return 是否为空白
     */
    public static boolean isBlank(CharSequence cs) {
        if (cs == null) {
            return true;
        }
        int len = cs.length();
        for (int i = 0; i < len; i++) {
            if (!Character.isWhitespace(cs.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * 判断字符序列是否非空白。
     *
     * @param cs 字符序列
     * @return 是否非空白
     */
    public static boolean isNotBlank(CharSequence cs) {
        return !isBlank(cs);
    }

    /**
     * 小驼峰转下划线：userName → user_name（连续大写按字母逐个处理，数字不加下划线）。
     * <p>
     * <b>连续大写警示</b>：连续大写字母会被逐个加下划线，例如
     * {@code getUserURL} → {@code get_user_u_r_l}、{@code userID} → {@code user_i_d}。
     * 这是有意行为；列名映射优先用 {@code @TableField}，自动推导仅作普通字段兜底。
     *
     * @param camel 小驼峰字符串
     * @return 下划线字符串
     */
    public static String camelToUnderscore(String camel) {
        if (camel == null || camel.isEmpty()) {
            return camel;
        }
        StringBuilder sb = new StringBuilder(camel.length() + 8);
        for (int i = 0; i < camel.length(); i++) {
            char c = camel.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0) {
                    sb.append('_');
                }
                sb.append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
