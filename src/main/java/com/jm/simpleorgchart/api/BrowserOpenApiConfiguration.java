package com.jm.simpleorgchart.api;

import java.lang.reflect.Type;
import java.math.BigInteger;
import java.util.LinkedHashMap;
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
import io.swagger.v3.oas.models.media.Discriminator;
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
			case "getProfile", "getAdminPersonProfile" -> responseEtag(operation, "200");
			case "replaceProfile", "replaceAdminPersonProfile" -> {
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

	private static void describePhotoRead(Operation operation) {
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
		components.addSchemas("CustomProfileValue", customProfileValueSchema());
		components.addSchemas("DirectoryFieldValue", directoryFieldValueSchema());
	}

	private static Schema<?> customValueRequestSchema() {
		return discriminated("type", List.of(
				customValueRequest("SHORT_TEXT", new StringSchema()), customValueRequest("LONG_TEXT", new StringSchema()),
				customValueRequest("DECIMAL", new StringSchema().pattern(DECIMAL_PATTERN)),
				customValueRequest("BOOLEAN", new Schema<>().type("boolean")),
				customValueRequest("DATE", new StringSchema().format("date")), customValueRequest("HTTPS_URL", new StringSchema().format("uri")),
				customValueRequest("EMAIL", new StringSchema().format("email")), customValueRequest("PHONE", new StringSchema()),
				selectRequest("SINGLE_SELECT", "optionId", uuidSchema()),
				selectRequest("MULTI_SELECT", "optionIds", array(uuidSchema()))));
	}

	private static Schema<?> customProfileValueSchema() {
		return discriminated("type", List.of(
				customProfileValue("SHORT_TEXT", new StringSchema()), customProfileValue("LONG_TEXT", new StringSchema()),
				customProfileValue("DECIMAL", new StringSchema().pattern(DECIMAL_PATTERN)),
				customProfileValue("BOOLEAN", new Schema<>().type("boolean")),
				customProfileValue("DATE", new StringSchema().format("date")), customProfileValue("HTTPS_URL", new StringSchema().format("uri")),
				customProfileValue("EMAIL", new StringSchema().format("email")), customProfileValue("PHONE", new StringSchema()),
				selectValue("SINGLE_SELECT", "optionId", uuidSchema()),
				selectValue("MULTI_SELECT", "optionIds", array(uuidSchema()))));
	}

	private static Schema<?> customValueRequest(String type, Schema<?> value) {
		return typedObject(type).addProperty("value", value).required(List.of("definitionId", "type", "value"));
	}

	private static Schema<?> selectRequest(String type, String name, Schema<?> value) {
		return typedObject(type).addProperty(name, value).required(List.of("definitionId", "type", name));
	}

	private static Schema<?> customProfileValue(String type, Schema<?> value) {
		return typedObject(type).addProperty("value", value).required(List.of("definitionId", "type", "value"));
	}

	private static Schema<?> selectValue(String type, String name, Schema<?> value) {
		return typedObject(type).addProperty(name, value).required(List.of("definitionId", "type", name));
	}

	private static Schema<?> directoryFieldValueSchema() {
		Schema<?> choice = new ObjectSchema().addProperty("id", uuidSchema()).addProperty("label", new StringSchema())
				.required(List.of("id", "label"));
		Schema<?> link = new ObjectSchema().addProperty("id", uuidSchema()).addProperty("type", new StringSchema())
				.addProperty("label", new StringSchema()).addProperty("url", new StringSchema().format("uri"))
				.required(List.of("id", "type", "label", "url"));
		return discriminated("type", List.of(
				directoryValue("text", new StringSchema()), directoryValues("tags", array(new StringSchema())),
				directoryValues("links", array(link)), directoryValue("decimal", new StringSchema().pattern(DECIMAL_PATTERN)),
				directoryValue("boolean", new Schema<>().type("boolean")), directoryValue("date", new StringSchema().format("date")),
				directoryValue("url", new StringSchema().format("uri")), directoryValue("email", new StringSchema().format("email")),
				directoryValue("phone", new StringSchema()), directoryValue("singleSelect", choice),
				directoryValues("multiSelect", array(choice))));
	}

	private static Schema<?> directoryValue(String type, Schema<?> value) {
		return typedDirectoryObject(type).addProperty("value", value).required(List.of("definitionId", "stableKey", "label", "type", "value"));
	}

	private static Schema<?> directoryValues(String type, Schema<?> values) {
		return typedDirectoryObject(type).addProperty("values", values).required(List.of("definitionId", "stableKey", "label", "type", "values"));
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

	private static Schema<?> discriminated(String property, List<Schema<?>> variants) {
		@SuppressWarnings({"rawtypes", "unchecked"})
		List<Schema> rawVariants = (List) variants;
		return new Schema<>().oneOf(rawVariants).discriminator(new Discriminator().propertyName(property));
	}

	private static Schema<?> uuidSchema() {
		return new StringSchema().format("uuid");
	}

	private static Schema<?> binarySchema() {
		return new StringSchema().format("binary");
	}

	private static Schema<?> array(Schema<?> items) {
		return new Schema<>().type("array").items(items);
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
