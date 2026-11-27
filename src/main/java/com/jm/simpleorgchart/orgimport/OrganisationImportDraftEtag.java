package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.StrongEtagDigest;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

public record OrganisationImportDraftEtag(String value) {
	private static final JsonMapper MAPPER = JsonMapper.builder().build();
	public OrganisationImportDraftEtag { value = StrongEtag.parse(value).value(); }
	public static OrganisationImportDraftEtag parse(String value) { return new OrganisationImportDraftEtag(value); }

	public static String from(StoredOrganisationImportDraft draft) {
		var representation = new Representation(draft.id(), draft.version(), draft.existingEmailStrategy(),
				draft.snapshot().organisationRevision(), draft.issues(), draft.teamColourConflicts(),
				draft.teamColourDecisions().entrySet().stream().sorted(Map.Entry.comparingByKey())
						.map(Map.Entry::getValue).toList());
		byte[] hash = StrongEtagDigest.sha256().digest(MAPPER.writeValueAsBytes(representation));
		return StrongEtagDigest.quotedHex("organisation-draft:", hash);
	}
	private record Representation(UUID id, long version, OrganisationExistingEmailStrategy existingEmailStrategy,
			long capturedOrganisationRevision, List<OrganisationImportIssue> issues,
			List<TeamColourConflict> teamColourConflicts, List<TeamColourDecision> teamColourDecisions) { }
}
