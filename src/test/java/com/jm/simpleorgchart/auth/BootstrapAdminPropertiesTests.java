package com.jm.simpleorgchart.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import com.jm.simpleorgchart.user.EmailAddress;

class BootstrapAdminPropertiesTests {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(TestConfiguration.class);

	@Test
	void validatesAndNormalizesBootstrapAdministratorEmails() {
		contextRunner.withPropertyValues(
				"app.security.bootstrap-admin-emails= Ada@Example.COM,admin@example.com,ada@example.com ")
				.run(context -> {
					assertThat(context).hasNotFailed();
					assertThat(context.getBean(BootstrapAdminProperties.class).emails())
							.isEqualTo(Set.of("ada@example.com", "admin@example.com"));
					BootstrapAdminPolicy policy = new BootstrapAdminPolicy(
							context.getBean(BootstrapAdminProperties.class));
					assertThat(policy.isBootstrapAdmin(EmailAddress.of(" ADA@EXAMPLE.COM "))).isTrue();
					assertThat(policy.isBootstrapAdmin(EmailAddress.of("user@example.com"))).isFalse();
				});

		contextRunner.withPropertyValues("app.security.bootstrap-admin-emails=")
				.run(context -> {
					assertThat(context).hasNotFailed();
					assertThat(context.getBean(BootstrapAdminProperties.class).emails()).isEmpty();
				});

		contextRunner.withPropertyValues("app.security.bootstrap-admin-emails=valid@example.com,not-an-email")
				.run(context -> {
					assertThat(context).hasFailed();
					assertThat(context.getStartupFailure()).rootCause()
							.hasMessageContaining("app.security.bootstrap-admin-emails");
				});
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(BootstrapAdminProperties.class)
	static class TestConfiguration {
	}
}
