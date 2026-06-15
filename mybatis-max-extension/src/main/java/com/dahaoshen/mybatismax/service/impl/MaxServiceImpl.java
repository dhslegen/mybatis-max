package com.dahaoshen.mybatismax.service.impl;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.dahaoshen.maxlock.core.DistributedLock;
import com.dahaoshen.maxlock.core.LockSpec;
import com.dahaoshen.mybatismax.exception.IdempotencyException;
import com.dahaoshen.mybatismax.idempotency.IdempotencyRule;
import com.dahaoshen.mybatismax.query.QueryWrapperBuilder;
import com.dahaoshen.mybatismax.service.IMaxService;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * 增强 Service 实现基类：在 MBP {@link ServiceImpl} 基础上集成 Query 对象查询与框架注入锁的幂等写入。
 *
 * <p><b>注入方式（setter 注入，支持可选注入）：</b>
 * <ul>
 *   <li>{@link #setQueryWrapperBuilder(QueryWrapperBuilder)}：注入 QueryWrapperBuilder，
 *       使用 Query 对象方法前必须注入，否则抛 {@link IllegalStateException}。</li>
 *   <li>{@link #setDistributedLock(DistributedLock)}：注入分布式锁，
 *       使用幂等写入方法前必须注入，否则抛 {@link IllegalStateException}。</li>
 * </ul>
 *
 * <p><b>使用示例：</b>
 * <pre>{@code
 * // 继承实现
 * public class UserService extends MaxServiceImpl<UserMapper, User> implements IMaxService<User> {}
 *
 * // Spring 注入（starter 自动注入）
 * userService.setQueryWrapperBuilder(queryWrapperBuilder);
 * userService.setDistributedLock(distributedLock);
 *
 * // Query 对象查询
 * UserQuery query = new UserQuery();
 * query.setNameLike("alice");
 * List<User> users = userService.list(query);
 *
 * // 幂等写入
 * userService.saveIdempotency(user,
 *     IdempotencyRule.of(User::getUsername, "alice").message("用户名已存在"));
 * }</pre>
 *
 * @param <M> Mapper 类型，继承 {@link BaseMapper}
 * @param <T> 实体类型
 * @author zhaowenhao
 * @since 2026-06-12
 */
@Slf4j
public abstract class MaxServiceImpl<M extends BaseMapper<T>, T>
        extends ServiceImpl<M, T> implements IMaxService<T> {

    /** 锁等待超时时间 */
    private static final Duration LOCK_WAIT_TIME = Duration.ofSeconds(10);

    /**
     * QueryWrapperBuilder，通过 setter 由 starter 或测试注入。
     * 调用 Query 对象相关方法前必须注入，否则 {@link #queryBuilder()} 抛 {@link IllegalStateException}。
     */
    @Setter
    private QueryWrapperBuilder queryWrapperBuilder;

    /**
     * 分布式锁，通过 setter 由 starter 或测试注入。
     * 调用幂等写入方法前必须注入，否则抛 {@link IllegalStateException}。
     */
    @Setter
    private DistributedLock distributedLock;

    /**
     * 框架依赖注入钩子：将 QueryWrapperBuilder 与（可选的）DistributedLock 直接写入<b>当前实例</b>的字段。
     *
     * <p><b>为何是 {@code final} 且用字段直写而非 setter</b>：当 Service Bean 被 CGLIB 代理
     * （如叠加 {@code @Transactional}、{@code @Lock} 等切面）时，幂等等 {@code final} 方法对 CGLIB
     * 不可见、不会被拦截委托，调用以 {@code this == 代理实例} 执行，读取的是代理自身的字段。
     * 因此后置处理器必须同时把依赖写入<b>代理实例</b>与<b>底层 target</b>两份字段：
     * <ul>
     *   <li>非 {@code final} 方法（如 Query 对象方法）经 AOP 委托后以 {@code this == target} 执行 → 读 target 字段；</li>
     *   <li>{@code final} 方法（幂等方法）以 {@code this == 代理} 执行 → 读代理字段。</li>
     * </ul>
     * 本方法声明为 {@code final} 保证在代理实例上调用时 {@code this} 即代理本身；方法体用字段直写
     * （字段访问非多态），避免调用非 {@code final} setter 又被代理委托回 target 而写不进代理自身字段。
     *
     * @param queryWrapperBuilder QueryWrapperBuilder 实例（必填）
     * @param distributedLock     分布式锁实例，可为 null（无 max-lock starter 时）
     */
    public final void applyMaxDependencies(QueryWrapperBuilder queryWrapperBuilder,
                                           DistributedLock distributedLock) {
        this.queryWrapperBuilder = queryWrapperBuilder;
        if (distributedLock != null) {
            this.distributedLock = distributedLock;
        }
    }

    /**
     * 获取 QueryWrapperBuilder 实例。
     *
     * @return QueryWrapperBuilder 实例
     * @throws IllegalStateException 未注入时抛出，提示引入 mybatis-max starter
     */
    @Override
    public QueryWrapperBuilder queryBuilder() {
        if (queryWrapperBuilder == null) {
            throw new IllegalStateException(
                    "QueryWrapperBuilder 未注入。请引入 mybatis-max-spring-boot-starter 或手动调用 " +
                    "setQueryWrapperBuilder(QueryWrapperBuilder.builder().build())。");
        }
        return queryWrapperBuilder;
    }

    // ==================== 幂等写入方法 ====================

    @SafeVarargs
    @Override
    public final boolean saveIdempotency(T entity, IdempotencyRule<T>... rules) {
        return executeIdempotency("saveIdempotency", rules, () -> super.save(entity));
    }

    @SafeVarargs
    @Override
    public final boolean saveBatchIdempotency(Collection<T> entities, IdempotencyRule<T>... rules) {
        return executeIdempotency("saveBatchIdempotency", rules, () -> super.saveBatch(entities));
    }

    @SafeVarargs
    @Override
    public final boolean updateByIdIdempotency(T entity, IdempotencyRule<T>... rules) {
        return executeIdempotency("updateByIdIdempotency", rules, () -> super.updateById(entity));
    }

    @SafeVarargs
    @Override
    public final boolean updateBatchByIdIdempotency(Collection<T> entities, IdempotencyRule<T>... rules) {
        return executeIdempotency("updateBatchByIdIdempotency", rules,
                () -> super.updateBatchById(entities));
    }

    @SafeVarargs
    @Override
    public final boolean saveOrUpdateIdempotency(T entity, IdempotencyRule<T>... rules) {
        return executeIdempotency("saveOrUpdateIdempotency", rules,
                () -> super.saveOrUpdate(entity));
    }

    @SafeVarargs
    @Override
    public final boolean saveOrUpdateBatchIdempotency(Collection<T> entities, IdempotencyRule<T>... rules) {
        return executeIdempotency("saveOrUpdateBatchIdempotency", rules,
                () -> super.saveOrUpdateBatch(entities));
    }

    // ==================== 幂等执行核心逻辑 ====================

    /**
     * 幂等执行核心：<b>持有全部启用规则的分布式锁，直到 count 检查与业务写入全部完成</b>，
     * 从根本上消除 TOCTOU（检查后释放锁、写入前无锁保护）导致的并发幂等失效。
     *
     * <p>执行流程：
     * <ol>
     *   <li>检查 distributedLock 不为 null（否则抛 {@link IllegalStateException}）</li>
     *   <li>过滤出所有 {@link IdempotencyRule#isEnabled()} 为 true 的规则；无启用规则时直接执行业务操作</li>
     *   <li>通过 {@link #acquireAndRun} 嵌套递归逐条获取分布式锁，锁 key 格式：
     *       {@code MYBATIS_MAX:IDEMPOTENCY:{entityName}:{column}:{value}}</li>
     *   <li>最内层（所有锁均已持有）逐条 count 检查：命中 → 抛 {@link IdempotencyException}；
     *       全部未命中 → 在仍持有全部锁的状态下执行业务写入</li>
     *   <li>任一锁获取超时 → 抛 {@link IdempotencyException}("获取锁超时，请稍后重试")</li>
     * </ol>
     *
     * @param opName 操作名称（日志用）
     * @param rules  幂等规则数组
     * @param op     实际业务操作
     * @return 业务操作结果
     */
    private boolean executeIdempotency(String opName, IdempotencyRule<T>[] rules,
                                       Callable<Boolean> op) {
        // 1. 检查锁已注入（即使无启用规则也先校验配置，行为与原实现一致）
        if (distributedLock == null) {
            throw new IllegalStateException(
                    "DistributedLock 未注入，无法执行幂等操作。" +
                    "请引入 max-lock starter（如 max-lock-redisson-spring-boot-starter）" +
                    "或手动调用 setDistributedLock(new LocalJvmDistributedLock())。");
        }

        String entityName = currentEntityName();

        // 2. 过滤出启用的规则
        List<IdempotencyRule<T>> enabledRules = new ArrayList<>(rules.length);
        for (IdempotencyRule<T> rule : rules) {
            if (rule.isEnabled()) {
                enabledRules.add(rule);
            } else {
                log.debug("[{}] 跳过禁用的幂等规则: lockKey={}", opName, rule.lockKey(entityName));
            }
        }

        // 3. 无启用规则时无需加锁，直接执行业务操作
        if (enabledRules.isEmpty()) {
            return runBusiness(opName, op);
        }

        // 4. 嵌套获取全部锁 → 最内层 count 检查 + 业务写入（锁覆盖检查到写入全过程）
        return acquireAndRun(opName, entityName, enabledRules, 0, op);
    }

    /**
     * 嵌套递归获取分布式锁：第 index 条规则的锁获取成功后，在锁内递归获取下一条规则的锁；
     * 当 index 到达规则末尾时，<b>所有锁均已持有</b>，此时逐条 count 检查并执行业务写入。
     *
     * <p>这样最内层持有全部锁时才进行检查与写入，确保锁覆盖"检查 → 写入"全过程，
     * 并发下两线程无法先后通过检查再都写入。
     *
     * @param opName     操作名称（日志用）
     * @param entityName 实体名（派生 lockKey 用）
     * @param rules      已过滤的启用规则列表
     * @param index      当前处理的规则下标
     * @param op         实际业务操作
     * @return 业务操作结果
     */
    private boolean acquireAndRun(String opName, String entityName,
                                  List<IdempotencyRule<T>> rules, int index, Callable<Boolean> op) {
        // 递归出口：全部锁已持有，逐条 count 检查后执行业务写入
        if (index == rules.size()) {
            for (IdempotencyRule<T> rule : rules) {
                String lockKey = rule.lockKey(entityName);
                long count = super.count(rule.toQueryWrapper());
                if (count > 0) {
                    log.warn("[{}] 幂等性检查失败，数据已存在: lockKey={}, count={}, message={}",
                            opName, lockKey, count, rule.getMessage());
                    throw new IdempotencyException(rule.getMessage());
                }
                log.debug("[{}] 幂等性检查通过: lockKey={}", opName, lockKey);
            }
            return runBusiness(opName, op);
        }

        // 获取第 index 条规则的锁，成功后在锁内递归获取下一条
        IdempotencyRule<T> rule = rules.get(index);
        LockSpec lockSpec = LockSpec.of(rule.lockKey(entityName))
                .prefix("MYBATIS_MAX")
                .waitTime(LOCK_WAIT_TIME);

        log.debug("[{}] 尝试获取幂等锁: fullKey={}", opName, lockSpec.fullKey());

        return distributedLock.tryExecute(lockSpec,
                () -> acquireAndRun(opName, entityName, rules, index + 1, op),
                () -> {
                    throw new IdempotencyException("获取锁超时，请稍后重试");
                }
        );
    }

    /**
     * 执行业务操作并规范异常语义：
     * <ul>
     *   <li>{@link RuntimeException}（含 {@link IdempotencyException} 业务幂等冲突、
     *       以及 DB 宕机等基础设施异常）：直接 rethrow，不包装，避免掩盖根因</li>
     *   <li>其余受检 {@link Exception}：包装为 {@link IdempotencyException}</li>
     * </ul>
     *
     * @param opName 操作名称（日志用）
     * @param op     实际业务操作
     * @return 业务操作结果
     */
    private boolean runBusiness(String opName, Callable<Boolean> op) {
        try {
            boolean result = op.call();
            log.debug("[{}] 幂等操作执行完成: result={}", opName, result);
            return result;
        } catch (RuntimeException e) {
            // 运行时异常原样上抛，不掩盖根因：
            // 既覆盖 IdempotencyException（业务幂等冲突），也覆盖 DB 宕机等基础设施 RuntimeException。
            throw e;
        } catch (Exception e) {
            log.error("[{}] 执行业务操作时发生异常", opName, e);
            throw new IdempotencyException("执行幂等操作失败: " + e.getMessage(), e);
        }
    }

    /**
     * 获取当前实体类的简单名称，用于派生分布式锁 key。
     *
     * @return 实体类简单名称（如 "User"）
     */
    private String currentEntityName() {
        return getEntityClass().getSimpleName();
    }
}
