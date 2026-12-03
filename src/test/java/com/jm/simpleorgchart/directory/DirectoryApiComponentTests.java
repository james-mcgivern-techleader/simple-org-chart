package com.jm.simpleorgchart.directory;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.position.*;
import com.jm.simpleorgchart.personprofile.*;
import com.jm.simpleorgchart.profilefield.SystemProfileField;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.*;
import com.jm.simpleorgchart.orgchart.image.GraphvizRenderer;
import tools.jackson.databind.json.JsonMapper;

@com.jm.simpleorgchart.ConfiguredApplicationTest
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@Sql(statements = {"DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role"})
class DirectoryApiComponentTests extends PostgresIntegrationTest {
	@Autowired MockMvc mvc;
	@Autowired UserService users;
	@Autowired UserRepository userRepository;
	@Autowired PositionService positions;
	@Autowired JobRoleService roles;
	@Autowired TeamService teams;
	@Autowired PersonProfileService profiles;
	@Autowired com.jm.simpleorgchart.profilefield.CustomFieldDefinitionService definitions;
	@Autowired CustomProfileValueService customValues;
	@Autowired PersonFieldVisibilityRepository visibility;
	@Autowired DirectorySearchRefreshService refresh;
	@Autowired org.springframework.transaction.PlatformTransactionManager transactions;
	@Autowired JdbcTemplate jdbc;
	@Autowired JsonMapper json;
	@MockitoBean GraphvizRenderer renderer;
	User admin, reader, hidden;
	UUID team, engineer;

	@BeforeEach void fixture() {
		engineer = roles.create(administrator(), "Engineer").getId();
		team = teams.create(administrator(), "Platform", "#ffffff").getId();
		admin = person("Administrator", "administrator@example.test", "Visible Supplier", Set.of(UserRole.ADMIN, UserRole.USER), engineer);
		reader = person("Reader", "reader@example.test", null, Set.of(UserRole.USER), engineer);
		hidden = person("Same Name", "hidden-mail-marker@example.test", "HiddenSupplierMarker", Set.of(UserRole.USER), engineer);
		profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), hidden.getId(), new StandardProfileCommand("HiddenFriendlyMarker", null, null, null, null, null, null, List.of(), List.of(), List.of()),
			Set.of(SystemProfileField.EMAIL.id(), SystemProfileField.SUPPLIER_NAME.id(), SystemProfileField.PREFERRED_NAME.id()), 0);
		// The renderer is the only external boundary; preserve every input character in SVG text.
		when(renderer.render(any())).thenAnswer(call -> ("<svg xmlns=\"http://www.w3.org/2000/svg\"><text>"
			+ new String((byte[])call.getArgument(0), StandardCharsets.UTF_8).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
			+ "</text></svg>").getBytes(StandardCharsets.UTF_8));
	}

	@Test void directoryUsesSameExactSafeScopeForUserAndAdministrator() throws Exception {
		for (User actor : List.of(reader, admin)) {
			String body = read(actor, get("/api/directory/people/" + hidden.getId())).andExpect(status().isOk())
				.andExpect(jsonPath("$.summary.fullName").value("Same Name"))
				.andExpect(jsonPath("$.summary.friendlyName").value("Same Name"))
				.andExpect(jsonPath("$.summary.positionId").value(hidden.getPositionId().toString()))
				.andExpect(jsonPath("$.summary.*", hasSize(7)))
				.andExpect(jsonPath("$.fields", hasSize(3))).andReturn().getResponse().getContentAsString();
			assertSafe(body);
			assertThat(body).doesNotContain(SystemProfileField.EMAIL.id().toString(), SystemProfileField.SUPPLIER_NAME.id().toString(), SystemProfileField.PREFERRED_NAME.id().toString());
			read(actor, get("/api/directory/people").param("query", "HiddenSupplierMarker"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0)).andExpect(jsonPath("$.people", hasSize(0)));
		}
	}

	@Test void hiddenValuesNeverReachChartPickerErrorsOrLogs(CapturedOutput output) throws Exception {
		for (String route : List.of("/api/org-chart", "/api/directory/people", "/api/org-chart/default", "/api/org-chart/focused-user/" + hidden.getId(),
			"/api/org-chart/focused-position/" + hidden.getPositionId(), "/api/org-chart/focused-team/" + team,
			"/api/org-chart/positions/" + hidden.getPositionId() + "/reports", "/api/org-chart/image.svg", "/api/position-options")) {
			assertSafe(read(reader, get(route)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
		}
		for (String route : List.of("/api/users", "/api/users/" + hidden.getId(), "/api/users/search?query=HiddenSupplierMarker", "/api/positions", "/api/positions/" + hidden.getPositionId())) {
			assertSafe(read(reader, get(route)).andExpect(status().isForbidden()).andReturn().getResponse().getContentAsString());
		}
		String invalid = read(reader, get("/api/directory/people").param("query", "HiddenSupplierMarker".repeat(30)))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST")).andReturn().getResponse().getContentAsString();
		assertSafe(invalid);
		assertThat(output.getAll()).doesNotContain("hidden-mail-marker", "HiddenSupplierMarker", "HiddenFriendlyMarker");
	}

	@Test void administratorSearchUsesAdminDocumentAndRetainsCompleteUserData() throws Exception {
		read(admin, get("/api/users/" + hidden.getId())).andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value("hidden-mail-marker@example.test"))
			.andExpect(jsonPath("$.supplierName").value("HiddenSupplierMarker"))
			.andExpect(jsonPath("$.roles[0]").value("USER"));
		read(admin, get("/api/users/search").param("query", "HiddenFriendlyMarker"))
			.andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(hidden.getId().toString()));
		read(admin, get("/api/users").param("query", "HiddenFriendlyMarker"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
			.andExpect(jsonPath("$.users[0].id").value(hidden.getId().toString()));
	}

	@Test void hiddenCustomValuesMatchOnlyAdminAndInactiveValuesMatchNeitherScope() throws Exception {
		var command = new com.jm.simpleorgchart.profilefield.CustomFieldDefinitionCommand("taskSixCustom", com.jm.simpleorgchart.profilefield.CustomFieldType.SHORT_TEXT,
			"Custom marker label", null, "CUSTOM", 0, true, true, List.of());
		var definition = definitions.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), command);
		customValues.replaceAllValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), hidden.getId(), List.of(new CustomProfileValueCommand.ShortText(definition.getId(), "HiddenCustomMarker")));
		new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(tx -> {
			visibility.saveAndFlush(PersonFieldVisibility.hidden(hidden.getId(), definition.getId()));
			refresh.refreshPerson(hidden.getId());
		});
		for (String query : List.of("HiddenCustomMarker", "HiddenFriendlyMarker")) {
			read(admin, get("/api/users").param("query", query)).andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.users[0].id").value(hidden.getId().toString()));
			for (User actor : List.of(reader, admin)) {
				read(actor,get("/api/directory/people").param("query",query)).andExpect(status().isOk())
					.andExpect(jsonPath("$.totalElements").value(0)).andExpect(jsonPath("$.people",hasSize(0)));
				assertThat(read(actor,get("/api/directory/people/"+hidden.getId())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
					.doesNotContain("HiddenCustomMarker", "Custom marker label", definition.getId().toString());
			}
		}
		definitions.deactivate(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), definition.getId(), definition.getVersion());
		read(admin,get("/api/users").param("query","HiddenCustomMarker")).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
	}

	@Test void sameNamePickerHasStablePositionRoleAndTeamWithoutPersonalOptionals() throws Exception {
		UUID designer = roles.create(administrator(), "Designer").getId();
		User other = person("Same Name", "other-hidden-marker@example.test", null, Set.of(UserRole.USER), designer);
		profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), other.getId(), new StandardProfileCommand(null,null,null,null,null,null,null,List.of(),List.of(),List.of()), Set.of(SystemProfileField.EMAIL.id()), 0);
		var body = json.readTree(read(reader, get("/api/position-options")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
		Set<String> ids = new HashSet<>(); Set<String> roleNames = new HashSet<>();
		for (var row : body) {
			assertThat(row.size()).isEqualTo(4);
			if ("Same Name".equals(row.path("fullName").asText())) {
				ids.add(row.path("id").asText()); roleNames.add(row.path("jobRole").asText());
				assertThat(row.path("team").asText()).isEqualTo("Platform");
			}
		}
		assertThat(ids).containsExactlyInAnyOrder(hidden.getPositionId().toString(), other.getPositionId().toString());
		assertThat(roleNames).containsExactlyInAnyOrder("Engineer", "Designer");
		assertThat(body.toString()).doesNotContain("email", "roles", "onboarding", "version", "hidden", "supplier", "personId");
	}

	@Test void unavailablePeopleCannotBeEnumeratedThroughDetailOrRelationships() throws Exception {
		User positionless = userRepository.saveAndFlush(User.provision("Positionless", EmailAddress.of("positionless@example.test"), Set.of(UserRole.USER)));
		jdbc.update("UPDATE app_user SET onboarding_state='PROVISIONED' WHERE id=?", hidden.getId());
		for (String suffix : List.of("", "/direct-reports", "/peers")) {
			Set<String> bodies = new HashSet<>();
			for (UUID id : List.of(UUID.randomUUID(), hidden.getId(), positionless.getId())) {
				bodies.add(read(reader, get("/api/directory/people/" + id + suffix)).andExpect(status().isNotFound())
					.andExpect(jsonPath("$.code").value("DIRECTORY_PERSON_UNAVAILABLE")).andReturn().getResponse().getContentAsString());
			}
			assertThat(bodies).hasSize(1);
		}
	}

	@Test void pageAndQueryBoundsAndRelationshipPagingAreEnforced() throws Exception {
		for (String[] param : List.of(new String[]{"page","-1"}, new String[]{"page","2147483647"}, new String[]{"size","0"}, new String[]{"size","101"}, new String[]{"page","secret-marker"}, new String[]{"query","a b c d e f g h i"})) {
			read(reader, get("/api/directory/people").param(param[0],param[1])).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Directory request is invalid"));
		}
		for (String suffix : List.of("/direct-reports", "/peers")) {
			read(reader,get("/api/directory/people/" + reader.getId() + suffix).param("size","1"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.size").value(1));
		}
		read(reader,get("/api/directory/people/not-a-uuid")).andExpect(status().isBadRequest());
	}

	@Test void anonymousAndSetupIncompleteCannotReadEmployeeRoutes() throws Exception {
		for (String route : List.of("/api/directory/people", "/api/directory/people/" + hidden.getId(), "/api/directory/people/" + hidden.getId() + "/peers", "/api/directory/people/" + hidden.getId() + "/direct-reports", "/api/position-options")) {
			mvc.perform(get(route)).andExpect(status().isUnauthorized());
			jdbc.update("UPDATE application_setup SET owner_user_id=?,job_role_id=NULL,team_id=NULL,step='JOB_ROLE'", admin.getId());
			read(reader,get(route)).andExpect(status().isForbidden());
			read(admin,get(route)).andExpect(status().isForbidden());
			com.jm.simpleorgchart.ConfiguredApplicationTestSupport.resetBaseline(jdbc);
		}
	}

	private User person(String name,String email,String supplier,Set<UserRole> membership,UUID role) {
		UUID position = positions.create(administrator(), new PositionCommand(null,team,role)).getId();
		return users.create(administrator(), new UserCommand(name,email,position,supplier,membership));
	}
	private ResultActions read(User actor, MockHttpServletRequestBuilder request) throws Exception {
		Instant now=Instant.parse("2026-11-30T12:00:00Z");
		var token=new OidcIdToken("token",now,now.plusSeconds(300),Map.of("iss","https://issuer.example.test","sub",actor.getId().toString()));
		return mvc.perform(request.with(oidcLogin().oidcUser(new LocalOidcUser(actor.getId(),new DefaultOidcUser(Set.of(),token)))));
	}
	private static void assertSafe(String body) {
		assertThat(body).doesNotContain("hidden-mail-marker", "HiddenSupplierMarker", "HiddenFriendlyMarker", "\"roles\"", "onboarding", "version", "hiddenDefinition");
	}
}
