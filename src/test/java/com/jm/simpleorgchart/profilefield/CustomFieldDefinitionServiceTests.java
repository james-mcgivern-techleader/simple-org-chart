package com.jm.simpleorgchart.profilefield;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.personprofile.PersonCustomFieldValueRepository;
import com.jm.simpleorgchart.personprofile.PersonFieldVisibilityRepository;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;

@ExtendWith(MockitoExtension.class)
class CustomFieldDefinitionServiceTests {
	@Mock ProfileFieldDefinitionRepository definitions;
	@Mock ProfileFieldOptionRepository options;
	@Mock PersonCustomFieldValueRepository values;
	@Mock PersonFieldVisibilityRepository visibility;
	@Mock OrganisationWriteGuard writeGuard;

	@Test
	void rejectsOptionsForNonSelectDefinitionsBeforeWriting() {
		CustomFieldDefinitionService service = new CustomFieldDefinitionService(definitions, options, values, visibility, writeGuard);
		CustomFieldDefinitionCommand command = new CustomFieldDefinitionCommand("desk", CustomFieldType.SHORT_TEXT,
				"Desk", null, "CUSTOM", 0, true, true,
				List.of(new CustomFieldDefinitionCommand.Option(null, "London", 0, true)));

		assertThatThrownBy(() -> service.create(command))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Only select custom fields may have options");
	}

	@Test
	void requiresNewCustomDefinitionsToStartActive() {
		CustomFieldDefinitionService service = new CustomFieldDefinitionService(definitions, options, values, visibility, writeGuard);
		CustomFieldDefinitionCommand command = new CustomFieldDefinitionCommand("desk", CustomFieldType.SHORT_TEXT,
				"Desk", null, "CUSTOM", 0, false, true, List.of());

		assertThatThrownBy(() -> service.create(command))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("New custom profile fields must start active");
	}
}
