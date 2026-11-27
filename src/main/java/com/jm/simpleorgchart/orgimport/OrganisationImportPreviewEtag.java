package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.StrongEtagDigest;

import java.util.UUID;

import tools.jackson.databind.json.JsonMapper;

public record OrganisationImportPreviewEtag(String value) {
	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	public OrganisationImportPreviewEtag { value = StrongEtag.parse(value).value(); }
	public static OrganisationImportPreviewEtag parse(String value) { return new OrganisationImportPreviewEtag(value); }

	public static String from(OrganisationImportPreviewView view) {
		// JSON framing preserves field boundaries even when names contain record-like punctuation.
		var representation = new Representation(view.preview().id(), view.preview().snapshot().organisationRevision(),
				view.currentOrganisationRevision(), view.preview().confirmed(), view.preview().existingEmailStrategy(),
				view.preview().evaluation().review());
		byte[] hash = StrongEtagDigest.sha256().digest(MAPPER.writeValueAsBytes(representation));
		return StrongEtagDigest.quotedHex("organisation-preview:", hash);
	}

	private record Representation(UUID id, long capturedOrganisationRevision, long currentOrganisationRevision,
			boolean confirmed, OrganisationExistingEmailStrategy existingEmailStrategy, OrganisationImportReviewFactory.Review review) { }
}
