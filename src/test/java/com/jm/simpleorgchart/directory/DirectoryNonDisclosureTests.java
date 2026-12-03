package com.jm.simpleorgchart.directory;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.orgchart.image.GraphvizRenderer;
import com.jm.simpleorgchart.orgimport.OrganisationDocumentV1;
import com.jm.simpleorgchart.personprofile.PersonFieldVisibility;
import com.jm.simpleorgchart.personprofile.PersonFieldVisibilityRepository;
import com.jm.simpleorgchart.personprofile.PersonProfileService;
import com.jm.simpleorgchart.personprofile.StandardProfileCommand;
import com.jm.simpleorgchart.position.PositionCommand;
import com.jm.simpleorgchart.position.PositionService;
import com.jm.simpleorgchart.profilefield.SystemProfileField;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserCommand;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserService;
import com.jm.simpleorgchart.userimport.UserImportField;
import com.jm.simpleorgchart.userimport.UserImportMappings;

import tools.jackson.databind.json.JsonMapper;

/** Release matrix for boundaries that must never inherit Directory profile enrichment. */
@com.jm.simpleorgchart.ConfiguredApplicationTest
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@Sql(statements = {
		"DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role",
		"DELETE FROM profile_field_option", "DELETE FROM profile_field_definition WHERE origin='CUSTOM'"
})
class DirectoryNonDisclosureTests extends PostgresIntegrationTest {
	private static final String HIDDEN = "release-hidden-profile-marker";
	private static final String HIDDEN_CUSTOM = "release-hidden-custom-marker";
	private static final byte[] PHOTO = "release-hidden-photo-bytes".getBytes(StandardCharsets.UTF_8);

	@Autowired MockMvc mvc;
	@Autowired UserService users;
	@Autowired PositionService positions;
	@Autowired JobRoleService roles;
	@Autowired TeamService teams;
	@Autowired PersonProfileService profiles;
	@Autowired PersonFieldVisibilityRepository visibility;
	@Autowired DirectorySearchRefreshService searchRefresh;
	@Autowired PlatformTransactionManager transactions;
	@Autowired JdbcTemplate jdbc;
	@Autowired JsonMapper json;
	@MockitoBean GraphvizRenderer renderer;
	private User admin;
	private User reader;
	private User subject;
	private UUID team;
	private UUID role;

	@BeforeEach
	void fixture() throws Exception {
		role = roles.create(administrator(), "Release engineer").getId();
		team = teams.create(administrator(), "Release platform", "#123456").getId();
		admin = person("Release Administrator", "release-admin@example.test", Set.of(UserRole.USER, UserRole.ADMIN), role);
		reader = person("Release Reader", "release-reader@example.test", Set.of(UserRole.USER), role);
		subject = person("Release Subject", "release-subject@example.test", Set.of(UserRole.USER), role);
		profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), subject.getId(), new StandardProfileCommand(HIDDEN, HIDDEN, HIDDEN, "Europe/London",
				"+44 20 7000 0000", HIDDEN, HIDDEN, List.of(HIDDEN), List.of(HIDDEN), List.of()),
				Set.of(SystemProfileField.PREFERRED_NAME.id(), SystemProfileField.PRONOUNS.id(),
						SystemProfileField.LOCATION.id(), SystemProfileField.TIME_ZONE.id(),
						SystemProfileField.PHONE.id(), SystemProfileField.WORKING_PATTERN.id(),
						SystemProfileField.RESPONSIBILITIES.id(), SystemProfileField.SKILLS.id(),
						SystemProfileField.EXPERTISE.id()), 0);
		jdbc.update("INSERT INTO profile_field_definition(id,stable_key,origin,custom_field_type,label,display_section,display_order,"
				+ "active,user_hideable,key_locked,type_locked,hideability_locked,deletion_locked) "
				+ "VALUES (md5('release-hidden-def')::uuid,'releaseHidden','CUSTOM','SHORT_TEXT','Release hidden field','PROFILE',900,"
				+ "true,true,true,true,false,false)");
		jdbc.update("INSERT INTO person_custom_field_value(id,person_id,definition_id,custom_value_type,short_text_value) "
				+ "VALUES (md5('release-hidden-value')::uuid,?,md5('release-hidden-def')::uuid,'SHORT_TEXT',?)",
				subject.getId(), HIDDEN_CUSTOM);
		visibility.saveAndFlush(PersonFieldVisibility.hidden(subject.getId(),
				jdbc.queryForObject("SELECT md5('release-hidden-def')::uuid", UUID.class)));
		visibility.saveAndFlush(PersonFieldVisibility.hidden(subject.getId(), SystemProfileField.PHOTO.id()));
		jdbc.update("INSERT INTO person_photo(person_id,image_bytes,digest) VALUES (?,?,?)", subject.getId(), PHOTO,
				HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(PHOTO)));
		new TransactionTemplate(transactions).executeWithoutResult(status -> searchRefresh.refreshPerson(subject.getId()));
		when(renderer.render(any())).thenAnswer(call -> ("<svg xmlns=\"http://www.w3.org/2000/svg\"><text>"
				+ new String((byte[]) call.getArgument(0), StandardCharsets.UTF_8)
				+ "</text></svg>").getBytes(StandardCharsets.UTF_8));
	}

	@Test
	void ordinaryBrowserMatrixNeverReturnsHiddenValuesRolesPhotosOrHeaders(CapturedOutput output) throws Exception {
		Set<String> ordinary = Set.of(
				"/api/csrf", "/api/session", "/api/profile", "/api/profile/photo",
				"/api/directory/people", "/api/directory/people/{personId}",
				"/api/directory/people/{personId}/direct-reports",
				"/api/directory/people/{personId}/peers", "/api/directory/people/{personId}/photo",
				"/api/job-roles", "/api/job-roles/{id}", "/api/teams", "/api/teams/search", "/api/teams/{id}",
				"/api/organisation-health", "/api/org-chart", "/api/org-chart/default",
				"/api/org-chart/focused-user/{userId}", "/api/org-chart/focused-position/{positionId}",
				"/api/org-chart/focused-team/{teamId}", "/api/org-chart/positions/{positionId}/reports",
				"/api/org-chart/image.svg", "/api/position-options");
		var browserGetPaths = new LinkedHashSet<String>();
		json.readTree(Files.readString(Path.of("openapi/browser-api.json"))).path("paths").properties()
				.forEach(entry -> {
					if (entry.getValue().has("get")) browserGetPaths.add(entry.getKey());
				});
		assertThat(browserGetPaths).containsAll(ordinary);
		for (String pattern : browserGetPaths) {
			String route = materialize(pattern);
			if (ordinary.contains(pattern)) {
				ResultActions result = read(reader, get(route));
				if (pattern.endsWith("/photo")) result.andExpect(status().isNotFound());
				else result.andExpect(status().isOk());
				assertNoSentinels(result);
				if (!Set.of("/api/session", "/api/profile").contains(pattern)) assertNoAdminFields(result);
			} else {
				assertSafe(read(reader, get(route)).andExpect(status().isForbidden()));
			}
		}
		assertSafe(read(reader, get("/api/directory/people").param("query", HIDDEN))
				.andExpect(status().isOk()));
		assertSafe(read(reader, get("/api/directory/people").param("query", HIDDEN_CUSTOM))
				.andExpect(status().isOk()));
		assertSafe(read(reader, get("/api/directory/people").param("query", HIDDEN.repeat(30)))
				.andExpect(status().isBadRequest()));
		assertThat(output.getAll()).doesNotContain(HIDDEN, HIDDEN_CUSTOM, new String(PHOTO, StandardCharsets.UTF_8));
	}

	@Test
	void administratorPeopleRetainsSentinelsButPortableAndMcpContractsRemainUnenriched() throws Exception {
		String complete = read(admin, get("/api/users/" + subject.getId() + "/profile"))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(complete).contains(HIDDEN, HIDDEN_CUSTOM, SystemProfileField.PHOTO.id().toString());
		assertThat(read(admin, get("/api/users").param("query", HIDDEN_CUSTOM)).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString()).contains(subject.getId().toString());
		byte[] photo = read(admin, get("/api/users/" + subject.getId() + "/profile/photo"))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		assertThat(photo).containsExactly(PHOTO);

		String export = read(admin, get("/api/organisation-export")).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		assertThat(export).doesNotContain(HIDDEN, HIDDEN_CUSTOM, "hiddenDefinitionIds", "customValues",
				"profileField", "photoUrl", java.util.Base64.getEncoder().encodeToString(PHOTO));
		assertThat(Arrays.stream(OrganisationDocumentV1.class.getRecordComponents()).map(component -> component.getName()))
				.containsExactly("orgVersion", "teams", "jobRoles", "positions", "people");
		assertThat(UserImportField.values()).containsExactly(UserImportField.FULL_NAME, UserImportField.EMAIL,
				UserImportField.MANAGER_EMAIL, UserImportField.TEAM_NAME, UserImportField.JOB_ROLE_NAME,
				UserImportField.SUPPLIER_NAME, UserImportField.IS_ADMIN);
		assertThat(Arrays.stream(UserImportMappings.class.getRecordComponents()).map(component -> component.getName()))
				.containsExactly("fullNameTemplate", "emailTemplate", "jobRoleNameTemplate", "managerEmailTemplate",
						"teamNameTemplate", "supplierNameTemplate", "isAdminColumn", "fixedIsAdmin");

		Class<?> schemas = Class.forName("com.jm.simpleorgchart.mcp.McpToolSchemas");
		Set<String> schemaVariants = new LinkedHashSet<>();
		for (var method : schemas.getDeclaredMethods()) {
			if (!Modifier.isStatic(method.getModifiers()) || Modifier.isPrivate(method.getModifiers())
					|| !Map.class.isAssignableFrom(method.getReturnType())) continue;
			assertThat(method.getParameterTypes()).as(method.getName())
					.allMatch(parameter -> parameter == boolean.class);
			method.setAccessible(true);
			for (Object[] arguments : booleanArguments(method)) {
				schemaVariants.add(method.getName() + "(" + String.join(", ",
						Arrays.stream(arguments).map(String::valueOf).toList()) + ")");
				String schema = json.writeValueAsString(method.invoke(null, arguments)).toLowerCase();
				assertThat(schema).as(method.getName()).doesNotContain("preferredname", "pronouns", "location",
						"timezone", "phone", "workingpattern", "responsibilities", "skills", "expertise",
						"links", "photo", "profile", "visibility", "hiddendefinition", "customvalue");
			}
		}
		assertThat(schemaVariants).containsExactlyInAnyOrder("searchInput()", "exactPersonInput(false)",
				"exactPersonInput(true)", "personReferenceInput(false)", "personReferenceInput(true)",
				"teamReferenceInput(false)", "teamReferenceInput(true)", "pageInput()", "personOutput()",
				"peoplePageOutput()", "jobRolesPageOutput()", "chainOutput()", "teamSizeOutput()");
	}

	private static List<Object[]> booleanArguments(Method method) {
		List<Object[]> variants = new java.util.ArrayList<>();
		int combinations = 1 << method.getParameterCount();
		for (int mask = 0; mask < combinations; mask++) {
			Object[] arguments = new Object[method.getParameterCount()];
			for (int parameter = 0; parameter < arguments.length; parameter++) {
				arguments[parameter] = (mask & (1 << parameter)) != 0;
			}
			variants.add(arguments);
		}
		return variants;
	}

	private User person(String name, String email, Set<UserRole> membership, UUID role) {
		UUID position = positions.create(administrator(), new PositionCommand(null, team, role)).getId();
		return users.create(administrator(), new UserCommand(name, email, position, null, membership));
	}

	private ResultActions read(User actor, MockHttpServletRequestBuilder request) throws Exception {
		Instant now = Instant.parse("2026-11-30T12:00:00Z");
		var token = new OidcIdToken("token", now, now.plusSeconds(300),
				Map.of("iss", "https://issuer.example.test", "sub", actor.getId().toString()));
		return mvc.perform(request.with(oidcLogin().oidcUser(new LocalOidcUser(actor.getId(),
				new DefaultOidcUser(Set.of(), token)))));
	}

	private String materialize(String pattern) {
		if (pattern.equals("/api/teams/search")) return pattern + "?query=Release";
		if (pattern.equals("/api/history/compare")) return pattern + "?from=2026-12-01T00:00:00Z&to=2026-12-02T00:00:00Z";
		String route = pattern.replace("{personId}", subject.getId().toString())
				.replace("{positionId}", subject.getPositionId().toString())
				.replace("{teamId}", team.toString()).replace("{userId}", subject.getId().toString())
				.replace("{draftId}", "00000000-0000-0000-0000-000000000001")
				.replace("{previewId}", "00000000-0000-0000-0000-000000000002")
				.replace("{receiptId}", "00000000-0000-0000-0000-000000000003")
				.replace("{changeSetId}", "00000000-0000-0000-0000-000000000004");
		if (!route.contains("{id}")) return route;
		UUID id = pattern.startsWith("/api/job-roles/") ? role
				: pattern.startsWith("/api/teams/") ? team
				: pattern.startsWith("/api/positions/") ? subject.getPositionId() : subject.getId();
		return route.replace("{id}", id.toString());
	}

	private static void assertSafe(ResultActions result) throws Exception {
		assertNoSentinels(result);
		assertNoAdminFields(result);
	}

	private static void assertNoSentinels(ResultActions result) throws Exception {
		String body = result.andReturn().getResponse().getContentAsString();
		String headers = result.andReturn().getResponse().getHeaderNames().stream()
				.map(name -> name + ":" + result.andReturn().getResponse().getHeader(name)).toList().toString();
		assertThat(body).doesNotContain(HIDDEN, HIDDEN_CUSTOM, new String(PHOTO, StandardCharsets.UTF_8));
		assertThat(headers).doesNotContain(HIDDEN, HIDDEN_CUSTOM, new String(PHOTO, StandardCharsets.UTF_8));
	}

	private static void assertNoAdminFields(ResultActions result) throws Exception {
		assertThat(result.andReturn().getResponse().getContentAsString())
				.doesNotContain("\"roles\"", "hiddenDefinitionIds", "customValues");
	}
}
