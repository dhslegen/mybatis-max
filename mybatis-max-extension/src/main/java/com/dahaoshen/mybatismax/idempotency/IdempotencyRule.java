package com.dahaoshen.mybatismax.idempotency;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.baomidou.mybatisplus.core.toolkit.support.LambdaMeta;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.dahaoshen.mybatismax.support.StringKit;
import org.apache.ibatis.reflection.property.PropertyNamer;

import java.lang.reflect.Field;
import java.util.function.Consumer;

/**
 * 幂等规则：声明一个唯一性约束（"该列=该值的记录不应已存在"），
 * 由 {@code IMaxService.saveIdempotency} 在分布式锁内执行 count 检查。
 * <p>支持类型安全的 lambda 列引用（编译期检查、IDE 重构跟随）、字符串列名、自定义 QueryWrapper 三种构建方式。
 * <p><b>注意：</b>lambda 方式（{@link #of(SFunction, Object)}）通过反解 getter 方法名推导列名
 * （getUserName → username → user_name），与实体上 {@code @TableField("user_name")} 的声明应保持一致。
 *
 * @param <T> 实体类型
 * @author zhaowenhao
 * @since 2026-06-12
 */
public final class IdempotencyRule<T> {

    private final Consumer<QueryWrapper<T>> condition;
    /** 列名描述，用于派生 lockKey 与默认消息 */
    private final String columnDesc;
    private final Object valueDesc;
    private String message;
    private boolean enabled = true;

    private IdempotencyRule(Consumer<QueryWrapper<T>> condition, String columnDesc, Object valueDesc) {
        this.condition = condition;
        this.columnDesc = columnDesc;
        this.valueDesc = valueDesc;
    }

    /**
     * 类型安全：lambda getter 反解列名，等值匹配。
     * <p>反解链路：
     * <ol>
     *   <li>getter 方法名（如 "getUsername"）</li>
     *   <li>{@link PropertyNamer#methodToProperty} 取属性名（如 "username"）</li>
     *   <li>优先读字段 {@link TableField#value()}（如 {@code @TableField("user_name")} → "user_name"）</li>
     *   <li>兜底 {@link StringKit#camelToUnderscore} 驼峰转下划线（如 "nickName" → "nick_name"）</li>
     * </ol>
     * 例：{@code User::getUsername}，若 username 字段有 {@code @TableField("user_name")} → 列名 "user_name"；
     * 若无注解则 "username" → "username"（单词无大写故不转换）。
     *
     * @param column lambda getter 引用
     * @param value  等值匹配的值
     * @param <T>    实体类型
     * @return IdempotencyRule 实例
     */
    public static <T> IdempotencyRule<T> of(SFunction<T, ?> column, Object value) {
        String col = resolveColumn(column);
        return new IdempotencyRule<>(w -> w.eq(col, value), col, value);
    }

    /**
     * 字符串列名，等值匹配。
     *
     * @param column 列名（下划线格式，如 "user_name"）
     * @param value  等值匹配的值
     * @param <T>    实体类型
     * @return IdempotencyRule 实例
     */
    public static <T> IdempotencyRule<T> of(String column, Object value) {
        return new IdempotencyRule<>(w -> w.eq(column, value), column, value);
    }

    /**
     * 自定义复杂条件。
     * <p><b>Important：</b>同一实体若存在多条 Consumer 规则，所有规则的 lockKey 均为
     * {@code IDEMPOTENCY:{entity}:custom:null}，并发时会争抢同一把锁，导致无关业务互相阻塞。
     * 建议改用 {@link #of(Consumer, String)} 传入唯一 lockDesc 以区分锁粒度。
     *
     * @param condition 自定义查询条件消费者
     * @param <T>       实体类型
     * @return IdempotencyRule 实例
     */
    public static <T> IdempotencyRule<T> of(Consumer<QueryWrapper<T>> condition) {
        return new IdempotencyRule<>(condition, "custom", null);
    }

    /**
     * 自定义复杂条件，并指定 lockDesc 以唯一化 lockKey，避免多条 Consumer 规则争抢同一把锁。
     * <p>lockKey 格式：{@code IDEMPOTENCY:{entityName}:{lockDesc}:null}
     * <p><b>推荐用法：</b>同一实体有多条自定义幂等规则时，为每条规则传入唯一 lockDesc（如字段组合描述），
     * 使锁粒度精确到业务语义，避免无关规则互相阻塞。
     *
     * @param condition 自定义查询条件消费者
     * @param lockDesc  锁描述符，作为 lockKey 的列名部分，需在同一实体的所有 Consumer 规则中唯一
     * @param <T>       实体类型
     * @return IdempotencyRule 实例
     */
    public static <T> IdempotencyRule<T> of(Consumer<QueryWrapper<T>> condition, String lockDesc) {
        return new IdempotencyRule<>(condition, lockDesc, null);
    }

    /**
     * 设置幂等冲突时的提示消息。
     *
     * @param message 提示消息
     * @return 当前规则（链式调用）
     */
    public IdempotencyRule<T> message(String message) {
        this.message = message;
        return this;
    }

    /**
     * 条件启用：{@code false} 时本规则被跳过，适合根据业务条件动态开关。
     *
     * @param condition 是否启用
     * @return 当前规则（链式调用）
     */
    public IdempotencyRule<T> when(boolean condition) {
        this.enabled = condition;
        return this;
    }

    /**
     * 是否启用本规则。
     *
     * @return true 表示启用
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 获取冲突提示消息；未设置时使用默认格式"数据已存在: 列=值"。
     *
     * @return 提示消息
     */
    public String getMessage() {
        return message != null ? message : ("数据已存在: " + columnDesc + "=" + valueDesc);
    }

    /**
     * 构建 QueryWrapper，用于幂等检查的 count 查询。
     *
     * @return 含等值条件的 QueryWrapper
     */
    public QueryWrapper<T> toQueryWrapper() {
        QueryWrapper<T> w = new QueryWrapper<>();
        condition.accept(w);
        return w;
    }

    /**
     * 派生分布式锁 key：格式为 {@code IDEMPOTENCY:{实体名}:{列}:{值}}。
     *
     * @param entityName 实体名（通常为类名，如 "User"）
     * @return 锁 key 字符串
     */
    public String lockKey(String entityName) {
        return "IDEMPOTENCY:" + entityName + ":" + columnDesc + ":" + valueDesc;
    }

    /**
     * 从 lambda 反解列名，优先从实体字段的 {@link TableField} 注解获取精确列名，
     * 兜底用 camelToUnderscore 转换属性名。
     * <p>反解链路：
     * <ol>
     *   <li>{@link LambdaUtils#extract} → {@link LambdaMeta}</li>
     *   <li>{@link LambdaMeta#getImplMethodName()} 获取方法名（如 "getUsername"）</li>
     *   <li>{@link PropertyNamer#methodToProperty} 转属性名（如 "username"）</li>
     *   <li>通过反射读取 {@link TableField#value()} 获取精确列名（如 "user_name"）</li>
     *   <li>若无 {@link TableField} 注解则用 {@link StringKit#camelToUnderscore} 兜底</li>
     * </ol>
     */
    private static <T> String resolveColumn(SFunction<T, ?> fn) {
        LambdaMeta meta = LambdaUtils.extract(fn);
        String implMethodName = meta.getImplMethodName();
        String property = PropertyNamer.methodToProperty(implMethodName);

        // 优先从 @TableField 注解取精确列名
        Class<?> entityClass = meta.getInstantiatedClass();
        Field field = findField(entityClass, property);
        if (field != null) {
            TableField tableField = field.getAnnotation(TableField.class);
            if (tableField != null && StringKit.isNotBlank(tableField.value())) {
                return tableField.value();
            }
        }

        // 兜底：驼峰转下划线
        return StringKit.camelToUnderscore(property);
    }

    /**
     * 在类及其父类中查找指定名称的字段。
     */
    private static Field findField(Class<?> clazz, String fieldName) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                return current.getDeclaredField(fieldName);
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            }
        }
        return null;
    }
}
