package com.dahaoshen.mybatismax.query;

import com.baomidou.mybatisplus.annotation.DbType;
import com.dahaoshen.mybatismax.query.dialect.DatabaseDialect;

/**
 * 查询上下文：封装方言、配置、目标信息，贯穿条件构建过程，
 * 替代旧实现到处传递的 Properties。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
public final class QueryContext {

    private final DbType dbType;
    private final DatabaseDialect dialect;
    private final QuerySettings settings;

    /**
     * 构造查询上下文。
     *
     * @param dbType   数据库类型
     * @param dialect  方言实现
     * @param settings 配置
     */
    public QueryContext(DbType dbType, DatabaseDialect dialect, QuerySettings settings) {
        this.dbType = dbType;
        this.dialect = dialect;
        this.settings = settings;
    }

    /**
     * 返回数据库类型。
     *
     * @return 数据库类型
     */
    public DbType getDbType() {
        return dbType;
    }

    /**
     * 返回方言实现。
     *
     * @return 方言
     */
    public DatabaseDialect getDialect() {
        return dialect;
    }

    /**
     * 返回配置。
     *
     * @return 配置
     */
    public QuerySettings getSettings() {
        return settings;
    }
}
