package com.social.bookshare.config;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.RestTemplate;

class ApplicationConfigTest {
    @Test
    void applicationDependenciesAreAvailableAndPasswordsCanBeVerified() {
        new ApplicationContextRunner().withUserConfiguration(ApplicationConfig.class)
                .withConfiguration(AutoConfigurations.of(CacheAutoConfiguration.class))
                .withPropertyValues("spring.cache.type=simple").run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(PasswordEncoder.class)
                    .hasSingleBean(RestTemplate.class);
            var passwords = context.getBean(PasswordEncoder.class);
            String encoded = passwords.encode("test-password");
            assertThat(encoded).isNotEqualTo("test-password");
            assertThat(passwords.matches("test-password", encoded)).isTrue();
            assertThat(passwords.matches("wrong-password", encoded)).isFalse();
        });
    }

    @Test
    void redisConfigurationUsesConfiguredHostAndPortWithoutConnecting() throws Exception {
        var config = new RedissonConfig().redissonConfiguration("redis.example.test", 16379);
        assertThat(config.toYAML()).contains("redis://redis.example.test:16379");
    }
}
