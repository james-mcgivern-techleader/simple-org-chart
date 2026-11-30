package com.jm.simpleorgchart.directory;

import java.util.List;
import java.util.UUID;

/** A result contains only the selected disclosure scope. Snippet is plain text, never trusted HTML. */
public record DirectorySearchDocument(UUID personId, double rank, String snippet) {
	public enum Scope { DIRECTORY, ADMIN }
	public record Page(List<DirectorySearchDocument> items, long total) {
		public Page { items = List.copyOf(items); }
	}
}
