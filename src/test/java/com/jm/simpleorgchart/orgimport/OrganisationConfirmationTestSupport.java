package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import static com.jm.simpleorgchart.user.UserRole.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.jobrole.*;
import com.jm.simpleorgchart.team.*;
import com.jm.simpleorgchart.user.*;

@SpringBootTest
@Sql(statements = {
	"DELETE FROM organisation_import_confirmation_receipt", "DELETE FROM user_import_confirmation_receipt",
	"UPDATE application_setup SET organisation_revision = 0, owner_user_id = NULL, job_role_id = NULL, team_id = NULL, step = 'COMPLETE' WHERE id = 1",
	"DELETE FROM user_identity", "DELETE FROM app_user", "DELETE FROM org_position", "DELETE FROM team", "DELETE FROM job_role"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
abstract class OrganisationConfirmationTestSupport extends PostgresIntegrationTest {
	@Autowired OrganisationDataSnapshotReader snapshots;
	@Autowired UserRepository users;
	@Autowired com.jm.simpleorgchart.position.PositionRepository positions;
	@Autowired TeamRepository teams;
	@Autowired JobRoleRepository roles;
	@Autowired JdbcTemplate jdbc;
	@Autowired OrganisationImportConfirmationReceiptRepository receipts;
	User admin; User replacement; User omitted; Team team; JobRole role;
	final ImportIdempotencyKey key = new ImportIdempotencyKey(UUID.randomUUID());

	@BeforeEach void seed() {
		role = roles.saveAndFlush(JobRole.create("Engineer"));
		team = teams.saveAndFlush(Team.create("Existing", "#112233"));
		admin = create("Admin", "admin@example.com", null, Set.of(USER, ADMIN));
		replacement = create("Before", "replace@example.com", admin.getId(), Set.of(USER));
		omitted = create("Omitted", "omitted@example.com", admin.getId(), Set.of(USER));
		jdbc.update("INSERT INTO user_identity(id,user_id,issuer,subject) VALUES (?,?,?,?)", UUID.randomUUID(), replacement.getId(), "https://identity.example", "private-subject");
	}
	User create(String name, String email, UUID manager, Set<UserRole> access) {
		UUID managerPosition = manager == null ? null : users.findById(manager).orElseThrow().getPositionId();
		var position = positions.saveAndFlush(com.jm.simpleorgchart.position.Position.imported(OrganisationImportFixtures.positionId(email), managerPosition, team.getId(), role));
		var user = User.create(name, EmailAddress.of(email), position.getId(), "Supplier", access);
		user.completeProfile(); return users.saveAndFlush(user);
	}
	OrganisationDocumentV1 changingDocument() {
		return new OrganisationDocumentV1(1,
				List.of(new OrganisationDocumentV1.TeamEntry("New team", "#aabbcc"), new OrganisationDocumentV1.TeamEntry("Existing", "#445566")),
				List.of(new OrganisationDocumentV1.JobRoleEntry("New role")),
				List.of(new OrganisationDocumentV1.PositionEntry(OrganisationImportFixtures.positionId("report@example.com").toString(), "New role", "New team", OrganisationImportFixtures.positionId("lead@example.com").toString(), "report@example.com"),
					new OrganisationDocumentV1.PositionEntry(OrganisationImportFixtures.positionId("lead@example.com").toString(), "New role", "New team", admin.getPositionId().toString(), "lead@example.com"),
					new OrganisationDocumentV1.PositionEntry(replacement.getPositionId().toString(), "New role", "New team", OrganisationImportFixtures.positionId("report@example.com").toString(), "replace@example.com")),
				List.of(person("Report", "report@example.com"), person("Lead", "lead@example.com"), person("After", "replace@example.com")));
	}
	static OrganisationDocumentV1.PersonEntry person(String name, String email) {
		return new OrganisationDocumentV1.PersonEntry(name, email, null, false);
	}
	StoredOrganisationImportPreview preview(OrganisationDocumentV1 document) {
		var baseline = snapshots.read();
		var decisions = document.teams().stream().anyMatch(t -> t.name().equals("Existing") && t.colour().equals("#445566"))
				? Map.of("existing", new TeamColourDecision("Existing", "#112233", "#445566", TeamColourResolution.USE_IMPORTED)) : Map.<String,TeamColourDecision>of();
		var evaluation = new OrganisationImportEngine().evaluate(admin.getId(), document, OrganisationExistingEmailStrategy.REPLACE, decisions, baseline);
		return new StoredOrganisationImportPreview(UUID.randomUUID(), admin.getId(), document, OrganisationExistingEmailStrategy.REPLACE, baseline, decisions, evaluation, false);
	}
	OrganisationImportConfirmationCommand command(StoredOrganisationImportPreview preview) {
		var tag = etag(preview);
		return new OrganisationImportConfirmationCommand(admin.getId(), key, ConfirmationFingerprint.from(preview.id(),tag), tag, preview);
	}
	static StrongEtag etag(StoredOrganisationImportPreview preview) {
		return StrongEtag.parse(OrganisationImportPreviewEtag.from(new OrganisationImportPreviewView(preview, preview.snapshot().organisationRevision())));
	}
	List<String> database() {
		return List.of("application_setup", "team", "job_role", "org_position", "app_user", "app_user_role", "user_identity", "organisation_import_confirmation_receipt").stream()
			.map(table -> jdbc.queryForObject("SELECT coalesce(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text)::text, '[]') FROM " + table + " t", String.class)).toList();
	}
	long revision() { return jdbc.queryForObject("SELECT organisation_revision FROM application_setup",Long.class); }
	com.jm.simpleorgchart.position.Position position(User user) { return positions.findById(user.getPositionId()).orElseThrow(); }
	User required(String email) { return users.findByEmail(EmailAddress.of(email)).orElseThrow(); }
}
