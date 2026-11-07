package com.jm.simpleorgchart.orgimport;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public record OrganisationImportPreviewEtag(String value) {
	public OrganisationImportPreviewEtag { value = OrganisationImportStrongEtag.parse(value).value(); }
	public static OrganisationImportPreviewEtag parse(String value) { return new OrganisationImportPreviewEtag(value); }
	public static String from(OrganisationImportPreviewView view) {
		// Each immutable evaluation has a fresh ID. Revision and confirmation alter its visible state.
		String identity = "v1:" + view.preview().id() + ":" + view.preview().snapshot().organisationRevision()
				+ ":" + view.currentOrganisationRevision() + ":" + view.preview().confirmed();
		try {
			return "\"organisation-preview:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(identity.getBytes(StandardCharsets.UTF_8))) + "\"";
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("Preview ETag digest is unavailable", exception);
		}
	}
}
