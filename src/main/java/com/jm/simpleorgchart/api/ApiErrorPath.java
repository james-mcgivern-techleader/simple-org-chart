package com.jm.simpleorgchart.api;

import java.util.Set;

/** Redacts organisation-import route parameters in both MVC and security error envelopes. */
public final class ApiErrorPath {

	private static final Set<String> TYPES = Set.of("users", "organisation");

	private ApiErrorPath() {
	}

	public static String sanitize(String path) {
		if (path == null) {
			return null;
		}
		for (String type : TYPES) {
			String root = "/api/imports/" + type;
			String drafts = root + "/drafts";
			String previews = root + "/previews";
			if (path.equals(drafts) || path.startsWith(drafts + "/")) {
				return template(path, drafts, "{draftId}", Set.of("previews"));
			}
			if (path.equals(previews) || path.startsWith(previews + "/")) {
				return template(path, previews, "{previewId}", Set.of("drafts", "revalidations", "confirmations"));
			}
			if (path.equals(root + "/workflow") || path.startsWith(root + "/workflow/")) {
				return root + "/workflow";
			}
		}
		return path;
	}

	private static String template(String path, String collection, String parameter, Set<String> actions) {
		if (path.equals(collection)) {
			return collection;
		}
		String result = collection + "/" + parameter;
		String[] segments = path.substring(collection.length() + 1).split("/", -1);
		return segments.length == 2 && actions.contains(segments[1]) ? result + "/" + segments[1] : result;
	}
}
