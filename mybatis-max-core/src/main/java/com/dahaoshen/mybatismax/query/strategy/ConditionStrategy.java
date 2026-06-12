package com.dahaoshen.mybatismax.query.strategy;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dahaoshen.mybatismax.query.QueryContext;

/**
 * 条件策略 SPI：根据 Query 对象的属性名约定，把单个字段翻译为 QueryWrapper 条件片段。
 * 内置 13 种（范围/模糊/前后缀/否定/全文/JSON/集合查找/AES 等），可经配置按 key 禁用，
 * 三方可实现本接口扩展自定义约定。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
public interface ConditionStrategy {

    /** 唯一标识（用于按 key 禁用） */
    String key();

    /** 匹配优先级，数字越小越先匹配（如 notLike 必须先于 like、否定先于普通相等） */
    int order();

    /** 是否适用于该属性名/值 */
    boolean supports(String propertyName, Object value);

    /** 应用条件到 wrapper */
    void apply(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx);
}
