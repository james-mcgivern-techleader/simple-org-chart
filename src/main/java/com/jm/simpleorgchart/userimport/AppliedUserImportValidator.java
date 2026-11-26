package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
		validatePositions(proposal, references, actual);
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
		UUID positionId = expected.position() == null ? null : references.requirePositionId(expected.position());
		if (!Objects.equals(expected.fullName(), actual.fullName())
				|| !Objects.equals(expected.email(), actual.email())
				|| !Objects.equals(positionId, actual.positionId())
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

	private static void validatePositions(UserImportProposal proposal, AppliedUserImportReferences references, UserImportSnapshot actual) {
		Map<UUID, ImportPositionSnapshot> expected = new HashMap<>();
		for (ProposedPosition position : proposal.organisation().positions()) {
			UUID id = references.requirePositionId(position.reference());
			ImportPositionSnapshot value = new ImportPositionSnapshot(id,
					position.manager() == null ? null : references.requirePositionId(position.manager()),
					position.team() == null ? null : references.requireTeamId(position.team()),
					references.requireJobRoleId(position.jobRole()));
			if (expected.putIfAbsent(id, value) != null) {
				throw invalid();
			}
		}
		Map<UUID, ImportPositionSnapshot> positions = new HashMap<>();
		for (ImportPositionSnapshot position : actual.positions()) {
			positions.put(position.id(), position);
		}
		if (!expected.equals(positions)) {
			throw invalid();
		}
		Set<UUID> complete = new HashSet<>();
		for (UUID start : positions.keySet()) {
			if (complete.contains(start)) {
				continue;
			}
			Set<UUID> active = new HashSet<>();
			UUID current = start;
			while (current != null && !complete.contains(current)) {
				if (!active.add(current) || !positions.containsKey(current)) {
					throw invalid();
				}
				current = positions.get(current).managerPositionId();
			}
			complete.addAll(active);
		}
	}

	private static InvalidUserImportProposalException invalid() {
		return new InvalidUserImportProposalException();
	}

}
