package com.jm.simpleorgchart.importworkflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockMultipartHttpServletRequest;
import org.springframework.security.core.Authentication;

import com.jm.simpleorgchart.auth.LocalOidcUser;

class ImportRequestBoundaryTests {

	private static final String ID = "00000000-0000-0000-0000-000000000001";

	@ParameterizedTest
	@CsvSource({
		"GET,/api/imports/users/workflow,USERS,WORKFLOW",
		"POST,/api/imports/users/drafts,USERS,DRAFT_CREATE",
		"GET,/api/imports/users/drafts/" + ID + ",USERS,DRAFT_READ",
		"PUT,/api/imports/users/drafts/" + ID + ",USERS,DRAFT_UPDATE",
		"POST,/api/imports/users/drafts/" + ID + "/previews,USERS,DRAFT_PREVIEW",
		"GET,/api/imports/users/previews/" + ID + ",USERS,PREVIEW_READ",
		"POST,/api/imports/users/previews/" + ID + "/drafts,USERS,PREVIEW_DRAFT",
		"POST,/api/imports/users/previews/" + ID + "/revalidations,USERS,PREVIEW_REVALIDATION",
		"POST,/api/imports/users/previews/" + ID + "/confirmations,USERS,PREVIEW_CONFIRMATION",
		"GET,/api/imports/organisation/workflow,ORGANISATION,WORKFLOW",
		"POST,/api/imports/organisation/drafts,ORGANISATION,DRAFT_CREATE",
		"GET,/api/imports/organisation/drafts/" + ID + ",ORGANISATION,DRAFT_READ",
		"PUT,/api/imports/organisation/drafts/" + ID + ",ORGANISATION,DRAFT_UPDATE",
		"POST,/api/imports/organisation/drafts/" + ID + "/previews,ORGANISATION,DRAFT_PREVIEW",
		"GET,/api/imports/organisation/previews/" + ID + ",ORGANISATION,PREVIEW_READ",
		"POST,/api/imports/organisation/previews/" + ID + "/drafts,ORGANISATION,PREVIEW_DRAFT",
		"POST,/api/imports/organisation/previews/" + ID + "/revalidations,ORGANISATION,PREVIEW_REVALIDATION",
		"POST,/api/imports/organisation/previews/" + ID + "/confirmations,ORGANISATION,PREVIEW_CONFIRMATION"
	})
	void matchesEveryCanonicalRoute(String method, String path, ImportType type, ImportRoute.Operation kind) {
		MockHttpServletRequest request = new MockHttpServletRequest(method, path);

		ImportRoute route = ImportRoute.match(request);

		assertThat(route).isNotNull();
		assertThat(route.importType()).isEqualTo(type);
		assertThat(route.kind()).isEqualTo(kind);
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"/api/" + "user-import-workflow",
		"/api/" + "user-import-drafts",
		"/api/" + "user-import-previews/" + ID,
		"/api/" + "organisation-import-workflow",
		"/api/" + "organisation-import-drafts",
		"/api/" + "organisation-import-previews/" + ID
	})
	void doesNotMatchLegacyRoutes(String path) {
		assertThat(ImportRoute.match(new MockHttpServletRequest("GET", path))).isNull();
	}

	@Test
	void extractsTheLocalActor() {
		UUID actorId = UUID.randomUUID();
		LocalOidcUser principal = mock(LocalOidcUser.class);
		Authentication authentication = mock(Authentication.class);
		when(authentication.getPrincipal()).thenReturn(principal);
		when(principal.localUserId()).thenReturn(actorId);

		assertThat(ImportRequestBoundary.actor(authentication)).isEqualTo(actorId);
	}

	@Test
	void acceptsOnlyCanonicalLowercaseIds() {
		assertThat(ImportRequestBoundary.canonicalId(ID)).isEqualTo(UUID.fromString(ID));
		assertThatIllegalArgumentException().isThrownBy(() -> ImportRequestBoundary.canonicalId(
				"ABCDEF00-0000-0000-0000-000000000001"));
		assertThatIllegalArgumentException().isThrownBy(() -> ImportRequestBoundary.canonicalId("private@example.com"));
	}

	@Test
	void requiresExactlyOneStrongIfMatchHeader() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		assertThatExceptionOfType(ImportProtocolException.class)
				.isThrownBy(() -> ImportRequestBoundary.ifMatch(request, ImportType.USERS))
				.extracting(ImportProtocolException::failure)
				.isEqualTo(ImportProtocolFailure.IF_MATCH_REQUIRED);

		request.addHeader("If-Match", "\"one\"");
		assertThat(ImportRequestBoundary.ifMatch(request, ImportType.USERS)).isEqualTo(new StrongEtag("\"one\""));

		request.addHeader("If-Match", "\"one\"");
		assertThatIllegalArgumentException().isThrownBy(() -> ImportRequestBoundary.ifMatch(request, ImportType.USERS));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "*", "W/\"one\"", "\"one\",\"two\"", " private@example.com"})
	void rejectsInvalidIfMatchValues(String value) {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("If-Match", value);

		assertThatIllegalArgumentException().isThrownBy(() -> ImportRequestBoundary.ifMatch(request, ImportType.USERS));
	}

	@Test
	void requiresExactlyOneCanonicalIdempotencyKey() {
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.addHeader("Idempotency-Key", ID);
		assertThat(ImportRequestBoundary.idempotencyKey(request)).isEqualTo(ImportIdempotencyKey.parse(ID));

		request.addHeader("Idempotency-Key", ID);
		assertThatIllegalArgumentException().isThrownBy(() -> ImportRequestBoundary.idempotencyKey(request));
	}

	@Test
	void acceptsExactlyOneFileAndSettingsMultipartPart() throws Exception {
		MockMultipartHttpServletRequest request = multipart();
		assertThatNoException().isThrownBy(() -> ImportRequestBoundary.requireUpload(request));

		request.addFile(new MockMultipartFile("extra", "x", "text/plain", new byte[] {1}));
		assertThatIllegalArgumentException().isThrownBy(() -> ImportRequestBoundary.requireUpload(request));
	}

	@Test
	void rejectsDuplicateAndMissingMultipartParts() {
		MockMultipartHttpServletRequest duplicate = multipart();
		duplicate.addFile(new MockMultipartFile("file", "two.csv", "text/csv", new byte[] {1}));
		assertThatIllegalArgumentException().isThrownBy(() -> ImportRequestBoundary.requireUpload(duplicate));

		MockMultipartHttpServletRequest missing = new MockMultipartHttpServletRequest();
		missing.addFile(new MockMultipartFile("file", "one.csv", "text/csv", new byte[] {1}));
		assertThatIllegalArgumentException().isThrownBy(() -> ImportRequestBoundary.requireUpload(missing));
	}

	@Test
	void acceptsOnlyTrulyEmptyTransitionBodies() throws Exception {
		MockHttpServletRequest empty = new MockHttpServletRequest();
		assertThatNoException().isThrownBy(() -> ImportRequestBoundary.requireEmpty(empty));

		MockHttpServletRequest known = new MockHttpServletRequest();
		known.setContent("{}".getBytes(StandardCharsets.UTF_8));
		assertThatIllegalArgumentException().isThrownBy(() -> ImportRequestBoundary.requireEmpty(known));

		MockHttpServletRequest unknown = new MockHttpServletRequest() {
			@Override public long getContentLengthLong() { return -1; }
		};
		unknown.setContent("x".getBytes(StandardCharsets.UTF_8));
		assertThatIllegalArgumentException().isThrownBy(() -> ImportRequestBoundary.requireEmpty(unknown));

		MockMultipartHttpServletRequest multipart = new MockMultipartHttpServletRequest();
		multipart.addFile(new MockMultipartFile("file", "empty", "text/plain", new byte[0]));
		assertThatIllegalArgumentException().isThrownBy(() -> ImportRequestBoundary.requireEmpty(multipart));
	}

	private static MockMultipartHttpServletRequest multipart() {
		MockMultipartHttpServletRequest request = new MockMultipartHttpServletRequest();
		request.addFile(new MockMultipartFile("file", "one.csv", "text/csv", new byte[] {1}));
		request.addFile(new MockMultipartFile("settings", "", "application/json", "{}".getBytes(StandardCharsets.UTF_8)));
		return request;
	}
}
