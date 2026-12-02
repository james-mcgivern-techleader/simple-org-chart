package com.jm.simpleorgchart.history;

import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import com.jm.simpleorgchart.personprofile.CustomProfileValue;
import com.jm.simpleorgchart.personprofile.ProfileLinkType;
import com.jm.simpleorgchart.profilefield.CustomFieldType;
import com.jm.simpleorgchart.profilefield.ProfileFieldOrigin;
import com.jm.simpleorgchart.profilefield.SystemFieldShape;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.SupplierNames;
import com.jm.simpleorgchart.user.UserOnboardingState;
import com.jm.simpleorgchart.user.UserRole;

/** Complete semantic state, excluding persistence versions and photo bytes. */
public record OrganisationHistoryState(
		CompletedSetup setup,
		List<Person> people,
		List<Position> positions,
		List<Team> teams,
		List<JobRole> jobRoles,
		List<FieldDefinition> fieldDefinitions) {

	public OrganisationHistoryState {
		require(setup, "Completed setup");
		people = canonical(people, Person::id);
		positions = canonical(positions, Position::id);
		teams = canonical(teams, Team::id);
		jobRoles = canonical(jobRoles, JobRole::id);
		fieldDefinitions = canonical(fieldDefinitions, FieldDefinition::id);
		Set<UUID> positionIds = ids(positions, Position::id);
		Set<UUID> teamIds = ids(teams, Team::id);
		Set<UUID> roleIds = ids(jobRoles, JobRole::id);
		Set<UUID> occupied = new HashSet<>();
		Set<String> emails = new HashSet<>();
		Set<UUID> linkIds = new HashSet<>();
		Map<UUID, FieldDefinition> definitions = new HashMap<>();
		Set<UUID> optionIds = new HashSet<>();
		Set<String> keys = new HashSet<>();
		for (FieldDefinition definition : fieldDefinitions) {
			definitions.put(definition.id(), definition);
			unique(keys, definition.stableKey(), "field stable key");
			for (FieldOption option : definition.options()) unique(optionIds, option.id(), "option ID");
		}
		for (Person person : people) {
			unique(emails, person.email().value(), "email");
			if (person.positionId() != null) {
				reference(positionIds, person.positionId(), "Person position");
				unique(occupied, person.positionId(), "position occupancy");
			}
			if (person.profile() != null) {
				for (ProfileLink link : person.profile().links()) unique(linkIds, link.id(), "profile link ID");
			}
			for (HiddenField hidden : person.hiddenFields()) reference(definitions.keySet(), hidden.definitionId(), "Hidden field");
			for (CustomProfileValue value : person.customValues()) validateValue(value, definitions);
		}
		for (Position position : positions) {
			if (position.managerPositionId() != null) reference(positionIds, position.managerPositionId(), "Manager position");
			if (position.teamId() != null) reference(teamIds, position.teamId(), "Position team");
			reference(roleIds, position.jobRoleId(), "Position job role");
		}
		validateReportingLines(positions);
	}

	/** IDs are setup provenance, not live foreign keys once setup has completed. */
	public record CompletedSetup(UUID ownerUserId, UUID jobRoleId, UUID teamId) {
		public CompletedSetup {
			require(ownerUserId, "Setup owner");
			require(jobRoleId, "Setup job role");
		}
	}

	/** A person aggregate includes everything removed by person deletion. */
	public record Person(
			UUID id, String fullName, EmailAddress email, UUID positionId, String supplierName,
			Set<UserRole> roles, UserOnboardingState onboardingState, StandardProfile profile,
			List<CustomProfileValue> customValues, List<HiddenField> hiddenFields, PhotoDigest photo) {
		public Person {
			require(id, "Person ID");
			require(fullName, "Person name");
			if (fullName.isBlank()) throw new IllegalArgumentException("Person name must not be blank");
			require(email, "Person email");
			supplierName = SupplierNames.normalize(supplierName);
			require(roles, "Person roles");
			if (!roles.contains(UserRole.USER) || roles.stream().anyMatch(role -> role == null)) {
				throw new IllegalArgumentException("Person roles must include USER and contain no nulls");
			}
			roles = Collections.unmodifiableSet(EnumSet.copyOf(roles));
			require(onboardingState, "Onboarding state");
			if (positionId == null && onboardingState != UserOnboardingState.PROVISIONED) {
				throw new IllegalArgumentException("Only provisioned people may lack a position");
			}
			customValues = canonical(customValues, CustomProfileValue::definitionId);
			hiddenFields = canonical(hiddenFields, HiddenField::definitionId);
		}
	}

	public record Position(UUID id, UUID managerPositionId, UUID teamId, UUID jobRoleId) {
		public Position {
			require(id, "Position ID");
			require(jobRoleId, "Position job role");
		}
	}

	public record Team(UUID id, String name, String colour) {
		public Team {
			require(id, "Team ID");
			name = text(name, "Team name");
			colour = text(colour, "Team colour").toLowerCase(Locale.ROOT);
			if (!colour.matches("#[0-9a-f]{6}")) throw new IllegalArgumentException("Team colour must be a hex colour");
		}
	}

	public record JobRole(UUID id, String name) {
		public JobRole {
			require(id, "Job role ID");
			name = text(name, "Job role name");
		}
	}

	public record StandardProfile(
			String preferredName, String pronouns, String location, String timeZone, String phone, String phoneDigits,
			String workingPattern, String responsibilities, List<String> skills, List<String> expertise, List<ProfileLink> links) {
		public StandardProfile {
			skills = List.copyOf(skills);
			expertise = List.copyOf(expertise);
			links = canonical(links, ProfileLink::id);
		}
	}

	public record ProfileLink(UUID id, ProfileLinkType type, String label, String url, int displayOrder) {
		public ProfileLink {
			require(id, "Profile link ID");
			require(type, "Profile link type");
			label = text(label, "Profile link label");
			url = text(url, "Profile link URL");
			order(displayOrder);
		}
	}

	public record FieldDefinition(
			UUID id, String stableKey, ProfileFieldOrigin origin, SystemFieldShape systemFieldShape, CustomFieldType customFieldType,
			String label, String helpText, String displaySection, int displayOrder, boolean active, boolean userHideable,
			boolean keyLocked, boolean typeLocked, boolean hideabilityLocked, boolean deletionLocked, List<FieldOption> options) {
		public FieldDefinition {
			require(id, "Field ID");
			stableKey = text(stableKey, "Field stable key");
			require(origin, "Field origin");
			if (origin == ProfileFieldOrigin.SYSTEM && (systemFieldShape == null || customFieldType != null)
					|| origin == ProfileFieldOrigin.CUSTOM && (systemFieldShape != null || customFieldType == null)) {
				throw new IllegalArgumentException("Field shape must match its origin");
			}
			label = text(label, "Field label");
			helpText = optional(helpText);
			displaySection = text(displaySection, "Field section");
			order(displayOrder);
			options = canonical(options, FieldOption::id);
			if (!options.isEmpty() && customFieldType != CustomFieldType.SINGLE_SELECT && customFieldType != CustomFieldType.MULTI_SELECT) {
				throw new IllegalArgumentException("Only select fields have options");
			}
		}
	}

	public record FieldOption(UUID id, String label, int displayOrder, boolean active) {
		public FieldOption {
			require(id, "Option ID");
			label = text(label, "Option label");
			order(displayOrder);
		}
	}

	public record HiddenField(UUID definitionId) {
		public HiddenField { require(definitionId, "Hidden field definition ID"); }
	}

	public record PhotoDigest(String sha256) {
		public PhotoDigest {
			if (sha256 == null || !sha256.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Photo digest must be lowercase SHA-256");
		}
	}

	private static void validateReportingLines(List<Position> positions) {
		Map<UUID, UUID> managers = new HashMap<>();
		for (Position position : positions) managers.put(position.id(), position.managerPositionId());
		Set<UUID> complete = new HashSet<>();
		for (Position position : positions) {
			Set<UUID> path = new HashSet<>();
			UUID next = position.id();
			while (next != null && !complete.contains(next)) {
				if (!path.add(next)) throw new IllegalArgumentException("Position reporting lines must not contain cycles");
				next = managers.get(next);
			}
			complete.addAll(path);
		}
	}

	private static void validateValue(CustomProfileValue value, Map<UUID, FieldDefinition> definitions) {
		FieldDefinition definition = definitions.get(value.definitionId());
		if (definition == null || definition.origin() != ProfileFieldOrigin.CUSTOM || definition.customFieldType() != value.type()) {
			throw new IllegalArgumentException("Custom value must match an existing custom definition");
		}
		Set<UUID> options = ids(definition.options(), FieldOption::id);
		switch (value) {
			case CustomProfileValue.SingleSelect selected -> reference(options, selected.optionId(), "Selected option");
			case CustomProfileValue.MultiSelect selected -> {
				Set<UUID> seen = new HashSet<>();
				for (UUID option : selected.optionIds()) {
					reference(options, option, "Selected option");
					unique(seen, option, "selected option");
				}
			}
			case CustomProfileValue.ShortText v -> require(v.value(), "Custom text");
			case CustomProfileValue.LongText v -> require(v.value(), "Custom text");
			case CustomProfileValue.Decimal v -> require(v.value(), "Custom decimal");
			case CustomProfileValue.CalendarDate v -> require(v.value(), "Custom date");
			case CustomProfileValue.HttpsUrl v -> require(v.value(), "Custom URL");
			case CustomProfileValue.Email v -> require(v.value(), "Custom email");
			case CustomProfileValue.Phone v -> { require(v.value(), "Custom phone"); require(v.digits(), "Phone digits"); }
			case CustomProfileValue.BooleanValue ignored -> { }
		}
	}

	private static <T> List<T> canonical(List<T> values, Function<T, UUID> id) {
		List<T> copy = List.copyOf(require(values, "Collection"));
		ids(copy, id);
		return copy.stream().sorted(Comparator.comparing(id)).toList();
	}

	private static <T> Set<UUID> ids(List<T> values, Function<T, UUID> id) {
		Set<UUID> result = new HashSet<>();
		for (T value : values) unique(result, require(id.apply(value), "ID"), "ID");
		return result;
	}

	private static <T> void unique(Set<T> values, T value, String label) {
		if (!values.add(value)) throw new IllegalArgumentException("Duplicate " + label);
	}

	private static void reference(Set<UUID> ids, UUID value, String label) {
		if (value == null || !ids.contains(value)) throw new IllegalArgumentException(label + " must exist");
	}

	private static <T> T require(T value, String label) {
		if (value == null) throw new IllegalArgumentException(label + " is required");
		return value;
	}

	private static String text(String value, String label) { return require(optional(value), label); }
	private static String optional(String value) { return value == null || value.isBlank() ? null : value.strip(); }
	private static void order(int order) {
		if (order < 0) throw new IllegalArgumentException("Display order must not be negative");
	}
}
