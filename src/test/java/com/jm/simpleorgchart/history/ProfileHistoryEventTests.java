package com.jm.simpleorgchart.history;

import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.FIELD;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.OPTION;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.PERSON;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.id;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.person;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.history.OrganisationHistoryState.FieldDefinition;
import com.jm.simpleorgchart.history.OrganisationHistoryState.FieldOption;
import com.jm.simpleorgchart.history.OrganisationHistoryState.HiddenField;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Person;
import com.jm.simpleorgchart.history.OrganisationHistoryState.PhotoDigest;
import com.jm.simpleorgchart.history.OrganisationHistoryState.ProfileLink;
import com.jm.simpleorgchart.history.OrganisationHistoryState.StandardProfile;
import com.jm.simpleorgchart.history.event.ProfileFieldHistoryEvent;
import com.jm.simpleorgchart.history.event.ProfileHistoryEvent;
import com.jm.simpleorgchart.history.event.ProfilePhotoHistoryEvent;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;
import com.jm.simpleorgchart.personprofile.ProfileLinkType;
import com.jm.simpleorgchart.profilefield.CustomFieldType;
import com.jm.simpleorgchart.profilefield.ProfileFieldOrigin;
import com.jm.simpleorgchart.user.UserRole;

class ProfileHistoryEventTests {

	private final OrganisationHistoryReducer reducer = new OrganisationHistoryReducer();

	static Stream<OrganisationHistoryEvent> codecEvents() {
		var before = person(PERSON, null, Set.of(UserRole.USER));
		var after = with(before, new StandardProfile("Pat", null, null, null, null, null, null, null, List.of("Java"), List.of(), List.of()), List.of(), List.of(), null);
		var custom = with(before, null, List.of(new CustomProfileValue.ShortText(FIELD, "Value")), List.of(), null);
		var photo = with(before, null, List.of(), List.of(), new PhotoDigest("a".repeat(64)));
		var definition = definition(FIELD, CustomFieldType.SHORT_TEXT, List.of());
		return Stream.of(new ProfileHistoryEvent.StandardReplaced(before, after, Map.of("actor", "Administrator")),
				new ProfileHistoryEvent.FieldVisibilityChanged(before, with(before, null, List.of(), List.of(new HiddenField(FIELD)), null), Map.of("actor", "Administrator")),
				new ProfileHistoryEvent.CustomValuesChanged(before, custom, Map.of("actor", "Administrator")),
				new ProfileFieldHistoryEvent.DefinitionCreated(definition, List.of(), List.of(), Map.of("actor", "Administrator")),
				new ProfilePhotoHistoryEvent.Added(before, photo, new ProfilePhotoHistoryEvent.PhotoReference(photo.photo(), 1), Map.of("actor", "Administrator")));
	}

	@Test
	void standardProfileReplacementRoundTripsLinksAndOrderedSkills() {
		var beforePerson = person(PERSON, null, Set.of(UserRole.USER));
		var before = state(beforePerson, List.of());
		var profile = new StandardProfile("Pat", "they/them", "London", "Europe/London", "+44 20", "4420",
				"Monday to Friday", "Platform engineering", List.of("Java", "SQL"), List.of("Systems", "Delivery"), List.of(
						new ProfileLink(id(19), ProfileLinkType.OTHER, "Second", "https://second.example", 1),
						new ProfileLink(id(9), ProfileLinkType.SLACK, "First", "https://first.example", 0)));
		var afterPerson = with(beforePerson, profile, List.of(), List.of(), null);
		var after = state(afterPerson, List.of());

		assertTransition(before, after, new ProfileHistoryEvent.StandardReplaced(beforePerson, afterPerson, Map.of("actor", "Administrator")),
				"profile.standard-replaced");
		assertThat(after.people().getFirst().profile().links()).extracting(ProfileLink::id).containsExactly(id(9), id(19));
		assertThat(after.people().getFirst().profile().links()).extracting(ProfileLink::displayOrder).containsExactly(0, 1);
		assertThat(after.people().getFirst().profile().skills()).containsExactly("Java", "SQL");
		assertThat(after.people().getFirst().profile().expertise()).containsExactly("Systems", "Delivery");
	}

	@Test
	void customValueReplacementRoundTripsEveryTypedValue() {
		var definitions = List.of(
				definition(id(20), CustomFieldType.DECIMAL, List.of()), definition(id(21), CustomFieldType.DATE, List.of()),
				definition(id(22), CustomFieldType.BOOLEAN, List.of()), definition(id(23), CustomFieldType.SINGLE_SELECT, List.of(new FieldOption(id(31), "One", 0, true))),
				definition(id(24), CustomFieldType.MULTI_SELECT, List.of(new FieldOption(id(33), "Three", 1, true), new FieldOption(id(32), "Two", 0, true))));
		var beforePerson = person(PERSON, null, Set.of(UserRole.USER));
		var values = List.<CustomProfileValue>of(new CustomProfileValue.Decimal(id(20), "123.4500"),
				new CustomProfileValue.CalendarDate(id(21), LocalDate.of(2026, 12, 2)), new CustomProfileValue.BooleanValue(id(22), true),
				new CustomProfileValue.SingleSelect(id(23), id(31)), new CustomProfileValue.MultiSelect(id(24), List.of(id(33), id(32))));
		var afterPerson = with(beforePerson, null, values, List.of(), null);
		var before = state(beforePerson, definitions);
		var after = state(afterPerson, definitions);

		assertTransition(before, after, new ProfileHistoryEvent.CustomValuesChanged(beforePerson, afterPerson, Map.of("actor", "Administrator")),
				"profile.custom-values-changed");
		assertThat(after.people().getFirst().customValues()).containsExactlyElementsOf(values.stream().sorted(java.util.Comparator.comparing(CustomProfileValue::definitionId)).toList());
	}

	@Test
	void fieldVisibilityRoundTripsHiddenFieldMembership() {
		var definition = definition(FIELD, CustomFieldType.SHORT_TEXT, List.of());
		var beforePerson = person(PERSON, null, Set.of(UserRole.USER));
		var afterPerson = with(beforePerson, null, List.of(), List.of(new HiddenField(FIELD)), null);
		var before = state(beforePerson, List.of(definition));
		var after = state(afterPerson, List.of(definition));

		assertTransition(before, after, new ProfileHistoryEvent.FieldVisibilityChanged(beforePerson, afterPerson, Map.of("actor", "Administrator")),
				"profile.field-visibility-changed");
	}

	@Test
	void fieldAndOptionEventsRoundTripDefinitionAndOptionOrder() {
		var base = state(person(PERSON, null, Set.of(UserRole.USER)), List.of());
		var initial = definition(FIELD, CustomFieldType.SINGLE_SELECT, List.of(new FieldOption(OPTION, "One", 1, true)));
		var withDefinition = state(base.people().getFirst(), List.of(initial));
		var addedOption = definition(FIELD, CustomFieldType.SINGLE_SELECT, List.of(new FieldOption(id(7), "Two", 0, true), new FieldOption(OPTION, "One", 1, true)));
		var reordered = definition(FIELD, CustomFieldType.SINGLE_SELECT, List.of(new FieldOption(id(7), "Two", 1, true), new FieldOption(OPTION, "One", 0, true)));
		var archived = definition(FIELD, CustomFieldType.SINGLE_SELECT, List.of(new FieldOption(id(7), "Two", 1, false), new FieldOption(OPTION, "One", 0, true)));

		assertTransition(base, withDefinition, new ProfileFieldHistoryEvent.DefinitionCreated(initial, List.of(), List.of(), Map.of("actor", "Administrator")),
				"profile-field.created");
		assertTransition(withDefinition, state(base.people().getFirst(), List.of(addedOption)),
				new ProfileFieldHistoryEvent.OptionCreated(initial, addedOption, List.of(), List.of(), Map.of("actor", "Administrator")), "profile-field.option-created");
		assertTransition(state(base.people().getFirst(), List.of(addedOption)), state(base.people().getFirst(), List.of(reordered)),
				new ProfileFieldHistoryEvent.OptionsReordered(addedOption, reordered, List.of(), List.of(), Map.of("actor", "Administrator")), "profile-field.options-reordered");
		assertTransition(state(base.people().getFirst(), List.of(reordered)), state(base.people().getFirst(), List.of(archived)),
				new ProfileFieldHistoryEvent.OptionActivationChanged(reordered, archived, List.of(), List.of(), Map.of("actor", "Administrator")), "profile-field.option-activation-changed");
		assertThat(reordered.options()).extracting(FieldOption::id).containsExactly(OPTION, id(7));
		assertThat(reordered.options()).extracting(FieldOption::displayOrder).containsExactly(0, 1);
	}

	@Test
	void definitionDeletionRetainsAndRestoresDependentValuesAndVisibility() {
		var definition = definition(FIELD, CustomFieldType.MULTI_SELECT, List.of(new FieldOption(OPTION, "One", 0, true)));
		var beforePerson = with(person(PERSON, null, Set.of(UserRole.USER)), null,
				List.of(new CustomProfileValue.MultiSelect(FIELD, List.of(OPTION))), List.of(new HiddenField(FIELD)), null);
		var afterPerson = with(beforePerson, null, List.of(), List.of(), null);
		var before = state(beforePerson, List.of(definition));
		var after = state(afterPerson, List.of());
		var beforeFields = List.of(new ProfileFieldHistoryEvent.PersonFieldState(PERSON, beforePerson.customValues(), beforePerson.hiddenFields()));
		var afterFields = List.of(new ProfileFieldHistoryEvent.PersonFieldState(PERSON, afterPerson.customValues(), afterPerson.hiddenFields()));

		assertTransition(before, after, new ProfileFieldHistoryEvent.DefinitionDeleted(definition, beforeFields, afterFields, Map.of("actor", "Administrator")),
				"profile-field.deleted");
	}

	@Test
	void canonicalizesOppositeTwoPersonFieldPayloadOrdersAndRestoresEachPerson() {
		var definition = definition(FIELD, CustomFieldType.SHORT_TEXT, List.of());
		var first = with(person(PERSON, null, Set.of(UserRole.USER)), null, List.of(new CustomProfileValue.ShortText(FIELD, "First")), List.of(new HiddenField(FIELD)), null);
		var second = with(person(id(8), null, Set.of(UserRole.USER)), null, List.of(new CustomProfileValue.ShortText(FIELD, "Second")), List.of(), null);
		var before = new OrganisationHistoryState(OrganisationHistoryStateTests.setup(), List.of(first, second), List.of(), List.of(), List.of(), List.of(definition));
		var clearedFirst = with(first, null, List.of(), List.of(), null);
		var clearedSecond = with(second, null, List.of(), List.of(), null);
		var after = new OrganisationHistoryState(OrganisationHistoryStateTests.setup(), List.of(clearedFirst, clearedSecond), List.of(), List.of(), List.of(), List.of());
		var event = new ProfileFieldHistoryEvent.DefinitionDeleted(definition,
				List.of(new ProfileFieldHistoryEvent.PersonFieldState(second.id(), second.customValues(), second.hiddenFields()), new ProfileFieldHistoryEvent.PersonFieldState(first.id(), first.customValues(), first.hiddenFields())),
				List.of(new ProfileFieldHistoryEvent.PersonFieldState(first.id(), clearedFirst.customValues(), clearedFirst.hiddenFields()), new ProfileFieldHistoryEvent.PersonFieldState(second.id(), clearedSecond.customValues(), clearedSecond.hiddenFields())), Map.of());
		assertThat(event.previousPeople()).extracting(ProfileFieldHistoryEvent.PersonFieldState::personId).containsExactly(PERSON, id(8));
		assertThat(reducer.apply(before, event)).isEqualTo(after);
		assertThat(reducer.apply(after, event.inverse())).isEqualTo(before);
	}

	@Test
	void rejectsMislabelledFieldLifecycleDeltas() {
		var one = definition(FIELD, CustomFieldType.SINGLE_SELECT, List.of(new FieldOption(OPTION, "One", 0, true)));
		var mutated = definition(FIELD, CustomFieldType.SINGLE_SELECT, List.of(new FieldOption(OPTION, "Changed", 0, true), new FieldOption(id(7), "Two", 1, true)));
		assertThatThrownBy(() -> new ProfileFieldHistoryEvent.OptionCreated(one, mutated, List.of(), List.of(), Map.of())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ProfileFieldHistoryEvent.DefinitionActivationChanged(one, definition(FIELD, CustomFieldType.SINGLE_SELECT, List.of(new FieldOption(OPTION, "Changed", 0, true))), List.of(), List.of(), Map.of())).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void photoAddReplaceAndDeleteRoundTripDigestAndProcessedSizeWithoutBytes() {
		var noPhoto = person(PERSON, null, Set.of(UserRole.USER));
		var first = with(noPhoto, null, List.of(), List.of(), new PhotoDigest("a".repeat(64)));
		var second = with(first, null, List.of(), List.of(), new PhotoDigest("b".repeat(64)));
		var without = with(second, null, List.of(), List.of(), null);
		var noPhotoState = state(noPhoto, List.of());
		var firstState = state(first, List.of());
		var secondState = state(second, List.of());
		var withoutState = state(without, List.of());
		var firstReference = new ProfilePhotoHistoryEvent.PhotoReference(first.photo(), 12_345);
		var secondReference = new ProfilePhotoHistoryEvent.PhotoReference(second.photo(), 54_321);

		assertTransition(noPhotoState, firstState, new ProfilePhotoHistoryEvent.Added(noPhoto, first, firstReference, Map.of("actor", "Administrator")), "profile.photo-added");
		assertTransition(firstState, secondState, new ProfilePhotoHistoryEvent.Replaced(first, second, firstReference, secondReference, Map.of("actor", "Administrator")), "profile.photo-replaced");
		assertTransition(secondState, withoutState, new ProfilePhotoHistoryEvent.Deleted(second, without, secondReference, Map.of("actor", "Administrator")), "profile.photo-deleted");
		assertThat(secondState.people().getFirst().photo().sha256()).isEqualTo("b".repeat(64));
	}

	private void assertTransition(OrganisationHistoryState before, OrganisationHistoryState after, OrganisationHistoryEvent event, String type) {
		assertThat(event.stableType()).isEqualTo(type);
		assertThat(event.schemaVersion()).isEqualTo(1);
		assertThat(reducer.apply(before, event)).isEqualTo(after);
		assertThat(reducer.apply(after, event.inverse())).isEqualTo(before);
		assertThat(event.inverse().inverse()).isEqualTo(event);
	}

	private static OrganisationHistoryState state(Person person, List<FieldDefinition> definitions) {
		return new OrganisationHistoryState(OrganisationHistoryStateTests.setup(), List.of(person), List.of(), List.of(), List.of(), definitions);
	}

	private static Person with(Person person, StandardProfile profile, List<CustomProfileValue> values, List<HiddenField> hidden, PhotoDigest photo) {
		return new Person(person.id(), person.fullName(), person.email(), person.positionId(), person.supplierName(), person.roles(), person.onboardingState(),
				profile, values, hidden, photo);
	}

	private static FieldDefinition definition(java.util.UUID id, CustomFieldType type, List<FieldOption> options) {
		return new FieldDefinition(id, "field-" + id.getLeastSignificantBits(), ProfileFieldOrigin.CUSTOM, null, type,
				"Field " + id.getLeastSignificantBits(), null, "CUSTOM", 0, true, true, true, true, false, false, options);
	}
}
