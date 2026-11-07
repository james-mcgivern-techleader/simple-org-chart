package com.jm.simpleorgchart.orgimport;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class OrganisationImportConfirmationReceiptId implements Serializable {

	private static final long serialVersionUID = 1L;

	@Column(name = "actor_id", nullable = false, updatable = false)
	private UUID actorId;

	@Column(name = "idempotency_key", nullable = false, updatable = false)
	private UUID idempotencyKey;

	protected OrganisationImportConfirmationReceiptId() {
	}

	public OrganisationImportConfirmationReceiptId(UUID actorId, UUID idempotencyKey) {
		this.actorId = Objects.requireNonNull(actorId, "Actor ID is required");
		this.idempotencyKey = Objects.requireNonNull(idempotencyKey, "Idempotency key is required");
	}

	@Override
	public boolean equals(Object other) {
		return this == other || other instanceof OrganisationImportConfirmationReceiptId id
				&& Objects.equals(actorId, id.actorId) && Objects.equals(idempotencyKey, id.idempotencyKey);
	}

	@Override
	public int hashCode() {
		return Objects.hash(actorId, idempotencyKey);
	}
}
