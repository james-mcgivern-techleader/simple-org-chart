package com.jm.simpleorgchart.importworkflow;

import java.util.Objects;

public final class ImportProtocolException extends RuntimeException {

	private final ImportType importType;
	private final ImportProtocolFailure failure;

	private ImportProtocolException(ImportType importType, ImportProtocolFailure failure) {
		super(message(importType, failure));
		this.importType = Objects.requireNonNull(importType, "Import type is required");
		this.failure = Objects.requireNonNull(failure, "Import protocol failure is required");
	}

	public static ImportProtocolException of(ImportType importType, ImportProtocolFailure failure) {
		return new ImportProtocolException(importType, failure);
	}

	public ImportType importType() {
		return importType;
	}

	public ImportProtocolFailure failure() {
		return failure;
	}

	private static String message(ImportType importType, ImportProtocolFailure failure) {
		Objects.requireNonNull(importType, "Import type is required");
		Objects.requireNonNull(failure, "Import protocol failure is required");
		return switch (failure) {
			case DRAFT_NOT_FOUND -> importType.displayName() + " draft was not found";
			case PREVIEW_NOT_FOUND -> importType.displayName() + " preview was not found";
			case WORKFLOW_CHANGED -> importType.displayName() + " workflow changed";
			case PRECONDITION_FAILED -> importType.displayName() + " confirmation precondition failed";
			case PREVIEW_NOT_CONFIRMABLE -> importType.displayName() + " preview is not confirmable";
			case IDEMPOTENCY_KEY_REUSED -> importType.displayName() + " idempotency key has already been used";
			case IF_MATCH_REQUIRED -> "If-Match is required";
			case DRAFT_INVALID -> importType.displayName() + " draft is invalid";
			case CONFIRMATION_FAILED -> importType.displayName() + " confirmation failed";
		};
	}
}
