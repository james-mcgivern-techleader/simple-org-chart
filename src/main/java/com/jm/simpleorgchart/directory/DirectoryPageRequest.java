package com.jm.simpleorgchart.directory;

/** Offset paging is intentionally bounded so a directory request cannot scan an unbounded population. */
public record DirectoryPageRequest(String query, int offset, int size) {
	public DirectoryPageRequest {
		if (offset < 0 || offset > 10_000 || size < 1 || size > 100) throw new IllegalArgumentException("Invalid directory page");
		query = query == null ? "" : query;
	}
	public DirectorySearchQuery searchQuery() { return DirectorySearchQuery.of(query, offset, size); }
}
