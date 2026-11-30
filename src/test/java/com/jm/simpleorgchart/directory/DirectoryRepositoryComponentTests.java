package com.jm.simpleorgchart.directory;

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
import com.jm.simpleorgchart.position.PositionCommand;
import com.jm.simpleorgchart.position.PositionService;
import com.jm.simpleorgchart.profilefield.SystemProfileField;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserCommand;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserService;

@SpringBootTest
@Sql(statements = {
		"UPDATE application_setup SET owner_user_id=NULL, job_role_id=NULL, team_id=NULL, step='COMPLETE'",
		"DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role" })
class DirectoryRepositoryComponentTests extends PostgresIntegrationTest {
	@Autowired DirectoryService directory;
	@Autowired UserService users;
	@Autowired PositionService positions;
	@Autowired TeamService teams;
	@Autowired JobRoleService roles;
	@Autowired PersonProfileService profiles;
	@Autowired com.jm.simpleorgchart.auth.AuthenticatedUserService provisioning;

	@Test
	void searchIncludesOnlyPositionedDirectoryPeopleAndUsesFriendlyNameFallbackWithoutHiddenMarkers() {
		UUID role = roles.create("Engineer").getId();
		UUID team = teams.create("Platform", "#ffffff").getId();
		User employee = person("Employee", "employee@example.test", null, team, role, Set.of(UserRole.USER));
		User contractor = person("Contractor", "contractor@example.test", null, team, role, Set.of(UserRole.USER), "Acme");
		User administrator = person("Administrator", "admin@example.test", null, team, role, Set.of(UserRole.USER, UserRole.ADMIN));
		User hidden = person("Hidden", "hidden@example.test", null, team, role, Set.of(UserRole.USER));
		profiles.replaceStandard(employee.getId(), standard("Em"), Set.of(), 0);
		profiles.replaceStandard(hidden.getId(), standard(null), Set.of(SystemProfileField.EMAIL.id()), 0);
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
		UUID role = roles.create("Engineer").getId();
		UUID team = teams.create("Platform", "#ffffff").getId();
		UUID root = positions.create(new PositionCommand(null, team, role)).getId();
		UUID vacancy = positions.create(new PositionCommand(root, team, role)).getId();
		UUID child = positions.create(new PositionCommand(vacancy, team, role)).getId();
		UUID occupiedReport = positions.create(new PositionCommand(child, team, role)).getId();
		UUID emptyReport = positions.create(new PositionCommand(child, team, role)).getId();
		User rootUser = users.create(new UserCommand("Root", "root@example.test", root, Set.of(UserRole.USER)));
		User childUser = users.create(new UserCommand("Child", "child@example.test", child, Set.of(UserRole.USER)));
		User reportUser = users.create(new UserCommand("Report", "report@example.test", occupiedReport, Set.of(UserRole.USER)));
		assertThat(emptyReport).isNotNull();

		var detail = directory.get(childUser.getId()).orElseThrow();
		assertThat(detail.managerChain().items()).isEmpty();
		assertThat(directory.directReports(childUser.getId(), new DirectoryPageRequest("", 0, 25)).items())
				.extracting(DirectoryPersonSummary::personId).containsExactly(reportUser.getId());
		assertThat(directory.peers(childUser.getId(), new DirectoryPageRequest("", 0, 25)).items())
				.extracting(DirectoryPersonSummary::personId).containsExactly(reportUser.getId(), rootUser.getId());
	}

	private User person(String name, String email, UUID manager, UUID team, UUID role, Set<UserRole> roles) {
		return person(name, email, manager, team, role, roles, null);
	}
	private User person(String name, String email, UUID manager, UUID team, UUID role, Set<UserRole> roles, String supplier) {
		UUID position = positions.create(new PositionCommand(manager, team, role)).getId();
		return users.create(new UserCommand(name, email, position, supplier, roles));
	}
	private static StandardProfileCommand standard(String preferredName) {
		return new StandardProfileCommand(preferredName, null, null, null, null, null, null, List.of(), List.of(), List.of());
	}
}
