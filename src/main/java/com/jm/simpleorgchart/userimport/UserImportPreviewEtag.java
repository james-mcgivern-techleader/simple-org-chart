package com.jm.simpleorgchart.userimport;

import java.security.MessageDigest;
import java.util.Objects;

import com.jm.simpleorgchart.importworkflow.StrongEtagDigest;

public final class UserImportPreviewEtag {

	private static final byte INPUT_VERSION = 1;
	private static final byte BOOLEAN_FALSE = 0;
	private static final byte BOOLEAN_TRUE = 1;

	private UserImportPreviewEtag() {
	}

	public static String from(UserImportPreviewView view) {
		Objects.requireNonNull(view, "Preview view is required");
		StoredUserImportPreview preview = view.preview();
		MessageDigest digest = StrongEtagDigest.sha256();
		digest.update(INPUT_VERSION);
		StrongEtagDigest.updateUuid(digest, preview.id());
		StrongEtagDigest.updateNullableLong(digest, preview.capturedOrganisationRevision());
		StrongEtagDigest.updateNullableLong(digest, view.currentOrganisationRevision());
		digest.update(preview.confirmed() ? BOOLEAN_TRUE : BOOLEAN_FALSE);
		return StrongEtagDigest.quotedBase64Url(digest.digest());
	}
}
