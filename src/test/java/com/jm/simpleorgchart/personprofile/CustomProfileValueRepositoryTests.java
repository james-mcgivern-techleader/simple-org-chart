package com.jm.simpleorgchart.personprofile;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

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
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import({CustomProfileValueService.class, CustomFieldDefinitionService.class, OrganisationWriteGuard.class})
class CustomProfileValueRepositoryTests extends PostgresIntegrationTest {

	@Autowired private JdbcTemplate jdbc;
	@Autowired private PersonCustomFieldValueRepository values;
	@Autowired private ProfileFieldDefinitionRepository definitions;
	@Autowired private ProfileFieldOptionRepository options;
	@Autowired private UserRepository users;
	@Autowired private CustomProfileValueService customValues;
	@Autowired private CustomFieldDefinitionService customDefinitions;
	@Autowired private PersonFieldVisibilityRepository visibility;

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
		ProfileFieldDefinition field = customDefinitions.create(new CustomFieldDefinitionCommand("office", CustomFieldType.SINGLE_SELECT,
				"Office", null, "CUSTOM", 20, true, true, List.of(new CustomFieldDefinitionCommand.Option(null, "London", 0, true))));
		ProfileFieldOption london = options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(field.getId()).getFirst();
		customValues.replaceActiveValues(person.getId(), List.of(new CustomProfileValueCommand.SingleSelect(field.getId(), london.getId())));
		visibility.saveAndFlush(PersonFieldVisibility.hidden(person.getId(), field.getId()));

		customDefinitions.replace(field.getId(), new CustomFieldDefinitionCommand("office", CustomFieldType.SINGLE_SELECT,
				"Office", null, "CUSTOM", 20, true, true, List.of(new CustomFieldDefinitionCommand.Option(london.getId(), "London", 0, false))), 0);

		assertThat(customValues.listAllValues(person.getId())).containsExactly(new CustomProfileValue.SingleSelect(field.getId(), london.getId()));
		assertThat(visibility.findAllByPersonId(person.getId())).isEmpty();
	}
}
