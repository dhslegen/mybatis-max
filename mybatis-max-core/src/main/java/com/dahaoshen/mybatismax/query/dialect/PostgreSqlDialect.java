package com.dahaoshen.mybatismax.query.dialect;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dahaoshen.mybatismax.query.QueryContext;

/**
 * PostgreSQL 方言实现：全文检索（to_tsvector / plainto_tsquery）、JSON 包含（@>）、
 * 集合查找（string_to_array + ANY）、AES 解密（decrypt，需要 pgcrypto 扩展）。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
public class PostgreSqlDialect implements DatabaseDialect {

    @Override
    public DbType getDbType() {
        return DbType.POSTGRE_SQL;
    }

    @Override
    public void applyFullTextSearch(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
        String textConfig = ctx.getSettings().getPostgresql().getTextSearchConfig();
        wrapper.apply("to_tsvector({0}, " + column + ") @@ plainto_tsquery({0}, {1})", textConfig, value);
    }

    @Override
    public void applyJsonContains(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
        String jsonType = ctx.getSettings().getPostgresql().getJsonType();
        if ("jsonb".equals(jsonType)) {
            wrapper.apply(column + " @> {0}::jsonb", value);
        } else {
            // 使用 json 类型时强制转为 jsonb 比较
            wrapper.apply(column + "::jsonb @> {0}::jsonb", value);
        }
    }

    @Override
    public void applyFindInSet(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
        String delimiter = ctx.getSettings().getPostgresql().getDelimiter();
        wrapper.apply("{0} = ANY(string_to_array(" + column + ", {1}))", value, delimiter);
    }

    @Override
    public void applyAesDecrypt(QueryWrapper<?> wrapper, String column, Object value, QueryContext ctx) {
        if (!ctx.getSettings().isAesDecryptAvailable()) {
            throw new IllegalStateException("AES解密功能不可用：未配置defaultAesKey");
        }
        if (!ctx.getSettings().isPgcryptoAvailable()) {
            throw new IllegalStateException("PostgreSQL AES解密功能不可用：未启用pgcrypto扩展");
        }
        wrapper.apply("decrypt(" + column + ", {0}, 'aes') = {1}", ctx.getSettings().getDefaultAesKey(), value);
    }
}
