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

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
class UserRepositoryTests extends PostgresIntegrationTest {

	@Autowired UserRepository users;
	@Autowired PositionRepository positions;
	@Autowired JobRoleRepository roles;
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
}
