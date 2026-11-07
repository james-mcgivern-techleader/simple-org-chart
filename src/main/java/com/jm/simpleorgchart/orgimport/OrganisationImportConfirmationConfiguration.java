package com.jm.simpleorgchart.orgimport;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class OrganisationImportConfirmationConfiguration {
	@Bean(destroyMethod = "close")
	OrganisationImportConfirmationJdbcErrorSuppression.Registration organisationConfirmationJdbcErrorSuppression() {
		return new OrganisationImportConfirmationJdbcErrorSuppression.Registration();
	}
}
