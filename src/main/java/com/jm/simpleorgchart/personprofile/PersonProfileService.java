package com.jm.simpleorgchart.personprofile;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.profilefield.ProfileFieldCatalogue;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinition;
import com.jm.simpleorgchart.profilefield.SystemProfileField;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserNotFoundException;
import com.jm.simpleorgchart.user.UserRepository;

@Service
@Transactional(readOnly = true)
public class PersonProfileService {

	private final PersonProfileRepository profiles;
	private final PersonFieldVisibilityRepository visibility;
	private final ProfileFieldCatalogue catalogue;
	private final UserRepository users;
	private final OrganisationWriteGuard organisationWriteGuard;

	public PersonProfileService(
			PersonProfileRepository profiles,
			PersonFieldVisibilityRepository visibility,
			ProfileFieldCatalogue catalogue,
			UserRepository users,
			OrganisationWriteGuard organisationWriteGuard) {
		this.profiles = Objects.requireNonNull(profiles, "Person profile repository is required");
		this.visibility = Objects.requireNonNull(visibility, "Person field visibility repository is required");
		this.catalogue = Objects.requireNonNull(catalogue, "Profile field catalogue is required");
		this.users = Objects.requireNonNull(users, "User repository is required");
		this.organisationWriteGuard = Objects.requireNonNull(organisationWriteGuard, "Organisation write guard is required");
	}

	@Transactional
	public PersonProfileSnapshot getOrCreate(UUID personId) {
		organisationWriteGuard.lock();
		requireUser(personId);
		PersonProfile profile = profiles.findById(personId).orElseGet(() -> profiles.saveAndFlush(PersonProfile.create(personId)));
		return snapshot(profile, hiddenIds(personId));
	}

	@Transactional
	public PersonProfileSnapshot replaceStandard(
			UUID personId, StandardProfileCommand command, Set<UUID> hiddenDefinitionIds, long expectedVersion) {
		Objects.requireNonNull(personId, "Person ID is required");
		Objects.requireNonNull(command, "Standard profile command is required");
		Set<UUID> requestedHidden = hiddenDefinitionIds == null ? Set.of() : Set.copyOf(hiddenDefinitionIds);
		OrganisationWrite write = organisationWriteGuard.lock();
		PersonProfile profile = profiles.findById(personId).orElseGet(() -> {
			requireUser(personId);
			return profiles.saveAndFlush(PersonProfile.create(personId));
		});
		if (profile.getVersion() != expectedVersion) throw new IllegalStateException("Profile version does not match");

		User user = requireUser(personId);
		validateHiddenDefinitionIds(requestedHidden, profile, command, user);
		Set<UUID> currentHidden = hiddenIds(personId);
		boolean valuesChanged = !profile.hasEffectiveValues(command);
		boolean visibilityChanged = !currentHidden.equals(requestedHidden);
		if (!valuesChanged && !visibilityChanged) return snapshot(profile, currentHidden);

		if (valuesChanged) profile.replace(command);
		if (visibilityChanged) {
			visibility.deleteByPersonId(personId);
			visibility.saveAll(requestedHidden.stream().map(id -> PersonFieldVisibility.hidden(personId, id)).toList());
			if (!valuesChanged) profile.touch();
		}
		profiles.saveAndFlush(profile);
		write.markChanged();
		return snapshot(profile, requestedHidden);
	}

	private void validateHiddenDefinitionIds(
			Set<UUID> requestedHidden, PersonProfile profile, StandardProfileCommand command, User user) {
		PersonProfile prospective = PersonProfile.create(profile.getPersonId());
		prospective.replace(command);
		for (UUID definitionId : requestedHidden) {
			ProfileFieldDefinition definition = catalogue.require(Objects.requireNonNull(definitionId,
					"Profile field definition ID is required"));
			if (!definition.isActive()) throw new IllegalArgumentException("Profile field is not active");
			if (!definition.isUserHideable()) throw new IllegalArgumentException("Profile field is not user-hideable");
			if (!isPopulated(definitionId, prospective, user)) {
				throw new IllegalArgumentException("Profile field does not have a populated value");
			}
		}
	}

	private static boolean isPopulated(UUID definitionId, PersonProfile profile, User user) {
		return SystemProfileField.fromId(definitionId).map(field -> switch (field) {
			case PREFERRED_NAME -> profile.getPreferredName() != null;
			case PRONOUNS -> profile.getPronouns() != null;
			case EMAIL -> user.getEmail() != null;
			case SUPPLIER_NAME -> user.getSupplierName() != null;
			case LOCATION -> profile.getLocation() != null;
			case TIME_ZONE -> profile.getTimeZone() != null;
			case PHONE -> profile.getPhone() != null;
			case WORKING_PATTERN -> profile.getWorkingPattern() != null;
			case RESPONSIBILITIES -> profile.getResponsibilities() != null;
			case SKILLS -> !profile.getSkills().isEmpty();
			case EXPERTISE -> !profile.getExpertise().isEmpty();
			case LINKS -> !profile.getLinks().isEmpty();
			case FULL_NAME, PHOTO, JOB_ROLE, TEAM, MANAGER_CHAIN, DIRECT_REPORTS, TEAM_PEERS -> false;
		}).orElse(false);
	}

	private Set<UUID> hiddenIds(UUID personId) {
		return visibility.findAllByPersonId(personId).stream()
				.map(PersonFieldVisibility::getFieldDefinitionId)
				.collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
	}

	private User requireUser(UUID personId) {
		return users.findById(personId).orElseThrow(() -> new UserNotFoundException(personId));
	}

	private static PersonProfileSnapshot snapshot(PersonProfile profile, Set<UUID> hiddenDefinitionIds) {
		List<PersonProfileSnapshot.Link> links = profile.getLinks().stream()
				.map(link -> new PersonProfileSnapshot.Link(link.getId(), link.getType(), link.getLabel(), link.getUrl()))
				.toList();
		return new PersonProfileSnapshot(profile.getPersonId(), profile.getPreferredName(), profile.getPronouns(),
				profile.getLocation(), profile.getTimeZone(), profile.getPhone(), profile.getPhoneDigits(),
				profile.getWorkingPattern(), profile.getResponsibilities(), profile.getSkills(), profile.getExpertise(),
				links, hiddenDefinitionIds, profile.getVersion());
	}
}
