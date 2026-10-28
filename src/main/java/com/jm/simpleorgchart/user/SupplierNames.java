package com.jm.simpleorgchart.user;

public final class SupplierNames {

	public static final int MAX_LENGTH = 200;
	// Pinned ECMAScript trim whitespace; keep identical to users/model.ts.
	// Only leading/trailing characters are removed. Length counts UTF-16 code units.
	private static final String WHITESPACE = "\t\n\u000b\f\r \u00a0\u1680\u2000\u2001\u2002\u2003"
			+ "\u2004\u2005\u2006\u2007\u2008\u2009\u200a\u2028\u2029\u202f\u205f\u3000\ufeff";

	private SupplierNames() {
	}

	public static String normalize(String value) {
		if (value == null) {
			return null;
		}
		int start = 0;
		int end = value.length();
		while (start < end && isNormalizationWhitespace(value.charAt(start))) {
			start++;
		}
		while (end > start && isNormalizationWhitespace(value.charAt(end - 1))) {
			end--;
		}
		String normalized = value.substring(start, end);
		if (normalized.isEmpty()) {
			return null;
		}
		if (normalized.length() > MAX_LENGTH) {
			throw new IllegalArgumentException("Supplier name must be at most 200 characters");
		}
		return normalized;
	}

	public static boolean isNormalizationWhitespace(int codePoint) {
		return WHITESPACE.indexOf(codePoint) >= 0;
	}
}
