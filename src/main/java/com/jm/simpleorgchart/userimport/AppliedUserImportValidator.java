package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Compares the proposal with the complete organisation projection materialized by persistence. */
public final class AppliedUserImportValidator {

	public void validate(UserImportProposal proposal, AppliedUserImportReferences references,
			UserImportSnapshot actual) {
		if (proposal == null || references == null || actual == null) {
			throw invalid();
		}

		Map<UUID, ProposedUser> expectedUsers = expectedUsers(proposal.organisation().users(), references);
		Map<UUID, ImportUserSnapshot> actualUsers = actualUsers(actual.users());
		if (!expectedUsers.keySet().equals(actualUsers.keySet())) {
			throw invalid();
		}

		for (Map.Entry<UUID, ProposedUser> entry : expectedUsers.entrySet()) {
			compare(entry.getValue(), actualUsers.get(entry.getKey()), references);
		}
		validateAdministrator(actual.users());
		validateReportingGraph(actualUsers);
	}

	private static Map<UUID, ProposedUser> expectedUsers(List<ProposedUser> users,
			AppliedUserImportReferences references) {
		Map<UUID, ProposedUser> indexed = new HashMap<>();
		for (ProposedUser user : users) {
			UUID id = references.requireUserId(user.reference());
			if (indexed.putIfAbsent(id, user) != null) {
				throw invalid();
			}
		}
		return indexed;
	}

	private static Map<UUID, ImportUserSnapshot> actualUsers(List<ImportUserSnapshot> users) {
		Map<UUID, ImportUserSnapshot> indexed = new HashMap<>();
		for (ImportUserSnapshot user : users) {
			if (indexed.putIfAbsent(user.id(), user) != null) {
				throw invalid();
			}
		}
		return indexed;
	}

	private static void compare(ProposedUser expected, ImportUserSnapshot actual,
			AppliedUserImportReferences references) {
		UUID managerId = expected.manager() == null ? null : references.requireUserId(expected.manager());
		UUID teamId = expected.team() == null ? null : references.requireTeamId(expected.team());
		UUID jobRoleId = expected.jobRole() == null ? null : references.requireJobRoleId(expected.jobRole());
		if (!Objects.equals(expected.fullName(), actual.fullName())
				|| !Objects.equals(expected.email(), actual.email())
				|| !Objects.equals(managerId, actual.managerId())
				|| !Objects.equals(teamId, actual.teamId())
				|| !Objects.equals(jobRoleId, actual.jobRoleId())
				|| !Objects.equals(expected.supplierName(), actual.supplierName())
				|| !Objects.equals(expected.roles(), actual.roles())
				|| !Objects.equals(expected.onboardingState(), actual.onboardingState())) {
			throw invalid();
		}
	}

	private static void validateAdministrator(List<ImportUserSnapshot> users) {
		if (users.stream().noneMatch(user -> user.roles().contains(ADMIN))) {
			throw invalid();
		}
	}

	private static void validateReportingGraph(Map<UUID, ImportUserSnapshot> users) {
		Map<UUID, VisitState> states = new HashMap<>();
		for (UUID start : users.keySet()) {
			if (states.get(start) == VisitState.COMPLETE) {
				continue;
			}
			List<UUID> path = new ArrayList<>();
			UUID current = start;
			while (current != null && states.get(current) == null) {
				states.put(current, VisitState.ACTIVE);
				path.add(current);
				ImportUserSnapshot user = users.get(current);
				if (user == null) {
					throw invalid();
				}
				current = user.managerId();
			}
			if (current != null && states.get(current) == VisitState.ACTIVE) {
				throw invalid();
			}
			for (UUID id : path) {
				states.put(id, VisitState.COMPLETE);
			}
		}
	}

	private static InvalidUserImportProposalException invalid() {
		return new InvalidUserImportProposalException();
	}

	private enum VisitState {
		ACTIVE,
		COMPLETE
	}
}
