package com.jm.simpleorgchart.userimport;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;

public final class UserImportPreviewEtag {

	private static final byte INPUT_VERSION = 1;
	private static final byte REVISION_ABSENT = 0;
	private static final byte REVISION_PRESENT = 1;
	private static final byte BOOLEAN_FALSE = 0;
	private static final byte BOOLEAN_TRUE = 1;

	private UserImportPreviewEtag() {
	}

	public static String from(UserImportPreviewView view) {
		Objects.requireNonNull(view, "Preview view is required");
		StoredUserImportPreview preview = view.preview();
		MessageDigest digest = sha256();
		digest.update(INPUT_VERSION);
		updateUuid(digest, preview.id());
		updateRevision(digest, preview.capturedOrganisationRevision());
		updateRevision(digest, view.currentOrganisationRevision());
		digest.update(preview.confirmed() ? BOOLEAN_TRUE : BOOLEAN_FALSE);
		return '"' + Base64.getUrlEncoder().withoutPadding().encodeToString(digest.digest()) + '"';
	}

	private static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is unavailable", exception);
		}
	}

	private static void updateUuid(MessageDigest digest, UUID id) {
		digest.update(ByteBuffer.allocate(16)
				.putLong(id.getMostSignificantBits())
				.putLong(id.getLeastSignificantBits())
				.array());
	}

	private static void updateRevision(MessageDigest digest, Long revision) {
		if (revision == null) {
			digest.update(REVISION_ABSENT);
			return;
		}
		digest.update(REVISION_PRESENT);
		digest.update(ByteBuffer.allocate(Long.BYTES).putLong(revision).array());
	}
}
