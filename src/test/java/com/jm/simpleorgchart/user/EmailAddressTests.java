package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EmailAddressTests {

	@Test
	void normalizesWhitespaceAndCase() {
		EmailAddress email = EmailAddress.of("  Ada.Lovelace@Example.COM ");

		assertThat(email.value()).isEqualTo("ada.lovelace@example.com");
	}

	@Test
	void normalizedEquivalentsAreEqual() {
		EmailAddress first = EmailAddress.of("Ada.Lovelace@Example.COM");
		EmailAddress second = EmailAddress.of("ada.lovelace@example.com");

		assertThat(first).isEqualTo(second);
		assertThat(first).hasSameHashCodeAs(second);
	}

	@Test
	void rejectsNullAddress() {
		assertThatIllegalArgumentException().isThrownBy(() -> EmailAddress.of(null));
	}

	@Test
	void rejectsBlankAddress() {
		assertThatIllegalArgumentException().isThrownBy(() -> EmailAddress.of("  "));
	}

	@Test
	void rejectsMalformedAddress() {
		assertThatIllegalArgumentException().isThrownBy(() -> EmailAddress.of("not-an-email"));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"a..b@example.com",
			"a@-example.com",
			"a@example..com"
	})
	void rejectsStructurallyInvalidAddresses(String address) {
		assertThatIllegalArgumentException().isThrownBy(() -> EmailAddress.of(address));
	}

	@Test
	void rejectsAddressLongerThanDatabaseColumnAfterNormalization() {
		String oversizedAddress = "a".repeat(309) + "@example.com";

		assertThatIllegalArgumentException().isThrownBy(() -> EmailAddress.of(" " + oversizedAddress + " "));
	}
}
