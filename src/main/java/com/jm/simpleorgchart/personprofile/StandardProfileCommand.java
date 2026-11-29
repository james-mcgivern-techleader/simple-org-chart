package com.jm.simpleorgchart.personprofile;

import java.util.List;
import java.util.UUID;

public record StandardProfileCommand(
		String preferredName,
		String pronouns,
		String location,
		String timeZone,
		String phone,
		String workingPattern,
		String responsibilities,
		List<String> skills,
		List<String> expertise,
		List<Link> links) {

	public StandardProfileCommand {
		skills = skills == null ? List.of() : List.copyOf(skills);
		expertise = expertise == null ? List.of() : List.copyOf(expertise);
		links = links == null ? List.of() : List.copyOf(links);
	}

	public record Link(UUID id, ProfileLinkType type, String label, String url) { }
}
