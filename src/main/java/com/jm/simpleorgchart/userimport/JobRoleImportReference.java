package com.jm.simpleorgchart.userimport;

import java.util.UUID;

public sealed interface JobRoleImportReference {

	record Existing(UUID id) implements JobRoleImportReference {
	}

	record Proposed(String normalizedKey) implements JobRoleImportReference {
	}
}
