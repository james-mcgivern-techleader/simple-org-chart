package com.jm.simpleorgchart.team;

import java.util.Locale;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jm.simpleorgchart.id.UuidV7Generator;

@Entity
@Table(name = "team")
public class Team {

	@Id
	@Column(nullable = false, updatable = false)
	private UUID id;

	@Column(nullable = false, length = 200)
	private String name;

	@Column(nullable = false, length = 7)
	private String colour;

	protected Team() {
	}

	private Team(UUID id, String name, String colour) {
		this.id = id;
		this.name = name.strip();
		this.colour = normaliseColour(colour);
	}

	public static Team create(String name, String colour) {
		return new Team(UuidV7Generator.generate(), name, colour);
	}

	public void updateDetails(String name, String colour) {
		this.name = name.strip();
		this.colour = normaliseColour(colour);
	}

	public UUID getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getColour() {
		return colour;
	}

	private static String normaliseColour(String colour) {
		return colour.toLowerCase(Locale.ROOT);
	}
}
