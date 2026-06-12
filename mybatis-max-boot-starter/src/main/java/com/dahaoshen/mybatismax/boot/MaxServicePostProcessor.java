package com.dahaoshen.mybatismax.boot;

import com.dahaoshen.maxlock.core.DistributedLock;
import com.dahaoshen.mybatismax.query.QueryWrapperBuilder;
import com.dahaoshen.mybatismax.service.impl.MaxServiceImpl;
import lombok.extern.slf4j.Slf4j;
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
     * 初始化后处理：若 Bean 是 MaxServiceImpl 则注入 builder 和锁。
     *
     * @param bean     已初始化的 Bean
     * @param beanName Bean 名称
     * @return 原 Bean（不替换）
     * @throws BeansException 注入失败时抛出
     */
    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof MaxServiceImpl) {
            MaxServiceImpl<?, ?> service = (MaxServiceImpl<?, ?>) bean;
            service.setQueryWrapperBuilder(queryWrapperBuilder);
            log.debug("MaxServicePostProcessor: 注入 QueryWrapperBuilder → {}", beanName);

            DistributedLock lock = distributedLockProvider.getIfAvailable();
            if (lock != null) {
                service.setDistributedLock(lock);
                log.debug("MaxServicePostProcessor: 注入 DistributedLock → {}", beanName);
            } else {
                log.debug("MaxServicePostProcessor: 未找到 DistributedLock Bean，跳过注入 → {}（幂等方法调用时将抛出配置异常）",
                        beanName);
            }
        }
        return bean;
    }
}
