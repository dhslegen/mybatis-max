package com.dahaoshen.mybatismax.idempotency;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.Data;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IdempotencyRuleTest {

    @Data
    @TableName("sys_user")
    static class User {
        @TableField("user_name")
        private String username;
        @TableField("phone")
        private String phone;
    }

    @Test
    void of以SFunction反解列名并构建相等条件() {
        IdempotencyRule<User> rule = IdempotencyRule.of(User::getUsername, "alice").message("用户名已占用");
        QueryWrapper<User> w = rule.toQueryWrapper();
        assertThat(w.getCustomSqlSegment().toLowerCase()).contains("user_name");
        assertThat(rule.getMessage()).isEqualTo("用户名已占用");
        assertThat(rule.isEnabled()).isTrue();
        assertThat(rule.lockKey("User")).contains("user_name").contains("alice");
    }

    @Test
    void when为false时规则禁用() {
        IdempotencyRule<User> rule = IdempotencyRule.of(User::getPhone, "139").when(false);
        assertThat(rule.isEnabled()).isFalse();
    }

    @Test
    void of字符串列名重载() {
        IdempotencyRule<User> rule = IdempotencyRule.of("user_name", "bob");
        assertThat(rule.toQueryWrapper().getCustomSqlSegment().toLowerCase()).contains("user_name");
    }
}
