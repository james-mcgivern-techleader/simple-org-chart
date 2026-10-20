package com.jm.simpleorgchart.jobrole;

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
class JobRoleRepositoryTests extends PostgresIntegrationTest {

	@Autowired
	private JobRoleRepository repository;

	@Autowired
	private EntityManager entityManager;

	@Test
	void persistsRestoresAndRenamesJobRole() {
		JobRole role = repository.saveAndFlush(JobRole.create("Engineer"));
		UUID id = role.getId();
		entityManager.clear();

		JobRole restored = repository.findById(id).orElseThrow();
		assertThat(restored.getId().version()).isEqualTo(7);
		assertThat(restored.getName()).isEqualTo("Engineer");

		restored.updateDetails("Principal Engineer");
		repository.flush();
		entityManager.clear();

		assertThat(repository.findById(id).orElseThrow().getName()).isEqualTo("Principal Engineer");
	}

	@Test
	void listsJobRolesInIdentifierOrder() {
		repository.saveAllAndFlush(List.of(
				JobRole.create("Engineer"),
				JobRole.create("Designer"),
				JobRole.create("Product Manager")));

		List<UUID> ids = repository.findAllByOrderByIdAsc().stream().map(JobRole::getId).toList();

		assertThat(ids).isSortedAccordingTo(Comparator.naturalOrder());
	}

	@Test
	void databaseRejectsCaseInsensitiveDuplicateName() {
		repository.saveAndFlush(JobRole.create("Engineer"));

		assertThatThrownBy(() -> repository.saveAndFlush(JobRole.create("ENGINEER")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}
}
