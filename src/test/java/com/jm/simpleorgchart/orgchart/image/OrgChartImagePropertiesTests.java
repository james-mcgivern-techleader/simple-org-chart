package com.jm.simpleorgchart.orgchart.image;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class OrgChartImagePropertiesTests {

	private final ApplicationContextRunner context = new ApplicationContextRunner()
			.withUserConfiguration(OrgChartImageConfiguration.class);

	@Test
	void bindsTheBoundedProcessDefaults() {
		context.run(application -> {
			assertThat(application).hasNotFailed();
			OrgChartImageProperties properties = application.getBean(OrgChartImageProperties.class);
			assertThat(properties.executable()).isEqualTo("dot");
			assertThat(properties.timeout()).isEqualTo(Duration.ofSeconds(10));
			assertThat(properties.maxSvgBytes()).isEqualTo(16 * 1024 * 1024);
			assertThat(properties.maxStderrBytes()).isEqualTo(64 * 1024);
			assertThat(properties.maxConcurrentRenders()).isEqualTo(2);
			assertThat(properties.terminationGrace()).isEqualTo(Duration.ofMillis(250));
		});
	}

	@ParameterizedTest
	@MethodSource("invalidProperties")
	void rejectsInvalidLimitsAtStartup(String property) {
		context.withPropertyValues("app.org-chart.image." + property)
				.run(application -> assertThat(application).hasFailed());
	}

	static Stream<String> invalidProperties() {
		return Stream.of("executable=", "executable=   ", "timeout=0s", "timeout=-1s",
				"max-svg-bytes=0", "max-svg-bytes=-1", "max-stderr-bytes=0", "max-stderr-bytes=-1",
				"max-concurrent-renders=0", "max-concurrent-renders=-1", "termination-grace=0ms",
				"termination-grace=-1ms");
	}
}
