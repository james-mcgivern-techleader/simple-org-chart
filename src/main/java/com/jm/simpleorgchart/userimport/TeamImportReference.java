package com.jm.simpleorgchart.userimport;

import java.util.UUID;

public sealed interface TeamImportReference {

	record Existing(UUID id) implements TeamImportReference {
	}

	record Proposed(String normalizedKey) implements TeamImportReference {
	}
}
