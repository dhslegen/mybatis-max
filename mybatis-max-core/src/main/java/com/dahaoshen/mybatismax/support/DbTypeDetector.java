package com.dahaoshen.mybatismax.support;

import com.baomidou.mybatisplus.annotation.DbType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;

/**
 * 数据库类型检测工具类。
 * <p>
 * 提供统一的数据库类型检测逻辑，避免重复代码。
 * 支持通过 DataSource 自动检测数据库类型，兼容 MySQL、PostgreSQL、Oracle、
 * SQL Server、SQLite、H2 六种主流数据库。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
public final class DbTypeDetector {

    private static final Logger log = LoggerFactory.getLogger(DbTypeDetector.class);

    public static final String MYSQL = "mysql";
    public static final String POSTGRESQL = "postgresql";
    public static final String ORACLE = "oracle";
    public static final String SQLITE = "sqlite";
    public static final String H_2 = "h2";

    /**
     * 工具类不允许实例化。
     */
    private DbTypeDetector() {
        throw new IllegalStateException("Utility class");
    }

    /**
     * 检测数据库类型。
     * <p>
     * 检测优先级：
     * <ol>
     *   <li>通过 DataSource 自动检测</li>
     *   <li>默认使用 MySQL 数据库类型</li>
     * </ol>
     *
     * @param dataSource 数据源
     * @return 数据库类型
     */
    public static DbType detectDbType(DataSource dataSource) {

        if (dataSource == null) {
            log.warn("DataSource 未配置，无法检测数据库类型，默认使用 MYSQL");
            return DbType.MYSQL;
        }

        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            String productName = metaData.getDatabaseProductName().toLowerCase();

            if (productName.contains(MYSQL)) {
                log.info("检测到 MySQL 数据库");
                return DbType.MYSQL;
            } else if (productName.contains(POSTGRESQL)) {
                log.info("检测到 PostgreSQL 数据库");
                return DbType.POSTGRE_SQL;
            } else if (productName.contains(ORACLE)) {
                log.info("检测到 Oracle 数据库");
                return DbType.ORACLE;
            } else if (productName.contains("sql server")) {
                log.info("检测到 SQL Server 数据库");
                return DbType.SQL_SERVER;
            } else if (productName.contains(SQLITE)) {
                log.info("检测到 SQLite 数据库");
                return DbType.SQLITE;
            } else if (productName.contains(H_2)) {
                log.info("检测到 H2 数据库");
                return DbType.H2;
            } else {
                log.warn("未识别的数据库类型: {}，默认使用 MYSQL", productName);
                return DbType.MYSQL;
            }
        } catch (Exception e) {
            log.warn("检测数据库类型失败，默认使用 MYSQL", e);
            return DbType.MYSQL;
        }
    }
}
