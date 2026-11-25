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

	static PositionResponse from(PositionListItem item) {
		return new PositionResponse(
				item.id(),
				item.managerPositionId(),
				item.teamId(),
				item.jobRoleId(),
				item.occupant() == null ? null : Occupant.from(item.occupant()));
	}

	public record Occupant(UUID id, String fullName, String email) {

		private static Occupant from(User user) {
			return new Occupant(user.getId(), user.getFullName(), user.getEmail().value());
		}

		private static Occupant from(PositionListItem.Occupant occupant) {
			return new Occupant(occupant.id(), occupant.fullName(), occupant.email());
		}
	}
}
