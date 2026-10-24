package com.jm.simpleorgchart.orgchart.image;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Objects;

final class BoundedByteArrayOutputStream extends OutputStream {
	private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
	private final int limit;
	private final Runnable onOverflow;
	private boolean overflowed;

	BoundedByteArrayOutputStream(int limit, Runnable onOverflow) {
		this.limit = limit;
		this.onOverflow = onOverflow;
	}

	@Override
	public synchronized void write(int value) throws IOException {
		checkCapacity(1);
		bytes.write(value);
	}

	@Override
	public synchronized void write(byte[] buffer, int offset, int length) throws IOException {
		Objects.checkFromIndexSize(offset, length, buffer.length);
		checkCapacity(length);
		bytes.write(buffer, offset, length);
	}

	private void checkCapacity(int length) throws IOException {
		if (overflowed || length > limit - bytes.size()) {
			if (!overflowed) {
				overflowed = true;
				onOverflow.run();
			}
			throw new IOException("Output limit exceeded");
		}
	}

	synchronized byte[] toByteArray() { return bytes.toByteArray(); }
}
