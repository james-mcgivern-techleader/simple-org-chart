package com.jm.simpleorgchart.personprofile;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Complete standard-profile state for administrative and directory assemblers. */
public record PersonProfileSnapshot(
		UUID personId,
		String preferredName,
		String pronouns,
		String location,
		String timeZone,
		String phone,
		String phoneDigits,
		String workingPattern,
		String responsibilities,
		List<String> skills,
		List<String> expertise,
		List<Link> links,
		Set<UUID> hiddenDefinitionIds,
		long version) {

	public PersonProfileSnapshot {
		skills = List.copyOf(skills);
		expertise = List.copyOf(expertise);
		links = List.copyOf(links);
		hiddenDefinitionIds = Set.copyOf(hiddenDefinitionIds);
	}

	public record Link(UUID id, ProfileLinkType type, String label, String url) { }
}
