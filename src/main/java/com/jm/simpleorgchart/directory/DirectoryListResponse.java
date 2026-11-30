package com.jm.simpleorgchart.directory;

import java.util.List;

public record DirectoryListResponse(List<DirectoryPersonSummary> people, int page, int size,
		long totalElements, long totalPages) {
	public DirectoryListResponse { people = List.copyOf(people); }
	static DirectoryListResponse from(DirectoryRelationshipPage result, int page, int size) {
		return new DirectoryListResponse(result.items(), page, size, result.total(), (result.total() + size - 1) / size);
	}
}
