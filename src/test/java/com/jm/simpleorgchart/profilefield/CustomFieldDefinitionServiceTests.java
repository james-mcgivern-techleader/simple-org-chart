package com.jm.simpleorgchart.profilefield;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.personprofile.PersonCustomFieldValueRepository;
import com.jm.simpleorgchart.personprofile.PersonCustomFieldValue;
import com.jm.simpleorgchart.personprofile.PersonFieldVisibilityRepository;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.setup.OrganisationWrite;

@ExtendWith(MockitoExtension.class)
class CustomFieldDefinitionServiceTests {
	@Mock ProfileFieldDefinitionRepository definitions;
	@Mock ProfileFieldOptionRepository options;
	@Mock PersonCustomFieldValueRepository values;
	@Mock PersonFieldVisibilityRepository visibility;
	@Mock OrganisationWriteGuard writeGuard;
	@Mock OrganisationWrite write;

	@Test
	void rejectsOptionsForNonSelectDefinitionsBeforeWriting() {
		CustomFieldDefinitionService service = new CustomFieldDefinitionService(definitions, options, values, visibility, writeGuard, org.mockito.Mockito.mock(com.jm.simpleorgchart.directory.DirectorySearchRefreshService.class), org.mockito.Mockito.mock(com.jm.simpleorgchart.history.ProfileFieldHistoryRecorder.class));
		CustomFieldDefinitionCommand command = new CustomFieldDefinitionCommand("desk", CustomFieldType.SHORT_TEXT,
				"Desk", null, "CUSTOM", 0, true, true,
				List.of(new CustomFieldDefinitionCommand.Option(null, "London", 0, true)));

		assertThatThrownBy(() -> service.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), command))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Only select custom fields may have options");
	}

	@Test
	void requiresNewCustomDefinitionsToStartActive() {
		CustomFieldDefinitionService service = new CustomFieldDefinitionService(definitions, options, values, visibility, writeGuard, org.mockito.Mockito.mock(com.jm.simpleorgchart.directory.DirectorySearchRefreshService.class), org.mockito.Mockito.mock(com.jm.simpleorgchart.history.ProfileFieldHistoryRecorder.class));
		CustomFieldDefinitionCommand command = new CustomFieldDefinitionCommand("desk", CustomFieldType.SHORT_TEXT,
				"Desk", null, "CUSTOM", 0, false, true, List.of());

		assertThatThrownBy(() -> service.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), command))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("New custom profile fields must start active");
	}

	@Test
	void omittingAnAlreadyInactiveUsedOptionDoesNotAdvanceTheOrganisationWrite() {
		CustomFieldDefinitionService service = new CustomFieldDefinitionService(definitions, options, values, visibility, writeGuard, org.mockito.Mockito.mock(com.jm.simpleorgchart.directory.DirectorySearchRefreshService.class), org.mockito.Mockito.mock(com.jm.simpleorgchart.history.ProfileFieldHistoryRecorder.class));
		ProfileFieldDefinition definition = ProfileFieldDefinition.custom("legacyOffice", "Legacy office", CustomFieldType.SINGLE_SELECT, true);
		ProfileFieldOption archived = ProfileFieldOption.create(definition, "London", 0, false);
		when(writeGuard.lock(org.mockito.ArgumentMatchers.any())).thenReturn(write);
		when(definitions.findById(definition.getId())).thenReturn(java.util.Optional.of(definition));
		when(options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(definition.getId())).thenReturn(List.of(archived));
		when(values.findAllUsingOption(archived.getId())).thenReturn(List.of(org.mockito.Mockito.mock(PersonCustomFieldValue.class)));

		service.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), definition.getId(), new CustomFieldDefinitionCommand("legacyOffice", CustomFieldType.SINGLE_SELECT,
				"Legacy office", null, "CUSTOM", 0, true, true, List.of()), 0);

		verify(write, never()).record(org.mockito.ArgumentMatchers.any());
		verify(definitions, never()).saveAndFlush(definition);
	}
}
