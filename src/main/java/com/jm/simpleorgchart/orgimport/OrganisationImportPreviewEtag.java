package com.jm.simpleorgchart.orgimport;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

import tools.jackson.databind.json.JsonMapper;

public record OrganisationImportPreviewEtag(String value) {
	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	public OrganisationImportPreviewEtag { value = OrganisationImportStrongEtag.parse(value).value(); }
	public static OrganisationImportPreviewEtag parse(String value) { return new OrganisationImportPreviewEtag(value); }

	public static String from(OrganisationImportPreviewView view) {
		// JSON framing preserves field boundaries even when names contain record-like punctuation.
		var representation = new Representation(view.preview().id(), view.preview().snapshot().organisationRevision(),
				view.currentOrganisationRevision(), view.preview().confirmed(), view.preview().existingEmailStrategy(),
				view.preview().evaluation().review());
		try {
			return "\"organisation-preview:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(MAPPER.writeValueAsBytes(representation))) + "\"";
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("Preview ETag digest is unavailable", exception);
		}
	}

	private record Representation(UUID id, long capturedOrganisationRevision, long currentOrganisationRevision,
			boolean confirmed, OrganisationExistingEmailStrategy existingEmailStrategy, OrganisationImportReviewFactory.Review review) { }
}
