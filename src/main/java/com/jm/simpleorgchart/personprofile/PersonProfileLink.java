package com.jm.simpleorgchart.personprofile;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.jm.simpleorgchart.id.UuidV7Generator;

@Entity
@Table(name = "person_profile_link")
public class PersonProfileLink {

	@Id
	@Column(nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(optional = false)
	@JoinColumn(name = "person_id", nullable = false, updatable = false)
	private PersonProfile profile;

	@Enumerated(EnumType.STRING)
	@Column(name = "link_type", nullable = false, length = 16)
	private ProfileLinkType type;

	@Column(nullable = false, length = 200)
	private String label;

	@Column(nullable = false, length = 2000)
	private String url;

	@Column(name = "display_order", nullable = false)
	private int displayOrder;

	protected PersonProfileLink() { }

	private PersonProfileLink(PersonProfile profile, ProfileLinkType type, String label, String url, int displayOrder) {
		this.profile = Objects.requireNonNull(profile, "Profile is required");
		this.id = UuidV7Generator.generate();
		apply(values(type, label, url), displayOrder);
	}

	private void apply(Values values, int displayOrder) {
		this.type = values.type();
		this.label = values.label();
		this.url = values.url();
		this.displayOrder = displayOrder;
	}

	static Values values(StandardProfileCommand.Link link) {
		Objects.requireNonNull(link, "Profile link is required");
		return values(link.type(), link.label(), link.url());
	}

	private static Values values(ProfileLinkType type, String label, String url) {
		if (type == null) throw new IllegalArgumentException("Profile link type is required");
		return new Values(type,
				requireText(label, 200, "Profile link label is required"), normalizeHttpsUrl(url));
	}

	static PersonProfileLink create(PersonProfile profile, Values values, int displayOrder) {
		return new PersonProfileLink(profile, values.type(), values.label(), values.url(), displayOrder);
	}

	void update(Values values, int displayOrder) {
		apply(values, displayOrder);
	}

	public UUID getId() { return id; }
	public ProfileLinkType getType() { return type; }
	public String getLabel() { return label; }
	public String getUrl() { return url; }
	public int getDisplayOrder() { return displayOrder; }

	static String requireText(String value, int maximumLength, String requiredMessage) {
		String normalised = PersonProfile.normalizeOptional(value, maximumLength);
		if (normalised == null) throw new IllegalArgumentException(requiredMessage);
		return normalised;
	}

	private static String normalizeHttpsUrl(String value) {
		String normalized = requireText(value, 2000, "Profile link URL is required");
		try {
			URI uri = new URI(normalized);
			if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
				throw new IllegalArgumentException("Profile link URL must use HTTPS");
			}
			return normalized;
		}
		catch (URISyntaxException exception) {
			throw new IllegalArgumentException("Profile link URL must use HTTPS", exception);
		}
	}

	record Values(ProfileLinkType type, String label, String url) { }
}
