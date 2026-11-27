package com.jm.simpleorgchart.orgimport;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import com.jm.simpleorgchart.id.UuidV7Generator;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;
import com.jm.simpleorgchart.importworkflow.ImportType;

@Service
public class OrganisationImportDraftService {
	private final OrganisationImportWorkflowSession session;
	private final OrganisationDataSnapshotReader snapshotReader;
	private final OrganisationJsonParser parser = new OrganisationJsonParser();

	public OrganisationImportDraftService(OrganisationImportWorkflowSession session, OrganisationDataSnapshotReader snapshotReader) {
		this.session = Objects.requireNonNull(session);
		this.snapshotReader = Objects.requireNonNull(snapshotReader);
	}

	public OrganisationImportDraftView create(UUID actorId, byte[] jsonBytes, OrganisationExistingEmailStrategy strategy) {
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(strategy, "Existing email strategy is required");
		long expectedSessionVersion = session.version();
		OrganisationJsonParseResult parsed;
		try {
			parsed = parser.parse(jsonBytes);
		} finally {
			Arrays.fill(jsonBytes, (byte) 0);
		}
		if (parsed instanceof OrganisationJsonParseResult.Rejected rejected) {
			OrganisationDataAudit.logUpload(OrganisationDataAudit.Outcome.REJECTED, rejected.issues(), 0, 0, 0);
			throw new InvalidDraftException(rejected.issues());
		}
		var document = ((OrganisationJsonParseResult.Accepted) parsed).document();
		var snapshot = snapshotReader.read();
		var plan = new OrganisationCatalogueMergePlanner().plan(document, snapshot.snapshot(), Map.of());
		var draft = new StoredOrganisationImportDraft(UuidV7Generator.generate(), actorId, document, strategy,
				snapshot, plan.issues(), plan.teamColourConflicts(), Map.of(), 0);
		if (!session.replaceIfUnchanged(actorId, expectedSessionVersion, draft)) {
			throw failure(ImportProtocolFailure.WORKFLOW_CHANGED);
		}
		OrganisationDataAudit.logUpload(OrganisationDataAudit.Outcome.COMPLETED, draft.issues(),
				document.people().size(), document.teams().size(), document.jobRoles().size());
		return view(draft);
	}

	public Optional<StoredOrganisationImportWorkflow> currentWorkflow(UUID actorId) {
		return session.current(actorId);
	}

	public OrganisationImportDraftView get(UUID actorId, UUID draftId) {
		return view(current(actorId, draftId));
	}

	public OrganisationImportDraftView updateResolutions(UUID actorId, UUID draftId, OrganisationImportDraftEtag ifMatch,
			OrganisationExistingEmailStrategy strategy, List<TeamColourDecision> decisions) {
		Objects.requireNonNull(ifMatch, "Draft ETag is required");
		Objects.requireNonNull(strategy, "Existing email strategy is required");
		Objects.requireNonNull(decisions, "Team colour decisions are required");
		var current = current(actorId, draftId);
		if (!ifMatch.value().equals(OrganisationImportDraftEtag.from(current))) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		Map<String, TeamColourDecision> saved = new LinkedHashMap<>();
		for (var decision : decisions) {
			if (decision == null || current.teamColourConflicts().stream().noneMatch(decision::matches)
					|| saved.putIfAbsent(OrganisationDocumentValidator.normalizedKey(decision.teamName()), decision) != null) {
				throw new IllegalArgumentException("Team colour decisions must uniquely match captured conflicts");
			}
		}
		var replacement = new StoredOrganisationImportDraft(current.id(), actorId, current.document(), strategy,
				current.snapshot(), current.issues(), current.teamColourConflicts(), saved, Math.incrementExact(current.version()));
		if (!session.replaceDraftIfCurrent(actorId, draftId, current.version(), replacement)) {
			throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		}
		OrganisationDataAudit.logColourDecisions((int) saved.values().stream().filter(d -> d.resolution() == TeamColourResolution.KEEP_CURRENT).count(),
				(int) saved.values().stream().filter(d -> d.resolution() == TeamColourResolution.USE_IMPORTED).count());
		return view(replacement);
	}

	OrganisationImportDraftView view(StoredOrganisationImportDraft draft) {
		return new OrganisationImportDraftView(draft);
	}
	private StoredOrganisationImportDraft current(UUID actorId, UUID draftId) {
		return session.current(actorId).filter(StoredOrganisationImportDraft.class::isInstance)
				.map(StoredOrganisationImportDraft.class::cast).filter(d -> d.id().equals(draftId))
				.orElseThrow(() -> failure(ImportProtocolFailure.DRAFT_NOT_FOUND));
	}

	private static ImportProtocolException failure(ImportProtocolFailure failure) {
		return ImportProtocolException.of(ImportType.ORGANISATION, failure);
	}

	public static final class InvalidDraftException extends RuntimeException {
		private final List<OrganisationImportIssue> issues;
		private InvalidDraftException(List<OrganisationImportIssue> issues) {
			super("Organisation import draft is invalid");
			this.issues = List.copyOf(issues);
		}
		public List<OrganisationImportIssue> issues() {
			return issues;
		}
	}
}
