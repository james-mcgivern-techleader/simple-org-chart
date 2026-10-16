package com.jm.simpleorgchart.user;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class EmailAddressConverter implements AttributeConverter<EmailAddress, String> {

	@Override
	public String convertToDatabaseColumn(EmailAddress emailAddress) {
		return emailAddress == null ? null : emailAddress.value();
	}

	@Override
	public EmailAddress convertToEntityAttribute(String value) {
		return value == null ? null : EmailAddress.of(value);
	}
}
