package com.jm.simpleorgchart.personprofile;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.jm.simpleorgchart.id.UuidV7Generator;

@Entity
@Table(name = "person_custom_field_value_option")
class PersonCustomFieldValueSelection {
	@Id @Column(nullable = false, updatable = false) private UUID id;
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "value_id", nullable = false, updatable = false)
	private PersonCustomFieldValue value;
	@Column(name = "definition_id", nullable = false, updatable = false) private UUID definitionId;
	@Column(name = "option_id", nullable = false, updatable = false) private UUID optionId;
	protected PersonCustomFieldValueSelection() { }
	PersonCustomFieldValueSelection(PersonCustomFieldValue value, UUID optionId) {
		this.id = UuidV7Generator.generate(); this.value = value;
		this.definitionId = value.getDefinitionId(); this.optionId = optionId;
	}
	UUID getOptionId() { return optionId; }
}
