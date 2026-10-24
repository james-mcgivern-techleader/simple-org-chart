package com.jm.simpleorgchart.user;

final class SupplierNames {

	static final int MAX_LENGTH = 200;

	private SupplierNames() {
	}

	static String normalize(String value) {
		if (value == null) {
			return null;
		}
		String normalized = value.strip();
		if (normalized.isEmpty()) {
			return null;
		}
		if (normalized.length() > MAX_LENGTH) {
			throw new IllegalArgumentException("Supplier name must be at most 200 characters");
		}
		return normalized;
	}
}
