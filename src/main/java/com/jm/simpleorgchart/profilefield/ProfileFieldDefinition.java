package com.jm.simpleorgchart.profilefield;

import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.jm.simpleorgchart.id.UuidV7Generator;

@Entity
@Table(name = "profile_field_definition")
public class ProfileFieldDefinition {

	@Id
	@Column(nullable = false, updatable = false)
	private UUID id;

	@Column(name = "stable_key", nullable = false, updatable = false, length = 100)
	private String stableKey;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 16)
	private ProfileFieldOrigin origin;

	@Enumerated(EnumType.STRING)
	@Column(name = "system_field_shape", length = 32)
	private SystemFieldShape systemFieldShape;

	@Enumerated(EnumType.STRING)
	@Column(name = "custom_field_type", length = 32)
	private CustomFieldType customFieldType;

	@Column(nullable = false, length = 200)
	private String label;

	@Column(name = "help_text", length = 1000)
	private String helpText;

	@Column(name = "display_section", nullable = false, length = 32)
	private String displaySection;

	@Column(name = "display_order", nullable = false)
	private int displayOrder;

	@Column(nullable = false)
	private boolean active;

	@Column(name = "user_hideable", nullable = false)
	private boolean userHideable;

	@Column(name = "key_locked", nullable = false)
	private boolean keyLocked;

	@Column(name = "type_locked", nullable = false)
	private boolean typeLocked;

	@Column(name = "hideability_locked", nullable = false)
	private boolean hideabilityLocked;

	@Column(name = "deletion_locked", nullable = false)
	private boolean deletionLocked;

	@Column(name = "option_mutation_marker", nullable = false)
	private long optionMutationMarker;

	@Version
	@com.jm.simpleorgchart.history.MonotonicVersion(table="profile_field_definition")
	@Column(name = "row_version", nullable = false)
	private Long version;

	protected ProfileFieldDefinition() {
	}

	private ProfileFieldDefinition(
			UUID id,
			String stableKey,
			ProfileFieldOrigin origin,
			SystemFieldShape systemFieldShape,
			CustomFieldType customFieldType,
			String label,
			String helpText,
			String displaySection,
			int displayOrder,
			boolean active,
			boolean userHideable,
			boolean keyLocked,
			boolean typeLocked,
			boolean hideabilityLocked,
			boolean deletionLocked) {
		this.id = Objects.requireNonNull(id, "Profile field definition ID is required");
		this.stableKey = requireText(stableKey, "Profile field stable key is required");
		this.origin = Objects.requireNonNull(origin, "Profile field origin is required");
		this.systemFieldShape = systemFieldShape;
		this.customFieldType = customFieldType;
		this.label = requireText(label, "Profile field label is required");
		this.helpText = normaliseOptional(helpText);
		this.displaySection = requireText(displaySection, "Profile field display section is required");
		if (displayOrder < 0) throw new IllegalArgumentException("Profile field display order must not be negative");
		this.displayOrder = displayOrder;
		this.active = active;
		this.userHideable = userHideable;
		this.keyLocked = keyLocked;
		this.typeLocked = typeLocked;
		this.hideabilityLocked = hideabilityLocked;
		this.deletionLocked = deletionLocked;
		validateOriginMetadata();
	}

	public static ProfileFieldDefinition system(SystemProfileField field) {
		SystemProfileField systemField = Objects.requireNonNull(field, "System profile field is required");
		return new ProfileFieldDefinition(
				systemField.id(), systemField.stableKey(), ProfileFieldOrigin.SYSTEM, systemField.shape(), null,
				systemField.label(), null, systemField.displaySection(), systemField.displayOrder(), true,
				systemField.userHideable(), true, true, !systemField.userHideable(), true);
	}

	public static ProfileFieldDefinition system(SystemProfileField field, SystemFieldShape shape) {
		if (Objects.requireNonNull(field, "System profile field is required").shape() != shape) {
			throw new IllegalArgumentException("System definition shape must match its registered system field");
		}
		return system(field);
	}

	public static ProfileFieldDefinition system(SystemProfileField field, CustomFieldType customFieldType) {
		if (customFieldType != null) {
			throw new IllegalArgumentException("System definitions cannot have a custom field type");
		}
		return system(field);
	}

	public static ProfileFieldDefinition custom(
			String stableKey, String label, CustomFieldType customFieldType, boolean userHideable) {
		return custom(stableKey, label, customFieldType, null, userHideable);
	}

	public static ProfileFieldDefinition custom(
			String stableKey, String label, CustomFieldType customFieldType, SystemFieldShape systemFieldShape) {
		if (systemFieldShape != null) {
			throw new IllegalArgumentException("Custom definitions cannot have a system field shape");
		}
		return custom(stableKey, label, customFieldType, systemFieldShape, true);
	}

	private static ProfileFieldDefinition custom(
			String stableKey,
			String label,
			CustomFieldType customFieldType,
			SystemFieldShape systemFieldShape,
			boolean userHideable) {
		return new ProfileFieldDefinition(
				UuidV7Generator.generate(), stableKey, ProfileFieldOrigin.CUSTOM, systemFieldShape,
				Objects.requireNonNull(customFieldType, "Custom field type is required"), label, null,
				"CUSTOM", 0, true, userHideable, true, true, false, false);
	}

	public UUID getId() { return id; }
	public String getStableKey() { return stableKey; }
	public ProfileFieldOrigin getOrigin() { return origin; }
	public SystemFieldShape getSystemFieldShape() { return systemFieldShape; }
	public CustomFieldType getCustomFieldType() { return customFieldType; }
	public String getLabel() { return label; }
	public String getHelpText() { return helpText; }
	public String getDisplaySection() { return displaySection; }
	public int getDisplayOrder() { return displayOrder; }
	public boolean isActive() { return active; }
	public boolean isUserHideable() { return userHideable; }
	public boolean isKeyLocked() { return keyLocked; }
	public boolean isTypeLocked() { return typeLocked; }
	public boolean isHideabilityLocked() { return hideabilityLocked; }
	public boolean isDeletionLocked() { return deletionLocked; }
	public long getVersion() { return version == null ? 0 : version; }

	public void replaceCustomPresentation(
			String stableKey, CustomFieldType customFieldType, String label, String helpText,
			String displaySection, int displayOrder, boolean active, boolean userHideable) {
		if (origin != ProfileFieldOrigin.CUSTOM) throw new IllegalArgumentException("Only custom definitions may be changed");
		if (!this.stableKey.equals(requireText(stableKey, "Profile field stable key is required"))) {
			throw new IllegalArgumentException("Custom profile field key is immutable");
		}
		if (this.customFieldType != Objects.requireNonNull(customFieldType, "Custom field type is required")) {
			throw new IllegalArgumentException("Custom profile field type is immutable");
		}
		this.label = requireText(label, "Profile field label is required");
		this.helpText = normaliseOptional(helpText);
		this.displaySection = requireText(displaySection, "Profile field display section is required");
		if (displayOrder < 0) throw new IllegalArgumentException("Profile field display order must not be negative");
		this.displayOrder = displayOrder;
		this.active = active;
		this.userHideable = userHideable;
	}

	/** Only the optional system privacy policy is administrator-owned. */
	public void replaceSystemHideability(boolean userHideable) {
		if (origin != ProfileFieldOrigin.SYSTEM || hideabilityLocked) {
			throw new IllegalArgumentException("System hideability is locked");
		}
		this.userHideable = userHideable;
	}

	public void setActive(boolean active) {
		if (origin != ProfileFieldOrigin.CUSTOM) throw new IllegalArgumentException("Only custom definitions may be changed");
		this.active = active;
	}

	/** Makes option collection changes participate in this aggregate's optimistic version. */
	public void touchOptions() {
		if (origin != ProfileFieldOrigin.CUSTOM) throw new IllegalArgumentException("Only custom definitions may be changed");
		optionMutationMarker = Math.incrementExact(optionMutationMarker);
	}

	private void validateOriginMetadata() {
		if (origin == ProfileFieldOrigin.SYSTEM && (systemFieldShape == null || customFieldType != null)) {
			throw new IllegalArgumentException("System definitions require only a system field shape");
		}
		if (origin == ProfileFieldOrigin.CUSTOM && (systemFieldShape != null || customFieldType == null)) {
			throw new IllegalArgumentException("Custom definitions require only a custom field type");
		}
	}

	private static String requireText(String value, String message) {
		String normalised = normaliseOptional(value);
		if (normalised == null) throw new IllegalArgumentException(message);
		return normalised;
	}

	private static String normaliseOptional(String value) {
		if (value == null) return null;
		String normalised = value.strip();
		return normalised.isEmpty() ? null : normalised;
	}
}
