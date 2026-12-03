package com.jm.simpleorgchart.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.jm.simpleorgchart.PostgresIntegrationTest;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("openapi")
class OpenApiContractTests extends PostgresIntegrationTest {

	private static final Path SNAPSHOT = Path.of("openapi/browser-api.json");
	private static final String UPDATE_COMMAND =
			"./mvnw -Dtest=OpenApiContractTests -Dopenapi.snapshot.update=true test -ntp";
	private static final Set<String> REQUIRED_BROWSER_PATHS = Set.of(
			"/api/session",
			"/api/history", "/api/history/head", "/api/history/{changeSetId}",
			"/api/history/undo", "/api/history/redo", "/api/history/undo-range", "/api/history/redo-range",
			"/api/history/ranges/{receiptId}", "/api/history/boundaries", "/api/history/compare",
			"/api/csrf",
			"/api/job-roles",
			"/api/job-roles/{id}",
			"/api/teams",
			"/api/teams/search",
			"/api/teams/{id}",
			"/api/positions",
			"/api/position-options",
			"/api/setup/position-options",
			"/api/positions/{id}",
			"/api/positions/{id}/occupant",
			"/api/directory/people",
			"/api/directory/people/{personId}",
			"/api/directory/people/{personId}/direct-reports",
			"/api/directory/people/{personId}/peers",
			"/api/directory/people/{personId}/photo",
			"/api/users",
			"/api/users/search",
			"/api/users/{id}",
			"/api/profile",
			"/api/profile/photo",
			"/api/users/{personId}/profile",
			"/api/users/{id}/profile/photo",
			"/api/profile-field-definitions",
			"/api/profile-field-definitions/{definitionId}",
			"/api/setup/job-role",
			"/api/setup/team",
			"/api/setup/team/skip",
			"/api/setup/profile",
			"/api/organisation-health",
			"/api/org-chart",
			"/api/org-chart/default",
			"/api/org-chart/positions/{positionId}/reports",
			"/api/org-chart/focused-position/{positionId}",
			"/api/org-chart/focused-user/{userId}",
			"/api/org-chart/focused-team/{teamId}",
			"/api/organisation-export",
			"/api/org-chart/image.svg");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JsonMapper jsonMapper;

	@Test
	void exposesOnlyTheCompleteBrowserApiRouteCatalogue() throws Exception {
		JsonNode document = openApiDocument();
		Set<String> paths = Set.copyOf(document.required("paths").propertyNames());

		assertThat(paths).containsAll(REQUIRED_BROWSER_PATHS);
		assertThat(paths).allMatch(path -> path.startsWith("/api/"));
		assertThat(paths).anyMatch(path -> path.startsWith("/api/imports/users/"));
		assertThat(paths).anyMatch(path -> path.startsWith("/api/imports/organisation/"));
		assertThat(paths).noneMatch(path -> path.startsWith("/mcp"));
		assertThat(paths).noneMatch(path -> path.startsWith("/oauth2"));
		assertThat(paths).noneMatch(path -> path.startsWith("/login"));
		assertThat(paths).noneMatch(path -> path.startsWith("/logout"));
	}

	@Test
	void matchesTheCanonicalBrowserApiSnapshot() throws Exception {
		JsonNode liveDocument = canonicalize(openApiDocument());

		if (Boolean.getBoolean("openapi.snapshot.update")) {
			Files.createDirectories(SNAPSHOT.getParent());
			Files.writeString(SNAPSHOT, liveDocument.toPrettyString() + "\n", StandardCharsets.UTF_8);
			return;
		}

		if (Files.notExists(SNAPSHOT)) {
			fail("OpenAPI snapshot is missing at %s. Refresh it with: %s", SNAPSHOT, UPDATE_COMMAND);
		}

		JsonNode snapshotDocument = canonicalize(jsonMapper.readTree(Files.readString(SNAPSHOT, StandardCharsets.UTF_8)));
		assertThat(liveDocument)
				.as("live OpenAPI differs from %s; refresh it with: %s", SNAPSHOT, UPDATE_COMMAND)
				.isEqualTo(snapshotDocument);
	}

	@Test
	void exposesStableOperationAndComponentNames() throws Exception {
		JsonNode document = openApiDocument();
		List<String> operationIds = new ArrayList<>();
		document.required("paths").forEach(path -> path.forEach(operation ->
				operationIds.add(operation.path("operationId").asString())));
		assertThat(operationIds).doesNotHaveDuplicates().allMatch(id -> !id.isBlank());
		assertThat(operationIds).containsExactlyInAnyOrder(
				"getCsrf",
				"listHistory", "getHistoryHead", "getHistoryDetail", "undoHistory", "redoHistory",
				"undoHistoryRange", "redoHistoryRange", "getHistoryRangeReceipt", "getHistoryBoundaries", "compareHistory",
				"getSession",
				"getOrganisationHealth",
				"createJobRole",
				"getJobRole",
				"listJobRoles",
				"replaceJobRole",
				"deleteJobRole",
				"getFullOrgChart",
				"getDefaultOrgChart",
				"listOrgChartReports",
				"getFocusedPositionOrgChart",
				"getFocusedUserOrgChart",
				"getFocusedTeamOrgChart",
				"renderOrgChartImage",
				"exportOrganisation",
				"createOrganisationImportDraft",
				"getOrganisationImportDraft",
				"updateOrganisationImportDraft",
				"createOrganisationImportPreview",
				"getOrganisationImportPreview",
				"revalidateOrganisationImportPreview",
				"confirmOrganisationImportPreview",
				"returnOrganisationImportPreviewToDraft",
				"getOrganisationImportWorkflow",
				"listPositions",
				"listPositionOptions",
				"listSetupPositionOptions",
				"listDirectoryPeople",
				"getDirectoryPerson",
				"listDirectoryDirectReports",
				"listDirectoryPeers",
				"getPosition",
				"createPosition",
				"replacePosition",
				"deletePosition",
				"assignPositionOccupant",
				"createSetupJobRole",
				"createSetupTeam",
				"skipSetupTeam",
				"completeSetupProfile",
				"createTeam",
				"searchTeams",
				"getTeam",
				"listTeams",
				"replaceTeam",
				"deleteTeam",
				"createUser",
				"getUser",
				"searchUsers",
				"listUsers",
				"replaceUser",
				"deleteUser",
				"getProfile",
				"getProfilePhoto",
				"replaceProfilePhoto",
				"deleteProfilePhoto",
				"getUserProfilePhoto",
				"replaceUserProfilePhoto",
				"deleteUserProfilePhoto",
				"getAdminPersonProfile",
				"replaceAdminPersonProfile",
				"listProfileFieldDefinitions",
				"createProfileFieldDefinition",
				"replaceProfileFieldDefinition",
				"deleteProfileFieldDefinition",
				"getDirectoryPersonPhoto",
				"replaceProfile",
				"createUserImportDraft",
				"getUserImportDraft",
				"updateUserImportDraft",
				"createUserImportPreview",
				"getUserImportPreview",
				"revalidateUserImportPreview",
				"confirmUserImportPreview",
				"returnUserImportPreviewToDraft",
				"getUserImportWorkflow");
		assertThat(document.at("/components/schemas").propertyNames()).contains(
				"ApiError", "CsrfResponse", "SessionResponse", "TeamResponse", "PositionResponse",
				"UserResponse", "OrganisationHealthResponse", "OrgChartResponse", "StrongEtag",
				"UserImportDraftResponse", "UserImportPreviewResponse",
				"OrganisationImportDraftResponse", "OrganisationImportPreviewResponse",
				"UserImportWorkflowResponse", "OrganisationImportWorkflowResponse",
				"UserImportApiError", "OrganisationImportApiError",
				"PositionOccupant", "OrgChartOccupant", "OrganisationHealthOverview",
				"UserImportPreviewSummary", "OrganisationImportPreviewSummary");
	}

	@Test
	void describesRequiredOptionalAndNullableTransportFields() throws Exception {
		JsonNode schemas = openApiDocument().at("/components/schemas");
		assertThat(schemas.at("/TeamResponse/properties/id/format").asString()).isEqualTo("uuid");
		assertThat(schemas.at("/TeamResponse/properties/colour/pattern").asString()).isEqualTo("^#[0-9a-fA-F]{6}$");
		assertThat(strings(schemas.at("/SessionResponse/required"))).containsExactly("authenticated");
		assertThat(schemas.at("/SessionResponse/properties/profileComplete/type").asString()).isEqualTo("boolean");
		assertThat(strings(schemas.at("/SetupResponse/required"))).containsExactly("access");
		assertThat(strings(schemas.at("/PositionResponse/required"))).contains("managerPositionId", "occupant");
		assertThat(strings(schemas.at("/PositionResponse/properties/managerPositionId/type"))).contains("string", "null");
		assertThat(strings(schemas.at("/PositionOptionResponse/required")))
				.containsExactlyInAnyOrder("id", "fullName", "jobRole", "team");
		assertThat(strings(schemas.at("/PositionOptionResponse/properties/fullName/type")))
				.containsExactlyInAnyOrder("string", "null");
		assertThat(strings(schemas.at("/PositionOptionResponse/properties/team/type")))
				.containsExactlyInAnyOrder("string", "null");
		assertThat(strings(schemas.at("/UserImportWorkflowResponse/required"))).containsExactly("kind");
		assertThat(schemas.at("/UserImportWorkflowResponse/properties/draft/$ref").asString()).isEqualTo("#/components/schemas/UserImportDraftResponse");
		assertThat(strings(schemas.at("/UserImportPreviewValues/required"))).contains("managerEmail");
		assertThat(strings(schemas.at("/UserImportPreviewValues/properties/managerEmail/type"))).contains("string", "null");
		assertThat(schemas.at("/OrganisationHealthManagerSpan/properties/directReportCount/minimum").isNumber()).isTrue();
		assertThat(schemas.at("/OrganisationHealthManagerSpan/properties/directReportCount/minimum").asInt()).isZero();
		assertThat(strings(schemas.at("/OrgChartResponse/properties/occupancy/enum"))).containsExactly("VACANT", "OCCUPIED");
		assertThat(schemas.at("/StrongEtag/type").asString()).isEqualTo("string");
		assertThat(schemas.at("/StrongEtag/pattern").asString()).isNotBlank();
		assertThat(schemas.at("/UserImportApiError/properties/issues/items/$ref").asString()).isEqualTo("#/components/schemas/UserImportIssue");
		assertThat(schemas.at("/OrganisationImportApiError/properties/workflow/$ref").asString()).isEqualTo("#/components/schemas/OrganisationImportWorkflowResponse");
	}

	@Test
	void describesHttpBodiesHeadersStatusesAndReusableErrors() throws Exception {
		JsonNode document = openApiDocument();
		JsonNode paths = document.required("paths");
		JsonNode upload = paths.path("/api/imports/users/drafts").path("post");
		assertThat(upload.at("/requestBody/content/multipart~1form-data/schema/properties").propertyNames()).contains("file", "settings");
		assertThat(upload.at("/responses/201/headers/Location/schema/type").asString()).isEqualTo("string");
		assertThat(upload.at("/responses/201/headers/ETag/schema/$ref").asString()).isEqualTo("#/components/schemas/StrongEtag");
		assertThat(paths.path("/api/imports/users/previews/{previewId}/confirmations").path("post").path("parameters")
				.findValuesAsString("name")).contains("If-Match", "Idempotency-Key");
		assertThat(paths.path("/api/teams/{id}").at("/delete/responses/204").has("content")).isFalse();
		assertThat(paths.path("/api/teams/{id}").at("/delete/responses").has("204")).isTrue();
		assertThat(paths.path("/api/teams/{id}").at("/get/responses/404/$ref").asString()).isEqualTo("#/components/responses/ApiError");
		assertThat(paths.path("/api/org-chart/image.svg").at("/get/responses/200/content").propertyNames()).contains("image/svg+xml");
		assertThat(paths.path("/api/org-chart/image.svg").at("/get/responses/200/content/image~1svg+xml/schema/format").asString()).isEqualTo("binary");
		assertThat(paths.path("/api/imports/users/previews/{previewId}/confirmations").path("post").has("requestBody")).isFalse();
		assertThat(paths.path("/api/imports/users/previews/{previewId}").at("/get/responses/304").has("content")).isFalse();
		assertThat(paths.path("/api/organisation-export").at("/get/responses/200/content/application~1json/schema/$ref").asString()).isEqualTo("#/components/schemas/OrganisationDocumentV1");
		assertThat(paths.path("/api/imports/users/drafts/{draftId}/previews").at("/post/responses/422/content/application~1json/schema/$ref").asString()).isEqualTo("#/components/schemas/UserImportApiError");
		assertPhotoRead(paths.path("/api/profile/photo").path("get"));
		assertPhotoRead(paths.path("/api/users/{id}/profile/photo").path("get"));
		assertPhotoRead(paths.path("/api/directory/people/{personId}/photo").path("get"));
		for (String photoPath : List.of("/api/profile/photo", "/api/users/{id}/profile/photo",
				"/api/directory/people/{personId}/photo")) {
			JsonNode parameter = paths.path(photoPath).path("get").path("parameters").findValues("name").stream()
					.filter(value -> value.asString().equals("If-None-Match")).findFirst().orElseThrow();
			assertThat(parameter.asString()).isEqualTo("If-None-Match");
			assertThat(paths.path(photoPath).path("get").path("parameters")).anySatisfy(candidate -> {
				if ("If-None-Match".equals(candidate.path("name").asString())) {
					assertThat(candidate.path("required").asBoolean(false)).isFalse();
					assertThat(candidate.at("/schema/type").asString()).isEqualTo("string");
					assertThat(candidate.at("/schema/minLength").asInt()).isEqualTo(1);
					assertThat(candidate.path("description").asString()).contains("weak entity-tag", "*");
				}
			});
		}
		assertThat(paths.path("/api/profile-field-definitions").at("/post/responses/201/headers/Location/schema/type").asString())
				.isEqualTo("string");
		for (String photoPath : List.of("/api/profile/photo", "/api/users/{id}/profile/photo")) {
			JsonNode photoUpload = paths.path(photoPath).path("put");
			assertThat(photoUpload.at("/requestBody/content/multipart~1form-data/schema/required"))
					.anyMatch(value -> value.asString().equals("photo"));
			assertThat(photoUpload.at("/requestBody/content/multipart~1form-data/schema/properties/photo/format").asString())
					.isEqualTo("binary");
			assertThat(photoUpload.at("/requestBody/content/multipart~1form-data/schema/properties/photo/maxLength").asInt())
					.isEqualTo(5 * 1024 * 1024);
		}
		assertEtagPrecondition(paths.path("/api/profile").path("get"), paths.path("/api/profile").path("put"));
		assertEtagPrecondition(paths.path("/api/users/{personId}/profile").path("get"), paths.path("/api/users/{personId}/profile").path("put"));
		for (String operation : List.of("put", "delete")) {
			JsonNode definitionMutation = paths.path("/api/profile-field-definitions/{definitionId}").path(operation);
			assertThat(definitionMutation.path("parameters").findValuesAsString("name")).contains("If-Match");
			assertThat(definitionMutation.at("/responses/412/$ref").asString()).isEqualTo("#/components/responses/ApiError");
			assertThat(definitionMutation.at("/responses/428/$ref").asString()).isEqualTo("#/components/responses/ApiError");
		}
	}

	@Test
	void describesDirectoryAndProfileTransportSchemasWithoutLeakingAdministrativeFields() throws Exception {
		JsonNode schemas = openApiDocument().at("/components/schemas");
		assertThat(schemas.propertyNames()).contains("DirectoryListResponse", "DirectoryPersonSummary",
				"DirectoryPersonDetail", "DirectoryFieldValue", "CustomValueRequest", "CustomProfileValue",
				"ProfileDocumentResponse", "AdminPersonProfileResponse", "ProfileFieldDefinitionResponse");
		JsonNode directoryPerson = schemas.path("DirectoryPersonSummary").path("properties");
		assertThat(directoryPerson.propertyNames()).contains("personId", "positionId", "fullName", "friendlyName",
				"jobRole", "team", "snippet", "photoUrl");
		assertThat(directoryPerson.propertyNames()).doesNotContain("email", "roles", "supplierName", "userVersion",
				"positionVersion", "hiddenDefinitionIds");
		assertThat(schemas.at("/DirectoryFieldValue/discriminator/propertyName").asString()).isEqualTo("type");
		assertThat(schemas.at("/CustomValueRequest/discriminator/propertyName").asString()).isEqualTo("type");
		assertThat(schemas.at("/CustomProfileValue/discriminator/propertyName").asString()).isEqualTo("type");
		assertThat(schemas.at("/CustomValueRequest/oneOf").size()).isEqualTo(10);
		assertThat(schemas.at("/CustomProfileValue/oneOf").size()).isEqualTo(10);
		assertThat(schemas.at("/CustomValueRequest/oneOf/2/properties/value/type").asString()).isEqualTo("string");
		assertThat(schemas.at("/CustomValueRequest/oneOf/2/properties/value/pattern").asString())
				.isEqualTo("^[+-]?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?$");
		assertThat(schemas.at("/CustomProfileValueMultiSelect/properties/optionIds/items/format").asString()).isEqualTo("uuid");
	}

	@Test
	void publishesCollisionFreeTypedValueComponentsWithPrimitiveAndArrayConstraints() throws Exception {
		JsonNode schemas = openApiDocument().at("/components/schemas");

		assertThat(schemas.at("/ProfileDocumentResponse/properties/customValues/items/$ref").asString())
				.isEqualTo("#/components/schemas/CustomProfileValue");
		assertThat(schemas.at("/AdminProfileDocument/properties/customValues/items/$ref").asString())
				.isEqualTo("#/components/schemas/CustomProfileValue");
		assertThat(schemas.at("/DirectoryPersonDetail/properties/fields/items/$ref").asString())
				.isEqualTo("#/components/schemas/DirectoryFieldValue");

		assertThat(schemas.at("/CustomProfileValue/oneOf").findValuesAsString("$ref")).allSatisfy(reference ->
				assertThat(reference).startsWith("#/components/schemas/CustomProfileValue"));
		assertThat(schemas.at("/DirectoryFieldValue/oneOf").findValuesAsString("$ref")).allSatisfy(reference ->
				assertThat(reference).startsWith("#/components/schemas/DirectoryFieldValue"));
		assertThat(schemas.propertyNames()).doesNotContain("BooleanValue", "Definition", "Option", "Profile");

		assertThat(schemas.at("/CustomValueRequest/oneOf/3/properties/value/type").asString())
				.isEqualTo("boolean");
		assertThat(schemas.at("/CustomValueRequest/oneOf/9/properties/optionIds/type").asString())
				.isEqualTo("array");
		assertThat(schemas.at("/CustomProfileValueBoolean/properties/value/type").asString())
				.isEqualTo("boolean");
		assertThat(schemas.at("/CustomProfileValueMultiSelect/properties/optionIds/type").asString())
				.isEqualTo("array");
		assertThat(schemas.at("/DirectoryFieldValueBoolean/properties/value/type").asString())
				.isEqualTo("boolean");
		assertThat(schemas.at("/DirectoryFieldValueMultiSelect/properties/values/type").asString())
				.isEqualTo("array");
	}

	@Test
	void publishesRequiredNullableResponseShapesAndDistinctDefinitionOptions() throws Exception {
		JsonNode schemas = openApiDocument().at("/components/schemas");

		assertThat(strings(schemas.at("/DirectoryPersonSummary/required"))).contains(
				"personId", "positionId", "fullName", "friendlyName", "jobRole", "team", "snippet");
		assertThat(strings(schemas.at("/DirectoryPersonSummary/properties/team/type"))).containsExactlyInAnyOrder("string", "null");
		assertThat(strings(schemas.at("/DirectoryPersonSummary/properties/snippet/type"))).containsExactlyInAnyOrder("string", "null");
		assertThat(strings(schemas.at("/DirectoryPersonDetail/required"))).containsExactlyInAnyOrder(
				"summary", "fields", "managerChain", "directReports", "peers");

		assertThat(strings(schemas.at("/ProfileDocumentResponse/required"))).contains(
				"standard", "customValues", "definitions", "hiddenDefinitionIds", "version", "userVersion",
				"positionVersion", "photoUrl");
		assertThat(strings(schemas.at("/ProfileDocumentResponse/properties/positionVersion/type")))
				.containsExactlyInAnyOrder("integer", "null");
		assertThat(strings(schemas.at("/ProfileDocumentResponse/properties/photoUrl/type")))
				.containsExactlyInAnyOrder("string", "null");
		assertThat(strings(schemas.at("/OwnerProfileResponse/required"))).contains("profile");
		assertThat(openApiDocument().at("/paths/~1api~1profile/get/responses/200/content/application~1json/schema/$ref").asString())
				.isEqualTo("#/components/schemas/OwnerProfileResponse");
		assertThat(strings(schemas.at("/AdminPersonProfileResponse/required"))).contains(
				"id", "fullName", "email", "supplierName", "positionId", "managerPositionId", "teamId",
				"jobRoleId", "userVersion", "positionVersion", "profile");
		assertThat(strings(schemas.at("/AdminProfileDocument/required"))).contains(
				"standard", "customValues", "definitions", "hiddenDefinitionIds", "version", "photoUrl");

		assertThat(schemas.at("/ProfileDocumentResponse/properties/definitions/items/$ref").asString())
				.isEqualTo("#/components/schemas/OwnerProfileDefinition");
		assertThat(schemas.at("/AdminProfileDocument/properties/definitions/items/$ref").asString())
				.isEqualTo("#/components/schemas/AdminProfileDefinition");
		assertThat(schemas.at("/OwnerProfileDefinition/properties/options/items/$ref").asString())
				.isEqualTo("#/components/schemas/OwnerProfileDefinitionOption");
		assertThat(schemas.at("/AdminProfileDefinition/properties/options/items/$ref").asString())
				.isEqualTo("#/components/schemas/ProfileFieldDefinitionResponseOption");
		assertThat(strings(schemas.at("/OwnerProfileDefinition/required"))).contains("hidden", "customFieldType");
		assertThat(strings(schemas.at("/AdminProfileDefinition/required"))).contains("hiddenFromDirectory", "customFieldType");
		assertThat(strings(schemas.at("/ProfileFieldDefinitionResponse/required"))).contains("customFieldType");
		assertThat(strings(schemas.at("/ProfileFieldDefinitionResponse/properties/customFieldType/type")))
				.contains("null");

		assertThat(schemas.at("/ProfileFieldDefinitionRequest/properties/options/items/$ref").asString())
				.isEqualTo("#/components/schemas/ProfileFieldDefinitionRequestOption");
		assertThat(schemas.at("/ProfileFieldDefinitionResponse/properties/options/items/$ref").asString())
				.isEqualTo("#/components/schemas/ProfileFieldDefinitionResponseOption");
		assertThat(schemas.at("/ProfileFieldDefinitionRequestOption/properties/label/maxLength").asInt()).isEqualTo(200);
		assertThat(schemas.at("/ProfileFieldDefinitionRequestOption/properties/displayOrder/minimum").asInt()).isZero();
		assertThat(strings(schemas.at("/ProfileFieldDefinitionRequestOption/required")))
				.contains("label", "displayOrder", "active");
		assertThat(schemas.at("/ProfileFieldDefinitionRequestOption/properties").has("version")).isFalse();
		assertThat(schemas.at("/ProfileFieldDefinitionResponseOption/properties/version/type").asString())
				.isEqualTo("integer");
	}

	@Test
	void historyContractDescribesEveryEndpointSecurityErrorsAndNonCaching() throws Exception {
		JsonNode document = openApiDocument();
		for (String suffix : List.of("", "/head", "/{changeSetId}", "/ranges/{receiptId}", "/boundaries", "/compare",
				"/undo", "/redo", "/undo-range", "/redo-range")) {
			boolean mutation = suffix.startsWith("/undo") || suffix.startsWith("/redo");
			JsonNode operation = document.path("paths").path("/api/history" + suffix).path(mutation ? "post" : "get");
			assertThat(operation.path("x-required-role").asString()).isEqualTo("ADMIN");
			assertThat(operation.path("x-csrf-required").asBoolean()).isEqualTo(mutation);
			assertThat(operation.at("/security/0/browserSession").isArray()).isTrue();
			assertThat(document.path("paths").path("/api/history" + suffix).propertyNames()).containsExactly(mutation ? "post" : "get");
			if (mutation) {
				assertThat(operation.at("/requestBody/required").asBoolean()).isTrue();
				assertThat(operation.at("/requestBody/content/application~1json/schema/$ref").asString()).isEqualTo("#/components/schemas/" + (suffix.endsWith("-range") ? "HistoryRangeRequest" : "HistoryControlRequest"));
				JsonNode csrf = operation.path("parameters").valueStream().filter(p -> p.path("name").asString().equals("X-CSRF-TOKEN")).findFirst().orElseThrow();
				assertThat(csrf.path("required").asBoolean()).isTrue();
				assertThat(csrf.path("in").asString()).isEqualTo("header");
			}
			for (String code : mutation ? List.of("200", "400", "401", "403", "404", "409", "503")
					: suffix.contains("{") ? List.of("200", "400", "401", "403", "404", "503") : List.of("200", "400", "401", "403", "503")) {
				JsonNode response = operation.path("responses").path(code);
				if (response.has("$ref")) response = document.at(response.path("$ref").asString().substring(1));
				assertThat(response.at("/headers/Cache-Control/schema/enum/0").asString()).isEqualTo("no-store");
				assertThat(response.at("/headers/Cache-Control/required").asBoolean()).isTrue();
				assertThat(response.at("/content/application~1json/schema/$ref").asString())
						.startsWith("#/components/schemas/");
				if (!code.equals("200")) assertThat(response.at("/content/application~1json/schema/$ref").asString()).isEqualTo("#/components/schemas/ApiError");
			}
			if (suffix.endsWith("-range")) {
				JsonNode key = operation.path("parameters").valueStream().filter(p -> p.path("name").asString().equals("Idempotency-Key")).findFirst().orElseThrow();
				assertThat(key.path("required").asBoolean()).isTrue();
				assertThat(key.at("/schema/$ref").asString()).isEqualTo("#/components/schemas/ImportIdempotencyKey");
			}
			for (JsonNode parameter : operation.path("parameters")) {
				if (parameter.path("in").asString().equals("path")) {
					assertThat(parameter.path("required").asBoolean()).isTrue();
					assertThat(parameter.at("/schema/format").asString()).isEqualTo("uuid");
					assertThat(parameter.at("/schema/pattern").asString()).isNotBlank();
				}
			}
		}
		assertThat(document.at("/components/securitySchemes/browserSession/type").asString()).isEqualTo("apiKey");
		assertThat(document.at("/components/securitySchemes/browserSession/in").asString()).isEqualTo("cookie");
		assertThat(document.at("/components/securitySchemes/browserSession/name").asString()).isEqualTo("JSESSIONID");
		JsonNode page = document.path("paths").path("/api/history").path("get");
		assertThat(queryParameter(page, "beforeRevision").at("/schema/minimum").asInt()).isZero();
		assertThat(queryParameter(page, "limit").at("/schema/minimum").asInt()).isEqualTo(1);
		assertThat(queryParameter(page, "limit").at("/schema/maximum").asInt()).isEqualTo(200);
		assertThat(queryParameter(page, "limit").at("/schema/default").asInt()).isEqualTo(50);
	}

	@Test
	void historySchemasAreRequiredNullableBoundedAndExcludePersistenceData() throws Exception {
		JsonNode schemas = openApiDocument().at("/components/schemas");
		for (String name : List.of("HistoryPage", "HistorySummary", "HistoryHead", "HistoryDetail", "HistoryEvent", "HistoryChange", "HistoryValue", "HistoryReference", "HistoryActor", "HistoryImportSummary", "HistoryRangeReceipt", "HistoryRangeItem", "HistoryControlRequest", "HistoryRangeRequest", "HistoryControlResult")) {
			JsonNode schema = schemas.path(name);
			assertThat(schema.isMissingNode()).as(name).isFalse();
			assertThat(strings(schema.path("required"))).as(name).containsExactlyInAnyOrderElementsOf(schema.path("properties").propertyNames());
			assertThat(schema.toString().toLowerCase(java.util.Locale.ROOT)).doesNotContain("payload", "displayarguments", "summaryarguments", "issuer", "oidc", "digest", "bytes", "blob", "fingerprint", "checkpoint", "snapshot", "claim");
			for (String property : schema.path("properties").propertyNames()) {
				if (property.endsWith("Id") || property.equals("id")) {
					assertThat(schema.path("properties").path(property).path("format").asString()).as(name + "." + property).isEqualTo("uuid");
				}
			}
		}
		assertThat(schemas.at("/HistorySummary/properties/committedAt/format").asString()).isEqualTo("date-time");
		assertThat(schemas.at("/HistoryRangeReceipt/properties/createdAt/format").asString()).isEqualTo("date-time");
		assertThat(schemas.at("/HistorySummary/properties/id/format").asString()).isEqualTo("uuid");
		assertThat(strings(schemas.at("/HistoryHead/properties/nextRedoChangeSetId/type"))).contains("null");
		assertThat(strings(schemas.at("/HistoryRangeItem/properties/resultingRevision/type"))).contains("null");
		assertThat(strings(schemas.at("/HistorySummary/properties/kind/enum"))).containsExactly("BASELINE", "ORDINARY", "UNDO", "REDO");
		assertThat(strings(schemas.at("/HistorySummary/properties/source/enum"))).containsExactly("AUTHENTICATION", "ADMINISTRATOR_EDIT", "SELF_SERVICE_EDIT", "CSV_USER_IMPORT", "ORGANISATION_JSON_IMPORT", "UNDO", "REDO");
		assertThat(strings(schemas.at("/HistorySummary/properties/stackStatus/enum"))).containsExactly("BASELINE", "APPLIED", "UNDONE", "ABANDONED", "CONTROL");
		assertThat(strings(schemas.at("/HistoryRangeReceipt/properties/status/enum"))).containsExactly("IN_PROGRESS", "COMPLETED", "FAILED", "STALE");
		assertThat(strings(schemas.at("/HistoryRangeItem/properties/status/enum"))).containsExactly("UNSTARTED", "COMPLETED", "FAILED", "STALE");
		assertThat(strings(schemas.at("/HistoryRangeReceipt/properties/operation/enum"))).containsExactly("UNDO", "REDO");
		assertThat(schemas.at("/HistoryRangeRequest/properties/targetChangeSetIds/minItems").asInt()).isEqualTo(1);
		assertThat(schemas.at("/HistoryRangeRequest/properties/targetChangeSetIds/maxItems").asInt()).isEqualTo(100);
		assertThat(schemas.at("/HistoryRangeRequest/properties/targetChangeSetIds/items/format").asString()).isEqualTo("uuid");
		assertThat(schemas.at("/HistoryRangeRequest/properties/expectedRevision/type").asString()).isEqualTo("integer");
		assertThat(schemas.at("/HistoryRangeRequest/properties/expectedRevision/minimum").isNumber()).isTrue();
		assertThat(schemas.at("/HistoryRangeRequest/additionalProperties").asBoolean()).isFalse();
		assertThat(schemas.at("/HistoryEvent/properties/eventType/enum").size()).isEqualTo(32);
		assertThat(schemas.at("/HistoryActor/properties/id/type").asString()).isEqualTo("string");
		assertThat(schemas.at("/HistoryPage/properties/items/maxItems").asInt()).isEqualTo(200);
		assertThat(schemas.at("/HistoryRangeReceipt/properties/items/maxItems").asInt()).isEqualTo(100);
		assertThat(schemas.at("/HistoryControlRequest/properties/expectedRevision/minimum").asInt()).isZero();
		assertThat(schemas.at("/HistoryControlRequest/additionalProperties").asBoolean()).isFalse();
		assertThat(schemas.at("/HistoryEvent/properties/proseVersion/enum/0").asInt()).isEqualTo(1);
		assertThat(strings(schemas.at("/HistoryControlResult/properties/kind/enum"))).containsExactly("UNDO", "REDO");
		assertThat(strings(schemas.at("/HistoryReference/properties/type/enum"))).containsExactly("person", "position", "team", "job-role", "profile-field", "option", "profile-link");
		assertThat(schemas.propertyNames()).doesNotContain("EncodedHistoryEvent", "OrganisationHistoryState", "RetainedBlob", "HistoryRangeReceiptResponse", "HistoryReferenceResponse", "HistoryValueResponse", "Event", "Change", "Item");
	}

	@Test
	void historySchemaReferencesReachOnlyPublicProjections() throws Exception {
		JsonNode document = openApiDocument();
		var pending = new java.util.ArrayDeque<JsonNode>();
		for (String path : document.path("paths").propertyNames()) {
			if (path.startsWith("/api/history")) pending.add(document.path("paths").path(path));
		}
		Set<String> reached = new java.util.HashSet<>();
		while (!pending.isEmpty()) {
			for (String reference : pending.remove().findValuesAsString("$ref")) {
				if (reached.add(reference)) {
					assertThat(reference).startsWith("#/components/schemas/");
					JsonNode schema = document.at(reference.substring(1));
					assertThat(schema.isMissingNode()).as(reference).isFalse();
					pending.add(schema);
				}
			}
		}
		assertThat(reached).containsExactlyInAnyOrderElementsOf(List.of("ApiError", "ImportIdempotencyKey",
				"HistoryActor", "HistoryChange", "HistoryControlRequest", "HistoryControlResult", "HistoryDetail",
				"HistoryEvent", "HistoryHead", "HistoryImportSummary", "HistoryPage", "HistoryRangeItem",
				"HistoryRangeReceipt", "HistoryRangeRequest", "HistoryReference", "HistorySummary", "HistoryValue",
				"HistoryBoundary", "HistoryBoundaries", "HistoryCompare", "HistoricalOrgChart", "HistoricalChartNode", "HistoricalChartPerson", "HistoricalChartTeam", "HistoricalChartJobRole", "HistoryDiff", "HistoryDiffChange", "HistoryDiffValue")
				.stream().map(name -> "#/components/schemas/" + name).toList());
	}

	@Test
	void historicalComparisonContractHasBoundedInputsAndOnlyExplicitPublicValues() throws Exception {
		JsonNode document=openApiDocument();JsonNode schemas=document.at("/components/schemas");
		for(String name:List.of("HistoryBoundary","HistoryBoundaries","HistoryCompare","HistoricalOrgChart","HistoricalChartNode","HistoricalChartPerson","HistoricalChartTeam","HistoricalChartJobRole","HistoryDiff","HistoryDiffChange","HistoryDiffValue")) {
			JsonNode schema=schemas.path(name);assertThat(schema.isMissingNode()).as(name).isFalse();
			assertThat(strings(schema.path("required"))).as(name).containsExactlyInAnyOrderElementsOf(schema.path("properties").propertyNames());
			assertThat(schema.toString().toLowerCase(java.util.Locale.ROOT)).doesNotContain("payload","displayarguments","phonedigits","issuer","oidc","imagebytes","blob","checkpoint","persistence");
		}
		var operation=document.path("paths").path("/api/history/compare").path("get");
		assertThat(operation.path("description").asString()).contains("50,000 top-level entities", "separate default budget of 5,000,000 per state, configurable up to 10,000,000").doesNotContain("50,000 entities/facets");
		for(String date:List.of("from","to")){var parameter=queryParameter(operation,date);assertThat(parameter.path("required").asBoolean()).isTrue();assertThat(parameter.at("/schema/format").asString()).isEqualTo("date-time");assertThat(parameter.at("/schema/maxLength").asInt()).isEqualTo(35);}
		assertThat(operation.at("/responses/422/headers/Cache-Control/schema/enum/0").asString()).isEqualTo("no-store");
		assertThat(schemas.at("/HistoryDiff/properties/changes/maxItems").asInt()).isEqualTo(100000);
		assertThat(schemas.at("/HistoricalOrgChart/properties/nodes/maxItems").asInt()).isEqualTo(50000);
		assertThat(strings(schemas.at("/HistoryDiffValue/properties/type/enum"))).contains("ABSENT","PHOTO_DIGEST","MULTI_SELECT");
		assertThat(strings(schemas.at("/HistoryDiffChange/properties/field/enum"))).contains("MANAGER","OCCUPANT","CUSTOM_VALUE","PHOTO");
	}

	private static void assertPhotoRead(JsonNode operation) {
		assertThat(operation.at("/responses/200/content/image~1jpeg/schema/format").asString()).isEqualTo("binary");
		assertThat(operation.at("/responses/200/headers/ETag/schema/$ref").asString()).isEqualTo("#/components/schemas/StrongEtag");
		assertThat(operation.at("/responses/304/headers/ETag/schema/$ref").asString()).isEqualTo("#/components/schemas/StrongEtag");
		assertThat(operation.at("/responses/304").has("content")).isFalse();
	}

	private static void assertEtagPrecondition(JsonNode read, JsonNode mutation) {
		assertThat(read.at("/responses/200/headers/ETag/schema/$ref").asString()).isEqualTo("#/components/schemas/StrongEtag");
		assertThat(mutation.path("parameters").findValuesAsString("name")).contains("If-Match");
		assertThat(mutation.at("/responses/412/$ref").asString()).isEqualTo("#/components/responses/ApiError");
		assertThat(mutation.at("/responses/428/$ref").asString()).isEqualTo("#/components/responses/ApiError");
	}

	@Test
	void describesUserListQueryTransportConstraints() throws Exception {
		JsonNode operation = openApiDocument().path("paths").path("/api/users").path("get");
		JsonNode page = queryParameter(operation, "page");
		assertThat(page.at("/schema/minimum").isNumber()).isTrue();
		assertThat(page.at("/schema/minimum").asInt()).isZero();
		assertThat(page.at("/schema/type").asString()).isEqualTo("integer");
		assertThat(page.at("/schema/default").asString()).isEqualTo("0");
		assertThat(queryParameter(operation, "size").at("/schema/default").asString()).isEqualTo("25");
		assertThat(queryParameter(operation, "sort").at("/schema/default").asString()).isEqualTo("fullName");
		assertThat(queryParameter(operation, "direction").at("/schema/default").asString()).isEqualTo("asc");
		assertThat(strings(queryParameter(operation, "size").at("/schema/enum")))
				.containsExactly("25", "50", "100");
		assertThat(queryParameter(operation, "size").at("/schema/type").asString()).isEqualTo("integer");
		assertThat(queryParameter(operation, "size").at("/schema/enum").valueStream()).allMatch(JsonNode::isNumber);
		assertThat(strings(queryParameter(operation, "sort").at("/schema/enum")))
				.containsExactly("fullName", "email", "team", "jobRole", "supplierName");
		assertThat(strings(queryParameter(operation, "direction").at("/schema/enum")))
				.containsExactly("asc", "desc");
		assertThat(strings(queryParameter(operation, "searchField").at("/schema/enum")))
				.containsExactly("fullName", "email", "team", "jobRole", "supplierName");
		assertThat(strings(queryParameter(operation, "healthFilter").at("/schema/enum")))
				.containsExactly("without-team", "incomplete-profile");
		for (String name : List.of("sort", "direction", "searchField", "healthFilter")) {
			assertThat(queryParameter(operation, name).at("/schema/type").asString()).isEqualTo("string");
			assertThat(queryParameter(operation, name).at("/schema/enum").valueStream()).allMatch(JsonNode::isString);
		}
		assertThat(queryParameter(operation, "searchField").path("required").asBoolean()).isFalse();
		assertThat(queryParameter(operation, "query").path("required").asBoolean()).isFalse();
	}

	@Test
	void describesCsrfAndSessionSuccessBodiesAsJson() throws Exception {
		JsonNode paths = openApiDocument().path("paths");
		JsonNode csrfContent = paths.path("/api/csrf").at("/get/responses/200/content");
		JsonNode sessionContent = paths.path("/api/session").at("/get/responses/200/content");
		assertThat(csrfContent.propertyNames()).containsExactly("application/json");
		assertThat(csrfContent.path("application/json").at("/schema/$ref").asString())
				.isEqualTo("#/components/schemas/CsrfResponse");
		assertThat(sessionContent.propertyNames()).containsExactly("application/json");
		assertThat(sessionContent.path("application/json").at("/schema/$ref").asString())
				.isEqualTo("#/components/schemas/SessionResponse");
	}

	private static JsonNode queryParameter(JsonNode operation, String name) {
		return operation.path("parameters").valueStream()
				.filter(parameter -> name.equals(parameter.path("name").asString())
						&& "query".equals(parameter.path("in").asString()))
				.findFirst().orElseThrow(() -> new AssertionError("Missing query parameter " + name));
	}

	@Test
	void importMappingsAllowOmittedInputsButRequireSerializedResponseFields() throws Exception {
		JsonNode schemas = openApiDocument().at("/components/schemas");
		assertThat(schemas.at("/UserImportDraftSettingsRequest/properties/mappings/$ref").asString())
				.isEqualTo("#/components/schemas/UserImportMappingsRequest");
		assertThat(schemas.at("/UserImportMappingsRequest/required").isMissingNode()).isTrue();
		assertThat(strings(schemas.at("/UserImportMappings/required"))).contains("fixedIsAdmin", "emailTemplate");
		assertThat(strings(schemas.at("/SessionUser/properties/roles/items/enum"))).containsExactly("USER", "ADMIN");
	}

	@Test
	void nullableReferencesAndEnumsAcceptExplicitNull() throws Exception {
		JsonNode schemas = openApiDocument().at("/components/schemas");
		assertThat(schemas.at("/PositionResponse/properties/occupant/anyOf/0/$ref").asString())
				.isEqualTo("#/components/schemas/PositionOccupant");
		assertThat(schemas.at("/PositionResponse/properties/occupant/anyOf/1/type").asString()).isEqualTo("null");
		assertThat(schemas.at("/UserImportPreviewError/properties/field/enum").valueStream())
				.anyMatch(JsonNode::isNull);
	}

	@Test
	void uuidSchemasDescribeCanonicalHexadecimalSyntaxWithoutVersionOrVariantRestrictions() throws Exception {
		JsonNode document = openApiDocument();
		List<JsonNode> uuidSchemas = document.findParents("format").stream()
				.filter(schema -> "uuid".equals(schema.path("format").asString())).toList();
		assertThat(uuidSchemas).isNotEmpty();
		for (JsonNode schema : uuidSchemas) {
			assertThat(schema.path("pattern").asString()).as("UUID grammar for %s", schema).isNotBlank();
			Pattern pattern = Pattern.compile(schema.path("pattern").asString());
			for (String value : List.of("80000000-0000-0000-0000-000000000001",
					"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee")) {
				assertThat(pattern.matcher(value).find()).as("valid UUID %s", value).isTrue();
			}
			for (String value : List.of("1-1-1-1-1", "80000000000000000000000000000001",
					"80000000-0000-0000-0000-00000000000g", "80000000-0000-0000-0000-000000000001\n",
					" 80000000-0000-0000-0000-000000000001", "{80000000-0000-0000-0000-000000000001}")) {
				assertThat(pattern.matcher(value).find()).as("malformed UUID %s", value).isFalse();
			}
		}
		Pattern positionId = Pattern.compile(document.at("/components/schemas/PositionResponse/properties/id/pattern").asString());
		assertThat(positionId.matcher("AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE").find()).isTrue();
	}

	@Test
	void protocolHeaderSchemasMatchTheServerGrammars() throws Exception {
		JsonNode document = openApiDocument();
		Pattern idempotencyKey = Pattern.compile(document.at("/components/schemas/ImportIdempotencyKey/pattern").asString());
		String uuid = "019a1a1a-1111-7111-8111-111111111111";
		assertThat(idempotencyKey.matcher(uuid).find()).isTrue();
		assertThat(idempotencyKey.matcher(uuid.toUpperCase(java.util.Locale.ROOT)).find()).isFalse();
		assertThat(idempotencyKey.matcher(uuid + "\n").find()).isFalse();
		for (String value : List.of("80000000-0000-0000-0000-000000000001",
				"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee")) {
			assertThat(com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey.parse(value).value().toString())
					.isEqualTo(value);
			assertThat(idempotencyKey.matcher(value).find()).isTrue();
		}
		Pattern pattern = Pattern.compile(document.at("/components/schemas/StrongEtag/pattern").asString());
		for (String valid : List.of("\"\"", "\"digest-123\"", "\"\u00a0\u00ff\"")) {
			assertThat(pattern.matcher(valid).find()).as("valid ETag %s", valid).isTrue();
		}
		for (String invalid : List.of("", "unquoted", "W/\"weak\"", "\"with space\"", "\"a\"b\"", "\"\u007f\"", "\"\u0085\"", "\"\u0100\"", "\"digest\"\n")) {
			assertThat(pattern.matcher(invalid).find()).as("invalid ETag %s", invalid).isFalse();
		}
	}

	@Test
	void responseMetadataDoesNotRequireCrossRecordUniqueness() throws Exception {
		JsonNode schemas = openApiDocument().at("/components/schemas");
		assertThat(schemas.findValues("uniqueItems")).noneMatch(JsonNode::asBoolean);
		assertThat(schemas.at("/OrganisationHealthManagerSpan/properties/directReportCount/minimum").isNumber()).isTrue();
		assertThat(schemas.at("/OrganisationHealthManagerSpan/properties/directReportCount/minimum").asInt()).isZero();
	}

	@Test
	void everyReferenceResolvesToAnExistingComponent() throws Exception {
		JsonNode document = openApiDocument();
		assertReferencesResolve(document, document);
	}

	private static void assertReferencesResolve(JsonNode document, JsonNode node) {
		if (node.isObject() && node.has("$ref")) {
			String reference = node.path("$ref").asString();
			assertThat(document.at(reference.substring(1)).isMissingNode()).as("unresolved %s", reference).isFalse();
		}
		if ((node.isObject() || node.isArray())) {
			node.forEach(child -> assertReferencesResolve(document, child));
		}
	}

	private static List<String> strings(JsonNode node) {
		List<String> values = new ArrayList<>();
		node.forEach(value -> values.add(value.asString()));
		return values;
	}

	private JsonNode openApiDocument() throws Exception {
		String responseBody = mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andReturn()
				.getResponse()
				.getContentAsString();
		return jsonMapper.readTree(responseBody);
	}

	private JsonNode canonicalize(JsonNode node) {
		if (node.isObject()) {
			ObjectNode sortedObject = jsonMapper.createObjectNode();
			node.propertyNames().stream().sorted()
					.forEach(name -> sortedObject.set(name, canonicalize(node.get(name))));
			return sortedObject;
		}
		if (node.isArray()) {
			ArrayNode orderedArray = jsonMapper.createArrayNode();
			for (JsonNode element : node) {
				orderedArray.add(canonicalize(element));
			}
			return orderedArray;
		}
		return node.deepCopy();
	}
}
