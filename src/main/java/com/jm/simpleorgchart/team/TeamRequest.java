package com.jm.simpleorgchart.team;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import io.swagger.v3.oas.annotations.media.Schema;

@JsonIgnoreProperties(ignoreUnknown = false)
@Schema(name = "TeamRequest")
public record TeamRequest(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String name,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^#[0-9a-fA-F]{6}$") @NotNull @Pattern(regexp = "^#[0-9a-fA-F]{6}$") String colour) {

	@JsonAnySetter
	public void rejectUnknownField(String field, Object value) {
		throw new IllegalArgumentException("Unknown team field: " + field);
	}
}
