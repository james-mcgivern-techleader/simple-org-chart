package com.jm.simpleorgchart.history;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.jm.simpleorgchart.jobrole.JobRoleRepository;
import com.jm.simpleorgchart.personprofile.PersonCustomFieldValue;
import com.jm.simpleorgchart.personprofile.PersonCustomFieldValueRepository;
import com.jm.simpleorgchart.personprofile.PersonFieldVisibility;
import com.jm.simpleorgchart.personprofile.PersonFieldVisibilityRepository;
import com.jm.simpleorgchart.personprofile.PersonProfile;
import com.jm.simpleorgchart.personprofile.PersonProfileRepository;
import com.jm.simpleorgchart.position.PositionRepository;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinitionRepository;
import com.jm.simpleorgchart.profilefield.ProfileFieldOption;
import com.jm.simpleorgchart.profilefield.ProfileFieldOptionRepository;
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.setup.SetupStep;
import com.jm.simpleorgchart.team.TeamRepository;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.User;

/** Logical snapshots share the existing setup-row serialization boundary and exclude identities and versions. */
@Component
public class OrganisationHistoryStateReader {

	private final EntityManager entityManager;
	private final ApplicationSetupRepository setup;
	private final UserRepository people;
	private final PositionRepository positions;
	private final TeamRepository teams;
	private final JobRoleRepository roles;
	private final ProfileFieldDefinitionRepository definitions;
	private final ProfileFieldOptionRepository options;
	private final PersonProfileRepository profiles;
	private final PersonCustomFieldValueRepository values;
	private final PersonFieldVisibilityRepository visibility;

	public OrganisationHistoryStateReader(EntityManager entityManager, ApplicationSetupRepository setup, UserRepository people,
			PositionRepository positions, TeamRepository teams, JobRoleRepository roles, ProfileFieldDefinitionRepository definitions,
			ProfileFieldOptionRepository options, PersonProfileRepository profiles, PersonCustomFieldValueRepository values,
			PersonFieldVisibilityRepository visibility) {
		this.entityManager = entityManager; this.setup = setup; this.people = people; this.positions = positions;
		this.teams = teams; this.roles = roles; this.definitions = definitions; this.options = options;
		this.profiles = profiles; this.values = values; this.visibility = visibility;
	}

	@Transactional
	public OrganisationHistoryState readCurrent() {
		var currentSetup = setup.findSingletonForSnapshot().orElseThrow(() -> new IllegalStateException("Application setup state is missing"));
		if (!TransactionSynchronizationManager.isCurrentTransactionReadOnly()) entityManager.flush();
		return readState(currentSetup);
	}

	/** Used by the integrity service's fresh repeatable-read transaction; no locks or writes are needed. */
	OrganisationHistoryState readSnapshotWithinTransaction() {
		if (!TransactionSynchronizationManager.isActualTransactionActive() || !TransactionSynchronizationManager.isCurrentTransactionReadOnly())
			throw new IllegalStateException("History verification requires a read-only transaction");
		return readState(setup.findSingleton().orElseThrow(() -> new IllegalStateException("Application setup state is missing")));
	}

	private OrganisationHistoryState readState(com.jm.simpleorgchart.setup.ApplicationSetup currentSetup) {
		if (currentSetup.getStep() != SetupStep.COMPLETE) throw new IllegalStateException("History requires completed setup");
		var profileByPerson = profiles.findAll().stream().collect(Collectors.toMap(PersonProfile::getPersonId, profile -> profile));
		var valuesByPerson = values.findAll().stream().collect(Collectors.groupingBy(PersonCustomFieldValue::getPersonId));
		var hiddenByPerson = visibility.findAll().stream().collect(Collectors.groupingBy(PersonFieldVisibility::getPersonId));
		var optionsByDefinition = options.findAll().stream().collect(Collectors.groupingBy(ProfileFieldOption::getDefinitionId));
		Map<UUID, OrganisationHistoryState.PhotoDigest> photoByPerson = new HashMap<>();
		// Scalar projection never loads the BYTEA column into a checkpoint reader.
		for (Object[] photo : entityManager.createQuery("select photo.personId, photo.digest from PersonPhoto photo", Object[].class).getResultList()) {
			photoByPerson.put((UUID) photo[0], new OrganisationHistoryState.PhotoDigest((String) photo[1]));
		}
		return new OrganisationHistoryState(
				new OrganisationHistoryState.CompletedSetup(currentSetup.getOwnerUserId(), currentSetup.getJobRoleId(), currentSetup.getTeamId()),
				people.findAll().stream().map(person -> person(person, profileByPerson.get(person.getId()),
						valuesByPerson.getOrDefault(person.getId(), List.of()), hiddenByPerson.getOrDefault(person.getId(), List.of()), photoByPerson.get(person.getId()))).toList(),
				positions.findAll().stream().map(position -> new OrganisationHistoryState.Position(position.getId(), position.getManagerPositionId(), position.getTeamId(), position.getJobRole().getId())).toList(),
				teams.findAll().stream().map(team -> new OrganisationHistoryState.Team(team.getId(), team.getName(), team.getColour())).toList(),
				roles.findAll().stream().map(role -> new OrganisationHistoryState.JobRole(role.getId(), role.getName())).toList(),
				definitions.findAll().stream().map(field -> new OrganisationHistoryState.FieldDefinition(field.getId(), field.getStableKey(), field.getOrigin(),
						field.getSystemFieldShape(), field.getCustomFieldType(), field.getLabel(), field.getHelpText(), field.getDisplaySection(), field.getDisplayOrder(),
						field.isActive(), field.isUserHideable(), field.isKeyLocked(), field.isTypeLocked(), field.isHideabilityLocked(), field.isDeletionLocked(),
						optionsByDefinition.getOrDefault(field.getId(), List.of()).stream().map(option -> new OrganisationHistoryState.FieldOption(option.getId(), option.getLabel(), option.getDisplayOrder(), option.isActive())).toList())).toList());
	}

	/** Snapshot one locked person without loading the whole organisation or photo bytes. */
	@Transactional
	public OrganisationHistoryState.Person readPerson(User person) {
		var digests = entityManager.createQuery("select photo.digest from PersonPhoto photo where photo.personId = :id", String.class)
				.setParameter("id", person.getId()).getResultList();
		return person(person, profiles.findById(person.getId()).orElse(null),
				values.findAllByPersonIdOrderByDefinitionId(person.getId()), visibility.findAllByPersonId(person.getId()),
				digests.isEmpty() ? null : new OrganisationHistoryState.PhotoDigest(digests.getFirst()));
	}

	private static OrganisationHistoryState.Person person(User person, PersonProfile profile,
			List<PersonCustomFieldValue> values, List<PersonFieldVisibility> hidden, OrganisationHistoryState.PhotoDigest photo) {
		return new OrganisationHistoryState.Person(person.getId(), person.getFullName(), person.getEmail(), person.getPositionId(),
				person.getSupplierName(), person.getRoles(), person.getOnboardingState(), profile(profile),
				values.stream().map(PersonCustomFieldValue::toValue).toList(),
				hidden.stream().map(value -> new OrganisationHistoryState.HiddenField(value.getFieldDefinitionId())).toList(), photo);
	}

	private static OrganisationHistoryState.StandardProfile profile(PersonProfile profile) {
		if (profile == null) return null;
		return new OrganisationHistoryState.StandardProfile(profile.getPreferredName(), profile.getPronouns(), profile.getLocation(), profile.getTimeZone(),
				profile.getPhone(), profile.getPhoneDigits(), profile.getWorkingPattern(), profile.getResponsibilities(), profile.getSkills(), profile.getExpertise(),
				profile.getLinks().stream().map(link -> new OrganisationHistoryState.ProfileLink(link.getId(), link.getType(), link.getLabel(), link.getUrl(), link.getDisplayOrder())).toList());
	}
}
