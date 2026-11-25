package com.jm.simpleorgchart.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
class TeamRepositoryTests extends PostgresIntegrationTest {

	@Autowired
	private TeamRepository repository;

	@Autowired
	private UserRepository userRepository;
	@Autowired
	private PositionRepository positionRepository;
	@Autowired
	private JobRoleRepository jobRoleRepository;

	@Autowired
	private EntityManager entityManager;

	@Test
	void persistsRestoresAndUpdatesTeamDetails() {
		Team team = repository.saveAndFlush(Team.create(" Engineering ", "#12ABef"));
		UUID id = team.getId();
		entityManager.clear();

		Team restored = repository.findById(id).orElseThrow();
		assertThat(restored.getId().version()).isEqualTo(7);
		assertThat(restored.getName()).isEqualTo("Engineering");
		assertThat(restored.getColour()).isEqualTo("#12abef");

		restored.updateDetails(" Core Engineering ", "#ABCDEF");
		repository.flush();
		entityManager.clear();

		Team updated = repository.findById(id).orElseThrow();
		assertThat(updated.getName()).isEqualTo("Core Engineering");
		assertThat(updated.getColour()).isEqualTo("#abcdef");
	}

	@Test
	void listsTeamsInIdentifierOrder() {
		repository.saveAllAndFlush(List.of(
				Team.create("First", "#ffffff"),
				Team.create("Second", "#ffffff"),
				Team.create("Third", "#ffffff")));

		List<UUID> ids = repository.findAllByOrderByIdAsc().stream().map(Team::getId).toList();

		assertThat(ids).isSortedAccordingTo(Comparator.naturalOrder());
	}

	@Test
	void listsTeamsWithDirectAssignmentCountsIncludingZero() {
		Team assigned = repository.saveAndFlush(Team.create("Assigned", "#ffffff"));
		Team empty = repository.saveAndFlush(Team.create("Empty", "#ffffff"));
		JobRole role = jobRoleRepository.saveAndFlush(JobRole.create("Member"));
		Position firstPosition = positionRepository.saveAndFlush(Position.create(null, assigned.getId(), role));
		Position secondPosition = positionRepository.saveAndFlush(Position.create(null, assigned.getId(), role));
		userRepository.saveAllAndFlush(List.of(
				assignedUser("First User", "first@example.com", firstPosition.getId()),
				assignedUser("Second User", "second@example.com", secondPosition.getId())));
		entityManager.clear();

		List<TeamRepository.TeamSizeProjection> result = repository.findAllWithTeamSize();

		assertThat(result).extracting(item -> item.getTeam().getId())
				.containsExactlyElementsOf(List.of(assigned.getId(), empty.getId()).stream().sorted().toList());
		assertThat(result).filteredOn(item -> item.getTeam().getId().equals(assigned.getId()))
				.extracting(TeamRepository.TeamSizeProjection::getTeamSize)
				.containsExactly(2L);
		assertThat(result).filteredOn(item -> item.getTeam().getId().equals(empty.getId()))
				.extracting(TeamRepository.TeamSizeProjection::getTeamSize)
				.containsExactly(0L);
	}

	@Test
	void searchesNamesCaseInsensitivelyInDeterministicOrder() {
		repository.saveAllAndFlush(List.of(
				Team.create("Platform", "#ffffff"),
				Team.create("Alpha Platform", "#ffffff"),
				Team.create("Operations", "#ffffff"),
				Team.create("People", "#ffffff")));

		assertThat(repository.searchByName(TeamSearchQuery.of("PLA").escapedLikeValue()))
				.extracting(Team::getName)
				.containsExactly("Alpha Platform", "Platform");
	}

	@Test
	void preservesTrailingWhitespaceAndTreatsLikeControlsAsLiteralSearchText() {
		repository.saveAllAndFlush(List.of(
				Team.create("Team 100%", "#ffffff"),
				Team.create("Under_score", "#ffffff"),
				Team.create("Bang! Team", "#ffffff"),
				Team.create("Li Wei", "#ffffff"),
				Team.create("Lime", "#ffffff")));

		assertThat(repository.searchByName(TeamSearchQuery.of("100%").escapedLikeValue()))
				.extracting(Team::getName).containsExactly("Team 100%");
		assertThat(repository.searchByName(TeamSearchQuery.of("r_s").escapedLikeValue()))
				.extracting(Team::getName).containsExactly("Under_score");
		assertThat(repository.searchByName(TeamSearchQuery.of("ng!").escapedLikeValue()))
				.extracting(Team::getName).containsExactly("Bang! Team");
		assertThat(repository.searchByName(TeamSearchQuery.of("Li ").escapedLikeValue()))
				.extracting(Team::getName).containsExactly("Li Wei");
	}

	@Test
	void returnsNoNameMatches() {
		repository.saveAndFlush(Team.create("Platform", "#ffffff"));

		assertThat(repository.searchByName(TeamSearchQuery.of("Nobody").escapedLikeValue())).isEmpty();
	}

	@Test
	void databaseRejectsCaseInsensitiveDuplicateName() {
		repository.saveAndFlush(Team.create("Engineering", "#ffffff"));

		assertThatThrownBy(() -> repository.saveAndFlush(Team.create("ENGINEERING", "#ffffff")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	private static User assignedUser(String name, String email, UUID positionId) {
		User user = User.provision(name, EmailAddress.of(email), Set.of(UserRole.USER));
		user.assignPosition(positionId);
		return user;
	}
}
