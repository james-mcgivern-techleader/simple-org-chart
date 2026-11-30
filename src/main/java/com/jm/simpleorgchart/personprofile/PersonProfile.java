package com.jm.simpleorgchart.personprofile;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.jm.simpleorgchart.profilefield.SystemProfileField;

@Entity
@Table(name = "person_profile")
public class PersonProfile {

	private static final int MAX_TAGS = 100;
	private static final int MAX_LINKS = 50;

	@Id
	@Column(name = "person_id", nullable = false, updatable = false)
	private UUID personId;

	@Column(name = "preferred_name", length = 200)
	private String preferredName;
	@Column(length = 200)
	private String pronouns;
	@Column(length = 200)
	private String location;
	@Column(name = "time_zone", length = 100)
	private String timeZone;
	@Column(length = 50)
	private String phone;
	@Column(name = "phone_digits", length = 30)
	private String phoneDigits;
	@Column(name = "working_pattern", length = 200)
	private String workingPattern;
	@Column(length = 2000)
	private String responsibilities;
	@Column(name = "update_marker", nullable = false)
	private long updateMarker;

	@ElementCollection
	@CollectionTable(name = "person_profile_skill", joinColumns = @JoinColumn(name = "person_id"))
	@OrderColumn(name = "display_order")
	@Column(name = "value", nullable = false, length = 200)
	private List<String> skills = new ArrayList<>();

	@ElementCollection
	@CollectionTable(name = "person_profile_expertise", joinColumns = @JoinColumn(name = "person_id"))
	@OrderColumn(name = "display_order")
	@Column(name = "value", nullable = false, length = 200)
	private List<String> expertise = new ArrayList<>();

	@OneToMany(mappedBy = "profile", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("displayOrder ASC")
	private List<PersonProfileLink> links = new ArrayList<>();

	@Version
	@Column(name = "row_version", nullable = false)
	private long version;

	protected PersonProfile() { }

	private PersonProfile(UUID personId) {
		this.personId = Objects.requireNonNull(personId, "Person ID is required");
	}

	public static PersonProfile create(UUID personId) { return new PersonProfile(personId); }

	public void replace(StandardProfileCommand command) {
		NormalizedValues values = normalize(command);
		apply(values);
	}

	public boolean hasEffectiveValues(StandardProfileCommand command) {
		NormalizedValues values = normalize(command);
		validateLinkOwnership(values.links());
		return Objects.equals(preferredName, values.preferredName())
				&& Objects.equals(pronouns, values.pronouns())
				&& Objects.equals(location, values.location())
				&& Objects.equals(timeZone, values.timeZone())
				&& Objects.equals(phone, values.phone())
				&& Objects.equals(workingPattern, values.workingPattern())
				&& Objects.equals(responsibilities, values.responsibilities())
				&& Objects.equals(skills, values.skills())
				&& sameLinks(values.links());
	}

	Set<SystemProfileField> prospectivePopulatedFields(StandardProfileCommand command) {
		NormalizedValues values = normalize(command);
		validateLinkOwnership(values.links());
		Set<SystemProfileField> populated = EnumSet.noneOf(SystemProfileField.class);
		if (values.preferredName() != null) populated.add(SystemProfileField.PREFERRED_NAME);
		if (values.pronouns() != null) populated.add(SystemProfileField.PRONOUNS);
		if (values.location() != null) populated.add(SystemProfileField.LOCATION);
		if (values.timeZone() != null) populated.add(SystemProfileField.TIME_ZONE);
		if (values.phone() != null) populated.add(SystemProfileField.PHONE);
		if (values.workingPattern() != null) populated.add(SystemProfileField.WORKING_PATTERN);
		if (values.responsibilities() != null) populated.add(SystemProfileField.RESPONSIBILITIES);
		if (!values.skills().isEmpty()) populated.add(SystemProfileField.SKILLS);
		if (!values.expertise().isEmpty()) populated.add(SystemProfileField.EXPERTISE);
		if (!values.links().isEmpty()) populated.add(SystemProfileField.LINKS);
		return populated;
	}

	private void apply(NormalizedValues values) {
		validateLinkOwnership(values.links());
		this.preferredName = values.preferredName();
		this.pronouns = values.pronouns();
		this.location = values.location();
		this.timeZone = values.timeZone();
		this.phone = values.phone();
		this.phoneDigits = values.phone() == null ? null : values.phone().replaceAll("\\D", "");
		this.workingPattern = values.workingPattern();
		this.responsibilities = values.responsibilities();
		this.skills = values.skills();
		this.expertise = values.expertise();

		Map<UUID, PersonProfileLink> existingById = linksById();
		Set<UUID> explicitlyRetained = values.links().stream()
				.map(NormalizedLink::id)
				.filter(Objects::nonNull)
				.collect(java.util.stream.Collectors.toSet());
		List<PersonProfileLink> reusableLinks = links.stream()
				.filter(link -> !explicitlyRetained.contains(link.getId()))
				.sorted(Comparator.comparingInt(PersonProfileLink::getDisplayOrder))
				.collect(java.util.stream.Collectors.toCollection(ArrayList::new));
		List<PersonProfileLink> replacement = new ArrayList<>(values.links().size());
		for (int index = 0; index < values.links().size(); index++) {
			NormalizedLink link = values.links().get(index);
			if (link.id() == null) {
				if (reusableLinks.isEmpty()) {
					replacement.add(PersonProfileLink.create(this, link.values(), index));
				}
				else {
					PersonProfileLink reusable = reusableLinks.removeFirst();
					reusable.update(link.values(), index);
					replacement.add(reusable);
				}
			}
			else {
				PersonProfileLink existing = existingById.get(link.id());
				existing.update(link.values(), index);
				replacement.add(existing);
			}
		}
		links.removeIf(link -> !replacement.contains(link));
		for (PersonProfileLink link : replacement) {
			if (!links.contains(link)) links.add(link);
		}
		links.sort(Comparator.comparingInt(PersonProfileLink::getDisplayOrder));
	}

	void touch() {
		updateMarker = Math.incrementExact(updateMarker);
	}

	private boolean sameLinks(List<NormalizedLink> candidateLinks) {
		if (links.size() != candidateLinks.size()) return false;
		List<PersonProfileLink> orderedLinks = links.stream()
				.sorted(Comparator.comparingInt(PersonProfileLink::getDisplayOrder))
				.toList();
		for (int index = 0; index < links.size(); index++) {
			PersonProfileLink current = orderedLinks.get(index);
			NormalizedLink candidate = candidateLinks.get(index);
			if (!Objects.equals(current.getId(), candidate.id())
					|| current.getType() != candidate.values().type()
					|| !Objects.equals(current.getLabel(), candidate.values().label())
					|| !Objects.equals(current.getUrl(), candidate.values().url())) return false;
		}
		return true;
	}

	private NormalizedValues normalize(StandardProfileCommand command) {
		Objects.requireNonNull(command, "Standard profile command is required");
		String normalizedTimeZone = normalizeOptional(command.timeZone(), 100);
		if (normalizedTimeZone != null) validateTimeZone(normalizedTimeZone);
		String normalizedPhone = normalizePhone(command.phone());
		if (command.links().size() > MAX_LINKS) throw new IllegalArgumentException("Profile links must contain at most 50 values");
		List<NormalizedLink> normalizedLinks = new ArrayList<>(command.links().size());
		for (StandardProfileCommand.Link link : command.links()) {
			normalizedLinks.add(new NormalizedLink(link.id(), PersonProfileLink.values(link)));
		}
		return new NormalizedValues(
				normalizeOptional(command.preferredName(), 200), normalizeOptional(command.pronouns(), 200),
				normalizeOptional(command.location(), 200), normalizedTimeZone, normalizedPhone,
				normalizeOptional(command.workingPattern(), 200), normalizeOptional(command.responsibilities(), 2000),
				normalizeTags(command.skills(), "Skills"), normalizeTags(command.expertise(), "Expertise"), normalizedLinks);
	}

	private void validateLinkOwnership(List<NormalizedLink> requestedLinks) {
		Map<UUID, PersonProfileLink> existingById = linksById();
		Set<UUID> requestedIds = new HashSet<>();
		for (NormalizedLink link : requestedLinks) {
			if (link.id() == null) continue;
			if (!requestedIds.add(link.id())) throw new IllegalArgumentException("Profile link IDs must not repeat");
			if (!existingById.containsKey(link.id())) {
				throw new IllegalArgumentException("Profile link ID does not belong to this profile");
			}
		}
	}

	private Map<UUID, PersonProfileLink> linksById() {
		Map<UUID, PersonProfileLink> linksById = new HashMap<>();
		for (PersonProfileLink link : links) {
			linksById.put(link.getId(), link);
		}
		return linksById;
	}

	static String normalizeOptional(String value, int maximumLength) {
		if (value == null) return null;
		String normalized = value.strip();
		if (normalized.isEmpty()) return null;
		if (normalized.codePointCount(0, normalized.length()) > maximumLength) {
			throw new IllegalArgumentException("Profile value exceeds " + maximumLength + " characters");
		}
		return normalized;
	}

	private static void validateTimeZone(String value) {
		if (!ZoneId.getAvailableZoneIds().contains(value)) {
			throw new IllegalArgumentException("Time zone must be a valid IANA zone ID");
		}
	}

	private static String normalizePhone(String value) {
		String normalized = normalizeOptional(value, 50);
		if (normalized == null) return null;
		String digits = normalized.replaceAll("\\D", "");
		boolean grammar = normalized.matches("(?i)^\\+?[0-9(). -]*(?:(?:ext\\.?|x)[ .-]*[0-9(). -]+)?$");
		if (!grammar || digits.length() < 3 || digits.length() > 30) {
			throw new IllegalArgumentException("Phone must contain between 3 and 30 digits and use safe dialling characters");
		}
		return normalized;
	}

	private static List<String> normalizeTags(List<String> values, String label) {
		if (values.size() > MAX_TAGS) throw new IllegalArgumentException(label + " must contain at most 100 values");
		List<String> normalized = new ArrayList<>(values.size());
		Set<String> seen = new LinkedHashSet<>();
		for (String value : values) {
			String tag = normalizeOptional(value, 200);
			if (tag == null) throw new IllegalArgumentException(label + " values are required");
			if (!seen.add(tag.toLowerCase(Locale.ROOT))) {
				throw new IllegalArgumentException(label + " must not contain duplicates ignoring case");
			}
			normalized.add(tag);
		}
		return normalized;
	}

	public UUID getPersonId() { return personId; }
	public String getPreferredName() { return preferredName; }
	public String getPronouns() { return pronouns; }
	public String getLocation() { return location; }
	public String getTimeZone() { return timeZone; }
	public String getPhone() { return phone; }
	public String getPhoneDigits() { return phoneDigits; }
	public String getWorkingPattern() { return workingPattern; }
	public String getResponsibilities() { return responsibilities; }
	public List<String> getSkills() { return List.copyOf(skills); }
	public List<String> getExpertise() { return List.copyOf(expertise); }
	public List<PersonProfileLink> getLinks() { return List.copyOf(links); }
	public long getVersion() { return version; }

	private record NormalizedValues(
			String preferredName,
			String pronouns,
			String location,
			String timeZone,
			String phone,
			String workingPattern,
			String responsibilities,
			List<String> skills,
			List<String> expertise,
			List<NormalizedLink> links) { }

	private record NormalizedLink(UUID id, PersonProfileLink.Values values) { }
}
