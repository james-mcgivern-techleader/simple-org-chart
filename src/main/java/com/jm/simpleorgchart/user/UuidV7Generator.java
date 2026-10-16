package com.jm.simpleorgchart.user;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;

public final class UuidV7Generator {

	private static final long TIMESTAMP_MASK = 0xFFFFFFFFFFFFL;
	private static final long RANDOM_A_MASK = 0xFFFL;
	private static final long RANDOM_B_MASK = 0x3FFFFFFFFFFFFFFFL;
	private static final long VERSION_SEVEN = 0x7000L;
	private static final long RFC_4122_VARIANT = 0x8000000000000000L;
	private static final SecureRandom RANDOM = new SecureRandom();

	private UuidV7Generator() {
	}

	public static UUID generate() {
		long timestamp = Instant.now().toEpochMilli() & TIMESTAMP_MASK;
		long mostSignificantBits = timestamp << 16
				| VERSION_SEVEN
				| RANDOM.nextLong() & RANDOM_A_MASK;
		long leastSignificantBits = RFC_4122_VARIANT | RANDOM.nextLong() & RANDOM_B_MASK;

		return new UUID(mostSignificantBits, leastSignificantBits);
	}
}
