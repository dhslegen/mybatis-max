package com.dahaoshen.mybatismax.query;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dahaoshen.mybatismax.annotation.Direction;
import com.dahaoshen.mybatismax.annotation.Priority;
import com.dahaoshen.mybatismax.query.dialect.DatabaseDialect;
import com.dahaoshen.mybatismax.query.dialect.MySqlDialect;
import com.dahaoshen.mybatismax.query.dialect.PostgreSqlDialect;
import com.dahaoshen.mybatismax.query.strategy.ConditionStrategy;
import com.dahaoshen.mybatismax.query.strategy.StrategyRegistry;
import com.dahaoshen.mybatismax.support.StringKit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.beans.BeanInfo;
import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * MyBatis-Plus QueryWrapper 条件构造器（实例版）。
 *
 * <p>把 wanji-ai 原静态工具类重构为 Spring 可托管的实例 Bean，
 * 组合 {@link ConditionStrategy}/{@link DatabaseDialect} 双 SPI + 列名缓存。
 *
 * <h3>使用方式：</h3>
 * <pre>{@code
 * QueryWrapperBuilder builder = QueryWrapperBuilder.builder()
 *     .dbType(DbType.MYSQL)
 *     .build();
 *
 * UserQuery query = new UserQuery();
 * query.setNameLike("john");
 * QueryWrapper<User> wrapper = builder.build(query);
 * }</pre>
 *
 * <h3>注意：带命名约定后缀的字段（nameLike / ageStart 等）仍需标注 @TableField，
 * 自动驼峰推导仅适用于无 @TableField 的普通相等字段。</h3>
 *
 * @author zhaowenhao
 * @since 2026-06-12
 * @see ConditionStrategy
 * @see DatabaseDialect
 * @see QuerySettings
 */
public final class QueryWrapperBuilder {

    private static final Logger log = LoggerFactory.getLogger(QueryWrapperBuilder.class);

    /** 实例字段 */
    private final DbType dbType;
    private final QuerySettings settings;
    private final StrategyRegistry registry;
    private final Map<DbType, DatabaseDialect> dialects;

    /**
     * 列名缓存：(类, camelToUnderscore) → CachedColumnResults，静态共享（映射关系不可变）。
     * 用两个 Map 分别缓存 camelToUnderscore=true/false 的结果，避免同 JVM 中不同配置互相污染。
     */
    private static final ConcurrentHashMap<Class<?>, CachedColumnResults> CLASS_COLUMN_CACHE_CAMEL =
            new ConcurrentHashMap<>(128);
    private static final ConcurrentHashMap<Class<?>, CachedColumnResults> CLASS_COLUMN_CACHE_NO_CAMEL =
            new ConcurrentHashMap<>(128);

    /** 空数组常量 */
    private static final PropertyDescriptor[] EMPTY_PD_ARRAY = {};

    /**
     * 集合字段 NOT IN 判断正则：属性名以 "not" 开头或结尾（CASE_INSENSITIVE）时触发 NOT IN。
     * 仅首尾匹配，避免 annotationIds、promotionCodes 等含 "not" 子串的合法字段误判。
     */
    private static final Pattern NOT_COLLECTION_PATTERN =
            Pattern.compile("(.+(not))|((not).+)", Pattern.CASE_INSENSITIVE);

    // -------------------------------------------------------------------------
    // 私有构造（只允许通过 Builder 创建）
    // -------------------------------------------------------------------------

    private QueryWrapperBuilder(DbType dbType, QuerySettings settings,
                                StrategyRegistry registry, Map<DbType, DatabaseDialect> dialects) {
        this.dbType = dbType;
        this.settings = settings;
        this.registry = registry;
        this.dialects = dialects;
    }

    // -------------------------------------------------------------------------
    // Builder 内部类
    // -------------------------------------------------------------------------

    /**
     * 创建 Builder。
     *
     * @return Builder 实例
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * QueryWrapperBuilder 构建器。
     */
    public static final class Builder {

        private DbType dbType = DbType.MYSQL;
        private QuerySettings settings;
        private final List<ConditionStrategy> extraStrategies = new ArrayList<>();
        private final List<DatabaseDialect> extraDialects = new ArrayList<>();

        private Builder() {}

        /**
         * 设置数据库类型。
         *
         * @param dbType 数据库类型
         * @return this
         */
        public Builder dbType(DbType dbType) {
            this.dbType = dbType;
            return this;
        }

        /**
         * 设置配置。不调用时使用默认配置。
         *
         * @param settings 配置
         * @return this
         */
        public Builder settings(QuerySettings settings) {
            this.settings = settings;
            return this;
        }

        /**
         * 追加自定义条件策略。
         *
         * @param strategy 自定义策略
         * @return this
         */
        public Builder addStrategy(ConditionStrategy strategy) {
            this.extraStrategies.add(strategy);
            return this;
        }

        /**
         * 追加自定义数据库方言。
         *
         * @param dialect 自定义方言
         * @return this
         */
        public Builder addDialect(DatabaseDialect dialect) {
            this.extraDialects.add(dialect);
            return this;
        }

        /**
         * 构建 QueryWrapperBuilder 实例。
         *
         * @return 不可变的 QueryWrapperBuilder 实例
         */
        public QueryWrapperBuilder build() {
            // 默认配置
            QuerySettings resolvedSettings = (settings != null) ? settings : new QuerySettings();

            // 构建方言 Map（默认含 MySQL + PostgreSQL，叠加自定义）
            Map<DbType, DatabaseDialect> dialectMap = new HashMap<>();
            dialectMap.put(DbType.MYSQL, new MySqlDialect());
            dialectMap.put(DbType.POSTGRE_SQL, new PostgreSqlDialect());
            for (DatabaseDialect d : extraDialects) {
                dialectMap.put(d.getDbType(), d);
            }

            // 构建策略注册中心（内置 + 自定义）
            StrategyRegistry reg = StrategyRegistry.withBuiltins(resolvedSettings.getDisabledStrategies());
            for (ConditionStrategy s : extraStrategies) {
                reg = reg.add(s);
            }

            return new QueryWrapperBuilder(dbType, resolvedSettings, reg, dialectMap);
        }
    }

    /**
     * 返回实例持有的配置（含已 resolve 的 DbType、pgcrypto/AES 等开关）。
     * <p>主要供 starter 装配测试断言透传是否正确（如 {@link QuerySettings#isPgcryptoAvailable()}）。
     *
     * @return QuerySettings 配置实例
     */
    public QuerySettings getSettings() {
        return settings;
    }

    // -------------------------------------------------------------------------
    // 公开 build 方法
    // -------------------------------------------------------------------------

    /**
     * 根据 AND 查询对象和可选的 OR 查询数组构建 QueryWrapper，使用实例持有的数据库类型。
     *
     * @param andQuery     AND 条件查询对象，为 null 时返回 null
     * @param orQueryArray 可选的 OR 查询对象数组
     * @param <Q>          查询对象类型
     * @param <T>          实体类型
     * @return 构建好的 QueryWrapper，andQuery 为 null 时返回 null
     */
    @SafeVarargs
    public final <Q, T> QueryWrapper<T> build(Q andQuery, Q... orQueryArray) {
        return build(this.dbType, andQuery, orQueryArray);
    }

    /**
     * 根据 AND 查询对象和可选的 OR 查询数组构建 QueryWrapper，可以临时覆盖数据库类型。
     *
     * @param override     临时覆盖的数据库类型，为 null 则使用实例持有的类型
     * @param andQuery     AND 条件查询对象，为 null 时返回 null
     * @param orQueryArray 可选的 OR 查询对象数组
     * @param <Q>          查询对象类型
     * @param <T>          实体类型
     * @return 构建好的 QueryWrapper，andQuery 为 null 时返回 null
     */
    @SafeVarargs
    public final <Q, T> QueryWrapper<T> build(DbType override, Q andQuery, Q... orQueryArray) {
        if (andQuery == null) {
            return null;
        }

        final DbType resolvedDbType = (override != null) ? override : this.dbType;
        QueryWrapper<T> queryWrapper = new QueryWrapper<>();

        applyQuery(queryWrapper, andQuery, false, resolvedDbType);

        if (orQueryArray != null) {
            for (final Q orQuery : orQueryArray) {
                if (orQuery != null) {
                    queryWrapper.and(qw -> applyQuery(qw, orQuery, true, resolvedDbType));
                }
            }
        }

        return queryWrapper;
    }

    // -------------------------------------------------------------------------
    // 核心 applyQuery 逻辑
    // -------------------------------------------------------------------------

    private <Q, T> void applyQuery(QueryWrapper<T> queryWrapper, Q query, boolean isOr, DbType dbType) {
        Class<?> clazz = query.getClass();
        CachedColumnResults cached = getOrCreateCache(clazz, settings.isCamelToUnderscore());
        PropertyDescriptor[] pds = cached.getPropertyDescriptors();

        // 收集排序字段，稍后统一应用（优先级排序）
        List<OrderConfig> orderConfigs = new ArrayList<>();

        for (PropertyDescriptor pd : pds) {
            String column = cached.getColumn(pd);
            String propertyName = pd.getName();
            Object propertyValue = readProperty(query, pd);
            boolean isDerived = cached.isDerived(pd);

            // Direction 类型 → 排序，延迟处理（推导列不含 Direction，此处为有 @TableField 字段）
            if (propertyValue instanceof Direction) {
                Direction direction = (Direction) propertyValue;
                int priority = getPriority(clazz, pd);
                orderConfigs.add(new OrderConfig(column, direction, priority));
            } else {
                // OR 连接
                if (isOr) {
                    queryWrapper.or();
                }
                if (propertyValue instanceof Collection) {
                    // Collection → IN / NOT IN（仅有 @TableField 的集合字段进入此分支，推导列中集合已被跳过）
                    applyCollection(queryWrapper, column, propertyName, (Collection<?>) propertyValue);
                } else if (propertyValue != null && StringKit.isNotBlank(propertyValue.toString())) {
                    if (isDerived) {
                        // 推导列：一律走 eq，不触发命名约定策略
                        queryWrapper.eq(column, propertyValue);
                    } else {
                        // 有 @TableField 的普通标量 → 策略匹配
                        applyStrategy(queryWrapper, column, propertyName, propertyValue, dbType);
                    }
                }
            }
        }

        // 按优先级排序后应用 ORDER BY
        applyOrders(queryWrapper, orderConfigs);
    }

    private <T> void applyOrders(QueryWrapper<T> queryWrapper, List<OrderConfig> orderConfigs) {
        orderConfigs.sort(Comparator.comparingInt(OrderConfig::getPriority));
        for (OrderConfig oc : orderConfigs) {
            if (Direction.ASC.equals(oc.getDirection())) {
                queryWrapper.orderByAsc(oc.getColumn());
            } else if (Direction.DESC.equals(oc.getDirection())) {
                queryWrapper.orderByDesc(oc.getColumn());
            }
        }
    }

    private <T> void applyCollection(QueryWrapper<T> queryWrapper, String column,
                                     String propertyName, Collection<?> values) {
        // 属性名首尾匹配 "not"（CASE_INSENSITIVE）→ NOT IN，否则 IN
        // 使用正则而非 contains，防止 annotationIds、promotionCodes 等含 "not" 子串的合法字段误判
        if (NOT_COLLECTION_PATTERN.matcher(propertyName).matches()) {
            queryWrapper.notIn(column, values);
        } else {
            queryWrapper.in(column, values);
        }
    }

    private <T> void applyStrategy(QueryWrapper<T> queryWrapper, String column,
                                   String propertyName, Object value, DbType dbType) {
        // 获取方言（缺失回退 MySQL 并告警）
        DatabaseDialect dialect = dialects.get(dbType);
        if (dialect == null) {
            log.warn("不支持的数据库类型: {}, 回退使用 MySQL 方言", dbType);
            dialect = dialects.get(DbType.MYSQL);
        }

        // 构造本次请求的 QueryContext
        QueryContext ctx = new QueryContext(dbType, dialect, settings);

        // 策略匹配：firstMatch 命中且属性名与列名驼峰不同（说明有命名约定后缀）→ 应用策略
        ConditionStrategy strategy = registry.firstMatch(propertyName, value);
        if (strategy != null && !propertyName.equalsIgnoreCase(underscoreToCamel(column))) {
            strategy.apply(queryWrapper, column, value, ctx);
        } else {
            // 默认：精确等于
            queryWrapper.eq(column, value);
        }
    }

    // -------------------------------------------------------------------------
    // 工具方法
    // -------------------------------------------------------------------------

    /**
     * 下划线转小驼峰：user_name → userName（用于判断属性名是否与列名等价）
     */
    private static String underscoreToCamel(String underscore) {
        if (underscore == null || underscore.isEmpty()) {
            return underscore;
        }
        StringBuilder sb = new StringBuilder(underscore.length());
        boolean nextUpper = false;
        for (int i = 0; i < underscore.length(); i++) {
            char c = underscore.charAt(i);
            if (c == '_') {
                nextUpper = true;
            } else if (nextUpper) {
                sb.append(Character.toUpperCase(c));
                nextUpper = false;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * 通过 @Priority 注解获取排序优先级，无注解时返回 Integer.MAX_VALUE。
     */
    private static int getPriority(Class<?> clazz, PropertyDescriptor pd) {
        try {
            Field field = clazz.getDeclaredField(pd.getName());
            Priority p = field.getAnnotation(Priority.class);
            return (p != null) ? p.value() : Integer.MAX_VALUE;
        } catch (NoSuchFieldException e) {
            return Integer.MAX_VALUE;
        }
    }

    /**
     * 通过 getter 方法读取属性值，读取失败返回 null。
     * <p>调用前执行 {@link Method#setAccessible(boolean) setAccessible(true)}，
     * 确保非 public 声明的 Query 类（包括测试内部类、包级类）也能正确反射取值。
     */
    private static <Q> Object readProperty(Q obj, PropertyDescriptor pd) {
        Method getter = pd.getReadMethod();
        if (getter == null) {
            return null;
        }
        try {
            getter.setAccessible(true);
            return getter.invoke(obj);
        } catch (IllegalAccessException | InvocationTargetException e) {
            log.warn("读取属性 {} 失败: {}", pd.getName(), e.getMessage());
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // 列名缓存（CachedColumnResults）
    // -------------------------------------------------------------------------

    /**
     * 获取或创建类的列名缓存结果。
     * camelToUnderscore=true 和 false 分别使用独立缓存，互不污染。
     *
     * @param clazz             查询对象类型
     * @param camelToUnderscore 是否将无注解字段的驼峰名推导为下划线列名
     * @return 列名缓存结果
     */
    private static CachedColumnResults getOrCreateCache(Class<?> clazz, boolean camelToUnderscore) {
        ConcurrentHashMap<Class<?>, CachedColumnResults> cache =
                camelToUnderscore ? CLASS_COLUMN_CACHE_CAMEL : CLASS_COLUMN_CACHE_NO_CAMEL;
        CachedColumnResults result = cache.get(clazz);
        if (result != null) {
            return result;
        }
        CachedColumnResults created = new CachedColumnResults(clazz, camelToUnderscore);
        CachedColumnResults existing = cache.putIfAbsent(clazz, created);
        return (existing != null) ? existing : created;
    }

    /**
     * 列名缓存：缓存带 {@link TableField} 注解的字段（精确列名），
     * 以及当 {@code camelToUnderscore=true} 时无 {@link TableField} 注解的普通标量字段（推导列名）。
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
     * @see StringKit#camelToUnderscore(String)
     */
    public static final class CachedColumnResults {

        /** PD → column 映射；PD 用 name 标识（含 @TableField 字段 + 推导列字段） */
        private final Map<String, String> nameToColumnMap;
        /** 推导列字段名集合（无 @TableField、由驼峰推导列名的普通字段） */
        private final java.util.Set<String> derivedColumnNames;
        /** PD 数组（含 @TableField 字段 + 推导列字段） */
        private final PropertyDescriptor[] descriptors;

        /**
         * 构造缓存结果。
         *
         * @param clazz            查询对象类型
         * @param camelToUnderscore 是否将无注解字段的驼峰名推导为下划线列名
         */
        private CachedColumnResults(Class<?> clazz, boolean camelToUnderscore) {
            Map<String, String> map = new HashMap<>();
            java.util.Set<String> derived = new java.util.HashSet<>();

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
                if (field.isAnnotationPresent(TableField.class)) {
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

        /** 在类及其父类中查找字段 */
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

    // -------------------------------------------------------------------------
    // 排序配置（record 降级为 final class，Java 8 兼容）
    // -------------------------------------------------------------------------

    /**
     * 排序配置：封装排序列名、方向和优先级。
     */
    public static final class OrderConfig {

        private final String column;
        private final Direction direction;
        private final int priority;

        /**
         * 构造排序配置。
         *
         * @param column    列名
         * @param direction 排序方向
         * @param priority  优先级（数字越小越靠前）
         */
        public OrderConfig(String column, Direction direction, int priority) {
            this.column = column;
            this.direction = direction;
            this.priority = priority;
        }

        /**
         * 返回列名。
         *
         * @return 列名
         */
        public String getColumn() {
            return column;
        }

        /**
         * 返回排序方向。
         *
         * @return 排序方向
         */
        public Direction getDirection() {
            return direction;
        }

        /**
         * 返回优先级。
         *
         * @return 优先级
         */
        public int getPriority() {
            return priority;
        }
    }
}
