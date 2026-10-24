package com.jm.simpleorgchart.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class TeamSearchQueryTests {

	@Test
	void acceptsThreeToTwoHundredCharactersWithoutTrimming() {
		assertThat(TeamSearchQuery.of("Li ").value()).isEqualTo("Li ");
		assertThat(TeamSearchQuery.of("A".repeat(200)).value()).hasSize(200);
		assertThat(TeamSearchQuery.of("A%_! ").escapedLikeValue()).isEqualTo("A!%!_!! ");
	}

	@Test
	void rejectsNullShortLongLeadingAndAllWhitespaceQueries() {
		assertThatThrownBy(() -> TeamSearchQuery.of(null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TeamSearchQuery.of("Li")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TeamSearchQuery.of("A".repeat(201))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TeamSearchQuery.of(" Li")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> TeamSearchQuery.of("   ")).isInstanceOf(IllegalArgumentException.class);
	}
}
