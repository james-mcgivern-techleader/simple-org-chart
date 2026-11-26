package com.jm.simpleorgchart.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.position.Position;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserService;
import com.jm.simpleorgchart.user.UserRepository;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Sql(statements = {
	"UPDATE application_setup SET owner_user_id = NULL, team_id = NULL, job_role_id = NULL WHERE id = 1",
	"DELETE FROM user_identity", "DELETE FROM app_user_role", "DELETE FROM app_user",
	"DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class OrganisationHealthComponentTests extends PostgresIntegrationTest {
	@Autowired OrganisationHealthService health;
	@Autowired PositionRepository positions;
	@MockitoSpyBean UserService userService;
	@Autowired UserRepository users;
	@Autowired JobRoleRepository roles;
	@Autowired PlatformTransactionManager transactionManager;
	@Autowired jakarta.persistence.EntityManagerFactory entityManagerFactory;

	@Test void bulkQueriesStayBoundedAsVacantAndOccupiedPositionsGrow() {
		var role = roles.saveAndFlush(JobRole.create("Engineer"));
		var root = positions.saveAndFlush(Position.create(null, null, role));
		for (int i = 0; i < 30; i++) {
			var position = positions.saveAndFlush(Position.create(root.getId(), null, role));
			if (i % 2 == 0) users.saveAndFlush(User.create("Person " + i,
				EmailAddress.of("person" + i + "@example.com"), position.getId(), Set.of(UserRole.USER)));
		}
		var statistics = entityManagerFactory.unwrap(org.hibernate.SessionFactory.class).getStatistics();
		statistics.clear();
		var snapshot = health.calculate(true);
		assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(4);
		assertThat(snapshot.overview().totalPositions()).isEqualTo(31);
		assertThat(snapshot.overview().occupiedPositions()).isEqualTo(15);
		assertThat(snapshot.attention().vacantManagers()).singleElement().satisfies(p ->
			assertThat(p.directReportCount()).isEqualTo(30));
	}

	@Test void writesCommittedBetweenBulkReadsDoNotMixSnapshotVersions() {
		var role = roles.saveAndFlush(JobRole.create("Engineer"));
		positions.saveAndFlush(Position.create(null, null, role));
		var writer = new TransactionTemplate(transactionManager);
		writer.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		doAnswer(call -> {
			writer.executeWithoutResult(status -> {
				var position = positions.saveAndFlush(Position.create(null, null, role));
				users.saveAndFlush(User.create("New", EmailAddress.of("new@example.com"),
					position.getId(), Set.of(UserRole.USER)));
			});
			return call.callRealMethod();
		}).when(userService).list();
		var snapshot = health.calculate(false);
		assertThat(snapshot.overview().totalPositions()).isOne();
		assertThat(snapshot.overview().totalPeople()).isZero();
		assertThat(snapshot.overview().occupiedPositions()).isZero();
		assertThat(users.count()).isOne();
	}
}
