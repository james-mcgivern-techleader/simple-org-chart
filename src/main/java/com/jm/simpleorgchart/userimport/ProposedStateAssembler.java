package com.jm.simpleorgchart.userimport;

import static java.util.Comparator.comparing;
import static java.util.Comparator.comparingLong;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;

final class ProposedStateAssembler {

	ReportingResolution assemble(ResolvedImportCatalogues catalogues, UserImportSnapshot snapshot) {
		Map<UUID, ResolvedImportCandidate> replacements = new HashMap<>();
		Map<UserImportReference, ResolvedImportCandidate> changed = new HashMap<>();
		for (ResolvedImportCandidate candidate : catalogues.candidates()) {
			if (candidate.existingUserId() != null) {
				replacements.put(candidate.existingUserId(), candidate);
			}
			changed.put(reference(candidate), candidate);
		}

		List<ProposedUser> finalUsers = new ArrayList<>();
		snapshot.users().stream().sorted(comparing(ImportUserSnapshot::id)).forEach(user -> {
			ResolvedImportCandidate replacement = replacements.get(user.id());
			finalUsers.add(replacement == null ? retain(user) : fromCandidate(replacement, user.onboardingState()));
		});
		catalogues.candidates().stream()
				.filter(candidate -> candidate.existingUserId() == null)
				.sorted(comparingLong(ResolvedImportCandidate::recordNumber))
				.forEach(candidate -> finalUsers.add(fromCandidate(candidate, UserOnboardingState.PROFILE_PENDING)));

		// Index the complete replacement state before resolving any CSV manager email.
		Map<EmailAddress, UserImportReference> byEmail = new HashMap<>();
		for (ProposedUser user : finalUsers) {
			byEmail.put(user.email(), user.reference());
		}
		List<UserImportIssue> issues = new ArrayList<>();
		List<ProposedUser> resolvedUsers = new ArrayList<>();
		for (ProposedUser user : finalUsers) {
			ResolvedImportCandidate candidate = changed.get(user.reference());
			resolvedUsers.add(candidate == null ? user : withManager(user, resolveManager(candidate, byEmail, issues)));
		}
		validateReportingGraph(resolvedUsers, issues);
		ProposedOrganisation organisation = new ProposedOrganisation(resolvedUsers);
		return issues.isEmpty()
				? new ReportingResolution.Resolved(organisation)
				: new ReportingResolution.Rejected(organisation, issues);
	}

	private static UserImportReference reference(ResolvedImportCandidate candidate) {
		return candidate.existingUserId() == null
				? new UserImportReference.Proposed(candidate.email())
				: new UserImportReference.Existing(candidate.existingUserId());
	}

	private static ProposedUser retain(ImportUserSnapshot user) {
		return new ProposedUser(new UserImportReference.Existing(user.id()), null, user.fullName(), user.email(),
				user.managerId() == null ? null : new UserImportReference.Existing(user.managerId()),
				user.teamId() == null ? null : new TeamImportReference.Existing(user.teamId()),
				user.jobRoleId() == null ? null : new JobRoleImportReference.Existing(user.jobRoleId()),
				user.supplierName(), user.roles(), user.onboardingState());
	}

	private static ProposedUser fromCandidate(ResolvedImportCandidate candidate, UserOnboardingState state) {
		return new ProposedUser(reference(candidate), candidate.recordNumber(), candidate.fullName(), candidate.email(),
				null, candidate.team(), candidate.jobRole(), candidate.supplierName(), candidate.roles(), state);
	}

	private static ProposedUser withManager(ProposedUser user, UserImportReference manager) {
		return new ProposedUser(user.reference(), user.sourceRecord(), user.fullName(), user.email(), manager,
				user.team(), user.jobRole(), user.supplierName(), user.roles(), user.onboardingState());
	}

	private static UserImportReference resolveManager(ResolvedImportCandidate candidate,
			Map<EmailAddress, UserImportReference> byEmail, List<UserImportIssue> issues) {
		if (candidate.managerEmail() == null) {
			return null;
		}
		UserImportReference manager = byEmail.get(candidate.managerEmail());
		if (manager == null) {
			issues.add(issue(UserImportIssueCode.MANAGER_NOT_FOUND, candidate.recordNumber()));
		} else if (manager.equals(reference(candidate))) {
			issues.add(issue(UserImportIssueCode.SELF_MANAGER, candidate.recordNumber()));
			return null;
		}
		return manager;
	}

	private static void validateReportingGraph(List<ProposedUser> users, List<UserImportIssue> issues) {
		Map<UserImportReference, ProposedUser> byReference = new HashMap<>();
		for (ProposedUser user : users) {
			byReference.put(user.reference(), user);
		}
		Map<UserImportReference, VisitState> states = new HashMap<>();
		for (ProposedUser start : users) {
			if (states.containsKey(start.reference())) {
				continue;
			}
			List<ProposedUser> path = new ArrayList<>();
			UserImportReference current = start.reference();
			while (current != null && !states.containsKey(current)) {
				states.put(current, VisitState.ACTIVE);
				ProposedUser user = byReference.get(current);
				path.add(user);
				current = user.manager();
			}
			if (current != null && states.get(current) == VisitState.ACTIVE) {
				issues.add(issue(UserImportIssueCode.REPORTING_CYCLE, cycleRecord(current, byReference)));
			}
			for (ProposedUser user : path) {
				states.put(user.reference(), VisitState.COMPLETE);
			}
		}
	}

	private static Long cycleRecord(UserImportReference start, Map<UserImportReference, ProposedUser> byReference) {
		Long record = null;
		UserImportReference current = start;
		do {
			ProposedUser user = byReference.get(current);
			if (user.sourceRecord() != null && (record == null || user.sourceRecord() < record)) {
				record = user.sourceRecord();
			}
			current = user.manager();
		} while (!current.equals(start));
		return record;
	}

	private static UserImportIssue issue(UserImportIssueCode code, Long record) {
		return new UserImportIssue(code, UserImportIssuePhase.PROPOSED_STATE, record,
				record == null ? null : UserImportField.MANAGER_EMAIL, null, code.message());
	}

	private enum VisitState {
		ACTIVE,
		COMPLETE
	}
}
