package com.dahaoshen.mybatismax.query.dialect;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dahaoshen.mybatismax.query.QueryContext;

/**
 * 数据库方言 SPI：定义高级条件（全文检索/JSON/集合查找/AES 解密）的方言化 SQL。
 * <p>
 * 内置 MySQL、PostgreSQL；三方扩展只需实现本接口并通过 ServiceLoader 或 builder 注册。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
public interface DatabaseDialect {

    /**
     * 返回本方言支持的数据库类型。
     *
     * @return 数据库类型
     */
    DbType getDbType();

    /**
     * 追加全文检索条件。
     *
     * @param wrapper 查询构造器
     * @param column  列名
     * @param value   搜索词
     * @param ctx     查询上下文
     */
    void applyFullTextSearch(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx);

    /**
     * 追加 JSON 包含条件。
     *
     * @param wrapper 查询构造器
     * @param column  列名
     * @param value   JSON 片段
     * @param ctx     查询上下文
     */
    void applyJsonContains(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx);

    /**
     * 追加集合查找条件（MySQL FIND_IN_SET / PostgreSQL 模拟）。
     *
     * @param wrapper 查询构造器
     * @param column  列名
     * @param value   查找值
     * @param ctx     查询上下文
     */
    void applyFindInSet(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx);

    /**
     * 追加 AES 解密条件。
     *
     * @param wrapper 查询构造器
     * @param column  列名
     * @param value   明文值
     * @param ctx     查询上下文
     */
    void applyAesDecrypt(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx);
}
