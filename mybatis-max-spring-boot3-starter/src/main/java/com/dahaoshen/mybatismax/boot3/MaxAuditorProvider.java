package com.dahaoshen.mybatismax.boot3;

/**
 * 审计用户提供者 SPI：自动填充 createUser/updateUser 字段时取当前用户标识。
 * <p>
 * 默认不填用户字段；使用方提供一个 Bean 即可接入自己的登录上下文。
 *
 * <p>示例：
 * <pre>{@code
 * @Bean
 * public MaxAuditorProvider auditorProvider() {
 *     return () -> SecurityContextHolder.getContext()
 *         .getAuthentication().getName();
 * }
 * }</pre>
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
@FunctionalInterface
public interface MaxAuditorProvider {

    /**
     * 返回当前用户标识，null 表示不填用户字段。
     *
     * @return 当前用户标识，或 null
     */
    Object currentAuditor();
}
