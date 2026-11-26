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
					? overwriteFields(draft, proposedUsers, existingUsers, organisation, snapshot)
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
			Map<UUID, ImportUserSnapshot> existingUsers, ProposedOrganisation organisation, UserImportSnapshot snapshot) {
		ProposedUser proposed = require(proposedUsers.get(draft.recordNumber()), "Proposed replacement is required");
		ImportUserSnapshot existing = require(existingUsers.get(draft.existingUserId()), "Existing user is required");
		List<UserImportOverwriteField> fields = new ArrayList<>();
		if (!Objects.equals(existing.fullName(), proposed.fullName())) {
			fields.add(UserImportOverwriteField.FULL_NAME);
		}
		if (!Objects.equals(existing.email(), proposed.email())) {
			fields.add(UserImportOverwriteField.EMAIL);
		}
		ImportPositionSnapshot oldPosition = snapshot.positions().stream().filter(p -> p.id().equals(existing.positionId())).findFirst().orElse(null);
		ProposedPosition position = organisation.findPosition(proposed.position()).orElseThrow();
		PositionImportReference oldManager = oldPosition == null
				|| oldPosition.managerPositionId() == null ? null : new PositionImportReference.Existing(oldPosition.managerPositionId());
		if (!Objects.equals(oldManager, position.manager())) {
			fields.add(UserImportOverwriteField.MANAGER);
		}
		TeamImportReference oldTeam = oldPosition == null
				|| oldPosition.teamId() == null ? null : new TeamImportReference.Existing(oldPosition.teamId());
		if (!Objects.equals(oldTeam, position.team())) {
			fields.add(UserImportOverwriteField.TEAM);
		}
		JobRoleImportReference oldRole = oldPosition == null ? null : new JobRoleImportReference.Existing(oldPosition.jobRoleId());
		if (!Objects.equals(oldRole, position.jobRole())) {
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
