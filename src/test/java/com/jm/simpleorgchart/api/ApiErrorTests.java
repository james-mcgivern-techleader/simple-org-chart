package com.jm.simpleorgchart.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ApiErrorTests {
	@ParameterizedTest
	@CsvSource({
		"/api/imports/organisation/drafts/private@example.com, /api/imports/organisation/drafts/{draftId}",
		"/api/imports/organisation/drafts/private@example.com/previews, /api/imports/organisation/drafts/{draftId}/previews",
		"/api/imports/organisation/previews/private@example.com, /api/imports/organisation/previews/{previewId}",
		"/api/imports/organisation/previews/private@example.com/drafts, /api/imports/organisation/previews/{previewId}/drafts",
		"/api/imports/organisation/previews/private@example.com/revalidations, /api/imports/organisation/previews/{previewId}/revalidations",
		"/api/imports/organisation/previews/private@example.com/confirmations, /api/imports/organisation/previews/{previewId}/confirmations",
		"/api/imports/organisation/workflow, /api/imports/organisation/workflow",
		"/api/imports/organisation/drafts, /api/imports/organisation/drafts"
	})
	void organisationErrorsExposeOnlyRouteTemplates(String input, String expected) {
		assertThat(new ApiError(400, "INVALID_REQUEST", "Request is invalid", input).path()).isEqualTo(expected);
	}

	@Test void unrelatedApiErrorPathsRemainUnchanged() {
		String path = "/api/users/00000000-0000-0000-0000-000000000001/settings";
		assertThat(new ApiError(400, "INVALID_REQUEST", "Request is invalid", path).path()).isEqualTo(path);
	}
}
