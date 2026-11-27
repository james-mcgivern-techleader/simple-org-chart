package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.StrongEtag;

import static org.assertj.core.api.Assertions.assertThat;
import static com.jm.simpleorgchart.user.UserRole.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import com.jm.simpleorgchart.user.*;

class OrganisationPositionImportTests {
	static final UUID ACTOR = new UUID(0, 1), OTHER = new UUID(0, 2), ROLE = new UUID(0, 3);
	static final UUID ROOT = new UUID(0, 11), CHILD = new UUID(0, 12), VACANT = new UUID(0, 13);
	static RevisionedOrganisationDataSnapshot baseline() {
		return new RevisionedOrganisationDataSnapshot(7, new OrganisationDataSnapshot(List.of(
			new OrganisationDataSnapshot.PersonSnapshot(ACTOR, "Admin", EmailAddress.of("admin@example.com"), null, Set.of(USER, ADMIN), UserOnboardingState.COMPLETE),
			new OrganisationDataSnapshot.PersonSnapshot(OTHER, "Other", EmailAddress.of("other@example.com"), null, Set.of(USER), UserOnboardingState.COMPLETE)),
			List.of(new OrganisationDataSnapshot.PositionSnapshot(ROOT, ROLE, null, null, ACTOR),
				new OrganisationDataSnapshot.PositionSnapshot(CHILD, ROLE, null, ROOT, OTHER),
				new OrganisationDataSnapshot.PositionSnapshot(VACANT, ROLE, null, ROOT, null)),
			List.of(), List.of(new OrganisationDataSnapshot.JobRoleSnapshot(ROLE, "Engineer"))));
	}
	static OrganisationDocumentV1.PositionEntry position(UUID id, UUID manager, String occupant) {
		return new OrganisationDocumentV1.PositionEntry(id.toString(), "Engineer", null, manager == null ? null : manager.toString(), occupant);
	}
	static OrganisationDocumentV1 document(OrganisationDocumentV1.PositionEntry... positions) {
		return new OrganisationDocumentV1(1, List.of(), List.of(), List.of(positions), List.of());
	}
	OrganisationImportEvaluation evaluate(OrganisationDocumentV1 document, OrganisationExistingEmailStrategy strategy) {
		return new OrganisationImportEngine().evaluate(ACTOR, document, strategy, Map.of(), baseline());
	}
	@Test void unchangedExportIsExactNoopIncludingVacancies() {
		var result = evaluate(new OrganisationExportDocumentFactory().create(baseline().snapshot()), OrganisationExistingEmailStrategy.REPLACE);
		assertThat(result.issues()).isEmpty();
		var proposal = ((OrganisationImportEvaluation.Accepted) result).proposal();
		assertThat(proposal.newPeople()).isEmpty();
		assertThat(proposal.replacements()).isEmpty();
	}
	@ParameterizedTest @EnumSource(OrganisationExistingEmailStrategy.class)
	void omittedExistingOccupantCanMoveByAuthoritativePositionDeclarations(OrganisationExistingEmailStrategy strategy) {
		var result = evaluate(document(position(CHILD, ROOT, null), position(VACANT, ROOT, "OTHER@example.com")), strategy);
		assertThat(result.issues()).isEmpty();
	}
	@Test void vacancyAndForwardManagerUseSuppliedUuids() {
		assertThat(evaluate(document(position(new UUID(0, 30), new UUID(0, 31), null),
			position(new UUID(0, 31), ROOT, null)), OrganisationExistingEmailStrategy.ERROR).issues()).isEmpty();
	}
	@ParameterizedTest @EnumSource(OrganisationExistingEmailStrategy.class)
	void positionUpdateReviewIsIndependentOfPersonPolicy(OrganisationExistingEmailStrategy strategy) {
		var document = new OrganisationDocumentV1(1, List.of(), List.of(), List.of(position(CHILD, null, "other@example.com")),
			List.of(new OrganisationDocumentV1.PersonEntry("Changed", "other@example.com", "Supplier", true)));
		var result = evaluate(document, strategy);
		var row = result.review().positions().getFirst();
		assertThat(row.action()).isEqualTo(OrganisationPositionAction.UPDATE);
		assertThat(row.before().managerPositionId()).isEqualTo(ROOT); assertThat(row.after().managerPositionId()).isNull();
		assertThat(row.before().occupantEmail()).isEqualTo("other@example.com");
		assertThat(row.after().occupantEmail()).isEqualTo("other@example.com"); assertThat(row.occupancyChanged()).isFalse();
		if (strategy == OrganisationExistingEmailStrategy.ERROR) assertThat(result.issues()).extracting(OrganisationImportIssue::code).contains(OrganisationImportIssueCode.EMAIL_ALREADY_EXISTS);
		else {
			var proposal = ((OrganisationImportEvaluation.Accepted) result).proposal();
			assertThat(proposal.updatedPositions()).hasSize(1);
			assertThat(proposal.replacements()).hasSize(strategy == OrganisationExistingEmailStrategy.REPLACE ? 1 : 0);
		}
	}

	@Test void previewValidatorAndFingerprintCoverPositionRepresentation() {
		UUID previewId = UUID.randomUUID();
		var first = document(position(VACANT, ROOT, null));
		var second = document(position(VACANT, null, null));
		var a = new StoredOrganisationImportPreview(previewId, ACTOR, first, OrganisationExistingEmailStrategy.SKIP, baseline(), Map.of(), evaluate(first, OrganisationExistingEmailStrategy.SKIP), false);
		var b = new StoredOrganisationImportPreview(previewId, ACTOR, second, OrganisationExistingEmailStrategy.SKIP, baseline(), Map.of(), evaluate(second, OrganisationExistingEmailStrategy.SKIP), false);
		var tagA = StrongEtag.parse(OrganisationImportPreviewEtag.from(new OrganisationImportPreviewView(a, 7)));
		var tagB = StrongEtag.parse(OrganisationImportPreviewEtag.from(new OrganisationImportPreviewView(b, 7)));
		assertThat(tagA).isNotEqualTo(tagB);
		assertThat(ConfirmationFingerprint.from(previewId, tagA)).isNotEqualTo(ConfirmationFingerprint.from(previewId, tagB));
	}

	@Test void previewVacanciesCountRetainedAndDeclaredPositions() {
		var document = document(position(new UUID(0, 40), ROOT, null));
		var evaluation = evaluate(document, OrganisationExistingEmailStrategy.SKIP);
		var preview = new StoredOrganisationImportPreview(UUID.randomUUID(), ACTOR, document, OrganisationExistingEmailStrategy.SKIP, baseline(), Map.of(), evaluation, false);
		var summary = new OrganisationImportPreviewResponseFactory().create(new OrganisationImportPreviewView(preview, 7)).summary();
		assertThat(summary.declaredPositions()).isEqualTo(1); assertThat(summary.createdPositions()).isEqualTo(1);
		assertThat(summary.vacantPositions()).isEqualTo(2);
		assertThat(evaluate(document, OrganisationExistingEmailStrategy.SKIP)).isEqualTo(evaluation);
	}

	@Test void mergedPositionLimitIncludesOmittedPositions() {
		var positions = new ArrayList<>(baseline().snapshot().positions());
		for (int index = positions.size(); index < 1000; index++) positions.add(new OrganisationDataSnapshot.PositionSnapshot(new UUID(1, index), ROLE, null, ROOT, null));
		var original = baseline().snapshot();
		var baseline = new RevisionedOrganisationDataSnapshot(7, new OrganisationDataSnapshot(original.people(), positions, original.teams(), original.jobRoles()));
		var evaluation = new OrganisationImportEngine().evaluate(ACTOR, document(position(new UUID(0, 99), ROOT, null)), OrganisationExistingEmailStrategy.SKIP, Map.of(), baseline);
		assertThat(evaluation.issues()).extracting(OrganisationImportIssue::code).contains(OrganisationImportIssueCode.TOO_MANY_ENTRIES);
	}

	@Test void previewEtagFramesPositionNamesUnambiguously() {
        var a = new OrganisationImportReviewFactory.PositionValues(VACANT, "Engineer, team=Platform", "Sales", null, null, null, true);
        var b = new OrganisationImportReviewFactory.PositionValues(VACANT, "Engineer", "Platform, team=Sales", null, null, null, true);
        assertThat(a.toString()).isEqualTo(b.toString());
        UUID id = UUID.randomUUID();
        var proposal = ((OrganisationImportEvaluation.Accepted) evaluate(document(), OrganisationExistingEmailStrategy.SKIP)).proposal();
        var tags = new ArrayList<String>();
        for (var values : List.of(a, b)) {
            var review = new OrganisationImportReviewFactory.Review(List.of(), List.of(), List.of(),
                List.of(new OrganisationImportReviewFactory.PositionRow(0, "/positions/0", OrganisationPositionAction.UPDATE, null, values, false, List.of())), List.of(), 1, 1);
            var preview = new StoredOrganisationImportPreview(id, ACTOR, document(), OrganisationExistingEmailStrategy.SKIP, baseline(), Map.of(),
                new OrganisationImportEvaluation.Accepted(proposal, review), false);
            tags.add(OrganisationImportPreviewEtag.from(new OrganisationImportPreviewView(preview, 7)));
        }
        assertThat(tags.get(0)).isNotEqualTo(tags.get(1));
    }

	@Test void retainedOccupancyConflictBlocksWholeProposal() {
		var result = evaluate(document(position(VACANT, ROOT, "other@example.com")), OrganisationExistingEmailStrategy.SKIP);
		assertThat(result.issues()).extracting(OrganisationImportIssue::code).contains(OrganisationImportIssueCode.DUPLICATE_OCCUPANT);
	}
	@Test void removingOnlyPositionOfCompletePersonBlocksProposal() {
		assertThat(evaluate(document(position(CHILD, ROOT, null)), OrganisationExistingEmailStrategy.REPLACE))
			.isInstanceOf(OrganisationImportEvaluation.Rejected.class);
	}
	@Test void missingOccupantAndRetainedCycleAreRejected() {
		assertThat(evaluate(document(position(VACANT, ROOT, "missing@example.com")), OrganisationExistingEmailStrategy.SKIP).issues())
			.extracting(OrganisationImportIssue::code).contains(OrganisationImportIssueCode.OCCUPANT_NOT_FOUND);
		assertThat(evaluate(document(position(ROOT, CHILD, "admin@example.com")), OrganisationExistingEmailStrategy.SKIP).issues())
			.extracting(OrganisationImportIssue::code).contains(OrganisationImportIssueCode.REPORTING_CYCLE);
	}
}
