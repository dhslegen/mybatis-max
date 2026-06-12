package com.dahaoshen.mybatismax.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 排序优先级注解，数字越小优先级越高。
 * 用于 Query 对象字段转 SQL 片段时控制排序顺序，数字越小越靠前，
 * 尤其适用于多个排序字段同时存在的场景。
 * <p>仅可标注在字段上（QueryWrapperBuilder 只扫描声明字段）。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Priority {

    /**
     * 优先级，数字越小优先级越高，默认为 {@link Integer#MAX_VALUE}（最低优先级）
     *
     * @return 优先级数值
     */
    int value() default Integer.MAX_VALUE;
}
