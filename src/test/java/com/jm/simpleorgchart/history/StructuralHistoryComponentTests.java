package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.jm.simpleorgchart.ConfiguredApplicationTest;
import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.auth.AuthenticatedUserService;
import com.jm.simpleorgchart.auth.OidcIdentity;
import com.jm.simpleorgchart.history.event.PersonHistoryEvent;
import com.jm.simpleorgchart.history.event.PositionHistoryEvent;
import com.jm.simpleorgchart.history.event.TeamHistoryEvent;
import com.jm.simpleorgchart.jobrole.JobRoleService;
import com.jm.simpleorgchart.position.PositionCommand;
import com.jm.simpleorgchart.position.PositionService;
import com.jm.simpleorgchart.team.TeamService;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserCommand;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;
import com.jm.simpleorgchart.user.UserService;

@SpringBootTest
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@ConfiguredApplicationTest
class StructuralHistoryComponentTests extends PostgresIntegrationTest {
	@Autowired OrganisationHistoryStateReader stateReader;

	@Autowired TeamService teams;
	@Autowired JobRoleService roles;
	@Autowired PositionService positions;
	@Autowired UserService people;
	@Autowired UserRepository users;
	@Autowired AuthenticatedUserService authentication;
	@Autowired OrganisationHistoryStore store;
	@Autowired JdbcTemplate jdbc;
	@Autowired org.springframework.transaction.PlatformTransactionManager transactions;
	@Autowired jakarta.persistence.EntityManager entityManager;
	@Autowired org.springframework.test.web.servlet.MockMvc mvc;
	private OrganisationChangeContext context;
	private final OrganisationHistoryEventCodec codec = new OrganisationHistoryEventCodec();

	@BeforeEach
	void cleanAndCreateActor() {
		jdbc.update("DELETE FROM app_user");
		jdbc.update("UPDATE org_position SET manager_position_id = NULL");
		jdbc.update("DELETE FROM org_position");
		jdbc.update("DELETE FROM team");
		jdbc.update("DELETE FROM job_role");
		User actor = users.saveAndFlush(User.provision("Original Administrator", EmailAddress.of("admin@example.com"), Set.of(UserRole.USER, UserRole.ADMIN)));
		context = new OrganisationChangeContext(new OrganisationChangeActor(actor.getId(), actor.getFullName()), OrganisationChangeSource.ADMINISTRATOR_EDIT, UUID.randomUUID(), null, null, null);
	}

	@Test
	void catalogueChangesCaptureNormalizedValuesAndNoOpsDoNotAdvance() {
		var team = teams.create(context, " Platform ", "#AABBCC");
		var created = (TeamHistoryEvent.Created) events().getFirst();
		assertThat(created.current().name()).isEqualTo("Platform");
		assertThat(created.current().colour()).isEqualTo("#aabbcc");
		assertActor();
		teams.replace(context, team.getId(), " Platform ", "#AABBCC");
		assertThat(revision()).isEqualTo(1);
		teams.replace(context, team.getId(), "Infrastructure", "#112233");
		var renamed = (TeamHistoryEvent.DetailsChanged) events().getFirst();
		assertThat(renamed.previous()).isEqualTo(created.current());
		assertThat(renamed.current().name()).isEqualTo("Infrastructure");
		teams.delete(context, team.getId());
		assertThat(events()).singleElement().isInstanceOf(TeamHistoryEvent.Deleted.class);
		var role = roles.create(context, " Engineer ");
		roles.replace(context, role.getId(), " Engineer ");
		assertThat(revision()).isEqualTo(4);
		roles.replace(context, role.getId(), "Developer");
		assertThat(types()).containsExactly("job-role.renamed");
		roles.delete(context, role.getId());
		assertThat(types()).containsExactly("job-role.deleted");
	}

	@Test
	void positionReplacementRecordsOrderedIndividualRelationshipsInOneRevision() {
		var oldRole = roles.create(context, "Engineer");
		var newRole = roles.create(context, "Lead");
		var team = teams.create(context, "Platform", "#123456");
		var manager = positions.create(context, new PositionCommand(null, null, newRole.getId()));
		var position = positions.create(context, new PositionCommand(null, null, oldRole.getId()));
		assertThat(types()).containsExactly("position.created");
		long before = revision();
		var command = new PositionCommand(manager.getId(), team.getId(), newRole.getId());
		positions.replace(context, position.getId(), command);
		assertThat(revision()).isEqualTo(before + 1);
		assertThat(types()).containsExactly("position.manager-changed", "position.team-changed", "position.job-role-changed");
		var changes = events();
		assertThat(((PositionHistoryEvent) changes.get(0)).current()).isEqualTo(((PositionHistoryEvent) changes.get(1)).previous());
		assertThat(((PositionHistoryEvent) changes.get(1)).current()).isEqualTo(((PositionHistoryEvent) changes.get(2)).previous());
		assertThat(changes.get(0).displayArguments()).containsEntry("previousReferenceDisplayName", "").containsEntry("currentReferenceDisplayName", "Lead");
		assertThat(changes.get(1).displayArguments()).containsEntry("currentReferenceDisplayName", "Platform");
		assertThat(changes.get(2).displayArguments()).containsEntry("previousReferenceDisplayName", "Engineer").containsEntry("currentReferenceDisplayName", "Lead");
		positions.replace(context, position.getId(), command);
		assertThat(revision()).isEqualTo(before + 1);
		positions.delete(context, position.getId());
		assertThat(types()).containsExactly("position.deleted");
	}

	@Test
	void peopleRecordCreateDetailsRolesOccupancyAndDeletionWithoutIdentityData() {
		var role = roles.create(context, "Engineer");
		var first = positions.create(context, new PositionCommand(null, null, role.getId()));
		var second = positions.create(context, new PositionCommand(null, null, role.getId()));
		var third = positions.create(context, new PositionCommand(null, null, role.getId()));
		var user = people.create(context, new UserCommand(" Pat ", "pat@example.com", first.getId(), " Supplier ", Set.of(UserRole.USER)));
		assertThat(types()).containsExactly("person.created");
		assertThat(((PersonHistoryEvent.Created) events().getFirst()).current().fullName()).isEqualTo(" Pat ");
		long before = revision();
		var replacement = new UserCommand("Pat Renamed", "new@example.com", second.getId(), null, Set.of(UserRole.USER, UserRole.ADMIN));
		people.replace(context, user.getId(), replacement);
		assertThat(revision()).isEqualTo(before + 1);
		assertThat(types()).containsExactly("person.details-changed", "person.roles-changed", "person.position-changed");
		people.replace(context, user.getId(), replacement);
		assertThat(revision()).isEqualTo(before + 1);
		people.assignPosition(context, user.getId(), third.getId());
		assertThat(types()).containsExactly("person.position-changed");
		people.assignPosition(context, user.getId(), third.getId());
		assertThat(revision()).isEqualTo(before + 2);
		people.delete(context, user.getId());
		var deleted = (PersonHistoryEvent.Deleted) events().getFirst();
		assertThat(deleted.previous().fullName()).isEqualTo("Pat Renamed");
		assertThat(deleted.previous().positionId()).isEqualTo(third.getId());
		assertThat(store.findEvents(store.pageBeforeRevision(null, 1).getFirst().id()).getFirst().payload()).doesNotContain("issuer", "subject", "identity");
	}

	@Test
	void failedStructuralChangeLeavesRevisionAndHistoryUntouched() {
		teams.create(context, "Platform", "#123456");
		assertThatThrownBy(() -> teams.create(context, "platform", "#123456")).isInstanceOf(com.jm.simpleorgchart.team.DuplicateTeamNameException.class);
		assertThat(revision()).isEqualTo(1);
		assertThat(store.pageBeforeRevision(null, 10)).hasSize(2);
	}

	@Test
	void authenticationCreationAndEmailSyncHaveLocalAttributionWhileIdentityOnlyAndNoOpsDoNotRecord() {
		var identity = new OidcIdentity("https://issuer.example.com", "private-subject", "login@example.com", true, "Login Person", null, null);
		var person = authentication.provision(identity);
		assertThat(types()).containsExactly("person.created");
		var change = store.pageBeforeRevision(null, 1).getFirst();
		assertThat(change.source()).isEqualTo(OrganisationChangeSource.AUTHENTICATION);
		assertThat(change.actorId()).isEqualTo(person.getId());
		assertThat(change.actorDisplayName()).isEqualTo("Login Person");
		authentication.provision(new OidcIdentity(identity.issuer(), identity.subject(), "changed@example.com", true, "Ignored Provider Name", null, null));
		assertThat(types()).containsExactly("person.details-changed");
		assertThat(((PersonHistoryEvent.DetailsChanged) events().getFirst()).previous().email()).isEqualTo(EmailAddress.of("login@example.com"));
		assertThat(((PersonHistoryEvent.DetailsChanged) events().getFirst()).current().fullName()).isEqualTo("Login Person");
		authentication.provision(new OidcIdentity(identity.issuer(), identity.subject(), "CHANGED@example.com", true, "Ignored", null, null));
		assertThat(revision()).isEqualTo(2);
		users.saveAndFlush(User.provision("Existing", EmailAddress.of("existing@example.com"), Set.of(UserRole.USER)));
		authentication.provision(new OidcIdentity(identity.issuer(), "another-subject", "existing@example.com", true, "Ignored", null, null));
		assertThat(revision()).isEqualTo(2);
	}

	private long revision() { return jdbc.queryForObject("SELECT organisation_revision FROM application_setup", Long.class); }
	private List<OrganisationHistoryEvent> events() { return store.findEvents(store.pageBeforeRevision(null, 1).getFirst().id()).stream().map(codec::decode).toList(); }
	private List<String> types() { return events().stream().map(OrganisationHistoryEvent::stableType).toList(); }
	private void assertActor() {
		var change = store.pageBeforeRevision(null, 1).getFirst();
		assertThat(change.actorId()).isEqualTo(context.actor().id());
		assertThat(change.actorDisplayName()).isEqualTo("Original Administrator");
		assertThat(change.source()).isEqualTo(OrganisationChangeSource.ADMINISTRATOR_EDIT);
	}

	@Test
	void deletionAndDetailsEventsRetainProfileVisibilityCustomValuesAndPhotoDigest() {
		var role = roles.create(context, "Engineer");
		var position = positions.create(context, new PositionCommand(null, null, role.getId()));
		var person = people.create(context, new UserCommand("Original", "original@example.com", position.getId(), Set.of(UserRole.USER)));
		UUID fieldId = new org.springframework.transaction.support.TransactionTemplate(transactions).execute(status -> {
			var field = com.jm.simpleorgchart.profilefield.ProfileFieldDefinition.custom("retained", "Retained", com.jm.simpleorgchart.profilefield.CustomFieldType.SHORT_TEXT, true);
			entityManager.persist(field);
			return field.getId();
		});
		jdbc.update("INSERT INTO person_profile(person_id,preferred_name) VALUES(?,?)", person.getId(), "Preferred");
		jdbc.update("INSERT INTO person_custom_field_value(id,person_id,definition_id,custom_value_type,short_text_value) VALUES(?,?,?,'SHORT_TEXT','Private value')", UUID.randomUUID(), person.getId(), fieldId);
		jdbc.update("INSERT INTO person_field_visibility(id,person_id,field_definition_id,visibility) VALUES(?,?,?,'HIDDEN_FROM_DIRECTORY')", UUID.randomUUID(), person.getId(), fieldId);
		String digest=OrganisationHistoryBlobStoreTests.digest(new byte[]{1,2,3});
		jdbc.update("INSERT INTO person_photo(person_id,image_bytes,digest) VALUES(?,decode('010203','hex'),?)", person.getId(),digest);
		var beforeDetails=stateReader.readCurrent();
		people.replace(context, person.getId(), new UserCommand("Renamed", "renamed@example.com", position.getId(), Set.of(UserRole.USER)));
		var replaced = (PersonHistoryEvent.DetailsChanged) events().getFirst();
		var afterDetails=stateReader.readCurrent();
		assertThat(new OrganisationHistoryReducer().apply(beforeDetails,replaced)).isEqualTo(afterDetails);
		assertThat(codec.encode(replaced).payload()).doesNotContain("Private value","preferredName","customValues");
		people.delete(context, person.getId());
		assertThat(((PersonHistoryEvent.Deleted) events().getLast()).previous()).isEqualTo(replaced.current());
		var restored=stateReader.readCurrent();for(var event:events().reversed())restored=new OrganisationHistoryReducer().apply(restored,event.inverse());
		assertThat(restored).isEqualTo(afterDetails);
	}

	@Test
	void authenticationNoOpKeepsRedoAndAnEffectiveEmailChangeClearsIt() {
		var identity = new OidcIdentity("https://issuer.example.com", "redo-subject", "login@example.com", true, "Login", null, null);
		authentication.provision(identity);
		var team = teams.create(context, "Disposable", "#123456");
		var ordinary = store.pageBeforeRevision(null, 1).getFirst();
		var inverse = events().getFirst().inverse();
		new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status -> {
			jdbc.update("DELETE FROM team WHERE id=?", team.getId());
			store.appendChangeSet(new OrganisationChangeSetDraft(3, java.time.Instant.now(), context.actor().id(), context.actor().displayName(),
					OrganisationChangeKind.UNDO, OrganisationChangeSource.UNDO, null, null, null, ordinary.parentChangeSetId(), ordinary.id(), null, java.util.Map.of()), List.of(codec.encode(inverse)));
			jdbc.update("UPDATE application_setup SET organisation_revision=3 WHERE id=1");
			store.updateCursor(2, new StoredHistoryCursor(3, ordinary.parentChangeSetId(), ordinary.id()));
		});
		authentication.provision(identity);
		assertThat(store.loadCursor().orElseThrow().nextRedoChangeSetId()).isEqualTo(ordinary.id());
		authentication.provision(new OidcIdentity(identity.issuer(), identity.subject(), "changed@example.com", true, "Login", null, null));
		assertThat(revision()).isEqualTo(4);
		assertThat(store.loadCursor().orElseThrow().nextRedoChangeSetId()).isNull();
		assertThat(store.findChangeSet(ordinary.id())).isPresent();
	}

	@Test
	void loginHistoryUsesFreshPersonStateAfterAnOverlappingCommittedEdit() {
		var identity = new OidcIdentity("https://issuer.example.com", "overlap-subject", "login@example.com", true, "Login", null, null);
		var person = authentication.provision(identity);
		var role = roles.create(context, "Engineer");
		var position = positions.create(context, new PositionCommand(null, null, role.getId()));
		var independent = new org.springframework.transaction.support.TransactionTemplate(transactions);
		independent.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status -> {
			assertThat(users.findById(person.getId()).orElseThrow().getFullName()).isEqualTo("Login");
			independent.executeWithoutResult(inner -> people.replace(context, person.getId(), new UserCommand("Local Edit", "login@example.com", position.getId(), Set.of(UserRole.USER))));
			authentication.provision(new OidcIdentity(identity.issuer(), identity.subject(), "changed@example.com", true, "Provider Name", null, null));
		});
		var event = (PersonHistoryEvent.DetailsChanged) events().getFirst();
		assertThat(event.previous().fullName()).isEqualTo("Local Edit");
		assertThat(event.current().fullName()).isEqualTo("Local Edit");
		assertThat(event.previous().positionId()).isEqualTo(position.getId());
		assertThat(store.pageBeforeRevision(null, 1).getFirst().actorDisplayName()).isEqualTo("Local Edit");
	}

	@Test
	void managerChangeCapturesOccupantNameAndSurvivesLaterRename() {
		var role = roles.create(context, "Lead");
		var manager = positions.create(context, new PositionCommand(null, null, role.getId()));
		var occupant = people.create(context, new UserCommand("Maya Chen", "maya@example.com", manager.getId(), Set.of(UserRole.USER)));
		var report = positions.create(context, new PositionCommand(null, null, role.getId()));
		positions.replace(context, report.getId(), new PositionCommand(manager.getId(), null, role.getId()));
		UUID changeId = store.pageBeforeRevision(null, 1).getFirst().id();
		assertThat(events().getFirst().displayArguments()).containsEntry("currentReferenceDisplayName", "Maya Chen");
		people.replace(context, occupant.getId(), new UserCommand("Maya Renamed", "maya@example.com", manager.getId(), Set.of(UserRole.USER)));
		assertThat(codec.decode(store.findEvents(changeId).getFirst()).displayArguments()).containsEntry("currentReferenceDisplayName", "Maya Chen");
	}

	@Test
	void controllerCapturesLocalActorRatherThanProviderDisplayName() throws Exception {
		var now = java.time.Instant.now();
		var token = new org.springframework.security.oauth2.core.oidc.OidcIdToken("token", now, now.plusSeconds(60),
				java.util.Map.of("iss", "https://issuer.example.com", "sub", "private-subject", "name", "Provider Name"));
		var principal = new com.jm.simpleorgchart.auth.LocalOidcUser(context.actor().id(), new org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser(Set.of(), token));
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/teams")
				.with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin().oidcUser(principal))
				.with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"name\":\"API Team\",\"colour\":\"#123456\"}"))
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated());
		assertActor();
		assertThat(types()).containsExactly("team.created");
	}
}
