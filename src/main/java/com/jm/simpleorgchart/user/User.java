package com.jm.simpleorgchart.user;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "app_user")
public class User {

	@Id
	@Column(nullable = false, updatable = false)
	private UUID id;

	@Column(name = "full_name", nullable = false, length = 200)
	private String fullName;

	@Convert(converter = EmailAddressConverter.class)
	@Column(nullable = false, length = 320)
	private EmailAddress email;

	@Column(name = "manager_id")
	private UUID managerId;

	@Column(name = "team_id")
	private UUID teamId;

	@Column(nullable = false, length = 200)
	private String role;

	protected User() {
	}

	private User(
			UUID id,
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			String role) {
		this.id = id;
		this.fullName = fullName;
		this.email = email;
		this.managerId = managerId;
		this.teamId = teamId;
		this.role = role;
	}

	public static User create(
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			String role) {
		return new User(UuidV7Generator.generate(), fullName, email, managerId, teamId, role);
	}

	public void replaceDetails(
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			String role) {
		this.fullName = fullName;
		this.email = email;
		this.managerId = managerId;
		this.teamId = teamId;
		this.role = role;
	}

	public UUID getId() {
		return id;
	}

	public String getFullName() {
		return fullName;
	}

	public EmailAddress getEmail() {
		return email;
	}

	public UUID getManagerId() {
		return managerId;
	}

	public UUID getTeamId() {
		return teamId;
	}

	public String getRole() {
		return role;
	}
}
