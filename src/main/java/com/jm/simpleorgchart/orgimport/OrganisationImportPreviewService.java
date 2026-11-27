package com.jm.simpleorgchart.orgimport;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import com.jm.simpleorgchart.id.UuidV7Generator;
import com.jm.simpleorgchart.importworkflow.ImportProtocolException;
import com.jm.simpleorgchart.importworkflow.ImportProtocolFailure;
import com.jm.simpleorgchart.importworkflow.ImportType;

@Service
public class OrganisationImportPreviewService {
	private final OrganisationImportWorkflowSession session;
	private final OrganisationDataSnapshotReader reader;
	public OrganisationImportPreviewService(OrganisationImportWorkflowSession session, OrganisationDataSnapshotReader reader) {
		this.session = Objects.requireNonNull(session);
		this.reader = Objects.requireNonNull(reader);
	}

	public StoredOrganisationImportWorkflow generate(UUID actorId, UUID draftId, OrganisationImportDraftEtag ifMatch) {
		var draft = session.current(actorId).filter(StoredOrganisationImportDraft.class::isInstance)
				.map(StoredOrganisationImportDraft.class::cast).filter(value -> value.id().equals(draftId))
				.orElseThrow(() -> failure(ImportProtocolFailure.DRAFT_NOT_FOUND));
		if (!OrganisationImportDraftEtag.from(draft).equals(ifMatch.value())
				|| reader.currentRevision() != draft.snapshot().organisationRevision()) throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		if (!new OrganisationImportDraftView(draft).resolutionsComplete()) return draft;
		var preview = evaluate(draft);
		if (!session.replaceDraftIfCurrent(actorId, draftId, draft.version(), preview)) throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		return preview;
	}

	public OrganisationImportPreviewView get(UUID actorId, UUID previewId) {
		var view = view(current(actorId, previewId));
		if (view.stale()) OrganisationDataAudit.logStale();
		return view;
	}
	public OrganisationImportPreviewView view(StoredOrganisationImportPreview preview) {
		return new OrganisationImportPreviewView(preview, reader.currentRevision());
	}

	public OrganisationImportDraftView returnToDraft(UUID actorId, UUID previewId, OrganisationImportPreviewEtag ifMatch) {
		var preview = requireTransition(actorId, previewId, ifMatch);
		var draft = regenerateDraft(preview);
		if (!session.replacePreviewIfCurrent(actorId, preview, draft)) throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		return new OrganisationImportDraftView(draft);
	}

	public StoredOrganisationImportWorkflow revalidate(UUID actorId, UUID previewId, OrganisationImportPreviewEtag ifMatch) {
		var preview = requireTransition(actorId, previewId, ifMatch);
		var draft = regenerateDraft(preview);
		StoredOrganisationImportWorkflow replacement = new OrganisationImportDraftView(draft).resolutionsComplete()
				&& draft.teamColourDecisions().size() == preview.teamColourDecisions().size() ? evaluate(draft) : draft;
		if (!session.replacePreviewIfCurrent(actorId, preview, replacement)) throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		OrganisationDataAudit.logRevalidation(replacement instanceof StoredOrganisationImportDraft ? OrganisationDataAudit.WorkflowKind.DRAFT : OrganisationDataAudit.WorkflowKind.PREVIEW,
				preview.teamColourDecisions().size() - draft.teamColourDecisions().size(), draft.document().people().size(), draft.document().teams().size(), draft.document().jobRoles().size());
		return replacement;
	}

	private StoredOrganisationImportPreview requireTransition(UUID actorId, UUID previewId, OrganisationImportPreviewEtag ifMatch) {
		var preview = current(actorId, previewId);
		if (!OrganisationImportPreviewEtag.from(view(preview)).equals(ifMatch.value())) throw failure(ImportProtocolFailure.PRECONDITION_FAILED);
		if (preview.confirmed()) throw failure(ImportProtocolFailure.PREVIEW_NOT_CONFIRMABLE);
		return preview;
	}

	private StoredOrganisationImportDraft regenerateDraft(StoredOrganisationImportPreview preview) {
		var snapshot = reader.read();
		var plan = new OrganisationCatalogueMergePlanner().plan(preview.document(), snapshot.snapshot(), Map.of());
		Map<String, TeamColourDecision> decisions = new LinkedHashMap<>();
		for (var conflict : plan.teamColourConflicts()) {
			String key = OrganisationDocumentValidator.normalizedKey(conflict.teamName());
			var decision = preview.teamColourDecisions().get(key);
			if (decision != null && decision.currentColour().equals(conflict.currentColour())
					&& decision.importedColour().equals(conflict.importedColour())
					&& OrganisationDocumentValidator.normalizedKey(decision.teamName()).equals(key)) {
				decisions.put(key, new TeamColourDecision(conflict.teamName(), conflict.currentColour(), conflict.importedColour(), decision.resolution()));
			}
		}
		return new StoredOrganisationImportDraft(UuidV7Generator.generate(), preview.actorId(), preview.document(),
				preview.existingEmailStrategy(), snapshot, plan.issues(), plan.teamColourConflicts(), decisions, 0);
	}

	private StoredOrganisationImportPreview evaluate(StoredOrganisationImportDraft draft) {
		var evaluation = new OrganisationImportEngine().evaluate(draft.actorId(), draft.document(), draft.existingEmailStrategy(),
				draft.teamColourDecisions(), draft.snapshot());
		if (evaluation instanceof OrganisationImportEvaluation.Accepted accepted) {
			new OrganisationImportProposalIntegrityValidator().validate(accepted.proposal());
		}
		return new StoredOrganisationImportPreview(UuidV7Generator.generate(), draft.actorId(), draft.document(), draft.existingEmailStrategy(),
				draft.snapshot(), draft.teamColourDecisions(), evaluation, false);
	}

	private StoredOrganisationImportPreview current(UUID actorId, UUID previewId) {
		return session.current(actorId).filter(StoredOrganisationImportPreview.class::isInstance)
				.map(StoredOrganisationImportPreview.class::cast).filter(value -> value.id().equals(previewId))
				.orElseThrow(() -> failure(ImportProtocolFailure.PREVIEW_NOT_FOUND));
	}

	private static ImportProtocolException failure(ImportProtocolFailure failure) {
		return ImportProtocolException.of(ImportType.ORGANISATION, failure);
	}
}
