package com.jm.simpleorgchart.personprofile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.context.annotation.Import;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.profilefield.CustomFieldType;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinition;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinitionRepository;
import com.jm.simpleorgchart.profilefield.ProfileFieldOption;
import com.jm.simpleorgchart.profilefield.ProfileFieldOptionRepository;
import com.jm.simpleorgchart.profilefield.CustomFieldDefinitionCommand;
import com.jm.simpleorgchart.profilefield.CustomFieldDefinitionService;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@org.springframework.boot.test.context.SpringBootTest
@org.springframework.transaction.annotation.Transactional
@com.jm.simpleorgchart.ConfiguredApplicationTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import({CustomProfileValueService.class, CustomFieldDefinitionService.class, OrganisationWriteGuard.class,
        com.jm.simpleorgchart.directory.DirectorySearchRefreshService.class, com.jm.simpleorgchart.directory.DirectorySearchProjector.class})
class CustomProfileValueRepositoryTests extends PostgresIntegrationTest {

	@Autowired private JdbcTemplate jdbc;
	@Autowired private PersonCustomFieldValueRepository values;
	@Autowired private ProfileFieldDefinitionRepository definitions;
	@Autowired private ProfileFieldOptionRepository options;
	@Autowired private UserRepository users;
	@Autowired private CustomProfileValueService customValues;
	@Autowired private CustomFieldDefinitionService customDefinitions;
	@Autowired private PersonFieldVisibilityRepository visibility;
	@Autowired private ApplicationSetupRepository setup;

	@Test
	void typedCustomValueStorageIsPresent() {
		String table = jdbc.queryForObject("SELECT to_regclass('person_custom_field_value')::text", String.class);

		assertThat(table).isEqualTo("person_custom_field_value");
	}

	@Test
	void persistsASelectOnlyWithAnOptionOwnedByItsDefinition() {
		User person = users.saveAndFlush(User.provision("Jamie", EmailAddress.of("jamie@example.test"), java.util.Set.of(UserRole.USER)));
		ProfileFieldDefinition field = definitions.saveAndFlush(ProfileFieldDefinition.custom("office", "Office", CustomFieldType.SINGLE_SELECT, true));
		ProfileFieldOption london = options.saveAndFlush(ProfileFieldOption.create(field, "London", 0, true));
		PersonCustomFieldValue value = PersonCustomFieldValue.create(person.getId(), field.getId(), CustomFieldType.SINGLE_SELECT);
		value.setSingleOption(london.getId());

		values.saveAndFlush(value);

		assertThat(values.findAllByPersonIdOrderByDefinitionId(person.getId())).singleElement()
				.extracting(PersonCustomFieldValue::getSingleOptionId).isEqualTo(london.getId());
	}

	@Test
	void deactivatingASelectedOptionArchivesItAndRemovesAnOtherwiseOrphanedOverride() {
		User person = users.saveAndFlush(User.provision("Avery", EmailAddress.of("avery@example.test"), java.util.Set.of(UserRole.USER)));
		ProfileFieldDefinition field = customDefinitions.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), new CustomFieldDefinitionCommand("office", CustomFieldType.SINGLE_SELECT,
				"Office", null, "CUSTOM", 20, true, true, List.of(new CustomFieldDefinitionCommand.Option(null, "London", 0, true))));
		ProfileFieldOption london = options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(field.getId()).getFirst();
		customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.SingleSelect(field.getId(), london.getId())));
		visibility.saveAndFlush(PersonFieldVisibility.hidden(person.getId(), field.getId()));

		customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), field.getId(), new CustomFieldDefinitionCommand("office", CustomFieldType.SINGLE_SELECT,
				"Office", null, "CUSTOM", 20, true, true, List.of(new CustomFieldDefinitionCommand.Option(london.getId(), "London", 0, false))), 0);

		assertThat(customValues.listAllValues(person.getId())).containsExactly(new CustomProfileValue.SingleSelect(field.getId(), london.getId()));
		assertThat(visibility.findAllByPersonId(person.getId())).isEmpty();
	}

	@Test
	void storesEveryCustomTypeWithItsBoundedCanonicalRepresentation() {
		User person = person("types");
		ProfileFieldDefinition shortText = field("short", CustomFieldType.SHORT_TEXT, List.of());
		ProfileFieldDefinition longText = field("long", CustomFieldType.LONG_TEXT, List.of());
		ProfileFieldDefinition decimal = field("decimal", CustomFieldType.DECIMAL, List.of());
		ProfileFieldDefinition bool = field("bool", CustomFieldType.BOOLEAN, List.of());
		ProfileFieldDefinition date = field("date", CustomFieldType.DATE, List.of());
		ProfileFieldDefinition url = field("url", CustomFieldType.HTTPS_URL, List.of());
		ProfileFieldDefinition email = field("customemail", CustomFieldType.EMAIL, List.of());
		ProfileFieldDefinition phone = field("customphone", CustomFieldType.PHONE, List.of());
		ProfileFieldDefinition single = field("single", CustomFieldType.SINGLE_SELECT, List.of("One"));
		ProfileFieldDefinition multi = field("multi", CustomFieldType.MULTI_SELECT, List.of("One", "Two"));
		List<ProfileFieldOption> singleOptions = optionList(single);
		List<ProfileFieldOption> multiOptions = optionList(multi);

		List<CustomProfileValue> saved = customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(
				new CustomProfileValueCommand.ShortText(shortText.getId(), " short "),
				new CustomProfileValueCommand.LongText(longText.getId(), " long "),
				new CustomProfileValueCommand.Decimal(decimal.getId(), "123.4500000000"),
				new CustomProfileValueCommand.BooleanValue(bool.getId(), false),
				new CustomProfileValueCommand.CalendarDate(date.getId(), LocalDate.of(2026, 11, 30)),
				new CustomProfileValueCommand.HttpsUrl(url.getId(), "https://example.test/path"),
				new CustomProfileValueCommand.Email(email.getId(), "person@example.test"),
				new CustomProfileValueCommand.Phone(phone.getId(), "+123 456 789 012 345 678 901 234 567 890"),
				new CustomProfileValueCommand.SingleSelect(single.getId(), singleOptions.getFirst().getId()),
				new CustomProfileValueCommand.MultiSelect(multi.getId(), multiOptions.stream().map(ProfileFieldOption::getId).toList())));

		assertThat(saved).contains(
				new CustomProfileValue.ShortText(shortText.getId(), "short"),
				new CustomProfileValue.LongText(longText.getId(), "long"),
				new CustomProfileValue.Decimal(decimal.getId(), "123.4500000000"),
				new CustomProfileValue.BooleanValue(bool.getId(), false),
				new CustomProfileValue.CalendarDate(date.getId(), LocalDate.of(2026, 11, 30)),
				new CustomProfileValue.HttpsUrl(url.getId(), "https://example.test/path"),
				new CustomProfileValue.Email(email.getId(), "person@example.test"),
				new CustomProfileValue.Phone(phone.getId(), "+123 456 789 012 345 678 901 234 567 890", "123456789012345678901234567890"),
				new CustomProfileValue.SingleSelect(single.getId(), singleOptions.getFirst().getId()),
				new CustomProfileValue.MultiSelect(multi.getId(), multiOptions.stream().map(ProfileFieldOption::getId).toList()));
	}

	@Test
	void rejectsUnsafeUrlsEmailsAndOutOfBoundsPhones() {
		User person = person("invalid");
		ProfileFieldDefinition url = field("badurl", CustomFieldType.HTTPS_URL, List.of());
		ProfileFieldDefinition email = field("bademail", CustomFieldType.EMAIL, List.of());
		ProfileFieldDefinition phone = field("badphone", CustomFieldType.PHONE, List.of());

		assertThatThrownBy(() -> customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.HttpsUrl(url.getId(), "http://example.test"))))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("URL must be an absolute HTTPS URL");
		assertThatThrownBy(() -> customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.Email(email.getId(), "no-at-sign"))))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Email must be valid");
		assertThatThrownBy(() -> customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.Phone(phone.getId(), "12"))))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("between 3 and 30 digits");
		assertThatThrownBy(() -> customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.Phone(phone.getId(), "+1234567890123456789012345678901"))))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("between 3 and 30 digits");
	}

	@Test
	void rejectsAnOptionFromAnotherDefinition() {
		User person = person("ownership");
		ProfileFieldDefinition office = field("office", CustomFieldType.SINGLE_SELECT, List.of("London"));
		ProfileFieldDefinition region = field("region", CustomFieldType.SINGLE_SELECT, List.of("EMEA"));
		UUID foreignOption = optionList(region).getFirst().getId();

		assertThatThrownBy(() -> customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.SingleSelect(office.getId(), foreignOption))))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Profile field option does not belong to its definition");
	}

	@Test
	void preservesArchivedMultiSelectChoicesForEmployeeReplacementButLetsAdministratorsRemoveThem() {
		User person = person("archive");
		ProfileFieldDefinition field = field("locations", CustomFieldType.MULTI_SELECT, List.of("London", "New York"));
		List<ProfileFieldOption> choices = optionList(field);
		UUID london = choices.getFirst().getId();
		UUID newYork = choices.getLast().getId();
		customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.MultiSelect(field.getId(), List.of(london, newYork))));
		visibility.saveAndFlush(PersonFieldVisibility.hidden(person.getId(), field.getId()));

		customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), field.getId(), command(field, List.of(option(london, "London", false), option(newYork, "New York", true))), 0);
		customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.MultiSelect(field.getId(), List.of(newYork))));

		assertThat(customValues.listAllValues(person.getId())).containsExactly(new CustomProfileValue.MultiSelect(field.getId(), List.of(london, newYork)));
		assertThat(visibility.findAllByPersonId(person.getId())).singleElement().extracting(PersonFieldVisibility::getFieldDefinitionId).isEqualTo(field.getId());

		customValues.replaceAllValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.MultiSelect(field.getId(), List.of(newYork))));

		assertThat(customValues.listAllValues(person.getId())).containsExactly(new CustomProfileValue.MultiSelect(field.getId(), List.of(newYork)));
	}

	@Test
	void reactivatingTheSoleArchivedSelectionRepublishesItVisibleByDefault() {
		User person = person("reactivate");
		ProfileFieldDefinition field = field("desk", CustomFieldType.SINGLE_SELECT, List.of("London"));
		ProfileFieldOption london = optionList(field).getFirst();
		customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.SingleSelect(field.getId(), london.getId())));
		visibility.saveAndFlush(PersonFieldVisibility.hidden(person.getId(), field.getId()));
		ProfileFieldDefinition retired = customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), field.getId(), command(field,
				List.of(option(london.getId(), "London", false))), 0);
		customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), field.getId(), command(retired, List.of(option(london.getId(), "London", true))), retired.getVersion());

		assertThat(customValues.listAllValues(person.getId())).containsExactly(new CustomProfileValue.SingleSelect(field.getId(), london.getId()));
		assertThat(visibility.findAllByPersonId(person.getId())).isEmpty();
	}

	@Test
	void acceptsTheExactLimitsAndRejectsValuesAboveThem() {
		List<String> hundred = java.util.stream.IntStream.range(0, 100).mapToObj(index -> "Option " + index).toList();
		ProfileFieldDefinition select = field("limitoptions", CustomFieldType.MULTI_SELECT, hundred);
		User person = person("limits");
		List<UUID> selected = optionList(select).stream().map(ProfileFieldOption::getId).limit(50).toList();
		customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.MultiSelect(select.getId(), selected)));
		assertThat(customValues.listAllValues(person.getId())).containsExactly(new CustomProfileValue.MultiSelect(select.getId(), selected));

		List<UUID> fiftyOne = optionList(select).stream().map(ProfileFieldOption::getId).limit(51).toList();
		assertThatThrownBy(() -> customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.MultiSelect(select.getId(), fiftyOne))))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Multi-select values must contain at most 50 options");
		assertThatThrownBy(() -> field("overoptions", CustomFieldType.SINGLE_SELECT,
				java.util.stream.IntStream.range(0, 101).mapToObj(index -> "Option " + index).toList()))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Select fields must contain at most 100 active options");
	}

	@Test
	void multiSelectLimitIncludesArchivedSelectionsPreservedForEmployeeEdits() {
		List<String> labels = java.util.stream.IntStream.range(0, 51).mapToObj(index -> "Choice " + index).toList();
		ProfileFieldDefinition field = field("archived-limit", CustomFieldType.MULTI_SELECT, labels);
		User allowedPerson = person("archived-limit-allowed");
		List<ProfileFieldOption> allowedOptions = optionList(field);
		List<UUID> allowedInitial = allowedOptions.stream().limit(49).map(ProfileFieldOption::getId).toList();
		customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), allowedPerson.getId(), List.of(new CustomProfileValueCommand.MultiSelect(field.getId(), allowedInitial)));
		ProfileFieldDefinition retired = customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), field.getId(), command(field, allowedOptions.stream()
				.map(option -> option(option.getId(), option.getLabel(), !allowedInitial.contains(option.getId()))).toList()), 0);
		UUID allowedActive = allowedOptions.getLast().getId();

		customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), allowedPerson.getId(), List.of(new CustomProfileValueCommand.MultiSelect(field.getId(), List.of(allowedActive))));

		assertThat(customValues.listAllValues(allowedPerson.getId())).containsExactly(new CustomProfileValue.MultiSelect(field.getId(),
				java.util.stream.Stream.concat(allowedInitial.stream(), java.util.stream.Stream.of(allowedActive)).sorted().toList()));

		User rejectedPerson = person("archived-limit-rejected");
		List<UUID> rejectedInitial = allowedOptions.stream().limit(50).map(ProfileFieldOption::getId).toList();
		customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), retired.getId(), command(retired, allowedOptions.stream()
				.map(option -> option(option.getId(), option.getLabel(), true)).toList()), retired.getVersion());
		customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), rejectedPerson.getId(), List.of(new CustomProfileValueCommand.MultiSelect(field.getId(), rejectedInitial)));
		ProfileFieldDefinition retiredAgain = definitions.findById(field.getId()).orElseThrow();
		customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), field.getId(), command(retiredAgain, allowedOptions.stream()
				.map(option -> option(option.getId(), option.getLabel(), !rejectedInitial.contains(option.getId()))).toList()), retiredAgain.getVersion());
		long revisionBefore = setup.findCurrentRevision().orElseThrow();
		List<CustomProfileValue> valuesBefore = customValues.listAllValues(rejectedPerson.getId());
		var searchBefore = jdbc.queryForMap("SELECT directory_text, admin_text, xmin::text AS version FROM directory_person_search WHERE person_id=?", rejectedPerson.getId());
		var searchChunksBefore = jdbc.queryForList("SELECT scope, chunk_number, source_text, document::text AS document FROM directory_person_search_chunk WHERE person_id=? ORDER BY scope, chunk_number", rejectedPerson.getId());

		assertThatThrownBy(() -> customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), rejectedPerson.getId(), List.of(
				new CustomProfileValueCommand.MultiSelect(field.getId(), List.of(allowedActive)))))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Multi-select values must contain at most 50 options including archived selections");

		assertThat(customValues.listAllValues(rejectedPerson.getId())).isEqualTo(valuesBefore);
		assertThat(setup.findCurrentRevision()).contains(revisionBefore);
		assertThat(jdbc.queryForMap("SELECT directory_text, admin_text, xmin::text AS version FROM directory_person_search WHERE person_id=?", rejectedPerson.getId())).isEqualTo(searchBefore);
		assertThat(jdbc.queryForList("SELECT scope, chunk_number, source_text, document::text AS document FROM directory_person_search_chunk WHERE person_id=? ORDER BY scope, chunk_number", rejectedPerson.getId())).isEqualTo(searchChunksBefore);
	}

	@Test
	void enforcesActiveFieldLimit() {
		for (int index = 0; index < 100; index++) field("field" + index, CustomFieldType.SHORT_TEXT, List.of());

		assertThatThrownBy(() -> field("field-over", CustomFieldType.SHORT_TEXT, List.of()))
				.isInstanceOf(IllegalStateException.class).hasMessage("At most 100 active custom profile fields are allowed");
	}

	@Test
	void keepsCustomKeysAndTypesImmutableAndPreservesDefinitionNoopsAndDeleteRules() {
		ProfileFieldDefinition definition = customDefinitions.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), new CustomFieldDefinitionCommand("immutable", CustomFieldType.SHORT_TEXT,
				"Immutable", null, "CUSTOM", 3, true, false, List.of()));
		long revisionAfterCreate = setup.findCurrentRevision().orElseThrow();

		ProfileFieldDefinition noOp = customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), definition.getId(), command(definition, List.of()), 0);

		assertThat(noOp.isActive()).isTrue();
		assertThat(noOp.isUserHideable()).isFalse();
		assertThat(noOp.getVersion()).isZero();
		assertThat(setup.findCurrentRevision()).contains(revisionAfterCreate);
		assertThatThrownBy(() -> customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), definition.getId(), new CustomFieldDefinitionCommand("renamed", CustomFieldType.SHORT_TEXT,
				"Immutable", null, "CUSTOM", 3, true, false, List.of()), 0))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Custom profile field key is immutable");
		assertThatThrownBy(() -> customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), definition.getId(), new CustomFieldDefinitionCommand("immutable", CustomFieldType.DATE,
				"Immutable", null, "CUSTOM", 3, true, false, List.of()), 0))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Custom profile field type is immutable");

		customDefinitions.delete(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), definition.getId(), 0);
		assertThat(definitions.findById(definition.getId())).isEmpty();

		ProfileFieldDefinition used = field("used", CustomFieldType.SHORT_TEXT, List.of());
		User person = person("used");
		customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.ShortText(used.getId(), "Stored")));
		assertThatThrownBy(() -> customDefinitions.delete(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), used.getId(), 0))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("must be deactivated");
	}

	@Test
	void administratorCompleteReplacementRemovesValuesArchivedByAnInactiveDefinition() {
		User person = person("inactive-definition");
		ProfileFieldDefinition field = field("legacy", CustomFieldType.SHORT_TEXT, List.of());
		customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.ShortText(field.getId(), "Archived")));
		customDefinitions.deactivate(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), field.getId(), 0);

		customValues.replaceAllValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of());

		assertThat(customValues.listAllValues(person.getId())).isEmpty();
	}

	@Test
	void optionOnlyReplacementAdvancesDefinitionVersionAndRejectsTheOldVersion() {
		ProfileFieldDefinition field = field("versioned-options", CustomFieldType.SINGLE_SELECT, List.of("London"));
		ProfileFieldOption london = optionList(field).getFirst();

		ProfileFieldDefinition updated = customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), field.getId(), command(field,
				List.of(new CustomFieldDefinitionCommand.Option(london.getId(), "London office", 0, true))), 0);

		assertThat(updated.getVersion()).isEqualTo(1);
		assertThatThrownBy(() -> customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), field.getId(), command(updated,
				List.of(new CustomFieldDefinitionCommand.Option(london.getId(), "London office", 0, false))), 0))
				.isInstanceOf(IllegalStateException.class).hasMessage("Profile field definition version does not match");
	}

	@Test
	void omittingAnAlreadyInactiveUsedOptionIsAnEffectiveNoop() {
		User person = person("inactive-option-noop");
		ProfileFieldDefinition field = field("archived-option", CustomFieldType.SINGLE_SELECT, List.of("London"));
		ProfileFieldOption london = optionList(field).getFirst();
		customValues.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(new CustomProfileValueCommand.SingleSelect(field.getId(), london.getId())));
		ProfileFieldDefinition inactive = customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), field.getId(), command(field,
				List.of(new CustomFieldDefinitionCommand.Option(london.getId(), "London", 0, false))), 0);
		long revisionAfterRetirement = setup.findCurrentRevision().orElseThrow();

		ProfileFieldDefinition noOp = customDefinitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), field.getId(), command(inactive, List.of()), inactive.getVersion());

		assertThat(noOp.getVersion()).isEqualTo(inactive.getVersion());
		assertThat(setup.findCurrentRevision()).contains(revisionAfterRetirement);
	}

	private User person(String suffix) {
		return users.saveAndFlush(User.provision("Person " + suffix, EmailAddress.of(suffix + "@example.test"), java.util.Set.of(UserRole.USER)));
	}

	private ProfileFieldDefinition field(String key, CustomFieldType type, List<String> labels) {
		List<CustomFieldDefinitionCommand.Option> options = labels.stream().map(label -> new CustomFieldDefinitionCommand.Option(null, label, labels.indexOf(label), true)).toList();
		return customDefinitions.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), new CustomFieldDefinitionCommand(key, type, key + " label", null, "CUSTOM", 1, true, true, options));
	}

	private List<ProfileFieldOption> optionList(ProfileFieldDefinition field) {
		return options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(field.getId());
	}

	private CustomFieldDefinitionCommand command(ProfileFieldDefinition field, List<CustomFieldDefinitionCommand.Option> options) {
		return new CustomFieldDefinitionCommand(field.getStableKey(), field.getCustomFieldType(), field.getLabel(), field.getHelpText(),
				field.getDisplaySection(), field.getDisplayOrder(), field.isActive(), field.isUserHideable(), options);
	}

	private static CustomFieldDefinitionCommand.Option option(UUID id, String label, boolean active) {
		return new CustomFieldDefinitionCommand.Option(id, label, 0, active);
	}
}
