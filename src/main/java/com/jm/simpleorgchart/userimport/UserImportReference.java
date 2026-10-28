package com.jm.simpleorgchart.userimport;

import java.util.UUID;

import com.jm.simpleorgchart.user.EmailAddress;

public sealed interface UserImportReference {

	record Existing(UUID id) implements UserImportReference {
	}

	record Proposed(EmailAddress email) implements UserImportReference {
	}
}
