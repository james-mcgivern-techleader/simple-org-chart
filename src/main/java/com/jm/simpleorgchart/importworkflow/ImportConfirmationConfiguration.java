package com.jm.simpleorgchart.importworkflow;

import java.time.Clock;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ImportConfirmationConfiguration {

	@Bean
	@ConditionalOnMissingBean(Clock.class)
	Clock importConfirmationClock() {
		return Clock.systemUTC();
	}

	@Bean(destroyMethod = "close")
	ImportConfirmationJdbcErrorSuppression.Registration importConfirmationJdbcErrorSuppression() {
		return new ImportConfirmationJdbcErrorSuppression.Registration();
	}
}
