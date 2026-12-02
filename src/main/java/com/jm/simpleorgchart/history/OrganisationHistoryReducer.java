package com.jm.simpleorgchart.history;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

import com.jm.simpleorgchart.history.OrganisationHistoryState.JobRole;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Person;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Position;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Team;
import com.jm.simpleorgchart.history.event.JobRoleHistoryEvent;
import com.jm.simpleorgchart.history.event.PersonHistoryEvent;
import com.jm.simpleorgchart.history.event.PositionHistoryEvent;
import com.jm.simpleorgchart.history.event.ProfileFieldHistoryEvent;
import com.jm.simpleorgchart.history.event.ProfileHistoryEvent;
import com.jm.simpleorgchart.history.event.ProfilePhotoHistoryEvent;
import com.jm.simpleorgchart.history.event.TeamHistoryEvent;

/** Applies exactly the captured transition and validates the resulting complete state. */
public final class OrganisationHistoryReducer {

	public OrganisationHistoryState apply(OrganisationHistoryState state, OrganisationHistoryEvent event) {
		Objects.requireNonNull(state, "History state is required");
		Objects.requireNonNull(event, "History event is required");
		List<Person> people = state.people();
		List<Position> positions = state.positions();
		List<Team> teams = state.teams();
		List<JobRole> roles = state.jobRoles();
		List<OrganisationHistoryState.FieldDefinition> definitions = state.fieldDefinitions();
		switch (event) {
			case PersonHistoryEvent change -> people = replace(people, change.previous(), change.current(), Person::id);
			case PositionHistoryEvent change -> positions = replace(positions, change.previous(), change.current(), Position::id);
			case TeamHistoryEvent change -> teams = replace(teams, change.previous(), change.current(), Team::id);
			case JobRoleHistoryEvent change -> roles = replace(roles, change.previous(), change.current(), JobRole::id);
			case ProfileHistoryEvent change -> people = replace(people, change.previous(), change.current(), Person::id);
			case ProfilePhotoHistoryEvent change -> people = replace(people, change.previous(), change.current(), Person::id);
			case ProfileFieldHistoryEvent change -> {
				if (change instanceof ProfileFieldHistoryEvent.DefinitionCreated || change instanceof ProfileFieldHistoryEvent.OptionCreated) {
					definitions = replace(definitions, change.previous(), change.current(), OrganisationHistoryState.FieldDefinition::id);
					people = replaceFields(people, change.previousPeople(), change.currentPeople());
				} else {
					people = replaceFields(people, change.previousPeople(), change.currentPeople());
					definitions = replace(definitions, change.previous(), change.current(), OrganisationHistoryState.FieldDefinition::id);
				}
			}
			default -> throw new IllegalArgumentException("Unsupported history event: " + event.stableType());
		}
		return new OrganisationHistoryState(state.setup(), people, positions, teams, roles, definitions);
	}

	private static List<Person> replaceFields(List<Person> people, List<ProfileFieldHistoryEvent.PersonFieldState> previous,
			List<ProfileFieldHistoryEvent.PersonFieldState> current) {
		List<Person> result = new ArrayList<>(people);
		for (int index = 0; index < previous.size(); index++) {
			var before = previous.get(index);
			var after = current.stream().filter(candidate -> candidate.personId().equals(before.personId())).findFirst()
					.orElseThrow(() -> new IllegalArgumentException("Affected person identity does not match"));
			Person person = people.stream().filter(candidate -> candidate.id().equals(before.personId())).findFirst()
					.orElseThrow(() -> new IllegalArgumentException("Affected person does not exist"));
			if (!person.customValues().equals(before.customValues()) || !person.hiddenFields().equals(before.hiddenFields())) {
				throw new IllegalArgumentException("Event previous profile-field state does not match state");
			}
			Person updated = new Person(person.id(), person.fullName(), person.email(), person.positionId(), person.supplierName(), person.roles(),
					person.onboardingState(), person.profile(), after.customValues(), after.hiddenFields(), person.photo());
			result.remove(person); result.add(updated);
		}
		return result;
	}

	private static <T> List<T> replace(List<T> values, T previous, T current, Function<T, UUID> id) {
		UUID subjectId = id.apply(previous == null ? current : previous);
		T existing = values.stream().filter(value -> id.apply(value).equals(subjectId)).findFirst().orElse(null);
		if (!Objects.equals(existing, previous)) throw new IllegalArgumentException("Event previous snapshot does not match state");
		List<T> result = new ArrayList<>(values);
		if (previous != null) result.remove(previous);
		if (current != null) result.add(current);
		return result;
	}
}
