package com.jm.simpleorgchart.history;

import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.FIELD;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.OPTION;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.PERSON;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.POSITION;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.ROLE;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.TEAM;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.definition;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.id;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.person;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.position;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.role;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.setup;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.state;
import static com.jm.simpleorgchart.history.OrganisationHistoryStateTests.team;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.jm.simpleorgchart.history.OrganisationHistoryState.FieldOption;
import com.jm.simpleorgchart.history.OrganisationHistoryState.HiddenField;
import com.jm.simpleorgchart.history.OrganisationHistoryState.JobRole;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Person;
import com.jm.simpleorgchart.history.OrganisationHistoryState.PhotoDigest;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Position;
import com.jm.simpleorgchart.history.OrganisationHistoryState.StandardProfile;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Team;
import com.jm.simpleorgchart.history.event.JobRoleHistoryEvent;
import com.jm.simpleorgchart.history.event.PersonHistoryEvent;
import com.jm.simpleorgchart.history.event.PositionHistoryEvent;
import com.jm.simpleorgchart.history.event.TeamHistoryEvent;
import com.jm.simpleorgchart.personprofile.CustomProfileValue;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.UserRole;

class StructuralHistoryEventTests {

	private final OrganisationHistoryReducer reducer = new OrganisationHistoryReducer();
	static final Map<String, String> DISPLAY = Map.of("actor", "Administrator", "displayName", "Engineer");

	@ParameterizedTest
	@MethodSource("changes")
	void appliesEachSemanticChangeAndItsInverseWithoutChangingUnrelatedState(Change change) {
		assertThat(reducer.apply(change.before(), change.event())).isEqualTo(change.after());
		assertThat(reducer.apply(change.after(), change.event().inverse())).isEqualTo(change.before());
		assertThat(change.event().inverse().inverse()).isEqualTo(change.event());
		assertThat(change.event().stableType()).isEqualTo(change.type());
		assertThat(change.event().schemaVersion()).isEqualTo(1);
		assertThat(change.event().subject()).isEqualTo(change.subject());
		assertThat(change.after().setup()).isEqualTo(change.before().setup());
	}

	@Test
	void restoresDeletedPersonProfileValuesVisibilityAndPhoto() {
		var base = person(PERSON, POSITION, Set.of(UserRole.USER));
		var profile = new StandardProfile("Pat", null, "London", null, null, null, null, null, List.of("Java"), List.of(), List.of());
		var person = new Person(base.id(), base.fullName(), base.email(), base.positionId(), base.supplierName(), base.roles(), base.onboardingState(),
				profile, List.of(new CustomProfileValue.MultiSelect(FIELD, List.of(OPTION))), List.of(new HiddenField(FIELD)), new PhotoDigest("a".repeat(64)));
		var definitions = List.of(definition(List.of(new FieldOption(OPTION, "Option", 0, false))));
		var before = new OrganisationHistoryState(setup(), List.of(person), List.of(position(POSITION, null, TEAM, ROLE)), List.of(team()), List.of(role()), definitions);
		var after = new OrganisationHistoryState(setup(), List.of(), before.positions(), before.teams(), before.jobRoles(), definitions);
		var event = new PersonHistoryEvent.Deleted(person, DISPLAY);
		assertThat(reducer.apply(before, event)).isEqualTo(after);
		assertThat(reducer.apply(after, event.inverse())).isEqualTo(before);
	}

	@Test
	void rejectsStaleSnapshotsAndInvalidResultReferences() {
		var before = state(List.of(), List.of(), List.of(team()), List.of(role()));
		assertThatThrownBy(() -> reducer.apply(before, new TeamHistoryEvent.Created(team(), DISPLAY))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> reducer.apply(before, new TeamHistoryEvent.DetailsChanged(new Team(TEAM, "Wrong", "#aabbcc"), team(), DISPLAY)))
				.isInstanceOf(IllegalArgumentException.class);
		var occupied = state(List.of(), List.of(position(POSITION, null, TEAM, ROLE)), List.of(team()), List.of(role()));
		assertThatThrownBy(() -> reducer.apply(occupied, new JobRoleHistoryEvent.Deleted(role(), DISPLAY))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void rejectsSnapshotIdentityChangesAndMislabelledChanges() {
		assertThatThrownBy(() -> new TeamHistoryEvent.DetailsChanged(team(), new Team(id(99), "Other", "#ffffff"), DISPLAY)).isInstanceOf(IllegalArgumentException.class);
		var old = person(PERSON, POSITION, Set.of(UserRole.USER));
		var renamed = new Person(old.id(), "Renamed", old.email(), old.positionId(), old.supplierName(), old.roles(), old.onboardingState(), null, List.of(), List.of(), null);
		assertThatThrownBy(() -> new PersonHistoryEvent.RolesChanged(old, renamed, DISPLAY)).isInstanceOf(IllegalArgumentException.class);
	}

	static Stream<Change> changes() {
		var person = person(PERSON, POSITION, Set.of(UserRole.USER));
		var details = new Person(PERSON, "Pat", EmailAddress.of("pat@example.com"), POSITION, "Supplier", person.roles(), person.onboardingState(), null, List.of(), List.of(), null);
		var administrator = person(PERSON, POSITION, Set.of(UserRole.USER, UserRole.ADMIN));
		var moved = person(PERSON, id(12), Set.of(UserRole.USER));
		var position = position(POSITION, null, TEAM, ROLE);
		var otherPosition = position(id(12), null, null, ROLE);
		var positions = List.of(position, otherPosition);
		var empty = state(List.of(), positions, List.of(team()), List.of(role()));
		var populated = state(List.of(person), positions, empty.teams(), empty.jobRoles());
		var renamedTeam = new Team(TEAM, "Product", "#aabbcc");
		var recolouredTeam = new Team(TEAM, "Platform", "#112233");
		var renamedRole = new JobRole(ROLE, "Principal Engineer");
		var noPositions = state(List.of(), List.of(), empty.teams(), empty.jobRoles());
		return Stream.of(
				new Change(empty, populated, new PersonHistoryEvent.Created(person, DISPLAY), "person.created", new HistorySubject("person", PERSON, person.fullName())),
				new Change(populated, empty, new PersonHistoryEvent.Deleted(person, DISPLAY), "person.deleted", new HistorySubject("person", PERSON, person.fullName())),
				new Change(populated, state(List.of(details), positions, empty.teams(), empty.jobRoles()), new PersonHistoryEvent.DetailsChanged(person, details, DISPLAY), "person.details-changed", new HistorySubject("person", PERSON, "Pat")),
				new Change(populated, state(List.of(administrator), positions, empty.teams(), empty.jobRoles()), new PersonHistoryEvent.RolesChanged(person, administrator, DISPLAY), "person.roles-changed", new HistorySubject("person", PERSON, person.fullName())),
				new Change(populated, state(List.of(moved), positions, empty.teams(), empty.jobRoles()), new PersonHistoryEvent.PositionChanged(person, moved, DISPLAY), "person.position-changed", new HistorySubject("person", PERSON, person.fullName())),
				new Change(noPositions, state(List.of(), List.of(position), empty.teams(), empty.jobRoles()), new PositionHistoryEvent.Created(position, DISPLAY), "position.created", new HistorySubject("position", POSITION, "Engineer")),
				new Change(state(List.of(), List.of(position), empty.teams(), empty.jobRoles()), noPositions, new PositionHistoryEvent.Deleted(position, DISPLAY), "position.deleted", new HistorySubject("position", POSITION, "Engineer")),
				positionChange(empty, position, position(POSITION, id(12), TEAM, ROLE), "position.manager-changed"),
				positionChange(empty, position, position(POSITION, null, null, ROLE), "position.team-changed"),
				positionChange(state(List.of(), positions, empty.teams(), List.of(role(), new JobRole(id(14), "Lead"))), position, position(POSITION, null, TEAM, id(14)), "position.job-role-changed"),
				new Change(state(List.of(), List.of(), List.of(), List.of(role())), noPositions, new TeamHistoryEvent.Created(team(), DISPLAY), "team.created", new HistorySubject("team", TEAM, "Platform")),
				new Change(noPositions, state(List.of(), List.of(), List.of(), List.of(role())), new TeamHistoryEvent.Deleted(team(), DISPLAY), "team.deleted", new HistorySubject("team", TEAM, "Platform")),
				new Change(empty, state(List.of(), positions, List.of(renamedTeam), empty.jobRoles()), new TeamHistoryEvent.DetailsChanged(team(), renamedTeam, DISPLAY), "team.details-changed", new HistorySubject("team", TEAM, "Product")),
				new Change(empty, state(List.of(), positions, List.of(recolouredTeam), empty.jobRoles()), new TeamHistoryEvent.DetailsChanged(team(), recolouredTeam, DISPLAY), "team.details-changed", new HistorySubject("team", TEAM, "Platform")),
				new Change(state(List.of(), List.of(), List.of(team()), List.of()), noPositions, new JobRoleHistoryEvent.Created(role(), DISPLAY), "job-role.created", new HistorySubject("job-role", ROLE, "Engineer")),
				new Change(noPositions, state(List.of(), List.of(), List.of(team()), List.of()), new JobRoleHistoryEvent.Deleted(role(), DISPLAY), "job-role.deleted", new HistorySubject("job-role", ROLE, "Engineer")),
				new Change(empty, state(List.of(), positions, empty.teams(), List.of(renamedRole)), new JobRoleHistoryEvent.Renamed(role(), renamedRole, DISPLAY), "job-role.renamed", new HistorySubject("job-role", ROLE, "Principal Engineer")));
	}

	private static Change positionChange(OrganisationHistoryState before, Position previous, Position current, String type) {
		var display = Map.of("displayName", "Engineer");
		OrganisationHistoryEvent event = switch (type) {
			case "position.manager-changed" -> new PositionHistoryEvent.ManagerChanged(previous, current, display);
			case "position.team-changed" -> new PositionHistoryEvent.TeamChanged(previous, current, display);
			default -> new PositionHistoryEvent.JobRoleChanged(previous, current, display);
		};
		return new Change(before, state(before.people(), List.of(current, before.positions().getLast()), before.teams(), before.jobRoles()), event, type, new HistorySubject("position", POSITION, "Engineer"));
	}

	record Change(OrganisationHistoryState before, OrganisationHistoryState after, OrganisationHistoryEvent event, String type, HistorySubject subject) { }
}
