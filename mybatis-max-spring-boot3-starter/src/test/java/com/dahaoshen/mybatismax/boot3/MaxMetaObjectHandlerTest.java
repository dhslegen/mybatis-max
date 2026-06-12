package com.dahaoshen.mybatismax.boot3;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MaxMetaObjectHandler 类型转换分支单元测试。
 * <p>
 * 重点验证修复点：{@code handleLocalDateTimeType} 新增的 LocalDate 分支
 * （字段声明为 LocalDate 时，LocalDateTime 填充值应转换为 LocalDate）。
 * 私有方法通过反射直接调用，避免构造完整 MetaObject 的开销。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
class MaxMetaObjectHandlerTest {

    private MaxMetaObjectHandler newHandler() {
        return new MaxMetaObjectHandler(new MybatisMaxProperties(), null);
    }

    private Object invokeHandleLocalDateTime(Class<?> fieldType, LocalDateTime value) throws Exception {
        Method m = MaxMetaObjectHandler.class.getDeclaredMethod(
                "handleLocalDateTimeType", Class.class, LocalDateTime.class);
        m.setAccessible(true);
        return m.invoke(newHandler(), fieldType, value);
    }

    @Test
    void LocalDateTime填充到LocalDate字段应转换为LocalDate() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 6, 12, 15, 30, 0);
        Object result = invokeHandleLocalDateTime(LocalDate.class, now);
        assertThat(result).isInstanceOf(LocalDate.class);
        assertThat(result).isEqualTo(LocalDate.of(2026, 6, 12));
    }

    @Test
    void LocalDateTime填充到Date字段应转换为Date() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 6, 12, 15, 30, 0);
        Object result = invokeHandleLocalDateTime(Date.class, now);
        assertThat(result).isInstanceOf(Date.class);
    }

    @Test
    void LocalDateTime填充到LocalDateTime字段应保持原值() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 6, 12, 15, 30, 0);
        Object result = invokeHandleLocalDateTime(LocalDateTime.class, now);
        assertThat(result).isEqualTo(now);
    }
}
