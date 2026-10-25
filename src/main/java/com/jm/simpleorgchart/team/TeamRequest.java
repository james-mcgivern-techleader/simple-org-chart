package com.jm.simpleorgchart.team;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAnySetter;

@JsonIgnoreProperties(ignoreUnknown = false)
public record TeamRequest(
		@NotBlank @Size(max = 200) String name,
		@NotNull @Pattern(regexp = "^#[0-9a-fA-F]{6}$") String colour) {

	@JsonAnySetter
	public void rejectUnknownField(String field, Object value) {
		throw new IllegalArgumentException("Unknown team field: " + field);
	}
}
