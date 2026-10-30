package com.jm.simpleorgchart.userimport;

import java.time.Clock;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class UserImportConfirmationConfiguration {

	@Bean
	@ConditionalOnMissingBean(Clock.class)
	Clock userImportConfirmationClock() {
		return Clock.systemUTC();
	}

	@Bean(destroyMethod = "close")
	UserImportConfirmationJdbcErrorSuppression.Registration confirmationJdbcErrorSuppression() {
		return new UserImportConfirmationJdbcErrorSuppression.Registration();
	}
}
