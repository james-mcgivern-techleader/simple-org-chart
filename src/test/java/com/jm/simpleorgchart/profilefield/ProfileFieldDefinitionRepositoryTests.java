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

import com.jm.simpleorgchart.PostgresIntegrationTest;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
class ProfileFieldDefinitionRepositoryTests extends PostgresIntegrationTest {

	@Autowired
	private ProfileFieldDefinitionRepository repository;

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
}
