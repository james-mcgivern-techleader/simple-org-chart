package com.jm.simpleorgchart.auth;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import com.jm.simpleorgchart.user.User;

@Entity
@Table(name = "user_identity", uniqueConstraints = @UniqueConstraint(name = "uk_user_identity_issuer_subject", columnNames = { "issuer", "subject" }))
public class UserIdentity {

	@Id
	@GeneratedValue
	@Column(nullable = false, updatable = false)
	private UUID id;

	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false, unique = true)
	private User user;

	@Column(nullable = false, length = 500)
	private String issuer;

	@Column(nullable = false, length = 500)
	private String subject;

	protected UserIdentity() {
	}

	private UserIdentity(User user, String issuer, String subject) {
		this.user = user;
		this.issuer = issuer;
		this.subject = subject;
	}

	public static UserIdentity link(User user, String issuer, String subject) {
		return new UserIdentity(user, issuer, subject);
	}

	public UUID getId() {
		return id;
	}

	public User getUser() {
		return user;
	}

	public String getIssuer() {
		return issuer;
	}

	public String getSubject() {
		return subject;
	}
}
