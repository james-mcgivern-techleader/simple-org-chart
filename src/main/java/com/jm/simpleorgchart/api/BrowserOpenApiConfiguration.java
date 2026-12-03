package com.jm.simpleorgchart.api;

import java.lang.reflect.Type;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.ResolvableType;

import com.jm.simpleorgchart.importworkflow.CanonicalUuid;
import com.jm.simpleorgchart.importworkflow.ImportApiError;
import com.jm.simpleorgchart.importworkflow.ImportWorkflowResponse;
import com.jm.simpleorgchart.orgimport.OrganisationExportError;
import com.jm.simpleorgchart.orgimport.OrganisationExportLimitError;
import com.jm.simpleorgchart.orgimport.OrganisationImportDraftResponse;
import com.jm.simpleorgchart.orgimport.OrganisationImportIssue;
import com.jm.simpleorgchart.orgimport.OrganisationImportPreviewResponse;
import com.jm.simpleorgchart.userimport.UserImportDraftResponse;
import com.jm.simpleorgchart.userimport.UserImportIssue;
import com.jm.simpleorgchart.userimport.UserImportPreviewResponse;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;

@Configuration(proxyBeanMethods = false)
@Profile("openapi")
public class BrowserOpenApiConfiguration {
	private static final int PHOTO_MAX_BYTES = 5 * 1024 * 1024;
	private static final String DECIMAL_PATTERN = "^[+-]?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?$";
	private static final List<String> CUSTOM_FIELD_TYPES = List.of("SHORT_TEXT", "LONG_TEXT", "DECIMAL",
			"BOOLEAN", "DATE", "HTTPS_URL", "EMAIL", "PHONE", "SINGLE_SELECT", "MULTI_SELECT");
	private static final List<String> SYSTEM_FIELD_SHAPES = List.of("SCALAR_TEXT", "PHOTO", "TAG_LIST",
			"LINK_LIST", "STRUCTURAL_REFERENCE", "STRUCTURAL_COLLECTION");
	private static final List<String> PROFILE_FIELD_ORIGINS = List.of("SYSTEM", "CUSTOM");

	@Bean
	OpenAPI browserApiDescription() {
		Components components = new Components();
		register(components, ApiError.class, "ApiError");
		// Mirrors StrongEtag's accepted quoted, non-control ISO-8859-1 characters.
		// The final lookahead enforces absolute end in JavaScript, where $ permits a final newline.
		components.addSchemas("StrongEtag", new StringSchema().pattern("^\"[\\x21\\x23-\\x7E\\xA0-\\xFF]*\"(?![\\s\\S])"));
		components.addSchemas("ImportIdempotencyKey", new StringSchema().format("uuid")
				.pattern(CanonicalUuid.LOWERCASE_PATTERN));
		components.addResponses("ApiError", jsonResponse("Request failed", "ApiError"));
		return new OpenAPI().components(components).info(new Info()
				.title("Simple Org Chart Browser API").version("1.0.0"));
	}

	@Bean
	GroupedOpenApi browserApi() {
		return GroupedOpenApi.builder().group("browser-api")
				.pathsToMatch("/api/**")
				.pathsToExclude("/mcp/**", "/oauth2/**", "/login/**", "/logout")
				.build();
	}

	@Bean
	GlobalOpenApiCustomizer browserProtocolMetadata() {
		return api -> {
			// Springdoc prunes unreferenced definitions before running customizers. Register
			// the controller-advice and explicitly referenced generic types at this boundary.
			Components components = api.getComponents();
			registerImport(components, "User", UserImportDraftResponse.class, UserImportPreviewResponse.class,
					UserImportIssue.class);
			registerImport(components, "Organisation", OrganisationImportDraftResponse.class,
					OrganisationImportPreviewResponse.class, OrganisationImportIssue.class);
			register(components, OrganisationExportError.class, "OrganisationExportError");
			register(components, OrganisationExportLimitError.class, "OrganisationExportLimitError");
			register(components, com.jm.simpleorgchart.userimport.UserImportConfirmationResponse.class,
					"UserImportConfirmationResponse");
			register(components, com.jm.simpleorgchart.orgimport.OrganisationImportConfirmationResponse.class,
					"OrganisationImportConfirmationResponse");
			registerProfileSchemas(components);
			components.getSchemas().keySet().removeIf(name -> name.startsWith("ImportWorkflowResponse"));
			components.getSchemas().values().forEach(BrowserOpenApiConfiguration::normalizeTransportSchemas);
			// Mapping fields may be omitted on input; responses always serialize all keys.
			components.addSchemas("UserImportMappingsRequest", new Schema<>().types(Set.of("object"))
					.properties(new LinkedHashMap<>(components.getSchemas().get("UserImportMappings").getProperties())));
			api.getPaths().forEach((path, item) -> item.readOperations().forEach(operation -> {
				if (operation.getParameters() != null) {
					operation.getParameters().forEach(parameter -> {
						normalizeIntegerParameterEnum(parameter.getSchema());
						normalizeTransportSchemas(parameter.getSchema());
					});
				}
				ApiResponse created = operation.getResponses().get("201");
				if (created != null) {
					created.addHeaderObject("Location", new io.swagger.v3.oas.models.headers.Header()
							.description("URI of the created resource").required(true).schema(new StringSchema()));
				}
				describeErrors(path, operation);
				describeProfileProtocol(path, operation);
			}));
			HistoryBrowserContract.describe(api);
		};
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void normalizeIntegerParameterEnum(Schema schema) {
		if (schema == null || schema.getEnum() == null || !("integer".equals(schema.getType())
				|| schema.getTypes() != null && schema.getTypes().contains("integer"))) {
			return;
		}
		// Swagger copies annotation allowableValues as strings even for integer parameters.
		// JSON Schema intersects type and enum, so such an enum otherwise accepts no integers.
		schema.setEnum(((List<?>) schema.getEnum()).stream()
				.map(value -> value instanceof String text ? new BigInteger(text) : value).toList());
	}

	private static void describeErrors(String path, Operation operation) {
		String id = operation.getOperationId();
		if (id.equals("getSession") || id.equals("getCsrf")) {
			return;
		}
		apiError(operation, "401", "403");
		if (path.startsWith("/api/imports/")) {
			String prefix = path.contains("/users/") ? "User" : "Organisation";
			// Basic import errors share ApiError's required fields; the concrete envelope
			// also describes the optional issues/workflow returned by import handlers.
			importError(operation, prefix, "400");
			if (!id.endsWith("Workflow")) {
				importError(operation, prefix, "404", "409");
			}
			boolean conditionalMutation = operation.getParameters() != null && operation.getParameters().stream()
					.anyMatch(parameter -> "If-Match".equals(parameter.getName()));
			if (conditionalMutation) {
				importError(operation, prefix, "412", "428");
			}
			if (id.startsWith("create")) {
				importError(operation, prefix, "422");
				if (id.endsWith("ImportPreview")) {
					operation.getResponses().get("422").addHeaderObject("ETag",
							new io.swagger.v3.oas.models.headers.Header().schema(ref("StrongEtag")));
				}
			}
			if (id.startsWith("confirm")) {
				importError(operation, prefix, "500");
			}
			return;
		}
		apiError(operation, "400");
		if (path.contains("{") || path.equals("/api/profile") || id.equals("createUser")
				|| id.equals("createPosition") || id.equals("completeSetupProfile")) {
			apiError(operation, "404");
		}
		if (id.startsWith("create") || id.startsWith("replace") || id.startsWith("delete")
				|| id.startsWith("assign") || path.startsWith("/api/setup/") || path.startsWith("/api/org-chart")) {
			apiError(operation, "409");
		}
		if (id.equals("renderOrgChartImage")) {
			apiError(operation, "503", "504");
		}
		if (id.equals("exportOrganisation")) {
			operation.getResponses().addApiResponse("409", new ApiResponse().description("Export unavailable")
					.content(new Content().addMediaType("application/json", new MediaType().schema(
							new Schema<>().anyOf(List.of(ref("OrganisationExportError"),
									ref("OrganisationExportLimitError")))))));
		}
	}

	private static void describeProfileProtocol(String path, Operation operation) {
		switch (operation.getOperationId()) {
			case "getProfile" -> {
				profileResponse(operation, "200");
				responseEtag(operation, "200");
			}
			case "getAdminPersonProfile" -> responseEtag(operation, "200");
			case "replaceProfile" -> {
				requireStrongEtag(operation);
				profileResponse(operation, "200");
				responseEtag(operation, "200");
				apiError(operation, "412", "428");
			}
			case "replaceAdminPersonProfile" -> {
				requireStrongEtag(operation);
				responseEtag(operation, "200");
				apiError(operation, "412", "428");
			}
			case "getProfilePhoto", "getUserProfilePhoto", "getDirectoryPersonPhoto" -> describePhotoRead(operation);
			case "replaceProfilePhoto", "replaceUserProfilePhoto" -> describePhotoUpload(operation);
			case "deleteProfilePhoto", "deleteUserProfilePhoto" -> noContent(operation);
			case "createProfileFieldDefinition" -> {
				moveResponse(operation, "200", "201", "Created");
				responseEtag(operation, "201");
				response(operation, "201", "Created").addHeaderObject("Location",
						new io.swagger.v3.oas.models.headers.Header()
								.description("URI of the created resource").required(true).schema(new StringSchema()));
			}
			case "replaceProfileFieldDefinition" -> {
				requireStrongEtag(operation);
				responseEtag(operation, "200");
				apiError(operation, "412", "428");
			}
			case "deleteProfileFieldDefinition" -> {
				requireStrongEtag(operation);
				noContent(operation);
				apiError(operation, "412", "428");
			}
			default -> { }
		}
		if (path.startsWith("/api/directory/people/")) {
			apiError(operation, "404");
		}
	}

	private static void profileResponse(Operation operation, String status) {
		response(operation, status, "OK").getContent().get("application/json").setSchema(ref("OwnerProfileResponse"));
	}

	private static void describePhotoRead(Operation operation) {
		if (operation.getParameters() == null) operation.setParameters(new java.util.ArrayList<>());
		Parameter ifNoneMatch = operation.getParameters().stream()
				.filter(parameter -> "If-None-Match".equals(parameter.getName())).findFirst()
				.orElseGet(() -> {
					Parameter parameter = new Parameter().in("header").name("If-None-Match");
					operation.addParametersItem(parameter);
					return parameter;
				});
		ifNoneMatch.setRequired(false);
		ifNoneMatch.setDescription("HTTP entity-tag, weak entity-tag, comma-separated entity-tag list, or *");
		ifNoneMatch.setSchema(new StringSchema().minLength(1));
		ApiResponse ok = response(operation, "200", "Photo");
		ok.setContent(new Content().addMediaType("image/jpeg", new MediaType().schema(binarySchema())));
		responseEtag(operation, "200");
		ApiResponse unchanged = response(operation, "304", "Not modified");
		unchanged.setContent(null);
		unchanged.addHeaderObject("ETag", strongEtagHeader());
		apiError(operation, "404");
	}

	private static void describePhotoUpload(Operation operation) {
		@SuppressWarnings("unchecked")
		Schema<?> photo = (Schema<?>) operation.getRequestBody().getContent().get("multipart/form-data")
				.getSchema().getProperties().get("photo");
		photo.setFormat("binary");
		photo.setMaxLength(PHOTO_MAX_BYTES);
		noContent(operation);
		apiError(operation, "413");
	}

	private static void requireStrongEtag(Operation operation) {
		if (operation.getParameters() == null) {
			operation.setParameters(new java.util.ArrayList<>());
		}
		Parameter ifMatch = operation.getParameters().stream()
				.filter(parameter -> "If-Match".equals(parameter.getName())).findFirst()
				.orElseGet(() -> {
					Parameter parameter = new Parameter().in("header").name("If-Match");
					operation.addParametersItem(parameter);
					return parameter;
				});
		ifMatch.setRequired(true);
		ifMatch.setSchema(ref("StrongEtag"));
	}

	private static void responseEtag(Operation operation, String status) {
		response(operation, status, "OK").addHeaderObject("ETag", strongEtagHeader());
	}

	private static io.swagger.v3.oas.models.headers.Header strongEtagHeader() {
		return new io.swagger.v3.oas.models.headers.Header().schema(ref("StrongEtag"));
	}

	private static void noContent(Operation operation) {
		ApiResponse noContent = operation.getResponses().remove("200");
		if (noContent == null) {
			noContent = operation.getResponses().get("204");
		}
		if (noContent == null) {
			noContent = new ApiResponse();
		}
		noContent.setDescription("No content");
		noContent.setContent(null);
		operation.getResponses().addApiResponse("204", noContent);
	}

	private static void moveResponse(Operation operation, String from, String to, String description) {
		ApiResponse response = operation.getResponses().remove(from);
		if (response == null) {
			response = new ApiResponse();
		}
		response.setDescription(description);
		operation.getResponses().addApiResponse(to, response);
	}

	private static ApiResponse response(Operation operation, String status, String description) {
		ApiResponse response = operation.getResponses().get(status);
		if (response == null) {
			response = new ApiResponse().description(description);
			operation.getResponses().addApiResponse(status, response);
		}
		return response;
	}

	private static void registerProfileSchemas(Components components) {
		components.addSchemas("CustomValueRequest", customValueRequestSchema());
		registerCustomProfileValueSchemas(components);
		registerDirectoryFieldValueSchemas(components);
		registerProfileDefinitionSchemas(components);
		registerProfileResponseSchemas(components);
		removeShadowedProfileSchemas(components);
	}

	private static Schema<?> customValueRequestSchema() {
		return discriminated("type", List.of(
				customValueRequest("SHORT_TEXT", new StringSchema()), customValueRequest("LONG_TEXT", new StringSchema()),
				customValueRequest("DECIMAL", new StringSchema().pattern(DECIMAL_PATTERN)),
				customValueRequest("BOOLEAN", new BooleanSchema()),
				customValueRequest("DATE", new StringSchema().format("date")), customValueRequest("HTTPS_URL", new StringSchema().format("uri")),
				customValueRequest("EMAIL", new StringSchema().format("email")), customValueRequest("PHONE", new StringSchema()),
				selectRequest("SINGLE_SELECT", "optionId", uuidSchema()),
				selectRequest("MULTI_SELECT", "optionIds", array(uuidSchema()))));
	}

	private static Schema<?> customValueRequest(String type, Schema<?> value) {
		return typedObject(type).addProperty("value", value).required(List.of("definitionId", "type", "value"));
	}

	private static Schema<?> selectRequest(String type, String name, Schema<?> value) {
		return typedObject(type).addProperty(name, value).required(List.of("definitionId", "type", name));
	}

	private static void registerCustomProfileValueSchemas(Components components) {
		LinkedHashMap<String, Schema<?>> variants = new LinkedHashMap<>();
		variants.put("ShortText", responseValue("SHORT_TEXT", new StringSchema()));
		variants.put("LongText", responseValue("LONG_TEXT", new StringSchema()));
		variants.put("Decimal", responseValue("DECIMAL", new StringSchema().pattern(DECIMAL_PATTERN)));
		variants.put("Boolean", responseValue("BOOLEAN", new BooleanSchema()));
		variants.put("Date", responseValue("DATE", new StringSchema().format("date")));
		variants.put("HttpsUrl", responseValue("HTTPS_URL", new StringSchema().format("uri")));
		variants.put("Email", responseValue("EMAIL", new StringSchema().format("email")));
		variants.put("Phone", typedObject("PHONE").addProperty("value", new StringSchema())
				.addProperty("digits", new StringSchema()).required(List.of("definitionId", "type", "value", "digits")));
		variants.put("SingleSelect", responseSelect("SINGLE_SELECT", "optionId", uuidSchema()));
		variants.put("MultiSelect", responseSelect("MULTI_SELECT", "optionIds", array(uuidSchema())));
		variants.forEach((suffix, schema) -> components.addSchemas("CustomProfileValue" + suffix, schema));
		LinkedHashMap<String, String> mapping = new LinkedHashMap<>();
		mapping.put("SHORT_TEXT", "ShortText");
		mapping.put("LONG_TEXT", "LongText");
		mapping.put("DECIMAL", "Decimal");
		mapping.put("BOOLEAN", "Boolean");
		mapping.put("DATE", "Date");
		mapping.put("HTTPS_URL", "HttpsUrl");
		mapping.put("EMAIL", "Email");
		mapping.put("PHONE", "Phone");
		mapping.put("SINGLE_SELECT", "SingleSelect");
		mapping.put("MULTI_SELECT", "MultiSelect");
		components.addSchemas("CustomProfileValue", discriminatedRefs("type", "CustomProfileValue", mapping));
	}

	private static Schema<?> responseValue(String type, Schema<?> value) {
		return typedObject(type).addProperty("value", value).required(List.of("definitionId", "type", "value"));
	}

	private static Schema<?> responseSelect(String type, String name, Schema<?> value) {
		return typedObject(type).addProperty(name, value).required(List.of("definitionId", "type", name));
	}

	private static void registerDirectoryFieldValueSchemas(Components components) {
		Schema<?> choice = new ObjectSchema().addProperty("id", uuidSchema()).addProperty("label", new StringSchema())
				.required(List.of("id", "label"));
		Schema<?> link = new ObjectSchema().addProperty("id", uuidSchema()).addProperty("type", new StringSchema())
				.addProperty("label", new StringSchema()).addProperty("url", new StringSchema().format("uri"))
				.required(List.of("id", "type", "label", "url"));
		LinkedHashMap<String, Schema<?>> variants = new LinkedHashMap<>();
		variants.put("Text", directoryValue("text", new StringSchema()));
		variants.put("Tags", directoryValues("tags", array(new StringSchema())));
		variants.put("Links", directoryValues("links", array(link)));
		variants.put("Decimal", directoryValue("decimal", new StringSchema().pattern(DECIMAL_PATTERN)));
		variants.put("Boolean", directoryValue("boolean", new BooleanSchema()));
		variants.put("Date", directoryValue("date", new StringSchema().format("date")));
		variants.put("Url", directoryValue("url", new StringSchema().format("uri")));
		variants.put("Email", directoryValue("email", new StringSchema().format("email")));
		variants.put("Phone", directoryValue("phone", new StringSchema()));
		variants.put("SingleSelect", directoryValue("singleSelect", choice));
		variants.put("MultiSelect", directoryValues("multiSelect", array(choice)));
		variants.forEach((suffix, schema) -> components.addSchemas("DirectoryFieldValue" + suffix, schema));
		LinkedHashMap<String, String> mapping = new LinkedHashMap<>();
		mapping.put("text", "Text");
		mapping.put("tags", "Tags");
		mapping.put("links", "Links");
		mapping.put("decimal", "Decimal");
		mapping.put("boolean", "Boolean");
		mapping.put("date", "Date");
		mapping.put("url", "Url");
		mapping.put("email", "Email");
		mapping.put("phone", "Phone");
		mapping.put("singleSelect", "SingleSelect");
		mapping.put("multiSelect", "MultiSelect");
		components.addSchemas("DirectoryFieldValue", discriminatedRefs("type", "DirectoryFieldValue", mapping));
	}

	private static Schema<?> directoryValue(String type, Schema<?> value) {
		return typedDirectoryObject(type).addProperty("value", value).required(List.of("definitionId", "stableKey", "label", "type", "value"));
	}

	private static Schema<?> directoryValues(String type, Schema<?> values) {
		return typedDirectoryObject(type).addProperty("values", values).required(List.of("definitionId", "stableKey", "label", "type", "values"));
	}

	private static void registerProfileDefinitionSchemas(Components components) {
		components.addSchemas("OwnerProfileDefinitionOption", responseOption(false));
		components.addSchemas("ProfileFieldDefinitionRequestOption", requestOption());
		components.addSchemas("ProfileFieldDefinitionResponseOption", responseOption(true));
		components.addSchemas("OwnerProfileDefinition", ownerDefinitionSchema());
		components.addSchemas("AdminProfileDefinition", adminDefinitionSchema());

		Schema<?> request = components.getSchemas().get("ProfileFieldDefinitionRequest");
		request.addProperty("options", array(ref("ProfileFieldDefinitionRequestOption")));
		Schema<?> response = profileFieldDefinitionResponseSchema();
		components.addSchemas("ProfileFieldDefinitionResponse", response);
	}

	private static Schema<?> requestOption() {
		return new ObjectSchema()
				.addProperty("id", nullableUuidSchema())
				.addProperty("label", new StringSchema().minLength(1).maxLength(200))
				.addProperty("displayOrder", new IntegerSchema().format("int32").minimum(java.math.BigDecimal.ZERO))
				.addProperty("active", new BooleanSchema())
				.required(List.of("label", "displayOrder", "active"));
	}

	private static Schema<?> responseOption(boolean active) {
		ObjectSchema schema = new ObjectSchema();
		schema.addProperty("id", uuidSchema());
		schema.addProperty("label", new StringSchema());
		schema.addProperty("displayOrder", new IntegerSchema().format("int32"));
		if (active) {
			schema.addProperty("active", new BooleanSchema());
		}
		schema.addProperty("version", new IntegerSchema().format("int64"));
		List<String> required = new java.util.ArrayList<>(List.of("id", "label", "displayOrder"));
		if (active) {
			required.add("active");
		}
		required.add("version");
		return schema.required(required);
	}

	private static Schema<?> ownerDefinitionSchema() {
		return definitionSchema(false)
				.addProperty("hidden", new BooleanSchema())
				.addProperty("options", array(ref("OwnerProfileDefinitionOption")))
				.required(List.of("id", "stableKey", "label", "helpText", "displaySection", "displayOrder", "origin",
						"systemFieldShape", "customFieldType", "userHideable", "hidden", "version", "options"));
	}

	private static Schema<?> adminDefinitionSchema() {
		return definitionSchema(true)
				.addProperty("hiddenFromDirectory", new BooleanSchema())
				.addProperty("options", array(ref("ProfileFieldDefinitionResponseOption")))
				.required(List.of("id", "stableKey", "label", "helpText", "displaySection", "displayOrder", "origin",
						"systemFieldShape", "customFieldType", "active", "userHideable", "hiddenFromDirectory", "version", "options"));
	}

	private static ObjectSchema definitionSchema(boolean active) {
		ObjectSchema schema = new ObjectSchema();
		schema.addProperty("id", uuidSchema());
		schema.addProperty("stableKey", new StringSchema());
		schema.addProperty("label", new StringSchema());
		schema.addProperty("helpText", nullableStringSchema());
		schema.addProperty("displaySection", new StringSchema());
		schema.addProperty("displayOrder", new IntegerSchema().format("int32"));
		schema.addProperty("origin", enumSchema(PROFILE_FIELD_ORIGINS));
		schema.addProperty("systemFieldShape", nullableEnumSchema(SYSTEM_FIELD_SHAPES));
		schema.addProperty("customFieldType", nullableEnumSchema(CUSTOM_FIELD_TYPES));
		if (active) {
			schema.addProperty("active", new BooleanSchema());
		}
		schema.addProperty("userHideable", new BooleanSchema());
		schema.addProperty("version", new IntegerSchema().format("int64"));
		return schema;
	}

	private static Schema<?> profileFieldDefinitionResponseSchema() {
		ObjectSchema schema = definitionSchema(true);
		schema.addProperty("keyLocked", new BooleanSchema());
		schema.addProperty("typeLocked", new BooleanSchema());
		schema.addProperty("hideabilityLocked", new BooleanSchema());
		schema.addProperty("deletionLocked", new BooleanSchema());
		schema.addProperty("etag", new StringSchema());
		schema.addProperty("options", array(ref("ProfileFieldDefinitionResponseOption")));
		return schema.required(List.of("id", "stableKey", "origin", "systemFieldShape", "customFieldType", "label",
				"helpText", "displaySection", "displayOrder", "active", "userHideable", "keyLocked", "typeLocked",
				"hideabilityLocked", "deletionLocked", "version", "etag", "options"));
	}

	private static void registerProfileResponseSchemas(Components components) {
		components.addSchemas("ProfileStandardLink", profileStandardLinkSchema());
		components.addSchemas("ProfileStandardValues", profileStandardValuesSchema());
		components.addSchemas("AdminProfileDocument", adminProfileDocumentSchema());
		components.addSchemas("ProfileDocumentResponse", profileDocumentResponseSchema());
		components.addSchemas("OwnerProfileResponse", ownerProfileResponseSchema());
		components.addSchemas("AdminPersonProfileResponse", adminPersonProfileResponseSchema());
		components.addSchemas("DirectoryPersonSummary", directoryPersonSummarySchema());
		components.addSchemas("DirectoryRelationshipPage", directoryRelationshipPageSchema());
		components.addSchemas("DirectoryListResponse", directoryListResponseSchema());
		components.addSchemas("DirectoryPersonDetail", directoryPersonDetailSchema());

	}

	private static Schema<?> profileStandardLinkSchema() {
		return new ObjectSchema().addProperty("id", uuidSchema())
				.addProperty("type", enumSchema(List.of("SLACK", "TEAMS", "LINKEDIN", "INTERNAL", "OTHER")))
				.addProperty("label", new StringSchema()).addProperty("url", new StringSchema())
				.required(List.of("id", "type", "label", "url"));
	}

	private static Schema<?> profileStandardValuesSchema() {
		return new ObjectSchema()
				.addProperty("preferredName", nullableStringSchema())
				.addProperty("pronouns", nullableStringSchema())
				.addProperty("location", nullableStringSchema())
				.addProperty("timeZone", nullableStringSchema())
				.addProperty("phone", nullableStringSchema())
				.addProperty("workingPattern", nullableStringSchema())
				.addProperty("responsibilities", nullableStringSchema())
				.addProperty("skills", array(new StringSchema()))
				.addProperty("expertise", array(new StringSchema()))
				.addProperty("links", array(ref("ProfileStandardLink")))
				.required(List.of("preferredName", "pronouns", "location", "timeZone", "phone", "workingPattern",
						"responsibilities", "skills", "expertise", "links"));
	}

	private static Schema<?> profileDocumentResponseSchema() {
		return new ObjectSchema()
				.addProperty("standard", ref("ProfileStandardValues"))
				.addProperty("customValues", array(ref("CustomProfileValue")))
				.addProperty("definitions", array(ref("OwnerProfileDefinition")))
				.addProperty("hiddenDefinitionIds", array(uuidSchema()))
				.addProperty("version", new IntegerSchema().format("int64"))
				.addProperty("userVersion", new IntegerSchema().format("int64"))
				.addProperty("positionVersion", nullableIntegerSchema("int64"))
				.addProperty("photoUrl", nullableStringSchema())
				.required(List.of("standard", "customValues", "definitions", "hiddenDefinitionIds", "version",
						"userVersion", "positionVersion", "photoUrl"));
	}

	private static Schema<?> adminProfileDocumentSchema() {
		return new ObjectSchema()
				.addProperty("standard", ref("ProfileStandardValues"))
				.addProperty("customValues", array(ref("CustomProfileValue")))
				.addProperty("definitions", array(ref("AdminProfileDefinition")))
				.addProperty("hiddenDefinitionIds", array(uuidSchema()))
				.addProperty("version", new IntegerSchema().format("int64"))
				.addProperty("photoUrl", nullableStringSchema())
				.required(List.of("standard", "customValues", "definitions", "hiddenDefinitionIds", "version", "photoUrl"));
	}

	private static Schema<?> ownerProfileResponseSchema() {
		return new ObjectSchema()
				.addProperty("id", uuidSchema()).addProperty("fullName", new StringSchema())
				.addProperty("email", new StringSchema()).addProperty("positionId", nullableUuidSchema())
				.addProperty("managerPositionId", nullableUuidSchema()).addProperty("teamId", nullableUuidSchema())
				.addProperty("jobRoleId", nullableUuidSchema())
				.addProperty("roles", array(enumSchema(List.of("USER", "ADMIN"))))
				.addProperty("supplierName", nullableStringSchema())
				.addProperty("profile", ref("ProfileDocumentResponse"))
				.required(List.of("id", "fullName", "email", "positionId", "managerPositionId", "teamId", "jobRoleId",
						"roles", "supplierName", "profile"));
	}

	private static Schema<?> adminPersonProfileResponseSchema() {
		return new ObjectSchema()
				.addProperty("id", uuidSchema()).addProperty("fullName", new StringSchema())
				.addProperty("email", new StringSchema()).addProperty("supplierName", nullableStringSchema())
				.addProperty("positionId", nullableUuidSchema()).addProperty("managerPositionId", nullableUuidSchema())
				.addProperty("teamId", nullableUuidSchema()).addProperty("jobRoleId", nullableUuidSchema())
				.addProperty("userVersion", new IntegerSchema().format("int64"))
				.addProperty("positionVersion", nullableIntegerSchema("int64"))
				.addProperty("profile", ref("AdminProfileDocument"))
				.required(List.of("id", "fullName", "email", "supplierName", "positionId", "managerPositionId",
						"teamId", "jobRoleId", "userVersion", "positionVersion", "profile"));
	}

	private static Schema<?> directoryPersonSummarySchema() {
		return new ObjectSchema()
				.addProperty("personId", uuidSchema()).addProperty("positionId", uuidSchema())
				.addProperty("fullName", new StringSchema()).addProperty("friendlyName", new StringSchema())
				.addProperty("jobRole", new StringSchema()).addProperty("team", nullableStringSchema())
				.addProperty("snippet", nullableStringSchema()).addProperty("photoUrl", new StringSchema())
				.required(List.of("personId", "positionId", "fullName", "friendlyName", "jobRole", "team", "snippet"));
	}

	private static Schema<?> directoryRelationshipPageSchema() {
		return new ObjectSchema().addProperty("items", array(ref("DirectoryPersonSummary")))
				.addProperty("total", new IntegerSchema().format("int64").minimum(java.math.BigDecimal.ZERO))
				.required(List.of("items", "total"));
	}

	private static Schema<?> directoryListResponseSchema() {
		return new ObjectSchema().addProperty("people", array(ref("DirectoryPersonSummary")))
				.addProperty("page", new IntegerSchema().format("int32"))
				.addProperty("size", new IntegerSchema().format("int32"))
				.addProperty("totalElements", new IntegerSchema().format("int64"))
				.addProperty("totalPages", new IntegerSchema().format("int64"))
				.required(List.of("people", "page", "size", "totalElements", "totalPages"));
	}

	private static Schema<?> directoryPersonDetailSchema() {
		return new ObjectSchema().addProperty("summary", ref("DirectoryPersonSummary"))
				.addProperty("fields", array(ref("DirectoryFieldValue")))
				.addProperty("managerChain", ref("DirectoryRelationshipPage"))
				.addProperty("directReports", ref("DirectoryRelationshipPage"))
				.addProperty("peers", ref("DirectoryRelationshipPage"))
				.required(List.of("summary", "fields", "managerChain", "directReports", "peers"));
	}

	private static void removeShadowedProfileSchemas(Components components) {
		Set<String> shadowed = Set.of("BooleanValue", "CalendarDate", "Choice", "DateValue", "Decimal", "Definition",
				"Email", "HttpsUrl", "Links", "LongText", "MultiSelect", "Option", "Phone", "Profile",
				"ShortText", "SingleSelect", "Tags", "Text", "Url");
		components.getSchemas().keySet().removeIf(shadowed::contains);
	}

	private static ObjectSchema typedObject(String type) {
		ObjectSchema schema = new ObjectSchema();
		schema.addProperty("definitionId", uuidSchema());
		schema.addProperty("type", new StringSchema()._enum(List.of(type)));
		return schema;
	}

	private static ObjectSchema typedDirectoryObject(String type) {
		ObjectSchema schema = typedObject(type);
		schema.addProperty("stableKey", new StringSchema());
		schema.addProperty("label", new StringSchema());
		return schema;
	}

	private static Schema<?> discriminatedRefs(String property, String prefix, LinkedHashMap<String, String> mapping) {
		List<Schema<?>> variants = new java.util.ArrayList<>();
		LinkedHashMap<String, String> references = new LinkedHashMap<>();
		mapping.forEach((value, suffix) -> {
			variants.add(ref(prefix + suffix));
			references.put(value, "#/components/schemas/" + prefix + suffix);
		});
		@SuppressWarnings({"rawtypes", "unchecked"})
		List<Schema> rawVariants = (List) variants;
		return new Schema<>().oneOf(rawVariants)
				.discriminator(new Discriminator().propertyName(property).mapping(references));
	}

	private static Schema<?> discriminated(String property, List<Schema<?>> variants) {
		@SuppressWarnings({"rawtypes", "unchecked"})
		List<Schema> rawVariants = (List) variants;
		return new Schema<>().oneOf(rawVariants).discriminator(new Discriminator().propertyName(property));
	}

	private static Schema<?> uuidSchema() {
		return new StringSchema().format("uuid");
	}

	private static Schema<?> nullableUuidSchema() {
		StringSchema schema = new StringSchema();
		schema.setFormat("uuid");
		schema.setTypes(nullableTypes("string"));
		return schema;
	}

	private static Schema<?> nullableStringSchema() {
		StringSchema schema = new StringSchema();
		schema.setTypes(nullableTypes("string"));
		return schema;
	}

	private static Schema<?> nullableIntegerSchema(String format) {
		IntegerSchema schema = new IntegerSchema();
		schema.setFormat(format);
		schema.setTypes(nullableTypes("integer"));
		return schema;
	}

	private static Set<String> nullableTypes(String valueType) {
		return new LinkedHashSet<>(List.of(valueType, "null"));
	}

	private static Schema<?> enumSchema(List<String> values) {
		return new StringSchema()._enum(values);
	}

	private static Schema<?> nullableEnumSchema(List<String> values) {
		StringSchema schema = new StringSchema();
		schema.setTypes(nullableTypes("string"));
		schema.setEnum(new java.util.ArrayList<>(values));
		schema.addEnumItemObject(null);
		return schema;
	}

	private static Schema<?> binarySchema() {
		return new StringSchema().format("binary");
	}

	private static Schema<?> array(Schema<?> items) {
		return new ArraySchema().items(items);
	}

	private static void importError(Operation operation, String prefix, String... statuses) {
		for (String status : statuses) {
			operation.getResponses().addApiResponse(status,
					jsonResponse("Import protocol failure", prefix + "ImportApiError"));
		}
	}

	private static void normalizeTransportSchemas(Schema<?> schema) {
		if (schema == null) {
			return;
		}
		// Java UUID and imported position IDs accept all hexadecimal version/variant bits.
		// Preserve explicitly narrower patterns, including lowercase idempotency keys.
		if ("uuid".equals(schema.getFormat()) && schema.getPattern() == null) {
			schema.setPattern(CanonicalUuid.SYNTAX_PATTERN);
		}
		// A Java Set is an implementation detail; transport parsing does not audit uniqueness.
		schema.setUniqueItems(null);
		if (schema.getTypes() != null && schema.getTypes().contains("null")) {
			if (schema.get$ref() != null) {
				// Swagger 2.2 emits a nullable reference as {$ref: ..., type: "null"}.
				// In JSON Schema that intersection accepts no values; express the union.
				Schema<?> value = new Schema<>().$ref(schema.get$ref());
				Schema<?> nullValue = new Schema<>().types(Set.of("null"));
				schema.set$ref(null);
				schema.setTypes(null);
				schema.setAnyOf(List.of(value, nullValue));
			}
			if (schema.getEnum() != null && !schema.getEnum().contains(null)) {
				schema.addEnumItemObject(null);
			}
		}
		if (schema.getProperties() != null) {
			schema.getProperties().values().forEach(BrowserOpenApiConfiguration::normalizeTransportSchemas);
		}
		if (schema.getItems() != null) {
			normalizeTransportSchemas(schema.getItems());
		}
		if (schema.getAnyOf() != null) {
			schema.getAnyOf().forEach(BrowserOpenApiConfiguration::normalizeTransportSchemas);
		}
		if (schema.getOneOf() != null) {
			schema.getOneOf().forEach(BrowserOpenApiConfiguration::normalizeTransportSchemas);
		}
		if (schema.getAllOf() != null) {
			schema.getAllOf().forEach(BrowserOpenApiConfiguration::normalizeTransportSchemas);
		}
	}

	private static void apiError(Operation operation, String... statuses) {
		for (String status : statuses) {
			operation.getResponses().addApiResponse(status, new ApiResponse().$ref("#/components/responses/ApiError"));
		}
	}

	private static ApiResponse jsonResponse(String description, String schema) {
		return new ApiResponse().description(description).content(new Content()
				.addMediaType("application/json", new MediaType().schema(ref(schema))));
	}

	private static Schema<?> ref(String name) {
		return new Schema<>().$ref("#/components/schemas/" + name);
	}

	private static void registerImport(Components components, String prefix, Class<?> draft,
			Class<?> preview, Class<?> issue) {
		Type workflow = ResolvableType.forClassWithGenerics(ImportWorkflowResponse.class, draft, preview).getType();
		register(components, workflow, prefix + "ImportWorkflowResponse");
		Type error = ResolvableType.forClassWithGenerics(ImportApiError.class,
				ResolvableType.forClassWithGenerics(List.class, issue),
				ResolvableType.forClass(draft), ResolvableType.forClass(preview)).getType();
		register(components, error, prefix + "ImportApiError");
		// The error resolver also sees the parameterised workflow; point it at its public component name.
		components.getSchemas().get(prefix + "ImportApiError").addProperty("workflow",
				ref(prefix + "ImportWorkflowResponse"));
	}

	private static void register(Components components, Type type, String name) {
		var resolved = ModelConverters.getInstance(true)
				.resolveAsResolvedSchema(new AnnotatedType(type).name(name).resolveAsRef(true));
		resolved.referencedSchemas.forEach(components::addSchemas);
	}
}
