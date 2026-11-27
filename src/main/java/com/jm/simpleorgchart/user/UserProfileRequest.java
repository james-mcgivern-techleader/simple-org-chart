package com.jm.simpleorgchart.user;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;

@JsonIgnoreProperties(ignoreUnknown = false)
@Schema(name = "UserProfileRequest")
public record UserProfileRequest(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String fullName,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true) UUID managerPositionId,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true) UUID teamId,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull UUID jobRoleId,
		@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true) @Size(max = 200) String supplierName) {

	public UserProfileRequest {
		supplierName = SupplierNames.normalize(supplierName);
	}

	public UserProfileCommand toCommand() {
		return new UserProfileCommand(fullName, managerPositionId, teamId, jobRoleId, supplierName);
	}

	@JsonAnySetter
	public void rejectUnknownField(String field, Object value) {
		throw new IllegalArgumentException("Unknown profile field: " + field);
	}
}
