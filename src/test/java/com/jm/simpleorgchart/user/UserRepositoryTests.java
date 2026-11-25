package com.jm.simpleorgchart.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.team.Team;
import com.jm.simpleorgchart.team.TeamRepository;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
class UserRepositoryTests extends PostgresIntegrationTest {

	@Autowired UserRepository users;
	@Autowired PositionRepository positions;
	@Autowired JobRoleRepository roles;
	@Autowired TeamRepository teams;
	@Autowired EntityManager entityManager;

	@Test
	void persistsAndFindsOccupancyByPosition() {
		JobRole role = roles.saveAndFlush(JobRole.create("Engineer " + UUID.randomUUID()));
		Position position = positions.saveAndFlush(Position.create(null, null, role));
		User user = users.saveAndFlush(User.create(
				"Person", EmailAddress.of("person@example.com"), position.getId(), Set.of(UserRole.USER)));
		entityManager.clear();

		assertThat(users.findByPositionId(position.getId())).map(User::getId).contains(user.getId());
		assertThat(users.findById(user.getId()).orElseThrow().getPositionId()).isEqualTo(position.getId());
	}

	@Test
	void provisionedUserMayRemainPositionless() {
		User user = users.saveAndFlush(User.provision(
				"Person", EmailAddress.of("provisioned@example.com"), Set.of(UserRole.USER)));

		assertThat(users.findById(user.getId()).orElseThrow().getPositionId()).isNull();
	}

	@Test
	void pagesPositionedAndProvisionedUsersAndReportsExactTotals() {
		JobRole role = role("Engineer");
		for (int index = 0; index < 26; index++) {
			Position position = positions.save(Position.create(null, null, role));
			users.save(User.create(
					"Person %02d".formatted(index),
					EmailAddress.of("person%02d@example.com".formatted(index)),
					position.getId(), Set.of(UserRole.USER)));
		}
		users.save(User.provision(
				"Provisioned 26", EmailAddress.of("provisioned@example.com"), Set.of(UserRole.USER)));
		users.flush();

		UserListPage page = users.findPage(query(1, "fullName", "asc", null, null, null));

		assertThat(page.users()).extracting(User::getFullName)
				.containsExactly("Person 25", "Provisioned 26");
		assertThat(page.page()).isEqualTo(1);
		assertThat(page.size()).isEqualTo(25);
		assertThat(page.totalElements()).isEqualTo(27);
		assertThat(page.totalPages()).isEqualTo(2);
	}

	@Test
	void filtersAndSortsByTeamAndJobRoleOwnedByPositions() {
		Team alphaTeam = teams.saveAndFlush(Team.create("Alpha Team", "#111111"));
		Team zuluTeam = teams.saveAndFlush(Team.create("Zulu Team", "#222222"));
		JobRole alphaRole = role("Alpha Role");
		JobRole zuluRole = role("Zulu Role");
		User alpha = positionedUser("Alpha Person", "alpha@example.com", zuluTeam, zuluRole);
		User beta = positionedUser("Beta Person", "beta@example.com", alphaTeam, alphaRole);
		User provisioned = users.saveAndFlush(User.provision(
				"Provisioned Person", EmailAddress.of("provisioned@example.com"), Set.of(UserRole.USER)));

		assertThat(users.findPage(query(0, "team", "asc", null, null, null)).users())
				.extracting(User::getId)
				.containsExactly(beta.getId(), alpha.getId(), provisioned.getId());
		assertThat(users.findPage(query(0, "jobRole", "desc", null, null, null)).users())
				.extracting(User::getId)
				.containsExactly(alpha.getId(), beta.getId(), provisioned.getId());
		assertThat(users.findPage(query(0, "fullName", "asc", "team", "ALPHA", null)).users())
				.extracting(User::getId)
				.containsExactly(beta.getId());
		assertThat(users.findPage(query(0, "fullName", "asc", "jobRole", "zulu", null)).users())
				.extracting(User::getId)
				.containsExactly(alpha.getId());
		assertThat(users.findPage(query(0, "fullName", "asc", null, null, "without-team")).users())
				.extracting(User::getId)
				.containsExactly(provisioned.getId());
	}

	private User positionedUser(String name, String email, Team team, JobRole role) {
		Position position = positions.saveAndFlush(Position.create(null, team.getId(), role));
		return users.saveAndFlush(User.create(name, EmailAddress.of(email), position.getId(), Set.of(UserRole.USER)));
	}

	private JobRole role(String name) {
		return roles.saveAndFlush(JobRole.create(name + " " + UUID.randomUUID()));
	}

	private static UserListQuery query(
			int page,
			String sort,
			String direction,
			String searchField,
			String value,
			String healthFilter) {
		return UserListQuery.of(page, 25, sort, direction, searchField, value, healthFilter);
	}
}
