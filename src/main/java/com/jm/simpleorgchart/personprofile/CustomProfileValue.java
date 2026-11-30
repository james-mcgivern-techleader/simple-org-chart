package com.jm.simpleorgchart.personprofile;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Values returned to complete/admin projections; archived select IDs are intentionally retained here. */
public sealed interface CustomProfileValue permits CustomProfileValue.ShortText, CustomProfileValue.LongText,
		CustomProfileValue.Decimal, CustomProfileValue.BooleanValue, CustomProfileValue.CalendarDate,
		CustomProfileValue.HttpsUrl, CustomProfileValue.Email, CustomProfileValue.Phone,
		CustomProfileValue.SingleSelect, CustomProfileValue.MultiSelect {
	UUID definitionId();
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
		public MultiSelect { optionIds = List.copyOf(optionIds); }
	}
}
