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
import java.util.Collection;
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
     * 幂等执行核心：遍历 enabled 规则，各自在独立分布式锁内检查唯一性，全部通过后执行业务操作。
     *
     * <p>执行流程：
     * <ol>
     *   <li>检查 distributedLock 不为 null（否则抛 {@link IllegalStateException}）</li>
     *   <li>遍历所有 {@link IdempotencyRule#isEnabled()} 为 true 的规则</li>
     *   <li>每条规则使用 {@link LockSpec} 获取分布式锁，锁 key 格式：
     *       {@code MYBATIS_MAX:IDEMPOTENCY:{entityName}:{column}:{value}}</li>
     *   <li>锁内 count 命中 → 抛 {@link IdempotencyException}；未命中 → 继续</li>
     *   <li>获取锁超时 → 抛 {@link IdempotencyException}("获取锁超时，请稍后重试")</li>
     *   <li>全部规则通过后执行 op 业务操作</li>
     * </ol>
     *
     * @param opName 操作名称（日志用）
     * @param rules  幂等规则数组
     * @param op     实际业务操作
     * @return 业务操作结果
     */
    private boolean executeIdempotency(String opName, IdempotencyRule<T>[] rules,
                                       Callable<Boolean> op) {
        // 1. 检查锁已注入
        if (distributedLock == null) {
            throw new IllegalStateException(
                    "DistributedLock 未注入，无法执行幂等操作。" +
                    "请引入 max-lock starter（如 max-lock-redisson-spring-boot-starter）" +
                    "或手动调用 setDistributedLock(new LocalJvmDistributedLock())。");
        }

        String entityName = currentEntityName();

        // 2. 遍历所有 enabled 规则，逐一加锁检查
        for (IdempotencyRule<T> rule : rules) {
            if (!rule.isEnabled()) {
                log.debug("[{}] 跳过禁用的幂等规则: lockKey={}", opName, rule.lockKey(entityName));
                continue;
            }

            String lockKey = rule.lockKey(entityName);
            LockSpec lockSpec = LockSpec.of(lockKey)
                    .prefix("MYBATIS_MAX")
                    .waitTime(LOCK_WAIT_TIME);

            log.debug("[{}] 尝试获取幂等锁: fullKey={}", opName, lockSpec.fullKey());

            // 3. tryExecute：获取锁失败时 fallback 抛锁超时异常
            distributedLock.tryExecute(lockSpec,
                    () -> {
                        long count = super.count(rule.toQueryWrapper());
                        if (count > 0) {
                            log.warn("[{}] 幂等性检查失败，数据已存在: lockKey={}, count={}, message={}",
                                    opName, lockKey, count, rule.getMessage());
                            throw new IdempotencyException(rule.getMessage());
                        }
                        log.debug("[{}] 幂等性检查通过: lockKey={}", opName, lockKey);
                        return null;
                    },
                    () -> {
                        throw new IdempotencyException("获取锁超时，请稍后重试");
                    }
            );
        }

        // 4. 所有规则通过，执行业务操作
        try {
            boolean result = op.call();
            log.debug("[{}] 幂等操作执行完成: result={}", opName, result);
            return result;
        } catch (IdempotencyException e) {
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
