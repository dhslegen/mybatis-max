package com.dahaoshen.mybatismax.boot;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dahaoshen.mybatismax.query.QuerySettings;
import com.dahaoshen.mybatismax.query.QueryWrapperBuilder;
import lombok.Data;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * MybatisMaxAutoConfiguration 装配测试。
 * <p>
 * 使用 {@link ApplicationContextRunner} 在不启动完整 Spring Boot 上下文的情况下
 * 验证自动装配逻辑。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
class MybatisMaxAutoConfigurationTest {

    /**
     * 提供 H2 DataSource 的测试配置类。
     */
    @Configuration
    static class H2DataSourceConfiguration {

        @Bean
        public DataSource dataSource() throws Exception {
            DatabaseMetaData metaData = mock(DatabaseMetaData.class);
            when(metaData.getDatabaseProductName()).thenReturn("H2");
            Connection connection = mock(Connection.class);
            when(connection.getMetaData()).thenReturn(metaData);
            DataSource ds = mock(DataSource.class);
            when(ds.getConnection()).thenReturn(connection);
            return ds;
        }
    }

    /**
     * 用户自定义 QueryWrapperBuilder 的测试配置类。
     */
    @Configuration
    static class CustomQueryWrapperBuilderConfiguration {

        @Bean
        public QueryWrapperBuilder customQueryWrapperBuilder() {
            return QueryWrapperBuilder.builder().build();
        }
    }

    /**
     * 基础 ApplicationContextRunner，包含 H2 DataSource 和自动装配。
     */
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(H2DataSourceConfiguration.class)
            .withConfiguration(AutoConfigurations.of(MybatisMaxAutoConfiguration.class));

    // -------------------------------------------------------------------------
    // 测试 1：默认装配 QueryWrapperBuilder
    // -------------------------------------------------------------------------

    /**
     * 默认配置下应装配 QueryWrapperBuilder Bean，DbType 由 DataSource 自动探测（H2）。
     */
    @Test
    void 默认配置下装配QueryWrapperBuilder() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(QueryWrapperBuilder.class);
            // 验证 Bean 可以正常使用
            QueryWrapperBuilder builder = context.getBean(QueryWrapperBuilder.class);
            assertThat(builder).isNotNull();
        });
    }

    // -------------------------------------------------------------------------
    // 测试 2：pagination-enabled 开关
    // -------------------------------------------------------------------------

    /**
     * pagination-enabled=false 时不装配 MybatisPlusInterceptor。
     */
    @Test
    void 禁用分页时不装配MybatisPlusInterceptor() {
        contextRunner
                .withPropertyValues("mybatis-max.pagination-enabled=false")
                .run(context -> {
                    // MybatisPlusInterceptor 不应被装配（pagination-enabled=false）
                    assertThat(context).doesNotHaveBean(
                            com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor.class);
                });
    }

    // -------------------------------------------------------------------------
    // 测试 3：auto-fill.enable 开关
    // -------------------------------------------------------------------------

    /**
     * auto-fill.enable=false 时不装配 MaxMetaObjectHandler。
     */
    @Test
    void 禁用自动填充时不装配MaxMetaObjectHandler() {
        contextRunner
                .withPropertyValues("mybatis-max.auto-fill.enable=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(MaxMetaObjectHandler.class);
                });
    }

    /**
     * auto-fill.enable=true（默认）时应装配 MaxMetaObjectHandler。
     */
    @Test
    void 默认配置下装配MaxMetaObjectHandler() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(MaxMetaObjectHandler.class);
        });
    }

    // -------------------------------------------------------------------------
    // 测试 4：用户自定义 QueryWrapperBuilder 优先（@ConditionalOnMissingBean）
    // -------------------------------------------------------------------------

    /**
     * 用户自定义 QueryWrapperBuilder Bean 时，自动装配不覆盖用户的 Bean。
     */
    @Test
    void 用户自定义QueryWrapperBuilder优先() {
        contextRunner
                .withUserConfiguration(CustomQueryWrapperBuilderConfiguration.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(QueryWrapperBuilder.class);
                    // 验证是用户自定义的 Bean（通过 Bean name 区分）
                    assertThat(context.containsBean("customQueryWrapperBuilder")).isTrue();
                    assertThat(context.containsBean("queryWrapperBuilder")).isFalse();
                });
    }

    // -------------------------------------------------------------------------
    // 测试 5：query.disabled-strategies 透传到 QuerySettings → StrategyRegistry
    // -------------------------------------------------------------------------

    /**
     * 配置 disabled-strategies 包含 "like" 时，装配出的 builder 对 nameLike 字段不生成 LIKE 条件。
     */
    @Test
    void 禁用like策略后nameLike不生成LIKE条件() {
        contextRunner
                .withPropertyValues("mybatis-max.query.disabled-strategies=like")
                .run(context -> {
                    QueryWrapperBuilder builder = context.getBean(QueryWrapperBuilder.class);

                    // 构造包含 nameLike 字段的查询对象
                    TestQuery query = new TestQuery();
                    query.setNameLike("alice");

                    QueryWrapper<Object> wrapper = builder.build(query);
                    String sql = wrapper.getCustomSqlSegment().toUpperCase();

                    // like 策略被禁用时，nameLike 应退化为 eq（= 而非 LIKE）
                    assertThat(sql).doesNotContain("LIKE");
                    assertThat(sql).contains("=");
                });
    }

    /**
     * 未禁用 like 策略时（默认），nameLike 字段应生成 LIKE 条件。
     */
    @Test
    void 默认配置下nameLike生成LIKE条件() {
        contextRunner.run(context -> {
            QueryWrapperBuilder builder = context.getBean(QueryWrapperBuilder.class);

            TestQuery query = new TestQuery();
            query.setNameLike("alice");

            QueryWrapper<Object> wrapper = builder.build(query);
            String sql = wrapper.getCustomSqlSegment().toUpperCase();

            assertThat(sql).contains("LIKE");
        });
    }

    // -------------------------------------------------------------------------
    // 内部测试用查询对象
    // -------------------------------------------------------------------------

    /**
     * 测试用查询对象：含 nameLike 字段用于验证策略是否生效。
     */
    @Data
    static class TestQuery {
        @TableField("name")
        private String nameLike;
    }
}
