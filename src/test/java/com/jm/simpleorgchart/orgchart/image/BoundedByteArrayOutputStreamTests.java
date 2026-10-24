package com.jm.simpleorgchart.orgchart.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class BoundedByteArrayOutputStreamTests {
	@Test
	void acceptsExactlyTheLimitAcrossSingleAndBulkWrites() throws IOException {
		var overflows = new AtomicInteger();
		var sink = new BoundedByteArrayOutputStream(3, overflows::incrementAndGet);
		sink.write(1);
		sink.write(new byte[] { 9, 2, 3, 9 }, 1, 2);
		assertThat(sink.toByteArray()).containsExactly(1, 2, 3);
		assertThat(overflows.get()).isZero();
	}

	@Test
	void rejectsOneByteOverflowAndSignalsOnlyOnce() throws IOException {
		var overflows = new AtomicInteger();
		var sink = new BoundedByteArrayOutputStream(2, overflows::incrementAndGet);
		sink.write(new byte[] { 1, 2 });
		assertThatThrownBy(() -> sink.write(3)).isInstanceOf(IOException.class);
		assertThatThrownBy(() -> sink.write(4)).isInstanceOf(IOException.class);
		assertThat(sink.toByteArray()).containsExactly(1, 2);
		assertThat(overflows.get()).isEqualTo(1);
	}

	@Test
	void rejectsOversizedBulkWriteWithoutRetainingIt() {
		var sink = new BoundedByteArrayOutputStream(2, () -> { });
		assertThatThrownBy(() -> sink.write(new byte[] { 1, 2, 3 })).isInstanceOf(IOException.class);
		assertThat(sink.toByteArray()).isEmpty();
	}
}
