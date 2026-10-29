package com.jm.simpleorgchart.userimport;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

public final class UserImportRequest {

	private final byte[] csvBytes;
	private final FirstRow firstRow;
	private final UserImportMappings mappings;
	private final ExistingEmailStrategy existingEmailStrategy;
	private final UUID actorId;
	private final UserImportSnapshot snapshot;

	public UserImportRequest(byte[] csvBytes, UserImportMappings mappings, ExistingEmailStrategy existingEmailStrategy,
			UUID actorId, UserImportSnapshot snapshot) {
		this(csvBytes, FirstRow.HEADER, mappings, existingEmailStrategy, actorId, snapshot);
	}

	public UserImportRequest(byte[] csvBytes, FirstRow firstRow, UserImportMappings mappings,
			ExistingEmailStrategy existingEmailStrategy, UUID actorId, UserImportSnapshot snapshot) {
		this.csvBytes = Arrays.copyOf(Objects.requireNonNull(csvBytes, "CSV bytes are required"), csvBytes.length);
		this.firstRow = Objects.requireNonNull(firstRow, "First row mode is required");
		this.mappings = Objects.requireNonNull(mappings, "Mappings are required");
		this.existingEmailStrategy = Objects.requireNonNull(existingEmailStrategy, "Existing email strategy is required");
		this.actorId = Objects.requireNonNull(actorId, "Actor ID is required");
		this.snapshot = Objects.requireNonNull(snapshot, "Snapshot is required");
		if (snapshot.users().stream().noneMatch(user -> actorId.equals(user.id()))) {
			throw new IllegalArgumentException("Actor must exist in the snapshot");
		}
	}

	public byte[] csvBytes() {
		return Arrays.copyOf(csvBytes, csvBytes.length);
	}

	public FirstRow firstRow() {
		return firstRow;
	}

	public UserImportMappings mappings() {
		return mappings;
	}

	public ExistingEmailStrategy existingEmailStrategy() {
		return existingEmailStrategy;
	}

	public UUID actorId() {
		return actorId;
	}

	public UserImportSnapshot snapshot() {
		return snapshot;
	}

	@Override
	public boolean equals(Object other) {
		if (this == other) {
			return true;
		}
		if (!(other instanceof UserImportRequest request)) {
			return false;
		}
		return Arrays.equals(csvBytes, request.csvBytes)
				&& firstRow == request.firstRow
				&& mappings.equals(request.mappings)
				&& existingEmailStrategy == request.existingEmailStrategy
				&& actorId.equals(request.actorId)
				&& snapshot.equals(request.snapshot);
	}

	@Override
	public int hashCode() {
		return 31 * Objects.hash(firstRow, mappings, existingEmailStrategy, actorId, snapshot) + Arrays.hashCode(csvBytes);
	}
}
