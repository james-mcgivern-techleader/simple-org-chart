package com.jm.simpleorgchart.personprofile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import com.jm.simpleorgchart.user.UserProfileResponse;

import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Strong document validator. Lists are ordered by the projection; object keys are canonicalized here. */
public final class ProfileEtag {
	private static final JsonMapper JSON = JsonMapper.builder()
			.enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
			.enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();
	private ProfileEtag() { }
	public static String of(UserProfileResponse response) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsString(response).getBytes(StandardCharsets.UTF_8));
			return "\"profile-" + HexFormat.of().formatHex(digest) + "\"";
		} catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
	}
	public static String require(String value) {
		if (value == null) throw new MissingPrecondition();
		if (!value.matches("\"profile-[0-9a-f]{64}\"")) throw new IllegalArgumentException("If-Match must contain one canonical strong profile ETag");
		return value;
	}
	public static final class MissingPrecondition extends RuntimeException { }
	public static final class StaleProfile extends RuntimeException { }
}
