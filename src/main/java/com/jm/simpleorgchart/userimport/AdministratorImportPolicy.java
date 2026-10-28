package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jm.simpleorgchart.user.UserRole;

final class AdministratorImportPolicy {

	List<UserImportIssue> validate(UUID actorId, UserImportSnapshot snapshot,
			List<ResolvedImportCandidate> candidates) {
		Map<UUID, Set<UserRole>> finalExistingRoles = new HashMap<>();
		for (ImportUserSnapshot user : snapshot.users()) {
			finalExistingRoles.put(user.id(), user.roles());
		}
		boolean actorWasAdministrator = finalExistingRoles.get(actorId).contains(ADMIN);
		boolean newAdministrator = false;
		List<UserImportIssue> issues = new ArrayList<>();
		for (ResolvedImportCandidate candidate : candidates) {
			if (actorWasAdministrator && actorId.equals(candidate.existingUserId())
					&& !candidate.roles().contains(ADMIN)) {
				issues.add(issue(UserImportIssueCode.SELF_ADMIN_CHANGE_NOT_ALLOWED, candidate.recordNumber(),
						UserImportField.IS_ADMIN));
			}
			if (candidate.existingUserId() == null) {
				newAdministrator |= candidate.roles().contains(ADMIN);
			} else {
				finalExistingRoles.put(candidate.existingUserId(), candidate.roles());
			}
		}
		if (!newAdministrator && finalExistingRoles.values().stream().noneMatch(roles -> roles.contains(ADMIN))) {
			issues.add(issue(UserImportIssueCode.ADMINISTRATOR_REQUIRED, null, null));
		}
		return List.copyOf(issues);
	}

	private static UserImportIssue issue(UserImportIssueCode code, Long record, UserImportField field) {
		return new UserImportIssue(code, UserImportIssuePhase.PROPOSED_STATE, record, field, null, code.message());
	}
}
