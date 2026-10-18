package com.jm.simpleorgchart.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.annotation.DirtiesContext;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class UserIdentityRepositoryTests extends PostgresIntegrationTest {

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private UserIdentityRepository identityRepository;

	@Autowired
	private EntityManager entityManager;

	@Test
	void persistsExactIssuerAndSubjectAndFindsTheIdentity() {
		User user = userRepository.saveAndFlush(user("ada@example.com"));
		UserIdentity saved = identityRepository.saveAndFlush(
				UserIdentity.link(user, "https://issuer.example.com/tenant", "subject:with/slashes"));
		entityManager.clear();

		UserIdentity restored = identityRepository
				.findByIssuerAndSubject("https://issuer.example.com/tenant", "subject:with/slashes")
				.orElseThrow();

		assertThat(saved.getId()).isNotNull();
		assertThat(restored.getIssuer()).isEqualTo("https://issuer.example.com/tenant");
		assertThat(restored.getSubject()).isEqualTo("subject:with/slashes");
		assertThat(restored.getUser().getId()).isEqualTo(user.getId());
		assertThat(identityRepository.findByUserId(user.getId()).map(UserIdentity::getId)).contains(saved.getId());
	}

	@Test
	void databaseRejectsSecondIdentityForTheSameUser() {
		User user = userRepository.saveAndFlush(user("one@example.com"));
		identityRepository.saveAndFlush(UserIdentity.link(user, "https://issuer.example.com", "subject-one"));

		assertThatThrownBy(() -> identityRepository.saveAndFlush(
				UserIdentity.link(user, "https://another-issuer.example.com", "subject-two")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void databaseRejectsIdentityPairLinkedToAnotherUser() {
		User first = userRepository.saveAndFlush(user("one@example.com"));
		User second = userRepository.saveAndFlush(user("two@example.com"));
		identityRepository.saveAndFlush(UserIdentity.link(first, "https://issuer.example.com", "subject-one"));

		assertThatThrownBy(() -> identityRepository.saveAndFlush(
				UserIdentity.link(second, "https://issuer.example.com", "subject-one")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void databaseRejectsAsciiWhitespaceOnlyIssuer() {
		User user = userRepository.saveAndFlush(user("issuer@example.com"));

		assertThatThrownBy(() -> identityRepository.saveAndFlush(
				UserIdentity.link(user, "\t\n\r\f ", "valid-subject")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void databaseRejectsAsciiWhitespaceOnlySubject() {
		User user = userRepository.saveAndFlush(user("subject@example.com"));

		assertThatThrownBy(() -> identityRepository.saveAndFlush(
				UserIdentity.link(user, "https://issuer.example.com", "\t\n\r\f ")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void deletingUserCascadesToIdentity() {
		User user = userRepository.saveAndFlush(user("delete@example.com"));
		identityRepository.saveAndFlush(UserIdentity.link(user, "https://issuer.example.com", "subject-delete"));
		entityManager.clear();

		userRepository.deleteById(user.getId());
		userRepository.flush();
		entityManager.clear();

		assertThat(identityRepository.findByUserId(user.getId())).isEmpty();
	}

	private static User user(String email) {
		return User.create("Example User", EmailAddress.of(email), null, null, null, Set.of(UserRole.USER));
	}
}
