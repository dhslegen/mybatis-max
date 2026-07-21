package com.dahaoshen.mybatismax.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 一值多列 OR：字段值同时匹配任一列即命中。
 *
 * <p>条件展开为 {@code (cond(col1) OR cond(col2) OR ...)}，整组括号包裹，与其他条件 AND 连接，
 * 绝不产生顶层 OR。策略仍由字段命名约定后缀决定（Like/Prefix/Start/End/裸名=eq 等），
 * 对每列应用同一策略、同一值；集合值每列生成 IN。
 *
 * <p>语义规则：
 * <ul>
 *   <li>字段值为 null/blank 时整组不生成（与全库 ignore-null 哲学一致）</li>
 *   <li>仅声明 1 列时语义等价于普通单列条件</li>
 *   <li>与 {@code @TableField} 同字段标注、Direction 排序字段、否定策略字段
 *       （属性名 Not 前/后缀）、空列数组 → 元数据解析期抛 {@link IllegalStateException}</li>
 * </ul>
 *
 * <p>典型用法（搜索框：一个关键词命中多列）：
 * <pre>{@code
 * @AnyColumns({"name", "phone", "email"})
 * private String keywordAnyLike;
 * // → (name LIKE '%?%' OR phone LIKE '%?%' OR email LIKE '%?%')
 * }</pre>
 *
 * @author zhaowenhao
 * @since 2026-07-21
 */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AnyColumns {

    /**
     * 数据库列名数组，至少 1 列。
     *
     * @return 列名数组
     */
    String[] value();
}
