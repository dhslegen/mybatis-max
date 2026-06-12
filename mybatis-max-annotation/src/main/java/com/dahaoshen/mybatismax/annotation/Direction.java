package com.dahaoshen.mybatismax.annotation;

import java.util.Locale;

/**
 * 排序方向枚举，ASC 升序，DESC 降序
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
public enum Direction {

    /**
     * 升序
     */
    ASC,

    /**
     * 降序
     */
    DESC;

    /**
     * 是否升序
     *
     * @return 当前方向为 ASC 时返回 true
     */
    public boolean isAscending() {
        return this.equals(ASC);
    }

    /**
     * 是否降序
     *
     * @return 当前方向为 DESC 时返回 true
     */
    public boolean isDescending() {
        return this.equals(DESC);
    }

    /**
     * 通过字符串解析排序方向枚举（大小写不敏感）
     *
     * @param value 字符串，如 "asc"、"ASC"、"desc"、"DESC"
     * @return 对应的 Direction 枚举值
     * @throws IllegalArgumentException 无法解析时抛出
     */
    public static Direction fromString(String value) {
        if (value == null) {
            throw new IllegalArgumentException("排序方向不能为 null，必须为 'asc' 或 'desc'（大小写不敏感）。");
        }
        try {
            return Direction.valueOf(value.toUpperCase(Locale.US));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(String.format(
                    "无效值 '%s'！必须为 'desc' 或者 'asc'（大小写不敏感）。", value), e);
        }
    }
}
