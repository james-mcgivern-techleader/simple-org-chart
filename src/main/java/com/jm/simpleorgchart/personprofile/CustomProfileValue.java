package com.jm.simpleorgchart.personprofile;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jm.simpleorgchart.profilefield.CustomFieldType;

/** Values returned to complete/admin projections; archived select IDs are intentionally retained here. */
public sealed interface CustomProfileValue permits CustomProfileValue.ShortText, CustomProfileValue.LongText,
		CustomProfileValue.Decimal, CustomProfileValue.BooleanValue, CustomProfileValue.CalendarDate,
		CustomProfileValue.HttpsUrl, CustomProfileValue.Email, CustomProfileValue.Phone,
		CustomProfileValue.SingleSelect, CustomProfileValue.MultiSelect {
	UUID definitionId();
	@JsonProperty("type")
	default CustomFieldType type() { return switch(this) {
		case ShortText v -> CustomFieldType.SHORT_TEXT;
		case LongText v -> CustomFieldType.LONG_TEXT;
		case Decimal v -> CustomFieldType.DECIMAL;
		case BooleanValue v -> CustomFieldType.BOOLEAN;
		case CalendarDate v -> CustomFieldType.DATE;
		case HttpsUrl v -> CustomFieldType.HTTPS_URL;
		case Email v -> CustomFieldType.EMAIL;
		case Phone v -> CustomFieldType.PHONE;
		case SingleSelect v -> CustomFieldType.SINGLE_SELECT;
		case MultiSelect v -> CustomFieldType.MULTI_SELECT;
	}; }
	record ShortText(UUID definitionId, String value) implements CustomProfileValue { }
	record LongText(UUID definitionId, String value) implements CustomProfileValue { }
	record Decimal(UUID definitionId, String value) implements CustomProfileValue { }
	record BooleanValue(UUID definitionId, boolean value) implements CustomProfileValue { }
	record CalendarDate(UUID definitionId, LocalDate value) implements CustomProfileValue { }
	record HttpsUrl(UUID definitionId, String value) implements CustomProfileValue { }
	record Email(UUID definitionId, String value) implements CustomProfileValue { }
	record Phone(UUID definitionId, String value, String digits) implements CustomProfileValue { }
	record SingleSelect(UUID definitionId, UUID optionId) implements CustomProfileValue { }
	record MultiSelect(UUID definitionId, List<UUID> optionIds) implements CustomProfileValue {
		// Selection membership is unordered; row identity and request order must not affect a projection or ETag.
		public MultiSelect { optionIds = List.copyOf(optionIds).stream().sorted().toList(); }
	}
}
