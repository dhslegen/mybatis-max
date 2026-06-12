package com.dahaoshen.mybatismax.boot3;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.reflection.MetaObject;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

/**
 * MyBatis-Plus 自动填充处理器。
 * <p>
 * 移植自 wanji-ai 的 DefaultMetaObjectHandler，去除对 Hutool 和 CurrentUserUtils 的依赖。
 * 用户字段通过 {@link MaxAuditorProvider} SPI 获取，未配置时跳过用户字段填充。
 * 时间字段支持 Date/LocalDateTime/LocalDate 互转，用户字段支持 Integer/Long 等数值类型互转。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
@Slf4j
public class MaxMetaObjectHandler implements MetaObjectHandler {

    private final MybatisMaxProperties.AutoFillConfig autoFillConfig;
    private final MaxAuditorProvider auditorProvider;

    /**
     * 构造自动填充处理器。
     *
     * @param properties     mybatis-max 配置属性
     * @param auditorProvider 审计用户提供者，null 时跳过用户字段填充
     */
    public MaxMetaObjectHandler(MybatisMaxProperties properties, MaxAuditorProvider auditorProvider) {
        this.autoFillConfig = properties.getAutoFill();
        this.auditorProvider = auditorProvider;
    }

    /**
     * 是否开启插入填充。
     */
    @Override
    public boolean openInsertFill(MappedStatement mappedStatement) {
        return autoFillConfig.isEnableInsertFill();
    }

    /**
     * 是否开启更新填充。
     */
    @Override
    public boolean openUpdateFill(MappedStatement mappedStatement) {
        return autoFillConfig.isEnableUpdateFill();
    }

    /**
     * 插入填充：自动填充创建时间、更新时间、创建人、修改人。
     */
    @Override
    public void insertFill(MetaObject metaObject) {
        if (log.isDebugEnabled()) {
            log.debug("开始执行插入的自动填充: {}", metaObject);
        }
        Date date = new Date();
        // 创建时间
        fillFields(metaObject, autoFillConfig.getCreateTimeField(), date);
        // 更新时间
        fillFields(metaObject, autoFillConfig.getUpdateTimeField(), date);
        // 创建人（需要 auditorProvider）
        Object currentUser = getCurrentUser();
        if (currentUser != null) {
            fillFields(metaObject, autoFillConfig.getCreateUserField(), currentUser);
            fillFields(metaObject, autoFillConfig.getUpdateUserField(), currentUser);
        }
    }

    /**
     * 更新填充：自动填充更新时间和修改人。
     */
    @Override
    public void updateFill(MetaObject metaObject) {
        if (log.isDebugEnabled()) {
            log.debug("开始执行更新的自动填充: {}", metaObject);
        }
        Date date = new Date();
        // 更新时间
        fillFields(metaObject, autoFillConfig.getUpdateTimeField(), date);
        // 修改人（需要 auditorProvider）
        Object currentUser = getCurrentUser();
        if (currentUser != null) {
            fillFields(metaObject, autoFillConfig.getUpdateUserField(), currentUser);
        }
    }

    /**
     * 获取当前用户标识。无 auditorProvider 或返回 null 时跳过用户字段填充。
     *
     * @return 当前用户标识，或 null
     */
    private Object getCurrentUser() {
        if (auditorProvider == null) {
            return null;
        }
        try {
            return auditorProvider.currentAuditor();
        } catch (Exception e) {
            log.warn("获取当前用户失败，跳过用户字段填充: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 填充多个字段（逗号分隔），自动转换值类型以匹配字段声明类型。
     *
     * @param metaObject 元对象
     * @param fieldNames 逗号分隔的字段名
     * @param value      填充值
     */
    private void fillFields(MetaObject metaObject, String fieldNames, Object value) {
        if (fieldNames == null || fieldNames.trim().isEmpty()) {
            return;
        }
        String[] fields = fieldNames.split(",");
        for (String field : fields) {
            String trimmed = field.trim();
            if (!trimmed.isEmpty()) {
                Object convertedValue = convertValueIfNeeded(metaObject, trimmed, value);
                fillStrategy(metaObject, trimmed, convertedValue);
            }
        }
    }

    /**
     * 按字段实际类型转换填充值，支持 Number 类型互转和时间类型互转（Date/LocalDateTime/LocalDate）。
     *
     * @param metaObject 元对象
     * @param fieldName  字段名
     * @param value      原始值
     * @return 转换后的值，字段不存在或 value 为 null 时返回 null
     */
    private Object convertValueIfNeeded(MetaObject metaObject, String fieldName, Object value) {
        if (!metaObject.hasSetter(fieldName) || value == null) {
            return null;
        }

        Class<?> fieldType = metaObject.getSetterType(fieldName);

        if (value instanceof Number) {
            return handleNumberType(fieldType, (Number) value);
        } else if (value instanceof Date) {
            return handleDateType(fieldType, (Date) value);
        } else if (value instanceof LocalDateTime) {
            return handleLocalDateTimeType(fieldType, (LocalDateTime) value);
        }

        return value;
    }

    private Object handleNumberType(Class<?> fieldType, Number numberValue) {
        if (fieldType.equals(Integer.class) || fieldType.equals(int.class)) {
            return numberValue.intValue();
        } else if (fieldType.equals(Long.class) || fieldType.equals(long.class)) {
            return numberValue.longValue();
        } else if (fieldType.equals(Float.class) || fieldType.equals(float.class)) {
            return numberValue.floatValue();
        } else if (fieldType.equals(Double.class) || fieldType.equals(double.class)) {
            return numberValue.doubleValue();
        } else if (fieldType.equals(Byte.class) || fieldType.equals(byte.class)) {
            return numberValue.byteValue();
        } else if (fieldType.equals(Short.class) || fieldType.equals(short.class)) {
            return numberValue.shortValue();
        } else if (fieldType.equals(BigDecimal.class)) {
            return new BigDecimal(numberValue.toString());
        } else if (fieldType.equals(BigInteger.class)) {
            return BigInteger.valueOf(numberValue.longValue());
        }
        return numberValue;
    }

    private Object handleDateType(Class<?> fieldType, Date dateValue) {
        if (fieldType.equals(LocalDateTime.class)) {
            return dateValue.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
        } else if (fieldType.equals(LocalDate.class)) {
            return dateValue.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        }
        return dateValue;
    }

    private Object handleLocalDateTimeType(Class<?> fieldType, LocalDateTime localDateTimeValue) {
        if (fieldType.equals(Date.class)) {
            return Date.from(localDateTimeValue.atZone(ZoneId.systemDefault()).toInstant());
        } else if (fieldType.equals(LocalDate.class)) {
            return localDateTimeValue.toLocalDate();
        }
        return localDateTimeValue;
    }
}
