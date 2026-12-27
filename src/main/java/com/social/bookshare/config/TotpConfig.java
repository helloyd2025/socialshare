package com.social.bookshare.config;

import dev.samstevens.totp.spring.autoconfigure.TotpAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

// 기존 starter의 spring.factories 설정을 명시적으로 연결한다.
@Configuration(proxyBeanMethods = false)
@Import(TotpAutoConfiguration.class)
public class TotpConfig {}
