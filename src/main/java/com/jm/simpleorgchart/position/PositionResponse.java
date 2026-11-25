package com.jm.simpleorgchart.position;

import java.util.Optional;
import java.util.UUID;

import com.jm.simpleorgchart.user.User;

public record PositionResponse(
		UUID id,
		UUID managerPositionId,
		UUID teamId,
		UUID jobRoleId,
		Occupant occupant) {

	static PositionResponse from(Position position, Optional<User> occupant) {
		return new PositionResponse(
				position.getId(),
				position.getManagerPositionId(),
				position.getTeamId(),
				position.getJobRole().getId(),
				occupant.map(Occupant::from).orElse(null));
	}

	public record Occupant(UUID id, String fullName, String email) {

		private static Occupant from(User user) {
			return new Occupant(user.getId(), user.getFullName(), user.getEmail().value());
		}
	}
}
