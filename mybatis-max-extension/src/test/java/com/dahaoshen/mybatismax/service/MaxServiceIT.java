package com.dahaoshen.mybatismax.service;

import com.dahaoshen.mybatismax.annotation.AnyColumns;
import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.dahaoshen.maxlock.local.LocalJvmDistributedLock;
import com.dahaoshen.mybatismax.exception.IdempotencyException;
import com.dahaoshen.mybatismax.idempotency.IdempotencyRule;
import com.dahaoshen.mybatismax.query.QueryResolver;
import com.dahaoshen.mybatismax.service.impl.MaxServiceImpl;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * IMaxService / MaxServiceImpl 集成测试（H2 内存库 + MybatisSqlSessionFactoryBuilder）。
 *
 * <p>测试四条核心断言：
 * <ol>
 *   <li>Query 对象 list/count：插入数据后用 {@code UserQuery{nameLike}} 查询命中。</li>
 *   <li>非 public Query 类也能正确查询：验证 {@code QueryResolver.readProperty} 的 setAccessible 修复。</li>
 *   <li>幂等 saveIdempotency：首次保存成功；同名第二次保存抛 {@link IdempotencyException}。</li>
 *   <li>幂等无锁场景：不提供 DistributedLock 时调用幂等方法抛 {@link IllegalStateException}。</li>
 * </ol>
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
class MaxServiceIT {

    // ==================== 内嵌实体 / Mapper / Query / Service ====================

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @TableName("t_user")
    public static class User {
        @TableId(type = IdType.AUTO)
        private Long id;

        @TableField("name")
        private String name;

        @TableField("nickname")
        private String nickname;

        @TableField("age")
        private Integer age;
    }

    /**
     * Query 对象：nameLike 通过命名约定触发 LIKE 查询。
     * <p>故意声明为非 public 的 static 内部类，验证 QueryResolver.readProperty
     * 添加 setAccessible(true) 后非 public 类也能正确反射取值。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    static class UserQuery {
        @TableField("name")
        private String nameLike;

        /** 关键词命中 name/nickname 任一列（@AnyColumns 一值多列 OR） */
        @AnyColumns({"name", "nickname"})
        private String keywordAnyLike;
    }

    interface UserMapper extends BaseMapper<User> {
    }

    /**
     * 含 DistributedLock 的 UserService 实现（幂等写入场景）。
     */
    static class UserService extends MaxServiceImpl<UserMapper, User> {
    }

    /**
     * 不注入 DistributedLock 的 UserService（测试无锁场景）。
     */
    static class UserServiceNoLock extends MaxServiceImpl<UserMapper, User> {
    }

    // ==================== 静态字段 ====================

    private static UserService userService;
    private static UserServiceNoLock userServiceNoLock;
    private static SqlSessionFactory sqlSessionFactory;

    // ==================== 初始化 ====================

    @BeforeAll
    static void setUp() throws Exception {
        // 1. 建立 H2 内存数据源
        DataSource dataSource = buildDataSource();

        // 2. 建表
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE TABLE IF NOT EXISTS t_user (" +
                    "id BIGINT AUTO_INCREMENT PRIMARY KEY, " +
                    "name VARCHAR(100), " +
                    "nickname VARCHAR(100), " +
                    "age INT)");
        }

        // 3. 构建 MBP SqlSessionFactory
        sqlSessionFactory = buildSqlSessionFactory(dataSource);

        // 4. 构建 QueryResolver
        QueryResolver queryResolver = QueryResolver.builder()
                .dbType(DbType.H2)
                .build();

        // 5. 初始化 userService（带锁）
        userService = new UserService();
        userService.setQueryResolver(queryResolver);
        userService.setDistributedLock(new LocalJvmDistributedLock());
        injectDependencies(userService, sqlSessionFactory);

        // 6. 初始化 userServiceNoLock（无锁）
        userServiceNoLock = new UserServiceNoLock();
        userServiceNoLock.setQueryResolver(queryResolver);
        // 故意不注入 distributedLock
        injectDependencies(userServiceNoLock, sqlSessionFactory);
    }

    private static DataSource buildDataSource() {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1;MODE=MySQL");
        ds.setUser("sa");
        ds.setPassword("");
        return ds;
    }

    private static SqlSessionFactory buildSqlSessionFactory(DataSource dataSource) {
        GlobalConfig globalConfig = GlobalConfigUtils.defaults();
        GlobalConfig.DbConfig dbConfig = new GlobalConfig.DbConfig();
        dbConfig.setIdType(IdType.AUTO);
        globalConfig.setDbConfig(dbConfig);

        com.baomidou.mybatisplus.core.MybatisConfiguration configuration =
                new com.baomidou.mybatisplus.core.MybatisConfiguration();
        // MBP 3.5.12+：通过 GlobalConfigUtils 关联 GlobalConfig 与 Configuration
        GlobalConfigUtils.setGlobalConfig(configuration, globalConfig);

        Environment environment = new Environment("test", new JdbcTransactionFactory(), dataSource);
        configuration.setEnvironment(environment);
        configuration.addMapper(UserMapper.class);

        return new MybatisSqlSessionFactoryBuilder().build(configuration);
    }

    /**
     * 通过反射注入 SqlSessionFactory 与 baseMapper（MBP 3.5.12+ 无 Spring 时的测试初始化方式）。
     * <p>MBP 3.5.12+ 将 sqlSessionFactory 迁移到 AbstractRepository，baseMapper 在 CrudRepository。
     */
    @SuppressWarnings("unchecked")
    private static void injectDependencies(ServiceImpl<UserMapper, User> service,
                                           SqlSessionFactory factory) throws Exception {
        // 1. 注入 sqlSessionFactory（在父类链中查找）
        java.lang.reflect.Field sfField = findFieldInHierarchy(service.getClass(), "sqlSessionFactory");
        sfField.setAccessible(true);
        sfField.set(service, factory);

        // 2. 通过 SqlSession 获取 Mapper 实例并注入 baseMapper
        try (SqlSession session = factory.openSession()) {
            session.getMapper(UserMapper.class);
        }
        // 3. 用 factory 的 configuration 获取 mapper proxy（非 Spring 方式）
        //    MBP 3.5.12 的 getBaseMapper() 需要 baseMapper 不为 null
        //    直接通过反射注入 baseMapper（protected 字段在 CrudRepository）
        java.lang.reflect.Field mapperField = findFieldInHierarchy(service.getClass(), "baseMapper");
        mapperField.setAccessible(true);
        // 用 DefaultSqlSession 获取 mapper（会被自动提交模式的 session 管理）
        SqlSession sqlSession = factory.openSession(true);
        UserMapper mapper = sqlSession.getMapper(UserMapper.class);
        mapperField.set(service, mapper);
    }

    /**
     * 在类继承链中查找指定字段。
     */
    private static java.lang.reflect.Field findFieldInHierarchy(Class<?> clazz, String name)
            throws NoSuchFieldException {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException("Field '" + name + "' not found in class hierarchy of " +
                clazz.getName());
    }

    // ==================== 测试断言 (a)：Query 对象 list/count 命中 ====================

    @Test
    void queryObject_listAndCount_匹配含nameLike的记录() {
        // 先清理，避免其他测试数据干扰
        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            session.getMapper(UserMapper.class).delete(
                    new QueryWrapper<User>().like("name", "QueryTest_")
            );
        }

        // 插入测试数据
        userService.save(User.builder().name("QueryTest_Alice").age(20).build());
        userService.save(User.builder().name("QueryTest_Bob").age(25).build());
        userService.save(User.builder().name("OtherUser").age(30).build());

        // 用 Query 对象查询（验证非 public UserQuery 类也能正常反射取值 —— 修复点 2 验证）
        UserQuery query = UserQuery.builder().nameLike("QueryTest_").build();

        List<User> result = userService.list(query);
        long count = userService.count(query);

        assertThat(result).hasSize(2);
        assertThat(count).isEqualTo(2L);
        assertThat(result).extracting(User::getName)
                .containsExactlyInAnyOrder("QueryTest_Alice", "QueryTest_Bob");
    }

    // ==================== 测试断言 (a2)：@AnyColumns 一值多列 OR 端到端 ====================

    @Test
    void anyColumns_关键词命中任一列_端到端() {
        userService.save(User.builder().name("AnyTest_Tom").nickname("cat").age(1).build());
        userService.save(User.builder().name("AnyTest_Jerry").nickname("AnyKw_mouse").age(2).build());
        userService.save(User.builder().name("AnyTest_AnyKw_Spike").nickname("dog").age(3).build());

        // name 命中 Spike、nickname 命中 Jerry；Tom 两列都不含 AnyKw
        UserQuery query = UserQuery.builder().keywordAnyLike("AnyKw").build();
        List<User> result = userService.list(query);
        assertThat(result).extracting(User::getName)
                .containsExactlyInAnyOrder("AnyTest_Jerry", "AnyTest_AnyKw_Spike");

        // Any 组与普通字段 AND 共存：nameLike 收窄后仅 Spike 命中
        UserQuery combined = UserQuery.builder()
                .nameLike("AnyTest_AnyKw_")
                .keywordAnyLike("AnyKw")
                .build();
        assertThat(userService.list(combined))
                .extracting(User::getName)
                .containsExactly("AnyTest_AnyKw_Spike");
    }

    // ==================== 测试断言 (b)：saveIdempotency 幂等检查 ====================

    @Test
    void saveIdempotency_首次成功_同名第二次抛IdempotencyException() {
        String uniqueName = "IdempotencyUser_" + System.nanoTime();

        // 首次保存成功
        User user = User.builder().name(uniqueName).age(28).build();
        IdempotencyRule<User> rule = IdempotencyRule.of(User::getName, uniqueName)
                .message("用户名已存在: " + uniqueName);

        boolean saved = userService.saveIdempotency(user, rule);
        assertThat(saved).isTrue();

        // 第二次保存相同 name 时应抛 IdempotencyException
        User duplicate = User.builder().name(uniqueName).age(28).build();
        IdempotencyRule<User> duplicateRule = IdempotencyRule.of(User::getName, uniqueName)
                .message("用户名已存在: " + uniqueName);

        assertThatThrownBy(() -> userService.saveIdempotency(duplicate, duplicateRule))
                .isInstanceOf(IdempotencyException.class)
                .hasMessageContaining("用户名已存在: " + uniqueName);
    }

    // ==================== 测试断言 (b2)：并发幂等回归（TOCTOU）====================

    /**
     * 并发回归：N 个线程同时 saveIdempotency 同一 username，
     * 验证锁覆盖"count 检查 → 业务写入"全过程后，最终只有 1 条成功、其余抛 {@link IdempotencyException}，
     * 且数据库中该 name 仅存在 1 条记录。
     * <p>使用单 JVM 互斥的 {@link LocalJvmDistributedLock} 即可验证锁是否真正覆盖写入：
     * 若锁仅覆盖检查（TOCTOU 缺陷），多个线程会先后通过检查后都写入，断言将失败。
     */
    @Test
    void saveIdempotency_并发同名只成功一条() throws Exception {
        final String uniqueName = "ConcurrentUser_" + System.nanoTime();
        final int threadCount = 16;

        // 先清理可能的残留
        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            session.getMapper(UserMapper.class).delete(
                    new QueryWrapper<User>().eq("name", uniqueName)
            );
        }

        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneGate = new CountDownLatch(threadCount);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger idempotencyRejectCount = new AtomicInteger(0);
        AtomicInteger otherErrorCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            pool.submit(() -> {
                try {
                    startGate.await(); // 所有线程同时起跑，最大化竞态
                    User user = User.builder().name(uniqueName).age(28).build();
                    IdempotencyRule<User> rule = IdempotencyRule.of(User::getName, uniqueName)
                            .message("用户名已存在: " + uniqueName);
                    boolean saved = userService.saveIdempotency(user, rule);
                    if (saved) {
                        successCount.incrementAndGet();
                    }
                } catch (IdempotencyException e) {
                    idempotencyRejectCount.incrementAndGet();
                } catch (Exception e) {
                    otherErrorCount.incrementAndGet();
                } finally {
                    doneGate.countDown();
                }
            });
        }

        startGate.countDown();
        boolean finished = doneGate.await(30, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(finished).as("所有线程应在超时内完成").isTrue();
        assertThat(otherErrorCount.get()).as("不应有非幂等异常").isZero();
        // 关键断言：仅 1 条成功，其余被幂等拒绝
        assertThat(successCount.get()).as("仅 1 个线程应保存成功").isEqualTo(1);
        assertThat(idempotencyRejectCount.get()).as("其余线程应被幂等拒绝")
                .isEqualTo(threadCount - 1);

        // 终态断言：数据库中该 name 仅 1 条记录（即便锁逻辑有漏洞，DB 终态也能兜底验证）
        long dbCount;
        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            dbCount = session.getMapper(UserMapper.class).selectCount(
                    new QueryWrapper<User>().eq("name", uniqueName));
        }
        assertThat(dbCount).as("数据库中同名记录应仅 1 条").isEqualTo(1L);
    }

    // ==================== 测试断言 (c)：无锁时抛配置异常 ====================

    @Test
    void saveIdempotency_未注入DistributedLock_抛IllegalStateException() {
        User user = User.builder().name("NoLockUser_" + System.nanoTime()).age(18).build();
        IdempotencyRule<User> rule = IdempotencyRule.of(User::getName, user.getName());

        assertThatThrownBy(() -> userServiceNoLock.saveIdempotency(user, rule))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("max-lock");
    }

    // ==================== 测试断言 (d)：toMap / toGroup 的 List 版重载 ====================

    /**
     * 首参静态类型固定为 {@code List<User>}，与生成代码 {@code toMap(list(), Po::getId)} 同形，
     * 既验证转换语义，也验证与 query 版 {@code toMap(keyMapper, query)} 之间不产生重载歧义。
     */
    @Test
    void toMap_已查出的列表按键转Map_同键保留最后一条() {
        List<User> list = Arrays.asList(
                User.builder().id(1L).name("MapA").age(20).build(),
                User.builder().id(2L).name("MapB").age(21).build(),
                User.builder().id(2L).name("MapB2").age(22).build());

        Map<Long, User> map = userService.toMap(list, User::getId);

        assertThat(map).hasSize(2);
        assertThat(map.get(1L).getName()).isEqualTo("MapA");
        // 同键冲突保留最后一条，与 query 版 (a, b) -> b 语义一致
        assertThat(map.get(2L).getName()).isEqualTo("MapB2");
    }

    @Test
    void toMap_列表为null_返回空Map() {
        List<User> none = null;

        assertThat(userService.toMap(none, User::getId)).isEmpty();
    }

    @Test
    void toGroup_已查出的列表按键分组() {
        List<User> list = Arrays.asList(
                User.builder().id(1L).name("GroupA").age(30).build(),
                User.builder().id(2L).name("GroupB").age(30).build(),
                User.builder().id(3L).name("GroupC").age(31).build());

        Map<Integer, List<User>> group = userService.toGroup(list, User::getAge);

        assertThat(group).hasSize(2);
        assertThat(group.get(30)).hasSize(2);
        assertThat(group.get(31)).hasSize(1);
    }

    @Test
    void toGroup_列表为null_返回空Map() {
        List<User> none = null;

        assertThat(userService.toGroup(none, User::getAge)).isEmpty();
    }
}
