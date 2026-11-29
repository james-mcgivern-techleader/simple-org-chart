package com.jm.simpleorgchart.profilefield;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

class ProfileFieldDefinitionTests {

	private static final Set<SystemProfileField> MANDATORY = EnumSet.of(
			SystemProfileField.FULL_NAME,
			SystemProfileField.JOB_ROLE,
			SystemProfileField.TEAM,
			SystemProfileField.MANAGER_CHAIN,
			SystemProfileField.DIRECT_REPORTS,
			SystemProfileField.TEAM_PEERS);

	@Test
	void systemFieldsMatchTheSeededPrivacyMatrix() {
		assertThat(SystemProfileField.values()).hasSize(19);

		for (SystemProfileField field : SystemProfileField.values()) {
			ProfileFieldDefinition definition = ProfileFieldDefinition.system(field);

			assertThat(definition.getId()).isEqualTo(field.id());
			assertThat(definition.getStableKey()).isEqualTo(field.stableKey());
			assertThat(definition.getSystemFieldShape()).isEqualTo(field.shape());
			assertThat(definition.getCustomFieldType()).isNull();
			assertThat(definition.isActive()).isTrue();
			assertThat(definition.isKeyLocked()).isTrue();
			assertThat(definition.isTypeLocked()).isTrue();
			assertThat(definition.isDeletionLocked()).isTrue();
			assertThat(definition.isUserHideable()).isEqualTo(!MANDATORY.contains(field));
			assertThat(definition.isHideabilityLocked()).isEqualTo(MANDATORY.contains(field));
		}
	}

	@Test
	void systemDefinitionsRejectIllegalShapeOrTypeCombinations() {
		assertThatThrownBy(() -> ProfileFieldDefinition.system(
				SystemProfileField.FULL_NAME, SystemFieldShape.PHOTO))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("System definition shape must match its registered system field");
		assertThatThrownBy(() -> ProfileFieldDefinition.system(
				SystemProfileField.FULL_NAME, CustomFieldType.SHORT_TEXT))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("System definitions cannot have a custom field type");
	}

	@Test
	void customDefinitionsRequireCustomTypes() {
		assertThatThrownBy(() -> ProfileFieldDefinition.custom(
				"favouriteColour", "Favourite colour", null, true))
				.isInstanceOf(NullPointerException.class)
				.hasMessage("Custom field type is required");
		assertThatThrownBy(() -> ProfileFieldDefinition.custom(
				"favouriteColour", "Favourite colour", CustomFieldType.SHORT_TEXT, SystemFieldShape.SCALAR_TEXT))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("Custom definitions cannot have a system field shape");
	}

	@Test
	void customFieldTypesDescribeTheHttpsOnlyUrlContract() {
		assertThat(CustomFieldType.values()).extracting(Enum::name)
				.contains("HTTPS_URL")
				.doesNotContain("URL");
	}
}
