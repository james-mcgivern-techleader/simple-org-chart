package com.jm.simpleorgchart.directory;

import static com.jm.simpleorgchart.history.HistoryTestContexts.administrator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.jdbc.Sql;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.personprofile.PersonProfileService;
import com.jm.simpleorgchart.personprofile.StandardProfileCommand;
import com.jm.simpleorgchart.personprofile.CustomProfileValueCommand;
import com.jm.simpleorgchart.personprofile.CustomProfileValueService;
import com.jm.simpleorgchart.position.PositionCommand;
import com.jm.simpleorgchart.position.PositionService;
import com.jm.simpleorgchart.profilefield.CustomFieldDefinitionCommand;
import com.jm.simpleorgchart.profilefield.CustomFieldDefinitionService;
import com.jm.simpleorgchart.profilefield.CustomFieldType;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinition;
import com.jm.simpleorgchart.profilefield.ProfileFieldOptionRepository;
import com.jm.simpleorgchart.profilefield.SystemProfileField;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserCommand;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserService;

@com.jm.simpleorgchart.ConfiguredApplicationTest
@SpringBootTest
@Sql(statements = {
		"DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role" })
class DirectoryRepositoryComponentTests extends PostgresIntegrationTest {
	@Autowired DirectoryService directory;
	@Autowired UserService users;
	@Autowired PositionService positions;
	@Autowired TeamService teams;
	@Autowired JobRoleService roles;
	@Autowired PersonProfileService profiles;
	@Autowired com.jm.simpleorgchart.auth.AuthenticatedUserService provisioning;
	@Autowired CustomFieldDefinitionService definitions;
	@Autowired CustomProfileValueService customValues;
	@Autowired ProfileFieldOptionRepository options;

	@Test
	void searchIncludesOnlyPositionedDirectoryPeopleAndUsesFriendlyNameFallbackWithoutHiddenMarkers() {
		UUID role = roles.create(administrator(), "Engineer").getId();
		UUID team = teams.create(administrator(), "Platform", "#ffffff").getId();
		User employee = person("Employee", "employee@example.test", null, team, role, Set.of(UserRole.USER));
		User contractor = person("Contractor", "contractor@example.test", null, team, role, Set.of(UserRole.USER), "Acme");
		User administrator = person("Administrator", "admin@example.test", null, team, role, Set.of(UserRole.USER, UserRole.ADMIN));
		User hidden = person("Hidden", "hidden@example.test", null, team, role, Set.of(UserRole.USER));
		profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), employee.getId(), standard("Em"), Set.of(), 0);
		profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), hidden.getId(), standard(null), Set.of(SystemProfileField.EMAIL.id()), 0);
		var provisioned = provisioning.provision(new com.jm.simpleorgchart.auth.OidcIdentity(
				"https://issuer.example.test", "directory-provisioned", "provisioned@example.test", true, "Provisioned", null, null));

		var page = directory.search(new DirectoryPageRequest("", 0, 25));
		assertThat(page.items()).extracting(DirectoryPersonSummary::personId)
				.containsExactlyInAnyOrder(employee.getId(), contractor.getId(), administrator.getId(), hidden.getId())
				.doesNotContain(provisioned.getId());
		assertThat(directory.get(employee.getId()).orElseThrow().friendlyName()).isEqualTo("Em");
		var hiddenDetail = directory.get(hidden.getId()).orElseThrow();
		assertThat(hiddenDetail.fields()).extracting(DirectoryFieldValue::stableKey).doesNotContain("email");
	}

	@Test
	void relationshipsStopAtVacanciesAndOnlyExposeOccupiedImmediateReportsAndSameTeamPeers() {
		UUID role = roles.create(administrator(), "Engineer").getId();
		UUID team = teams.create(administrator(), "Platform", "#ffffff").getId();
		UUID root = positions.create(administrator(), new PositionCommand(null, team, role)).getId();
		UUID vacancy = positions.create(administrator(), new PositionCommand(root, team, role)).getId();
		UUID child = positions.create(administrator(), new PositionCommand(vacancy, team, role)).getId();
		UUID occupiedReport = positions.create(administrator(), new PositionCommand(child, team, role)).getId();
		UUID emptyReport = positions.create(administrator(), new PositionCommand(child, team, role)).getId();
		User rootUser = users.create(administrator(), new UserCommand("Root", "root@example.test", root, Set.of(UserRole.USER)));
		User childUser = users.create(administrator(), new UserCommand("Child", "child@example.test", child, Set.of(UserRole.USER)));
		User reportUser = users.create(administrator(), new UserCommand("Report", "report@example.test", occupiedReport, Set.of(UserRole.USER)));
		assertThat(emptyReport).isNotNull();

		var detail = directory.get(childUser.getId()).orElseThrow();
		assertThat(detail.managerChain().items()).isEmpty();
		assertThat(directory.directReports(childUser.getId(), new DirectoryPageRequest("", 0, 25)).items())
				.extracting(DirectoryPersonSummary::personId).containsExactly(reportUser.getId());
		assertThat(directory.peers(childUser.getId(), new DirectoryPageRequest("", 0, 25)).items())
				.extracting(DirectoryPersonSummary::personId).containsExactly(reportUser.getId(), rootUser.getId());
	}

	@Test
	void hiddenPreferredNameFallsBackToFullNameOnEverySummarySurface() {
		UUID role = roles.create(administrator(), "Engineer").getId();
		UUID team = teams.create(administrator(), "Platform", "#ffffff").getId();
		User manager = person("Manager", "manager@example.test", null, team, role, Set.of(UserRole.USER));
		User hidden = person("Hidden Full", "hidden@example.test", manager.getPositionId(), team, role, Set.of(UserRole.USER));
		User peer = person("Peer", "peer@example.test", manager.getPositionId(), team, role, Set.of(UserRole.USER));
		profiles.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), hidden.getId(), standard("Secret Friendly"), Set.of(SystemProfileField.PREFERRED_NAME.id()), 0);

		assertThat(directory.search(new DirectoryPageRequest("Hidden", 0, 25)).items().getFirst().friendlyName()).isEqualTo("Hidden Full");
		assertThat(directory.get(hidden.getId()).orElseThrow().friendlyName()).isEqualTo("Hidden Full");
		assertThat(directory.directReports(manager.getId(), new DirectoryPageRequest("", 0, 25)).items())
				.filteredOn(summary -> summary.personId().equals(hidden.getId())).extracting(DirectoryPersonSummary::friendlyName)
				.containsExactly("Hidden Full");
		assertThat(directory.peers(peer.getId(), new DirectoryPageRequest("", 0, 25)).items())
				.filteredOn(summary -> summary.personId().equals(hidden.getId())).extracting(DirectoryPersonSummary::friendlyName)
				.containsExactly("Hidden Full");
	}

	@Test
	void relationshipReadsRequireAnEligibleSelectedSubjectAndDetailPreviewsOnlyTenManagers() {
		UUID role = roles.create(administrator(), "Engineer").getId();
		UUID team = teams.create(administrator(), "Platform", "#ffffff").getId();
		UUID ineligiblePosition = positions.create(administrator(), new PositionCommand(null, team, role)).getId();
		User provisioned = provisioning.provision(new com.jm.simpleorgchart.auth.OidcIdentity(
				"https://issuer.example.test", "ineligible-subject", "ineligible@example.test", true, "Ineligible", null, null));
		users.assignPosition(administrator(), provisioned.getId(), ineligiblePosition);
		person("Visible report", "visible-report@example.test", ineligiblePosition, team, role, Set.of(UserRole.USER));
		assertThat(directory.directReports(provisioned.getId(), new DirectoryPageRequest("", 0, 25)).items()).isEmpty();
		assertThat(directory.peers(provisioned.getId(), new DirectoryPageRequest("", 0, 25)).items()).isEmpty();

		UUID manager = null;
		for (int index = 0; index < 12; index++) {
			User next = person("Manager " + index, "manager" + index + "@example.test", manager, team, role, Set.of(UserRole.USER));
			manager = next.getPositionId();
		}
		User leaf = person("Leaf", "leaf@example.test", manager, team, role, Set.of(UserRole.USER));
		var detail = directory.get(leaf.getId()).orElseThrow();
		assertThat(detail.managerCount()).isEqualTo(12);
		assertThat(detail.managerChain().items()).hasSize(10);
	}

	@Test
	void detailEmitsEveryActiveTypedCustomValueButOmitsEmptyInactiveAndArchivedSelections() {
		UUID role = roles.create(administrator(), "Engineer").getId();
		UUID team = teams.create(administrator(), "Platform", "#ffffff").getId();
		User person = person("Typed", "typed@example.test", null, team, role, Set.of(UserRole.USER));
		ProfileFieldDefinition shortText = definition("customShort", CustomFieldType.SHORT_TEXT, List.of());
		ProfileFieldDefinition longText = definition("customLong", CustomFieldType.LONG_TEXT, List.of());
		ProfileFieldDefinition decimal = definition("customDecimal", CustomFieldType.DECIMAL, List.of());
		ProfileFieldDefinition bool = definition("customBoolean", CustomFieldType.BOOLEAN, List.of());
		ProfileFieldDefinition date = definition("customDate", CustomFieldType.DATE, List.of());
		ProfileFieldDefinition url = definition("customUrl", CustomFieldType.HTTPS_URL, List.of());
		ProfileFieldDefinition email = definition("customEmail", CustomFieldType.EMAIL, List.of());
		ProfileFieldDefinition phone = definition("customPhone", CustomFieldType.PHONE, List.of());
		ProfileFieldDefinition single = definition("customSingle", CustomFieldType.SINGLE_SELECT, List.of(new CustomFieldDefinitionCommand.Option(null, "One", 0, true)));
		ProfileFieldDefinition multi = definition("customMulti", CustomFieldType.MULTI_SELECT, List.of(new CustomFieldDefinitionCommand.Option(null, "Many", 0, true)));
		ProfileFieldDefinition archived = definition("customArchived", CustomFieldType.SINGLE_SELECT, List.of(new CustomFieldDefinitionCommand.Option(null, "Old", 0, true)));
		ProfileFieldDefinition empty = definition("customEmpty", CustomFieldType.SHORT_TEXT, List.of());
		ProfileFieldDefinition inactive = definition("customInactive", CustomFieldType.SHORT_TEXT, List.of());
		UUID singleOption = options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(single.getId()).getFirst().getId();
		UUID multiOption = options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(multi.getId()).getFirst().getId();
		UUID archivedOption = options.findAllByDefinition_IdOrderByDisplayOrderAscIdAsc(archived.getId()).getFirst().getId();
		customValues.replaceAllValues(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), person.getId(), List.of(
				new CustomProfileValueCommand.ShortText(shortText.getId(), "Short"), new CustomProfileValueCommand.LongText(longText.getId(), "Long"),
				new CustomProfileValueCommand.Decimal(decimal.getId(), "12.50"), new CustomProfileValueCommand.BooleanValue(bool.getId(), false),
				new CustomProfileValueCommand.CalendarDate(date.getId(), java.time.LocalDate.of(2026, 1, 2)), new CustomProfileValueCommand.HttpsUrl(url.getId(), "https://example.test"),
				new CustomProfileValueCommand.Email(email.getId(), "custom@example.test"), new CustomProfileValueCommand.Phone(phone.getId(), "+44 20 7946 0018"),
				new CustomProfileValueCommand.SingleSelect(single.getId(), singleOption), new CustomProfileValueCommand.MultiSelect(multi.getId(), List.of(multiOption)),
				new CustomProfileValueCommand.SingleSelect(archived.getId(), archivedOption), new CustomProfileValueCommand.ShortText(inactive.getId(), "Retired")));
		definitions.deactivate(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), inactive.getId(), inactive.getVersion());
		definitions.replace(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), archived.getId(), new CustomFieldDefinitionCommand("customArchived", CustomFieldType.SINGLE_SELECT, "Field customArchived", null,
				"CUSTOM", 0, true, true, List.of(new CustomFieldDefinitionCommand.Option(archivedOption, "Old", 0, false))), archived.getVersion());

		var fields = directory.get(person.getId()).orElseThrow().fields();
		assertThat(fields).extracting(DirectoryFieldValue::stableKey).contains("customShort", "customLong", "customDecimal", "customBoolean", "customDate", "customUrl", "customEmail", "customPhone", "customSingle", "customMulti")
				.doesNotContain("customEmpty", "customInactive", "customArchived");
		assertThat(fields).extracting(Object::getClass).contains(DirectoryFieldValue.Text.class, DirectoryFieldValue.Decimal.class,
				DirectoryFieldValue.BooleanValue.class, DirectoryFieldValue.DateValue.class, DirectoryFieldValue.Url.class,
				DirectoryFieldValue.Email.class, DirectoryFieldValue.Phone.class, DirectoryFieldValue.SingleSelect.class, DirectoryFieldValue.MultiSelect.class);
	}

	private User person(String name, String email, UUID manager, UUID team, UUID role, Set<UserRole> roles) {
		return person(name, email, manager, team, role, roles, null);
	}
	private User person(String name, String email, UUID manager, UUID team, UUID role, Set<UserRole> roles, String supplier) {
		UUID position = positions.create(administrator(), new PositionCommand(manager, team, role)).getId();
		return users.create(administrator(), new UserCommand(name, email, position, supplier, roles));
	}
	private static StandardProfileCommand standard(String preferredName) {
		return new StandardProfileCommand(preferredName, null, null, null, null, null, null, List.of(), List.of(), List.of());
	}
	private ProfileFieldDefinition definition(String key, CustomFieldType type, List<CustomFieldDefinitionCommand.Option> options) {
		return definitions.create(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), new CustomFieldDefinitionCommand(key, type, "Field " + key, null, "CUSTOM", 0, true, true, options));
	}
}
