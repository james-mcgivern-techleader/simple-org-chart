package com.jm.simpleorgchart.user;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAnySetter;

@JsonIgnoreProperties(ignoreUnknown = false)
public record UserProfileRequest(
		@NotBlank @Size(max = 200) String fullName,
		UUID managerPositionId,
		UUID teamId,
		@NotNull UUID jobRoleId,
		@Size(max = 200) String supplierName) {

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
