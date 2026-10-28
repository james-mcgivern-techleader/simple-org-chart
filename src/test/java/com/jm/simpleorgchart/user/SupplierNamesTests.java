package com.jm.simpleorgchart.user;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import com.jm.simpleorgchart.jobrole.JobRole;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

class SupplierNamesTests {
	private static final JobRole TEST_ROLE = JobRole.create("Test Role");

	// Explicit ECMAScript trim set, shared in concept with the frontend contract.
	private static final String WHITESPACE = "\t\n\u000b\f\r \u00a0\u1680\u2000\u2001\u2002\u2003"
			+ "\u2004\u2005\u2006\u2007\u2008\u2009\u200a\u2028\u2029\u202f\u205f\u3000\ufeff";

	@ParameterizedTest
	@ValueSource(strings = {"\u00a0", "\u2007", "\u202f", "\ufeff", WHITESPACE})
	void clearsUnicodeOnlySupplierAtEveryDomainAndRequestEntryPoint(String whitespace) {
		assertNormalizedAtEveryEntryPoint(whitespace.repeat(201), null);
	}

	@ParameterizedTest
	@ValueSource(strings = {"\u00a0", "\u2007", "\u202f", "\ufeff", WHITESPACE})
	void trimsSurroundingUnicodeWhitespaceButPreservesInternalWhitespace(String whitespace) {
		assertNormalizedAtEveryEntryPoint(whitespace + "External\u00a0Partners" + whitespace,
				"External\u00a0Partners");
	}

	@ParameterizedTest
	@ValueSource(ints = {200, 201})
	void appliesLengthLimitAfterUnicodeTrimmingAtEveryDomainAndRequestEntryPoint(int length) {
		String meaningful = "x".repeat(length);
		String padded = WHITESPACE + meaningful + WHITESPACE;
		if (length == 200) {
			assertNormalizedAtEveryEntryPoint(padded, meaningful);
			return;
		}
		assertThatThrownBy(() -> createUser(padded)).isInstanceOf(IllegalArgumentException.class);
		User user = createUser(null);
		assertThatThrownBy(() -> user.replaceDetails("Example User", EmailAddress.of("example@example.com"),
				null, null, TEST_ROLE, padded, Set.of(UserRole.USER))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> user.replaceProfile("Example User", null, null, TEST_ROLE, padded))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> adminRequest(padded)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> profileRequest(padded)).isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = {"\u001c", "\u001d", "\u001e", "\u001f", "\u0085", "\u180e", "\u200b"})
	void preservesCharactersOutsideTheExplicitWhitespaceContract(String meaningful) {
		assertNormalizedAtEveryEntryPoint(meaningful, meaningful);
	}

	@Test
	void countsUtf16CodeUnitsConsistentlyWithFrontendLengthValidation() {
		assertNormalizedAtEveryEntryPoint(WHITESPACE + "😀".repeat(100) + WHITESPACE, "😀".repeat(100));
		assertThatThrownBy(() -> createUser(WHITESPACE + "😀".repeat(100) + "x" + WHITESPACE))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void exposesThePinnedNormalizationPolicyForImportProcessing() {
		assertAll(
				() -> assertThat(SupplierNames.MAX_LENGTH).isEqualTo(200),
				() -> assertThat(SupplierNames.normalize("\u00a0External\u00a0Partners\ufeff"))
						.isEqualTo("External\u00a0Partners"),
				() -> assertThat(SupplierNames.isNormalizationWhitespace('\u00a0')).isTrue(),
				() -> assertThat(SupplierNames.isNormalizationWhitespace('\ufeff')).isTrue(),
				() -> assertThat(SupplierNames.isNormalizationWhitespace('\u001c')).isFalse(),
				() -> assertThat(SupplierNames.isNormalizationWhitespace(0x1f600)).isFalse());
	}

	private static void assertNormalizedAtEveryEntryPoint(String input, String expected) {
		assertAll(
				() -> assertSupplier(createUser(input), expected),
				() -> {
					User user = createUser("Existing Supplier");
					user.replaceDetails("Example User", EmailAddress.of("example@example.com"), null, null, TEST_ROLE,
							input, Set.of(UserRole.USER));
					assertSupplier(user, expected);
				},
				() -> {
					User user = createUser("Existing Supplier");
					user.replaceProfile("Example User", null, null, TEST_ROLE, input);
					assertSupplier(user, expected);
				},
				() -> assertThat(adminRequest(input).toCommand().supplierName()).isEqualTo(expected),
				() -> assertThat(profileRequest(input).toCommand().supplierName()).isEqualTo(expected));
	}

	private static void assertSupplier(User user, String expected) {
		assertThat(user.getSupplierName()).isEqualTo(expected);
		assertThat(user.isContractor()).isEqualTo(expected != null);
	}

	private static User createUser(String supplierName) {
		return User.create("Example User", EmailAddress.of("example@example.com"), null, null, TEST_ROLE,
				supplierName, Set.of(UserRole.USER));
	}

	private static UserRequest adminRequest(String supplierName) {
		return new UserRequest("Example User", "example@example.com", null, null, TEST_ROLE.getId(), supplierName,
				List.of(UserRole.USER));
	}

	private static UserProfileRequest profileRequest(String supplierName) {
		return new UserProfileRequest("Example User", null, null, TEST_ROLE.getId(), supplierName);
	}
}
