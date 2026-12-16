package com.shipyard.workspace;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.hibernate.exception.ConstraintViolationException;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import com.shipyard.user.AuthenticatedUserNotFoundException;
import com.shipyard.user.User;
import com.shipyard.user.UserNotFoundException;
import com.shipyard.user.UserRepository;

@Service
public class WorkspaceService {

	private static final String WORKSPACE_MEMBERSHIP_UNIQUE_CONSTRAINT =
			"uq_workspace_memberships_workspace_user";

	private final UserRepository userRepository;
	private final WorkspaceRepository workspaceRepository;
	private final WorkspaceMembershipRepository membershipRepository;
	private final WorkspaceInvitationRepository invitationRepository;
	private final EntityManager entityManager;
	private final Clock clock;

	public WorkspaceService(
			UserRepository userRepository,
			WorkspaceRepository workspaceRepository,
			WorkspaceMembershipRepository membershipRepository,
			WorkspaceInvitationRepository invitationRepository,
			EntityManager entityManager,
			Clock clock) {
		this.userRepository = userRepository;
		this.workspaceRepository = workspaceRepository;
		this.membershipRepository = membershipRepository;
		this.invitationRepository = invitationRepository;
		this.entityManager = entityManager;
		this.clock = clock;
	}

	@Transactional
	public Workspace createWorkspace(String name, UUID ownerUserId) {
		User owner = userRepository.findById(ownerUserId)
				.orElseThrow(AuthenticatedUserNotFoundException::new);

		Workspace workspace = workspaceRepository.saveAndFlush(new Workspace(name));
		membershipRepository.save(new WorkspaceMembership(owner, workspace, WorkspaceRole.OWNER));

		return workspace;
	}

	@Transactional(readOnly = true)
	public List<Workspace> getWorkspacesForUser(UUID userId) {
		return membershipRepository.findAllByUser_Id(userId).stream()
				.map(WorkspaceMembership::getWorkspace)
				.toList();
	}

	@Transactional(readOnly = true)
	public Workspace getWorkspaceForUser(UUID workspaceId, UUID userId) {
		Workspace workspace = workspaceRepository.findById(workspaceId)
				.orElseThrow(WorkspaceNotFoundException::new);

		if (!membershipRepository.existsByWorkspace_IdAndUser_Id(workspaceId, userId)) {
			throw new WorkspaceAccessDeniedException();
		}

		return workspace;
	}

	@Transactional(readOnly = true)
	public List<WorkspaceMembership> getWorkspaceMembers(UUID workspaceId, UUID userId) {
		getWorkspaceForUser(workspaceId, userId);
		return membershipRepository.findAllByWorkspace_Id(workspaceId);
	}

	@Transactional
	public WorkspaceMembership addWorkspaceMember(UUID workspaceId, UUID requesterUserId, String email) {
		Workspace workspace = workspaceRepository.findById(workspaceId)
				.orElseThrow(WorkspaceNotFoundException::new);
		entityManager.lock(workspace, LockModeType.PESSIMISTIC_WRITE);

		WorkspaceMembership requesterMembership = membershipRepository
				.findByWorkspace_IdAndUser_Id(workspaceId, requesterUserId)
				.orElseThrow(WorkspaceAccessDeniedException::new);

		if (requesterMembership.getRole() != WorkspaceRole.OWNER
				&& requesterMembership.getRole() != WorkspaceRole.ADMIN) {
			throw new WorkspaceAccessDeniedException("Only workspace owners and admins can add members.");
		}

		User user = userRepository.findByEmail(email)
				.orElseThrow(UserNotFoundException::new);

		if (membershipRepository.existsByWorkspace_IdAndUser_Id(workspaceId, user.getId())) {
			throw new WorkspaceMembershipAlreadyExistsException();
		}

		WorkspaceInvitation pendingInvitation = invitationRepository
				.findPendingByWorkspaceAndInvitee(workspaceId, user.getId())
				.orElse(null);
		if (pendingInvitation != null && pendingInvitation.getExpiresAt().isAfter(clock.instant())) {
			throw new WorkspaceInvitationAlreadyPendingException();
		}

		WorkspaceMembership membership = new WorkspaceMembership(user, workspace, WorkspaceRole.MEMBER);
		try {
			return membershipRepository.saveAndFlush(membership);
		} catch (DataIntegrityViolationException exception) {
			if (isWorkspaceMembershipUniqueConstraintViolation(exception)) {
				throw new WorkspaceMembershipAlreadyExistsException(exception);
			}
			throw exception;
		}
	}

	@Transactional
	public void removeWorkspaceMember(UUID workspaceId, UUID requesterUserId, UUID targetUserId) {
		Workspace workspace = workspaceRepository.findById(workspaceId)
				.orElseThrow(WorkspaceNotFoundException::new);
		entityManager.lock(workspace, LockModeType.PESSIMISTIC_WRITE);

		WorkspaceMembership requesterMembership = membershipRepository
				.findByWorkspace_IdAndUser_Id(workspaceId, requesterUserId)
				.orElseThrow(WorkspaceAccessDeniedException::new);

		if (requesterUserId.equals(targetUserId)) {
			throw new WorkspaceSelfRemovalNotAllowedException();
		}

		WorkspaceRole requesterRole = requesterMembership.getRole();

		if (requesterRole != WorkspaceRole.OWNER && requesterRole != WorkspaceRole.ADMIN) {
			throw new WorkspaceAccessDeniedException("Only workspace owners and admins can remove members.");
		}

		WorkspaceMembership targetMembership = membershipRepository
				.findByWorkspace_IdAndUser_Id(workspaceId, targetUserId)
				.orElseThrow(WorkspaceMemberNotFoundException::new);

		if (targetMembership.getRole() == WorkspaceRole.OWNER) {
			throw new WorkspaceAccessDeniedException("Workspace owners cannot be removed.");
		}

		if (requesterRole == WorkspaceRole.ADMIN && targetMembership.getRole() != WorkspaceRole.MEMBER) {
			throw new WorkspaceAccessDeniedException("Admins can only remove members.");
		}

		membershipRepository.delete(targetMembership);
	}

	@Transactional
	public void leaveWorkspace(UUID workspaceId, UUID userId) {
		Workspace workspace = workspaceRepository.findById(workspaceId)
				.orElseThrow(WorkspaceNotFoundException::new);
		entityManager.lock(workspace, LockModeType.PESSIMISTIC_WRITE);

		WorkspaceMembership membership = membershipRepository
				.findByWorkspace_IdAndUser_Id(workspaceId, userId)
				.orElseThrow(WorkspaceMemberNotFoundException::new);

		if (membership.getRole() == WorkspaceRole.OWNER
				&& !membershipRepository.existsByWorkspace_IdAndRoleAndUser_IdNot(
						workspaceId, WorkspaceRole.OWNER, userId)) {
			throw new SoleWorkspaceOwnerCannotLeaveException();
		}

		membershipRepository.delete(membership);
	}

	@Transactional
	public void transferWorkspaceOwnership(UUID workspaceId, UUID requesterUserId, UUID targetUserId) {
		Workspace workspace = workspaceRepository.findById(workspaceId)
				.orElseThrow(WorkspaceNotFoundException::new);
		entityManager.lock(workspace, LockModeType.PESSIMISTIC_WRITE);

		WorkspaceMembership requesterMembership = membershipRepository
				.findByWorkspace_IdAndUser_Id(workspaceId, requesterUserId)
				.orElseThrow(WorkspaceAccessDeniedException::new);
		if (requesterMembership.getRole() != WorkspaceRole.OWNER) {
			throw new WorkspaceAccessDeniedException("Only workspace owners can transfer ownership.");
		}

		if (requesterUserId.equals(targetUserId)) {
			throw new WorkspaceSelfOwnershipTransferNotAllowedException();
		}

		WorkspaceMembership targetMembership = membershipRepository
				.findByWorkspace_IdAndUser_Id(workspaceId, targetUserId)
				.orElseThrow(WorkspaceMemberNotFoundException::new);

		requesterMembership.changeRole(WorkspaceRole.ADMIN);
		targetMembership.changeRole(WorkspaceRole.OWNER);
	}

	private boolean isWorkspaceMembershipUniqueConstraintViolation(Throwable exception) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConstraintViolationException constraintViolation
					&& WORKSPACE_MEMBERSHIP_UNIQUE_CONSTRAINT.equals(constraintViolation.getConstraintName())) {
				return true;
			}
		}
		return false;
	}
}
