package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class UserSearchQueryTests {

	@Test
	void preservesValidTrailingWhitespace() {
		UserSearchQuery query = UserSearchQuery.of("Li ");

		assertThat(query.value()).isEqualTo("Li ");
	}

	@Test
	void acceptsTwoHundredCharacters() {
		String value = "A".repeat(200);

		assertThat(UserSearchQuery.of(value).value()).isEqualTo(value);
	}

	@Test
	void rejectsNullQuery() {
		assertThatIllegalArgumentException().isThrownBy(() -> UserSearchQuery.of(null));
	}

	@Test
	void rejectsQueryShorterThanThreeCharacters() {
		assertThatIllegalArgumentException().isThrownBy(() -> UserSearchQuery.of("li"));
	}

	@Test
	void rejectsLeadingWhitespace() {
		assertThatIllegalArgumentException().isThrownBy(() -> UserSearchQuery.of(" li"));
	}

	@Test
	void rejectsWhitespaceOnlyQuery() {
		assertThatIllegalArgumentException().isThrownBy(() -> UserSearchQuery.of("   "));
	}

	@Test
	void rejectsQueryLongerThanTwoHundredCharacters() {
		assertThatIllegalArgumentException().isThrownBy(() -> UserSearchQuery.of("A".repeat(201)));
	}

	@Test
	void escapesLikeControlCharactersWithoutTrimming() {
		UserSearchQuery query = UserSearchQuery.of("A%_! ");

		assertThat(query.escapedLikeValue()).isEqualTo("A!%!_!! ");
	}
}
