package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;
import static com.jm.simpleorgchart.user.UserRole.USER;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.jm.simpleorgchart.user.EmailAddress;

/** Validates the immutable proposal graph without reading or changing persistent state. */
public final class UserImportProposalIntegrityValidator {

	public void validate(UserImportProposal proposal) {
		if (proposal == null) {
			throw invalid();
		}

		Map<UserImportReference, ProposedUser> users = indexUsers(proposal.organisation().users());
		Set<TeamImportReference.Proposed> teams = indexTeams(proposal.newTeams());
		Set<JobRoleImportReference.Proposed> jobRoles = indexJobRoles(proposal.newJobRoles());

		validateChangedUsers(proposal, users);
		Map<PositionImportReference, ProposedPosition> positions = indexPositions(proposal.organisation().positions());
		validateReferences(users, positions, teams, jobRoles);
		validateAdministrator(users.values());
		validateReportingGraph(positions);
	}

	private static Map<UserImportReference, ProposedUser> indexUsers(List<ProposedUser> proposedUsers) {
		Map<UserImportReference, ProposedUser> users = new HashMap<>();
		Set<EmailAddress> emails = new HashSet<>();
		for (ProposedUser user : proposedUsers) {
			if (user == null || !validUserReference(user.reference()) || user.fullName() == null || user.email() == null
					|| user.roles() == null || !user.roles().contains(USER) || user.onboardingState() == null
					|| users.putIfAbsent(user.reference(), user) != null || !emails.add(user.email())) {
				throw invalid();
			}
			if (user.reference() instanceof UserImportReference.Proposed proposed
					&& !proposed.email().equals(user.email())) {
				throw invalid();
			}
		}
		return users;
	}

	private static Set<TeamImportReference.Proposed> indexTeams(List<ProposedTeam> proposedTeams) {
		Set<TeamImportReference.Proposed> teams = new HashSet<>();
		for (ProposedTeam team : proposedTeams) {
			if (team == null || team.reference() == null || team.reference().normalizedKey() == null
					|| team.name() == null || team.colour() == null
					|| !teams.add(team.reference())) {
				throw invalid();
			}
		}
		return teams;
	}

	private static Set<JobRoleImportReference.Proposed> indexJobRoles(List<ProposedJobRole> proposedJobRoles) {
		Set<JobRoleImportReference.Proposed> jobRoles = new HashSet<>();
		for (ProposedJobRole jobRole : proposedJobRoles) {
			if (jobRole == null || jobRole.reference() == null || jobRole.reference().normalizedKey() == null
					|| jobRole.name() == null
					|| !jobRoles.add(jobRole.reference())) {
				throw invalid();
			}
		}
		return jobRoles;
	}

	private static void validateChangedUsers(UserImportProposal proposal,
			Map<UserImportReference, ProposedUser> users) {
		Set<ProposedUser> expectedNewUsers = new HashSet<>();
		Set<ProposedUser> expectedReplacements = new HashSet<>();
		Set<Long> sourceRecords = new HashSet<>();
		for (ProposedUser user : users.values()) {
			if (user.sourceRecord() == null) {
				if (user.reference() instanceof UserImportReference.Proposed) {
					throw invalid();
				}
				continue;
			}
			if (!sourceRecords.add(user.sourceRecord())) {
				throw invalid();
			}
			if (user.reference() instanceof UserImportReference.Proposed) {
				expectedNewUsers.add(user);
			} else {
				expectedReplacements.add(user);
			}
		}
		if (!exactMembers(proposal.newUsers(), expectedNewUsers)
				|| !exactMembers(proposal.replacements(), expectedReplacements)) {
			throw invalid();
		}
	}

	private static boolean exactMembers(List<ProposedUser> actual, Set<ProposedUser> expected) {
		return actual.size() == expected.size() && new HashSet<>(actual).equals(expected);
	}

	private static Map<PositionImportReference, ProposedPosition> indexPositions(List<ProposedPosition> values) {
		Map<PositionImportReference, ProposedPosition> positions = new HashMap<>();
		for (ProposedPosition position : values) {
			if (position == null || !validPositionReference(position.reference())
					|| positions.putIfAbsent(position.reference(), position) != null) {
				throw invalid();
			}
		}
		return positions;
	}

	private static void validateReferences(Map<UserImportReference, ProposedUser> users,
			Map<PositionImportReference, ProposedPosition> positions,
			Set<TeamImportReference.Proposed> teams, Set<JobRoleImportReference.Proposed> jobRoles) {
		Set<PositionImportReference> occupied = new HashSet<>();
		for (ProposedUser user : users.values()) {
			if (user.reference() instanceof UserImportReference.Proposed
					&& !(user.position() instanceof PositionImportReference.Proposed)) {
				throw invalid();
			}
			if (user.position() == null) {
				continue;
			}
			ProposedPosition position = positions.get(user.position());
			if (position == null || !occupied.add(user.position()) || !Objects.equals(position.sourceRecord(), user.sourceRecord())) {
				throw invalid();
			}
			if (user.position() instanceof PositionImportReference.Proposed proposed
					&& (!proposed.occupantEmail().equals(user.email()) || user.sourceRecord() == null)) {
				throw invalid();
			}
		}
		for (ProposedPosition position : positions.values()) {
			if (position.sourceRecord() != null && !occupied.contains(position.reference())) {
				throw invalid();
			}
			if (position.reference() instanceof PositionImportReference.Proposed && (position.sourceRecord() == null
					|| !occupied.contains(position.reference()))) {
				throw invalid();
			}
			if (position.manager() != null && (!validPositionReference(position.manager()) || !positions.containsKey(position.manager()))) {
				throw invalid();
			}
			if (position.team() != null && !validTeamReference(position.team())) {
				throw invalid();
			}
			if (position.team() instanceof TeamImportReference.Proposed proposed && !teams.contains(proposed)) {
				throw invalid();
			}
			if (!validJobRoleReference(position.jobRole())) {
				throw invalid();
			}
			if (position.jobRole() instanceof JobRoleImportReference.Proposed proposed && !jobRoles.contains(proposed)) {
				throw invalid();
			}
		}
	}

	private static boolean validPositionReference(PositionImportReference reference) {
		return reference instanceof PositionImportReference.Existing e && e.id() != null
				|| reference instanceof PositionImportReference.Proposed p && p.occupantEmail() != null;
	}

	private static boolean validUserReference(UserImportReference reference) {
		return reference instanceof UserImportReference.Existing existing && existing.id() != null
				|| reference instanceof UserImportReference.Proposed proposed && proposed.email() != null;
	}

	private static boolean validTeamReference(TeamImportReference reference) {
		return reference instanceof TeamImportReference.Existing existing && existing.id() != null
				|| reference instanceof TeamImportReference.Proposed proposed && proposed.normalizedKey() != null;
	}

	private static boolean validJobRoleReference(JobRoleImportReference reference) {
		return reference instanceof JobRoleImportReference.Existing existing && existing.id() != null
				|| reference instanceof JobRoleImportReference.Proposed proposed && proposed.normalizedKey() != null;
	}

	private static void validateAdministrator(Iterable<ProposedUser> users) {
		for (ProposedUser user : users) {
			if (user.roles().contains(ADMIN)) {
				return;
			}
		}
		throw invalid();
	}

	private static void validateReportingGraph(Map<PositionImportReference, ProposedPosition> positions) {
		Map<PositionImportReference, VisitState> states = new HashMap<>();
		for (PositionImportReference start : positions.keySet()) {
			if (states.get(start) == VisitState.COMPLETE) {
				continue;
			}
			List<PositionImportReference> path = new ArrayList<>();
			PositionImportReference current = start;
			while (current != null && states.get(current) == null) {
				states.put(current, VisitState.ACTIVE);
				path.add(current);
				current = positions.get(current).manager();
			}
			if (current != null && states.get(current) == VisitState.ACTIVE) {
				throw invalid();
			}
			for (PositionImportReference reference : path) {
				states.put(reference, VisitState.COMPLETE);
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
