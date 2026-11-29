package com.jm.simpleorgchart.profilefield;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

public enum SystemProfileField {

	FULL_NAME(1, "fullName", "Full name", "IDENTITY", SystemFieldShape.SCALAR_TEXT, false),
	PREFERRED_NAME(2, "preferredName", "Preferred name", "IDENTITY", SystemFieldShape.SCALAR_TEXT, true),
	PRONOUNS(3, "pronouns", "Pronouns", "IDENTITY", SystemFieldShape.SCALAR_TEXT, true),
	EMAIL(4, "email", "Email", "CONTACT", SystemFieldShape.SCALAR_TEXT, true),
	SUPPLIER_NAME(5, "supplierName", "Supplier name", "EMPLOYMENT", SystemFieldShape.SCALAR_TEXT, true),
	PHOTO(6, "photo", "Photo", "IDENTITY", SystemFieldShape.PHOTO, true),
	LOCATION(7, "location", "Location", "AVAILABILITY", SystemFieldShape.SCALAR_TEXT, true),
	TIME_ZONE(8, "timeZone", "Time zone", "AVAILABILITY", SystemFieldShape.SCALAR_TEXT, true),
	PHONE(9, "phone", "Phone", "CONTACT", SystemFieldShape.SCALAR_TEXT, true),
	WORKING_PATTERN(10, "workingPattern", "Working pattern", "AVAILABILITY", SystemFieldShape.SCALAR_TEXT, true),
	RESPONSIBILITIES(11, "responsibilities", "Responsibilities", "PROFILE", SystemFieldShape.SCALAR_TEXT, true),
	SKILLS(12, "skills", "Skills", "PROFILE", SystemFieldShape.TAG_LIST, true),
	EXPERTISE(13, "expertise", "Expertise", "PROFILE", SystemFieldShape.TAG_LIST, true),
	LINKS(14, "links", "Links", "PROFILE", SystemFieldShape.LINK_LIST, true),
	JOB_ROLE(15, "jobRole", "Job role", "ORGANISATION", SystemFieldShape.STRUCTURAL_REFERENCE, false),
	TEAM(16, "team", "Team", "ORGANISATION", SystemFieldShape.STRUCTURAL_REFERENCE, false),
	MANAGER_CHAIN(17, "managerChain", "Manager chain", "ORGANISATION", SystemFieldShape.STRUCTURAL_COLLECTION, false),
	DIRECT_REPORTS(18, "directReports", "Direct reports", "ORGANISATION", SystemFieldShape.STRUCTURAL_COLLECTION, false),
	TEAM_PEERS(19, "teamPeers", "Team peers", "ORGANISATION", SystemFieldShape.STRUCTURAL_COLLECTION, false);

	private static final Map<UUID, SystemProfileField> BY_ID = Arrays.stream(values())
			.collect(Collectors.toUnmodifiableMap(SystemProfileField::id, field -> field));

	private final UUID id;
	private final String stableKey;
	private final String label;
	private final String displaySection;
	private final SystemFieldShape shape;
	private final boolean userHideable;

	SystemProfileField(
			int seedId,
			String stableKey,
			String label,
			String displaySection,
			SystemFieldShape shape,
			boolean userHideable) {
		this.id = new UUID(0, seedId);
		this.stableKey = stableKey;
		this.label = label;
		this.displaySection = displaySection;
		this.shape = shape;
		this.userHideable = userHideable;
	}

	public UUID id() {
		return id;
	}

	public String stableKey() {
		return stableKey;
	}

	public String label() {
		return label;
	}

	public String displaySection() {
		return displaySection;
	}

	public int displayOrder() {
		return ordinal() + 1;
	}

	public SystemFieldShape shape() {
		return shape;
	}

	public boolean userHideable() {
		return userHideable;
	}

	public static Optional<SystemProfileField> fromId(UUID id) {
		return Optional.ofNullable(BY_ID.get(id));
	}

	public static Comparator<SystemProfileField> displayOrderComparator() {
		return Comparator.comparingInt(SystemProfileField::displayOrder);
	}
}
