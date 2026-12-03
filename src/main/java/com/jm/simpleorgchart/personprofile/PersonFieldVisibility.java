package com.jm.simpleorgchart.personprofile;

import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.jm.simpleorgchart.id.UuidV7Generator;

/** A row represents the sole non-default state: hidden from every directory viewer. */
@Entity
@Table(name = "person_field_visibility")
public class PersonFieldVisibility {

	@Id
	@Column(nullable = false, updatable = false)
	private UUID id;

	@Column(name = "person_id", nullable = false, updatable = false)
	private UUID personId;

	@Column(name = "field_definition_id", nullable = false, updatable = false)
	private UUID fieldDefinitionId;

	@Column(nullable = false, updatable = false, length = 32)
	private String visibility;

	@Version
	@com.jm.simpleorgchart.history.MonotonicVersion(table="person_field_visibility")
	@Column(name = "row_version", nullable = false)
	private Long version;

	protected PersonFieldVisibility() { }

	private PersonFieldVisibility(UUID personId, UUID fieldDefinitionId) {
		this.id = UuidV7Generator.generate();
		this.personId = Objects.requireNonNull(personId, "Person ID is required");
		this.fieldDefinitionId = Objects.requireNonNull(fieldDefinitionId, "Profile field definition ID is required");
		this.visibility = "HIDDEN_FROM_DIRECTORY";
	}

	public static PersonFieldVisibility hidden(UUID personId, UUID fieldDefinitionId) {
		return new PersonFieldVisibility(personId, fieldDefinitionId);
	}

	public UUID getId() { return id; }
	public UUID getPersonId() { return personId; }
	public UUID getFieldDefinitionId() { return fieldDefinitionId; }
	public long getVersion() { return version == null ? 0 : version; }
}
