package com.jm.simpleorgchart.directory;

import java.text.Normalizer;
import java.util.Arrays;

/** Bounded literal AND/prefix grammar. No caller-supplied tsquery operators are executable. */
public final class DirectorySearchQuery {
	private final java.util.List<String> terms;
	private final int offset;
	private final int size;
	private DirectorySearchQuery(java.util.List<String> terms, int offset, int size) {
		if (offset < 0 || offset > 10_000 || size < 1 || size > 100) throw new IllegalArgumentException("Invalid search page");
		this.terms = java.util.List.copyOf(terms); this.offset=offset; this.size=size;
	}
	public String prefixQuery() { return String.join(" & ", terms); }
	public String candidateQuery() { return String.join(" | ", terms); }
	public java.util.List<String> terms() { return terms; }
	public int offset() { return offset; }
	public int size() { return size; }
	public static DirectorySearchQuery of(String text, int offset, int size) {
		String input = text == null ? "" : text;
		if (input.codePointCount(0, input.length()) > 256) throw new IllegalArgumentException("Search query exceeds 256 characters");
		// Let the same PostgreSQL simple analyzer fold both query and document case (including Unicode).
		String normalized = Normalizer.normalize(input, Normalizer.Form.NFC).strip();
		String[] terms = normalized.isEmpty() ? new String[0] : Arrays.stream(normalized.split("(?U)\\s+")).filter(term -> !term.isEmpty()).toArray(String[]::new);
		if (terms.length > 8) throw new IllegalArgumentException("Search query exceeds eight terms");
		for (String term : terms) {
			if (term.codePointCount(0, term.length()) > 64 || term.indexOf('\0') >= 0) throw new IllegalArgumentException("Invalid search term");
		}
		var query = Arrays.stream(terms).map(term -> "'" + term.replace("\\", "\\\\").replace("'", "''") + "':*")
			.toList();
		return new DirectorySearchQuery(query, offset, size);
	}
}
