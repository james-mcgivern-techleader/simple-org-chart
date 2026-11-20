package com.jm.simpleorgchart.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class McpCursorCodecTests {

	private static final byte[] KEY = new byte[32];
	private static final String ENCODED_KEY = Base64.getUrlEncoder().withoutPadding().encodeToString(KEY);
	private static final String SUBJECT = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
	private static final String TOOL = "search_people_by_name";
	private static final Instant NOW = Instant.parse("2026-11-20T12:00:00Z");
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private final McpCursorCodec codec = codecAt(NOW, new SecureRandom());

	@Test
	void roundTripsOpaqueUrlSafeAuthenticatedEncryption() throws Exception {
		McpCursor cursor = cursor();
		String encoded = codec.encode(cursor);
		assertThat(encoded).matches("v1\\.[A-Za-z0-9_-]{16}\\.[A-Za-z0-9_-]+");
		assertThat(codec.decode(encoded, TOOL, SUBJECT, 25, 7)).isEqualTo(cursor);
		String[] parts = encoded.split("\\.");
		ObjectNode payload = (ObjectNode) JSON.readTree(crypt(Cipher.DECRYPT_MODE,
				Base64.getUrlDecoder().decode(parts[1]), Base64.getUrlDecoder().decode(parts[2]), "v1"));
		assertThat(payload.get("version").asString()).isEqualTo("v1");
		assertThat(payload.get("tool").asString()).isEqualTo(TOOL);
		assertThat(payload.get("subjectFingerprint").asString()).isEqualTo(SUBJECT);
		assertThat(payload.get("limit").asInt()).isEqualTo(25);
		assertThat(payload.get("revision").asLong()).isEqualTo(7);
		assertThat(payload.get("expiresAt").asString()).isEqualTo("2026-11-20T12:15:00Z");
		assertThat(payload.get("ordering").asString()).isEqualTo("primaryFolded,secondary,id:asc:v1");
		assertThat(payload.get("orderingKey").get("primaryFolded").asString()).isEqualTo("alice private");
		assertThat(payload.get("orderingKey").get("secondary").asString()).isEqualTo("alice@example.test");
		assertThat(payload.get("orderingKey").get("id").asString()).isEqualTo(cursor.orderingKey().id().toString());
		assertThat(encoded + cursor + cursor.orderingKey()).doesNotContain("alice private", "alice@example.test",
				"private-team", cursor.orderingKey().id().toString(), SUBJECT);
	}

	@Test
	void generatesFreshNinetySixBitNoncesUsingInjectedRandom() {
		McpCursorCodec controlled = codecAt(NOW, new SecureRandom() {
			private int sequence;
			@Override public void nextBytes(byte[] bytes) {
				assertThat(bytes).hasSize(12);
				java.util.Arrays.fill(bytes, (byte) ++sequence);
			}
		});
		String first = controlled.encode(cursor());
		String second = controlled.encode(cursor());
		assertThat(first).startsWith("v1.AQEBAQEBAQEBAQEB.");
		assertThat(second).startsWith("v1.AgICAgICAgICAgIC.").isNotEqualTo(first);
		assertThat(second.split("\\.")[2]).isNotEqualTo(first.split("\\.")[2]);
		assertThat(codec.decode(second, TOOL, SUBJECT, 25, 7)).isEqualTo(cursor());
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "attacker@example.test", "v2.AAAA.AAAA", "v1.!.AAAA", "v1.AAAA.!",
			"v1.AAAA.AAAA", "v1.AAAAAAAAAAAAAAAA.AA", "v1.AAAAAAAAAAAAAAAA.", "v1.a.b.extra", " v1.a.b" })
	void rejectsMalformedTokensWithoutEchoingInput(String encoded) {
		assertInvalid(encoded, TOOL, SUBJECT, 25, 99);
	}

	@Test
	void rejectsChangesToNonceCiphertextTagAndVersion() {
		String encoded = codec.encode(cursor());
		String[] parts = encoded.split("\\.");
		for (int component : new int[] { 1, 2 }) {
			byte[] bytes = Base64.getUrlDecoder().decode(parts[component]);
			for (int index : new int[] { 0, bytes.length - 1 }) {
				bytes[index] ^= 1;
				String[] modified = parts.clone();
				modified[component] = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
				assertInvalid(String.join(".", modified), TOOL, SUBJECT, 25, 99);
				bytes[index] ^= 1;
			}
		}
		assertInvalid(encoded.replaceFirst("v1", "v2"), TOOL, SUBJECT, 25, 7);
		assertInvalid(encoded + "=", TOOL, SUBJECT, 25, 7);
	}

	@Test
	void bindsToolSubjectAndLimitBeforeConsideringRevision() {
		String encoded = codec.encode(cursor());
		assertInvalid(encoded, "list_team_members", SUBJECT, 25, 99);
		assertInvalid(encoded, TOOL, "0".repeat(64), 25, 99);
		assertInvalid(encoded, TOOL, SUBJECT, 100, 99);
		assertInvalid(encoded, null, SUBJECT, 25, 99);
		assertInvalid(encoded, TOOL, null, 25, 99);
	}

	@Test
	void expiresExactlyAtConfiguredTtlBeforeConsideringRevision() {
		String encoded = codec.encode(cursor());
		assertThat(codecAt(NOW.plusSeconds(899), new SecureRandom()).decode(encoded, TOOL, SUBJECT, 25, 7))
				.isEqualTo(cursor());
		assertSafeError(() -> codecAt(NOW.plusSeconds(900), new SecureRandom())
				.decode(encoded, TOOL, SUBJECT, 25, 99), McpErrorCode.INVALID_CURSOR);
	}

	@Test
	void onlyVerifiedRevisionMismatchIsStale() {
		assertSafeError(() -> codec.decode(codec.encode(cursor()), TOOL, SUBJECT, 25, 8), McpErrorCode.STALE_CURSOR);
	}

	@ParameterizedTest
	@ValueSource(strings = { "version", "tool", "subjectFingerprint", "limit", "revision", "ordering", "orderingKey", "expiresAt" })
	void rejectsMissingAuthenticatedPayloadFields(String field) throws Exception {
		ObjectNode payload = payload();
		payload.remove(field);
		assertInvalid(seal(JSON.writeValueAsBytes(payload), "v1"), TOOL, SUBJECT, 25, 99);
	}

	@ParameterizedTest
	@ValueSource(strings = { "version", "subjectFingerprint", "ordering", "expiresAt" })
	void rejectsInvalidAuthenticatedPayloadValues(String field) throws Exception {
		ObjectNode payload = payload();
		payload.put(field, "attacker@example.test");
		assertInvalid(seal(JSON.writeValueAsBytes(payload), "v1"), TOOL, SUBJECT, 25, 99);
	}

	@Test
	void rejectsInvalidOrderingKeysAndNumericTypes() throws Exception {
		ObjectNode payload = payload();
		((ObjectNode) payload.get("orderingKey")).put("id", "not-a-uuid");
		assertInvalid(seal(JSON.writeValueAsBytes(payload), "v1"), TOOL, SUBJECT, 25, 99);
		payload = payload();
		((ObjectNode) payload.get("orderingKey")).putNull("secondary");
		assertInvalid(seal(JSON.writeValueAsBytes(payload), "v1"), TOOL, SUBJECT, 25, 99);
		payload = payload();
		payload.put("limit", "25");
		assertInvalid(seal(JSON.writeValueAsBytes(payload), "v1"), TOOL, SUBJECT, 25, 99);
		payload = payload();
		payload.put("revision", 7.5);
		assertInvalid(seal(JSON.writeValueAsBytes(payload), "v1"), TOOL, SUBJECT, 25, 99);
	}

	@Test
	void rejectsBadJsonTrailingContentUnknownFieldsAndWrongAad() throws Exception {
		for (String json : new String[] { "attacker@example.test", "null", "[]", "{}",
				JSON.writeValueAsString(payload()) + " {}" }) {
			assertInvalid(seal(json.getBytes(StandardCharsets.UTF_8), "v1"), TOOL, SUBJECT, 25, 99);
		}
		ObjectNode payload = payload();
		payload.put("unexpected", "attacker@example.test");
		assertInvalid(seal(JSON.writeValueAsBytes(payload), "v1"), TOOL, SUBJECT, 25, 99);
		assertInvalid(seal(JSON.writeValueAsBytes(payload()), "v2"), TOOL, SUBJECT, 25, 99);
	}

	private ObjectNode payload() throws Exception {
		String[] parts = codec.encode(cursor()).split("\\.");
		return (ObjectNode) JSON.readTree(crypt(Cipher.DECRYPT_MODE, Base64.getUrlDecoder().decode(parts[1]),
				Base64.getUrlDecoder().decode(parts[2]), "v1"));
	}

	private static String seal(byte[] payload, String aad) throws Exception {
		byte[] nonce = new byte[12];
		return "v1." + Base64.getUrlEncoder().withoutPadding().encodeToString(nonce) + "."
				+ Base64.getUrlEncoder().withoutPadding().encodeToString(crypt(Cipher.ENCRYPT_MODE, nonce, payload, aad));
	}

	private static byte[] crypt(int mode, byte[] nonce, byte[] input, String aad) throws Exception {
		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(mode, new SecretKeySpec(KEY, "AES"), new GCMParameterSpec(128, nonce));
		cipher.updateAAD(aad.getBytes(StandardCharsets.US_ASCII));
		return cipher.doFinal(input);
	}

	private void assertInvalid(String encoded, String tool, String subject, int limit, long revision) {
		assertSafeError(() -> codec.decode(encoded, tool, subject, limit, revision), McpErrorCode.INVALID_CURSOR);
	}

	private static void assertSafeError(Runnable action, McpErrorCode code) {
		assertThatThrownBy(action::run).isInstanceOfSatisfying(McpToolException.class, error -> {
			assertThat(error.code()).isEqualTo(code);
			assertThat(error.getMessage()).isEqualTo(new McpToolException(code).getMessage());
			assertThat(error.toString()).doesNotContain("attacker", "alice", SUBJECT);
			assertThat(error.getCause()).isNull();
		});
	}

	private static McpCursor cursor() {
		return new McpCursor(TOOL, SUBJECT, 25, 7, new McpCursor.OrderingKey("alice private", "alice@example.test",
				UUID.fromString("11111111-2222-3333-4444-555555555555")));
	}

	private static McpCursorCodec codecAt(Instant instant, SecureRandom random) {
		return new McpCursorCodec(ENCODED_KEY, Duration.ofMinutes(15), Clock.fixed(instant, ZoneOffset.UTC), random);
	}
}
