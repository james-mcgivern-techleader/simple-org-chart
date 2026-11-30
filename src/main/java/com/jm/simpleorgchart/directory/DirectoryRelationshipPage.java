package com.jm.simpleorgchart.directory;

import java.util.List;

/** A bounded, deterministic relationship/result page. */
public record DirectoryRelationshipPage(List<DirectoryPersonSummary> items, long total) {
	public DirectoryRelationshipPage {
		items = List.copyOf(items);
		if (total < 0 || total < items.size()) throw new IllegalArgumentException("Invalid directory page total");
	}
}
