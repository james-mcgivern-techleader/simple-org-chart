package com.jm.simpleorgchart.importworkflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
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

class ImportProtocolValueTests {

	private static final UUID ACTOR_ID = UUID.fromString("019b1234-5678-7000-8000-000000000010");
	private static final UUID PREVIEW_ID = UUID.fromString("019b1234-5678-7000-8000-000000000001");
	private static final UUID KEY_ID = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");

	@ParameterizedTest
	@ValueSource(strings = { "019b1234-5678-7000-8000-000000000001", "550e8400-e29b-41d4-a716-446655440000",
			"00000000-0000-0000-0000-000000000000", "80000000-0000-0000-0000-000000000001",
			"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee" })
	void parsesOnlyCanonicalLowercaseUuidValues(String value) {
		assertThat(CanonicalUuid.parse(value, "Invalid ID")).isEqualTo(UUID.fromString(value));
		assertThat(ImportIdempotencyKey.parse(value).value()).isEqualTo(UUID.fromString(value));
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { " ", "1-1-1-1-1", "019B1234-5678-7000-8000-000000000001",
			"019b1234567870008000000000000001", " 019b1234-5678-7000-8000-000000000001",
			"019b1234-5678-7000-8000-000000000001 ", "{019b1234-5678-7000-8000-000000000001}",
			"not-a-uuid", "019b1234-5678-7000-8000-000000000001\n" })
	void rejectsNoncanonicalUuidValues(String value) {
		assertThatThrownBy(() -> CanonicalUuid.parse(value, "Invalid ID"))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ImportIdempotencyKey.parse(value))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = { "\"preview-one\"", "\"\"", "\"a,b\\c!#$%&'()*+-./:;<=>?@[]^_`{|}~\"", "\"é\"" })
	void preservesOneStrongEtagExactly(String value) {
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
	void rejectsEveryIsoControlCharacterInsideAnEtag(char control) {
		assertThatThrownBy(() -> StrongEtag.parse("\"a" + control + "b\""))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private static Stream<Character> controlCharacters() {
		return IntStream.rangeClosed(Character.MIN_VALUE, Character.MAX_VALUE)
				.filter(Character::isISOControl)
				.mapToObj(value -> (char) value);
	}

	@ParameterizedTest
	@CsvSource({
			"019b1234-5678-7000-8000-000000000001, preview-one, 903891d2ad48ddeb01db58b8350cf3120574b697c25a7ad026433e08f32041fa",
			"019b1234-5678-7000-8000-000000000002, preview-two, fdba704e26eac4c9a36c429f44b8aa008306085bdb6d726b5505e4c4996e3870" })
	void pinsVersionOneLengthFramedConfirmationFingerprints(String previewId, String opaqueTag, String expectedHex) {
		var fingerprint = ConfirmationFingerprint.from(UUID.fromString(previewId), StrongEtag.parse('"' + opaqueTag + '"'));

		assertThat(HexFormat.of().formatHex(fingerprint.bytes())).isEqualTo(expectedHex);
	}

	@Test
	void fingerprintsUseContentEqualityAndDefensiveCopies() {
		var first = ConfirmationFingerprint.from(PREVIEW_ID, StrongEtag.parse("\"preview-one\""));
		var same = ConfirmationFingerprint.from(PREVIEW_ID, StrongEtag.parse("\"preview-one\""));
		byte[] changedCopy = first.bytes();
		changedCopy[0] ^= 1;

		assertThat(first.bytes()).hasSize(32).isNotEqualTo(changedCopy);
		assertThat(first).isEqualTo(same).hasSameHashCodeAs(same);
		assertThat(first).isNotEqualTo(ConfirmationFingerprint.from(
				UUID.fromString("019b1234-5678-7000-8000-000000000002"), StrongEtag.parse("\"preview-one\"")));
	}

	@Test
	void confirmationValuesRejectMissingRequiredInputs() {
		assertThatThrownBy(() -> ConfirmationFingerprint.from(null, StrongEtag.parse("\"tag\"")))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> ConfirmationFingerprint.from(PREVIEW_ID, null))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> new ImportConfirmationOutcome<>(null, true))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> new ConfirmationReceiptId(null, KEY_ID))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> new ConfirmationReceiptId(ACTOR_ID, null))
				.isInstanceOf(NullPointerException.class);
	}

	@Test
	void receiptIdsUseActorAndIdempotencyKeyValueEquality() {
		var first = new ConfirmationReceiptId(ACTOR_ID, KEY_ID);
		var same = new ConfirmationReceiptId(ACTOR_ID, KEY_ID);

		assertThat(first).isEqualTo(same).hasSameHashCodeAs(same);
		assertThat(first).isNotEqualTo(new ConfirmationReceiptId(PREVIEW_ID, KEY_ID));
		assertThat(first).isNotEqualTo(new ConfirmationReceiptId(ACTOR_ID, PREVIEW_ID));
	}

	@Test
	void digestHelpersUseStableSha256AndWireEncodings() {
		byte[] digest = StrongEtagDigest.sha256().digest("abc".getBytes(StandardCharsets.UTF_8));

		assertThat(StrongEtagDigest.quotedBase64Url(digest))
				.isEqualTo("\"ungWv48Bz-pBQUDeXa4iI7ADYaOWF3qctBD_YfIAFa0\"");
		assertThat(StrongEtagDigest.quotedHex("prefix:", digest))
				.isEqualTo("\"prefix:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad\"");
	}
}
