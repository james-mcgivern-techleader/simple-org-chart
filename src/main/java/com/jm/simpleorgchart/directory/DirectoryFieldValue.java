package com.jm.simpleorgchart.directory;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jm.simpleorgchart.personprofile.ProfileLinkType;

/** Employee-safe typed values. Values which are hidden, inactive, or empty have no instance at all. */
public sealed interface DirectoryFieldValue permits DirectoryFieldValue.Text, DirectoryFieldValue.Tags,
		DirectoryFieldValue.Links, DirectoryFieldValue.Decimal, DirectoryFieldValue.BooleanValue,
		DirectoryFieldValue.DateValue, DirectoryFieldValue.Url, DirectoryFieldValue.Email,
		DirectoryFieldValue.Phone, DirectoryFieldValue.SingleSelect, DirectoryFieldValue.MultiSelect {
	UUID definitionId();
	String stableKey();
	String label();
	/** Stable, closed wire discriminator for clients; never infer a variant from nullable members. */
	@JsonProperty("type")
	default String type() { return switch (this) {
		case Text ignored -> "text"; case Tags ignored -> "tags"; case Links ignored -> "links";
		case Decimal ignored -> "decimal"; case BooleanValue ignored -> "boolean"; case DateValue ignored -> "date";
		case Url ignored -> "url"; case Email ignored -> "email"; case Phone ignored -> "phone";
		case SingleSelect ignored -> "singleSelect"; case MultiSelect ignored -> "multiSelect";
	}; }
	record Text(UUID definitionId, String stableKey, String label, String value) implements DirectoryFieldValue { }
	record Tags(UUID definitionId, String stableKey, String label, List<String> values) implements DirectoryFieldValue {
		public Tags { values = List.copyOf(values); }
	}
	record Links(UUID definitionId, String stableKey, String label, List<Link> values) implements DirectoryFieldValue {
		public Links { values = List.copyOf(values); }
	}
	record Decimal(UUID definitionId, String stableKey, String label, String value) implements DirectoryFieldValue { }
	record BooleanValue(UUID definitionId, String stableKey, String label, boolean value) implements DirectoryFieldValue { }
	record DateValue(UUID definitionId, String stableKey, String label, LocalDate value) implements DirectoryFieldValue { }
	record Url(UUID definitionId, String stableKey, String label, String value) implements DirectoryFieldValue { }
	record Email(UUID definitionId, String stableKey, String label, String value) implements DirectoryFieldValue { }
	record Phone(UUID definitionId, String stableKey, String label, String value) implements DirectoryFieldValue { }
	record SingleSelect(UUID definitionId, String stableKey, String label, Choice value) implements DirectoryFieldValue { }
	record MultiSelect(UUID definitionId, String stableKey, String label, List<Choice> values) implements DirectoryFieldValue {
		public MultiSelect { values = List.copyOf(values); }
	}
	record Link(UUID id, ProfileLinkType type, String label, String url) { }
	record Choice(UUID id, String label) { }
}
