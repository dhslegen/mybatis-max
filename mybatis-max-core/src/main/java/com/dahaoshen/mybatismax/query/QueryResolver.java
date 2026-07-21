package com.dahaoshen.mybatismax.query;

import com.baomidou.mybatisplus.annotation.DbType;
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

import java.beans.PropertyDescriptor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Query 对象解析器（实例版）：把声明式 Query 对象解析为 MyBatis-Plus {@link QueryWrapper}。
 *
 * <p>把 wanji-ai 原静态工具类重构为 Spring 可托管的实例 Bean，
 * 组合 {@link ConditionStrategy}/{@link DatabaseDialect} 双 SPI + 列名缓存
 * （{@link QueryColumnMetadata}）。
 *
 * <h3>使用方式：</h3>
 * <pre>{@code
 * QueryResolver resolver = QueryResolver.builder()
 *     .dbType(DbType.MYSQL)
 *     .build();
 *
 * UserQuery query = new UserQuery();
 * query.setNameLike("john");
 * QueryWrapper<User> wrapper = resolver.resolve(query);
 * }</pre>
 *
 * <p>说明：{@code builder()...build()} 是构建本解析器实例的 Builder 模式；
 * {@code resolve(query)} 才是把 Query 对象解析为 QueryWrapper 的业务动作，二者语义不同。
 *
 * <h3>注意：带命名约定后缀的字段（nameLike / ageStart 等）仍需标注 @TableField，
 * 自动驼峰推导仅适用于无 @TableField 的普通相等字段。</h3>
 *
 * @author zhaowenhao
 * @see ConditionStrategy
 * @see DatabaseDialect
 * @see QueryColumnMetadata
 * @see QuerySettings
 * @since 2026-06-12
 */
public final class QueryResolver {

    private static final Logger log = LoggerFactory.getLogger(QueryResolver.class);

    /**
     * 实例字段
     */
    private final DbType dbType;
    private final QuerySettings settings;
    private final StrategyRegistry registry;
    private final Map<DbType, DatabaseDialect> dialects;

    /**
     * 集合字段 NOT IN 判断正则：属性名以 "not" 开头或结尾（CASE_INSENSITIVE）时触发 NOT IN。
     * 仅首尾匹配，避免 annotationIds、promotionCodes 等含 "not" 子串的合法字段误判。
     */
    private static final Pattern NOT_COLLECTION_PATTERN =
            Pattern.compile("(.+(not))|((not).+)", Pattern.CASE_INSENSITIVE);

    // -------------------------------------------------------------------------
    // 私有构造（只允许通过 Builder 创建）
    // -------------------------------------------------------------------------

    private QueryResolver(DbType dbType, QuerySettings settings,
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
     * QueryResolver 构建器。
     */
    public static final class Builder {

        private DbType dbType = DbType.MYSQL;
        private QuerySettings settings;
        private final List<ConditionStrategy> extraStrategies = new ArrayList<>();
        private final List<DatabaseDialect> extraDialects = new ArrayList<>();

        private Builder() {
        }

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
         * 构建 QueryResolver 实例。
         *
         * @return 不可变的 QueryResolver 实例
         */
        public QueryResolver build() {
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

            return new QueryResolver(dbType, resolvedSettings, reg, dialectMap);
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
    // 公开 resolve 方法
    // -------------------------------------------------------------------------

    /**
     * 把 Query 对象解析为 QueryWrapper，使用实例持有的数据库类型。
     *
     * @param query 查询对象，为 null 时返回 null
     * @param <Q>   查询对象类型
     * @param <T>   实体类型
     * @return 解析得到的 QueryWrapper，query 为 null 时返回 null
     */
    public <Q, T> QueryWrapper<T> resolve(Q query) {
        return resolve(this.dbType, query);
    }

    /**
     * 把 Query 对象解析为 QueryWrapper，可以临时覆盖数据库类型。
     *
     * @param override 临时覆盖的数据库类型，为 null 则使用实例持有的类型
     * @param query    查询对象，为 null 时返回 null
     * @param <Q>      查询对象类型
     * @param <T>      实体类型
     * @return 解析得到的 QueryWrapper，query 为 null 时返回 null
     */
    public <Q, T> QueryWrapper<T> resolve(DbType override, Q query) {
        if (query == null) {
            return null;
        }

        final DbType resolvedDbType = (override != null) ? override : this.dbType;
        QueryWrapper<T> queryWrapper = new QueryWrapper<>();

        applyQuery(queryWrapper, query, resolvedDbType);

        return queryWrapper;
    }

    // -------------------------------------------------------------------------
    // 核心 applyQuery 逻辑
    // -------------------------------------------------------------------------

    private <Q, T> void applyQuery(QueryWrapper<T> queryWrapper, Q query, DbType dbType) {
        Class<?> clazz = query.getClass();
        QueryColumnMetadata cached = QueryColumnMetadata.of(clazz, settings.isCamelToUnderscore());
        PropertyDescriptor[] pds = cached.getPropertyDescriptors();

        // 收集排序字段，稍后统一应用（优先级排序）
        List<OrderSpec> orderSpecs = new ArrayList<>();

        for (PropertyDescriptor pd : pds) {
            String column = cached.getColumn(pd);
            String propertyName = pd.getName();
            Object propertyValue = readProperty(query, pd);
            boolean isDerived = cached.isDerived(pd);
            String[] anyColumns = cached.getAnyColumns(pd);

            if (anyColumns != null) {
                // @AnyColumns → 一值多列 OR 组（null/blank 整组跳过）
                applyAnyColumns(queryWrapper, anyColumns, propertyName, propertyValue, dbType);
            } else if (propertyValue instanceof Direction) {
                // Direction 类型 → 排序，延迟处理（推导列不含 Direction，此处为有 @TableField 字段）
                Direction direction = (Direction) propertyValue;
                int priority = getPriority(clazz, pd);
                orderSpecs.add(new OrderSpec(column, direction, priority));
            } else {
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
        applyOrders(queryWrapper, orderSpecs);
    }

    private <T> void applyOrders(QueryWrapper<T> queryWrapper, List<OrderSpec> orderSpecs) {
        orderSpecs.sort(Comparator.comparingInt(OrderSpec::getPriority));
        for (OrderSpec oc : orderSpecs) {
            if (Direction.ASC.equals(oc.getDirection())) {
                queryWrapper.orderByAsc(oc.getColumn());
            } else if (Direction.DESC.equals(oc.getDirection())) {
                queryWrapper.orderByDesc(oc.getColumn());
            }
        }
    }

    /**
     * 一值多列 OR 组：{@code (cond(col1) OR cond(col2) OR ...)}，经 and 嵌套包裹，
     * 与其他条件 AND 连接，绝不产生顶层 OR。
     * <p>值为 null/blank 时整组不生成；集合值每列生成 IN；标量按属性名解析策略后，
     * 对组内所有列统一应用同一策略、同一值——即使某声明列的驼峰形式恰好与属性名相同，
     * 也不会像单列场景（{@link #applyStrategy}）那样退化为 eq，避免组内列语义分裂。
     */
    private <T> void applyAnyColumns(QueryWrapper<T> queryWrapper, String[] columns,
                                     String propertyName, Object value, DbType dbType) {
        if (value == null) {
            return;
        }
        final boolean isCollection = value instanceof Collection;
        if (!isCollection && !StringKit.isNotBlank(value.toString())) {
            return;
        }

        if (isCollection) {
            queryWrapper.and(w -> {
                for (int i = 0; i < columns.length; i++) {
                    if (i > 0) {
                        w.or();
                    }
                    w.in(columns[i], (Collection<?>) value);
                }
            });
            return;
        }

        // 标量：按属性名一次性解析策略，绕过 applyStrategy 的单列驼峰消歧守卫，
        // 组内所有列统一应用同一策略（未命中策略则统一 eq）。
        DatabaseDialect dialect = resolveDialect(dbType);
        QueryContext ctx = new QueryContext(dbType, dialect, settings);
        ConditionStrategy strategy = registry.firstMatch(propertyName, value);
        queryWrapper.and(w -> {
            for (int i = 0; i < columns.length; i++) {
                if (i > 0) {
                    w.or();
                }
                if (strategy != null) {
                    strategy.apply(w, columns[i], value, ctx);
                } else {
                    w.eq(columns[i], value);
                }
            }
        });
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
        // 构造本次请求的 QueryContext（方言缺失回退 MySQL 并告警）
        DatabaseDialect dialect = resolveDialect(dbType);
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

    /**
     * 解析数据库方言，未注册对应 {@link DbType} 时回退 MySQL 并告警。
     * <p>被 {@link #applyStrategy} 单列场景与 {@link #applyAnyColumns} 组内统一场景共用，
     * 避免两处重复方言解析逻辑。
     */
    private DatabaseDialect resolveDialect(DbType dbType) {
        DatabaseDialect dialect = dialects.get(dbType);
        if (dialect == null) {
            log.warn("不支持的数据库类型: {}, 回退使用 MySQL 方言", dbType);
            dialect = dialects.get(DbType.MYSQL);
        }
        return dialect;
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
}
