package com.jm.simpleorgchart.userimport;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.jm.simpleorgchart.importworkflow.ImportPreviewState;

public record StoredUserImportPreview(
		UUID id,
		UUID actorId,
		UserImportPreviewSettings settings,
		ParsedImportSource source,
		Long capturedOrganisationRevision,
		List<UserImportRowResult> rows,
		List<UserImportIssue> issues,
		List<UserImportTeamReview> newTeams,
		List<UserImportJobRoleReview> newJobRoles,
		int proposedAdministratorCount,
		Optional<UserImportProposal> proposal,
		boolean confirmed) implements StoredUserImportWorkflow, ImportPreviewState {

	public StoredUserImportPreview {
		Objects.requireNonNull(id, "Preview ID is required");
		Objects.requireNonNull(actorId, "Actor ID is required");
		Objects.requireNonNull(settings, "Preview settings are required");
		if ((source == null) != (capturedOrganisationRevision == null)) {
			throw new IllegalArgumentException("Source and captured revision must either both be present or both be absent");
		}
		if (capturedOrganisationRevision != null && capturedOrganisationRevision < 0) {
			throw new IllegalArgumentException("Captured organisation revision must not be negative");
		}
		rows = List.copyOf(Objects.requireNonNull(rows, "Rows are required"));
		issues = List.copyOf(Objects.requireNonNull(issues, "Issues are required"));
		newTeams = List.copyOf(Objects.requireNonNull(newTeams, "New teams are required"));
		newJobRoles = List.copyOf(Objects.requireNonNull(newJobRoles, "New job roles are required"));
		if (proposedAdministratorCount < 0) {
			throw new IllegalArgumentException("Proposed administrator count must not be negative");
		}
		proposal = Objects.requireNonNull(proposal, "Proposal is required");
	}

	public StoredUserImportPreview(
			UUID id,
			UUID actorId,
			UserImportPreviewSettings settings,
			ParsedImportSource source,
			Long capturedOrganisationRevision,
			List<UserImportRowResult> rows,
			List<UserImportIssue> issues,
			List<UserImportTeamReview> newTeams,
			List<UserImportJobRoleReview> newJobRoles,
			int proposedAdministratorCount,
			Optional<UserImportProposal> proposal) {
		this(id, actorId, settings, source, capturedOrganisationRevision, rows, issues,
				newTeams, newJobRoles, proposedAdministratorCount, proposal, false);
	}

	public StoredUserImportPreview withConfirmed() {
		return new StoredUserImportPreview(id, actorId, settings, source, capturedOrganisationRevision,
				rows, issues, newTeams, newJobRoles, proposedAdministratorCount, proposal, true);
	}

	public boolean valid() {
		return proposal.isPresent();
	}

	public boolean revalidatable() {
		return source != null;
	}

	public int parsedRowCount() {
		return source == null ? 0 : source.rows().size();
	}
}
