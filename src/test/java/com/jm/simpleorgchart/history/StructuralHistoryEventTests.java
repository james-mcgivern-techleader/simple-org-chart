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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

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
	void onboardingCompletionIsStrictReversibleAndVersioned() {
		var before=person(PERSON,POSITION,Set.of(UserRole.USER));
		var after=new Person(before.id(),before.fullName(),before.email(),before.positionId(),before.supplierName(),before.roles(),com.jm.simpleorgchart.user.UserOnboardingState.COMPLETE,before.profile(),before.customValues(),before.hiddenFields(),before.photo());
		var event=new PersonHistoryEvent.OnboardingChanged(before,after,DISPLAY);var codec=new OrganisationHistoryEventCodec();
		var state=state(List.of(before),List.of(position(POSITION,null,TEAM,ROLE)),List.of(team()),List.of(role()));
		assertThat(reducer.apply(reducer.apply(state,event),event.inverse())).isEqualTo(state);
		assertThat(codec.decode(codec.encode(event))).isEqualTo(event);assertThat(codec.decode(codec.encode(event.inverse()))).isEqualTo(event.inverse());
		assertThat(event.inverse().inverse()).isEqualTo(event);
		assertThatThrownBy(()->new PersonHistoryEvent.OnboardingChanged(before,before,DISPLAY)).isInstanceOf(IllegalArgumentException.class);
		var unrelated=new Person(after.id(),"Wrong name",after.email(),after.positionId(),after.supplierName(),after.roles(),after.onboardingState(),after.profile(),after.customValues(),after.hiddenFields(),after.photo());
		assertThatThrownBy(()->new PersonHistoryEvent.OnboardingChanged(before,unrelated,DISPLAY)).isInstanceOf(IllegalArgumentException.class);
		var encoded=codec.encode(event);
		assertThatThrownBy(()->codec.decode(new EncodedHistoryEvent(encoded.stableType(),2,encoded.payload()))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(()->codec.decode(new EncodedHistoryEvent(encoded.stableType(),1,encoded.payload().replace("\"previous\":","\"unknown\":")))).isInstanceOf(IllegalArgumentException.class);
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
		var events = PersonHistorySnapshotReader.deletionEvents(person,new com.jm.simpleorgchart.history.event.ProfilePhotoHistoryEvent.PhotoReference(person.photo(),123),DISPLAY);
		var state=before;for(var event:events)state=reducer.apply(state,event);
		assertThat(state).isEqualTo(after);
		for(var event:events.reversed())state=reducer.apply(state,event.inverse());
		assertThat(state).isEqualTo(before);
	}

	@Test
	void preservesNameWhitespaceThroughDetailsChangesAndDeletionUndo() {
		var base = person(PERSON, POSITION, Set.of(UserRole.USER));
		var spaced = new Person(base.id(), " Pat ", base.email(), base.positionId(), null, base.roles(), base.onboardingState(), null, List.of(), List.of(), null);
		var unspaced = new Person(base.id(), "Pat", base.email(), base.positionId(), null, base.roles(), base.onboardingState(), null, List.of(), List.of(), null);
		var before = state(List.of(spaced), List.of(position(POSITION, null, TEAM, ROLE)), List.of(team()), List.of(role()));
		var details = new PersonHistoryEvent.DetailsChanged(spaced, unspaced, DISPLAY);
		assertThat(details.previous()).isNotEqualTo(details.current());
		var after = reducer.apply(before, details);
		assertThat(after.people().getFirst().fullName()).isEqualTo("Pat");
		assertThat(reducer.apply(after, details.inverse()).people().getFirst().fullName()).isEqualTo(" Pat ");
		var deleted = new PersonHistoryEvent.Deleted(spaced, DISPLAY);
		assertThat(reducer.apply(reducer.apply(before, deleted), deleted.inverse()).people().getFirst().fullName()).isEqualTo(" Pat ");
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
	void personOccupancyInverseReversesReferenceNamesTogetherWithPositionIds() {
		var engineer = person(PERSON, POSITION, Set.of(UserRole.USER));
		var lead = person(PERSON, id(12), Set.of(UserRole.USER));
		var positions = List.of(position(POSITION, null, TEAM, ROLE), position(id(12), null, TEAM, id(14)));
		var roles = List.of(role(), new JobRole(id(14), "Lead"));
		var before = state(List.of(engineer), positions, List.of(team()), roles);
		var after = state(List.of(lead), positions, List.of(team()), roles);
		var event = new PersonHistoryEvent.PositionChanged(engineer, lead, Map.of(
				"actor", "Administrator", "previousReferenceDisplayName", "Engineer", "currentReferenceDisplayName", "Lead"));
		assertThat(event.previous().positionId()).isEqualTo(POSITION);
		assertThat(event.current().positionId()).isEqualTo(id(12));
		assertThat(event.displayArguments()).containsEntry("previousReferenceDisplayName", "Engineer")
				.containsEntry("currentReferenceDisplayName", "Lead");

		var inverse = (PersonHistoryEvent.PositionChanged) event.inverse();
		assertThat(inverse.previous().positionId()).isEqualTo(id(12));
		assertThat(inverse.current().positionId()).isEqualTo(POSITION);
		assertThat(inverse.displayArguments()).isEqualTo(Map.of(
				"actor", "Administrator", "previousReferenceDisplayName", "Lead", "currentReferenceDisplayName", "Engineer"));
		var codec = new OrganisationHistoryEventCodec();
		var decodedInverse = codec.decode(codec.encode(inverse));
		assertThat(decodedInverse).isEqualTo(inverse);
		assertThat(reducer.apply(before, event)).isEqualTo(after);
		assertThat(reducer.apply(after, decodedInverse)).isEqualTo(before);
		assertThat(decodedInverse.inverse()).isEqualTo(event);
		assertThat(event.displayArguments()).containsEntry("previousReferenceDisplayName", "Engineer")
				.containsEntry("currentReferenceDisplayName", "Lead");
	}

	@Test
	void rejectsSnapshotIdentityChangesAndMislabelledChanges() {
		assertThatThrownBy(() -> new TeamHistoryEvent.DetailsChanged(team(), new Team(id(99), "Other", "#ffffff"), DISPLAY)).isInstanceOf(IllegalArgumentException.class);
		var old = person(PERSON, POSITION, Set.of(UserRole.USER));
		var renamed = new Person(old.id(), "Renamed", old.email(), old.positionId(), old.supplierName(), old.roles(), old.onboardingState(), null, List.of(), List.of(), null);
		assertThatThrownBy(() -> new PersonHistoryEvent.RolesChanged(old, renamed, DISPLAY)).isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@MethodSource("relationshipEvents")
	void requiresNonblankHistoricalLabelsForBothPresentReferences(PositionHistoryEvent event) {
		for (String key : List.of("previousReferenceDisplayName", "currentReferenceDisplayName")) {
			var missing = new HashMap<>(event.displayArguments());
			missing.remove(key);
			assertThatThrownBy(() -> relationship(event.stableType(), event.previous(), event.current(), missing))
					.isInstanceOf(IllegalArgumentException.class);
			var blank = new HashMap<>(event.displayArguments());
			blank.put(key, " ");
			assertThatThrownBy(() -> relationship(event.stableType(), event.previous(), event.current(), blank))
					.isInstanceOf(IllegalArgumentException.class);
			blank.put(key, "");
			assertThatThrownBy(() -> relationship(event.stableType(), event.previous(), event.current(), blank))
					.isInstanceOf(IllegalArgumentException.class);
		}
	}

	@ParameterizedTest
	@MethodSource("relationshipEvents")
	void inverseReversesHistoricalReferenceLabelsAndPreservesOtherDisplayArguments(PositionHistoryEvent event) {
		assertThat(event.inverse().displayArguments()).isEqualTo(Map.of(
				"displayName", "Engineer", "actor", "Administrator",
				"previousReferenceDisplayName", "After reference", "currentReferenceDisplayName", "Before reference"));
		assertThat(event.displayArguments()).containsEntry("previousReferenceDisplayName", "Before reference")
				.containsEntry("currentReferenceDisplayName", "After reference");
		assertThat(event.inverse().inverse()).isEqualTo(event);
	}

	@ParameterizedTest
	@ValueSource(strings = { "position.manager-changed", "position.team-changed" })
	void absentReferencesRequireAnExplicitEmptyLabel(String type) {
		var previous = position(POSITION, null, null, ROLE);
		var current = type.equals("position.manager-changed")
				? position(POSITION, id(12), null, ROLE) : position(POSITION, null, TEAM, ROLE);
		var display = new HashMap<>(Map.of("displayName", "Engineer", "previousReferenceDisplayName", "", "currentReferenceDisplayName", "Added reference"));
		var event = relationship(type, previous, current, display);
		assertThat(event.inverse().displayArguments()).containsEntry("previousReferenceDisplayName", "Added reference")
				.containsEntry("currentReferenceDisplayName", "");
		for (String invalid : List.of("Ghost reference", " ")) {
			display.put("previousReferenceDisplayName", invalid);
			assertThatThrownBy(() -> relationship(type, previous, current, display)).isInstanceOf(IllegalArgumentException.class);
		}
		display.remove("previousReferenceDisplayName");
		assertThatThrownBy(() -> relationship(type, previous, current, display)).isInstanceOf(IllegalArgumentException.class);
	}

	static Stream<PositionHistoryEvent> relationshipEvents() {
		var previous = position(POSITION, id(10), TEAM, ROLE);
		var display = Map.of("displayName", "Engineer", "actor", "Administrator",
				"previousReferenceDisplayName", "Before reference", "currentReferenceDisplayName", "After reference");
		return Stream.of(
				new PositionHistoryEvent.ManagerChanged(previous, position(POSITION, id(12), TEAM, ROLE), display),
				new PositionHistoryEvent.TeamChanged(previous, position(POSITION, id(10), id(13), ROLE), display),
				new PositionHistoryEvent.JobRoleChanged(previous, position(POSITION, id(10), TEAM, id(14)), display));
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
		Map<String, String> display = switch (type) {
			case "position.manager-changed" -> Map.of("displayName", "Engineer", "previousReferenceDisplayName", "", "currentReferenceDisplayName", "Engineering manager");
			case "position.team-changed" -> Map.of("displayName", "Engineer", "previousReferenceDisplayName", "Platform", "currentReferenceDisplayName", "");
			default -> Map.of("displayName", "Engineer", "previousReferenceDisplayName", "Engineer", "currentReferenceDisplayName", "Lead");
		};
		OrganisationHistoryEvent event = relationship(type, previous, current, display);
		return new Change(before, state(before.people(), List.of(current, before.positions().getLast()), before.teams(), before.jobRoles()), event, type, new HistorySubject("position", POSITION, "Engineer"));
	}

	private static PositionHistoryEvent relationship(String type, Position previous, Position current, Map<String, String> display) {
		return switch (type) {
			case "position.manager-changed" -> new PositionHistoryEvent.ManagerChanged(previous, current, display);
			case "position.team-changed" -> new PositionHistoryEvent.TeamChanged(previous, current, display);
			case "position.job-role-changed" -> new PositionHistoryEvent.JobRoleChanged(previous, current, display);
			default -> throw new IllegalArgumentException("Unexpected relationship type");
		};
	}

	record Change(OrganisationHistoryState before, OrganisationHistoryState after, OrganisationHistoryEvent event, String type, HistorySubject subject) { }
}
