package com.jm.simpleorgchart.team;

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

	protected Team() {
	}

	private Team(UUID id, String name) {
		this.id = id;
		this.name = name;
	}

	public static Team create(String name) {
		return new Team(UuidV7Generator.generate(), name);
	}

	public void rename(String name) {
		this.name = name;
	}

	public UUID getId() {
		return id;
	}

	public String getName() {
		return name;
	}
}
