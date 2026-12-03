package com.jm.simpleorgchart.personprofile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.profilefield.ProfileFieldCatalogue;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinitionRepository;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@org.springframework.boot.test.context.SpringBootTest
@org.springframework.transaction.annotation.Transactional
@com.jm.simpleorgchart.ConfiguredApplicationTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@Import(OrganisationWriteGuard.class)
class PersonProfileRepositoryTests extends PostgresIntegrationTest {

	@Autowired private PersonProfileRepository profiles;
	@Autowired private PersonPhotoRepository photos;
	@Autowired private PersonFieldVisibilityRepository visibility;
	@Autowired private UserRepository users;
	@Autowired private EntityManager entityManager;
	@Autowired private ProfileFieldDefinitionRepository definitions;
	@Autowired private OrganisationWriteGuard writeGuard;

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

	@Test
	void rejectsForeignAndDuplicateLinkIdsWithoutMutationAndUpdatesOwnedLinksInPlace() {
		User firstUser = users.saveAndFlush(User.provision("First", EmailAddress.of("first@example.test"), java.util.Set.of(UserRole.USER)));
		User secondUser = users.saveAndFlush(User.provision("Second", EmailAddress.of("second@example.test"), java.util.Set.of(UserRole.USER)));
		PersonProfile first = profileWithLink(firstUser.getId(), "First link");
		PersonProfile second = profileWithLink(secondUser.getId(), "Second link");
		profiles.saveAndFlush(first);
		profiles.saveAndFlush(second);
		UUID firstLinkId = first.getLinks().getFirst().getId();
		UUID secondLinkId = second.getLinks().getFirst().getId();
		PersonProfile target = first;

		assertThatThrownBy(() -> target.replace(commandWithLinks(List.of(
				new StandardProfileCommand.Link(secondLinkId, ProfileLinkType.OTHER, "Stolen", "https://stolen.example.test")))))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Profile link ID does not belong to this profile");
		assertThatThrownBy(() -> target.replace(commandWithLinks(List.of(
				new StandardProfileCommand.Link(firstLinkId, ProfileLinkType.OTHER, "One", "https://one.example.test"),
				new StandardProfileCommand.Link(firstLinkId, ProfileLinkType.OTHER, "Two", "https://two.example.test")))))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Profile link IDs must not repeat");
		profiles.flush();
		entityManager.clear();

		first = profiles.findById(firstUser.getId()).orElseThrow();
		second = profiles.findById(secondUser.getId()).orElseThrow();
		assertThat(first.getLinks()).singleElement().extracting(PersonProfileLink::getLabel).isEqualTo("First link");
		assertThat(second.getLinks()).singleElement().extracting(PersonProfileLink::getLabel).isEqualTo("Second link");

		first.replace(commandWithLinks(List.of(
				new StandardProfileCommand.Link(firstLinkId, ProfileLinkType.LINKEDIN, "Updated first", "https://example.test/updated"))));
		profiles.saveAndFlush(first);
		entityManager.clear();

		PersonProfile reloadedFirst = profiles.findById(firstUser.getId()).orElseThrow();
		PersonProfile reloadedSecond = profiles.findById(secondUser.getId()).orElseThrow();
		assertThat(reloadedFirst.getLinks()).singleElement().satisfies(link -> {
			assertThat(link.getId()).isEqualTo(firstLinkId);
			assertThat(link.getLabel()).isEqualTo("Updated first");
			assertThat(link.getType()).isEqualTo(ProfileLinkType.LINKEDIN);
		});
		assertThat(reloadedSecond.getLinks()).singleElement().satisfies(link -> {
			assertThat(link.getId()).isEqualTo(secondLinkId);
			assertThat(link.getLabel()).isEqualTo("Second link");
		});
	}

	@Test
	void replacesNullIdLinkWithANewIdentityAndDeletesTheOldRow() {
		DirectorySearchRefreshService refresh = org.mockito.Mockito.mock(DirectorySearchRefreshService.class);
		PersonProfileService service = new PersonProfileService(profiles, visibility,
				new ProfileFieldCatalogue(definitions), users, writeGuard, refresh, photos, com.jm.simpleorgchart.history.ProfileHistoryTestSnapshots.profiles(profiles, visibility, users));
		User user = users.saveAndFlush(User.provision("Jamie", EmailAddress.of("jamie@example.test"), java.util.Set.of(UserRole.USER)));

		PersonProfileSnapshot first = service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), user.getId(), commandWithLinks(List.of(
				new StandardProfileCommand.Link(null, ProfileLinkType.OTHER, "First", "https://example.test/first"))), Set.of(), 0);
		PersonProfileSnapshot second = service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), user.getId(), commandWithLinks(List.of(
				new StandardProfileCommand.Link(null, ProfileLinkType.LINKEDIN, "Second", "https://example.test/second"))), Set.of(), first.version());

		assertThat(second.links()).singleElement().satisfies(link -> {
			assertThat(link.id()).isNotEqualTo(first.links().getFirst().id());
			assertThat(link.label()).isEqualTo("Second");
			assertThat(link.type()).isEqualTo(ProfileLinkType.LINKEDIN);
		});
		entityManager.createNativeQuery("SET CONSTRAINTS ALL IMMEDIATE").executeUpdate();
		entityManager.clear();
		assertThat(entityManager.find(PersonProfileLink.class, first.links().getFirst().id())).isNull();
		assertThat(profiles.findById(user.getId()).orElseThrow().getLinks())
				.extracting(PersonProfileLink::getId).containsExactly(second.links().getFirst().id());
		org.mockito.Mockito.verify(refresh, org.mockito.Mockito.times(2)).refreshPerson(user.getId());
		StandardProfileCommand retained = commandWithLinks(List.of(
				new StandardProfileCommand.Link(second.links().getFirst().id(), ProfileLinkType.LINKEDIN, "Second", "https://example.test/second")));
		service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), user.getId(), retained, Set.of(), second.version());
		assertThatThrownBy(() -> service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), user.getId(), commandWithLinks(List.of(
				new StandardProfileCommand.Link(UUID.randomUUID(), ProfileLinkType.OTHER, "Foreign", "https://example.test/foreign"))),
				Set.of(), second.version()))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Profile link ID does not belong to this profile");
		org.mockito.Mockito.verify(refresh, org.mockito.Mockito.times(2)).refreshPerson(user.getId());
	}

	@Test
	void reordersMultipleRetainedLinksThroughTheService() {
		DirectorySearchRefreshService refresh = org.mockito.Mockito.mock(DirectorySearchRefreshService.class);
		PersonProfileService service = new PersonProfileService(profiles, visibility,
				new ProfileFieldCatalogue(definitions), users, writeGuard, refresh, photos, com.jm.simpleorgchart.history.ProfileHistoryTestSnapshots.profiles(profiles, visibility, users));
		User user = users.saveAndFlush(User.provision("Taylor", EmailAddress.of("taylor@example.test"), Set.of(UserRole.USER)));
		PersonProfileSnapshot initial = service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), user.getId(), commandWithLinks(List.of(
				new StandardProfileCommand.Link(null, ProfileLinkType.OTHER, "First", "https://example.test/first"),
				new StandardProfileCommand.Link(null, ProfileLinkType.TEAMS, "Second", "https://example.test/second"))), Set.of(), 0);

		PersonProfileSnapshot reordered = service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), user.getId(), commandWithLinks(List.of(
				new StandardProfileCommand.Link(initial.links().get(1).id(), ProfileLinkType.TEAMS, "Second", "https://example.test/second"),
				new StandardProfileCommand.Link(initial.links().get(0).id(), ProfileLinkType.OTHER, "First", "https://example.test/first"))),
				Set.of(), initial.version());

		entityManager.createNativeQuery("SET CONSTRAINTS ALL IMMEDIATE").executeUpdate();
		entityManager.clear();
		assertThat(profiles.findById(user.getId()).orElseThrow().getLinks())
				.extracting(PersonProfileLink::getId)
				.containsExactly(initial.links().get(1).id(), initial.links().get(0).id());
		assertThat(reordered.links()).extracting(PersonProfileSnapshot.Link::id)
				.containsExactly(initial.links().get(1).id(), initial.links().get(0).id());
		org.mockito.Mockito.verify(refresh, org.mockito.Mockito.times(2)).refreshPerson(user.getId());
	}

	private static PersonProfile profileWithLink(UUID personId, String label) {
		PersonProfile profile = PersonProfile.create(personId);
		profile.replace(commandWithLinks(List.of(
				new StandardProfileCommand.Link(null, ProfileLinkType.OTHER, label, "https://example.test"))));
		return profile;
	}

	private static StandardProfileCommand commandWithLinks(List<StandardProfileCommand.Link> links) {
		return new StandardProfileCommand(null, null, null, "Europe/London", null, null, null,
				List.of(), List.of(), links);
	}
}
