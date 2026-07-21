package com.dahaoshen.mybatismax.query;

import com.baomidou.mybatisplus.annotation.TableField;
import com.dahaoshen.mybatismax.annotation.AnyColumns;
import com.dahaoshen.mybatismax.annotation.Direction;
import com.dahaoshen.mybatismax.support.StringKit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.beans.BeanInfo;
import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 某 Query 类的列元数据（值对象）+ 进程级静态缓存工厂。
 *
 * <p>缓存带 {@link TableField} 注解的字段（精确列名），以及当 {@code camelToUnderscore=true}
 * 时无 {@link TableField} 注解的普通标量字段（推导列名）。映射关系不可变，按
 * {@code camelToUnderscore=true/false} 分别缓存，互不污染。
 *
 * <p>推导列约定：
 * <ul>
 *   <li>仅当字段<b>无</b> {@link TableField} 且 {@code camelToUnderscore=true} 时生效</li>
 *   <li>列名 = {@link StringKit#camelToUnderscore(String)} 转换属性名</li>
 *   <li>推导列一律按普通相等（eq）处理，<b>不触发命名约定策略</b></li>
 *   <li>Direction 与 Collection 类型无 @TableField 时跳过（输出 debug 日志）</li>
 * </ul>
 *
 * <p>注意：带命名约定后缀（nameLike / ageStart 等）的字段若想触发策略，仍须显式标注 @TableField。
 *
 * <p>@AnyColumns 字段：解析为「一值多列 OR 组」，列数组缓存于独立映射，
 * 非法组合（与 @TableField 共存 / Direction 类型 / 否定策略命名 / 空列数组）解析期抛异常。
 *
 * @author zhaowenhao
 * @see StringKit#camelToUnderscore(String)
 * @since 2026-06-15
 */
public final class QueryColumnMetadata {

    private static final Logger log = LoggerFactory.getLogger(QueryColumnMetadata.class);

    /**
     * 空数组常量
     */
    private static final PropertyDescriptor[] EMPTY_PD_ARRAY = {};

    /**
     * 列元数据缓存：(类) → QueryColumnMetadata，静态共享（映射关系不可变）。
     * camelToUnderscore=true / false 分别使用独立缓存，避免同 JVM 中不同配置互相污染。
     */
    private static final ConcurrentHashMap<Class<?>, QueryColumnMetadata> CACHE_CAMEL =
            new ConcurrentHashMap<>(128);
    private static final ConcurrentHashMap<Class<?>, QueryColumnMetadata> CACHE_NO_CAMEL =
            new ConcurrentHashMap<>(128);

    /**
     * PD → column 映射；PD 用 name 标识（含 @TableField 字段 + 推导列字段）
     */
    private final Map<String, String> nameToColumnMap;
    /**
     * 推导列字段名集合（无 @TableField、由驼峰推导列名的普通字段）
     */
    private final Set<String> derivedColumnNames;
    /**
     * PD 数组（含 @TableField 字段 + 推导列字段）
     */
    private final PropertyDescriptor[] descriptors;

    /**
     * @AnyColumns 字段名 → 列名数组映射（一值多列 OR 组）
     */
    private final Map<String, String[]> anyColumnsMap;

    /**
     * 否定策略命名检测：属性名以 not / notLike / notMatches / notMatch 开头或结尾（CASE_INSENSITIVE）。
     * 与 NotStrategy / NotLikeStrategy / NOT_COLLECTION_PATTERN 的首尾匹配语义对齐。
     */
    private static final Pattern NEGATION_PATTERN = Pattern.compile(
            "(.+(not)(like|matches|match)?)|((not)(like|matches|match)?.+)",
            Pattern.CASE_INSENSITIVE);

    /**
     * 获取或创建类的列元数据（带缓存）。
     * camelToUnderscore=true 和 false 分别使用独立缓存，互不污染。
     *
     * @param clazz             查询对象类型
     * @param camelToUnderscore 是否将无注解字段的驼峰名推导为下划线列名
     * @return 列元数据
     */
    public static QueryColumnMetadata of(Class<?> clazz, boolean camelToUnderscore) {
        ConcurrentHashMap<Class<?>, QueryColumnMetadata> cache =
                camelToUnderscore ? CACHE_CAMEL : CACHE_NO_CAMEL;
        QueryColumnMetadata result = cache.get(clazz);
        if (result != null) {
            return result;
        }
        QueryColumnMetadata created = new QueryColumnMetadata(clazz, camelToUnderscore);
        QueryColumnMetadata existing = cache.putIfAbsent(clazz, created);
        return (existing != null) ? existing : created;
    }

    /**
     * 构造列元数据。
     *
     * @param clazz             查询对象类型
     * @param camelToUnderscore 是否将无注解字段的驼峰名推导为下划线列名
     */
    private QueryColumnMetadata(Class<?> clazz, boolean camelToUnderscore) {
        Map<String, String> map = new HashMap<>();
        Set<String> derived = new HashSet<>();
        Map<String, String[]> anyMap = new HashMap<>();

        // 通过 java.beans 获取所有 PropertyDescriptor
        PropertyDescriptor[] allPds;
        try {
            BeanInfo beanInfo = Introspector.getBeanInfo(clazz, Object.class);
            allPds = beanInfo.getPropertyDescriptors();
        } catch (IntrospectionException e) {
            log.warn("获取 {} 的 BeanInfo 失败: {}", clazz.getName(), e.getMessage());
            allPds = EMPTY_PD_ARRAY;
        }

        List<PropertyDescriptor> pdList = new ArrayList<>();
        for (PropertyDescriptor pd : allPds) {
            String fieldName = pd.getName();
            Field field = findField(clazz, fieldName);
            if (field == null) {
                continue;
            }
            AnyColumns anyColumns = field.getAnnotation(AnyColumns.class);
            if (anyColumns != null) {
                // @AnyColumns → 一值多列 OR 组，fail-fast 校验非法组合
                validateAnyColumns(clazz, field, anyColumns);
                anyMap.put(fieldName, anyColumns.value());
                pdList.add(pd);
            } else if (field.isAnnotationPresent(TableField.class)) {
                // 有 @TableField → 使用注解指定的列名，走完整策略逻辑
                String column = field.getAnnotation(TableField.class).value();
                map.put(fieldName, column);
                pdList.add(pd);
            } else if (camelToUnderscore) {
                // 无 @TableField + camelToUnderscore=true → 推导列名
                Class<?> fieldType = field.getType();
                if (Direction.class.isAssignableFrom(fieldType)) {
                    log.debug("字段 {}.{} 为 Direction 类型且无 @TableField，跳过（推导列不支持排序）",
                            clazz.getSimpleName(), fieldName);
                    continue;
                }
                if (Collection.class.isAssignableFrom(fieldType)) {
                    log.debug("字段 {}.{} 为 Collection 类型且无 @TableField，跳过（推导列不支持集合）",
                            clazz.getSimpleName(), fieldName);
                    continue;
                }
                String derivedColumn = StringKit.camelToUnderscore(fieldName);
                map.put(fieldName, derivedColumn);
                derived.add(fieldName);
                pdList.add(pd);
            }
        }

        this.nameToColumnMap = map;
        this.derivedColumnNames = derived;
        this.descriptors = pdList.toArray(EMPTY_PD_ARRAY);
        this.anyColumnsMap = anyMap;
    }

    /**
     * 获取 PropertyDescriptor 对应的列名。
     * 有 @TableField 时返回注解列名，推导列时返回驼峰转下划线结果，其他情况返回 null。
     *
     * @param pd PropertyDescriptor
     * @return 列名或 null
     */
    public String getColumn(PropertyDescriptor pd) {
        return nameToColumnMap.get(pd.getName());
    }

    /**
     * 判断字段是否为推导列（无 @TableField，列名由驼峰自动推导）。
     * 推导列只走 eq 条件，不触发命名约定策略。
     *
     * @param pd PropertyDescriptor
     * @return 是否为推导列
     */
    public boolean isDerived(PropertyDescriptor pd) {
        return derivedColumnNames.contains(pd.getName());
    }

    /**
     * 获取所有参与查询的 PropertyDescriptor 数组（含 @TableField 字段与推导列字段）。
     *
     * @return PropertyDescriptor 数组
     */
    public PropertyDescriptor[] getPropertyDescriptors() {
        return Arrays.copyOf(descriptors, descriptors.length);
    }

    /**
     * 获取 @AnyColumns 字段的列名数组；非 @AnyColumns 字段返回 null。
     *
     * @param pd PropertyDescriptor
     * @return 列名数组副本，或 null
     */
    public String[] getAnyColumns(PropertyDescriptor pd) {
        String[] cols = anyColumnsMap.get(pd.getName());
        return (cols != null) ? Arrays.copyOf(cols, cols.length) : null;
    }

    /**
     * @AnyColumns 非法组合 fail-fast 校验（元数据解析期，即该 Query 类首次使用时）。
     */
    private static void validateAnyColumns(Class<?> clazz, Field field, AnyColumns anyColumns) {
        String location = clazz.getSimpleName() + "." + field.getName();
        if (field.isAnnotationPresent(TableField.class)) {
            throw new IllegalStateException(
                    "@AnyColumns 与 @TableField 不可同时标注（列来源二义）：" + location);
        }
        if (Direction.class.isAssignableFrom(field.getType())) {
            throw new IllegalStateException(
                    "@AnyColumns 不支持 Direction 排序字段（多列排序无意义）：" + location);
        }
        if (NEGATION_PATTERN.matcher(field.getName()).matches()) {
            throw new IllegalStateException(
                    "@AnyColumns 不支持否定策略字段（「任一列不满足」几乎恒真，属逻辑陷阱；"
                            + "需要「所有列都不满足」请使用多个普通 Not 字段，天然 AND）：" + location);
        }
        if (anyColumns.value().length == 0) {
            throw new IllegalStateException("@AnyColumns 至少声明 1 列：" + location);
        }
    }

    /**
     * 在类及其父类中查找字段
     */
    private static Field findField(Class<?> clazz, String name) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                return current.getDeclaredField(name);
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            }
        }
        return null;
    }
}
