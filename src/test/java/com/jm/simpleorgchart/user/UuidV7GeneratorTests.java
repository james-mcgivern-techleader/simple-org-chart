package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class UuidV7GeneratorTests {

	@Test
	void generatesRfc4122VersionSevenIdentifiers() {
		UUID id = UuidV7Generator.generate();

		assertThat(id.version()).isEqualTo(7);
		assertThat(id.variant()).isEqualTo(2);
	}

	@Test
	void generatesUniqueIdentifiers() {
		Set<UUID> ids = new HashSet<>();

		for (int i = 0; i < 1_000; i++) {
			ids.add(UuidV7Generator.generate());
		}

		assertThat(ids).hasSize(1_000);
	}
}
