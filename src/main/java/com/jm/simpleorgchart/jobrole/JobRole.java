package com.jm.simpleorgchart.jobrole;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jm.simpleorgchart.id.UuidV7Generator;

@Entity
@Table(name = "job_role")
public class JobRole {

	@Id
	@Column(nullable = false, updatable = false)
	private UUID id;

	@Column(nullable = false, length = 200)
	private String name;

	protected JobRole() {
	}

	private JobRole(UUID id, String name) {
		this.id = id;
		this.name = name.strip();
	}

	public static JobRole create(String name) {
		return new JobRole(UuidV7Generator.generate(), name);
	}

	public void updateDetails(String name) {
		this.name = name.strip();
	}

	public UUID getId() {
		return id;
	}

	public String getName() {
		return name;
	}
}
