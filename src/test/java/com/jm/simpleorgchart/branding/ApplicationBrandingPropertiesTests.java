package com.jm.simpleorgchart.branding;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class ApplicationBrandingPropertiesTests {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
			.withUserConfiguration(TestConfiguration.class);

	@Test
	void usesDefaultBrandingWhenEnvironmentValuesAreAbsent() {
		contextRunner.run(context -> {
			assertThat(context).hasNotFailed();
			ApplicationBrandingProperties properties = context.getBean(ApplicationBrandingProperties.class);
			assertThat(properties.title()).isEqualTo("Simple Org Chart");
			assertThat(properties.iconUrl()).isEmpty();
			assertThat(properties.faviconUrl()).isEqualTo("/favicon.svg");
		});
	}

	@Test
	void bindsRuntimeBrandingOverrides() {
		contextRunner.withPropertyValues(
				"app.branding.title=Acme Organisation",
				"app.branding.icon-url=/branding/acme.svg",
				"app.branding.favicon-url=https://assets.example.test/favicon.png")
				.run(context -> {
					assertThat(context).hasNotFailed();
					ApplicationBrandingProperties properties = context.getBean(ApplicationBrandingProperties.class);
					assertThat(properties.title()).isEqualTo("Acme Organisation");
					assertThat(properties.iconUrl()).isEqualTo("/branding/acme.svg");
					assertThat(properties.faviconUrl()).isEqualTo("https://assets.example.test/favicon.png");
				});
	}

	@Test
	void normalizesBlankAssetUrls() {
		contextRunner.withPropertyValues(
				"app.branding.title=Acme Organisation",
				"app.branding.icon-url=   ",
				"app.branding.favicon-url=\t")
				.run(context -> {
					assertThat(context).hasNotFailed();
					ApplicationBrandingProperties properties = context.getBean(ApplicationBrandingProperties.class);
					assertThat(properties.iconUrl()).isEmpty();
					assertThat(properties.faviconUrl()).isEqualTo("/favicon.svg");
				});
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(ApplicationBrandingProperties.class)
	static class TestConfiguration {
	}
}
