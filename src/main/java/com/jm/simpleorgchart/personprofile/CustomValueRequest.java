package com.jm.simpleorgchart.personprofile;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.jm.simpleorgchart.profilefield.CustomFieldType;

import tools.jackson.databind.JsonNode;

/** Closed wire shape; decimal values must be JSON strings, never floating-point numbers. */
public record CustomValueRequest(UUID definitionId, CustomFieldType type, JsonNode value,
		UUID optionId, List<UUID> optionIds) {
	public CustomProfileValueCommand toCommand() {
		if (definitionId == null || type == null) throw new IllegalArgumentException("Custom definition and type are required");
		if (type == CustomFieldType.SINGLE_SELECT) {
			if (value != null || optionIds != null) throw new IllegalArgumentException("Unexpected select value member");
			return new CustomProfileValueCommand.SingleSelect(definitionId, optionId);
		}
		if (type == CustomFieldType.MULTI_SELECT) {
			if (value != null || optionId != null) throw new IllegalArgumentException("Unexpected select value member");
			return new CustomProfileValueCommand.MultiSelect(definitionId, optionIds);
		}
		if (optionId != null || optionIds != null || value == null) throw new IllegalArgumentException("Custom scalar value is required");
		if (type == CustomFieldType.BOOLEAN) {
			if (!value.isBoolean()) throw new IllegalArgumentException("Boolean value is required");
			return new CustomProfileValueCommand.BooleanValue(definitionId, value.booleanValue());
		}
		if (!value.isString()) throw new IllegalArgumentException("Custom value must be a string");
		String text = value.stringValue();
		return switch(type) {
			case SHORT_TEXT -> new CustomProfileValueCommand.ShortText(definitionId,text);
			case LONG_TEXT -> new CustomProfileValueCommand.LongText(definitionId,text);
			case DECIMAL -> new CustomProfileValueCommand.Decimal(definitionId,text);
			case DATE -> new CustomProfileValueCommand.CalendarDate(definitionId,date(text));
			case HTTPS_URL -> new CustomProfileValueCommand.HttpsUrl(definitionId,text);
			case EMAIL -> new CustomProfileValueCommand.Email(definitionId,text);
			case PHONE -> new CustomProfileValueCommand.Phone(definitionId,text);
			default -> throw new IllegalArgumentException("Invalid custom value type");
		};
	}
	private static LocalDate date(String value) {
		try { return LocalDate.parse(value); }
		catch (java.time.format.DateTimeParseException invalid) { throw new IllegalArgumentException("Date must be a valid ISO calendar date"); }
	}
	@JsonAnySetter public void rejectUnknown(String field, Object value) { throw new IllegalArgumentException("Unknown custom value field: " + field); }
}
