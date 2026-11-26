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
import com.jm.simpleorgchart.position.Position;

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

	@Column(name = "position_id")
	private UUID positionId;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "position_id", insertable = false, updatable = false)
	private Position position;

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
			UUID positionId,
			String supplierName,
			Set<UserRole> roles,
			UserOnboardingState onboardingState) {
		this.id = id;
		this.fullName = fullName;
		this.email = email;
		this.positionId = positionId;
		this.supplierName = SupplierNames.normalize(supplierName);
		this.roles = validatedRoles(roles);
		this.onboardingState = Objects.requireNonNull(onboardingState, "Onboarding state is required");
	}

	public static User create(String fullName, EmailAddress email, UUID positionId, Set<UserRole> roles) {
		return create(fullName, email, positionId, null, roles);
	}

	public static User create(
			String fullName,
			EmailAddress email,
			UUID positionId,
			String supplierName,
			Set<UserRole> roles) {
		return new User(
				UuidV7Generator.generate(),
				fullName,
				email,
				Objects.requireNonNull(positionId, "Position is required"),
				supplierName,
				roles,
				UserOnboardingState.PROFILE_PENDING);
	}

	public static User provision(String fullName, EmailAddress email, Set<UserRole> roles) {
		return new User(UuidV7Generator.generate(), fullName, email, null, null, roles,
				UserOnboardingState.PROVISIONED);
	}

	/**
	 * Temporary source-compatibility bridge for later import tasks. Structural values are
	 * deliberately not stored on the user.
	 */
	@Deprecated
	public static User create(
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			Set<UserRole> roles) {
		return create(fullName, email, managerId, teamId, jobRole, null, roles);
	}

	/**
	 * Temporary source-compatibility bridge for later import tasks. Structural values are
	 * deliberately not stored on the user.
	 */
	@Deprecated
	public static User create(
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			String supplierName,
			Set<UserRole> roles) {
		return new User(UuidV7Generator.generate(), fullName, email, null, supplierName, roles,
				UserOnboardingState.PROVISIONED);
	}

	public void replaceDetails(
			String fullName,
			EmailAddress email,
			UUID positionId,
			String supplierName,
			Set<UserRole> roles) {
		this.fullName = fullName;
		this.email = email;
		this.positionId = Objects.requireNonNull(positionId, "Position is required");
		this.supplierName = SupplierNames.normalize(supplierName);
		this.roles = validatedRoles(roles);
	}

	public boolean hasEffectiveDetails(
			String fullName,
			EmailAddress email,
			UUID positionId,
			String supplierName,
			Set<UserRole> roles) {
		return Objects.equals(this.fullName, fullName)
				&& Objects.equals(this.email, email)
				&& Objects.equals(this.positionId, positionId)
				&& Objects.equals(this.supplierName, SupplierNames.normalize(supplierName))
				&& Objects.equals(this.roles, roles);
	}

	@Deprecated
	public void replaceDetails(
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			Set<UserRole> roles) {
		replaceDetails(fullName, email, managerId, teamId, jobRole, supplierName, roles);
	}

	@Deprecated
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
		this.supplierName = SupplierNames.normalize(supplierName);
		this.roles = validatedRoles(roles);
	}

	@Deprecated
	public boolean hasEffectiveDetails(
			String fullName,
			EmailAddress email,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			String supplierName,
			Set<UserRole> roles) {
		return hasEffectiveDetails(fullName, email, positionId, supplierName, roles)
				&& Objects.equals(getManagerId(), managerId)
				&& Objects.equals(getTeamId(), teamId)
				&& Objects.equals(getJobRole() == null ? null : getJobRole().getId(),
						jobRole == null ? null : jobRole.getId());
	}

	/** Replace only person-owned fields; occupancy is changed by position commands. */
	public void replacePersonDetails(String fullName, EmailAddress email, String supplierName, Set<UserRole> roles) {
		this.fullName = fullName;
		this.email = email;
		this.supplierName = SupplierNames.normalize(supplierName);
		this.roles = validatedRoles(roles);
	}

	public void replaceProfile(String fullName, String supplierName) {
		this.fullName = fullName;
		this.supplierName = SupplierNames.normalize(supplierName);
	}

	@Deprecated
	public void replaceProfile(
			String fullName,
			UUID managerId,
			UUID teamId,
			JobRole jobRole) {
		replaceProfile(fullName, managerId, teamId, jobRole, supplierName);
	}

	@Deprecated
	public void replaceProfile(
			String fullName,
			UUID managerId,
			UUID teamId,
			JobRole jobRole,
			String supplierName) {
		replaceProfile(fullName, supplierName);
	}

	public boolean hasEffectiveProfile(String fullName, String supplierName) {
		return Objects.equals(this.fullName, fullName)
				&& Objects.equals(this.supplierName, SupplierNames.normalize(supplierName));
	}

	public void assignPosition(UUID positionId) {
		this.positionId = Objects.requireNonNull(positionId, "Position is required");
		this.position = null;
	}

	public void vacateProvisionedPosition() {
		if (onboardingState != UserOnboardingState.PROVISIONED) throw new IllegalStateException("Position is required");
		this.positionId = null;
		this.position = null;
	}

	public void synchronizeEmail(EmailAddress email) {
		this.email = email;
	}

	public UUID getId() { return id; }
	public String getFullName() { return fullName; }
	public EmailAddress getEmail() { return email; }
	public UUID getPositionId() { return positionId; }
	@Deprecated public UUID getManagerId() { return position == null ? null : position.getManagerPositionId(); }
	@Deprecated public UUID getTeamId() { return position == null ? null : position.getTeamId(); }
	@Deprecated public JobRole getJobRole() { return position == null ? null : position.getJobRole(); }
	public String getSupplierName() { return supplierName; }
	public boolean isContractor() { return supplierName != null; }
	public UserOnboardingState getOnboardingState() { return onboardingState; }
	public boolean isProfileComplete() { return onboardingState == UserOnboardingState.COMPLETE; }

	public void completeProfile() {
		Objects.requireNonNull(positionId, "Position is required");
		onboardingState = UserOnboardingState.COMPLETE;
	}

	public Set<UserRole> getRoles() { return Set.copyOf(roles); }
	public boolean hasRole(UserRole role) { return roles.contains(role); }

	public void grantRole(UserRole role) {
		roles.add(Objects.requireNonNull(role, "User role is required"));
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
