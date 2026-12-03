package com.jm.simpleorgchart.profilefield;

import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.jm.simpleorgchart.id.UuidV7Generator;

@Entity
@Table(name = "profile_field_option")
public class ProfileFieldOption {

	@Id @Column(nullable = false, updatable = false) private UUID id;
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "definition_id", nullable = false, updatable = false)
	private ProfileFieldDefinition definition;
	@Column(nullable = false, length = 200) private String label;
	@Column(name = "display_order", nullable = false) private int displayOrder;
	@Column(nullable = false) private boolean active;
	@Version @com.jm.simpleorgchart.history.MonotonicVersion(table="profile_field_option")
	@Column(name = "row_version", nullable = false) private Long version;

	protected ProfileFieldOption() { }

	private ProfileFieldOption(ProfileFieldDefinition definition, String label, int displayOrder, boolean active) {
		this.id = UuidV7Generator.generate();
		this.definition = Objects.requireNonNull(definition, "Profile field definition is required");
		update(label, displayOrder, active);
	}

	public static ProfileFieldOption create(ProfileFieldDefinition definition, String label, int displayOrder, boolean active) {
		return new ProfileFieldOption(definition, label, displayOrder, active);
	}

	public void update(String label, int displayOrder, boolean active) {
		String normalized = label == null ? null : label.strip();
		if (normalized == null || normalized.isEmpty()) throw new IllegalArgumentException("Profile field option label is required");
		if (normalized.codePointCount(0, normalized.length()) > 200) {
			throw new IllegalArgumentException("Profile field option label exceeds 200 characters");
		}
		if (displayOrder < 0) throw new IllegalArgumentException("Profile field option display order must not be negative");
		this.label = normalized;
		this.displayOrder = displayOrder;
		this.active = active;
	}

	public UUID getId() { return id; }
	public UUID getDefinitionId() { return definition.getId(); }
	public String getLabel() { return label; }
	public int getDisplayOrder() { return displayOrder; }
	public boolean isActive() { return active; }
	public long getVersion() { return version == null ? 0 : version; }
}
