package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.ConfirmationReceiptId;
import com.jm.simpleorgchart.importworkflow.ConfirmationFingerprint;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "user_import_confirmation_receipt", uniqueConstraints = @UniqueConstraint(
		name = "uk_user_import_confirmation_receipt_preview", columnNames = "preview_id"))
public class UserImportConfirmationReceipt {

	@EmbeddedId
	private ConfirmationReceiptId id;

	@Column(name = "request_fingerprint", nullable = false, updatable = false)
	private byte[] requestFingerprint;

	@Column(name = "preview_id", nullable = false, updatable = false)
	private UUID previewId;

	@Column(name = "created_users", nullable = false, updatable = false)
	private int createdUsers;

	@Column(name = "updated_users", nullable = false, updatable = false)
	private int updatedUsers;

	@Column(name = "created_job_roles", nullable = false, updatable = false)
	private int createdJobRoles;

	@Column(name = "created_teams", nullable = false, updatable = false)
	private int createdTeams;

	@Column(name = "organisation_revision", nullable = false, updatable = false)
	private long organisationRevision;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected UserImportConfirmationReceipt() {
	}

	private UserImportConfirmationReceipt(UUID actorId, ImportIdempotencyKey key,
			ConfirmationFingerprint fingerprint, UserImportConfirmationResult result, Instant createdAt) {
		this.id = new ConfirmationReceiptId(actorId, Objects.requireNonNull(key, "Idempotency key is required").value());
		this.requestFingerprint = Objects.requireNonNull(fingerprint, "Fingerprint is required").bytes();
		this.previewId = Objects.requireNonNull(result, "Confirmation result is required").previewId();
		this.createdUsers = result.createdUsers();
		this.updatedUsers = result.updatedUsers();
		this.createdJobRoles = result.createdJobRoles();
		this.createdTeams = result.createdTeams();
		this.organisationRevision = result.organisationRevision();
		this.createdAt = Objects.requireNonNull(createdAt, "Creation time is required");
	}

	public static UserImportConfirmationReceipt create(UUID actorId, ImportIdempotencyKey key,
			ConfirmationFingerprint fingerprint, UserImportConfirmationResult result, Instant createdAt) {
		return new UserImportConfirmationReceipt(actorId, key, fingerprint, result, createdAt);
	}

	public ConfirmationReceiptId getId() {
		return id;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public boolean matches(ConfirmationFingerprint fingerprint) {
		return Arrays.equals(requestFingerprint, Objects.requireNonNull(fingerprint, "Fingerprint is required").bytes());
	}

	public UserImportConfirmationResult result() {
		return new UserImportConfirmationResult(previewId, createdUsers, updatedUsers,
				createdJobRoles, createdTeams, organisationRevision);
	}

	@Override
	public boolean equals(Object other) {
		return this == other || other instanceof UserImportConfirmationReceipt receipt
				&& getId() != null && getId().equals(receipt.getId());
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(getId());
	}
}
