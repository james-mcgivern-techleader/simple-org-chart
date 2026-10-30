package com.jm.simpleorgchart.user;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.jm.simpleorgchart.id.UuidV7Generator;
import com.jm.simpleorgchart.jobrole.JobRole;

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

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "job_role_id")
	private JobRole jobRole;

	@Column(name = "supplier_name", length = 200)
	private String supplierName;

	@Enumerated(EnumType.STRING)
	@Column(name = "onboarding_state", nullable = false, length = 32)
	private UserOnboardingState onboardingState;

	@Version
	@Column(name = "row_version", nullable = false)
	private long version;

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "app_user_role", joinColumns = @JoinColumn(name = "user_id"))
	@Enumerated(EnumType.STRING)
	@Column(name = "role", nullable = false, length = 32)
	private Set<UserRole> roles = new HashSet<>();

	protected User() {
	}

	private User(
			UUID id,
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			String supplierName,
			Set<UserRole> roles,
			UserOnboardingState onboardingState) {
		this.id = id;
		this.fullName = fullName;
		this.email = email;
		this.managerId = managerId;
		this.teamId = teamId;
		this.jobRole = jobRole;
		this.supplierName = SupplierNames.normalize(supplierName);
		this.roles = validatedRoles(roles);
		this.onboardingState = Objects.requireNonNull(onboardingState, "Onboarding state is required");
	}

	public static User create(
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			Set<UserRole> roles) {
		return create(fullName, email, managerId, teamId, jobRole, null, roles);
	}

	public static User create(
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			String supplierName,
			Set<UserRole> roles) {
		return new User(UuidV7Generator.generate(), fullName, email, managerId, teamId,
				Objects.requireNonNull(jobRole, "Job role is required"), supplierName, roles,
				UserOnboardingState.PROFILE_PENDING);
	}

	public static User provision(String fullName, EmailAddress email, Set<UserRole> roles) {
		return new User(UuidV7Generator.generate(), fullName, email, null, null, null, null, roles,
				UserOnboardingState.PROVISIONED);
	}

	public void replaceDetails(
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			Set<UserRole> roles) {
		replaceDetails(fullName, email, managerId, teamId, jobRole, supplierName, roles);
	}

	public void replaceDetails(
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			String supplierName,
			Set<UserRole> roles) {
		this.fullName = fullName;
		this.email = email;
		this.managerId = managerId;
		this.teamId = teamId;
		this.jobRole = Objects.requireNonNull(jobRole, "Job role is required");
		this.supplierName = SupplierNames.normalize(supplierName);
		this.roles = validatedRoles(roles);
	}

	public boolean hasEffectiveDetails(
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			String supplierName,
			Set<UserRole> roles) {
		JobRole requiredJobRole = Objects.requireNonNull(jobRole, "Job role is required");
		UUID currentJobRoleId = this.jobRole == null ? null : this.jobRole.getId();
		return Objects.equals(this.fullName, fullName)
				&& Objects.equals(this.email, email)
				&& Objects.equals(this.managerId, managerId)
				&& Objects.equals(this.teamId, teamId)
				&& Objects.equals(currentJobRoleId, requiredJobRole.getId())
				&& Objects.equals(this.supplierName, SupplierNames.normalize(supplierName))
				&& Objects.equals(this.roles, roles);
	}

	public void replaceProfile(
			String fullName,
			UUID managerId,
			UUID teamId,
			JobRole jobRole) {
		replaceProfile(fullName, managerId, teamId, jobRole, supplierName);
	}

	public void replaceProfile(
			String fullName,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			String supplierName) {
		this.fullName = fullName;
		this.managerId = managerId;
		this.teamId = teamId;
		this.jobRole = Objects.requireNonNull(jobRole, "Job role is required");
		this.supplierName = SupplierNames.normalize(supplierName);
	}

	public void synchronizeEmail(EmailAddress email) {
		this.email = email;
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

	public JobRole getJobRole() {
		return jobRole;
	}

	public String getSupplierName() {
		return supplierName;
	}

	public boolean isContractor() {
		return supplierName != null;
	}

	public UserOnboardingState getOnboardingState() {
		return onboardingState;
	}

	public boolean isProfileComplete() {
		return onboardingState == UserOnboardingState.COMPLETE;
	}

	public void completeProfile() {
		Objects.requireNonNull(jobRole, "Job role is required");
		onboardingState = UserOnboardingState.COMPLETE;
	}

	public Set<UserRole> getRoles() {
		return Set.copyOf(roles);
	}

	public boolean hasRole(UserRole role) {
		return roles.contains(role);
	}

	public void grantRole(UserRole role) {
		roles.add(java.util.Objects.requireNonNull(role, "User role is required"));
		roles.add(UserRole.USER);
	}

	private static Set<UserRole> validatedRoles(Set<UserRole> roles) {
		if (roles == null) {
			throw new IllegalArgumentException("User roles must include USER and contain no null values");
		}
		Set<UserRole> copiedRoles = new HashSet<>(roles);
		if (copiedRoles.contains(null) || !copiedRoles.contains(UserRole.USER)) {
			throw new IllegalArgumentException("User roles must include USER and contain no null values");
		}
		return copiedRoles;
	}
}
