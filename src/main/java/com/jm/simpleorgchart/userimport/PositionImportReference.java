package com.jm.simpleorgchart.userimport;

import java.util.UUID;
import com.jm.simpleorgchart.user.EmailAddress;

/** New positions are identified locally by their CSV occupant until confirmation. */
public sealed interface PositionImportReference {
	record Existing(UUID id) implements PositionImportReference { }
	record Proposed(EmailAddress occupantEmail) implements PositionImportReference { }
}
