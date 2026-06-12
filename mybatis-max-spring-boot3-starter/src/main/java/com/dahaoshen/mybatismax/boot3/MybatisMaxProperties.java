package com.dahaoshen.mybatismax.boot3;

import com.dahaoshen.mybatismax.query.QuerySettings;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;

import java.util.HashSet;
import java.util.Set;

/**
 * mybatis-max 自动装配配置属性。
 * <p>
 * 对应 yaml 前缀 {@code mybatis-max}。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
@Data
@ConfigurationProperties(prefix = "mybatis-max")
public class MybatisMaxProperties {

    /**
     * 数据库类型。auto 表示自动检测，其他值：mysql、postgresql、oracle、sqlserver、sqlite、h2。
     * 默认 auto。
     */
    private String dbType = "auto";

    /**
     * 是否启用分页插件。默认 true。
     */
    private boolean paginationEnabled = true;

    /**
     * 自动填充配置。
     */
    @NestedConfigurationProperty
    private AutoFillConfig autoFill = new AutoFillConfig();

    /**
     * TypeHandler 配置。
     */
    @NestedConfigurationProperty
    private TypeHandlerConfig typeHandlers = new TypeHandlerConfig();

    /**
     * QueryWrapperBuilder 配置。
     */
    @NestedConfigurationProperty
    private QueryConfig query = new QueryConfig();

    /**
     * 将当前 query 子配置映射为 core 层的 {@link QuerySettings}。
     *
     * @return QuerySettings 实例
     */
    public QuerySettings toQuerySettings() {
        QuerySettings settings = new QuerySettings();
        settings.setCamelToUnderscore(query.isCamelToUnderscore());
        settings.setDisabledStrategies(new HashSet<>(query.getDisabledStrategies()));
        settings.setDefaultAesKey(query.getAesKey() != null ? query.getAesKey() : "");

        QuerySettings.PostgreSqlConfig pgConfig = new QuerySettings.PostgreSqlConfig();
        pgConfig.setPgcryptoEnabled(query.getPostgresql().isPgcryptoEnabled());
        pgConfig.setTextSearchConfig(query.getPostgresql().getTextSearchConfig());
        pgConfig.setDelimiter(query.getPostgresql().getDelimiter());
        pgConfig.setJsonType(query.getPostgresql().getJsonType());
        settings.setPostgresql(pgConfig);

        QuerySettings.MySqlConfig mysqlConfig = new QuerySettings.MySqlConfig();
        mysqlConfig.setFullTextMode(query.getMysql().getFullTextMode());
        mysqlConfig.setForceJsonCast(query.getMysql().isForceJsonCast());
        mysqlConfig.setCharset(query.getMysql().getCharset());
        settings.setMysql(mysqlConfig);

        return settings;
    }

    // -------------------------------------------------------------------------
    // 内部配置类
    // -------------------------------------------------------------------------

    /**
     * 自动填充配置。
     */
    @Data
    public static class AutoFillConfig {

        /**
         * 是否启用自动填充。默认 true。
         */
        private boolean enable = true;

        /**
         * 是否启用插入填充。默认 true。
         */
        private boolean enableInsertFill = true;

        /**
         * 是否启用更新填充。默认 true。
         */
        private boolean enableUpdateFill = true;

        /**
         * 创建时间字段名，支持逗号分隔多个字段。
         */
        private String createTimeField = "createTime,createdAt";

        /**
         * 更新时间字段名，支持逗号分隔多个字段。
         */
        private String updateTimeField = "updateTime,updatedAt";

        /**
         * 创建用户字段名，支持逗号分隔多个字段。
         */
        private String createUserField = "createdBy,createUser,createUserId";

        /**
         * 更新用户字段名，支持逗号分隔多个字段。
         */
        private String updateUserField = "updatedBy,updateUser,updateUserId";
    }

    /**
     * TypeHandler 配置。
     */
    @Data
    public static class TypeHandlerConfig {

        /**
         * 是否注册 ArrayTypeHandler（处理 String[]/Integer[] 数组列）。默认 false。
         */
        private boolean arrayEnabled = false;

        /**
         * 是否注册 JsonbTypeHandler（处理 PostgreSQL jsonb 列）。默认 false。
         */
        private boolean jsonbEnabled = false;
    }

    /**
     * QueryWrapperBuilder 配置。
     */
    @Data
    public static class QueryConfig {

        /**
         * 是否将驼峰字段名自动转换为下划线列名。默认 true。
         */
        private boolean camelToUnderscore = true;

        /**
         * 要禁用的内置条件策略的 key（如 like、rangeStart、notLike）。
         */
        private Set<String> disabledStrategies = new HashSet<>();

        /**
         * AES 解密默认密钥（字段名含 Decrypt 时使用）。
         */
        private String aesKey;

        /**
         * PostgreSQL 特定配置。
         */
        @NestedConfigurationProperty
        private PostgreSqlQueryConfig postgresql = new PostgreSqlQueryConfig();

        /**
         * MySQL 特定配置。
         */
        @NestedConfigurationProperty
        private MySqlQueryConfig mysql = new MySqlQueryConfig();
    }

    /**
     * PostgreSQL 查询配置。
     */
    @Data
    public static class PostgreSqlQueryConfig {

        /**
         * 全文检索配置语言。默认 simple。
         */
        private String textSearchConfig = "simple";

        /**
         * 是否安装了 pgcrypto 扩展。默认 false。
         */
        private boolean pgcryptoEnabled = false;

        /**
         * 字符串分隔符。默认逗号。
         */
        private String delimiter = ",";

        /**
         * JSON 类型偏好，可选值：json、jsonb；默认 jsonb。
         */
        private String jsonType = "jsonb";
    }

    /**
     * MySQL 查询配置。
     */
    @Data
    public static class MySqlQueryConfig {

        /**
         * 全文检索模式。
         */
        private String fullTextMode = "";

        /**
         * JSON 查询时是否强制类型转换。默认 true。
         */
        private boolean forceJsonCast = true;

        /**
         * 字符编码设置。默认 utf8mb4_unicode_ci。
         */
        private String charset = "utf8mb4_unicode_ci";
    }
}
