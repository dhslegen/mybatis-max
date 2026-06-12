package com.dahaoshen.mybatismax.support;

import com.baomidou.mybatisplus.annotation.DbType;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link DbTypeDetector} 单元测试（H2 smoke）。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
class DbTypeDetectorTest {

    /**
     * 使用 H2 内存数据源，验证能正确检测到 H2 数据库类型。
     */
    @Test
    void detectDbType_withH2DataSource_returnsH2() {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:dbtypetest;DB_CLOSE_DELAY=-1");
        assertThat(DbTypeDetector.detectDbType(ds)).isEqualTo(DbType.H2);
    }

    /**
     * 传入 null DataSource 时，应兜底返回 MYSQL。
     */
    @Test
    void detectDbType_withNullDataSource_returnsMysql() {
        assertThat(DbTypeDetector.detectDbType(null)).isEqualTo(DbType.MYSQL);
    }
}
