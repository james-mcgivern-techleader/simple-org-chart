package com.jm.simpleorgchart.profilefield;

import java.util.List;
import java.util.UUID;

/** Administrator-owned, global field metadata. Keys and types are supplied on replace only for immutability checks. */
public record CustomFieldDefinitionCommand(
		String stableKey,
		CustomFieldType type,
		String label,
		String helpText,
		String displaySection,
		int displayOrder,
		boolean active,
		boolean userHideable,
		List<Option> options) {

	public CustomFieldDefinitionCommand {
		options = options == null ? List.of() : List.copyOf(options);
	}

	public record Option(UUID id, String label, int displayOrder, boolean active) { }
}
