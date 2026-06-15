package com.dahaoshen.mybatismax.boot3;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.autoconfigure.ConfigurationCustomizer;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.dahaoshen.maxlock.core.DistributedLock;
import com.dahaoshen.mybatismax.handler.JsonbTypeHandler;
import com.dahaoshen.mybatismax.query.QuerySettings;
import com.dahaoshen.mybatismax.query.QueryWrapperBuilder;
import com.dahaoshen.mybatismax.support.DbTypeDetector;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.type.ArrayTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.TypeHandler;
import org.apache.ibatis.type.TypeHandlerRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Bean;

import javax.sql.DataSource;

/**
 * mybatis-max Spring Boot 3 自动装配：QueryWrapperBuilder、分页插件、自动填充、TypeHandler、Service 注入。
 * <p>
 * 所有 Bean 均使用 {@link ConditionalOnMissingBean} 保护，允许用户自定义覆盖。
 * 分页插件需要 {@code mybatis-plus-jsqlparser} 在 classpath（{@code pagination-enabled=true} 时装配）。
 * 注册方式使用 Boot 3 的 {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports}。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
@Slf4j
@AutoConfiguration
@EnableConfigurationProperties(MybatisMaxProperties.class)
public class MybatisMaxAutoConfiguration {

    // -------------------------------------------------------------------------
    // QueryWrapperBuilder
    // -------------------------------------------------------------------------

    /**
     * 装配 QueryWrapperBuilder Bean。
     * <p>
     * db-type=auto 时通过 DataSource 自动检测；否则使用配置值。
     *
     * @param properties         mybatis-max 配置属性
     * @param dataSourceProvider DataSource 提供者（可选，自动检测时使用）
     * @return QueryWrapperBuilder 实例
     */
    @Bean
    @ConditionalOnMissingBean(QueryWrapperBuilder.class)
    public QueryWrapperBuilder queryWrapperBuilder(MybatisMaxProperties properties,
                                                   ObjectProvider<DataSource> dataSourceProvider) {
        DbType dbType = resolveDbType(properties, dataSourceProvider);
        log.info("mybatis-max: 装配 QueryWrapperBuilder，DbType={}", dbType);
        // 显式将已 resolve 的 DbType 写回 QuerySettings：
        // toQuerySettings() 仅映射 query.* 子配置，dbType 为 null，
        // 否则 QuerySettings.isPgcryptoAvailable()（判断 POSTGRE_SQL==dbType）恒 false，
        // PostgreSQL AES/pgcrypto 解密将永久失效。
        QuerySettings settings = properties.toQuerySettings();
        settings.setDbType(dbType);
        return QueryWrapperBuilder.builder()
                .dbType(dbType)
                .settings(settings)
                .build();
    }

    /**
     * 解析数据库类型：auto 时自动检测，否则按配置值映射。
     */
    private static DbType resolveDbType(MybatisMaxProperties properties,
                                        ObjectProvider<DataSource> dataSourceProvider) {
        String configuredType = properties.getDbType();
        if ("auto".equalsIgnoreCase(configuredType)) {
            DataSource dataSource = dataSourceProvider.getIfAvailable();
            return DbTypeDetector.detectDbType(dataSource);
        }
        return parseDbType(configuredType);
    }

    /**
     * 将字符串配置值映射为 DbType 枚举。未知值回退为 MYSQL 并告警。
     */
    private static DbType parseDbType(String value) {
        if (value == null) {
            return DbType.MYSQL;
        }
        switch (value.toLowerCase()) {
            case "mysql": return DbType.MYSQL;
            case "postgresql":
            case "postgres": return DbType.POSTGRE_SQL;
            case "oracle": return DbType.ORACLE;
            case "sqlserver":
            case "sql_server": return DbType.SQL_SERVER;
            case "sqlite": return DbType.SQLITE;
            case "h2": return DbType.H2;
            default:
                log.warn("mybatis-max: 未识别的 db-type 值 '{}'，回退为 MYSQL", value);
                return DbType.MYSQL;
        }
    }

    // -------------------------------------------------------------------------
    // 分页插件（需要 PaginationInnerInterceptor 在 classpath）
    // -------------------------------------------------------------------------

    /**
     * 分页插件装配。
     * <p>
     * 用<b>类级</b> {@code @ConditionalOnClass(PaginationInnerInterceptor.class)} 而非方法级：
     * Spring 在配置解析期以 ASM 读取条件、整体跳过本嵌套类，不会反射读取其 {@code @Bean} 方法注解。
     * 否则当 {@code mybatis-plus-jsqlparser}（分页可选依赖）缺失时，Boot 2 / Java 8 反射解析方法上的
     * {@code @ConditionalOnClass(缺失类)} 会抛 {@link ArrayStoreException} 致启动失败
     * （Java 17 可优雅跳过）。本嵌套类与 Boot 2 starter 保持一致以统一行为。
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(PaginationInnerInterceptor.class)
    static class PaginationConfiguration {

        /**
         * 装配 MybatisPlusInterceptor 分页插件。
         * <p>
         * 仅当 {@code mybatis-max.pagination-enabled=true}（默认）时装配。
         *
         * @param properties         mybatis-max 配置属性
         * @param dataSourceProvider DataSource 提供者
         * @return MybatisPlusInterceptor 实例
         */
        @Bean
        @ConditionalOnMissingBean(MybatisPlusInterceptor.class)
        @ConditionalOnProperty(prefix = "mybatis-max", name = "pagination-enabled", havingValue = "true", matchIfMissing = true)
        public MybatisPlusInterceptor mybatisPlusInterceptor(MybatisMaxProperties properties,
                                                             ObjectProvider<DataSource> dataSourceProvider) {
            DbType dbType = resolveDbType(properties, dataSourceProvider);
            MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
            PaginationInnerInterceptor paginationInterceptor = new PaginationInnerInterceptor(dbType);
            interceptor.addInnerInterceptor(paginationInterceptor);
            log.info("mybatis-max: 装配分页插件，DbType={}", dbType);
            return interceptor;
        }
    }

    // -------------------------------------------------------------------------
    // 自动填充
    // -------------------------------------------------------------------------

    /**
     * 装配 MaxMetaObjectHandler（自动填充处理器）。
     * <p>
     * 仅当 {@code mybatis-max.auto-fill.enable=true}（默认）时装配。
     *
     * @param properties      mybatis-max 配置属性
     * @param auditorProvider 审计用户提供者（可选）
     * @return MaxMetaObjectHandler 实例
     */
    @Bean
    // 按 MetaObjectHandler 类型保护：用户自定义任意 MetaObjectHandler 即跳过框架的，
    // 避免 MyBatis-Plus 注册多个 MetaObjectHandler 时的不确定行为（MBP 仅取其一）。
    @ConditionalOnMissingBean(com.baomidou.mybatisplus.core.handlers.MetaObjectHandler.class)
    @ConditionalOnProperty(prefix = "mybatis-max.auto-fill", name = "enable", havingValue = "true", matchIfMissing = true)
    public MaxMetaObjectHandler maxMetaObjectHandler(MybatisMaxProperties properties,
                                                     ObjectProvider<MaxAuditorProvider> auditorProvider) {
        MaxAuditorProvider provider = auditorProvider.getIfAvailable();
        log.info("mybatis-max: 装配 MaxMetaObjectHandler，审计提供者={}", provider != null ? "已配置" : "未配置（跳过用户字段）");
        return new MaxMetaObjectHandler(properties, provider);
    }

    // -------------------------------------------------------------------------
    // TypeHandler
    // -------------------------------------------------------------------------

    /**
     * 装配 ConfigurationCustomizer，注册 Array/Jsonb TypeHandler。
     * <p>
     * {@code type-handlers.array-enabled=true} 时注册 String[]/Integer[] ArrayTypeHandler；
     * {@code type-handlers.jsonb-enabled=true} 且 DbType 为 PostgreSQL 时注册 JsonbTypeHandler。
     *
     * @param properties         mybatis-max 配置属性
     * @param dataSourceProvider DataSource 提供者
     * @return ConfigurationCustomizer 实例
     */
    @Bean
    // 故意用 name 保护而非按 ConfigurationCustomizer.class 类型保护：
    // MyBatis-Plus 通过 ObjectProvider<List<ConfigurationCustomizer>> 消费全部 customizer，
    // 多个 customizer 可共存且各自生效。若改为按类型保护，用户为其他目的（如自定义插件）
    // 声明任意一个 ConfigurationCustomizer，就会静默跳过本框架的 Array/Jsonb TypeHandler 注册。
    // 因此保留按固定 bean name 幂等保护，仅防止本配置自身重复装配，不与用户 customizer 互斥。
    @ConditionalOnMissingBean(name = "mybatisMaxTypeHandlerCustomizer")
    public ConfigurationCustomizer mybatisMaxTypeHandlerCustomizer(
            MybatisMaxProperties properties,
            ObjectProvider<DataSource> dataSourceProvider) {
        MybatisMaxProperties.TypeHandlerConfig typeHandlers = properties.getTypeHandlers();
        return configuration -> {
            TypeHandlerRegistry registry = configuration.getTypeHandlerRegistry();
            if (typeHandlers.isArrayEnabled()) {
                //noinspection unchecked,rawtypes
                registry.register(String[].class, JdbcType.ARRAY, (TypeHandler) new ArrayTypeHandler());
                //noinspection unchecked,rawtypes
                registry.register(Integer[].class, JdbcType.ARRAY, (TypeHandler) new ArrayTypeHandler());
                log.info("mybatis-max: 注册 ArrayTypeHandler（String[], Integer[]）");
            }
            if (typeHandlers.isJsonbEnabled()) {
                DbType dbType = resolveDbType(properties, dataSourceProvider);
                if (DbType.POSTGRE_SQL == dbType) {
                    registry.register(Object.class, new JsonbTypeHandler(Object.class));
                    log.info("mybatis-max: 注册 JsonbTypeHandler（PostgreSQL jsonb）");
                } else {
                    log.warn("mybatis-max: jsonb-enabled=true 但 DbType={} 非 PostgreSQL，跳过注册", dbType);
                }
            }
        };
    }

    // -------------------------------------------------------------------------
    // MaxServicePostProcessor
    // -------------------------------------------------------------------------

    /**
     * 装配 MaxServicePostProcessor，为所有 MaxServiceImpl Bean 注入依赖。
     *
     * @param queryWrapperBuilder     QueryWrapperBuilder Bean
     * @param distributedLockProvider DistributedLock 提供者（可选）
     * @return MaxServicePostProcessor 实例
     */
    @Bean
    @ConditionalOnMissingBean(MaxServicePostProcessor.class)
    public MaxServicePostProcessor maxServicePostProcessor(
            QueryWrapperBuilder queryWrapperBuilder,
            ObjectProvider<DistributedLock> distributedLockProvider) {
        return new MaxServicePostProcessor(queryWrapperBuilder, distributedLockProvider);
    }
}
