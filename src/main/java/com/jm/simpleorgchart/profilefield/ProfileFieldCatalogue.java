package com.jm.simpleorgchart.profilefield;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ProfileFieldCatalogue {

	private final ProfileFieldDefinitionRepository definitions;

	public ProfileFieldCatalogue(ProfileFieldDefinitionRepository definitions) {
		this.definitions = Objects.requireNonNull(definitions, "Profile field definition repository is required");
	}

	@Transactional(readOnly = true)
	public ProfileFieldDefinition require(UUID id) {
		UUID definitionId = Objects.requireNonNull(id, "Profile field definition ID is required");
		ProfileFieldDefinition definition = definitions.findById(definitionId)
				.orElseThrow(() -> new IllegalArgumentException("Profile field definition does not exist"));
		SystemProfileField.fromId(definitionId).ifPresentOrElse(
				field -> validateSystemDefinition(field, definition),
				() -> rejectUnknownSystemDefinition(definition));
		return definition;
	}

	@Transactional(readOnly = true)
	public ProfileFieldDefinition requireSystem(SystemProfileField systemField) {
		SystemProfileField required = Objects.requireNonNull(systemField, "System profile field is required");
		ProfileFieldDefinition definition = require(required.id());
		validateSystemDefinition(required, definition);
		return definition;
	}

	@Transactional(readOnly = true)
	public List<ProfileFieldDefinition> listActive() {
		List<ProfileFieldDefinition> activeDefinitions = definitions.findAllActiveOrderByDisplayOrder();
		for (ProfileFieldDefinition definition : activeDefinitions) {
			if (definition.getOrigin() == ProfileFieldOrigin.SYSTEM) {
				SystemProfileField systemField = SystemProfileField.fromId(definition.getId())
						.orElseThrow(() -> inconsistentSystemDefinition());
				validateSystemDefinition(systemField, definition);
			}
		}
		for (SystemProfileField systemField : SystemProfileField.values()) {
			ProfileFieldDefinition definition = activeDefinitions.stream()
					.filter(candidate -> candidate.getId().equals(systemField.id()))
					.findFirst()
					.orElseThrow(() -> new IllegalArgumentException("Profile field definition does not exist"));
			validateSystemDefinition(systemField, definition);
		}
		return activeDefinitions;
	}

	private static void validateSystemDefinition(SystemProfileField required, ProfileFieldDefinition definition) {
		if (definition.getOrigin() != ProfileFieldOrigin.SYSTEM
				|| !definition.getStableKey().equals(required.stableKey())
				|| definition.getSystemFieldShape() != required.shape()
				|| definition.getCustomFieldType() != null
				|| !definition.getLabel().equals(required.label())
				|| !definition.getDisplaySection().equals(required.displaySection())
				|| definition.getDisplayOrder() != required.displayOrder()
				|| !definition.isActive()
				|| (!required.userHideable() && definition.isUserHideable())
				|| !definition.isKeyLocked()
				|| !definition.isTypeLocked()
				|| definition.isHideabilityLocked() != !required.userHideable()
				|| !definition.isDeletionLocked()) {
			throw inconsistentSystemDefinition();
		}
	}

	private static void rejectUnknownSystemDefinition(ProfileFieldDefinition definition) {
		if (definition.getOrigin() == ProfileFieldOrigin.SYSTEM) throw inconsistentSystemDefinition();
	}

	private static IllegalStateException inconsistentSystemDefinition() {
		return new IllegalStateException("System profile field definition is inconsistent");
	}
}
