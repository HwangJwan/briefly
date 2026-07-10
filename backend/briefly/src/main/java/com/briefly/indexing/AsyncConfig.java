package com.briefly.indexing;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.task.DelegatingSecurityContextAsyncTaskExecutor;

import java.util.concurrent.Executor;

@Configuration
@EnableAsync
@EnableConfigurationProperties(IndexingProperties.class)
public class AsyncConfig {

    /**
     * 인덱싱 스레드는 {@code Document} 를 JPA로 조회한다. 그 경로에는 Hibernate {@code @Filter}가
     * 걸려 있고, 필터 파라미터는 {@code SecurityContextHolder}(ThreadLocal)에서 온다.
     *
     * <p><strong>컨텍스트를 전파하지 않으면 워커 스레드의 teamId 가 {@code NO_TEAM(-1)} 이 되어
     * 자기 문서조차 못 찾는다.</strong> fail-closed 라 조용히 아무것도 안 하는 게 아니라 예외가 난다.
     */
    @Bean
    public Executor indexingExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("indexing-");
        executor.initialize();
        return new DelegatingSecurityContextAsyncTaskExecutor(executor);
    }
}
