package com.jm.simpleorgchart.user;

import java.util.Locale;
import java.util.regex.Pattern;

public record EmailAddress(String value) {

	private static final int MAX_LENGTH = 320;
	private static final String ATOM = "[a-z0-9!#$%&'*+/=?^_`{|}~-]+";
	private static final String DOMAIN_LABEL = "(?!-)[a-z0-9-]{1,63}(?<!-)";
	private static final Pattern EMAIL_PATTERN = Pattern.compile(
			"^" + ATOM + "(?:\\." + ATOM + ")*@" + DOMAIN_LABEL + "(?:\\." + DOMAIN_LABEL + ")+$",
			Pattern.CASE_INSENSITIVE);

	public EmailAddress {
		if (value == null) {
			throw new IllegalArgumentException("Email address is required");
		}

		value = value.trim().toLowerCase(Locale.ROOT);
		if (value.length() > MAX_LENGTH || !EMAIL_PATTERN.matcher(value).matches()) {
			throw new IllegalArgumentException("Email address is invalid");
		}
	}

	public static EmailAddress of(String value) {
		return new EmailAddress(value);
	}
}
