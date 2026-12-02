package com.jm.simpleorgchart.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jm.simpleorgchart.history.OrganisationHistoryState.CompletedSetup;
import com.jm.simpleorgchart.history.OrganisationHistoryState.FieldDefinition;
import com.jm.simpleorgchart.history.OrganisationHistoryState.FieldOption;
import com.jm.simpleorgchart.history.OrganisationHistoryState.HiddenField;
import com.jm.simpleorgchart.history.OrganisationHistoryState.JobRole;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Person;
import com.jm.simpleorgchart.history.OrganisationHistoryState.PhotoDigest;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Position;
import com.jm.simpleorgchart.history.OrganisationHistoryState.ProfileLink;
import com.jm.simpleorgchart.history.OrganisationHistoryState.StandardProfile;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Team;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;
import com.jm.simpleorgchart.personprofile.ProfileLinkType;
import com.jm.simpleorgchart.profilefield.CustomFieldType;
import com.jm.simpleorgchart.profilefield.ProfileFieldOrigin;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;

class OrganisationHistoryStateTests {

	static final UUID PERSON = id(1), POSITION = id(2), TEAM = id(3), ROLE = id(4), FIELD = id(5), OPTION = id(6);

	@Test
	void canonicalizesUuidOrderAndDefensivelyCopiesCollections() {
		var roles = new HashSet<>(Set.of(UserRole.ADMIN, UserRole.USER));
		var people = new ArrayList<>(List.of(person(id(8), null, roles), person(PERSON, POSITION, roles)));
		var state = state(people, List.of(position(POSITION, null, TEAM, ROLE)), List.of(team()), List.of(role()));
		people.clear(); roles.clear();
		assertThat(state.people()).extracting(Person::id).containsExactly(PERSON, id(8));
		assertThat(state.people().getFirst().roles()).containsExactly(UserRole.USER, UserRole.ADMIN);
		assertThatThrownBy(() -> state.people().clear()).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> state.people().getFirst().roles().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void normalizesEmailsNamesAndColours() {
		assertThat(person(PERSON, null, Set.of(UserRole.USER)).email().value()).isEqualTo("person1@example.com");
		assertThat(new Team(TEAM, " Platform ", "#AABBCC")).isEqualTo(new Team(TEAM, "Platform", "#aabbcc"));
		assertThatThrownBy(() -> new Team(TEAM, "Platform", "red")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void preservesTheExactLivePersonNameRepresentation() {
		var person = new Person(PERSON, " Pat ", EmailAddress.of("pat@example.com"), null, null, Set.of(UserRole.USER),
				UserOnboardingState.PROVISIONED, null, List.of(), List.of(), null);
		assertThat(person.fullName()).isEqualTo(" Pat ");
	}

	@Test
	void usesTheLiveSupplierWhitespaceRules() {
		var person = new Person(PERSON, "Pat", EmailAddress.of("pat@example.com"), null, "\u00a0\ufeff Supplier \u00a0\ufeff", Set.of(UserRole.USER),
				UserOnboardingState.PROVISIONED, null, List.of(), List.of(), null);
		assertThat(person.supplierName()).isEqualTo("Supplier");
		var blankSupplier = new Person(PERSON, "Pat", person.email(), null, "\u00a0\ufeff", person.roles(), person.onboardingState(), null, List.of(), List.of(), null);
		assertThat(blankSupplier.supplierName()).isNull();
	}

	@Test
	void rejectsSupplierNamesBeyondTheLiveLengthLimit() {
		assertThatThrownBy(() -> new Person(PERSON, "Pat", EmailAddress.of("pat@example.com"), null, "x".repeat(201), Set.of(UserRole.USER),
				UserOnboardingState.PROVISIONED, null, List.of(), List.of(), null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void rejectsDuplicateIdsAndNormalizedEmails() {
		var person = person(PERSON, null, Set.of(UserRole.USER));
		assertThatThrownBy(() -> state(List.of(person, person), List.of(), List.of(), List.of())).isInstanceOf(IllegalArgumentException.class);
		var sameEmail = new Person(id(8), "Other", person.email(), null, null, Set.of(UserRole.USER), UserOnboardingState.PROVISIONED,
				null, List.of(), List.of(), null);
		assertThatThrownBy(() -> state(List.of(person, sameEmail), List.of(), List.of(), List.of())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> state(List.of(), List.of(), List.of(team(), team()), List.of())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> state(List.of(), List.of(), List.of(), List.of(role(), role()))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> state(List.of(), List.of(position(POSITION, null, null, ROLE), position(POSITION, null, null, ROLE)), List.of(), List.of(role())))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void rejectsMissingReferencesAndMultipleOccupants() {
		assertThatThrownBy(() -> state(List.of(person(PERSON, POSITION, Set.of(UserRole.USER))), List.of(), List.of(), List.of())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> state(List.of(), List.of(position(POSITION, id(99), TEAM, ROLE)), List.of(team()), List.of(role()))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> state(List.of(), List.of(position(POSITION, null, id(99), ROLE)), List.of(team()), List.of(role()))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> state(List.of(), List.of(position(POSITION, null, null, id(99))), List.of(), List.of(role()))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> state(List.of(person(PERSON, POSITION, Set.of(UserRole.USER)), person(id(8), POSITION, Set.of(UserRole.USER))),
				List.of(position(POSITION, null, TEAM, ROLE)), List.of(team()), List.of(role()))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void requiresUserRoleAndPositionForOnboardedPeople() {
		assertThatThrownBy(() -> person(PERSON, null, Set.of(UserRole.ADMIN))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Person(PERSON, "Person", EmailAddress.of("person@example.com"), null, null,
				Set.of(UserRole.USER), UserOnboardingState.COMPLETE, null, List.of(), List.of(), null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void preservesCompleteProfileAndDefinitionStateWithDefensiveCopies() {
		var links = new ArrayList<>(List.of(new ProfileLink(id(9), ProfileLinkType.OTHER, "Site", "https://example.com", 0)));
		var skills = new ArrayList<>(List.of("Java"));
		var profile = new StandardProfile("Pat", "they/them", "London", "Europe/London", "+44 123", "44123",
				"Weekdays", "Engineering", skills, List.of("Systems"), links);
		var options = new ArrayList<>(List.of(new FieldOption(OPTION, "One", 0, false)));
		var definition = definition(options);
		var values = new ArrayList<CustomProfileValue>(List.of(new CustomProfileValue.MultiSelect(FIELD, List.of(OPTION))));
		var hidden = new ArrayList<>(List.of(new HiddenField(FIELD)));
		var person = new Person(PERSON, "Person", EmailAddress.of("person@example.com"), POSITION, "Supplier", Set.of(UserRole.USER),
				UserOnboardingState.COMPLETE, profile, values, hidden, new PhotoDigest("a".repeat(64)));
		var state = new OrganisationHistoryState(setup(), List.of(person), List.of(position(POSITION, null, TEAM, ROLE)), List.of(team()), List.of(role()), List.of(definition));
		links.clear(); skills.clear(); options.clear(); values.clear(); hidden.clear();
		assertThat(state.people().getFirst().profile().skills()).containsExactly("Java");
		assertThat(state.people().getFirst().profile().links()).hasSize(1);
		assertThat(state.people().getFirst().customValues()).hasSize(1);
		assertThat(state.people().getFirst().hiddenFields()).containsExactly(new HiddenField(FIELD));
		assertThat(state.people().getFirst().photo().sha256()).isEqualTo("a".repeat(64));
		assertThat(state.fieldDefinitions().getFirst().options()).containsExactly(new FieldOption(OPTION, "One", 0, false));
		assertThatThrownBy(() -> state.people().getFirst().profile().links().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void validatesProfileDefinitionAndOptionReferences() {
		var person = new Person(PERSON, "Person", EmailAddress.of("person@example.com"), null, null, Set.of(UserRole.USER),
				UserOnboardingState.PROVISIONED, null, List.of(new CustomProfileValue.MultiSelect(FIELD, List.of(OPTION))), List.of(new HiddenField(FIELD)), null);
		assertThatThrownBy(() -> state(List.of(person), List.of(), List.of(), List.of())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new OrganisationHistoryState(setup(), List.of(person), List.of(), List.of(), List.of(), List.of(definition(List.of()))))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void rejectsReportingCycles() {
		assertThatThrownBy(() -> state(List.of(), List.of(position(POSITION, POSITION, null, ROLE)), List.of(), List.of(role())))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> state(List.of(), List.of(position(POSITION, id(12), null, ROLE), position(id(12), POSITION, null, ROLE)), List.of(), List.of(role())))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void canonicalizesAllIdentityCollectionsWithoutLosingDisplayOrder() {
		var later = new FieldOption(id(16), "First displayed", 0, true);
		var earlier = new FieldOption(OPTION, "Second displayed", 1, false);
		assertThat(definition(List.of(later, earlier)).options()).containsExactly(earlier, later);
		var profile = new StandardProfile(null, null, null, null, null, null, null, null, List.of(), List.of(),
				List.of(new ProfileLink(id(19), ProfileLinkType.OTHER, "First", "https://example.com", 0),
						new ProfileLink(id(9), ProfileLinkType.OTHER, "Second", "https://example.org", 1)));
		assertThat(profile.links()).extracting(ProfileLink::id).containsExactly(id(9), id(19));
		assertThat(profile.links()).extracting(ProfileLink::displayOrder).containsExactly(1, 0);
		var state = state(List.of(), List.of(position(id(12), null, null, ROLE), position(POSITION, null, null, ROLE)),
				List.of(new Team(id(13), "Other", "#000000"), team()), List.of(new JobRole(id(14), "Other"), role()));
		assertThat(state.positions()).extracting(Position::id).containsExactly(POSITION, id(12));
		assertThat(state.teams()).extracting(Team::id).containsExactly(TEAM, id(13));
		assertThat(state.jobRoles()).extracting(JobRole::id).containsExactly(ROLE, id(14));
	}

	@Test
	void rejectsDuplicateAndMismatchedProfileMetadata() {
		assertThatThrownBy(() -> definition(List.of(new FieldOption(OPTION, "One", 0, true), new FieldOption(OPTION, "Two", 1, false))))
				.isInstanceOf(IllegalArgumentException.class);
		var hidden = new Person(PERSON, "Person", EmailAddress.of("person@example.com"), null, null, Set.of(UserRole.USER),
				UserOnboardingState.PROVISIONED, null, List.of(), List.of(new HiddenField(FIELD)), null);
		assertThatThrownBy(() -> state(List.of(hidden), List.of(), List.of(), List.of())).isInstanceOf(IllegalArgumentException.class);
		var wrongType = new Person(PERSON, "Person", EmailAddress.of("person@example.com"), null, null, Set.of(UserRole.USER),
				UserOnboardingState.PROVISIONED, null, List.of(new CustomProfileValue.ShortText(FIELD, "Wrong shape")), List.of(), null);
		assertThatThrownBy(() -> new OrganisationHistoryState(setup(), List.of(wrongType), List.of(), List.of(), List.of(), List.of(definition(List.of()))))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new PhotoDigest("not a digest")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void completedSetupReferencesRemainProvenanceAfterDeletion() {
		assertThat(state(List.of(), List.of(), List.of(), List.of()).setup()).isEqualTo(setup());
	}

	static FieldDefinition definition(List<FieldOption> options) {
		return new FieldDefinition(FIELD, "interests", ProfileFieldOrigin.CUSTOM, null, CustomFieldType.MULTI_SELECT,
				"Interests", "Choose interests", "CUSTOM", 0, true, true, true, true, false, false, options);
	}
	static UUID id(long value) { return new UUID(0, value); }
	static CompletedSetup setup() { return new CompletedSetup(PERSON, ROLE, TEAM); }
	static Team team() { return new Team(TEAM, "Platform", "#aabbcc"); }
	static JobRole role() { return new JobRole(ROLE, "Engineer"); }
	static Position position(UUID id, UUID manager, UUID team, UUID role) { return new Position(id, manager, team, role); }
	static Person person(UUID id, UUID position, Set<UserRole> roles) {
		return new Person(id, "Person " + id.getLeastSignificantBits(), EmailAddress.of(" PERSON" + id.getLeastSignificantBits() + "@EXAMPLE.COM "),
				position, null, roles, UserOnboardingState.PROVISIONED, null, List.of(), List.of(), null);
	}
	static OrganisationHistoryState state(List<Person> people, List<Position> positions, List<Team> teams, List<JobRole> roles) {
		return new OrganisationHistoryState(setup(), people, positions, teams, roles, List.of());
	}
}
