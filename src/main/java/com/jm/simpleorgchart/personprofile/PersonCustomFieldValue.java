package com.jm.simpleorgchart.personprofile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.jm.simpleorgchart.id.UuidV7Generator;
import com.jm.simpleorgchart.profilefield.CustomFieldType;

@Entity
@Table(name = "person_custom_field_value")
public class PersonCustomFieldValue {
	@Id @Column(nullable = false, updatable = false) private UUID id;
	@Column(name = "person_id", nullable = false, updatable = false) private UUID personId;
	@Column(name = "definition_id", nullable = false, updatable = false) private UUID definitionId;
	@jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
	@Column(name = "custom_value_type", nullable = false, updatable = false, length = 32) private CustomFieldType type;
	@Column(name = "short_text_value", length = 200) private String shortTextValue;
	@Column(name = "long_text_value", length = 2000) private String longTextValue;
	@Column(name = "decimal_value", precision = 30, scale = 10) private BigDecimal decimalValue;
	@Column(name = "boolean_value") private Boolean booleanValue;
	@Column(name = "date_value") private LocalDate dateValue;
	@Column(name = "https_url_value", length = 2000) private String httpsUrlValue;
	@Column(name = "email_value", length = 320) private String emailValue;
	@Column(name = "phone_value", length = 50) private String phoneValue;
	@Column(name = "phone_digits", length = 30) private String phoneDigits;
	@Column(name = "single_option_id") private UUID singleOptionId;
	@OneToMany(mappedBy = "value", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id") private List<PersonCustomFieldValueSelection> selections = new ArrayList<>();
	@Version @com.jm.simpleorgchart.history.MonotonicVersion(table="person_custom_field_value")
	@Column(name = "row_version", nullable = false) private Long version;
	protected PersonCustomFieldValue() { }
	private PersonCustomFieldValue(UUID personId, UUID definitionId, CustomFieldType type) {
		this.id = UuidV7Generator.generate(); this.personId = personId; this.definitionId = definitionId; this.type = type;
	}
	static PersonCustomFieldValue create(UUID personId, UUID definitionId, CustomFieldType type) {
		return new PersonCustomFieldValue(personId, definitionId, type);
	}
	void setScalar(CustomFieldType requestedType, Object value) {
		if (type != requestedType || type == CustomFieldType.MULTI_SELECT || type == CustomFieldType.SINGLE_SELECT) {
			throw new IllegalArgumentException("Custom profile value type does not match its definition");
		}
		clearScalars();
		switch (type) {
			case SHORT_TEXT -> shortTextValue = (String) value;
			case LONG_TEXT -> longTextValue = (String) value;
			case DECIMAL -> decimalValue = (BigDecimal) value;
			case BOOLEAN -> booleanValue = (Boolean) value;
			case DATE -> dateValue = (LocalDate) value;
			case HTTPS_URL -> httpsUrlValue = (String) value;
			case EMAIL -> emailValue = (String) value;
			case PHONE -> { phoneValue = (String) value; phoneDigits = phoneValue.replaceAll("\\D", ""); }
			default -> throw new IllegalStateException("Unsupported scalar type");
		}
	}
	void setSingleOption(UUID optionId) {
		if (type != CustomFieldType.SINGLE_SELECT) throw new IllegalArgumentException("Custom profile value type does not match its definition");
		clearScalars(); singleOptionId = optionId;
	}
	void replaceSelections(List<UUID> optionIds, boolean preserveInactive, java.util.Set<UUID> inactiveIds) {
		if (type != CustomFieldType.MULTI_SELECT) throw new IllegalArgumentException("Custom profile value type does not match its definition");
		java.util.Set<UUID> requested = java.util.Set.copyOf(optionIds);
		selections.removeIf(selection -> (!preserveInactive || !inactiveIds.contains(selection.getOptionId()))
				&& !requested.contains(selection.getOptionId()));
		java.util.Set<UUID> present = selections.stream().map(PersonCustomFieldValueSelection::getOptionId)
				.collect(java.util.stream.Collectors.toSet());
		for (UUID optionId : optionIds) if (present.add(optionId)) selections.add(new PersonCustomFieldValueSelection(this, optionId));
	}
	private void clearScalars() { shortTextValue = null; longTextValue = null; decimalValue = null; booleanValue = null; dateValue = null;
		httpsUrlValue = null; emailValue = null; phoneValue = null; phoneDigits = null; singleOptionId = null; }
	public UUID getId() { return id; } public UUID getPersonId() { return personId; } public UUID getDefinitionId() { return definitionId; }
	public CustomFieldType getType() { return type; } public UUID getSingleOptionId() { return singleOptionId; }
	public List<UUID> getSelectedOptionIds() { return selections.stream().map(PersonCustomFieldValueSelection::getOptionId).toList(); }
	public long getVersion() { return version == null ? 0 : version; }
	public CustomProfileValue toValue() { return switch (type) {
		case SHORT_TEXT -> new CustomProfileValue.ShortText(definitionId, shortTextValue);
		case LONG_TEXT -> new CustomProfileValue.LongText(definitionId, longTextValue);
		case DECIMAL -> new CustomProfileValue.Decimal(definitionId, decimalValue.toPlainString());
		case BOOLEAN -> new CustomProfileValue.BooleanValue(definitionId, booleanValue);
		case DATE -> new CustomProfileValue.CalendarDate(definitionId, dateValue);
		case HTTPS_URL -> new CustomProfileValue.HttpsUrl(definitionId, httpsUrlValue);
		case EMAIL -> new CustomProfileValue.Email(definitionId, emailValue);
		case PHONE -> new CustomProfileValue.Phone(definitionId, phoneValue, phoneDigits);
		case SINGLE_SELECT -> new CustomProfileValue.SingleSelect(definitionId, singleOptionId);
		case MULTI_SELECT -> new CustomProfileValue.MultiSelect(definitionId, getSelectedOptionIds());
	}; }
}
