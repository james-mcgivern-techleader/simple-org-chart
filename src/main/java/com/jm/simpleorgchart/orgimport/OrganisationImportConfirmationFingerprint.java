package com.jm.simpleorgchart.orgimport;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

public final class OrganisationImportConfirmationFingerprint {

	private static final byte INPUT_VERSION = 1;

	private final byte[] digest;

	private OrganisationImportConfirmationFingerprint(byte[] digest) {
		this.digest = digest.clone();
	}

	public static OrganisationImportConfirmationFingerprint from(UUID previewId, OrganisationImportStrongEtag etag) {
		Objects.requireNonNull(previewId, "Preview ID is required");
		Objects.requireNonNull(etag, "ETag is required");
		MessageDigest digest = sha256();
		digest.update(INPUT_VERSION);
		updateFramed(digest, previewId.toString());
		updateFramed(digest, etag.value());
		return new OrganisationImportConfirmationFingerprint(digest.digest());
	}

	public byte[] bytes() {
		return digest.clone();
	}

	@Override
	public boolean equals(Object other) {
		return this == other || other instanceof OrganisationImportConfirmationFingerprint fingerprint
				&& Arrays.equals(digest, fingerprint.digest);
	}

	@Override
	public int hashCode() {
		return Arrays.hashCode(digest);
	}

	private static void updateFramed(MessageDigest digest, String value) {
		byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
		digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
		digest.update(bytes);
	}

	private static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable", exception);
		}
	}
}
