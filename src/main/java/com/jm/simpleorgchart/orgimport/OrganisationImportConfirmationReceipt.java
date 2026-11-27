package com.jm.simpleorgchart.orgimport;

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
@Table(name = "organisation_import_confirmation_receipt", uniqueConstraints = @UniqueConstraint(
		name = "uk_organisation_import_confirmation_receipt_preview", columnNames = "preview_id"))
public class OrganisationImportConfirmationReceipt {

	@EmbeddedId
	private ConfirmationReceiptId id;

	@Column(name = "request_fingerprint", nullable = false, updatable = false)
	private byte[] requestFingerprint;

	@Column(name = "preview_id", nullable = false, updatable = false)
	private UUID previewId;

	@Column(name = "created_people", nullable = false, updatable = false)
	private int createdPeople;

	@Column(name = "updated_people", nullable = false, updatable = false)
	private int updatedPeople;

	@Column(name = "created_positions", nullable = false, updatable = false)
	private int createdPositions;
	@Column(name = "updated_positions", nullable = false, updatable = false)
	private int updatedPositions;
	@Column(name = "vacant_positions", nullable = false, updatable = false)
	private int vacantPositions;

	@Column(name = "created_job_roles", nullable = false, updatable = false)
	private int createdJobRoles;

	@Column(name = "created_teams", nullable = false, updatable = false)
	private int createdTeams;

	@Column(name = "recoloured_teams", nullable = false, updatable = false)
	private int recolouredTeams;

	@Column(name = "organisation_revision", nullable = false, updatable = false)
	private long organisationRevision;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected OrganisationImportConfirmationReceipt() {
	}

	private OrganisationImportConfirmationReceipt(UUID actorId, ImportIdempotencyKey key,
			ConfirmationFingerprint fingerprint, OrganisationImportConfirmationResult result, Instant createdAt) {
		this.id = new ConfirmationReceiptId(actorId, Objects.requireNonNull(key, "Idempotency key is required").value());
		this.requestFingerprint = Objects.requireNonNull(fingerprint, "Fingerprint is required").bytes();
		this.previewId = Objects.requireNonNull(result, "Confirmation result is required").previewId();
		this.createdPeople = result.createdPeople();
		this.updatedPeople = result.updatedPeople();
		this.createdPositions = result.createdPositions();
		this.updatedPositions = result.updatedPositions();
		this.vacantPositions = result.vacantPositions();
		this.createdJobRoles = result.createdJobRoles();
		this.createdTeams = result.createdTeams();
		this.recolouredTeams = result.recolouredTeams();
		this.organisationRevision = result.organisationRevision();
		this.createdAt = Objects.requireNonNull(createdAt, "Creation time is required");
	}

	public static OrganisationImportConfirmationReceipt create(UUID actorId, ImportIdempotencyKey key,
			ConfirmationFingerprint fingerprint, OrganisationImportConfirmationResult result, Instant createdAt) {
		return new OrganisationImportConfirmationReceipt(actorId, key, fingerprint, result, createdAt);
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

	public OrganisationImportConfirmationResult result() {
		return new OrganisationImportConfirmationResult(previewId, createdPeople, updatedPeople,
				createdTeams, recolouredTeams, createdJobRoles, createdPositions, updatedPositions, vacantPositions, organisationRevision);
	}

	@Override
	public boolean equals(Object other) {
		return this == other || other instanceof OrganisationImportConfirmationReceipt receipt
				&& getId() != null && getId().equals(receipt.getId());
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(getId());
	}
}
