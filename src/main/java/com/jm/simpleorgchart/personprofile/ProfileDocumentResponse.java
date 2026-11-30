package com.jm.simpleorgchart.personprofile;

import java.util.List;
import java.util.UUID;

import com.jm.simpleorgchart.profilefield.CustomFieldType;
import com.jm.simpleorgchart.profilefield.ProfileFieldOrigin;
import com.jm.simpleorgchart.profilefield.SystemFieldShape;

/** Owner projection: hidden active values are included, inactive definitions/options are excluded. */
public record ProfileDocumentResponse(StandardProfileCommand standard, List<CustomProfileValue> customValues,
		List<Definition> definitions, List<UUID> hiddenDefinitionIds, long version, long userVersion, Long positionVersion, String photoUrl) {
	public record Definition(UUID id, String stableKey, String label, String helpText, String displaySection,
			int displayOrder, ProfileFieldOrigin origin, SystemFieldShape systemFieldShape, CustomFieldType customFieldType,
			boolean userHideable, boolean hidden, long version, List<Option> options) { }
	public record Option(UUID id, String label, int displayOrder, long version) { }
}
