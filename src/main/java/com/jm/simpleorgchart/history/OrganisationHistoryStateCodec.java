package com.jm.simpleorgchart.history;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.HexFormat;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Permanent versioned checkpoint contract, sharing the strict scalar/custom-value rules of events. */
@Component
public final class OrganisationHistoryStateCodec {

	private static final JsonMapper JSON = OrganisationHistoryEventCodec.wireMapper();
	// A fixed byte boundary is independent of serializer flushes and may split a UTF-8 character.
	// Readers join bytes before decoding UTF-8. The storage maximum remains 16 MiB per fragment.
	static final int FRAGMENT_BYTES = 1024 * 1024;
	static final int MAX_MANIFEST_BYTES = 1024;

	String write(OrganisationHistoryState state, Consumer<HistoryCheckpointFragment> sink) {
		var stream = new FragmentOutput(sink);
		JSON.writeValue(stream, new Checkpoint(1, Objects.requireNonNull(state)));
		return stream.manifest();
	}

	/** Compatibility for bounded internal store fixtures; production writers stream typed state. */
	static String writeJson(String json, Consumer<HistoryCheckpointFragment> sink) {
		checkSize(json);
		var stream = new FragmentOutput(sink);
		byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
		stream.write(bytes, 0, bytes.length);
		return stream.manifest();
	}

	OrganisationHistoryState decode(StoredHistoryCheckpoint checkpoint, OrganisationHistoryStore store) {
		return decode(checkpoint, store, ignored -> { });
	}

	OrganisationHistoryState decode(StoredHistoryCheckpoint checkpoint, OrganisationHistoryStore store, LongConsumer work) {
		try {
			if (checkpoint.schemaVersion() != 1 || checkpoint.canonicalJson().getBytes(StandardCharsets.UTF_8).length > MAX_MANIFEST_BYTES)
				throw invalid();
			var manifest = JSON.readValue(checkpoint.canonicalJson(), Manifest.class);
			if (manifest == null || manifest.schemaVersion() != 1 || manifest.byteLength() < 1
					|| manifest.fragmentCount() != (manifest.byteLength() - 1) / FRAGMENT_BYTES + 1
					|| manifest.sha256() == null || !manifest.sha256().matches("[0-9a-f]{64}")) throw invalid();
			var stream = new FragmentInput(checkpoint, store, manifest, work);
			var decoded = JSON.readValue(stream, Checkpoint.class);
			if (stream.read() != -1 || decoded == null || decoded.schemaVersion() != 1 || decoded.state() == null) throw invalid();
			return decoded.state();
		} catch (JacksonException exception) {
			for (Throwable cause = exception; cause != null; cause = cause.getCause())
				if (cause instanceof HistoryReplayLimitException limit) throw limit;
			throw invalid();
		}
	}

	private static IllegalArgumentException invalid() { return new IllegalArgumentException("Invalid history checkpoint fragments"); }
	private static MessageDigest digest() {
		try { return MessageDigest.getInstance("SHA-256"); }
		catch (NoSuchAlgorithmException exception) { throw new IllegalStateException(exception); }
	}
	static String sha256(byte[] bytes) { return HexFormat.of().formatHex(digest().digest(bytes)); }
	private record Manifest(int schemaVersion, long fragmentCount, long byteLength, String sha256) { }

	private static final class FragmentOutput extends OutputStream {
		private final Consumer<HistoryCheckpointFragment> sink;
		private final byte[] buffer = new byte[FRAGMENT_BYTES];
		private final MessageDigest digest = digest();
		private int used;
		private long count, total;
		FragmentOutput(Consumer<HistoryCheckpointFragment> sink) { this.sink = sink; }
		@Override public void write(int value) { buffer[used++] = (byte) value; if (used == buffer.length) emit(); }
		@Override public void write(byte[] bytes, int offset, int length) {
			while (length > 0) {
				int size = Math.min(length, buffer.length - used);
				System.arraycopy(bytes, offset, buffer, used, size);
				used += size; offset += size; length -= size;
				if (used == buffer.length) emit();
			}
		}
		private void emit() {
			byte[] bytes = Arrays.copyOf(buffer, used);
			digest.update(bytes); total = Math.addExact(total, used);
			sink.accept(new HistoryCheckpointFragment(count++, 1, used, sha256(bytes), bytes)); used = 0;
		}
		String manifest() {
			if (used > 0) emit();
			return JSON.writeValueAsString(new Manifest(1, count, total, HexFormat.of().formatHex(digest.digest())));
		}
	}

	private static final class FragmentInput extends InputStream {
		private final StoredHistoryCheckpoint checkpoint;
		private final OrganisationHistoryStore store;
		private final Manifest manifest;
		private final LongConsumer work;
		private final MessageDigest digest = digest();
		private byte[] bytes = new byte[0];
		private int offset;
		private long index, total;
		private boolean complete;
		FragmentInput(StoredHistoryCheckpoint checkpoint, OrganisationHistoryStore store, Manifest manifest, LongConsumer work) {
			this.checkpoint = checkpoint; this.store = store; this.manifest = manifest; this.work = work;
		}
		private boolean availableFragment() {
			if (offset < bytes.length) return true;
			if (complete) return false;
			work.accept(0); // Check elapsed work even before querying an absent fragment.
			var page = store.pageCheckpointFragments(checkpoint.revision(), checkpoint.reason(), index - 1);
			// Charge every fetched row, including unexpected rows after the advertised end.
			if (!page.isEmpty()) work.accept(page.getFirst().payload().length);
			if (index == manifest.fragmentCount()) {
				if (!page.isEmpty() || total != manifest.byteLength() || !HexFormat.of().formatHex(digest.digest()).equals(manifest.sha256())) throw invalid();
				complete = true; return false;
			}
			if (page.size() != 1) throw invalid();
			var fragment = page.getFirst(); bytes = fragment.payload(); offset = 0;
			long expected = index == manifest.fragmentCount() - 1 ? manifest.byteLength() - index * FRAGMENT_BYTES : FRAGMENT_BYTES;
			if (fragment.index() != index || fragment.schemaVersion() != 1 || bytes.length != expected
					|| fragment.byteLength() != bytes.length || !sha256(bytes).equals(fragment.sha256())) throw invalid();
			digest.update(bytes); total += bytes.length; index++;
			return true;
		}
		@Override public int read() { return availableFragment() ? bytes[offset++] & 0xff : -1; }
		@Override public int read(byte[] target, int start, int length) {
			if (length == 0) return 0;
			if (!availableFragment()) return -1;
			int size = Math.min(length, bytes.length - offset);
			System.arraycopy(bytes, offset, target, start, size); offset += size; return size;
		}
	}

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
