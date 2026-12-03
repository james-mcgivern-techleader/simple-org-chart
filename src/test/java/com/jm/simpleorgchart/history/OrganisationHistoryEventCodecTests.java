package com.jm.simpleorgchart.history;

import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.OPTION;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.PERSON;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.POSITION;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.TEAM;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.id;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.person;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.team;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.jm.simpleorgchart.history.OrganisationHistoryState.Person;
import com.jm.simpleorgchart.history.OrganisationHistoryState.ProfileLink;
import com.jm.simpleorgchart.history.OrganisationHistoryState.StandardProfile;
import com.jm.simpleorgchart.history.OrganisationHistoryState.HiddenField;
import com.jm.simpleorgchart.history.event.PersonHistoryEvent;
import com.jm.simpleorgchart.history.event.PositionHistoryEvent;
import com.jm.simpleorgchart.history.event.ProfileFieldHistoryEvent;
import com.jm.simpleorgchart.history.event.ProfilePhotoHistoryEvent;
import com.jm.simpleorgchart.history.event.TeamHistoryEvent;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;
import com.jm.simpleorgchart.personprofile.ProfileLinkType;
import com.jm.simpleorgchart.user.UserRole;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class OrganisationHistoryEventCodecTests {

	private final OrganisationHistoryEventCodec codec = new OrganisationHistoryEventCodec();

	@ParameterizedTest
	@MethodSource("com.jm.simpleorgchart.history.StructuralHistoryEventTests#changes")
	void roundTripsEveryStructuralTypeAndInverse(StructuralHistoryEventTests.Change change) {
		var encoded = codec.encode(change.event());
		assertThat(encoded.stableType()).isEqualTo(change.type());
		assertThat(encoded.schemaVersion()).isEqualTo(1);
		assertThat(codec.decode(encoded)).isEqualTo(change.event());
		assertThat(codec.decode(codec.encode(change.event().inverse()))).isEqualTo(change.event().inverse());
		assertThat(codec.encode(codec.decode(encoded))).isEqualTo(encoded);
	}

	@ParameterizedTest
	@MethodSource("com.jm.simpleorgchart.history.ProfileHistoryEventTests#codecEvents")
	void roundTripsEveryProfileEventAndInverse(OrganisationHistoryEvent event) {
		var encoded = codec.encode(event);
		assertThat(encoded.schemaVersion()).isEqualTo(1);
		assertThat(codec.decode(encoded)).isEqualTo(event);
		assertThat(codec.decode(codec.encode(event.inverse()))).isEqualTo(event.inverse());
		assertThat(codec.encode(codec.decode(encoded))).isEqualTo(encoded);
	}

	@Test
	void profileCodecExamplesCoverEveryFieldLifecycleAndPhotoVariant() {
		var expectedTypes = Stream.concat(Arrays.stream(ProfileFieldHistoryEvent.class.getPermittedSubclasses()),
				Arrays.stream(ProfilePhotoHistoryEvent.class.getPermittedSubclasses())).toList();
		var coveredTypes = ProfileHistoryEventTests.codecEvents()
				.filter(event -> event instanceof ProfileFieldHistoryEvent || event instanceof ProfilePhotoHistoryEvent)
				.map(Object::getClass).toList();
		assertThat(coveredTypes).containsExactlyInAnyOrderElementsOf(expectedTypes);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("com.jm.simpleorgchart.history.ProfileHistoryEventTests#codecEvents")
	void rejectsEveryMissingTopLevelPropertyInEveryProfilePayload(OrganisationHistoryEvent event) {
		var encoded = codec.encode(event);
		var json = JsonMapper.builder().build();
		var payload = (ObjectNode) json.readTree(encoded.payload());
		for (String property : payload.propertyNames()) {
			var missing = payload.deepCopy();
			missing.remove(property);
			assertThatThrownBy(() -> codec.decode(new EncodedHistoryEvent(encoded.stableType(), 1, json.writeValueAsString(missing))))
					.as("%s must include %s", event.stableType(), property).isInstanceOf(IllegalArgumentException.class);
		}
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("com.jm.simpleorgchart.history.ProfileHistoryEventTests#codecEvents")
	void rejectsUnknownPropertiesAndMalformedJsonForEveryProfileType(OrganisationHistoryEvent event) {
		var encoded = codec.encode(event);
		assertInvalid(encoded, "{\"unknown\":true," + encoded.payload().substring(1));
		assertInvalid(encoded, encoded.payload().substring(0, encoded.payload().length() - 1));
		assertInvalid(encoded, encoded.payload() + " {}");
		assertInvalid(encoded, encoded.payload().replaceFirst("\\\"id\\\":", "\"unknownNested\":true,\"id\":"));
	}

	@Test
	void profilePayloadsRequireCompleteSnapshotsAndContainNoIdentityOrPhotoBytes() {
		var event = ProfileHistoryEventTests.codecEvents().filter(candidate -> candidate.stableType().equals("profile.standard-replaced")).findFirst().orElseThrow();
		var encoded = codec.encode(event);
		assertInvalid(encoded, encoded.payload().replace("\"previous\":", "\"missing\":"));
		assertInvalid(encoded, encoded.payload().replace("\"current\":", "\"missing\":"));
		var photo = ProfileHistoryEventTests.codecEvents().filter(candidate -> candidate.stableType().equals("profile.photo-added")).findFirst().orElseThrow();
		String payload = codec.encode(photo).payload();
		assertThat(payload).contains("sha256", "processedByteSize").doesNotContain("issuer", "oidcSubject", "token", "bytes", "version", "customValues", "profile");
	}

	@Test
	void preservesAllTypedCustomValuesInPersonDeletion() {
		var values = List.<CustomProfileValue>of(new CustomProfileValue.ShortText(id(20), "Text"), new CustomProfileValue.LongText(id(21), "Long"),
				new CustomProfileValue.Decimal(id(22), "1.25"), new CustomProfileValue.BooleanValue(id(23), true),
				new CustomProfileValue.CalendarDate(id(24), LocalDate.of(2026, 12, 2)), new CustomProfileValue.HttpsUrl(id(25), "https://example.com"),
				new CustomProfileValue.Email(id(26), "test@example.com"), new CustomProfileValue.Phone(id(27), "+44 123", "44123"),
				new CustomProfileValue.SingleSelect(id(28), OPTION), new CustomProfileValue.MultiSelect(id(29), List.of(id(31), id(30))));
		var base = person(PERSON, POSITION, Set.of(UserRole.USER, UserRole.ADMIN));
		var person = new Person(base.id(), base.fullName(), base.email(), base.positionId(), null, base.roles(), base.onboardingState(), null,
				values, List.of(new HiddenField(id(29)), new HiddenField(id(20))), null);
		var events = PersonHistorySnapshotReader.deletionEvents(person,null,Map.of("actor", "Admin"));
		assertThat(events).hasSize(13);
		for(var event:events)assertThat(codec.decode(codec.encode(event))).isEqualTo(event);
		assertThat(events.stream().filter(com.jm.simpleorgchart.history.event.ProfileHistoryEvent.CustomValuesChanged.class::isInstance).map(com.jm.simpleorgchart.history.event.ProfileHistoryEvent.CustomValuesChanged.class::cast).map(com.jm.simpleorgchart.history.event.ProfileHistoryEvent.CustomValuesChanged::previous)).containsExactlyInAnyOrderElementsOf(values);
	}

	@ParameterizedTest
	@ValueSource(strings = { "USER", "PROVISIONED", "SLACK" })
	void rejectsNumericOrdinalsForRoleOnboardingAndProfileLinkEnums(String enumName) {
		var base = person(PERSON, POSITION, Set.of(UserRole.USER));
		var profile = new StandardProfile(null, null, null, null, null, null, null, null, List.of(), List.of(),
				List.of(new ProfileLink(id(40), ProfileLinkType.SLACK, "Slack", "https://example.com", 0)));
		var person = new Person(base.id(), base.fullName(), base.email(), base.positionId(), null, base.roles(), base.onboardingState(),
				profile, List.of(), List.of(), null);
		String token = "\"" + enumName + "\"";
		var encoded = PersonHistorySnapshotReader.creationEvents(person,null,Map.of()).stream().map(codec::encode).filter(event->event.payload().contains(token)).findFirst().orElseThrow();
		assertThat(encoded.payload()).contains(token);
		assertInvalid(encoded, encoded.payload().replace(token, "0"));
	}

	@ParameterizedTest
	@MethodSource("com.jm.simpleorgchart.history.StructuralHistoryEventTests#relationshipEvents")
	void roundTripsHistoricalReferenceLabelsAndRejectsMissingLabels(PositionHistoryEvent event) {
		var encoded = codec.encode(event);
		assertThat(codec.decode(encoded)).isEqualTo(event);
		var inverse = codec.decode(codec.encode(event.inverse()));
		assertThat(inverse.displayArguments()).containsEntry("previousReferenceDisplayName", "After reference")
				.containsEntry("currentReferenceDisplayName", "Before reference").containsEntry("actor", "Administrator");
		String previousLabel = ",\"previousReferenceDisplayName\":\"Before reference\"";
		String currentLabel = "\"currentReferenceDisplayName\":\"After reference\",";
		assertThat(encoded.payload()).contains(previousLabel, currentLabel);
		assertInvalid(encoded, encoded.payload().replace(previousLabel, ""));
		assertInvalid(encoded, encoded.payload().replace(currentLabel, ""));
	}

	@Test
	void canonicalizesDisplayArgumentOrderAndDefensivelyCopiesIt() {
		var arguments = new HashMap<>(Map.of("z", "last", "a", "first"));
		var event = new TeamHistoryEvent.Created(team(), arguments);
		var first = codec.encode(event);
		arguments.clear();
		assertThat(codec.encode(event)).isEqualTo(first);
		assertThat(first).isEqualTo(codec.encode(new TeamHistoryEvent.Created(team(), Map.of("a", "first", "z", "last"))));
		assertThatThrownBy(() -> event.displayArguments().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void rejectsUnknownTypeAndVersion() {
		var encoded = codec.encode(new TeamHistoryEvent.Created(team(), Map.of()));
		assertThatThrownBy(() -> codec.decode(new EncodedHistoryEvent("team.future", 1, encoded.payload()))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> codec.decode(new EncodedHistoryEvent(encoded.stableType(), 2, encoded.payload()))).isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = { "{\"unknown\":1,", "{\"displayArguments\":{}," })
	void rejectsUnknownAndDuplicateProperties(String prefix) {
		var encoded = codec.encode(new TeamHistoryEvent.Created(team(), Map.of()));
		assertInvalid(encoded, prefix + encoded.payload().substring(1));
	}

	@Test
	void rejectsUnknownNestedPropertiesTrailingJsonAndMissingRequiredProperties() {
		var encoded = codec.encode(new TeamHistoryEvent.Created(team(), Map.of()));
		assertInvalid(encoded, encoded.payload().replace("\"colour\":", "\"unknown\":true,\"colour\":"));
		assertInvalid(encoded, encoded.payload() + " {}");
		assertInvalid(encoded, encoded.payload().replace("\"name\":\"Platform\",", ""));
		assertInvalid(encoded, encoded.payload().replace("\"Platform\"", "17"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "not-a-uuid", "0-0-0-0-3", "00000000000000000000000000000003", "AAAAAAAA-AAAA-AAAA-AAAA-AAAAAAAAAAAA" })
	void rejectsMalformedOrNoncanonicalUuids(String uuid) {
		var encoded = codec.encode(new TeamHistoryEvent.Created(team(), Map.of()));
		assertInvalid(encoded, encoded.payload().replace(TEAM.toString(), uuid));
	}

	@Test
	void enforcesExactUncompressedUtf8BoundaryOnEncodeAndDecode() {
		int overhead = codec.encode(new TeamHistoryEvent.Created(team(), Map.of("note", ""))).payload().getBytes(StandardCharsets.UTF_8).length;
		String note = "x".repeat(OrganisationHistoryEventCodec.MAX_PAYLOAD_BYTES - overhead);
		var boundary = new TeamHistoryEvent.Created(team(), Map.of("note", note));
		var encoded = codec.encode(boundary);
		assertThat(encoded.payload().getBytes(StandardCharsets.UTF_8)).hasSize(OrganisationHistoryEventCodec.MAX_PAYLOAD_BYTES);
		assertThat(codec.decode(encoded)).isEqualTo(boundary);
		assertThatThrownBy(() -> codec.encode(new TeamHistoryEvent.Created(team(), Map.of("note", note + "x")))).isInstanceOf(IllegalArgumentException.class);
		assertInvalid(encoded, encoded.payload() + " ");
		assertThatThrownBy(() -> codec.encode(new TeamHistoryEvent.Created(team(), Map.of("note", "é" + note.substring(1))))).isInstanceOf(IllegalArgumentException.class);
	}

	private void assertInvalid(EncodedHistoryEvent encoded, String payload) {
		assertThatThrownBy(() -> codec.decode(new EncodedHistoryEvent(encoded.stableType(), encoded.schemaVersion(), payload)))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
