package com.dahaoshen.mybatismax.handler;

import org.apache.ibatis.type.JdbcType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.postgresql.util.PGobject;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link JsonbTypeHandler} 单元测试。
 *
 * <p>通过 mock JDBC 对象验证 {@code setNonNullParameter} 是否正确封装 {@link PGobject}，
 * 以及父类 {@link com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler}
 * 提供的 JSON 反序列化能力是否正常。</p>
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
@DisplayName("JsonbTypeHandler 单元测试")
class JsonbTypeHandlerTest {

    private JsonbTypeHandler handler;

    @BeforeEach
    void setUp() {
        // 使用 Map.class 作为通用类型（@MappedTypes(Object.class) 也支持）
        handler = new JsonbTypeHandler(Map.class);
    }

    @Test
    @DisplayName("实例化测试：单参数构造器（标准 MyBatis 反射路径）")
    void testInstantiationWithSingleArg() {
        JsonbTypeHandler h = new JsonbTypeHandler(Object.class);
        assertThat(h).isNotNull();
    }

    @Test
    @DisplayName("实例化测试：双参数构造器（MBP 3.5.6+ 泛型路径）")
    void testInstantiationWithFieldArg() throws NoSuchFieldException {
        // 任意 Field 即可，仅验证构造器不抛异常
        java.lang.reflect.Field field = SampleEntity.class.getDeclaredField("data");
        JsonbTypeHandler h = new JsonbTypeHandler(Map.class, field);
        assertThat(h).isNotNull();
    }

    @Test
    @DisplayName("setNonNullParameter：应将对象序列化为 JSON 并包装为 type=jsonb 的 PGobject")
    void testSetNonNullParameter_wrapsPGobjectWithJsonbType() throws SQLException {
        // 准备
        PreparedStatement ps = Mockito.mock(PreparedStatement.class);
        Map<String, Object> param = new HashMap<String, Object>();
        param.put("key", "value");

        // 执行
        handler.setNonNullParameter(ps, 1, param, JdbcType.OTHER);

        // 验证：setObject 被调用一次，且传入 PGobject
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(ps).setObject(eq(1), captor.capture());

        Object captured = captor.getValue();
        assertThat(captured).isInstanceOf(PGobject.class);

        PGobject pgObject = (PGobject) captured;
        assertThat(pgObject.getType()).isEqualTo("jsonb");
        // JSON 内容包含 key-value
        assertThat(pgObject.getValue()).contains("key").contains("value");
    }

    @Test
    @DisplayName("setNonNullParameter：ps 为 null 时不应抛出异常")
    void testSetNonNullParameter_nullPsIsIgnored() {
        // ps=null 时不应抛出异常（防御性处理）
        Map<String, Object> dummyParam = new HashMap<String, Object>();
        dummyParam.put("a", 1);
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() ->
                handler.setNonNullParameter(null, 1, dummyParam, JdbcType.OTHER)
        );
    }

    @Test
    @DisplayName("getNullableResult（列名）：应从 ResultSet 读取 JSON 字符串并反序列化为 Map")
    void testGetNullableResult_byColumnName_deserializesJson() throws SQLException {
        ResultSet rs = Mockito.mock(ResultSet.class);
        when(rs.getString("data")).thenReturn("{\"hello\":\"world\"}");

        Object result = handler.getNullableResult(rs, "data");

        assertThat(result).isNotNull();
        // 父类 JacksonTypeHandler 将 JSON 反序列化为 Map（type=Map.class）
        assertThat(result).isInstanceOf(Map.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) result;
        assertThat(map).containsEntry("hello", "world");
    }

    @Test
    @DisplayName("getNullableResult（列名）：JSON 为 null 时应返回 null")
    void testGetNullableResult_byColumnName_nullJson() throws SQLException {
        ResultSet rs = Mockito.mock(ResultSet.class);
        when(rs.getString("data")).thenReturn(null);

        Object result = handler.getNullableResult(rs, "data");

        assertThat(result).isNull();
    }

    @Test
    @DisplayName("getNullableResult（列索引）：应从 ResultSet 读取 JSON 字符串并反序列化")
    void testGetNullableResult_byColumnIndex_deserializesJson() throws SQLException {
        ResultSet rs = Mockito.mock(ResultSet.class);
        when(rs.getString(1)).thenReturn("{\"num\":42}");

        Object result = handler.getNullableResult(rs, 1);

        assertThat(result).isNotNull();
        assertThat(result).isInstanceOf(Map.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) result;
        assertThat(map).containsKey("num");
    }

    // ---- 测试用辅助内部类 ----

    /**
     * 仅用于反射获取 Field 对象的测试辅助实体，不参与业务逻辑。
     */
    static class SampleEntity {
        Map<String, Object> data;
    }
}
