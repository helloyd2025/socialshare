package com.social.bookshare.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.codec.JsonJacksonCodec;
import org.redisson.config.Config;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;

@Configuration
public class RedissonConfig {

	@Bean
	Config redissonConfiguration(
            @Value("${spring.data.redis.host:localhost}") String host,
            @Value("${spring.data.redis.port:6379}") int port) {
		Config config = new Config();
		
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper()
                .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule())
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
		config.setCodec(new JsonJacksonCodec(mapper));
		config.useSingleServer().setAddress("redis://" + host + ":" + port);
		return config;
	}
		
	@Bean(destroyMethod = "shutdown")
	RedissonClient redissonClient(Config config) {
		return Redisson.create(config);
	}
}
