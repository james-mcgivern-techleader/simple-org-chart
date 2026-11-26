package com.jm.simpleorgchart.userimport;

import static java.util.Comparator.comparing;
import static java.util.Comparator.comparingLong;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
		List<ProposedUser> users = new ArrayList<>();
		snapshot.users().stream().sorted(comparing(ImportUserSnapshot::id)).forEach(user -> {
			ResolvedImportCandidate replacement = replacements.get(user.id());
			PositionImportReference position = user.positionId() == null ? null : new PositionImportReference.Existing(user.positionId());
			users.add(replacement == null
					? new ProposedUser(new UserImportReference.Existing(user.id()), null, user.fullName(), user.email(),
							position, user.supplierName(), user.roles(), user.onboardingState())
					: fromCandidate(replacement, position, user.onboardingState()));
		});
		catalogues.candidates().stream().filter(c -> c.existingUserId() == null)
				.sorted(comparingLong(ResolvedImportCandidate::recordNumber))
				.forEach(c -> users.add(fromCandidate(c, null, UserOnboardingState.PROFILE_PENDING)));
		Map<EmailAddress, ProposedUser> byEmail = new HashMap<>();
		for (ProposedUser user : users) {
			byEmail.put(user.email(), user);
		}
		Map<PositionImportReference, ProposedPosition> positions = new LinkedHashMap<>();
		snapshot.positions().stream().sorted(comparing(ImportPositionSnapshot::id)).forEach(p -> {
			PositionImportReference reference = new PositionImportReference.Existing(p.id());
			positions.put(reference, new ProposedPosition(reference, null,
					p.managerPositionId() == null ? null : new PositionImportReference.Existing(p.managerPositionId()),
					p.teamId() == null ? null : new TeamImportReference.Existing(p.teamId()),
							new JobRoleImportReference.Existing(p.jobRoleId())));
		});
		List<UserImportIssue> issues = new ArrayList<>();
		for (ProposedUser user : users) {
			ResolvedImportCandidate candidate = changed.get(user.reference());
			if (candidate == null) {
				continue;
			}
			PositionImportReference manager = null;
			if (candidate.managerEmail() != null) {
				ProposedUser target = byEmail.get(candidate.managerEmail());
				if (target == null || target.position() == null) {
					issues.add(issue(UserImportIssueCode.MANAGER_NOT_FOUND, candidate.recordNumber()));
				}
				else if (target.reference().equals(user.reference())) {
					issues.add(issue(UserImportIssueCode.SELF_MANAGER, candidate.recordNumber()));
				}
				else manager = target.position();
			}
			positions.put(user.position(), new ProposedPosition(user.position(), user.sourceRecord(), manager,
					candidate.team(), candidate.jobRole()));
		}
		validateReportingGraph(positions, issues);
		ProposedOrganisation organisation = new ProposedOrganisation(users, List.copyOf(positions.values()));
		return issues.isEmpty() ? new ReportingResolution.Resolved(organisation) : new ReportingResolution.Rejected(organisation, issues);
	}

	private static UserImportReference reference(ResolvedImportCandidate c) {
		return c.existingUserId() == null ? new UserImportReference.Proposed(c.email()) : new UserImportReference.Existing(c.existingUserId());
	}

	private static ProposedUser fromCandidate(ResolvedImportCandidate c, PositionImportReference position, UserOnboardingState state) {
		return new ProposedUser(reference(c), c.recordNumber(), c.fullName(), c.email(),
				position == null ? new PositionImportReference.Proposed(c.email()) : position, c.supplierName(), c.roles(), state);
	}

	private static void validateReportingGraph(Map<PositionImportReference, ProposedPosition> positions, List<UserImportIssue> issues) {
		Set<PositionImportReference> complete = new HashSet<>();
		for (PositionImportReference start : positions.keySet()) {
			if (complete.contains(start)) {
				continue;
			}
			Set<PositionImportReference> active = new HashSet<>();
			PositionImportReference current = start;
			while (current != null && !complete.contains(current) && active.add(current)) {
				current = positions.get(current).manager();
			}
			if (current != null && active.contains(current)) {
				PositionImportReference cycle = current;
				Long record = null;
				do {
					ProposedPosition p = positions.get(current);
					if (p.sourceRecord() != null && (record == null || p.sourceRecord() < record)) {
						record = p.sourceRecord();
					}
					current = p.manager();
				} while (!cycle.equals(current));
				issues.add(issue(UserImportIssueCode.REPORTING_CYCLE, record));
			}
			complete.addAll(active);
		}
	}

	private static UserImportIssue issue(UserImportIssueCode code, Long record) {
		return new UserImportIssue(code, UserImportIssuePhase.PROPOSED_STATE, record,
				record == null ? null : UserImportField.MANAGER_EMAIL, null, code.message());
	}
}
