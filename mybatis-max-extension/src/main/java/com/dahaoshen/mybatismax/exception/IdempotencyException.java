package com.dahaoshen.mybatismax.exception;

/**
 * 幂等性检查失败异常：当唯一性条件命中已存在记录时抛出。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
public class IdempotencyException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public IdempotencyException(String message) {
        super(message);
    }

    public IdempotencyException(String message, Throwable cause) {
        super(message, cause);
    }
}
