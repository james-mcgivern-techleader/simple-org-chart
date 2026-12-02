package com.jm.simpleorgchart.history;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Permanent versioned checkpoint contract, sharing the strict scalar/custom-value rules of events. */
@Component
public final class OrganisationHistoryStateCodec {

	private static final JsonMapper JSON = OrganisationHistoryEventCodec.wireMapper();

	public String encode(OrganisationHistoryState state) {
		String canonical = JSON.writeValueAsString(new Checkpoint(1, Objects.requireNonNull(state)));
		checkSize(canonical);
		return canonical;
	}

	public OrganisationHistoryState decode(String canonicalJson) {
		checkSize(canonicalJson);
		try {
			var checkpoint = JSON.readValue(canonicalJson, Checkpoint.class);
			if (checkpoint == null || checkpoint.schemaVersion() != 1 || checkpoint.state() == null) {
				throw new IllegalArgumentException("Unsupported or invalid history checkpoint");
			}
			return checkpoint.state();
		}
		catch (JacksonException exception) { throw new IllegalArgumentException("Invalid history checkpoint", exception); }
	}

	private static void checkSize(String value) {
		if (value == null || value.length() > OrganisationHistoryStore.MAX_CHECKPOINT_BYTES
				|| value.getBytes(StandardCharsets.UTF_8).length > OrganisationHistoryStore.MAX_CHECKPOINT_BYTES) {
			throw new IllegalArgumentException("History checkpoint exceeds its storage limit or is missing");
		}
	}

	private record Checkpoint(int schemaVersion, OrganisationHistoryState state) { }
}
