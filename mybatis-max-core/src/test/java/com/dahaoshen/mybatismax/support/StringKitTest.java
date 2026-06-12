package com.dahaoshen.mybatismax.support;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class StringKitTest {
    @Test
    void isBlank() {
        assertThat(StringKit.isBlank(null)).isTrue();
        assertThat(StringKit.isBlank("  ")).isTrue();
        assertThat(StringKit.isBlank("a")).isFalse();
    }
    @Test
    void isNotBlank() {
        assertThat(StringKit.isNotBlank("a")).isTrue();
        assertThat(StringKit.isNotBlank(" ")).isFalse();
    }
    @Test
    void camelToUnderscore() {
        assertThat(StringKit.camelToUnderscore("userName")).isEqualTo("user_name");
        assertThat(StringKit.camelToUnderscore("clientId")).isEqualTo("client_id");
        assertThat(StringKit.camelToUnderscore("name")).isEqualTo("name");
        assertThat(StringKit.camelToUnderscore("createTime2000")).isEqualTo("create_time2000");
        // 边界用例
        assertThat(StringKit.camelToUnderscore(null)).isNull();
        assertThat(StringKit.camelToUnderscore("")).isEqualTo("");
        assertThat(StringKit.camelToUnderscore("UserName")).isEqualTo("user_name");
        assertThat(StringKit.camelToUnderscore("userID")).isEqualTo("user_i_d");
    }
}
