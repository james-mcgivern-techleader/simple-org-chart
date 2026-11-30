package com.jm.simpleorgchart.user;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.jm.simpleorgchart.personprofile.ProfileDocumentResponse;
import com.jm.simpleorgchart.position.Position;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UserProfileResponse")
public record UserProfileResponse(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String fullName,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String email,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UUID positionId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UUID managerPositionId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UUID teamId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) UUID jobRoleId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<UserRole> roles,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String supplierName,
		ProfileDocumentResponse profile) {

	public UserProfileResponse(UUID id, String fullName, String email, UUID positionId, UUID managerPositionId, UUID teamId, UUID jobRoleId, List<UserRole> roles, String supplierName) {
		this(id,fullName,email,positionId,managerPositionId,teamId,jobRoleId,roles,supplierName,null);
	}

	public UserProfileResponse withProfile(ProfileDocumentResponse document) {
		return new UserProfileResponse(id,fullName,email,positionId,managerPositionId,teamId,jobRoleId,roles,supplierName,document);
	}

	static UserProfileResponse from(User user, Position position) {
		return new UserProfileResponse(
				user.getId(), user.getFullName(), user.getEmail().value(),
				position == null ? null : position.getId(),
				position == null ? null : position.getManagerPositionId(),
				position == null ? null : position.getTeamId(),
				position == null ? null : position.getJobRole().getId(),
				user.getRoles().stream().sorted(Comparator.comparing(UserRole::name)).toList(),
				user.getSupplierName());
	}
}
