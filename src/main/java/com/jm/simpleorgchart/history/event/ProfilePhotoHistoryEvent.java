package com.jm.simpleorgchart.history.event;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import com.jm.simpleorgchart.history.HistorySubject;
import com.jm.simpleorgchart.history.OrganisationHistoryEvent;
import com.jm.simpleorgchart.history.OrganisationHistoryState.Person;
import com.jm.simpleorgchart.history.OrganisationHistoryState.PhotoDigest;

/** Photo transitions retain metadata only; bytes belong to the later blob store. */
public sealed interface ProfilePhotoHistoryEvent extends OrganisationHistoryEvent
		permits ProfilePhotoHistoryEvent.Added, ProfilePhotoHistoryEvent.Replaced, ProfilePhotoHistoryEvent.Deleted {
	int MAX_PROCESSED_BYTES = 192 * 1024;
	record PhotoReference(PhotoDigest digest, int processedByteSize) {
		public PhotoReference {
			Objects.requireNonNull(digest, "Photo digest is required");
			if (processedByteSize < 1 || processedByteSize > MAX_PROCESSED_BYTES) throw new IllegalArgumentException("Photo processed byte size is invalid");
		}
	}
	Person previous();
	Person current();
	@Override default int schemaVersion() { return 1; }
	@Override default HistorySubject subject() { return new HistorySubject("person", current().id(), current().fullName()); }

	record Added(Person previous, Person current, PhotoReference currentPhoto, Map<String, String> displayArguments) implements ProfilePhotoHistoryEvent {
		public Added { validate(previous, current); if (previous.photo() != null || !currentPhoto.digest().equals(current.photo())) throw new IllegalArgumentException("Photo add snapshots do not match"); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile.photo-added"; }
		@Override public Deleted inverse() { return new Deleted(current, previous, currentPhoto, displayArguments); }
	}
	record Replaced(Person previous, Person current, PhotoReference previousPhoto, PhotoReference currentPhoto, Map<String, String> displayArguments) implements ProfilePhotoHistoryEvent {
		public Replaced { validate(previous, current); if (!previousPhoto.digest().equals(previous.photo()) || !currentPhoto.digest().equals(current.photo())) throw new IllegalArgumentException("Photo replacement snapshots do not match"); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile.photo-replaced"; }
		@Override public Replaced inverse() { return new Replaced(current, previous, currentPhoto, previousPhoto, displayArguments); }
	}
	record Deleted(Person previous, Person current, PhotoReference previousPhoto, Map<String, String> displayArguments) implements ProfilePhotoHistoryEvent {
		public Deleted { validate(previous, current); if (!previousPhoto.digest().equals(previous.photo()) || current.photo() != null) throw new IllegalArgumentException("Photo delete snapshots do not match"); displayArguments = arguments(displayArguments); }
		@Override public String stableType() { return "profile.photo-deleted"; }
		@Override public Added inverse() { return new Added(current, previous, previousPhoto, displayArguments); }
	}

	private static void validate(Person previous, Person current) {
		Objects.requireNonNull(previous, "Previous snapshot is required"); Objects.requireNonNull(current, "Current snapshot is required");
		if (!previous.id().equals(current.id())) throw new IllegalArgumentException("Snapshot identity must not change");
		Person expected = new Person(previous.id(), previous.fullName(), previous.email(), previous.positionId(), previous.supplierName(), previous.roles(), previous.onboardingState(), previous.profile(), previous.customValues(), previous.hiddenFields(), current.photo());
		if (!expected.equals(current)) throw new IllegalArgumentException("Change includes unrelated person fields");
	}
	private static Map<String, String> arguments(Map<String, String> values) { return Collections.unmodifiableMap(new TreeMap<>(Map.copyOf(values))); }
}
