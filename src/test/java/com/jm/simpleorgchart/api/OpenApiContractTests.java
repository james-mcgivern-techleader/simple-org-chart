package com.jm.simpleorgchart.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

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
			"/api/csrf",
			"/api/job-roles",
			"/api/job-roles/{id}",
			"/api/teams",
			"/api/teams/search",
			"/api/teams/{id}",
			"/api/positions",
			"/api/positions/{id}",
			"/api/positions/{id}/occupant",
			"/api/users",
			"/api/users/search",
			"/api/users/{id}",
			"/api/profile",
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
