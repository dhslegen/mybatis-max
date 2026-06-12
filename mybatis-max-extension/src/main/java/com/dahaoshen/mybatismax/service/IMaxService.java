package com.dahaoshen.mybatismax.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.repository.IRepository;
import com.baomidou.mybatisplus.extension.service.IService;
import com.dahaoshen.mybatismax.idempotency.IdempotencyRule;
import com.dahaoshen.mybatismax.query.QueryWrapperBuilder;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 增强 Service 接口：在 MBP {@link IService} 基础上提供 Query 对象全家桶 default 方法
 * 与框架注入 {@link com.dahaoshen.maxlock.core.DistributedLock} 的幂等写入方法。
 *
 * <p><b>Query 对象用法：</b>
 * <pre>{@code
 * UserQuery query = new UserQuery();
 * query.setNameLike("alice");
 * List<User> users = userService.list(query);
 * long count = userService.count(query);
 * }</pre>
 *
 * <p><b>幂等写入用法：</b>
 * <pre>{@code
 * IdempotencyRule<User> rule = IdempotencyRule.of(User::getUsername, "alice")
 *     .message("用户名已存在");
 * userService.saveIdempotency(user, rule);
 * }</pre>
 *
 * @param <T> 实体类型
 * @author zhaowenhao
 * @since 2026-06-12
 */
public interface IMaxService<T> extends IService<T> {

    /**
     * 获取 QueryWrapperBuilder 实例，由实现类注入提供。
     * <p>未注入时抛出 {@link IllegalStateException}，提示引入 mybatis-max starter。
     *
     * @return QueryWrapperBuilder 实例
     * @throws IllegalStateException 未注入 QueryWrapperBuilder 时抛出
     */
    QueryWrapperBuilder queryBuilder();

    // ==================== Query 对象全家桶（default 方法） ====================

    /**
     * 根据 Query 对象查询单条记录。
     *
     * @param query 查询对象
     * @param <Q>   查询对象类型
     * @return 单条实体，不存在返回 null；多条时抛异常
     */
    default <Q> T getOne(Q query) {
        QueryWrapper<T> wrapper = queryBuilder().build(query);
        // 显式转型到 IRepository 避免调用本接口的泛型 default 方法（防无限递归）
        return ((IRepository<T>) this).getOne(wrapper, false);
    }

    /**
     * 根据 Query 对象查询列表。
     *
     * @param query 查询对象
     * @param <Q>   查询对象类型
     * @return 实体列表
     */
    default <Q> List<T> list(Q query) {
        QueryWrapper<T> wrapper = queryBuilder().build(query);
        // 显式转型到 IRepository 避免调用本接口的泛型 default 方法（防无限递归）
        return ((IRepository<T>) this).list(wrapper);
    }

    /**
     * 根据 Query 对象统计数量。
     *
     * @param query 查询对象
     * @param <Q>   查询对象类型
     * @return 记录数
     */
    default <Q> long count(Q query) {
        QueryWrapper<T> wrapper = queryBuilder().build(query);
        // 显式转型到 IRepository 避免调用本接口的泛型 default 方法（防无限递归）
        return ((IRepository<T>) this).count(wrapper);
    }

    /**
     * 根据 Query 对象分页查询。
     *
     * @param page  分页参数
     * @param query 查询对象
     * @param <Q>   查询对象类型
     * @return 分页结果
     */
    default <Q> IPage<T> page(IPage<T> page, Q query) {
        QueryWrapper<T> wrapper = queryBuilder().build(query);
        // 显式转型到 IRepository 避免调用本接口的泛型 default 方法（防无限递归）
        return ((IRepository<T>) this).page(page, wrapper);
    }

    /**
     * 根据 Query 对象更新记录。
     *
     * @param entity 待更新的实体（含更新字段）
     * @param query  查询条件对象
     * @param <Q>    查询对象类型
     * @return 是否更新成功
     */
    default <Q> boolean update(T entity, Q query) {
        QueryWrapper<T> wrapper = queryBuilder().build(query);
        // 显式转型到 IRepository 避免调用本接口的泛型 default 方法（防无限递归）
        return ((IRepository<T>) this).update(entity, wrapper);
    }

    /**
     * 根据 Query 对象删除记录。
     *
     * @param query 查询条件对象
     * @param <Q>   查询对象类型
     * @return 是否删除成功
     */
    default <Q> boolean remove(Q query) {
        QueryWrapper<T> wrapper = queryBuilder().build(query);
        // 显式转型到 IRepository 避免调用本接口的泛型 default 方法（防无限递归）
        return ((IRepository<T>) this).remove(wrapper);
    }

    /**
     * 根据 Query 对象查询并以指定键函数转为 Map。
     *
     * @param query     查询对象
     * @param keyMapper 键提取函数
     * @param <Q>       查询对象类型
     * @param <K>       Map 键类型
     * @return 以 keyMapper 为键的 Map
     */
    default <Q, K> Map<K, T> toMap(Q query, Function<T, K> keyMapper) {
        return list(query).stream().collect(Collectors.toMap(keyMapper, Function.identity()));
    }

    /**
     * 根据 Query 对象查询并按指定键函数分组为 Map。
     *
     * @param query     查询对象
     * @param keyMapper 分组键提取函数
     * @param <Q>       查询对象类型
     * @param <K>       分组键类型
     * @return 以 keyMapper 为键的分组 Map
     */
    default <Q, K> Map<K, List<T>> toGroup(Q query, Function<T, K> keyMapper) {
        return list(query).stream().collect(Collectors.groupingBy(keyMapper));
    }

    /**
     * 根据 Query 对象构建 QueryWrapper（不执行查询，供复杂场景使用）。
     *
     * @param query 查询对象
     * @param <Q>   查询对象类型
     * @return 构建好的 QueryWrapper
     */
    default <Q> QueryWrapper<T> getWrapper(Q query) {
        return queryBuilder().build(query);
    }

    // ==================== 幂等写入抽象方法 ====================

    /**
     * 幂等保存：在分布式锁内执行唯一性检查，通过后再执行 {@code super.save(entity)}。
     * <p>规则检查：遍历所有 {@link IdempotencyRule#isEnabled()} 为 true 的规则，
     * count 命中则抛 {@link com.dahaoshen.mybatismax.exception.IdempotencyException}。
     *
     * @param entity 待保存实体
     * @param rules  幂等规则（可变参数），至少传 1 条
     * @return 保存成功返回 true
     * @throws com.dahaoshen.mybatismax.exception.IdempotencyException 唯一性检查失败
     * @throws IllegalStateException                                    未注入 DistributedLock 时
     */
    boolean saveIdempotency(T entity, @SuppressWarnings("unchecked") IdempotencyRule<T>... rules);

    /**
     * 幂等批量保存：在分布式锁内执行唯一性检查，通过后再执行 {@code super.saveBatch(entities)}。
     *
     * @param entities 待批量保存的实体集合
     * @param rules    幂等规则（可变参数）
     * @return 保存成功返回 true
     * @throws com.dahaoshen.mybatismax.exception.IdempotencyException 唯一性检查失败
     * @throws IllegalStateException                                    未注入 DistributedLock 时
     */
    boolean saveBatchIdempotency(Collection<T> entities, @SuppressWarnings("unchecked") IdempotencyRule<T>... rules);

    /**
     * 幂等按 ID 更新：在分布式锁内执行唯一性检查，通过后再执行 {@code super.updateById(entity)}。
     *
     * @param entity 待更新实体（含 ID 字段）
     * @param rules  幂等规则（可变参数）
     * @return 更新成功返回 true
     * @throws com.dahaoshen.mybatismax.exception.IdempotencyException 唯一性检查失败
     * @throws IllegalStateException                                    未注入 DistributedLock 时
     */
    boolean updateByIdIdempotency(T entity, @SuppressWarnings("unchecked") IdempotencyRule<T>... rules);

    /**
     * 幂等批量按 ID 更新：在分布式锁内执行唯一性检查，通过后再执行 {@code super.updateBatchById(entities)}。
     *
     * @param entities 待批量更新的实体集合
     * @param rules    幂等规则（可变参数）
     * @return 更新成功返回 true
     * @throws com.dahaoshen.mybatismax.exception.IdempotencyException 唯一性检查失败
     * @throws IllegalStateException                                    未注入 DistributedLock 时
     */
    boolean updateBatchByIdIdempotency(Collection<T> entities, @SuppressWarnings("unchecked") IdempotencyRule<T>... rules);

    /**
     * 幂等保存或更新：在分布式锁内执行唯一性检查，通过后再执行 {@code super.saveOrUpdate(entity)}。
     *
     * @param entity 待保存或更新的实体
     * @param rules  幂等规则（可变参数）
     * @return 成功返回 true
     * @throws com.dahaoshen.mybatismax.exception.IdempotencyException 唯一性检查失败
     * @throws IllegalStateException                                    未注入 DistributedLock 时
     */
    boolean saveOrUpdateIdempotency(T entity, @SuppressWarnings("unchecked") IdempotencyRule<T>... rules);

    /**
     * 幂等批量保存或更新：在分布式锁内执行唯一性检查，通过后再执行 {@code super.saveOrUpdateBatch(entities)}。
     *
     * @param entities 待批量保存或更新的实体集合
     * @param rules    幂等规则（可变参数）
     * @return 成功返回 true
     * @throws com.dahaoshen.mybatismax.exception.IdempotencyException 唯一性检查失败
     * @throws IllegalStateException                                    未注入 DistributedLock 时
     */
    boolean saveOrUpdateBatchIdempotency(Collection<T> entities, @SuppressWarnings("unchecked") IdempotencyRule<T>... rules);
}
