package com.shipyard.workspace;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.shipyard.user.User;
import com.shipyard.user.UserNotFoundException;
import com.shipyard.user.UserRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

@Service
public class WorkspaceInvitationService {

	private static final String PENDING_INVITATION_UNIQUE_INDEX =
			"uq_workspace_invitations_pending_workspace_invitee";
	private static final String WORKSPACE_MEMBERSHIP_UNIQUE_CONSTRAINT =
			"uq_workspace_memberships_workspace_user";
	private static final Duration INVITATION_LIFETIME = Duration.ofDays(7);

	private final UserRepository userRepository;
	private final WorkspaceRepository workspaceRepository;
	private final WorkspaceMembershipRepository membershipRepository;
	private final WorkspaceInvitationRepository invitationRepository;
	private final EntityManager entityManager;
	private final Clock clock;
	private final TransactionTemplate revokeTransaction;
	private final TransactionTemplate requiresNewTransaction;

	public WorkspaceInvitationService(
			UserRepository userRepository,
			WorkspaceRepository workspaceRepository,
			WorkspaceMembershipRepository membershipRepository,
			WorkspaceInvitationRepository invitationRepository,
			EntityManager entityManager,
			Clock clock,
			PlatformTransactionManager transactionManager) {
		this.userRepository = userRepository;
		this.workspaceRepository = workspaceRepository;
		this.membershipRepository = membershipRepository;
		this.invitationRepository = invitationRepository;
		this.entityManager = entityManager;
		this.clock = clock;
		this.revokeTransaction = new TransactionTemplate(transactionManager);
		this.requiresNewTransaction = new TransactionTemplate(transactionManager);
		this.requiresNewTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	@Transactional
	public CreateWorkspaceInvitationResponse createInvitation(
			UUID workspaceId,
			UUID requesterUserId,
			String email) {
		Workspace workspace = workspaceRepository.findById(workspaceId)
				.orElseThrow(WorkspaceNotFoundException::new);
		entityManager.lock(workspace, LockModeType.PESSIMISTIC_WRITE);

		WorkspaceMembership requesterMembership = membershipRepository
				.findByWorkspace_IdAndUser_Id(workspaceId, requesterUserId)
				.orElseThrow(WorkspaceAccessDeniedException::new);
		if (requesterMembership.getRole() != WorkspaceRole.OWNER
				&& requesterMembership.getRole() != WorkspaceRole.ADMIN) {
			throw new WorkspaceAccessDeniedException("Only workspace owners and admins can create invitations.");
		}

		User invitee = userRepository.findByEmail(email)
				.orElseThrow(UserNotFoundException::new);
		if (membershipRepository.existsByWorkspace_IdAndUser_Id(workspaceId, invitee.getId())) {
			throw new WorkspaceInviteeAlreadyMemberException();
		}

		Instant now = clock.instant();
		Optional<WorkspaceInvitation> pendingInvitation = invitationRepository
				.findPendingByWorkspaceAndInviteeForUpdate(workspaceId, invitee.getId());
		if (pendingInvitation.isPresent()) {
			WorkspaceInvitation existing = pendingInvitation.get();
			if (existing.getExpiresAt().isAfter(now)) {
				throw new WorkspaceInvitationAlreadyPendingException();
			}

			existing.expire(now);
			invitationRepository.flush();
		}

		String rawToken = WorkspaceInvitationTokenUtil.generateToken();
		String tokenHash = WorkspaceInvitationTokenUtil.hashToken(rawToken);
		WorkspaceInvitation invitation = new WorkspaceInvitation(
				workspace,
				invitee,
				requesterMembership.getUser(),
				tokenHash,
				now.plus(INVITATION_LIFETIME));

		try {
			WorkspaceInvitation savedInvitation = invitationRepository.saveAndFlush(invitation);
			return new CreateWorkspaceInvitationResponse(
					savedInvitation.getId(),
					savedInvitation.getInvitedEmail(),
					savedInvitation.getExpiresAt(),
					rawToken);
		} catch (DataIntegrityViolationException exception) {
			if (isPendingInvitationUniqueViolation(exception)) {
				throw new WorkspaceInvitationAlreadyPendingException();
			}
			throw exception;
		}
	}

	public void revokeInvitation(UUID workspaceId, UUID requesterUserId, UUID invitationId) {
		boolean expired = Boolean.TRUE.equals(revokeTransaction.execute(
				status -> revokeInvitationInTransaction(workspaceId, requesterUserId, invitationId)));
		if (expired) {
			throw new WorkspaceInvitationExpiredException();
		}
	}

	private boolean revokeInvitationInTransaction(UUID workspaceId, UUID requesterUserId, UUID invitationId) {
		Workspace workspace = workspaceRepository.findById(workspaceId)
				.orElseThrow(WorkspaceNotFoundException::new);
		entityManager.lock(workspace, LockModeType.PESSIMISTIC_WRITE);

		WorkspaceMembership requesterMembership = membershipRepository
				.findByWorkspace_IdAndUser_Id(workspaceId, requesterUserId)
				.orElseThrow(WorkspaceAccessDeniedException::new);
		if (requesterMembership.getRole() != WorkspaceRole.OWNER
				&& requesterMembership.getRole() != WorkspaceRole.ADMIN) {
			throw new WorkspaceAccessDeniedException("Only workspace owners and admins can revoke invitations.");
		}

		WorkspaceInvitation invitation = invitationRepository
				.findByWorkspaceAndIdForUpdate(workspaceId, invitationId)
				.orElseThrow(WorkspaceInvitationNotFoundException::new);

		switch (invitation.getStatus()) {
			case PENDING -> {
				Instant now = clock.instant();
				if (!invitation.getExpiresAt().isAfter(now)) {
					invitation.expire(now);
					invitationRepository.flush();
					return true;
				}
				invitation.revoke();
			}
			case REVOKED -> throw new WorkspaceInvitationRevokedException();
			case ACCEPTED -> throw new WorkspaceInvitationAlreadyAcceptedException();
			case EXPIRED -> throw new WorkspaceInvitationExpiredException();
		}
		return false;
	}

	public void acceptInvitation(String rawToken, UUID authenticatedUserId) {
		if (rawToken == null || rawToken.isBlank()) {
			throw new WorkspaceInvitationNotFoundException();
		}

		String tokenHash = WorkspaceInvitationTokenUtil.hashToken(rawToken);
		AcceptanceOutcome outcome = requiresNewTransaction.execute(
				status -> acceptInvitationInTransaction(tokenHash, authenticatedUserId));
		if (outcome == AcceptanceOutcome.EXPIRED) {
			throw new WorkspaceInvitationExpiredException();
		}
	}

	private AcceptanceOutcome acceptInvitationInTransaction(
			String tokenHash,
			UUID authenticatedUserId) {
		WorkspaceInvitation initialInvitation = invitationRepository.findByTokenHash(tokenHash)
				.orElseThrow(WorkspaceInvitationNotFoundException::new);
		UUID workspaceId = initialInvitation.getWorkspace().getId();
		Workspace workspace = workspaceRepository.findById(workspaceId)
				.orElseThrow(WorkspaceInvitationNotFoundException::new);
		entityManager.lock(workspace, LockModeType.PESSIMISTIC_WRITE);

		WorkspaceInvitation invitation = invitationRepository.findByTokenHashForUpdate(tokenHash)
				.orElseThrow(WorkspaceInvitationNotFoundException::new);
		if (authenticatedUserId == null || !authenticatedUserId.equals(invitation.getInvitee().getId())) {
			throw new WorkspaceAccessDeniedException("This invitation is intended for another user.");
		}

		switch (invitation.getStatus()) {
			case REVOKED -> throw new WorkspaceInvitationRevokedException();
			case EXPIRED -> throw new WorkspaceInvitationExpiredException();
			case ACCEPTED -> throw new WorkspaceInvitationAlreadyAcceptedException();
			case PENDING -> {
			}
		}

		Instant now = clock.instant();
		if (!invitation.getExpiresAt().isAfter(now)) {
			invitation.expire(now);
			invitationRepository.flush();
			return AcceptanceOutcome.EXPIRED;
		}

		if (membershipRepository.existsByWorkspace_IdAndUser_Id(workspaceId, authenticatedUserId)) {
			throw new WorkspaceInviteeAlreadyMemberException();
		}

		invitation.accept(now);
		WorkspaceMembership membership = new WorkspaceMembership(
				invitation.getInvitee(),
				workspace,
				WorkspaceRole.MEMBER);
		try {
			membershipRepository.saveAndFlush(membership);
		} catch (DataIntegrityViolationException exception) {
			if (isWorkspaceMembershipUniqueViolation(exception)) {
				throw new WorkspaceInviteeAlreadyMemberException();
			}
			throw exception;
		}

		return AcceptanceOutcome.ACCEPTED;
	}

	private boolean isPendingInvitationUniqueViolation(Throwable exception) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConstraintViolationException constraintViolation
					&& PENDING_INVITATION_UNIQUE_INDEX.equals(constraintViolation.getConstraintName())) {
				return true;
			}
		}
		return false;
	}

	private boolean isWorkspaceMembershipUniqueViolation(Throwable exception) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConstraintViolationException constraintViolation
					&& WORKSPACE_MEMBERSHIP_UNIQUE_CONSTRAINT.equals(constraintViolation.getConstraintName())) {
				return true;
			}
		}
		return false;
	}

	private enum AcceptanceOutcome {
		ACCEPTED,
		EXPIRED
	}
}
