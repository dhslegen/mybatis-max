package com.dahaoshen.mybatismax.idempotency;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.Data;
import org.junit.jupiter.api.Test;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class IdempotencyRuleTest {

    @Data
    @TableName("sys_user")
    static class User {
        @TableField("user_name")
        private String username;
        @TableField("phone")
        private String phone;
        /** 无 @TableField，用于测试 camelToUnderscore fallback */
        private String nickName;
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
    void lockKey含IDEMPOTENCY前缀() {
        IdempotencyRule<User> rule = IdempotencyRule.of(User::getPhone, "139");
        assertThat(rule.lockKey("User")).startsWith("IDEMPOTENCY:");
        assertThat(rule.lockKey("User")).isEqualTo("IDEMPOTENCY:User:phone:139");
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

    @Test
    void of_Consumer重载_toQueryWrapper含自定义条件() {
        Consumer<QueryWrapper<User>> cond = w -> w.eq("status", "A").eq("type", "B");
        IdempotencyRule<User> rule = IdempotencyRule.of(cond);
        String sql = rule.toQueryWrapper().getCustomSqlSegment().toLowerCase();
        assertThat(sql).contains("status");
        assertThat(sql).contains("type");
    }

    @Test
    void of_Consumer带lockDesc_lockKey含该lockDesc() {
        Consumer<QueryWrapper<User>> cond = w -> w.eq("status", "A").eq("type", "B");
        IdempotencyRule<User> rule = IdempotencyRule.of(cond, "status_type");
        assertThat(rule.lockKey("User")).startsWith("IDEMPOTENCY:");
        assertThat(rule.lockKey("User")).contains("status_type");
    }

    @Test
    void 默认消息含列名与值() {
        IdempotencyRule<User> rule = IdempotencyRule.of(User::getUsername, "charlie");
        // 未调用 message()，默认格式为 "数据已存在: {列名}={值}"
        String msg = rule.getMessage();
        assertThat(msg).contains("user_name");
        assertThat(msg).contains("charlie");
    }

    @Test
    void 无TableField字段camelToUnderscore_fallback() {
        // nickName 字段没有 @TableField，应 fallback 为 nick_name
        IdempotencyRule<User> rule = IdempotencyRule.of(User::getNickName, "x");
        String sql = rule.toQueryWrapper().getCustomSqlSegment().toLowerCase();
        assertThat(sql).contains("nick_name");
        assertThat(rule.lockKey("User")).contains("nick_name");
    }
}
