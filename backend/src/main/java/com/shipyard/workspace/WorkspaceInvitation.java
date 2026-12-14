package com.shipyard.workspace;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;

import com.shipyard.user.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(name = "workspace_invitations", uniqueConstraints = {
		@UniqueConstraint(name = "uq_workspace_invitations_token_hash", columnNames = "token_hash")
}, indexes = {
		@Index(name = "ix_workspace_invitations_workspace_status", columnList = "workspace_id, status"),
		@Index(name = "ix_workspace_invitations_invitee_status", columnList = "invitee_user_id, status")
})
public class WorkspaceInvitation {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "id", nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "workspace_id", nullable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_workspace_invitations_workspace"))
	private Workspace workspace;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "invitee_user_id", nullable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_workspace_invitations_invitee_user"))
	private User invitee;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "inviter_user_id", nullable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_workspace_invitations_inviter_user"))
	private User inviter;

	@Column(name = "invited_email", nullable = false, length = 255, updatable = false)
	private String invitedEmail;

	@Column(name = "token_hash", nullable = false, length = 255, updatable = false)
	private String tokenHash;

	@Enumerated(EnumType.STRING)
	@Column(name = "role", nullable = false, length = 20, updatable = false)
	private WorkspaceRole role = WorkspaceRole.MEMBER;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private WorkspaceInvitationStatus status = WorkspaceInvitationStatus.PENDING;

	@Column(name = "expires_at", nullable = false, updatable = false)
	private Instant expiresAt;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "accepted_at")
	private Instant acceptedAt;

	protected WorkspaceInvitation() {
	}

	public WorkspaceInvitation(
			Workspace workspace,
			User invitee,
			User inviter,
			String tokenHash,
			Instant expiresAt) {
		this.workspace = Objects.requireNonNull(workspace, "workspace");
		this.invitee = Objects.requireNonNull(invitee, "invitee");
		this.inviter = Objects.requireNonNull(inviter, "inviter");
		this.invitedEmail = requireText(invitee.getEmail(), "invitee email");
		this.tokenHash = requireText(tokenHash, "tokenHash");
		this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
	}

	public UUID getId() {
		return id;
	}

	public Workspace getWorkspace() {
		return workspace;
	}

	public User getInvitee() {
		return invitee;
	}

	public User getInviter() {
		return inviter;
	}

	public String getInvitedEmail() {
		return invitedEmail;
	}

	public String getTokenHash() {
		return tokenHash;
	}

	public WorkspaceRole getRole() {
		return role;
	}

	public WorkspaceInvitationStatus getStatus() {
		return status;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getAcceptedAt() {
		return acceptedAt;
	}

	public void accept(Instant acceptedAt) {
		requirePending();
		Instant acceptedAtValue = Objects.requireNonNull(acceptedAt, "acceptedAt");
		if (!expiresAt.isAfter(acceptedAtValue)) {
			throw new IllegalStateException("An expired invitation cannot be accepted.");
		}

		this.acceptedAt = acceptedAtValue;
		this.status = WorkspaceInvitationStatus.ACCEPTED;
	}

	public void revoke() {
		requirePending();
		this.status = WorkspaceInvitationStatus.REVOKED;
	}

	public void expire(Instant now) {
		requirePending();
		Instant nowValue = Objects.requireNonNull(now, "now");
		if (expiresAt.isAfter(nowValue)) {
			throw new IllegalStateException("An invitation cannot expire before its expiration time.");
		}

		this.status = WorkspaceInvitationStatus.EXPIRED;
	}

	private void requirePending() {
		if (status != WorkspaceInvitationStatus.PENDING) {
			throw new IllegalStateException("Only a pending invitation can change status.");
		}
	}

	private static String requireText(String value, String fieldName) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(fieldName + " must not be blank.");
		}
		return value;
	}
}
