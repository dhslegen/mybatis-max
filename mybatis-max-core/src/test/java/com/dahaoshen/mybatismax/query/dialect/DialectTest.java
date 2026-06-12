package com.dahaoshen.mybatismax.query.dialect;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dahaoshen.mybatismax.query.QueryContext;
import com.dahaoshen.mybatismax.query.QuerySettings;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 数据库方言实现单元测试。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
class DialectTest {

    private QueryContext ctx(DbType dbType, DatabaseDialect dialect) {
        QuerySettings s = new QuerySettings();
        s.setDbType(dbType);
        return new QueryContext(dbType, dialect, s);
    }

    @Test
    void mysql全文检索生成MATCH_AGAINST() {
        MySqlDialect d = new MySqlDialect();
        QueryWrapper<Object> w = new QueryWrapper<>();
        d.applyFullTextSearch(w, "veh_plate", "ABC", ctx(DbType.MYSQL, d));
        assertThat(w.getCustomSqlSegment().toUpperCase()).contains("MATCH").contains("AGAINST");
    }

    @Test
    void pg的JSON包含生成containsOperator() {
        PostgreSqlDialect d = new PostgreSqlDialect();
        QueryWrapper<Object> w = new QueryWrapper<>();
        d.applyJsonContains(w, "tags", "[\"a\"]", ctx(DbType.POSTGRE_SQL, d));
        assertThat(w.getCustomSqlSegment()).contains("@>");
    }

    @Test
    void aes解密未配置key时抛异常() {
        MySqlDialect d = new MySqlDialect();
        QueryWrapper<Object> w = new QueryWrapper<>();
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
            () -> d.applyAesDecrypt(w, "secret", "v", ctx(DbType.MYSQL, d)));
    }

    @Test
    void mysql的FindInSet生成FIND_IN_SET() {
        MySqlDialect d = new MySqlDialect();
        QueryWrapper<Object> w = new QueryWrapper<>();
        d.applyFindInSet(w, "tags", "admin", ctx(DbType.MYSQL, d));
        assertThat(w.getCustomSqlSegment().toUpperCase()).contains("FIND_IN_SET");
    }

    @Test
    void pg的AES解密未启用pgcrypto时抛异常() {
        PostgreSqlDialect d = new PostgreSqlDialect();
        QueryWrapper<Object> w = new QueryWrapper<>();
        QuerySettings s = new QuerySettings();
        s.setDbType(DbType.POSTGRE_SQL);
        s.setDefaultAesKey("secret");   // 配了 key 但 pgcryptoEnabled 默认 false
        QueryContext ctx = new QueryContext(DbType.POSTGRE_SQL, d, s);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
            () -> d.applyAesDecrypt(w, "col", "val", ctx));
    }
}
