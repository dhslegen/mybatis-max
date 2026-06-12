package com.dahaoshen.mybatismax.query.dialect;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dahaoshen.mybatismax.query.QueryContext;

/**
 * MySQL 方言实现：全文检索（MATCH AGAINST）、JSON 包含（JSON_CONTAINS）、
 * 集合查找（FIND_IN_SET）、AES 解密（AES_DECRYPT）。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
public class MySqlDialect implements DatabaseDialect {

    @Override
    public DbType getDbType() {
        return DbType.MYSQL;
    }

    @Override
    public void applyFullTextSearch(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
        String mode = ctx.getSettings().getMysql().getFullTextMode();
        if (mode != null && !mode.trim().isEmpty()) {
            wrapper.apply("MATCH(" + column + ") AGAINST({0} " + mode + ")", value);
        } else {
            wrapper.apply("MATCH(" + column + ") AGAINST({0})", value);
        }
    }

    @Override
    public void applyJsonContains(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
        if (ctx.getSettings().getMysql().isForceJsonCast()) {
            wrapper.apply("JSON_CONTAINS(" + column + ", CAST({0} AS JSON))", value);
        } else {
            wrapper.apply("JSON_CONTAINS(" + column + ", {0})", value);
        }
    }

    @Override
    public void applyFindInSet(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
        // MySQL 原生支持 FIND_IN_SET 函数
        wrapper.apply("FIND_IN_SET({0}, " + column + ")", value);
    }

    @Override
    public void applyAesDecrypt(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
        if (!ctx.getSettings().isAesDecryptAvailable()) {
            throw new IllegalStateException("AES解密功能不可用：未配置defaultAesKey");
        }
        wrapper.apply("AES_DECRYPT(" + column + ", {0}) = {1}", ctx.getSettings().getDefaultAesKey(), value);
    }
}
