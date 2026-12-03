package com.jm.simpleorgchart.personprofile;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.directory.DirectorySearchRefreshService;
import com.jm.simpleorgchart.profilefield.ProfileFieldCatalogue;
import com.jm.simpleorgchart.profilefield.ProfileFieldDefinition;
import com.jm.simpleorgchart.profilefield.SystemProfileField;
import com.jm.simpleorgchart.setup.OrganisationWrite;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserNotFoundException;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.history.*;

@Service
@Transactional(readOnly = true)
public class PersonProfileService {

	private final DirectorySearchRefreshService searchRefresh;

	private final PersonProfileRepository profiles;
	private final PersonPhotoRepository photos;
	private final PersonFieldVisibilityRepository visibility;
	private final ProfileFieldCatalogue catalogue;
	private final UserRepository users;
	private final OrganisationWriteGuard organisationWriteGuard;
	private final PersonHistorySnapshotReader history;

	public PersonProfileService(
			PersonProfileRepository profiles,
			PersonFieldVisibilityRepository visibility,
			ProfileFieldCatalogue catalogue,
			UserRepository users,
			OrganisationWriteGuard organisationWriteGuard,
			DirectorySearchRefreshService searchRefresh, PersonPhotoRepository photos, PersonHistorySnapshotReader history) {
		this.history=history;
		this.photos = photos;
		this.searchRefresh = searchRefresh;
		this.profiles = Objects.requireNonNull(profiles, "Person profile repository is required");
		this.visibility = Objects.requireNonNull(visibility, "Person field visibility repository is required");
		this.catalogue = Objects.requireNonNull(catalogue, "Profile field catalogue is required");
		this.users = Objects.requireNonNull(users, "User repository is required");
		this.organisationWriteGuard = Objects.requireNonNull(organisationWriteGuard, "Organisation write guard is required");
	}

	public PersonProfileSnapshot read(UUID personId) {
		requireUser(personId);
		var stored=profiles.findById(personId);
		var profile=stored.orElseGet(() -> PersonProfile.create(personId));
		return snapshot(profile,hiddenIds(personId),stored.isPresent()?profile.getVersion():profiles.absentVersion(personId));
	}

	@Transactional
	public PersonProfileSnapshot getOrCreate(UUID personId) {
		organisationWriteGuard.lock();
		return read(personId);
	}

	@Transactional
	public PersonProfileSnapshot replaceStandard(
			OrganisationChangeContext context, UUID personId, StandardProfileCommand command, Set<UUID> hiddenDefinitionIds, long expectedVersion) {
		Objects.requireNonNull(personId, "Person ID is required");
		Objects.requireNonNull(command, "Standard profile command is required");
		return replace(context, personId, command, hiddenDefinitionIds, expectedVersion, Set.of(), null, false);
	}

	@Transactional
	public PersonProfileSnapshot replaceDocument(OrganisationChangeContext context, UUID personId, StandardProfileCommand command, Set<UUID> hiddenDefinitionIds,
			long expectedVersion, Set<UUID> populatedCustomIds, String supplierName) {
		return replace(context, personId, command, hiddenDefinitionIds, expectedVersion, populatedCustomIds, supplierName, true);
	}

	private PersonProfileSnapshot replace(OrganisationChangeContext context, UUID personId, StandardProfileCommand command, Set<UUID> hiddenDefinitionIds,
			long expectedVersion, Set<UUID> populatedCustomIds, String supplierName, boolean includesSupplierChange) {
		Set<UUID> requestedHidden = hiddenDefinitionIds == null ? Set.of() : Set.copyOf(hiddenDefinitionIds);
		OrganisationWrite write = organisationWriteGuard.lock(context);
		var before=history.read(personId);
		var stored=profiles.findById(personId);
		PersonProfile profile = stored.orElseGet(() -> {
			requireUser(personId);
			return PersonProfile.create(personId);
		});
		long version=stored.isPresent()?profile.getVersion():profiles.absentVersion(personId);
		if (version != expectedVersion) throw new IllegalStateException("Profile version does not match");

		User user = requireUser(personId);
		validateHiddenDefinitionIds(requestedHidden, profile, command, user, populatedCustomIds,
				includesSupplierChange ? supplierName : user.getSupplierName());
		Set<UUID> currentHidden = hiddenIds(personId);
		boolean valuesChanged = !profile.hasEffectiveValues(command);
		boolean visibilityChanged = !currentHidden.equals(requestedHidden);
		if (!valuesChanged && !visibilityChanged) return snapshot(profile, currentHidden,version);

		if (valuesChanged) profile.replace(command);
		if (visibilityChanged) {
			visibility.deleteByPersonId(personId);
			visibility.saveAll(requestedHidden.stream().map(id -> PersonFieldVisibility.hidden(personId, id)).toList());
			if (!valuesChanged) profile.touch();
		}
		profile=profiles.saveAndFlush(profile);
		searchRefresh.refreshPerson(personId);
		var afterSnapshot=history.read(personId);PersonHistorySnapshotReader.recordProfile(write,before,afterSnapshot,history.displayArguments(before,afterSnapshot));
		return snapshot(profile, requestedHidden);
	}

	public void validateDocument(UUID personId, StandardProfileCommand command, Set<UUID> hiddenIds, Set<UUID> customIds, String supplierName) {
		PersonProfile profile = profiles.findById(personId).orElseGet(() -> PersonProfile.create(personId));
		profile.hasEffectiveValues(command);
		validateHiddenDefinitionIds(hiddenIds, profile, command, requireUser(personId), customIds, supplierName);
	}

	@Transactional
	public void touch(OrganisationChangeContext context, UUID personId) {
		OrganisationWrite write = organisationWriteGuard.lock(context);
		var before=history.read(personId);
		PersonProfile profile = profiles.findById(personId).orElseGet(()->profiles.saveAndFlush(PersonProfile.create(personId)));
		profile.touch();
		profiles.flush();
		var afterSnapshot=history.read(personId);PersonHistorySnapshotReader.recordProfile(write,before,afterSnapshot,history.displayArguments(before,afterSnapshot));
	}

	private void validateHiddenDefinitionIds(
			Set<UUID> requestedHidden, PersonProfile profile, StandardProfileCommand command, User user, Set<UUID> customIds, String supplierName) {
		Set<SystemProfileField> populatedFields = profile.prospectivePopulatedFields(command);
		if (photos.existsById(user.getId())) populatedFields.add(SystemProfileField.PHOTO);
		for (UUID definitionId : requestedHidden) {
			ProfileFieldDefinition definition = catalogue.require(Objects.requireNonNull(definitionId,
					"Profile field definition ID is required"));
			if (!definition.isActive()) throw new IllegalArgumentException("Profile field is not active");
			if (!definition.isUserHideable()) throw new IllegalArgumentException("Profile field is not user-hideable");
			if (!(customIds.contains(definitionId) || (definitionId.equals(SystemProfileField.SUPPLIER_NAME.id())
					? supplierName != null : isPopulated(definitionId, populatedFields, user)))) {
				throw new IllegalArgumentException("Profile field does not have a populated value");
			}
		}
	}

	private static boolean isPopulated(UUID definitionId, Set<SystemProfileField> populatedFields, User user) {
		return SystemProfileField.fromId(definitionId).map(field -> switch (field) {
			case EMAIL -> user.getEmail() != null;
			case SUPPLIER_NAME -> user.getSupplierName() != null;
			case FULL_NAME, JOB_ROLE, TEAM, MANAGER_CHAIN, DIRECT_REPORTS, TEAM_PEERS -> false;
			default -> populatedFields.contains(field);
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
		return snapshot(profile,hiddenDefinitionIds,profile.getVersion());
	}

	private static PersonProfileSnapshot snapshot(PersonProfile profile, Set<UUID> hiddenDefinitionIds,long version) {
		List<PersonProfileSnapshot.Link> links = profile.getLinks().stream()
				.map(link -> new PersonProfileSnapshot.Link(link.getId(), link.getType(), link.getLabel(), link.getUrl()))
				.toList();
		return new PersonProfileSnapshot(profile.getPersonId(), profile.getPreferredName(), profile.getPronouns(),
				profile.getLocation(), profile.getTimeZone(), profile.getPhone(), profile.getPhoneDigits(),
				profile.getWorkingPattern(), profile.getResponsibilities(), profile.getSkills(), profile.getExpertise(),
				links, hiddenDefinitionIds, version);
	}
}
