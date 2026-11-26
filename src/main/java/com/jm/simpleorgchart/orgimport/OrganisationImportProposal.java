package com.jm.simpleorgchart.orgimport;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Immutable effects plus the complete expected state and captured baseline for independent validation. */
public record OrganisationImportProposal(
		UUID actorId,
		RevisionedOrganisationDataSnapshot baseline,
		List<ProposedOrganisationTeam> newTeams,
		List<ProposedOrganisationTeam> teamColourUpdates,
		List<ProposedOrganisationJobRole> newJobRoles,
		List<ProposedOrganisationPerson> newPeople,
		List<ProposedOrganisationPerson> replacements,
		List<ProposedOrganisationPerson> skippedPeople,
		List<ProposedOrganisationPerson> unchangedPeople,
		List<ProposedOrganisationPosition> newPositions,
		List<ProposedOrganisationPosition> updatedPositions,
		List<ProposedOrganisationPosition> unchangedPositions,
		ExpectedState expectedState) {

	public OrganisationImportProposal {
		Objects.requireNonNull(actorId, "Actor is required");
		Objects.requireNonNull(baseline, "Baseline is required");
		newTeams = List.copyOf(newTeams);
		teamColourUpdates = List.copyOf(teamColourUpdates);
		newJobRoles = List.copyOf(newJobRoles);
		newPeople = List.copyOf(newPeople);
		replacements = List.copyOf(replacements);
		skippedPeople = List.copyOf(skippedPeople);
		unchangedPeople = List.copyOf(unchangedPeople);
		newPositions = List.copyOf(newPositions);
		updatedPositions = List.copyOf(updatedPositions);
		unchangedPositions = List.copyOf(unchangedPositions);
		Objects.requireNonNull(expectedState, "Expected state is required");
	}

	public record ExpectedState(List<TeamState> teams, List<JobRoleState> jobRoles,
			List<ProposedOrganisationPerson> people, List<ProposedOrganisationPosition> positions) {
		public ExpectedState {
			teams = List.copyOf(teams);
			jobRoles = List.copyOf(jobRoles);
			people = List.copyOf(people);
			positions = List.copyOf(positions);
		}
	}

	public record TeamState(OrganisationImportReference reference, String name, String colour) { }
	public record JobRoleState(OrganisationImportReference reference, String name) { }
}
