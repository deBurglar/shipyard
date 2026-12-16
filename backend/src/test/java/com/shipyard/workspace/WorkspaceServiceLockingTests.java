package com.shipyard.workspace;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.shipyard.user.User;
import com.shipyard.user.UserRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

class WorkspaceServiceLockingTests {

	@Test
	void memberAdditionLocksWorkspaceBeforeMembershipChecks() {
		UserRepository userRepository = mock(UserRepository.class);
		WorkspaceRepository workspaceRepository = mock(WorkspaceRepository.class);
		WorkspaceMembershipRepository membershipRepository = mock(WorkspaceMembershipRepository.class);
		WorkspaceInvitationRepository invitationRepository = mock(WorkspaceInvitationRepository.class);
		EntityManager entityManager = mock(EntityManager.class);
		Clock clock = Clock.fixed(Instant.parse("2026-12-17T00:00:00Z"), ZoneOffset.UTC);

		WorkspaceService workspaceService = new WorkspaceService(
				userRepository,
				workspaceRepository,
				membershipRepository,
				invitationRepository,
				entityManager,
				clock);

		UUID workspaceId = UUID.randomUUID();
		UUID requesterId = UUID.randomUUID();
		Workspace workspace = new Workspace("Lock ordering");
		User requester = new User("Owner", "owner@example.test", "test-hash");
		User invitee = new User("Invitee", "invitee@example.test", "test-hash");
		WorkspaceMembership requesterMembership =
				new WorkspaceMembership(requester, workspace, WorkspaceRole.OWNER);

		when(workspaceRepository.findById(workspaceId)).thenReturn(Optional.of(workspace));
		when(membershipRepository.findByWorkspace_IdAndUser_Id(workspaceId, requesterId))
				.thenReturn(Optional.of(requesterMembership));
		when(userRepository.findByEmail(invitee.getEmail())).thenReturn(Optional.of(invitee));
		when(membershipRepository.existsByWorkspace_IdAndUser_Id(workspaceId, invitee.getId()))
				.thenReturn(false);
		when(invitationRepository.findPendingByWorkspaceAndInvitee(workspaceId, invitee.getId()))
				.thenReturn(Optional.empty());
		when(membershipRepository.saveAndFlush(any(WorkspaceMembership.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));

		WorkspaceMembership addedMembership = workspaceService.addWorkspaceMember(
				workspaceId,
				requesterId,
				invitee.getEmail());

		assertNotNull(addedMembership);
		InOrder callOrder = inOrder(
				workspaceRepository,
				entityManager,
				membershipRepository,
				userRepository,
				invitationRepository);
		callOrder.verify(workspaceRepository).findById(workspaceId);
		callOrder.verify(entityManager).lock(workspace, LockModeType.PESSIMISTIC_WRITE);
		callOrder.verify(membershipRepository).findByWorkspace_IdAndUser_Id(workspaceId, requesterId);
		callOrder.verify(userRepository).findByEmail(invitee.getEmail());
		callOrder.verify(membershipRepository).existsByWorkspace_IdAndUser_Id(workspaceId, invitee.getId());
		callOrder.verify(invitationRepository)
				.findPendingByWorkspaceAndInvitee(workspaceId, invitee.getId());
		callOrder.verify(membershipRepository).saveAndFlush(any(WorkspaceMembership.class));
	}
}
