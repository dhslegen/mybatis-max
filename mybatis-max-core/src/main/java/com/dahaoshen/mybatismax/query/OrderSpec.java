package com.dahaoshen.mybatismax.query;

import com.dahaoshen.mybatismax.annotation.Direction;

/**
 * 排序规格：封装排序列名、方向和优先级。
 *
 * @author zhaowenhao
 * @since 2026-06-15
 */
public final class OrderSpec {

    private final String column;
    private final Direction direction;
    private final int priority;

    /**
     * 构造排序规格。
     *
     * @param column    列名
     * @param direction 排序方向
     * @param priority  优先级（数字越小越靠前）
     */
    public OrderSpec(String column, Direction direction, int priority) {
        this.column = column;
        this.direction = direction;
        this.priority = priority;
    }

    /**
     * 返回列名。
     *
     * @return 列名
     */
    public String getColumn() {
        return column;
    }

    /**
     * 返回排序方向。
     *
     * @return 排序方向
     */
    public Direction getDirection() {
        return direction;
    }

    /**
     * 返回优先级。
     *
     * @return 优先级
     */
    public int getPriority() {
        return priority;
    }
}
