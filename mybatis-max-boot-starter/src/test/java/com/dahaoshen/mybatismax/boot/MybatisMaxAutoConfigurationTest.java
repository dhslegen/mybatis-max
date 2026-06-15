package com.dahaoshen.mybatismax.boot;

import com.baomidou.mybatisplus.annotation.DbType;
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

    /**
     * 回归：分页可选依赖（PaginationInnerInterceptor）缺失时，上下文应正常加载、不装配拦截器，
     * 且不抛异常。分页 @Bean 已收敛到类级 @ConditionalOnClass 的嵌套配置，Spring 解析期以 ASM 整体跳过；
     * 否则 Boot 2/Java 8 反射读方法级 @ConditionalOnClass(缺失类) 会抛 ArrayStoreException 致启动失败。
     */
    @Test
    void 分页依赖缺失时上下文正常加载且不装配拦截器() {
        contextRunner
                .withClassLoader(new org.springframework.boot.test.context.FilteredClassLoader(
                        com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(
                            com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor.class);
                    // 其余装配不受影响
                    assertThat(context).hasSingleBean(QueryWrapperBuilder.class);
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
    // 测试 6：dbType 透传到 QuerySettings（PostgreSQL pgcrypto 修复）
    // -------------------------------------------------------------------------

    /**
     * db-type=postgresql + query.postgresql.pgcrypto-enabled=true 时，
     * 装配出的 QueryWrapperBuilder 其 settings 的 isPgcryptoAvailable() 应为 true。
     * <p>验证修复：toQuerySettings() 不携带 dbType，装配时显式 setDbType(dbType)，
     * 否则 isPgcryptoAvailable()（POSTGRE_SQL==dbType）恒 false，PG 解密永久失效。
     */
    @Test
    void postgresql配置下pgcrypto可用() {
        contextRunner
                .withPropertyValues(
                        "mybatis-max.db-type=postgresql",
                        "mybatis-max.query.postgresql.pgcrypto-enabled=true")
                .run(context -> {
                    QueryWrapperBuilder builder = context.getBean(QueryWrapperBuilder.class);
                    QuerySettings settings = builder.getSettings();
                    assertThat(settings.getDbType()).isEqualTo(DbType.POSTGRE_SQL);
                    assertThat(settings.isPgcryptoAvailable())
                            .as("PostgreSQL + pgcrypto-enabled=true 时 pgcrypto 应可用")
                            .isTrue();
                });
    }

    /**
     * db-type=mysql + pgcrypto-enabled=true 时 pgcrypto 仍不可用（非 PG 方言）。
     */
    @Test
    void mysql配置下pgcrypto不可用() {
        contextRunner
                .withPropertyValues(
                        "mybatis-max.db-type=mysql",
                        "mybatis-max.query.postgresql.pgcrypto-enabled=true")
                .run(context -> {
                    QueryWrapperBuilder builder = context.getBean(QueryWrapperBuilder.class);
                    QuerySettings settings = builder.getSettings();
                    assertThat(settings.getDbType()).isEqualTo(DbType.MYSQL);
                    assertThat(settings.isPgcryptoAvailable()).isFalse();
                });
    }

    // -------------------------------------------------------------------------
    // 测试 7：MaxServicePostProcessor 对 AOP 代理 Service 注入有效
    // -------------------------------------------------------------------------

    /**
     * 当 MaxServiceImpl 子类 Bean 被 CGLIB AOP 代理（如 @Transactional 增强）时，
     * MaxServicePostProcessor 应通过 AopProxyUtils 解包 target 后注入 QueryWrapperBuilder，
     * 使代理后的 service 调用 list(query) 不抛 IllegalStateException。
     * <p>本测试用 {@link org.springframework.aop.framework.ProxyFactory} 在 BeanPostProcessor
     * 之前生成 CGLIB 代理（与 @Transactional 同样的 CGLIB 代理语义），无需引入 spring-tx。
     */
    @Test
    void AOP代理的Service仍被正确注入queryBuilder() {
        contextRunner
                .withUserConfiguration(ProxiedServiceConfiguration.class)
                .run(context -> {
                    assertThat(context).hasBean("proxiedUserService");
                    Object bean = context.getBean("proxiedUserService");
                    // Bean 应为 AOP 代理
                    assertThat(org.springframework.aop.support.AopUtils.isAopProxy(bean)).isTrue();

                    ProxiedUserService service = (ProxiedUserService) bean;
                    // 通过代理调用 list(query)：若注入未落到 target 实例会抛 IllegalStateException
                    service.list(new TestQuery());

                    // 关键断言：注入应落到底层 target 实例本身（而非仅代理对象的字段）。
                    // 直接对解包出的 target 调用 queryBuilder()，验证 unwrapTarget 注入命中真实实例。
                    Object target = org.springframework.aop.framework.AopProxyUtils.getSingletonTarget(bean);
                    assertThat(target).isInstanceOf(ProxiedUserService.class);
                    assertThat(((ProxiedUserService) target).queryBuilder())
                            .as("QueryWrapperBuilder 应注入到底层 target 实例")
                            .isNotNull();
                });
    }

    /**
     * unwrapTarget 回退语义：非 AOP 代理对象（普通 MaxServiceImpl）直接被识别并注入，
     * 验证解包逻辑对非代理 bean 的兼容（getSingletonTarget 仅在代理时调用）。
     */
    @Test
    void 非代理Service直接注入queryBuilder() {
        contextRunner
                .withUserConfiguration(PlainServiceConfiguration.class)
                .run(context -> {
                    Object bean = context.getBean("plainUserService");
                    assertThat(org.springframework.aop.support.AopUtils.isAopProxy(bean)).isFalse();
                    assertThat(((ProxiedUserService) bean).queryBuilder()).isNotNull();
                });
    }

    /**
     * 回归：CGLIB 代理的 Service，其<b>代理实例自身</b>的 distributedLock 字段也必须被注入。
     * <p>幂等方法在 MaxServiceImpl 中是 {@code final}，对 CGLIB 不可见、不会被拦截委托，调用以
     * {@code this == 代理} 执行 → 读代理自身字段。若 MaxServicePostProcessor 只注入 target（旧缺陷），
     * 代理字段为 null，真实容器中幂等写入会抛 "DistributedLock 未注入"。本测试在单元层（无需 MySQL）
     * 守护该修复：注入后代理与 target 两份字段都应非空。
     */
    @Test
    void CGLIB代理的Service其代理自身也被注入DistributedLock() {
        contextRunner
                .withUserConfiguration(ProxiedServiceWithLockConfiguration.class)
                .run(context -> {
                    Object bean = context.getBean("proxiedUserServiceWithLock");
                    assertThat(org.springframework.aop.support.AopUtils.isAopProxy(bean)).isTrue();

                    java.lang.reflect.Field lockField = com.dahaoshen.mybatismax.service.impl.MaxServiceImpl.class
                            .getDeclaredField("distributedLock");
                    lockField.setAccessible(true);

                    // 关键断言：代理实例自身字段被注入（final 幂等方法以 this==代理 执行时可读到）
                    assertThat(lockField.get(bean))
                            .as("代理自身的 distributedLock 字段应被注入（修复 final 幂等方法在代理上读 null 的缺陷）")
                            .isNotNull();

                    // target 同样应被注入（供非 final 方法经 AOP 委托后以 this==target 读取）
                    Object target = org.springframework.aop.framework.AopProxyUtils.getSingletonTarget(bean);
                    assertThat(lockField.get(target))
                            .as("底层 target 的 distributedLock 字段应被注入")
                            .isNotNull();
                });
    }

    /**
     * 提供 CGLIB 代理的 MaxServiceImpl 子类 + 一个 DistributedLock Bean 的配置。
     */
    @Configuration
    static class ProxiedServiceWithLockConfiguration {

        @Bean
        public TestUserMapper testUserMapper() {
            return mock(TestUserMapper.class);
        }

        @Bean
        public com.dahaoshen.maxlock.core.DistributedLock distributedLock() {
            return new com.dahaoshen.maxlock.local.LocalJvmDistributedLock();
        }

        @Bean
        public Object proxiedUserServiceWithLock() {
            ProxiedUserService target = new ProxiedUserService();
            org.springframework.aop.framework.ProxyFactory factory =
                    new org.springframework.aop.framework.ProxyFactory(target);
            factory.setProxyTargetClass(true); // CGLIB 子类代理
            factory.addAdvice((org.aopalliance.intercept.MethodInterceptor)
                    org.aopalliance.intercept.MethodInvocation::proceed);
            return factory.getProxy();
        }
    }

    /**
     * 非代理 MaxServiceImpl 子类 Bean 的配置（验证 unwrapTarget 对 bean 本身回退）。
     */
    @Configuration
    static class PlainServiceConfiguration {

        @Bean
        public TestUserMapper testUserMapper() {
            return mock(TestUserMapper.class);
        }

        @Bean
        public ProxiedUserService plainUserService() {
            return new ProxiedUserService();
        }
    }

    /**
     * 生成 CGLIB AOP 代理的 MaxServiceImpl 子类 Bean 的配置。
     * <p>用 ProxyFactory(proxyTargetClass=true) 包装 target，模拟 @Transactional 的 CGLIB 代理，
     * 使 BeanPostProcessor 收到的是代理对象而非 target 本身。
     */
    @Configuration
    static class ProxiedServiceConfiguration {

        /** 提供 mock 的 baseMapper，满足 ServiceImpl 的 @Autowired baseMapper（本测试不触达 DB）。 */
        @Bean
        public TestUserMapper testUserMapper() {
            return mock(TestUserMapper.class);
        }

        @Bean
        public Object proxiedUserService() {
            ProxiedUserService target = new ProxiedUserService();
            org.springframework.aop.framework.ProxyFactory factory =
                    new org.springframework.aop.framework.ProxyFactory(target);
            factory.setProxyTargetClass(true); // CGLIB 子类代理
            // 加一个空 MethodInterceptor 触发真实代理（透传调用）
            factory.addAdvice((org.aopalliance.intercept.MethodInterceptor)
                    org.aopalliance.intercept.MethodInvocation::proceed);
            return factory.getProxy();
        }
    }

    /**
     * 测试用 MaxServiceImpl 子类：list(query) 内部依赖注入的 queryWrapperBuilder。
     * <p>覆写 list 直接走 queryBuilder().build(query) 以验证注入生效（不触达数据库）。
     */
    public static class ProxiedUserService
            extends com.dahaoshen.mybatismax.service.impl.MaxServiceImpl<TestUserMapper, TestUser> {

        /** 显式调用 queryBuilder().build 验证注入是否落到 target（注入丢失时抛 IllegalStateException）。 */
        public void list(Object query) {
            queryBuilder().build(query);
        }
    }

    /** 测试用实体。 */
    public static class TestUser {
    }

    /** 测试用 Mapper。 */
    public interface TestUserMapper
            extends com.baomidou.mybatisplus.core.mapper.BaseMapper<TestUser> {
    }

    // -------------------------------------------------------------------------
    // 内部测试用查询对象
    // -------------------------------------------------------------------------

    /**
     * 测试用查询对象：含 nameLike 字段用于验证策略是否生效。
     */
    @Data
    public static class TestQuery {
        @TableField("name")
        private String nameLike;
    }
}
