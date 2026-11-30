package com.jm.simpleorgchart.personprofile;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Commands are typed so callers cannot place arbitrary JSON in profile storage. */
public sealed interface CustomProfileValueCommand permits CustomProfileValueCommand.ShortText,
		CustomProfileValueCommand.LongText, CustomProfileValueCommand.Decimal, CustomProfileValueCommand.BooleanValue,
		CustomProfileValueCommand.CalendarDate, CustomProfileValueCommand.HttpsUrl, CustomProfileValueCommand.Email,
		CustomProfileValueCommand.Phone, CustomProfileValueCommand.SingleSelect, CustomProfileValueCommand.MultiSelect {
	UUID definitionId();
	record ShortText(UUID definitionId, String value) implements CustomProfileValueCommand { }
	record LongText(UUID definitionId, String value) implements CustomProfileValueCommand { }
	record Decimal(UUID definitionId, String value) implements CustomProfileValueCommand { }
	record BooleanValue(UUID definitionId, boolean value) implements CustomProfileValueCommand { }
	record CalendarDate(UUID definitionId, LocalDate value) implements CustomProfileValueCommand { }
	record HttpsUrl(UUID definitionId, String value) implements CustomProfileValueCommand { }
	record Email(UUID definitionId, String value) implements CustomProfileValueCommand { }
	record Phone(UUID definitionId, String value) implements CustomProfileValueCommand { }
	record SingleSelect(UUID definitionId, UUID optionId) implements CustomProfileValueCommand { }
	record MultiSelect(UUID definitionId, List<UUID> optionIds) implements CustomProfileValueCommand {
		public MultiSelect {
			if (optionIds != null && optionIds.stream().anyMatch(id -> id == null)) {
				throw new IllegalArgumentException("Profile field option IDs must not be null");
			}
			optionIds = optionIds == null ? List.of() : List.copyOf(optionIds);
		}
	}
}
