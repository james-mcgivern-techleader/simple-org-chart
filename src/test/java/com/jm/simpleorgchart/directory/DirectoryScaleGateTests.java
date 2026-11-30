package com.jm.simpleorgchart.directory;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

class DirectoryScaleGateTests {

	@Test
	void controlledScaleProfileRequiresExplicitReleaseOptIn() {
		EnabledIfSystemProperty gate = DirectoryScaleComponentTests.class
				.getAnnotation(EnabledIfSystemProperty.class);

		assertThat(gate).isNotNull();
		assertThat(gate.named()).isEqualTo("directory.scale.enabled");
		assertThat(gate.matches()).isEqualTo("true");
	}
}
