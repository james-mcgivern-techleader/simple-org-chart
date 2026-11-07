package com.jm.simpleorgchart.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ApiErrorTests {
	@ParameterizedTest
	@CsvSource({
		"/api/organisation-import-drafts/private@example.com, /api/organisation-import-drafts/{draftId}",
		"/api/organisation-import-drafts/private@example.com/resolutions, /api/organisation-import-drafts/{draftId}/resolutions",
		"/api/organisation-import-drafts/private@example.com/previews, /api/organisation-import-drafts/{draftId}/previews",
		"/api/organisation-import-previews/private@example.com, /api/organisation-import-previews/{previewId}",
		"/api/organisation-import-previews/private@example.com/drafts, /api/organisation-import-previews/{previewId}/drafts",
		"/api/organisation-import-previews/private@example.com/revalidations, /api/organisation-import-previews/{previewId}/revalidations",
		"/api/organisation-import-previews/private@example.com/confirmation, /api/organisation-import-previews/{previewId}/confirmation",
		"/api/organisation-import-workflow, /api/organisation-import-workflow",
		"/api/organisation-import-drafts, /api/organisation-import-drafts"
	})
	void organisationErrorsExposeOnlyRouteTemplates(String input, String expected) {
		assertThat(new ApiError(400, "INVALID_REQUEST", "Request is invalid", input).path()).isEqualTo(expected);
	}

	@Test void unrelatedApiErrorPathsRemainUnchanged() {
		String path = "/api/user-import-drafts/00000000-0000-0000-0000-000000000001/settings";
		assertThat(new ApiError(400, "INVALID_REQUEST", "Request is invalid", path).path()).isEqualTo(path);
	}
}
