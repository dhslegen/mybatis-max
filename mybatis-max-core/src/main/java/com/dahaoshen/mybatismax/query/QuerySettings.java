package com.dahaoshen.mybatismax.query;

import com.baomidou.mybatisplus.annotation.DbType;
import lombok.Data;

import java.util.HashSet;
import java.util.Set;

/**
 * QueryWrapperBuilder 配置（纯 POJO，不依赖 Spring）。
 * <p>
 * starter 模块通过 {@code @ConfigurationProperties} 将 yaml 配置映射进来；
 * 测试或非 Spring 环境直接 new 并 set 即可。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
@Data
public class QuerySettings {

    /**
     * 数据库类型，支持：mysql, postgresql 等。
     * 为 null 时由 {@code DbTypeDetector} 自动检测。
     */
    private DbType dbType;

    /**
     * AES 解密默认密钥（字段名含 Decrypt 时使用）。
     * 为空时 AES 解密功能不可用。
     */
    private String defaultAesKey = "";

    /**
     * 是否将驼峰字段名自动转换为下划线列名。
     * 默认 true，与 MyBatis Plus 默认行为一致。
     */
    private boolean camelToUnderscore = true;

    /**
     * 要禁用的内置条件策略的 key()（如 like、rangeStart、notLike），见 ConditionStrategy。
     */
    private Set<String> disabledStrategies = new HashSet<>();

    /**
     * PostgreSQL 特定配置。
     */
    private PostgreSqlConfig postgresql = new PostgreSqlConfig();

    /**
     * MySQL 特定配置。
     */
    private MySqlConfig mysql = new MySqlConfig();

    /**
     * 检查 AES 解密功能是否可用。
     *
     * @return defaultAesKey 非空时返回 true
     */
    public boolean isAesDecryptAvailable() {
        return defaultAesKey != null && !defaultAesKey.trim().isEmpty();
    }

    /**
     * 检查 PostgreSQL 的 pgcrypto 扩展是否可用。
     *
     * @return 数据库为 PostgreSQL 且 pgcryptoEnabled=true 时返回 true
     */
    public boolean isPgcryptoAvailable() {
        return DbType.POSTGRE_SQL == dbType && postgresql.isPgcryptoEnabled();
    }

    // -------------------------------------------------------------------------
    // 内部配置类
    // -------------------------------------------------------------------------

    /**
     * PostgreSQL 特定配置项。
     */
    @Data
    public static class PostgreSqlConfig {

        /**
         * 全文检索配置语言。
         * 常用值：simple、english、chinese 等；默认 simple。
         */
        private String textSearchConfig = "simple";

        /**
         * 是否安装了 pgcrypto 扩展，影响 AES 解密功能的可用性。
         */
        private boolean pgcryptoEnabled = false;

        /**
         * 字符串分隔符（用于 FIND_IN_SET 功能模拟）。
         * 默认逗号。
         */
        private String delimiter = ",";

        /**
         * JSON 类型偏好，可选值：json、jsonb；默认 jsonb（性能更好）。
         */
        private String jsonType = "jsonb";
    }

    /**
     * MySQL 特定配置项。
     */
    @Data
    public static class MySqlConfig {

        /**
         * 全文检索模式。
         * 可选值：NATURAL LANGUAGE MODE、BOOLEAN MODE、WITH QUERY EXPANSION；默认空（使用数据库默认模式）。
         */
        private String fullTextMode = "";

        /**
         * JSON 查询时是否强制类型转换。默认 true。
         */
        private boolean forceJsonCast = true;

        /**
         * 字符编码设置，影响字符串比较与排序；默认 utf8mb4_unicode_ci。
         */
        private String charset = "utf8mb4_unicode_ci";
    }
}
