package com.jm.simpleorgchart.userimport;

import static com.jm.simpleorgchart.user.UserRole.ADMIN;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

final class ImportPreviewRowAssembler {

	List<UserImportRowResult> assemble(
			List<ProcessedImportRow> drafts,
			ProposedOrganisation organisation,
			UserImportSnapshot snapshot,
			List<UserImportIssue> issues) {
		Map<Long, ProposedUser> proposedUsers = proposedUsersByRecord(organisation);
		Map<UUID, ImportUserSnapshot> existingUsers = existingUsersById(snapshot);
		List<UserImportIssue> canonicalIssues = issues.stream().sorted(UserImportIssue.ORDER).toList();
		List<UserImportRowResult> results = new ArrayList<>(drafts.size());
		for (ProcessedImportRow draft : drafts) {
			List<UserImportIssueCode> errorCodes = canonicalIssues.stream()
					.filter(issue -> Objects.equals(issue.recordNumber(), draft.recordNumber()))
					.map(UserImportIssue::code)
					.toList();
			UserImportRowAction action = errorCodes.isEmpty() ? draft.action() : UserImportRowAction.INVALID;
			List<UserImportOverwriteField> overwriteFields = action == UserImportRowAction.REPLACE
					? overwriteFields(draft, proposedUsers, existingUsers)
					: List.of();
			results.add(new UserImportRowResult(draft.recordNumber(), action, draft.existingUserId(), draft.values(),
					overwriteFields, errorCodes));
		}
		return List.copyOf(results);
	}

	private static Map<Long, ProposedUser> proposedUsersByRecord(ProposedOrganisation organisation) {
		Map<Long, ProposedUser> users = new HashMap<>();
		for (ProposedUser user : organisation.users()) {
			if (user.sourceRecord() != null) {
				users.put(user.sourceRecord(), user);
			}
		}
		return users;
	}

	private static Map<UUID, ImportUserSnapshot> existingUsersById(UserImportSnapshot snapshot) {
		Map<UUID, ImportUserSnapshot> users = new HashMap<>();
		for (ImportUserSnapshot user : snapshot.users()) {
			users.put(user.id(), user);
		}
		return users;
	}

	private static List<UserImportOverwriteField> overwriteFields(
			ProcessedImportRow draft,
			Map<Long, ProposedUser> proposedUsers,
			Map<UUID, ImportUserSnapshot> existingUsers) {
		ProposedUser proposed = require(proposedUsers.get(draft.recordNumber()), "Proposed replacement is required");
		ImportUserSnapshot existing = require(existingUsers.get(draft.existingUserId()), "Existing user is required");
		List<UserImportOverwriteField> fields = new ArrayList<>();
		if (!Objects.equals(existing.fullName(), proposed.fullName())) {
			fields.add(UserImportOverwriteField.FULL_NAME);
		}
		if (!Objects.equals(existing.email(), proposed.email())) {
			fields.add(UserImportOverwriteField.EMAIL);
		}
		UserImportReference existingManager = existing.managerId() == null
				? null
				: new UserImportReference.Existing(existing.managerId());
		if (!Objects.equals(existingManager, proposed.manager())) {
			fields.add(UserImportOverwriteField.MANAGER);
		}
		TeamImportReference existingTeam = existing.teamId() == null
				? null
				: new TeamImportReference.Existing(existing.teamId());
		if (!Objects.equals(existingTeam, proposed.team())) {
			fields.add(UserImportOverwriteField.TEAM);
		}
		JobRoleImportReference existingJobRole = existing.jobRoleId() == null
				? null
				: new JobRoleImportReference.Existing(existing.jobRoleId());
		if (!Objects.equals(existingJobRole, proposed.jobRole())) {
			fields.add(UserImportOverwriteField.JOB_ROLE);
		}
		if (!Objects.equals(existing.supplierName(), proposed.supplierName())) {
			fields.add(UserImportOverwriteField.SUPPLIER_NAME);
		}
		if (existing.roles().contains(ADMIN) != proposed.roles().contains(ADMIN)) {
			fields.add(UserImportOverwriteField.ADMINISTRATOR);
		}
		return List.copyOf(fields);
	}

	private static <T> T require(T value, String message) {
		if (value == null) {
			throw new IllegalStateException(message);
		}
		return value;
	}
}
