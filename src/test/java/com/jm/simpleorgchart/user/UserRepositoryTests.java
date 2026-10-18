package com.jm.simpleorgchart.user;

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
import org.springframework.jdbc.core.simple.JdbcClient;

import com.jm.simpleorgchart.PostgresIntegrationTest;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
class UserRepositoryTests extends PostgresIntegrationTest {

	@Autowired
	private UserRepository repository;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private JdbcClient jdbcClient;

	@Test
	void persistsAndRestoresUserDomainValues() {
		UUID managerId = UUID.randomUUID();
		UUID teamId = UUID.randomUUID();
		User user = User.create(
				"Ada Lovelace",
				EmailAddress.of(" Ada.Lovelace@Example.COM "),
				managerId,
				teamId,
				"Principal Engineer",
				Set.of(UserRole.USER, UserRole.ADMIN));

		repository.saveAndFlush(user);
		entityManager.clear();
		User restored = repository.findById(user.getId()).orElseThrow();

		assertThat(restored.getId().version()).isEqualTo(7);
		assertThat(restored.getFullName()).isEqualTo("Ada Lovelace");
		assertThat(restored.getEmail()).isEqualTo(EmailAddress.of("ada.lovelace@example.com"));
		assertThat(restored.getEmail().value()).isEqualTo("ada.lovelace@example.com");
		assertThat(restored.getManagerId()).isEqualTo(managerId);
		assertThat(restored.getTeamId()).isEqualTo(teamId);
		assertThat(restored.getJobRole()).isEqualTo("Principal Engineer");
		assertThat(restored.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
		assertThat(jdbcClient.sql("SELECT role FROM app_user_role WHERE user_id = :id")
				.param("id", user.getId())
				.query(String.class)
				.list()).containsExactlyInAnyOrder("USER", "ADMIN");
	}

	@Test
	void preservesNullableRelationships() {
		User user = repository.saveAndFlush(user("grace@example.com"));
		entityManager.clear();

		User restored = repository.findById(user.getId()).orElseThrow();

		assertThat(restored.getManagerId()).isNull();
		assertThat(restored.getTeamId()).isNull();
		assertThat(restored.getJobRole()).isEqualTo("Engineer");
	}

	@Test
	void listsUsersInIdentifierOrder() {
		repository.saveAllAndFlush(List.of(
				user("first@example.com"),
				user("second@example.com"),
				user("third@example.com")));

		List<UUID> ids = repository.findAllByOrderByIdAsc().stream().map(User::getId).toList();

		assertThat(ids).isSortedAccordingTo(Comparator.naturalOrder());
	}

	@Test
	void replacesMutableDetailsWithoutChangingIdentifier() {
		User user = repository.saveAndFlush(user("before@example.com"));
		UUID id = user.getId();
		UUID managerId = UUID.randomUUID();
		UUID teamId = UUID.randomUUID();

		user.replaceDetails(
				"Updated Name",
				EmailAddress.of("after@example.com"),
				managerId,
				teamId,
				"Manager",
				Set.of(UserRole.USER, UserRole.ADMIN));
		repository.flush();
		entityManager.clear();
		User restored = repository.findById(id).orElseThrow();

		assertThat(restored.getId()).isEqualTo(id);
		assertThat(restored.getFullName()).isEqualTo("Updated Name");
		assertThat(restored.getEmail()).isEqualTo(EmailAddress.of("after@example.com"));
		assertThat(restored.getManagerId()).isEqualTo(managerId);
		assertThat(restored.getTeamId()).isEqualTo(teamId);
		assertThat(restored.getJobRole()).isEqualTo("Manager");
		assertThat(restored.getRoles()).containsExactlyInAnyOrder(UserRole.USER, UserRole.ADMIN);
	}

	@Test
	void databaseRejectsCaseInsensitiveDuplicateEmail() {
		repository.saveAndFlush(user("duplicate@example.com"));

		assertThatThrownBy(() -> repository.saveAndFlush(user(" DUPLICATE@EXAMPLE.COM ")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void cascadesRoleDeletion() {
		User user = repository.saveAndFlush(user("delete@example.com"));

		repository.deleteById(user.getId());
		repository.flush();

		assertThat(entityManager.createNativeQuery("SELECT COUNT(*) FROM app_user_role WHERE user_id = :id")
				.setParameter("id", user.getId())
				.getSingleResult()).isEqualTo(0L);
	}

	private static User user(String email) {
		return User.create("Example User", EmailAddress.of(email), null, null, "Engineer", Set.of(UserRole.USER));
	}
}
