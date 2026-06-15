package com.dahaoshen.mybatismax.boot3;

import com.dahaoshen.maxlock.core.DistributedLock;
import com.dahaoshen.mybatismax.query.QueryWrapperBuilder;
import com.dahaoshen.mybatismax.service.impl.MaxServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

/**
 * MaxServiceImpl BeanPostProcessor：为所有继承 {@link MaxServiceImpl} 的 Service Bean
 * 自动注入 {@link QueryWrapperBuilder} 和（可选的）{@link DistributedLock}。
 * <p>
 * DistributedLock 通过 {@link ObjectProvider} 软引用，无 max-lock starter 时不报错，
 * 仅在调用幂等方法时才由 MaxServiceImpl 本身抛出配置异常。
 *
 * @author zhaowenhao
 * @since 2026-06-12
 */
@Slf4j
public class MaxServicePostProcessor implements BeanPostProcessor {

    private final QueryWrapperBuilder queryWrapperBuilder;
    private final ObjectProvider<DistributedLock> distributedLockProvider;

    /**
     * 构造 MaxServicePostProcessor。
     *
     * @param queryWrapperBuilder    QueryWrapperBuilder Bean
     * @param distributedLockProvider DistributedLock 提供者（可选，无 max-lock 时注入空 provider）
     */
    public MaxServicePostProcessor(QueryWrapperBuilder queryWrapperBuilder,
                                   ObjectProvider<DistributedLock> distributedLockProvider) {
        this.queryWrapperBuilder = queryWrapperBuilder;
        this.distributedLockProvider = distributedLockProvider;
    }

    /**
     * 初始化后处理：若 Bean 是 MaxServiceImpl（或其 AOP 代理）则注入 builder 和锁。
     * <p>
     * 当用户 Service 被 {@code @Transactional} 等 AOP 增强时，传入的 bean 是代理对象。
     * 对 CGLIB 代理调 setter 不一定落到底层 target 实例，导致注入丢失、运行时
     * {@link IllegalStateException}。因此先用 {@link AopProxyUtils#getSingletonTarget(Object)}
     * 解包出 target 再注入；非代理则直接使用 bean 本身。
     *
     * @param bean     已初始化的 Bean
     * @param beanName Bean 名称
     * @return 原 Bean（不替换）
     * @throws BeansException 注入失败时抛出
     */
    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        Object target = unwrapTarget(bean);
        if (target instanceof MaxServiceImpl) {
            DistributedLock lock = distributedLockProvider.getIfAvailable();

            // 注入 target：供非 final 方法（如 Query 对象方法）经 AOP 委托后以 this==target 读取
            ((MaxServiceImpl<?, ?>) target).applyMaxDependencies(queryWrapperBuilder, lock);

            // 若 bean 是 CGLIB 代理且与 target 不同，再注入代理自身字段：
            // final 方法（幂等方法）对 CGLIB 不可见、以 this==代理 执行，否则读不到依赖。
            if (bean != target && bean instanceof MaxServiceImpl) {
                ((MaxServiceImpl<?, ?>) bean).applyMaxDependencies(queryWrapperBuilder, lock);
            }

            if (lock != null) {
                log.debug("MaxServicePostProcessor: 注入 QueryWrapperBuilder + DistributedLock → {}", beanName);
            } else {
                log.debug("MaxServicePostProcessor: 注入 QueryWrapperBuilder（未找到 DistributedLock Bean，幂等方法调用时将抛配置异常）→ {}",
                        beanName);
            }
        }
        return bean;
    }

    /**
     * 解包 AOP 代理，取底层单例 target；非代理或无法取得 target 时回退 bean 本身。
     *
     * @param bean 候选 Bean（可能是 AOP 代理）
     * @return 解包后的 target 实例，或原 bean
     */
    private Object unwrapTarget(Object bean) {
        if (AopUtils.isAopProxy(bean)) {
            Object target = AopProxyUtils.getSingletonTarget(bean);
            // getSingletonTarget 对非单例 target（如 prototype/ThreadLocal TargetSource）返回 null，
            // 此时无法安全解包，回退 bean 本身（保持原有行为，不致 NPE）。
            return (target != null) ? target : bean;
        }
        return bean;
    }
}
