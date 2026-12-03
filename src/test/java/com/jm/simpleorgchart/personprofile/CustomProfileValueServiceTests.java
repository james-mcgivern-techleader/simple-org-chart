package com.jm.simpleorgchart.personprofile;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.profilefield.CustomFieldType;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinition;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinitionRepository;
import com.jm.simpleorgchart.profilefield.ProfileFieldOptionRepository;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.user.UserRepository;

@ExtendWith(MockitoExtension.class)
class CustomProfileValueServiceTests {
	@Mock PersonCustomFieldValueRepository values;
	@Mock ProfileFieldDefinitionRepository definitions;
	@Mock ProfileFieldOptionRepository options;
	@Mock PersonFieldVisibilityRepository visibility;
	@Mock UserRepository users;
	@Mock OrganisationWriteGuard writeGuard;

	@Test
	void rejectsNonCanonicalDecimalBeforePersistingAValue() {
		CustomProfileValueService service = new CustomProfileValueService(values, definitions, options, visibility, users, writeGuard, org.mockito.Mockito.mock(com.jm.simpleorgchart.directory.DirectorySearchRefreshService.class), com.jm.simpleorgchart.history.ProfileHistoryTestSnapshots.empty());
		ProfileFieldDefinition definition = ProfileFieldDefinition.custom("budget", "Budget", CustomFieldType.DECIMAL, true);
		org.mockito.Mockito.when(users.existsById(org.mockito.ArgumentMatchers.any())).thenReturn(true);
		org.mockito.Mockito.when(definitions.findById(definition.getId())).thenReturn(java.util.Optional.of(definition));
		org.mockito.Mockito.when(values.findAllByPersonIdOrderByDefinitionId(org.mockito.ArgumentMatchers.any())).thenReturn(List.of());
		org.mockito.Mockito.when(writeGuard.lock(org.mockito.ArgumentMatchers.any())).thenReturn(org.mockito.Mockito.mock(com.jm.simpleorgchart.setup.OrganisationWrite.class));

		assertThatThrownBy(() -> service.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), java.util.UUID.randomUUID(),
				List.of(new CustomProfileValueCommand.Decimal(definition.getId(), "1e3"))))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Decimal must be a plain canonical decimal string");
	}

	@Test
	void acceptsTwentyIntegerDigitsButRejectsTwentyOneForNumericThirtyTen() {
		CustomProfileValueService service = decimalService();
		ProfileFieldDefinition definition = ProfileFieldDefinition.custom("decimal-boundary", "Decimal boundary", CustomFieldType.DECIMAL, true);
		org.mockito.Mockito.when(definitions.findById(definition.getId())).thenReturn(java.util.Optional.of(definition));

		assertThatCode(() -> service.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), java.util.UUID.randomUUID(),
				List.of(new CustomProfileValueCommand.Decimal(definition.getId(), "12345678901234567890.1234567890"))))
				.doesNotThrowAnyException();
		assertThatThrownBy(() -> service.replaceActiveValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), java.util.UUID.randomUUID(),
				List.of(new CustomProfileValueCommand.Decimal(definition.getId(), "123456789012345678901.123456789"))))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Decimal must be canonical NUMERIC(30,10)");
	}

	private CustomProfileValueService decimalService() {
		CustomProfileValueService service = new CustomProfileValueService(values, definitions, options, visibility, users, writeGuard, org.mockito.Mockito.mock(com.jm.simpleorgchart.directory.DirectorySearchRefreshService.class), com.jm.simpleorgchart.history.ProfileHistoryTestSnapshots.empty());
		org.mockito.Mockito.when(users.existsById(org.mockito.ArgumentMatchers.any())).thenReturn(true);
		org.mockito.Mockito.when(values.findAllByPersonIdOrderByDefinitionId(org.mockito.ArgumentMatchers.any())).thenReturn(List.of());
		org.mockito.Mockito.when(writeGuard.lock(org.mockito.ArgumentMatchers.any())).thenReturn(org.mockito.Mockito.mock(com.jm.simpleorgchart.setup.OrganisationWrite.class));
		return service;
	}
}
