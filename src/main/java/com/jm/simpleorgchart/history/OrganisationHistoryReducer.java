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
		switch (event) {
			case PersonHistoryEvent change -> people = replace(people, change.previous(), change.current(), Person::id);
			case PositionHistoryEvent change -> positions = replace(positions, change.previous(), change.current(), Position::id);
			case TeamHistoryEvent change -> teams = replace(teams, change.previous(), change.current(), Team::id);
			case JobRoleHistoryEvent change -> roles = replace(roles, change.previous(), change.current(), JobRole::id);
			default -> throw new IllegalArgumentException("Unsupported history event: " + event.stableType());
		}
		return new OrganisationHistoryState(state.setup(), people, positions, teams, roles, state.fieldDefinitions());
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
