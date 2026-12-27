package com.social.bookshare.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

class CacheConfigurationTest {
    @Test
    void cacheAutoConfigurationCanLoadAndProvideNamedCache() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(CacheAutoConfiguration.class))
                .withUserConfiguration(CachingEnabled.class)
                .withPropertyValues("spring.cache.type=simple", "spring.cache.cache-names=buckets")
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(CacheManager.class);
                    var cache = context.getBean(CacheManager.class).getCache("buckets");
                    assertThat(cache).isNotNull();
                    cache.put("test-key", "test-value");
                    assertThat(cache.get("test-key", String.class)).isEqualTo("test-value");
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableCaching
    static class CachingEnabled {}
}
