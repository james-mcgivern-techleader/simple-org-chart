package com.jm.simpleorgchart.profilefield;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jm.simpleorgchart.PostgresIntegrationTest;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
class ProfileFieldDefinitionRepositoryTests extends PostgresIntegrationTest {

	@Autowired
	private ProfileFieldDefinitionRepository repository;
	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void activeLabelsAreCaseInsensitivelyUnique() {
		repository.saveAndFlush(ProfileFieldDefinition.custom("favouriteColour", "Favourite colour",
				CustomFieldType.SHORT_TEXT, true));

		assertThatThrownBy(() -> repository.saveAndFlush(ProfileFieldDefinition.custom("officeColour", "FAVOURITE COLOUR",
				CustomFieldType.SHORT_TEXT, true)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void seededSystemFieldsAreCompleteAndDeterministicallyOrdered() {
		List<ProfileFieldDefinition> definitions = repository.findAllActiveOrderByDisplayOrder();

		assertThat(definitions).hasSize(SystemProfileField.values().length);
		assertThat(definitions).extracting(ProfileFieldDefinition::getId)
				.containsExactlyElementsOf(List.of(SystemProfileField.values()).stream()
						.sorted(SystemProfileField.displayOrderComparator())
						.map(SystemProfileField::id)
						.toList());
		for (SystemProfileField field : SystemProfileField.values()) {
			ProfileFieldDefinition definition = repository.findById(field.id()).orElseThrow();
			assertThat(definition.getOrigin()).isEqualTo(ProfileFieldOrigin.SYSTEM);
			assertThat(definition.getStableKey()).isEqualTo(field.stableKey());
			assertThat(definition.getSystemFieldShape()).isEqualTo(field.shape());
		}
	}

	@Test
	void catalogueRequiresExistingAndConsistentSystemDefinitions() {
		ProfileFieldCatalogue catalogue = new ProfileFieldCatalogue(repository);

		assertThat(catalogue.require(SystemProfileField.FULL_NAME.id()).getStableKey()).isEqualTo("fullName");
		assertThat(catalogue.requireSystem(SystemProfileField.TEAM).getId()).isEqualTo(SystemProfileField.TEAM.id());
		assertThat(catalogue.listActive()).extracting(ProfileFieldDefinition::getId)
				.containsExactlyElementsOf(repository.findAllActiveOrderByDisplayOrder().stream()
						.map(ProfileFieldDefinition::getId).toList());
		assertThatThrownBy(() -> catalogue.require(UUID.randomUUID()))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Profile field definition does not exist");
	}

	@Test
	void catalogueRejectsMissingSystemSeedBeforeReturningActiveDefinitions() {
		ProfileFieldCatalogue catalogue = new ProfileFieldCatalogue(repository);
		repository.deleteById(SystemProfileField.TEAM.id());
		repository.flush();

		assertThatThrownBy(catalogue::listActive)
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Profile field definition does not exist");
	}

	@Test
	void catalogueRejectsUnknownSystemRowsFromRequireAndActiveLists() {
		ProfileFieldCatalogue catalogue = new ProfileFieldCatalogue(repository);
		UUID unknownSystemId = UUID.fromString("00000000-0000-0000-0000-000000000099");
		insertUnknownSystemDefinition(unknownSystemId);

		assertThatThrownBy(() -> catalogue.require(unknownSystemId))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("System profile field definition is inconsistent");
		assertThatThrownBy(catalogue::listActive)
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("System profile field definition is inconsistent");
	}

	@Test
	void catalogueRejectsCorruptSystemDisplayOrderFromRequireAndActiveLists() {
		ProfileFieldCatalogue catalogue = new ProfileFieldCatalogue(repository);
		jdbc.update("UPDATE profile_field_definition SET display_order = ? WHERE id = ?", 99,
				SystemProfileField.FULL_NAME.id());

		assertThatThrownBy(() -> catalogue.require(SystemProfileField.FULL_NAME.id()))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("System profile field definition is inconsistent");
		assertThatThrownBy(catalogue::listActive)
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("System profile field definition is inconsistent");
	}

	private void insertUnknownSystemDefinition(UUID id) {
		jdbc.update("""
				INSERT INTO profile_field_definition (
					id, stable_key, origin, system_field_shape, label, display_section, display_order,
					active, user_hideable, key_locked, type_locked, hideability_locked, deletion_locked
				) VALUES (?, 'unknownSystem', 'SYSTEM', 'SCALAR_TEXT', 'Unknown system', 'PROFILE', 99,
					TRUE, FALSE, TRUE, TRUE, TRUE, TRUE)
				""", id);
	}
}
