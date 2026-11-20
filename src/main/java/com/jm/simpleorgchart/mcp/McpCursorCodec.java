package com.jm.simpleorgchart.mcp;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

public final class McpCursorCodec {

	private static final String VERSION = "v1";
	// The tool binding distinguishes person and job-role meanings of these ascending tuple components.
	private static final String ORDERING = "primaryFolded,secondary,id:asc:v1";
	private static final Set<String> PAYLOAD_FIELDS = Set.of("version", "tool", "subjectFingerprint", "limit",
			"revision", "ordering", "orderingKey", "expiresAt");
	private static final Set<String> KEY_FIELDS = Set.of("primaryFolded", "secondary", "id");
	private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
	private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
	private static final JsonMapper JSON = JsonMapper.builder()
			.enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
			.enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

	private final SecretKeySpec key;
	private final Duration ttl;
	private final Clock clock;
	private final SecureRandom random;

	public McpCursorCodec(String encodedKey, Duration ttl, Clock clock, SecureRandom random) {
		byte[] decodedKey;
		try {
			decodedKey = DECODER.decode(encodedKey);
		}
		catch (IllegalArgumentException | NullPointerException exception) {
			throw new IllegalArgumentException("Cursor encryption requires a 32-byte Base64URL key");
		}
		if (decodedKey.length != 32) {
			throw new IllegalArgumentException("Cursor encryption requires a 32-byte Base64URL key");
		}
		if (ttl == null || ttl.isNegative() || ttl.isZero()) {
			throw new IllegalArgumentException("Cursor TTL must be positive");
		}
		this.key = new SecretKeySpec(decodedKey, "AES");
		this.ttl = ttl;
		this.clock = Objects.requireNonNull(clock);
		this.random = Objects.requireNonNull(random);
	}

	public String encode(McpCursor cursor) {
		ObjectNode payload = JSON.createObjectNode();
		payload.put("version", VERSION);
		payload.put("tool", cursor.tool());
		payload.put("subjectFingerprint", cursor.subjectFingerprint());
		payload.put("limit", cursor.limit());
		payload.put("revision", cursor.revision());
		payload.put("ordering", ORDERING);
		ObjectNode orderingKey = payload.putObject("orderingKey");
		orderingKey.put("primaryFolded", cursor.orderingKey().primaryFolded());
		orderingKey.put("secondary", cursor.orderingKey().secondary());
		orderingKey.put("id", cursor.orderingKey().id().toString());
		payload.put("expiresAt", clock.instant().plus(ttl).toString());
		byte[] nonce = new byte[12];
		random.nextBytes(nonce);
		try {
			byte[] encrypted = crypt(Cipher.ENCRYPT_MODE, nonce, JSON.writeValueAsBytes(payload));
			return VERSION + "." + ENCODER.encodeToString(nonce) + "." + ENCODER.encodeToString(encrypted);
		}
		catch (GeneralSecurityException | JacksonException exception) {
			throw new IllegalStateException("Cursor encryption failed");
		}
	}

	public McpCursor decode(String encoded, String tool, String subjectFingerprint, int limit, long currentRevision) {
		McpCursor cursor;
		try {
			if (encoded == null) throw invalidCursor();
			String[] parts = encoded.split("\\.", -1);
			if (parts.length != 3 || !VERSION.equals(parts[0])) throw invalidCursor();
			byte[] nonce = decodePart(parts[1]);
			byte[] ciphertext = decodePart(parts[2]);
			if (nonce.length != 12 || ciphertext.length < 16) throw invalidCursor();
			JsonNode payload = JSON.readTree(crypt(Cipher.DECRYPT_MODE, nonce, ciphertext));
			requireFields(payload, PAYLOAD_FIELDS);
			if (!VERSION.equals(text(payload, "version")) || !ORDERING.equals(text(payload, "ordering"))) {
				throw invalidCursor();
			}
			JsonNode orderingKey = payload.get("orderingKey");
			requireFields(orderingKey, KEY_FIELDS);
			cursor = new McpCursor(text(payload, "tool"), text(payload, "subjectFingerprint"),
					Math.toIntExact(integer(payload, "limit")), integer(payload, "revision"),
					new McpCursor.OrderingKey(text(orderingKey, "primaryFolded"), text(orderingKey, "secondary"),
							UUID.fromString(text(orderingKey, "id"))));
			Instant expiresAt = Instant.parse(text(payload, "expiresAt"));
			if (!cursor.tool().equals(tool) || !cursor.subjectFingerprint().equals(subjectFingerprint)
					|| cursor.limit() != limit || !clock.instant().isBefore(expiresAt)) {
				throw invalidCursor();
			}
		}
		catch (GeneralSecurityException | RuntimeException exception) {
			// Do not retain parser/decryption causes: their diagnostics may contain decrypted PII.
			throw invalidCursor();
		}
		// Revision state is disclosed only after authentication, shape, bindings and expiry all pass.
		if (cursor.revision() != currentRevision) {
			throw new McpToolException(McpErrorCode.STALE_CURSOR);
		}
		return cursor;
	}

	private byte[] crypt(int mode, byte[] nonce, byte[] input) throws GeneralSecurityException {
		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(mode, key, new GCMParameterSpec(128, nonce));
		cipher.updateAAD(VERSION.getBytes(StandardCharsets.US_ASCII));
		return cipher.doFinal(input);
	}

	private static byte[] decodePart(String part) {
		if (part.isEmpty() || !part.matches("[A-Za-z0-9_-]+")) throw invalidCursor();
		byte[] decoded = DECODER.decode(part);
		if (!ENCODER.encodeToString(decoded).equals(part)) throw invalidCursor();
		return decoded;
	}

	private static void requireFields(JsonNode node, Set<String> fields) {
		if (node == null || !node.isObject() || !node.propertyNames().equals(fields)) throw invalidCursor();
	}

	private static String text(JsonNode node, String field) {
		JsonNode value = node.get(field);
		if (!value.isString()) throw invalidCursor();
		return value.asString();
	}

	private static long integer(JsonNode node, String field) {
		JsonNode value = node.get(field);
		if (!value.isIntegralNumber() || !value.canConvertToLong()) throw invalidCursor();
		return value.longValue();
	}

	private static McpToolException invalidCursor() {
		return new McpToolException(McpErrorCode.INVALID_CURSOR);
	}
}
