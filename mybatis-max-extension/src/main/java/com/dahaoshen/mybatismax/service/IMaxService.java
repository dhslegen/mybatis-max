package com.dahaoshen.mybatismax.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.dahaoshen.mybatismax.idempotency.IdempotencyRule;
import com.dahaoshen.mybatismax.query.QueryResolver;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 * <p><b>一值多列 OR（@AnyColumns）用法：</b>一个字段的值命中注解声明的任一列即匹配，
 * 组内 OR、组外与其他条件 AND：
 * <pre>{@code
 * public class UserQuery {
 *     // → (name LIKE '%?%' OR phone LIKE '%?%' OR email LIKE '%?%')
 *     @AnyColumns({"name", "phone", "email"})
 *     private String keywordAnyLike;
 *
 *     @TableField("status")
 *     private Integer status;   // 普通字段照旧，与 Any 组之间 AND 连接
 * }
 * List<User> users = userService.list(query);
 * }</pre>
 *
 * <p><b>能力边界与逃生舱：</b>Query 对象只表达「顶层 AND + @AnyColumns 括号内列维 OR」。
 * 超出边界的场景——不同字段不同值的 OR（如 {@code age >= 18 OR gender = 'F'}）、
 * 条件组之间 OR、任意嵌套——请使用 {@link #getWrapper(Object)} 逃生舱，
 * 在声明式解析结果上追加 MyBatis-Plus 原生条件（Service 实现内调用）：
 * <pre>{@code
 * // 其余条件仍走 Query 声明式，仅 OR 部分手写
 * List<User> users = list(getWrapper(query)
 *         .and(w -> w.ge("age", 18).or().eq("gender", "F")));
 *
 * // 或切换 lambda 保持类型安全
 * List<User> users = list(getWrapper(query).lambda()
 *         .and(w -> w.ge(User::getAge, 18).or().eq(User::getGender, "F")));
 * }</pre>
 * <b>安全须知</b>：追加的 OR 必须包在 {@code .and(w -> ...)} 嵌套括号内，
 * 顶层裸 {@code .or()} 会击穿其他过滤条件（典型事故：击穿租户隔离）。
 * OR 结构超过一层嵌套或含子查询时，不要硬凑声明式，直接手写 Wrapper 或 XML SQL。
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
     * 获取 QueryResolver 实例，由实现类注入提供。
     * <p>未注入时抛出 {@link IllegalStateException}，提示引入 mybatis-max starter。
     *
     * @return QueryResolver 实例
     * @throws IllegalStateException 未注入 QueryResolver 时抛出
     */
    QueryResolver queryResolver();

    // ==================== Query 对象全家桶（default 方法） ====================

    /**
     * 根据 Query 对象查询单条记录。
     *
     * @param query 查询对象
     * @param <Q>   查询对象类型
     * @return 单条实体，不存在返回 null；多条时抛异常
     */
    default <Q> T get(Q query) {
        return getOne(getWrapper(query), false);
    }

    /**
     * 根据 Query 对象查询列表。
     *
     * @param query 查询对象
     * @param <Q>   查询对象类型
     * @return 实体列表
     */
    default <Q> List<T> list(Q query) {
        return list(getWrapper(query));
    }

    /**
     * 根据 Query 对象统计数量。
     *
     * @param query 查询对象
     * @param <Q>   查询对象类型
     * @return 记录数
     */
    default <Q> long count(Q query) {
        return count(getWrapper(query));
    }

    /**
     * 根据 Query 对象分页查询。
     *
     * @param page  分页参数
     * @param query 查询对象
     * @param <Q>   查询对象类型
     * @param <E>   分页对象类型
     * @return 分页结果
     */
    default <Q, E extends IPage<T>> E page(E page, Q query) {
        return page(page, getWrapper(query));
    }

    /**
     * 根据 Query 对象更新记录。
     *
     * @param entity 待更新的实体（含更新字段）
     * @param query  查询对象
     * @param <Q>    查询对象类型
     * @return 是否更新成功
     */
    default <Q> boolean update(T entity, Q query) {
        return update(entity, getWrapper(query));
    }

    /**
     * 根据 Query 对象删除记录。
     *
     * @param query 查询对象
     * @param <Q>   查询对象类型
     * @return 是否删除成功
     */
    default <Q> boolean remove(Q query) {
        return remove(getWrapper(query));
    }

    /**
     * 根据 Query 对象查询并以指定键函数转为 Map。
     * <p>分组后若有多条记录对应同一键，保留最后一条。
     *
     * @param keyMapper 键提取函数
     * @param query     查询对象
     * @param <Q>       查询对象类型
     * @param <K>       Map 键类型
     * @return 以 keyMapper 为键的 Map
     */
    default <Q, K> Map<K, T> toMap(Function<T, K> keyMapper, Q query) {
        return Optional.ofNullable(list(getWrapper(query)))
                .orElse(Collections.emptyList())
                .stream()
                .collect(Collectors.toMap(keyMapper, Function.identity(), (a, b) -> b));
    }

    /**
     * 根据 Query 对象查询并按指定键函数分组为 Map。
     *
     * @param keyMapper 分组键提取函数
     * @param query     查询对象
     * @param <Q>       查询对象类型
     * @param <K>       分组键类型
     * @return 以 keyMapper 为键的分组 Map
     */
    default <Q, K> Map<K, List<T>> toGroup(Function<T, K> keyMapper, Q query) {
        return Optional.ofNullable(list(getWrapper(query)))
                .orElse(Collections.emptyList())
                .stream()
                .collect(Collectors.groupingBy(keyMapper));
    }

    /**
     * 将已查出的列表以指定键函数转为 Map。
     * <p>作用于调用方已经拿到的结果（如 {@code list()} / {@code listByIds(ids)} 的返回值），
     * 与 {@link #toMap(Function, Object)} 这一 query 版互补：query 版负责「查 + 转」，
     * 本方法只负责「转」，避免重复查询。
     * <p>同一键对应多条记录时保留最后一条；{@code list} 为 null 时返回空 Map。
     *
     * @param list      已查出的实体列表，允许为 null
     * @param keyMapper 键提取函数
     * @param <K>       Map 键类型
     * @return 以 keyMapper 为键的 Map
     */
    default <K> Map<K, T> toMap(List<T> list, Function<T, K> keyMapper) {
        return Optional.ofNullable(list)
                .orElse(Collections.emptyList())
                .stream()
                .collect(Collectors.toMap(keyMapper, Function.identity(), (a, b) -> b));
    }

    /**
     * 将已查出的列表按指定键函数分组为 Map。
     * <p>作用于调用方已经拿到的结果（如 {@code list()} / {@code listByIds(ids)} 的返回值），
     * 与 {@link #toGroup(Function, Object)} 这一 query 版互补：query 版负责「查 + 分组」，
     * 本方法只负责「分组」，避免重复查询。
     * <p>{@code list} 为 null 时返回空 Map。
     *
     * @param list      已查出的实体列表，允许为 null
     * @param keyMapper 分组键提取函数
     * @param <K>       分组键类型
     * @return 以 keyMapper 为键的分组 Map
     */
    default <K> Map<K, List<T>> toGroup(List<T> list, Function<T, K> keyMapper) {
        return Optional.ofNullable(list)
                .orElse(Collections.emptyList())
                .stream()
                .collect(Collectors.groupingBy(keyMapper));
    }

    /**
     * 根据 Query 对象构建 QueryWrapper（不执行查询）——声明式与手写的衔接点。
     * <p>当查询超出 Query 对象的表达边界（不同字段不同值的 OR、条件组之间 OR、嵌套）时，
     * 以本方法的返回值为基础追加 MyBatis-Plus 原生条件：
     * <pre>{@code
     * list(getWrapper(query).and(w -> w.ge("age", 18).or().eq("gender", "F")));
     * }</pre>
     * 追加的 OR 务必包在 {@code .and(w -> ...)} 嵌套括号内，防止击穿其他条件。
     *
     * @param query 查询对象
     * @param <Q>   查询对象类型
     * @return 构建好的 QueryWrapper，query 为 null 时返回 null
     */
    default <Q> QueryWrapper<T> getWrapper(Q query) {
        return queryResolver().resolve(query);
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
    @SuppressWarnings("unchecked")
    boolean saveIdempotency(T entity, IdempotencyRule<T>... rules);

    /**
     * 幂等批量保存：在分布式锁内执行唯一性检查，通过后再执行 {@code super.saveBatch(entities)}。
     *
     * @param entities 待批量保存的实体集合
     * @param rules    幂等规则（可变参数）
     * @return 保存成功返回 true
     * @throws com.dahaoshen.mybatismax.exception.IdempotencyException 唯一性检查失败
     * @throws IllegalStateException                                    未注入 DistributedLock 时
     */
    @SuppressWarnings("unchecked")
    boolean saveBatchIdempotency(Collection<T> entities, IdempotencyRule<T>... rules);

    /**
     * 幂等按 ID 更新：在分布式锁内执行唯一性检查，通过后再执行 {@code super.updateById(entity)}。
     *
     * @param entity 待更新实体（含 ID 字段）
     * @param rules  幂等规则（可变参数）
     * @return 更新成功返回 true
     * @throws com.dahaoshen.mybatismax.exception.IdempotencyException 唯一性检查失败
     * @throws IllegalStateException                                    未注入 DistributedLock 时
     */
    @SuppressWarnings("unchecked")
    boolean updateByIdIdempotency(T entity, IdempotencyRule<T>... rules);

    /**
     * 幂等批量按 ID 更新：在分布式锁内执行唯一性检查，通过后再执行 {@code super.updateBatchById(entities)}。
     *
     * @param entities 待批量更新的实体集合
     * @param rules    幂等规则（可变参数）
     * @return 更新成功返回 true
     * @throws com.dahaoshen.mybatismax.exception.IdempotencyException 唯一性检查失败
     * @throws IllegalStateException                                    未注入 DistributedLock 时
     */
    @SuppressWarnings("unchecked")
    boolean updateBatchByIdIdempotency(Collection<T> entities, IdempotencyRule<T>... rules);

    /**
     * 幂等保存或更新：在分布式锁内执行唯一性检查，通过后再执行 {@code super.saveOrUpdate(entity)}。
     *
     * @param entity 待保存或更新的实体
     * @param rules  幂等规则（可变参数）
     * @return 成功返回 true
     * @throws com.dahaoshen.mybatismax.exception.IdempotencyException 唯一性检查失败
     * @throws IllegalStateException                                    未注入 DistributedLock 时
     */
    @SuppressWarnings("unchecked")
    boolean saveOrUpdateIdempotency(T entity, IdempotencyRule<T>... rules);

    /**
     * 幂等批量保存或更新：在分布式锁内执行唯一性检查，通过后再执行 {@code super.saveOrUpdateBatch(entities)}。
     *
     * @param entities 待批量保存或更新的实体集合
     * @param rules    幂等规则（可变参数）
     * @return 成功返回 true
     * @throws com.dahaoshen.mybatismax.exception.IdempotencyException 唯一性检查失败
     * @throws IllegalStateException                                    未注入 DistributedLock 时
     */
    @SuppressWarnings("unchecked")
    boolean saveOrUpdateBatchIdempotency(Collection<T> entities, IdempotencyRule<T>... rules);
}
