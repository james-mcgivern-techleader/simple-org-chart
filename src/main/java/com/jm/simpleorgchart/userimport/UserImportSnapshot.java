package com.jm.simpleorgchart.userimport;

import static java.util.Locale.ROOT;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;

public record UserImportSnapshot(
		List<ImportUserSnapshot> users,
		List<ImportPositionSnapshot> positions,
		List<ImportTeamSnapshot> teams,
		List<ImportJobRoleSnapshot> jobRoles) {

	public UserImportSnapshot {
		users = List.copyOf(Objects.requireNonNull(users, "Users are required"));
		positions = List.copyOf(Objects.requireNonNull(positions, "Positions are required"));
		teams = List.copyOf(Objects.requireNonNull(teams, "Teams are required"));
		jobRoles = List.copyOf(Objects.requireNonNull(jobRoles, "Job roles are required"));

		uniqueIds(users, ImportUserSnapshot::id, "user");
		Set<UUID> positionIds = uniqueIds(positions, ImportPositionSnapshot::id, "position");
		Set<UUID> occupied = new HashSet<>();
		Set<UUID> teamIds = uniqueIds(teams, ImportTeamSnapshot::id, "team");
		Set<UUID> jobRoleIds = uniqueIds(jobRoles, ImportJobRoleSnapshot::id, "job role");
		uniqueValues(users, user -> require(user.email(), "User email is required").value(), "user email");
		uniqueValues(teams, team -> normalizedKey(require(team.name(), "Team name is required")), "team name");
		uniqueValues(jobRoles, jobRole -> normalizedKey(require(jobRole.name(), "Job role name is required")), "job role name");

		for (ImportUserSnapshot user : users) {
			require(user, "User is required");
			require(user.fullName(), "User full name is required");
			require(user.email(), "User email is required");
			require(user.onboardingState(), "User onboarding state is required");
			if (user.roles() == null || !user.roles().contains(UserRole.USER)) {
				throw new IllegalArgumentException("User roles must include USER");
			}
			if (user.positionId() != null && (!positionIds.contains(user.positionId()) || !occupied.add(user.positionId()))) {
				throw new IllegalArgumentException("User position must exist and have one occupant");
			}
			if (user.positionId() == null && user.onboardingState() != UserOnboardingState.PROVISIONED) {
				throw new IllegalArgumentException("Only provisioned users may lack a position");
			}
		}
		for (ImportPositionSnapshot position : positions) {
			if (position.managerPositionId() != null && !positionIds.contains(position.managerPositionId())) {
				throw new IllegalArgumentException("Position manager must exist in snapshot");
			}
			if (position.teamId() != null && !teamIds.contains(position.teamId())) {
				throw new IllegalArgumentException("Position team must exist in snapshot");
			}
			if (position.jobRoleId() == null || !jobRoleIds.contains(position.jobRoleId())) {
				throw new IllegalArgumentException("Position job role must exist in snapshot");
			}
		}
	}

	private static <T> Set<UUID> uniqueIds(List<T> values, IdExtractor<T> extractor, String label) {
		Set<UUID> ids = new HashSet<>();
		for (T value : values) {
			require(value, label + " is required");
			UUID id = require(extractor.id(value), label + " ID is required");
			if (!ids.add(id)) {
				throw new IllegalArgumentException("Duplicate " + label + " ID");
			}
		}
		return ids;
	}

	private static <T> void uniqueValues(List<T> values, KeyExtractor<T> extractor, String label) {
		Set<String> keys = new HashSet<>();
		for (T value : values) {
			if (!keys.add(extractor.key(value))) {
				throw new IllegalArgumentException("Duplicate " + label);
			}
		}
	}

	private static String normalizedKey(String value) {
		return value.strip().toLowerCase(ROOT);
	}

	private static <T> T require(T value, String message) {
		if (value == null) {
			throw new IllegalArgumentException(message);
		}
		return value;
	}

	@FunctionalInterface
	private interface IdExtractor<T> {
		UUID id(T value);
	}

	@FunctionalInterface
	private interface KeyExtractor<T> {
		String key(T value);
	}
}
