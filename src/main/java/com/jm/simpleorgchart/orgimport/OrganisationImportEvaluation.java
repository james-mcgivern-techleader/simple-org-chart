package com.jm.simpleorgchart.orgimport;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public sealed interface OrganisationImportEvaluation {
	OrganisationImportReviewFactory.Review review();
	List<OrganisationImportIssue> issues();

	record Accepted(OrganisationImportProposal proposal, OrganisationImportReviewFactory.Review review) implements OrganisationImportEvaluation {
		public Accepted {
			Objects.requireNonNull(proposal, "Proposal is required");
			Objects.requireNonNull(review, "Review is required");
		}
		@Override public List<OrganisationImportIssue> issues() { return List.of(); }
	}

	record Rejected(List<OrganisationImportIssue> issues, OrganisationImportReviewFactory.Review review) implements OrganisationImportEvaluation {
		public Rejected {
			issues = List.copyOf(issues);
			if (issues.isEmpty()) throw new IllegalArgumentException("Rejection requires issues");
			Objects.requireNonNull(review, "Review is required");
		}
	}

	/** Internal review context, never a response DTO: source values need field-level safety filtering. */
	record ReviewInput(OrganisationDocumentV1 document, OrganisationCataloguePlan cataloguePlan,
			Map<Integer, ProposedOrganisationPerson> people, Map<Integer, OrganisationPersonAction> actions,
			Map<Integer, ProposedOrganisationPosition> positions, Map<Integer, OrganisationPositionAction> positionActions,
			OrganisationImportProposal.ExpectedState expectedState, RevisionedOrganisationDataSnapshot baseline) {
		public ReviewInput {
			people = Map.copyOf(people);
			actions = Map.copyOf(actions);
			positions = Map.copyOf(positions);
			positionActions = Map.copyOf(positionActions);
		}
	}
}
