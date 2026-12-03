package com.jm.simpleorgchart.history;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jm.simpleorgchart.setup.ApplicationSetup;
import com.jm.simpleorgchart.setup.ApplicationSetupRepository;
import com.jm.simpleorgchart.setup.OrganisationWriteGuard;
import com.jm.simpleorgchart.setup.SetupStep;

@Service
public class OrganisationBaselineService {

	private final OrganisationWriteGuard writeGuard;
	private final ApplicationSetupRepository setupRepository;
	private final OrganisationHistoryStateReader reader;
	private final OrganisationHistoryStateCodec codec;
	private final OrganisationHistoryStore store;
	private final EntityManager entityManager;
	private final Clock clock;
	private final com.jm.simpleorgchart.personprofile.PersonPhotoRepository photos;
	private final OrganisationHistoryBlobStore blobs;

	public OrganisationBaselineService(OrganisationWriteGuard writeGuard, ApplicationSetupRepository setupRepository,
			OrganisationHistoryStateReader reader, OrganisationHistoryStateCodec codec, OrganisationHistoryStore store,
			EntityManager entityManager, Clock clock, com.jm.simpleorgchart.personprofile.PersonPhotoRepository photos, OrganisationHistoryBlobStore blobs) {
		this.writeGuard = writeGuard; this.setupRepository = setupRepository; this.reader = reader;
		this.codec = codec; this.store = store; this.entityManager = entityManager; this.clock = clock;
		this.photos = photos; this.blobs = blobs;
	}

	/** Called only by the first successful PROFILE-to-COMPLETE transition, under its write transaction. */
	@Transactional
	public void establish(UUID actorId, String actorDisplayName) {
		writeGuard.lock();
		ApplicationSetup setup = completedSetup();
		if (setup.getOrganisationRevision() != 0 || !Objects.equals(actorId, setup.getOwnerUserId())) {
			throw integrity("cannot establish outside the owner's revision-zero completion", null);
		}
		entityManager.flush();
		var state = reader.readCurrent();
		if (!store.pageBeforeRevision(1L, 1).isEmpty()) {
			verifyEstablished();
			if (!codec.decode(store.loadCheckpointAtOrBefore(0).orElseThrow().canonicalJson()).equals(state)) {
				throw integrity("conflicts with completed state", null);
			}
			return;
		}
		for (var photo : photos.findAll()) blobs.put(photo.getDigest(), photo.getBytes());
		store.appendBaseline(actorId, actorDisplayName, clock.instant(), codec.encode(state));
	}

	/** Fail closed when a completed database has lost its permanent history floor; never backfill it. */
	@Transactional(readOnly = true)
	public void verifyEstablished() {
		try {
			ApplicationSetup setup = completedSetup();
			var rows = store.pageBeforeRevision(1L, 1);
			if (rows.size() != 1 || rows.getFirst().kind() != OrganisationChangeKind.BASELINE || rows.getFirst().revision() != 0) {
				throw integrity("is missing", null);
			}
			var baseline = rows.getFirst();
			var checkpoint = store.loadCheckpointAtOrBefore(0).orElseThrow(() -> integrity("checkpoint is missing", null));
			if (checkpoint.reason() != CheckpointReason.BASELINE || checkpoint.schemaVersion() != 1) {
				throw integrity("checkpoint is invalid", null);
			}
			var provenance = codec.decode(checkpoint.canonicalJson()).setup();
			if (!provenance.equals(new OrganisationHistoryState.CompletedSetup(setup.getOwnerUserId(), setup.getJobRoleId(), setup.getTeamId()))
					|| !baseline.actorId().equals(provenance.ownerUserId())) {
				throw integrity("conflicts with setup provenance", null);
			}
			var snapshot = store.loadCursorSnapshot().orElseThrow(() -> integrity("setup is missing", null));
			var cursor = snapshot.cursor();
			if (cursor == null) throw integrity("cursor is missing", null);
			if (snapshot.organisationRevision() == 0 && (cursor.revision() != 0
					|| !cursor.activeChangeSetId().equals(baseline.id()) || cursor.nextRedoChangeSetId() != null)) {
				throw integrity("cursor conflicts with revision zero", null);
			}
		}
		catch (IllegalArgumentException exception) { throw integrity("checkpoint is invalid", exception); }
	}

	private ApplicationSetup completedSetup() {
		var setup = setupRepository.findSingleton().orElseThrow(() -> integrity("setup is missing", null));
		if (setup.getStep() != SetupStep.COMPLETE) throw integrity("requires completed setup", null);
		return setup;
	}

	private static IllegalStateException integrity(String detail, Throwable cause) {
		return new IllegalStateException("Organisation history baseline " + detail, cause);
	}
}
