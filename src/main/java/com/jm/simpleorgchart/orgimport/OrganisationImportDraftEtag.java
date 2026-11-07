package com.jm.simpleorgchart.orgimport;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

public record OrganisationImportDraftEtag(String value) {
	private static final JsonMapper MAPPER = JsonMapper.builder().build();
	public OrganisationImportDraftEtag { value = OrganisationImportStrongEtag.parse(value).value(); }
	public static OrganisationImportDraftEtag parse(String value) { return new OrganisationImportDraftEtag(value); }

	public static String from(StoredOrganisationImportDraft draft) {
		var representation = new Representation(draft.id(), draft.version(), draft.existingEmailStrategy(),
				draft.snapshot().organisationRevision(), draft.issues(), draft.teamColourConflicts(),
				draft.teamColourDecisions().entrySet().stream().sorted(Map.Entry.comparingByKey())
						.map(Map.Entry::getValue).toList());
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(MAPPER.writeValueAsBytes(representation));
			return "\"organisation-draft:" + HexFormat.of().formatHex(hash) + "\"";
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("Draft ETag digest is unavailable", exception);
		}
	}
	private record Representation(UUID id, long version, OrganisationExistingEmailStrategy existingEmailStrategy,
			long capturedOrganisationRevision, List<OrganisationImportIssue> issues,
			List<TeamColourConflict> teamColourConflicts, List<TeamColourDecision> teamColourDecisions) { }
}
