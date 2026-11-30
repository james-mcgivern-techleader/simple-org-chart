package com.jm.simpleorgchart.personprofile;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonAnySetter;

/** Full replacement of employee-editable values; archived values are never submitted. */
public record ProfileDocumentRequest(StandardProfileCommand standard,
		List<CustomValueRequest> customValues, Set<UUID> hiddenDefinitionIds) {
	public ProfileDocumentRequest {
		standard = standard == null ? new StandardProfileCommand(null,null,null,null,null,null,null,null,null,null) : standard;
		customValues = customValues == null ? List.of() : List.copyOf(customValues);
		hiddenDefinitionIds = hiddenDefinitionIds == null ? Set.of() : Set.copyOf(hiddenDefinitionIds);
	}
	public static ProfileDocumentRequest empty() { return new ProfileDocumentRequest(null,null,null); }
	@JsonAnySetter public void rejectUnknown(String field, Object value) { throw new IllegalArgumentException("Unknown profile document field: " + field); }
}
