package com.jm.simpleorgchart.importworkflow;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

public final class StrongEtagDigest {

	private static final byte ABSENT = 0;
	private static final byte PRESENT = 1;

	private StrongEtagDigest() {
	}

	public static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		}
		catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable", exception);
		}
	}

	public static void updateUuid(MessageDigest digest, UUID id) {
		Objects.requireNonNull(digest, "Digest is required");
		Objects.requireNonNull(id, "UUID is required");
		digest.update(ByteBuffer.allocate(16)
				.putLong(id.getMostSignificantBits())
				.putLong(id.getLeastSignificantBits())
				.array());
	}

	public static void updateNullableLong(MessageDigest digest, Long value) {
		Objects.requireNonNull(digest, "Digest is required");
		if (value == null) {
			digest.update(ABSENT);
			return;
		}
		digest.update(PRESENT);
		digest.update(ByteBuffer.allocate(Long.BYTES).putLong(value).array());
	}

	public static String quotedBase64Url(byte[] digest) {
		Objects.requireNonNull(digest, "Digest bytes are required");
		return '"' + Base64.getUrlEncoder().withoutPadding().encodeToString(digest) + '"';
	}

	public static String quotedHex(String prefix, byte[] digest) {
		Objects.requireNonNull(prefix, "ETag prefix is required");
		Objects.requireNonNull(digest, "Digest bytes are required");
		return '"' + prefix + HexFormat.of().formatHex(digest) + '"';
	}
}
