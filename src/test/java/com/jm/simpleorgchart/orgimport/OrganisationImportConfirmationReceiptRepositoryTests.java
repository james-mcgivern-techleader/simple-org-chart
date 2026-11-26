package com.jm.simpleorgchart.orgimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;

import com.jm.simpleorgchart.PostgresIntegrationTest;
import com.jm.simpleorgchart.user.EmailAddress;
import com.jm.simpleorgchart.user.User;
import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
class OrganisationImportConfirmationReceiptRepositoryTests extends PostgresIntegrationTest {

	private static final UUID ACTOR = UUID.fromString("019b1234-5678-7000-8000-000000000001");
	private static final UUID OTHER_ACTOR = UUID.fromString("019b1234-5678-7000-8000-000000000002");
	private static final UUID PREVIEW = UUID.fromString("019b1234-5678-7000-8000-000000000003");
	private static final UUID OTHER_PREVIEW = UUID.fromString("019b1234-5678-7000-8000-000000000004");
	private static final OrganisationImportIdempotencyKey KEY = OrganisationImportIdempotencyKey.parse("019b1234-5678-7000-8000-000000000005");
	private static final Instant CREATED_AT = Instant.parse("2026-10-29T12:34:56.123456Z");

	@Autowired
	private OrganisationImportConfirmationReceiptRepository repository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private EntityManager entityManager;

	@Test
	void roundTripsExactResultFingerprintAndUtcInstant() {
		var result = new OrganisationImportConfirmationResult(PREVIEW, 12, 4, 2, 1, 3,5,6,7, 43);
		var fingerprint = fingerprint(PREVIEW);
		var receipt = repository.saveAndFlush(OrganisationImportConfirmationReceipt.create(ACTOR, KEY, fingerprint, result, CREATED_AT));
		fingerprint.bytes()[0] ^= 1;
		entityManager.clear();

		var restored = repository.findById(new OrganisationImportConfirmationReceiptId(ACTOR, KEY.value())).orElseThrow();
		assertThat(restored.result()).isEqualTo(result);
		assertThat(restored.getCreatedAt()).isEqualTo(CREATED_AT);
		assertThat(restored.matches(fingerprint(PREVIEW))).isTrue();
		assertThat(restored.matches(fingerprint(OTHER_PREVIEW))).isFalse();
		assertThat(repository.findByPreviewId(PREVIEW)).contains(restored);
		assertThat(repository.findByPreviewId(OTHER_PREVIEW)).isEmpty();
		assertThat(restored).isEqualTo(receipt).hasSameHashCodeAs(receipt);
	}

	@Test
	void receiptIdentityIncludesBothActorAndKeyAndWorksWithJpaProxies() {
		var receipt = repository.saveAndFlush(receipt(ACTOR, PREVIEW));
		var id = new OrganisationImportConfirmationReceiptId(ACTOR, KEY.value());
		assertThat(receipt.getId()).isEqualTo(id).hasSameHashCodeAs(id);
		assertThat(id).isNotEqualTo(new OrganisationImportConfirmationReceiptId(OTHER_ACTOR, KEY.value()));
		assertThat(id).isNotEqualTo(new OrganisationImportConfirmationReceiptId(ACTOR, OTHER_PREVIEW));
		entityManager.clear();

		var proxy = entityManager.getReference(OrganisationImportConfirmationReceipt.class, id);
		assertThat(receipt).isEqualTo(proxy).hasSameHashCodeAs(proxy);
		assertThat(proxy).isEqualTo(receipt);
	}

	@Test
	void allowsTheSameKeyForDifferentActors() {
		repository.saveAndFlush(receipt(ACTOR, PREVIEW));
		repository.saveAndFlush(receipt(OTHER_ACTOR, OTHER_PREVIEW));
		entityManager.clear();

		assertThat(repository.findById(new OrganisationImportConfirmationReceiptId(ACTOR, KEY.value())))
				.get().extracting(value -> value.result().previewId()).isEqualTo(PREVIEW);
		assertThat(repository.findById(new OrganisationImportConfirmationReceiptId(OTHER_ACTOR, KEY.value())))
				.get().extracting(value -> value.result().previewId()).isEqualTo(OTHER_PREVIEW);
	}

	@Test
	void rejectsDuplicateActorAndKeyAtTheDatabaseBoundary() {
		repository.saveAndFlush(receipt(ACTOR, PREVIEW));
		assertThatThrownBy(() -> insertCopy(ACTOR, KEY.value(), OTHER_PREVIEW))
				.hasStackTraceContaining("pk_organisation_import_confirmation_receipt");
	}

	@Test
	void rejectsDuplicatePreviewEvenUnderAnotherActorAndKey() {
		repository.saveAndFlush(receipt(ACTOR, PREVIEW));
		assertThatThrownBy(() -> insertCopy(OTHER_ACTOR, OTHER_PREVIEW, PREVIEW))
				.hasStackTraceContaining("uk_organisation_import_confirmation_receipt_preview");
	}

	@ParameterizedTest
	@ValueSource(strings = { "created_people", "updated_people", "created_positions", "updated_positions", "vacant_positions", "created_job_roles", "created_teams", "recoloured_teams", "organisation_revision" })
	void rejectsEveryNegativeCountOrRevisionWithANamedCheck(String column) {
		repository.saveAndFlush(receipt(ACTOR, PREVIEW));
		assertThatThrownBy(() -> entityManager.createNativeQuery(
				"UPDATE organisation_import_confirmation_receipt SET " + column + " = -1").executeUpdate())
				.hasStackTraceContaining("ck_organisation_import_receipt_" + column);
	}

	@ParameterizedTest
	@ValueSource(ints = { 0, 1, 31, 33, 64 })
	void rejectsNonSha256FingerprintLengthsWithANamedCheck(int length) {
		repository.saveAndFlush(receipt(ACTOR, PREVIEW));
		assertThatThrownBy(() -> entityManager.createNativeQuery(
				"UPDATE organisation_import_confirmation_receipt SET request_fingerprint = :fingerprint")
				.setParameter("fingerprint", new byte[length]).executeUpdate())
				.hasStackTraceContaining("ck_organisation_import_receipt_fingerprint_length");
	}

	@Test
	void deletingActorLeavesDurableReceiptIntact() {
		var user = userRepository.saveAndFlush(User.provision("Example User", EmailAddress.of("receipt@example.com"), Set.of(UserRole.USER)));
		var receipt = repository.saveAndFlush(receipt(user.getId(), PREVIEW));
		userRepository.delete(user);
		userRepository.flush();
		entityManager.clear();

		assertThat(userRepository.findById(user.getId())).isEmpty();
		assertThat(repository.findById(receipt.getId())).get().extracting(OrganisationImportConfirmationReceipt::result)
				.isEqualTo(receipt.result());
	}

	@Test
	void rejectsMissingReceiptInputs() {
		var result = new OrganisationImportConfirmationResult(PREVIEW, 0, 0, 0, 0, 0,0,0,0, 0);
		var fingerprint = fingerprint(PREVIEW);
		assertThatThrownBy(() -> new OrganisationImportConfirmationReceiptId(null, KEY.value())).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> new OrganisationImportConfirmationReceiptId(ACTOR, null)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> OrganisationImportConfirmationReceipt.create(null, KEY, fingerprint, result, CREATED_AT)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> OrganisationImportConfirmationReceipt.create(ACTOR, null, fingerprint, result, CREATED_AT)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> OrganisationImportConfirmationReceipt.create(ACTOR, KEY, null, result, CREATED_AT)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> OrganisationImportConfirmationReceipt.create(ACTOR, KEY, fingerprint, null, CREATED_AT)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> OrganisationImportConfirmationReceipt.create(ACTOR, KEY, fingerprint, result, null)).isInstanceOf(NullPointerException.class);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", " ", "1-1-1-1-1", "019B1234-5678-7000-8000-000000000005", "019b1234-5678-7000-8000-000000000005 ", "a,b"})
	void rejectsNoncanonicalKeys(String key) {
		assertThatThrownBy(() -> OrganisationImportIdempotencyKey.parse(key)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void fingerprintBindsExactEtagAndPreviewAndDefensivelyCopiesDigest() {
		var first = fingerprint(PREVIEW);
		assertThat(first).isEqualTo(fingerprint(PREVIEW)).hasSameHashCodeAs(fingerprint(PREVIEW));
		assertThat(first).isNotEqualTo(fingerprint(OTHER_PREVIEW));
		assertThat(first).isNotEqualTo(OrganisationImportConfirmationFingerprint.from(PREVIEW, OrganisationImportStrongEtag.parse("\"different\"")));
		byte[] digest = first.bytes(); digest[0] ^= 1;
		assertThat(first.bytes()).hasSize(32).isNotEqualTo(digest);
	}

	private OrganisationImportConfirmationReceipt receipt(UUID actor, UUID preview) {
		return OrganisationImportConfirmationReceipt.create(actor, KEY, fingerprint(preview),
				new OrganisationImportConfirmationResult(preview, 0, 0, 0, 0, 0,0,0,0, 0), CREATED_AT);
	}

	private OrganisationImportConfirmationFingerprint fingerprint(UUID preview) {
		return OrganisationImportConfirmationFingerprint.from(preview, OrganisationImportStrongEtag.parse("\"receipt-tag\""));
	}

	private void insertCopy(UUID actor, UUID key, UUID preview) {
		entityManager.createNativeQuery("""
				INSERT INTO organisation_import_confirmation_receipt
				(actor_id, idempotency_key, preview_id, request_fingerprint, created_people, updated_people, created_positions, updated_positions, vacant_positions,
				 created_job_roles, created_teams, recoloured_teams, organisation_revision, created_at)
				SELECT :actor, :key, :preview, request_fingerprint, created_people, updated_people, created_positions, updated_positions, vacant_positions,
				       created_job_roles, created_teams, recoloured_teams, organisation_revision, created_at
				FROM organisation_import_confirmation_receipt
				""")
				.setParameter("actor", actor).setParameter("key", key).setParameter("preview", preview).executeUpdate();
	}
}
