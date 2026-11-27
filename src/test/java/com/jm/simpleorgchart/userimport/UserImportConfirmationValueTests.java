package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HexFormat;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class UserImportConfirmationValueTests {

	private static final UUID PREVIEW = UUID.fromString("019b1234-5678-7000-8000-000000000001");

	@ParameterizedTest
	@ValueSource(strings = { "019b1234-5678-7000-8000-000000000001", "550e8400-e29b-41d4-a716-446655440000",
			"00000000-0000-0000-0000-000000000000" })
	void acceptsCanonicalUuidKeys(String value) {
		assertThat(ImportIdempotencyKey.parse(value).value()).isEqualTo(UUID.fromString(value));
		assertThat(ImportIdempotencyKey.parse(value)).isEqualTo(ImportIdempotencyKey.parse(value));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { " ", "1-1-1-1-1", "019B1234-5678-7000-8000-000000000001",
			"019b1234567870008000000000000001", " 019b1234-5678-7000-8000-000000000001",
			"019b1234-5678-7000-8000-000000000001 ", "{019b1234-5678-7000-8000-000000000001}",
			"not-a-uuid", "019b1234-5678-7000-8000-000000000001\n" })
	void rejectsNoncanonicalUuidKeys(String value) {
		assertThatThrownBy(() -> ImportIdempotencyKey.parse(value)).isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = { "\"preview-one\"", "\"\"", "\"a,b\\c!#$%&'()*+-./:;<=>?@[]^_`{|}~\"", "\"é\"" })
	void acceptsOneStrongEtagWithoutChangingItsExactSpelling(String value) {
		assertThat(StrongEtag.parse(value).value()).isEqualTo(value);
		assertThat(StrongEtag.parse(value)).isEqualTo(StrongEtag.parse(value));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { " ", "*", "W/\"tag\"", "w/\"tag\"", "tag", "\"tag", "tag\"", "\"a\"b\"",
			"\"a\",\"b\"", "\"a\", \"b\"", "\"a\",", " \"a\"", "\"a\" ", "\"a b\"", "\"\"\"", "\"\u0100\"" })
	void rejectsMalformedWeakWildcardAndListEtags(String value) {
		assertThatThrownBy(() -> StrongEtag.parse(value)).isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@MethodSource("controlCharacters")
	void rejectsEveryControlCharacterInsideAnEtag(char control) {
		assertThatThrownBy(() -> StrongEtag.parse("\"a" + control + "b\""))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private static Stream<Character> controlCharacters() {
		return IntStream.rangeClosed(0, 159).filter(Character::isISOControl).mapToObj(value -> (char) value);
	}

	@ParameterizedTest
	@CsvSource({
			"019b1234-5678-7000-8000-000000000001, preview-one, 903891d2ad48ddeb01db58b8350cf3120574b697c25a7ad026433e08f32041fa",
			"019b1234-5678-7000-8000-000000000002, preview-two, fdba704e26eac4c9a36c429f44b8aa008306085bdb6d726b5505e4c4996e3870" })
	void pinsVersionOneLengthFramedSha256Vectors(String previewId, String opaqueTag, String expectedHex) {
		var fingerprint = ConfirmationFingerprint.from(UUID.fromString(previewId),
				StrongEtag.parse('"' + opaqueTag + '"'));
		assertThat(HexFormat.of().formatHex(fingerprint.bytes())).isEqualTo(expectedHex);
	}

	@Test
	void fingerprintsUseContentEqualityAndDefensiveByteCopies() {
		var first = fingerprint(PREVIEW, "\"preview-one\"");
		var same = fingerprint(PREVIEW, "\"preview-one\"");
		byte[] bytes = first.bytes();
		bytes[0] ^= 1;

		assertThat(first.bytes()).hasSize(32).isNotEqualTo(bytes);
		assertThat(first).isEqualTo(same).hasSameHashCodeAs(same);
		assertThat(first).isNotEqualTo(fingerprint(UUID.fromString("019b1234-5678-7000-8000-000000000002"), "\"preview-one\""));
		assertThat(first).isNotEqualTo(fingerprint(PREVIEW, "\"Preview-one\""));
	}

	@Test
	void rejectsMissingFingerprintInputs() {
		assertThatThrownBy(() -> ConfirmationFingerprint.from(null, StrongEtag.parse("\"a\"")))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> ConfirmationFingerprint.from(PREVIEW, null))
				.isInstanceOf(NullPointerException.class);
	}

	@ParameterizedTest
	@CsvSource({ "-1,0,0,0,0", "0,-1,0,0,0", "0,0,-1,0,0", "0,0,0,-1,0", "0,0,0,0,-1" })
	void rejectsEveryNegativeResultField(int users, int updated, int roles, int teams, long revision) {
		assertThatThrownBy(() -> new UserImportConfirmationResult(PREVIEW, users, updated, roles, teams, revision))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void resultRequiresPreviewAndAllowsZeroAndMaximumValues() {
		assertThatThrownBy(() -> new UserImportConfirmationResult(null, 0, 0, 0, 0, 0))
				.isInstanceOf(NullPointerException.class);
		assertThat(new UserImportConfirmationResult(PREVIEW, 0, 0, 0, 0, 0))
				.isEqualTo(new UserImportConfirmationResult(PREVIEW, 0, 0, 0, 0, 0));
		assertThat(new UserImportConfirmationResult(PREVIEW, Integer.MAX_VALUE, Integer.MAX_VALUE,
				Integer.MAX_VALUE, Integer.MAX_VALUE, Long.MAX_VALUE).organisationRevision()).isEqualTo(Long.MAX_VALUE);
	}

	private static ConfirmationFingerprint fingerprint(UUID previewId, String etag) {
		return ConfirmationFingerprint.from(previewId, StrongEtag.parse(etag));
	}
}
