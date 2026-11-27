package com.jm.simpleorgchart.orgimport;

import java.util.Objects;
import java.util.Set;

import io.swagger.v3.oas.annotations.media.Schema;

/** A parser or later validation issue that never incorporates untrusted source content. */
@Schema(name = "OrganisationImportIssue")
public record OrganisationImportIssue(
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) OrganisationImportIssueCode code,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) String location,
		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String message) {

	public OrganisationImportIssue {
		code = Objects.requireNonNull(code, "Issue code is required");
		message = code.message();
		location = safeLocation(location);
	}

	public OrganisationImportIssue(OrganisationImportIssueCode code, String location) {
		this(code, location, null);
	}

	// Keep only the schema-recognised prefix, never arbitrary property names from parser diagnostics.
	private static String safeLocation(String location) {
		if (location == null) {
			return null;
		}
		String[] tokens = location.split("/", 5);
		if (tokens.length < 2 || !tokens[0].isEmpty()) {
			return "";
		}
		String collection = tokens[1];
		if (collection.equals("orgVersion")) {
			return "/orgVersion";
		}
		Set<String> fields = switch (collection) {
			case "teams" -> Set.of("name", "colour");
			case "jobRoles" -> Set.of("name");
			case "people" -> Set.of("fullName", "email", "supplierName", "administrator");
			case "positions" -> Set.of("id", "jobRole", "team", "managerPositionId", "occupantEmail");
			default -> Set.of();
		};
		if (fields.isEmpty()) {
			return "";
		}
		String safe = "/" + collection;
		if (tokens.length < 3 || !tokens[2].matches("0|[1-9][0-9]{0,2}")) {
			return safe;
		}
		safe += "/" + tokens[2];
		return tokens.length >= 4 && fields.contains(tokens[3]) ? safe + "/" + tokens[3] : safe;
	}

}
