package com.jm.simpleorgchart.personprofile;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
		Objects.requireNonNull(command, "Standard profile command is required");
		String normalizedTimeZone = normalizeOptional(command.timeZone(), 100);
		if (normalizedTimeZone != null) validateTimeZone(normalizedTimeZone);
		String normalizedPhone = normalizePhone(command.phone());
		this.preferredName = normalizeOptional(command.preferredName(), 200);
		this.pronouns = normalizeOptional(command.pronouns(), 200);
		this.location = normalizeOptional(command.location(), 200);
		this.timeZone = normalizedTimeZone;
		this.phone = normalizedPhone;
		this.phoneDigits = normalizedPhone == null ? null : normalizedPhone.replaceAll("\\D", "");
		this.workingPattern = normalizeOptional(command.workingPattern(), 200);
		this.responsibilities = normalizeOptional(command.responsibilities(), 2000);
		this.skills = normalizeTags(command.skills(), "Skills");
		this.expertise = normalizeTags(command.expertise(), "Expertise");
		this.links.clear();
		if (command.links().size() > MAX_LINKS) throw new IllegalArgumentException("Profile links must contain at most 50 values");
		for (int index = 0; index < command.links().size(); index++) {
			this.links.add(PersonProfileLink.from(this, command.links().get(index), index));
		}
	}

	public boolean hasEffectiveValues(StandardProfileCommand command) {
		PersonProfile candidate = create(personId);
		candidate.replace(command);
		return Objects.equals(preferredName, candidate.preferredName)
				&& Objects.equals(pronouns, candidate.pronouns)
				&& Objects.equals(location, candidate.location)
				&& Objects.equals(timeZone, candidate.timeZone)
				&& Objects.equals(phone, candidate.phone)
				&& Objects.equals(workingPattern, candidate.workingPattern)
				&& Objects.equals(responsibilities, candidate.responsibilities)
				&& Objects.equals(skills, candidate.skills)
				&& sameLinks(candidate.links);
	}

	void touch() {
		updateMarker = Math.incrementExact(updateMarker);
	}

	private boolean sameLinks(List<PersonProfileLink> candidateLinks) {
		if (links.size() != candidateLinks.size()) return false;
		for (int index = 0; index < links.size(); index++) {
			PersonProfileLink current = links.get(index);
			PersonProfileLink candidate = candidateLinks.get(index);
			if (!Objects.equals(current.getId(), candidate.getId())
					|| current.getType() != candidate.getType()
					|| !Objects.equals(current.getLabel(), candidate.getLabel())
					|| !Objects.equals(current.getUrl(), candidate.getUrl())) return false;
		}
		return true;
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
}
