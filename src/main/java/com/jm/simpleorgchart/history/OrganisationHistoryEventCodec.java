package com.jm.simpleorgchart.history;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jm.simpleorgchart.history.event.JobRoleHistoryEvent;
import com.jm.simpleorgchart.history.event.PersonHistoryEvent;
import com.jm.simpleorgchart.history.event.PositionHistoryEvent;
import com.jm.simpleorgchart.history.event.ProfileFieldHistoryEvent;
import com.jm.simpleorgchart.history.event.ProfileHistoryEvent;
import com.jm.simpleorgchart.history.event.ProfilePhotoHistoryEvent;
import com.jm.simpleorgchart.history.event.TeamHistoryEvent;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

/** Strict, canonical v1 wire format. Discriminators are explicitly registered and never class names. */
public final class OrganisationHistoryEventCodec {

	public static final int MAX_PAYLOAD_BYTES = 1024 * 1024;

	private static final Map<String, Class<? extends OrganisationHistoryEvent>> VERSION_ONE = Map.ofEntries(
			Map.entry("person.created", PersonHistoryEvent.Created.class),
			Map.entry("person.details-changed", PersonHistoryEvent.DetailsChanged.class),
			Map.entry("person.roles-changed", PersonHistoryEvent.RolesChanged.class),
			Map.entry("person.position-changed", PersonHistoryEvent.PositionChanged.class),
			Map.entry("person.onboarding-changed", PersonHistoryEvent.OnboardingChanged.class),
			Map.entry("person.deleted", PersonHistoryEvent.Deleted.class),
			Map.entry("position.created", PositionHistoryEvent.Created.class),
			Map.entry("position.manager-changed", PositionHistoryEvent.ManagerChanged.class),
			Map.entry("position.team-changed", PositionHistoryEvent.TeamChanged.class),
			Map.entry("position.job-role-changed", PositionHistoryEvent.JobRoleChanged.class),
			Map.entry("position.deleted", PositionHistoryEvent.Deleted.class),
			Map.entry("team.created", TeamHistoryEvent.Created.class),
			Map.entry("team.details-changed", TeamHistoryEvent.DetailsChanged.class),
			Map.entry("team.deleted", TeamHistoryEvent.Deleted.class),
			Map.entry("job-role.created", JobRoleHistoryEvent.Created.class),
			Map.entry("job-role.renamed", JobRoleHistoryEvent.Renamed.class),
			Map.entry("job-role.deleted", JobRoleHistoryEvent.Deleted.class),
			Map.entry("profile.standard-replaced", ProfileHistoryEvent.StandardReplaced.class),
			Map.entry("profile.custom-values-changed", ProfileHistoryEvent.CustomValuesChanged.class),
			Map.entry("profile.field-visibility-changed", ProfileHistoryEvent.FieldVisibilityChanged.class),
			Map.entry("profile-field.created", ProfileFieldHistoryEvent.DefinitionCreated.class),
			Map.entry("profile-field.replaced", ProfileFieldHistoryEvent.DefinitionReplaced.class),
			Map.entry("profile-field.activation-changed", ProfileFieldHistoryEvent.DefinitionActivationChanged.class),
			Map.entry("profile-field.deleted", ProfileFieldHistoryEvent.DefinitionDeleted.class),
			Map.entry("profile-field.option-created", ProfileFieldHistoryEvent.OptionCreated.class),
			Map.entry("profile-field.option-replaced", ProfileFieldHistoryEvent.OptionReplaced.class),
			Map.entry("profile-field.options-reordered", ProfileFieldHistoryEvent.OptionsReordered.class),
			Map.entry("profile-field.option-activation-changed", ProfileFieldHistoryEvent.OptionActivationChanged.class),
			Map.entry("profile-field.option-deleted", ProfileFieldHistoryEvent.OptionDeleted.class),
			Map.entry("profile.photo-added", ProfilePhotoHistoryEvent.Added.class),
			Map.entry("profile.photo-replaced", ProfilePhotoHistoryEvent.Replaced.class),
			Map.entry("profile.photo-deleted", ProfilePhotoHistoryEvent.Deleted.class));

	private static final JsonMapper JSON = JsonMapper.builder()
			.enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
			.enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
			.disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
			.enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
			.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
			.enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
			.enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
			.enable(EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
			.enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
			.disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
			.addModule(new SimpleModule("history-wire-values")
					.addDeserializer(UUID.class, new StrictUuidDeserializer())
					.addDeserializer(String.class, new StrictStringDeserializer()))
			.addMixIn(CustomProfileValue.class, CustomValueTypes.class)
			.build();

	public EncodedHistoryEvent encode(OrganisationHistoryEvent event) {
		Objects.requireNonNull(event, "Event is required");
		Class<? extends OrganisationHistoryEvent> type = eventClass(event.stableType(), event.schemaVersion());
		if (event.getClass() != type) throw new IllegalArgumentException("Event class does not match its stable type");
		String payload = JSON.writeValueAsString(event);
		checkSize(payload);
		return new EncodedHistoryEvent(event.stableType(), event.schemaVersion(), payload);
	}

	static JsonMapper wireMapper() { return JSON; }

	void requireSupported(String stableType, int schemaVersion) { eventClass(stableType, schemaVersion); }

	public OrganisationHistoryEvent decode(EncodedHistoryEvent encoded) {
		Objects.requireNonNull(encoded, "Encoded event is required");
		Class<? extends OrganisationHistoryEvent> type = eventClass(encoded.stableType(), encoded.schemaVersion());
		checkSize(encoded.payload());
		try {
			OrganisationHistoryEvent event = JSON.readValue(encoded.payload(), type);
			if (event == null) throw new IllegalArgumentException("Event payload must be an object");
			return event;
		}
		catch (JacksonException exception) {
			throw new IllegalArgumentException("Invalid history event payload", exception);
		}
	}

	private static Class<? extends OrganisationHistoryEvent> eventClass(String type, int version) {
		Class<? extends OrganisationHistoryEvent> result = VERSION_ONE.get(type);
		if (version != 1 || result == null) throw new IllegalArgumentException("Unsupported history event type or schema version");
		return result;
	}

	private static void checkSize(String payload) {
		if (payload.length() > MAX_PAYLOAD_BYTES || payload.getBytes(StandardCharsets.UTF_8).length > MAX_PAYLOAD_BYTES) {
			throw new IllegalArgumentException("History event payload exceeds " + MAX_PAYLOAD_BYTES + " bytes");
		}
	}

	private static final class StrictUuidDeserializer extends ValueDeserializer<UUID> {
		@Override public UUID deserialize(JsonParser parser, DeserializationContext context) {
			if (parser.currentToken() != JsonToken.VALUE_STRING) throw new IllegalArgumentException("UUID must be a string");
			String value = parser.getString();
			if (!value.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
				throw new IllegalArgumentException("UUID must be canonical lowercase text");
			}
			return UUID.fromString(value);
		}
	}

	private static final class StrictStringDeserializer extends ValueDeserializer<String> {
		@Override public String deserialize(JsonParser parser, DeserializationContext context) {
			if (parser.currentToken() != JsonToken.VALUE_STRING) throw new IllegalArgumentException("Text value must be a string");
			return parser.getString();
		}
	}

	@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.EXISTING_PROPERTY, property = "type")
	@JsonSubTypes({
		@JsonSubTypes.Type(value = CustomProfileValue.ShortText.class, name = "SHORT_TEXT"),
		@JsonSubTypes.Type(value = CustomProfileValue.LongText.class, name = "LONG_TEXT"),
		@JsonSubTypes.Type(value = CustomProfileValue.Decimal.class, name = "DECIMAL"),
		@JsonSubTypes.Type(value = CustomProfileValue.BooleanValue.class, name = "BOOLEAN"),
		@JsonSubTypes.Type(value = CustomProfileValue.CalendarDate.class, name = "DATE"),
		@JsonSubTypes.Type(value = CustomProfileValue.HttpsUrl.class, name = "HTTPS_URL"),
		@JsonSubTypes.Type(value = CustomProfileValue.Email.class, name = "EMAIL"),
		@JsonSubTypes.Type(value = CustomProfileValue.Phone.class, name = "PHONE"),
		@JsonSubTypes.Type(value = CustomProfileValue.SingleSelect.class, name = "SINGLE_SELECT"),
		@JsonSubTypes.Type(value = CustomProfileValue.MultiSelect.class, name = "MULTI_SELECT")
	})
	private interface CustomValueTypes { }
}
