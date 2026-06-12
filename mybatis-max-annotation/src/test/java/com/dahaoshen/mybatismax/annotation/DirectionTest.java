package com.dahaoshen.mybatismax.annotation;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DirectionTest {

    @Priority(5)
    private String sortedField;

    @Priority
    private String defaultPriorityField;

    @Test
    void Direction含ASC与DESC() {
        assertThat(Direction.values()).contains(Direction.ASC, Direction.DESC);
    }

    @Test
    void Priority注解可读取value() throws Exception {
        Field f = DirectionTest.class.getDeclaredField("sortedField");
        assertThat(f.getAnnotation(Priority.class).value()).isEqualTo(5);
    }

    @Test
    void isAscending_ASC返回true() {
        assertThat(Direction.ASC.isAscending()).isTrue();
        assertThat(Direction.DESC.isAscending()).isFalse();
    }

    @Test
    void isDescending_DESC返回true() {
        assertThat(Direction.DESC.isDescending()).isTrue();
        assertThat(Direction.ASC.isDescending()).isFalse();
    }

    @Test
    void fromString_大小写不敏感解析() {
        assertThat(Direction.fromString("asc")).isEqualTo(Direction.ASC);
        assertThat(Direction.fromString("ASC")).isEqualTo(Direction.ASC);
        assertThat(Direction.fromString("desc")).isEqualTo(Direction.DESC);
        assertThat(Direction.fromString("DESC")).isEqualTo(Direction.DESC);
    }

    @Test
    void fromString_无效值抛出IllegalArgumentException() {
        assertThatThrownBy(() -> Direction.fromString("invalid"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("invalid");
    }

    @Test
    void fromString_null抛出IllegalArgumentException() {
        assertThatThrownBy(() -> Direction.fromString(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("null");
    }

    @Test
    void Priority默认值为IntegerMAX_VALUE() throws Exception {
        Field f = DirectionTest.class.getDeclaredField("defaultPriorityField");
        assertThat(f.getAnnotation(Priority.class).value()).isEqualTo(Integer.MAX_VALUE);
    }
}
