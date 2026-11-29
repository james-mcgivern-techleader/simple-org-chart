package com.jm.simpleorgchart.personprofile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
class PersonProfileRepositoryTests extends PostgresIntegrationTest {

	@Autowired private PersonProfileRepository profiles;
	@Autowired private PersonFieldVisibilityRepository visibility;
	@Autowired private UserRepository users;
	@Autowired private EntityManager entityManager;

	@Test
	void persistsOrderedChildrenAndCascadesProfileAndVisibilityDeletionWithThePerson() {
		User user = users.saveAndFlush(User.provision("Jamie", EmailAddress.of("jamie@example.test"), java.util.Set.of(UserRole.USER)));
		PersonProfile profile = PersonProfile.create(user.getId());
		profile.replace(new StandardProfileCommand(null, null, null, "Europe/London", "+44 20 7946 0018", null, null,
				List.of("Java", "PostgreSQL"), List.of("Platform", "Delivery"), List.of(
						new StandardProfileCommand.Link(null, ProfileLinkType.OTHER, "Website", "https://example.test"))));
		profiles.saveAndFlush(profile);
		visibility.saveAndFlush(PersonFieldVisibility.hidden(user.getId(), UUID.fromString("00000000-0000-0000-0000-000000000009")));

		entityManager.clear();
		PersonProfile persisted = profiles.findById(user.getId()).orElseThrow();
		assertThat(persisted.getSkills()).containsExactly("Java", "PostgreSQL");
		assertThat(persisted.getExpertise()).containsExactly("Platform", "Delivery");
		users.deleteById(user.getId());
		users.flush();
		entityManager.clear();

		assertThat(profiles.findById(user.getId())).isEmpty();
		assertThat(visibility.findAllByPersonId(user.getId())).isEmpty();
	}

	@Test
	void databaseRejectsCaseInsensitiveDuplicateSkillForOneProfile() {
		User user = users.saveAndFlush(User.provision("Jamie", EmailAddress.of("jamie@example.test"), java.util.Set.of(UserRole.USER)));
		PersonProfile profile = PersonProfile.create(user.getId());
		profile.replace(new StandardProfileCommand(null, null, null, "Europe/London", null, null, null,
				List.of("Java"), List.of(), List.of()));
		profiles.saveAndFlush(profile);

		assertThatThrownBy(() -> profiles.addSkill(user.getId(), 1, "java"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}
}
