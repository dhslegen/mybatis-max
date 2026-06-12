package com.dahaoshen.mybatismax.query.strategy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * 条件策略注册中心：持有按 {@link ConditionStrategy#order()} 升序排列的策略列表，
 * 提供 {@link #firstMatch(String, Object)} 快速匹配入口。
 *
 * <p>使用示例：
 * <pre>{@code
 * StrategyRegistry registry = StrategyRegistry.withBuiltins(Collections.emptySet());
 * ConditionStrategy strategy = registry.firstMatch("nameLike", "john");
 * }</pre>
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
public final class StrategyRegistry {

    /** 所有策略，按 order 升序 */
    private final List<ConditionStrategy> strategies;

    private StrategyRegistry(List<ConditionStrategy> strategies) {
        this.strategies = Collections.unmodifiableList(new ArrayList<>(strategies));
    }

    /**
     * 创建包含 13 个内置策略的注册中心，按 disabledKeys 过滤掉指定 key 的策略。
     *
     * @param disabledKeys 需禁用的策略 key 集合（空集合表示全部启用）
     * @return 新的 StrategyRegistry 实例
     */
    public static StrategyRegistry withBuiltins(Set<String> disabledKeys) {
        List<ConditionStrategy> all = new ArrayList<>(Arrays.asList(
                new BuiltinStrategies.ExclusiveRangeStartStrategy(),
                new BuiltinStrategies.ExclusiveRangeEndStrategy(),
                new BuiltinStrategies.FulltextStrategy(),
                new BuiltinStrategies.JsonContainsStrategy(),
                new BuiltinStrategies.FindInSetStrategy(),
                new BuiltinStrategies.DecryptStrategy(),
                new BuiltinStrategies.NotLikeStrategy(),
                new BuiltinStrategies.PrefixStrategy(),
                new BuiltinStrategies.SuffixStrategy(),
                new BuiltinStrategies.LikeStrategy(),
                new BuiltinStrategies.RangeStartStrategy(),
                new BuiltinStrategies.RangeEndStrategy(),
                new BuiltinStrategies.NotStrategy()
        ));

        // 过滤禁用的策略
        if (disabledKeys != null && !disabledKeys.isEmpty()) {
            List<ConditionStrategy> filtered = new ArrayList<>();
            for (ConditionStrategy s : all) {
                if (!disabledKeys.contains(s.key())) {
                    filtered.add(s);
                }
            }
            all = filtered;
        }

        // 按 order 升序排序
        all.sort((a, b) -> Integer.compare(a.order(), b.order()));

        return new StrategyRegistry(all);
    }

    /**
     * 追加自定义策略并重新排序。
     * 此方法返回新的 StrategyRegistry 实例（不可变设计）。
     *
     * @param custom 自定义条件策略
     * @return 包含新策略的 StrategyRegistry 实例
     */
    public StrategyRegistry add(ConditionStrategy custom) {
        List<ConditionStrategy> newList = new ArrayList<>(this.strategies);
        newList.add(custom);
        newList.sort((a, b) -> Integer.compare(a.order(), b.order()));
        return new StrategyRegistry(newList);
    }

    /**
     * 返回按 order 升序排列的所有策略列表（不可变）。
     *
     * @return 策略列表
     */
    public List<ConditionStrategy> strategies() {
        return strategies;
    }

    /**
     * 按 order 升序遍历，返回首个 {@link ConditionStrategy#supports(String, Object)} 为 true 的策略；
     * 全部不命中时返回 null（调用方应降级为默认 eq 条件）。
     *
     * @param propertyName Query 对象的属性名
     * @param value        属性值
     * @return 命中策略，或 null
     */
    public ConditionStrategy firstMatch(String propertyName, Object value) {
        for (ConditionStrategy strategy : strategies) {
            if (strategy.supports(propertyName, value)) {
                return strategy;
            }
        }
        return null;
    }
}
