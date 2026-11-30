package com.jm.simpleorgchart.directory;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.profilefield.SystemProfileField;

/** Controlled, synthetic-only release profile. Never point this test at a shared database. */
@SpringBootTest
@EnabledIfSystemProperty(named = DirectoryScaleComponentTests.OPT_IN_PROPERTY, matches = "true")
@Sql(statements = {
		"UPDATE application_setup SET owner_user_id=NULL,job_role_id=NULL,team_id=NULL,step='COMPLETE'",
		"DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role",
		"DELETE FROM profile_field_option", "DELETE FROM profile_field_definition WHERE origin='CUSTOM'"
})
class DirectoryScaleComponentTests extends PostgresIntegrationTest {
	static final String OPT_IN_PROPERTY = "directory.scale.enabled";
	private static final int PEOPLE = 10_000;
	private static final int DEFINITIONS = 100;
	private static final int MAXIMUM_OPTIONS = 100;
	private static final int WARMUPS = 10;
	private static final int REPETITIONS = 40;
	private static final long SYNTHETIC_SEED = 20_261_130L;

	@Autowired JdbcTemplate jdbc;
	@Autowired NamedParameterJdbcTemplate namedJdbc;
	@Autowired DirectorySearchRefreshService refresh;
	@Autowired DirectorySearchDocumentRepository search;
	@Autowired DirectoryService directory;
	@Autowired PlatformTransactionManager transactions;

	@Test
	@Timeout(240)
	void tenThousandPersonSearchAndDetailMeetTheControlledReleaseBudget() throws Exception {
		SyntheticFixture fixture = seedSyntheticFixture();
		new TransactionTemplate(transactions).executeWithoutResult(status -> refresh.refreshPeople(fixture.people()));
		jdbc.execute("ANALYZE directory_person_search");
		jdbc.execute("ANALYZE directory_person_search_chunk");
		jdbc.execute("ANALYZE app_user");
		jdbc.execute("ANALYZE org_position");

		DirectorySearchQuery adversarial = DirectorySearchQuery.of("442079 architecture", 0, 25);
		for (int index = 0; index < WARMUPS; index++) {
			search.search(DirectorySearchDocument.Scope.DIRECTORY, adversarial);
			directory.get(fixture.rootPerson()).orElseThrow();
		}

		List<Double> searchSamples = samples(() -> {
			var page = search.search(DirectorySearchDocument.Scope.DIRECTORY, adversarial);
			assertThat(page.total()).isEqualTo(PEOPLE);
			assertThat(page.items()).hasSize(25);
		});
		List<Double> detailSamples = samples(() -> {
			var detail = directory.get(fixture.rootPerson()).orElseThrow();
			assertThat(detail.directReports().total()).isEqualTo(PEOPLE - 1L);
			assertThat(detail.directReports().items()).hasSize(10);
		});

		double searchP95 = percentile95(searchSamples);
		double detailP95 = percentile95(detailSamples);
		assertThat(searchP95).isLessThan(300.0);
		assertThat(detailP95).isLessThan(300.0);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM profile_field_definition WHERE origin='CUSTOM'", Integer.class))
				.isEqualTo(DEFINITIONS);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM profile_field_option WHERE definition_id=md5('scale-def-1')::uuid", Integer.class))
				.isEqualTo(MAXIMUM_OPTIONS);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM person_custom_field_value_option", Integer.class))
				.isEqualTo(MAXIMUM_OPTIONS);
		assertThat(search.search(DirectorySearchDocument.Scope.DIRECTORY,
				DirectorySearchQuery.of("release-hidden-marker", 0, 25)).total()).isZero();
		assertThat(search.search(DirectorySearchDocument.Scope.ADMIN,
				DirectorySearchQuery.of("release-hidden-marker", 0, 25)).total()).isEqualTo(1);

		String searchPlan = explainSearch();
		String detailPlan = explainDetail(fixture.rootPerson());
		String reportPlan = explainReports(fixture.rootPosition());
		assertThat(searchPlan).contains("directory_person_search_directory_document_gin");
		assertThat(detailPlan).contains("app_user_pkey");
		assertThat(reportPlan).contains("ix_org_position_manager_order");

		Path evidence = Path.of("target", "task16-scale", "evidence.txt");
		Files.createDirectories(evidence.getParent());
		Files.writeString(evidence, "synthetic-seed=" + SYNTHETIC_SEED + " people=" + PEOPLE
				+ " definitions=" + DEFINITIONS + " maximum-options=" + MAXIMUM_OPTIONS + "\n"
				+ "warmups=" + WARMUPS + " repetitions=" + REPETITIONS + "\n"
				+ metrics("search", searchSamples) + metrics("detail", detailSamples)
				+ "search-plan-index=directory_person_search_directory_document_gin\n"
				+ "detail-plan-index=app_user_pkey\n"
				+ "report-plan-index=ix_org_position_manager_order\n");
	}

	private SyntheticFixture seedSyntheticFixture() {
		UUID role = UUID.nameUUIDFromBytes(("role-" + SYNTHETIC_SEED).getBytes(java.nio.charset.StandardCharsets.UTF_8));
		UUID team = UUID.nameUUIDFromBytes(("team-" + SYNTHETIC_SEED).getBytes(java.nio.charset.StandardCharsets.UTF_8));
		jdbc.update("INSERT INTO job_role(id,name) VALUES (?,?)", role, "Scale engineer");
		jdbc.update("INSERT INTO team(id,name,colour) VALUES (?,?,?)", team, "Scale platform", "#123456");
		jdbc.update("INSERT INTO org_position(id,manager_position_id,team_id,job_role_id) "
				+ "SELECT md5('scale-position-'||n)::uuid,CASE WHEN n=1 THEN NULL ELSE md5('scale-position-1')::uuid END,?,? "
				+ "FROM generate_series(1,?) n", team, role, PEOPLE);
		jdbc.update("INSERT INTO app_user(id,full_name,email,position_id,onboarding_state) "
				+ "SELECT md5('scale-person-'||n)::uuid,'Synthetic Person '||lpad(n::text,5,'0'),"
				+ "'synthetic.'||n||'@example.test',md5('scale-position-'||n)::uuid,'COMPLETE' "
				+ "FROM generate_series(1,?) n", PEOPLE);
		jdbc.execute("INSERT INTO person_profile(person_id,phone,phone_digits,responsibilities,location) "
				+ "SELECT id,'+44 20 7946 0018','442079460018',repeat('architecture delivery collaboration planning ',20),"
				+ "CASE WHEN full_name='Synthetic Person 00001' THEN 'release-hidden-marker' ELSE 'Synthetic location' END FROM app_user");
		jdbc.update("INSERT INTO person_field_visibility(id,person_id,field_definition_id,visibility) "
				+ "VALUES (md5('scale-hidden-location')::uuid,md5('scale-person-1')::uuid,?,'HIDDEN_FROM_DIRECTORY')",
				SystemProfileField.LOCATION.id());

		jdbc.update("INSERT INTO profile_field_definition(id,stable_key,origin,custom_field_type,label,display_section,display_order,"
				+ "active,user_hideable,key_locked,type_locked,hideability_locked,deletion_locked) "
				+ "SELECT md5('scale-def-'||n)::uuid,'scaleField'||n,'CUSTOM','MULTI_SELECT','Scale field '||n,'PROFILE',1000+n,"
				+ "true,true,true,true,false,false FROM generate_series(1,?) n", DEFINITIONS);
		jdbc.update("INSERT INTO profile_field_option(id,definition_id,label,display_order) "
				+ "SELECT md5('scale-option-1-'||n)::uuid,md5('scale-def-1')::uuid,'Scale option '||lpad(n::text,3,'0'),n "
				+ "FROM generate_series(1,?) n", MAXIMUM_OPTIONS);
		jdbc.execute("INSERT INTO person_custom_field_value(id,person_id,definition_id,custom_value_type) "
				+ "VALUES (md5('scale-value-1')::uuid,md5('scale-person-1')::uuid,md5('scale-def-1')::uuid,'MULTI_SELECT')");
		jdbc.update("INSERT INTO person_custom_field_value_option(id,value_id,definition_id,option_id) "
				+ "SELECT md5('scale-selection-'||n)::uuid,md5('scale-value-1')::uuid,md5('scale-def-1')::uuid,"
				+ "md5('scale-option-1-'||n)::uuid FROM generate_series(1,?) n", MAXIMUM_OPTIONS);
		List<UUID> people = jdbc.queryForList("SELECT id FROM app_user ORDER BY id", UUID.class);
		UUID rootPerson = jdbc.queryForObject("SELECT md5('scale-person-1')::uuid", UUID.class);
		UUID rootPosition = jdbc.queryForObject("SELECT md5('scale-position-1')::uuid", UUID.class);
		return new SyntheticFixture(people, rootPerson, rootPosition);
	}

	private String explainSearch() {
		var statement = DirectorySearchDocumentRepository.statement(DirectorySearchDocument.Scope.DIRECTORY,
				DirectorySearchQuery.of("synthetic.4242@example.test", 0, 25));
		return String.join("\n", namedJdbc.queryForList("EXPLAIN (ANALYZE, BUFFERS, COSTS OFF) " + statement.sql(),
				statement.parameters(), String.class));
	}

	private String explainDetail(UUID personId) {
		return String.join("\n", namedJdbc.queryForList("EXPLAIN (ANALYZE, BUFFERS, COSTS OFF) "
				+ "SELECT * FROM app_user WHERE id=:personId", Map.of("personId", personId), String.class));
	}

	private String explainReports(UUID positionId) {
		return String.join("\n", namedJdbc.queryForList("EXPLAIN (ANALYZE, BUFFERS, COSTS OFF) "
				+ "SELECT id FROM org_position WHERE manager_position_id=:positionId ORDER BY id LIMIT 10",
				Map.of("positionId", positionId), String.class));
	}

	private static List<Double> samples(Runnable operation) {
		List<Double> samples = new ArrayList<>(REPETITIONS);
		for (int index = 0; index < REPETITIONS; index++) {
			long started = System.nanoTime();
			operation.run();
			samples.add((System.nanoTime() - started) / 1_000_000.0);
		}
		samples.sort(Double::compareTo);
		return samples;
	}

	private static double percentile95(List<Double> samples) {
		return samples.get((int) Math.ceil(samples.size() * 0.95) - 1);
	}

	private static String metrics(String name, List<Double> samples) {
		return name + "-p50-ms=" + samples.get(samples.size() / 2 - 1)
				+ " " + name + "-p95-ms=" + percentile95(samples)
				+ " " + name + "-max-ms=" + samples.getLast() + "\n";
	}

	private record SyntheticFixture(List<UUID> people, UUID rootPerson, UUID rootPosition) { }
}
