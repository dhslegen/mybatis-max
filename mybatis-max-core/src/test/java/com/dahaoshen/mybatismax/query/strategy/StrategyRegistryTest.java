package com.dahaoshen.mybatismax.query.strategy;

import org.junit.jupiter.api.Test;
import java.util.Collections;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class StrategyRegistryTest {

    @Test
    void 内置策略按order排序且notLike先于like() {
        StrategyRegistry reg = StrategyRegistry.withBuiltins(Collections.emptySet());
        List<ConditionStrategy> all = reg.strategies();
        int idxNotLike = indexOfKey(all, "notLike");
        int idxLike = indexOfKey(all, "like");
        assertThat(idxNotLike).isLessThan(idxLike);
    }

    @Test
    void 选中策略_like匹配nameLike() {
        StrategyRegistry reg = StrategyRegistry.withBuiltins(Collections.emptySet());
        ConditionStrategy s = reg.firstMatch("nameLike", "x");
        assertThat(s.key()).isEqualTo("like");
    }

    @Test
    void 范围start匹配dateStart() {
        StrategyRegistry reg = StrategyRegistry.withBuiltins(Collections.emptySet());
        assertThat(reg.firstMatch("dateStart", "v").key()).isEqualTo("rangeStart");
    }

    @Test
    void 禁用策略后不再匹配() {
        StrategyRegistry reg = StrategyRegistry.withBuiltins(java.util.Collections.singleton("like"));
        ConditionStrategy s = reg.firstMatch("nameLike", "x");
        // like 被禁用后，nameLike 不再被 like 命中（可能落到默认相等，由 builder 处理）
        assertThat(s == null || !"like".equals(s.key())).isTrue();
    }

    private int indexOfKey(List<ConditionStrategy> list, String key) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).key().equals(key)) return i;
        }
        return -1;
    }
}
