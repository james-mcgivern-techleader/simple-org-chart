package com.jm.simpleorgchart.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Comparator;
import java.util.List;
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

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
class TeamRepositoryTests extends PostgresIntegrationTest {

	@Autowired
	private TeamRepository repository;

	@Autowired
	private EntityManager entityManager;

	@Test
	void persistsRestoresAndRenamesTeam() {
		Team team = repository.saveAndFlush(Team.create("Engineering"));
		UUID id = team.getId();
		entityManager.clear();

		Team restored = repository.findById(id).orElseThrow();
		assertThat(restored.getId().version()).isEqualTo(7);
		assertThat(restored.getName()).isEqualTo("Engineering");

		restored.rename("Core Engineering");
		repository.flush();
		entityManager.clear();

		assertThat(repository.findById(id).orElseThrow().getName()).isEqualTo("Core Engineering");
	}

	@Test
	void listsTeamsInIdentifierOrder() {
		repository.saveAllAndFlush(List.of(
				Team.create("First"),
				Team.create("Second"),
				Team.create("Third")));

		List<UUID> ids = repository.findAllByOrderByIdAsc().stream().map(Team::getId).toList();

		assertThat(ids).isSortedAccordingTo(Comparator.naturalOrder());
	}

	@Test
	void databaseRejectsCaseInsensitiveDuplicateName() {
		repository.saveAndFlush(Team.create("Engineering"));

		assertThatThrownBy(() -> repository.saveAndFlush(Team.create("ENGINEERING")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}
}
