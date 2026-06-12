package com.dahaoshen.mybatismax.handler;

import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;
import org.postgresql.util.PGobject;

import java.lang.reflect.Field;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/**
 * PostgreSQL jsonb 列专用 TypeHandler。
 *
 * <p>继承 MBP 的 {@link JacksonTypeHandler}，复用其 Jackson 序列化/反序列化能力，
 * 并在写入时将 JSON 字符串封装为 {@link PGobject}（类型 {@code jsonb}），
 * 以满足 PostgreSQL JDBC 驱动对 jsonb 列的写入要求。</p>
 *
 * <h3>使用方式</h3>
 * <pre>{@code
 * @TableField(typeHandler = JsonbTypeHandler.class)
 * private Map<String, Object> metadata;
 * }</pre>
 *
 * <h3>依赖说明</h3>
 * <ul>
 *   <li>运行时需要 {@code org.postgresql:postgresql}（JDBC 驱动）</li>
 *   <li>运行时需要 {@code com.fasterxml.jackson.core:jackson-databind}</li>
 *   <li>mybatis-plus-extension 需在运行时 classpath 上</li>
 * </ul>
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
@MappedTypes({Object.class})
public class JsonbTypeHandler extends JacksonTypeHandler {

    /**
     * 标准构造器，MyBatis 反射实例化时使用。
     *
     * @param type 映射的 Java 类型
     */
    public JsonbTypeHandler(Class<?> type) {
        super(type);
    }

    /**
     * 泛型感知构造器，MBP 3.5.6+ 支持泛型字段时使用。
     *
     * @param type  映射的 Java 类型
     * @param field 对应的实体字段，用于泛型类型解析
     */
    public JsonbTypeHandler(Class<?> type, Field field) {
        super(type, field);
    }

    /**
     * 将非空参数序列化为 JSON 并包装成 {@link PGobject}（类型 {@code jsonb}）后写入 PreparedStatement。
     *
     * @param ps        预编译语句
     * @param i         参数索引（从 1 开始）
     * @param parameter 待写入的 Java 对象
     * @param jdbcType  JDBC 类型（通常为 {@link JdbcType#OTHER}）
     * @throws SQLException 写入失败时抛出
     */
    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, Object parameter, JdbcType jdbcType)
            throws SQLException {
        if (ps != null) {
            PGobject jsonObject = new PGobject();
            jsonObject.setType("jsonb");
            jsonObject.setValue(toJson(parameter));
            ps.setObject(i, jsonObject);
        }
    }
}
