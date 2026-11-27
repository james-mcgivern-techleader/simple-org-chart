package com.jm.simpleorgchart.position;

import java.util.Optional;
import java.util.UUID;

import com.jm.simpleorgchart.user.User;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PositionResponse")
public record PositionResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UUID managerPositionId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UUID teamId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID jobRoleId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) Occupant occupant) {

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

	@Schema(name = "PositionOccupant")
	public record Occupant(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email) {

		private static Occupant from(User user) {
			return new Occupant(user.getId(), user.getFullName(), user.getEmail().value());
		}

		private static Occupant from(PositionListItem.Occupant occupant) {
			return new Occupant(occupant.id(), occupant.fullName(), occupant.email());
		}
	}
}
