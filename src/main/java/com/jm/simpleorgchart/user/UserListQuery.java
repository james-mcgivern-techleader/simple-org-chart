package com.jm.simpleorgchart.user;

import java.util.Arrays;
import java.util.Set;

public record UserListQuery(
		int page,
		int size,
		SortField sort,
		Direction direction,
		SortField searchField,
		String query,
		HealthFilter healthFilter) {

	private static final Set<Integer> SUPPORTED_SIZES = Set.of(25, 50, 100);

	public UserListQuery {
		if (page < 0) {
			throw new IllegalArgumentException("Page must not be negative");
		}
		if (!SUPPORTED_SIZES.contains(size)) {
			throw new IllegalArgumentException("Page size must be 25, 50, or 100");
		}
		if (sort == null || direction == null) {
			throw new IllegalArgumentException("Sort field and direction are required");
		}
		if ((searchField == null) != (query == null)) {
			throw new IllegalArgumentException("Search field and query must be supplied together");
		}
		if (query != null && (query.isEmpty() || query.length() > 200)) {
			throw new IllegalArgumentException("Search query must be 1 to 200 characters");
		}
	}

	public static UserListQuery of(
			int page,
			int size,
			String sort,
			String direction,
			String searchField,
			String query,
			String healthFilter) {
		String normalizedQuery = query != null && query.isEmpty() && searchField == null ? null : query;
		return new UserListQuery(
				page,
				size,
				SortField.fromWireValue(sort),
				Direction.fromWireValue(direction),
				searchField == null ? null : SortField.fromWireValue(searchField),
				normalizedQuery,
				healthFilter == null ? null : HealthFilter.fromWireValue(healthFilter));
	}

	String escapedLikeValue() {
		return query == null ? null : query.replace("!", "!!").replace("%", "!%").replace("_", "!_");
	}

	public enum SortField {
		FULL_NAME("fullName"),
		EMAIL("email"),
		TEAM("team"),
		JOB_ROLE("jobRole"),
		SUPPLIER_NAME("supplierName");

		private final String wireValue;

		SortField(String wireValue) {
			this.wireValue = wireValue;
		}

		public String wireValue() {
			return wireValue;
		}

		static SortField fromWireValue(String value) {
			return Arrays.stream(values())
					.filter(candidate -> candidate.wireValue.equals(value))
					.findFirst()
					.orElseThrow(() -> new IllegalArgumentException("Unsupported user field: " + value));
		}
	}

	public enum Direction {
		ASC("asc"),
		DESC("desc");

		private final String wireValue;

		Direction(String wireValue) {
			this.wireValue = wireValue;
		}

		public String wireValue() {
			return wireValue;
		}

		static Direction fromWireValue(String value) {
			return Arrays.stream(values())
					.filter(candidate -> candidate.wireValue.equals(value))
					.findFirst()
					.orElseThrow(() -> new IllegalArgumentException("Unsupported sort direction: " + value));
		}
	}

	public enum HealthFilter {
		WITHOUT_TEAM("without-team"),
		INCOMPLETE_PROFILE("incomplete-profile");

		private final String wireValue;

		HealthFilter(String wireValue) {
			this.wireValue = wireValue;
		}

		public String wireValue() {
			return wireValue;
		}

		static HealthFilter fromWireValue(String value) {
			return Arrays.stream(values())
					.filter(candidate -> candidate.wireValue.equals(value))
					.findFirst()
					.orElseThrow(() -> new IllegalArgumentException("Unsupported health filter: " + value));
		}
	}
}
