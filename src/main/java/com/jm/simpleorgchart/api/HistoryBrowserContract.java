package com.jm.simpleorgchart.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import com.jm.simpleorgchart.importworkflow.CanonicalUuid;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

/** Browser projections only. Persistence events, retained state and identity claims are not schemas. */
final class HistoryBrowserContract {
    private HistoryBrowserContract() { }

    static void describe(OpenAPI api) {
        var schemas = api.getComponents();
        // Replace Springdoc's inferred record shapes, including their now-unreferenced nested records.
        for (String name : List.of("Actor", "Change", "Event", "Item", "HistoryRangeReceiptResponse", "HistoryReferenceResponse", "HistoryValueResponse", "ImportHistorySummary")) schemas.getSchemas().remove(name);
        schemas.addSecuritySchemes("browserSession", new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.COOKIE).name("JSESSIONID").description("Authenticated browser session; history requires ADMIN."));
        schemas.addSchemas("HistoryActor", object("id", uuid(), "displayName", string()));
        schemas.addSchemas("HistoryReference", object("type", enumeration("person", "position", "team", "job-role", "profile-field", "option", "profile-link"),
                "id", uuid(),
                "displayName", string()));
        schemas.addSchemas("HistoryValue", object("values", array(string()), "references", array(ref("HistoryReference"))));
        schemas.addSchemas("HistoryChange", object("field", string(),
                "label", string(),
                "previous", ref("HistoryValue"),
                "current", ref("HistoryValue")));
        schemas.addSchemas("HistoryEvent", object("sequence", integer(), "eventType", enumeration(
                "person.created", "person.details-changed", "person.roles-changed", "person.position-changed", "person.onboarding-changed", "person.deleted",
                "position.created", "position.manager-changed", "position.team-changed", "position.job-role-changed", "position.deleted",
                "team.created", "team.details-changed", "team.deleted", "job-role.created", "job-role.renamed", "job-role.deleted",
                "profile.standard-replaced", "profile.custom-values-changed", "profile.field-visibility-changed",
                "profile-field.created", "profile-field.replaced", "profile-field.activation-changed", "profile-field.deleted",
                "profile-field.option-created", "profile-field.option-replaced", "profile-field.options-reordered", "profile-field.option-activation-changed", "profile-field.option-deleted",
                "profile.photo-added", "profile.photo-replaced", "profile.photo-deleted"), "proseVersion", version(), "subject", ref("HistoryReference"), "prose", string(), "changes", array(ref("HistoryChange"))));
        schemas.addSchemas("HistoryImportSummary", object("rowCount", integer(),
                "createdPeople", integer(),
                "reviewedReplacements", integer(),
                "createdTeams", integer(),
                "recolouredTeams", integer(),
                "createdJobRoles", integer(),
                "createdPositions", integer(),
                "updatedPositions", integer()));
        schemas.addSchemas("HistorySummary", object("id", uuid(),
                "revision", revision(),
                "committedAt", instant(),
                "actor", ref("HistoryActor"),
                "kind", enumeration("BASELINE", "ORDINARY", "UNDO", "REDO"), "source", enumeration("AUTHENTICATION", "ADMINISTRATOR_EDIT", "SELF_SERVICE_EDIT", "CSV_USER_IMPORT", "ORGANISATION_JSON_IMPORT", "UNDO", "REDO"),
                "proseVersion", version(), "prose", string(), "eventCount", integer(), "affectedSubjects", array(ref("HistoryReference")), "stackStatus", enumeration("BASELINE", "APPLIED", "UNDONE", "ABANDONED", "CONTROL"),
                "undoEligible", bool(), "redoEligible", bool(), "targetChangeSetId", nullable(uuid()), "importPreviewId", nullable(uuid()), "receiptId", nullable(uuid()),
                "importSummary", new Schema<>().anyOf(List.of(ref("HistoryImportSummary"), new Schema<>().types(Set.of("null"))))));
        schemas.addSchemas("HistoryHead", object("revision", revision(),
                "latestChangeSetId", uuid(),
                "activeChangeSetId", uuid(),
                "nextRedoChangeSetId", nullable(uuid()),
                "undoDepth", integer(),
                "redoDepth", integer(),
                "undoAvailable", bool(),
                "redoAvailable", bool(),
                "headToken", string().pattern("^revision-[0-9]+(?![\\s\\S])")));
        schemas.addSchemas("HistoryPage", object("items", array(ref("HistorySummary")).maxItems(200),
                "nextBeforeRevision", nullable(revision()),
                "head", ref("HistoryHead")));
        schemas.addSchemas("HistoryDetail", object("summary", ref("HistorySummary"),
                "events", array(ref("HistoryEvent")),
                "head", ref("HistoryHead")));
        schemas.addSchemas("HistoryControlRequest", object("expectedRevision", revision(),
                "targetChangeSetId", uuid()).additionalProperties(false));
        schemas.addSchemas("HistoryRangeRequest", object("expectedRevision", revision(),
                "targetChangeSetIds", array(uuid()).minItems(1).maxItems(100)).additionalProperties(false));
        schemas.addSchemas("HistoryControlResult", object("revision", revision(),
                "changeSetId", uuid(),
                "targetChangeSetId", uuid(),
                "kind", enumeration("UNDO", "REDO")));
        schemas.addSchemas("HistoryRangeItem", object("index", integer().maximum(BigDecimal.valueOf(99)),
                "targetChangeSetId", uuid(),
                "status", enumeration("UNSTARTED", "COMPLETED", "FAILED", "STALE"),
                "controlChangeSetId", nullable(uuid()), "resultingRevision", nullable(revision()), "failureCode", nullableEnumeration("HISTORY_CHANGED", "AUTHORIZATION_CHANGED", "UNSAFE_CHANGE", "HISTORY_UNAVAILABLE"), "failureMessage", nullable(string())));
        schemas.addSchemas("HistoryRangeReceipt", object("receiptId", uuid(),
                "operation", enumeration("UNDO", "REDO"),
                "expectedRevision", revision(),
                "createdAt", instant(),
                "status", enumeration("IN_PROGRESS", "COMPLETED", "FAILED", "STALE"),
                "completedCount", integer(),
                "failedCount", integer().maximum(BigDecimal.ONE),
                "unstartedCount", integer(),
                "items", array(ref("HistoryRangeItem")).minItems(1).maxItems(100),
                "head", ref("HistoryHead")));

        describeComparison(api);

        describe(api, "", "listHistory", "HistoryPage", null);
        describe(api, "/head", "getHistoryHead", "HistoryHead", null);
        describe(api, "/{changeSetId}", "getHistoryDetail", "HistoryDetail", null);
        describe(api, "/ranges/{receiptId}", "getHistoryRangeReceipt", "HistoryRangeReceipt", null);
        describe(api, "/undo", "undoHistory", "HistoryControlResult", "HistoryControlRequest");
        describe(api, "/redo", "redoHistory", "HistoryControlResult", "HistoryControlRequest");
        describe(api, "/undo-range", "undoHistoryRange", "HistoryRangeReceipt", "HistoryRangeRequest");
        describe(api, "/redo-range", "redoHistoryRange", "HistoryRangeReceipt", "HistoryRangeRequest");
        var page = api.getPaths().get("/api/history").getGet();
        page.setParameters(List.of(new Parameter().name("beforeRevision").in("query").schema(revision()),
                new Parameter().name("limit").in("query").schema(integer().minimum(BigDecimal.ONE).maximum(BigDecimal.valueOf(200))._default(50))));
    }

    private static void describeComparison(OpenAPI api) {
        var schemas=api.getComponents();
        for(String inferred:List.of("HistoryBoundariesResponse","HistoryCompareResponse","HistoricalOrgChartResponse","OrganisationHistoryDiff","Node","Person","Team","JobRole","Value"))schemas.getSchemas().remove(inferred);
        schemas.addSchemas("HistoryBoundary",object("requestedAt",instant(),"revision",revision(),"committedAt",instant()));
        schemas.addSchemas("HistoryBoundaries",object("baseline",ref("HistoryBoundary"),"latest",ref("HistoryBoundary")));
        schemas.addSchemas("HistoricalChartNode",object("id",uuid(),"managerPositionId",nullable(uuid()),"occupantId",nullable(uuid()),"teamId",nullable(uuid()),"jobRoleId",uuid(),"name",string(),"occupancy",enumeration("VACANT","OCCUPIED")));
        schemas.addSchemas("HistoricalChartPerson",object("id",uuid(),"fullName",string(),"email",string(),"supplierName",nullable(string()),"positionId",nullable(uuid())));
        schemas.addSchemas("HistoricalChartTeam",object("id",uuid(),"name",string(),"colour",string().pattern("^#[0-9a-f]{6}$")));
        schemas.addSchemas("HistoricalChartJobRole",object("id",uuid(),"name",string()));
        schemas.addSchemas("HistoricalOrgChart",object("rootIds",array(uuid()).maxItems(50000),"nodes",array(ref("HistoricalChartNode")).maxItems(50000),"people",array(ref("HistoricalChartPerson")).maxItems(50000),"teams",array(ref("HistoricalChartTeam")).maxItems(50000),"jobRoles",array(ref("HistoricalChartJobRole")).maxItems(50000)));
        schemas.addSchemas("HistoryDiffValue",object("type",enumeration(java.util.Arrays.stream(com.jm.simpleorgchart.history.compare.OrganisationHistoryDiff.ValueType.values()).map(Enum::name).toArray(String[]::new)),"values",array(string()),"references",array(ref("HistoryReference"))));
        schemas.addSchemas("HistoryDiffChange",object("id",string(),"subjectType",enumeration("person","position","team","job-role","profile-field","option","profile-link"),"subjectId",uuid(),"facetId",nullable(uuid()),
                "field",enumeration(java.util.Arrays.stream(com.jm.simpleorgchart.history.compare.OrganisationHistoryDiff.Field.values()).map(Enum::name).toArray(String[]::new)),"structural",bool(),"previousLabel",nullable(string()),"currentLabel",nullable(string()),"previousFacetLabel",nullable(string()),"currentFacetLabel",nullable(string()),"previous",ref("HistoryDiffValue"),"current",ref("HistoryDiffValue")));
        schemas.addSchemas("HistoryDiff",object("changes",array(ref("HistoryDiffChange")).maxItems(100000),"changedNodeIds",array(uuid()).maxItems(100000)));
        schemas.addSchemas("HistoryCompare",object("from",ref("HistoryBoundary"),"to",ref("HistoryBoundary"),"fromChart",ref("HistoricalOrgChart"),"toChart",ref("HistoricalOrgChart"),"diff",ref("HistoryDiff")));
        describe(api,"/boundaries","getHistoryBoundaries","HistoryBoundaries",null);
        describe(api,"/compare","compareHistory","HistoryCompare",null);
        var compare=api.getPaths().get("/api/history/compare").getGet();
        compare.setParameters(List.of(new Parameter().name("from").in("query").required(true).schema(instant().maxLength(35)),new Parameter().name("to").in("query").required(true).schema(instant().maxLength(35))));
        compare.getResponses().addApiResponse("422",response("Requested instant precedes Version 0 (HISTORY_BEFORE_BASELINE)","ApiError"));
        compare.getResponses().get("503").setDescription("HISTORY_INTEGRITY_ERROR, HISTORY_COMPARISON_LIMIT or HISTORY_UNAVAILABLE; no partial chart is returned.");
        compare.setDescription("Each offset-aware ISO instant resolves to the latest committed revision at or before it. Both sides share one database snapshot. Future instants resolve to the latest commit; reverse and equal dates are supported. Complete flat charts include roots and unassigned people. Rows are sorted by stable ID; relationship labels are historical. Maximum response: 16 MiB UTF-8; each state: 50,000 top-level entities (people, positions, teams, roles and field definitions); diff: 100,000 rows. Nested scan items (custom values, visibility, links, tags, options and multi-select memberships) have a separate default budget of 5,000,000 per state, configurable up to 10,000,000. Replay and elapsed-time limits also apply. Limits fail explicitly without partial results.");
    }

    private static void describe(OpenAPI api, String suffix, String id, String response, String request) {
        boolean mutation = request != null;
        var path = api.getPaths().get("/api/history" + suffix);
        Operation operation = mutation ? path.getPost() : path.getGet();
        operation.setOperationId(id);
        operation.setSecurity(List.of(new SecurityRequirement().addList("browserSession")));
        operation.addExtension("x-required-role", "ADMIN");
        operation.addExtension("x-csrf-required", mutation);
        operation.setResponses(new ApiResponses().addApiResponse("200", response("History result", response)));
        for (String code : List.of("400", "401", "403", "503")) operation.getResponses().addApiResponse(code, response("Request failed", "ApiError"));
        if (mutation || suffix.contains("{")) operation.getResponses().addApiResponse("404", response("History entry unavailable", "ApiError"));
        if (mutation) {
            operation.getResponses().addApiResponse("409", response("History changed or action is unsafe", "ApiError"));
            operation.setRequestBody(new RequestBody().required(true).content(json(request)));
            operation.addParametersItem(new Parameter().name("X-CSRF-TOKEN").in("header").required(true).schema(string())
                    .description("Use the header name and token returned by GET /api/csrf."));
        }
        if (operation.getParameters() != null) operation.getParameters().forEach(parameter -> {
            if ("path".equals(parameter.getIn())) parameter.setSchema(uuid());
            if ("Idempotency-Key".equals(parameter.getName())) parameter.setSchema(ref("ImportIdempotencyKey"));
        });
    }

    private static ApiResponse response(String description, String schema) {
        return new ApiResponse().description(description).content(json(schema)).addHeaderObject("Cache-Control", new Header().required(true).schema(enumeration("no-store")));
    }
    private static Content json(String name) { return new Content().addMediaType("application/json", new MediaType().schema(ref(name))); }
    private static Schema<?> ref(String name) { return new Schema<>().$ref("#/components/schemas/" + name); }
    private static Schema<?> string() { return new StringSchema(); }
    private static Schema<?> bool() { return new BooleanSchema(); }
    private static Schema<?> instant() { return new StringSchema().format("date-time"); }
    private static Schema<?> uuid() { return new StringSchema().format("uuid").pattern(CanonicalUuid.SYNTAX_PATTERN); }
    private static Schema<?> integer() { return new IntegerSchema().minimum(BigDecimal.ZERO); }
    private static Schema<?> revision() { return integer().format("int64"); }
    private static Schema<?> version() { return new IntegerSchema()._enum(List.of(1)); }
    private static ArraySchema array(Schema<?> item) { return new ArraySchema().items(item); }
    private static Schema<?> enumeration(String... values) { return new StringSchema()._enum(List.of(values)); }
    private static Schema<?> nullableEnumeration(String... values) {
        var schema = enumeration(values); var allowed = new java.util.ArrayList<String>(List.of(values)); allowed.add(null);
        @SuppressWarnings("unchecked") var strings = (Schema<String>) schema; strings.setEnum(allowed);
        return nullable(schema);
    }
    private static Schema<?> nullable(Schema<?> schema) { schema.setTypes(new java.util.LinkedHashSet<>(List.of("null",schema.getType()))); schema.setType(null); return schema; }
    private static Schema<?> object(Object... properties) {
        var schema = new ObjectSchema();
        for (int i = 0; i < properties.length; i += 2) { String name = (String) properties[i]; schema.addProperty(name, (Schema<?>) properties[i + 1]); schema.addRequiredItem(name); }
        return schema;
    }
}
