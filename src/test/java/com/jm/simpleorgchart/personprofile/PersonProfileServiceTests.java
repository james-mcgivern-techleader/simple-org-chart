package com.jm.simpleorgchart.personprofile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.profilefield.ProfileFieldCatalogue;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinition;
import com.jm.simpleorgchart.profilefield.SystemProfileField;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@ExtendWith(MockitoExtension.class)
class PersonProfileServiceTests {

	@Mock private PersonProfileRepository profiles;
	@Mock private PersonPhotoRepository photos;
	@Mock private PersonFieldVisibilityRepository visibility;
	@Mock private ProfileFieldCatalogue catalogue;
	@Mock private UserRepository users;
	@Mock private OrganisationWriteGuard writeGuard;
	@Mock private OrganisationWrite write;
	@Mock private DirectorySearchRefreshService refresh;

	private PersonProfileService service;

	@BeforeEach
	void setUp() {
		service = new PersonProfileService(profiles, visibility, catalogue, users, writeGuard, refresh, photos, com.jm.simpleorgchart.history.ProfileHistoryTestSnapshots.profiles(profiles, visibility, users));
		lenient().when(writeGuard.lock(org.mockito.ArgumentMatchers.any())).thenReturn(write);
		lenient().when(profiles.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
	}

	@Test
	void valuesAreVisibleByDefaultAndOnlyAHideablePopulatedFieldMayBeHidden() {
		UUID personId = UUID.randomUUID();
		PersonProfile profile = PersonProfile.create(personId);
		when(profiles.findById(personId)).thenReturn(Optional.of(profile));
		when(users.findById(personId)).thenReturn(Optional.of(User.provision("Jamie", EmailAddress.of("jamie@example.test"), Set.of(UserRole.USER))));
		when(visibility.findAllByPersonId(personId)).thenReturn(List.of());

		PersonProfileSnapshot visible = service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId, command("+44 20 7946 0018"), Set.of(), 0);

		assertThat(visible.hiddenDefinitionIds()).isEmpty();
		assertThat(visible.phone()).isEqualTo("+44 20 7946 0018");
		verify(write).record(org.mockito.ArgumentMatchers.any());

		when(catalogue.require(SystemProfileField.MANAGER_CHAIN.id()))
				.thenReturn(ProfileFieldDefinition.system(SystemProfileField.MANAGER_CHAIN));
		assertThatThrownBy(() -> service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId, command("+44 20 7946 0018"),
				Set.of(SystemProfileField.MANAGER_CHAIN.id()), 0))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Profile field is not user-hideable");
	}

	@Test
	void clearingAValueDeletesItsOverrideAndEffectiveNoopPreservesVersionAndRevision() {
		UUID personId = UUID.randomUUID();
		PersonProfile profile = PersonProfile.create(personId);
		profile.replace(command("+44 20 7946 0018"));
		PersonFieldVisibility phoneHidden = PersonFieldVisibility.hidden(personId, SystemProfileField.PHONE.id());
		when(profiles.findById(personId)).thenReturn(Optional.of(profile));
		when(users.findById(personId)).thenReturn(Optional.of(User.provision("Jamie", EmailAddress.of("jamie@example.test"), Set.of(UserRole.USER))));
		when(visibility.findAllByPersonId(personId)).thenReturn(List.of(phoneHidden));

		PersonProfileSnapshot cleared = service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId, command(null), Set.of(), 0);

		assertThat(cleared.phone()).isNull();
		assertThat(cleared.hiddenDefinitionIds()).isEmpty();
		verify(visibility).deleteByPersonId(personId);
		verify(write).record(org.mockito.ArgumentMatchers.any());

		when(visibility.findAllByPersonId(personId)).thenReturn(List.of());
		clearInvocations(profiles);
		clearInvocations(write);
		service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId, command(null), Set.of(), cleared.version());
		verify(profiles, never()).saveAndFlush(any());
		verify(write, never()).record(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void staleVersionIsRejectedBeforeAnyMutation() {
		UUID personId = UUID.randomUUID();
		PersonProfile profile = PersonProfile.create(personId);
		when(profiles.findById(personId)).thenReturn(Optional.of(profile));

		assertThatThrownBy(() -> service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId, command("+44 20 7946 0018"), Set.of(), 7))
				.isInstanceOf(IllegalStateException.class).hasMessage("Profile version does not match");
		verify(visibility, never()).deleteByPersonId(any());
		verify(write, never()).record(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void acceptsAnOwnedLinkIdWhileValidatingAHiddenPopulatedLinksField() {
		UUID personId = UUID.randomUUID();
		PersonProfile profile = PersonProfile.create(personId);
		profile.replace(commandWithLinks(List.of(
				new StandardProfileCommand.Link(null, ProfileLinkType.OTHER, "Portfolio", "https://example.test/portfolio"))));
		UUID linkId = profile.getLinks().getFirst().getId();
		when(profiles.findById(personId)).thenReturn(Optional.of(profile));
		when(users.findById(personId)).thenReturn(Optional.of(User.provision("Jamie", EmailAddress.of("jamie@example.test"), Set.of(UserRole.USER))));
		when(catalogue.require(SystemProfileField.LINKS.id())).thenReturn(ProfileFieldDefinition.system(SystemProfileField.LINKS));
		when(visibility.findAllByPersonId(personId)).thenReturn(List.of());

		PersonProfileSnapshot result = service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId, commandWithLinks(List.of(
				new StandardProfileCommand.Link(linkId, ProfileLinkType.LINKEDIN, "Updated portfolio", "https://example.test/updated"))),
				Set.of(SystemProfileField.LINKS.id()), 0);

		assertThat(result.hiddenDefinitionIds()).containsExactly(SystemProfileField.LINKS.id());
		assertThat(result.links()).singleElement().satisfies(link -> {
			assertThat(link.id()).isEqualTo(linkId);
			assertThat(link.label()).isEqualTo("Updated portfolio");
		});
		verify(write).record(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void repeatedNullIdContentCreatesNewIdentitiesWhileAnOwnedIdNoopDoesNotRefreshOrMarkRevision() {
		UUID personId = UUID.randomUUID();
		PersonProfile profile = PersonProfile.create(personId);
		when(profiles.findById(personId)).thenReturn(Optional.of(profile));
		when(users.findById(personId)).thenReturn(Optional.of(User.provision("Jamie", EmailAddress.of("jamie@example.test"), Set.of(UserRole.USER))));
		when(visibility.findAllByPersonId(personId)).thenReturn(List.of());
		StandardProfileCommand newLink = commandWithLinks(List.of(
				new StandardProfileCommand.Link(null, ProfileLinkType.OTHER, "Portfolio", "https://example.test/portfolio")));

		PersonProfileSnapshot first = service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId, newLink, Set.of(), 0);
		PersonProfileSnapshot second = service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId, newLink, Set.of(), first.version());

		assertThat(second.links()).singleElement().satisfies(link -> {
			assertThat(link.id()).isNotEqualTo(first.links().getFirst().id());
			assertThat(link.label()).isEqualTo("Portfolio");
			assertThat(link.url()).isEqualTo("https://example.test/portfolio");
		});
		verify(refresh, times(2)).refreshPerson(personId);
		verify(write, times(2)).record(org.mockito.ArgumentMatchers.any());

		UUID retainedId = second.links().getFirst().id();
		PersonProfileSnapshot unchanged = service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId, commandWithLinks(List.of(
				new StandardProfileCommand.Link(retainedId, ProfileLinkType.OTHER, " Portfolio ", "https://example.test/portfolio"))),
				Set.of(), second.version());

		assertThat(unchanged).isEqualTo(second);
		assertThatThrownBy(() -> service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId, commandWithLinks(List.of(
				new StandardProfileCommand.Link(first.links().getFirst().id(), ProfileLinkType.OTHER, "Portfolio", "https://example.test/portfolio"))),
				Set.of(), second.version()))
				.isInstanceOf(IllegalArgumentException.class);
		verify(profiles, times(2)).saveAndFlush(profile);
		verify(refresh, times(2)).refreshPerson(personId);
		verify(write, times(2)).record(org.mockito.ArgumentMatchers.any());
	}

	@ParameterizedTest
	@CsvSource({"'',Platform", "Platform,Delivery", "Platform,''"})
	void expertiseOnlyChangesWriteAndRefreshButNormalizedOwnedStateIsANoop(String before, String after) {
		UUID personId = UUID.randomUUID();
		PersonProfile profile = PersonProfile.create(personId);
		profile.replace(commandWithExpertise(before, List.of(
				new StandardProfileCommand.Link(null, ProfileLinkType.OTHER, "Portfolio", "https://example.test/portfolio"))));
		var ownedLinks = List.of(new StandardProfileCommand.Link(profile.getLinks().getFirst().getId(),
				ProfileLinkType.OTHER, " Portfolio ", "https://example.test/portfolio"));
		when(profiles.findById(personId)).thenReturn(Optional.of(profile));
		when(users.findById(personId)).thenReturn(Optional.of(User.provision("Jamie", EmailAddress.of("jamie@example.test"), Set.of(UserRole.USER))));
		when(visibility.findAllByPersonId(personId)).thenReturn(List.of());

		var changed = service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId, commandWithExpertise(after, ownedLinks), Set.of(), 0);

		assertThat(changed.expertise()).isEqualTo(after.isEmpty() ? List.of() : List.of(after));
		verify(profiles).saveAndFlush(profile);
		verify(refresh).refreshPerson(personId);
		verify(write).record(org.mockito.ArgumentMatchers.any());

		var unchanged = service.replaceStandard(com.jm.simpleorgchart.history.HistoryTestContexts.administrator(), personId,
				commandWithExpertise(after.isEmpty() ? "" : " " + after + " ", ownedLinks), Set.of(), changed.version());

		assertThat(unchanged).isEqualTo(changed);
		verify(profiles, times(1)).saveAndFlush(profile);
		verify(refresh, times(1)).refreshPerson(personId);
		verify(write, times(1)).record(org.mockito.ArgumentMatchers.any());
	}

	private static StandardProfileCommand commandWithExpertise(String expertise, List<StandardProfileCommand.Link> links) {
		return new StandardProfileCommand(null, null, null, null, null, null, null,
				List.of(), expertise.isEmpty() ? List.of() : List.of(expertise), links);
	}

	private static StandardProfileCommand command(String phone) {
		return new StandardProfileCommand(null, null, null, "Europe/London", phone, null, null,
				List.of(), List.of(), List.of());
	}

	private static StandardProfileCommand commandWithLinks(List<StandardProfileCommand.Link> links) {
		return new StandardProfileCommand(null, null, null, "Europe/London", null, null, null,
				List.of(), List.of(), links);
	}
}
