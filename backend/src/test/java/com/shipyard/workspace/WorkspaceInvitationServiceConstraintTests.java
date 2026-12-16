package com.shipyard.workspace;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.shipyard.user.User;
import com.shipyard.user.UserRepository;

@SpringBootTest
class WorkspaceInvitationServiceConstraintTests {

	private static final String PENDING_INVITATION_INDEX =
			"uq_workspace_invitations_pending_workspace_invitee";

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private WorkspaceRepository workspaceRepository;

	@Autowired
	private WorkspaceMembershipRepository membershipRepository;

	@Autowired
	private WorkspaceInvitationService invitationService;

	@MockitoBean
	private WorkspaceInvitationRepository invitationRepository;

	private Scenario scenario;

	@BeforeEach
	void setUp() {
		User requester = createUser("Requester");
		User invitee = createUser("Invitee");
		Workspace workspace = workspaceRepository.saveAndFlush(
				new Workspace("Invitation constraint " + UUID.randomUUID()));
		membershipRepository.saveAndFlush(
				new WorkspaceMembership(requester, workspace, WorkspaceRole.OWNER));
		scenario = new Scenario(workspace, requester, invitee);

		when(invitationRepository.findPendingByWorkspaceAndInviteeForUpdate(
				workspace.getId(), invitee.getId()))
				.thenReturn(Optional.empty());
	}

	@Test
	void pendingInvitationIndexViolationMapsToDuplicatePendingException() {
		when(invitationRepository.saveAndFlush(any(WorkspaceInvitation.class)))
				.thenThrow(integrityViolation(PENDING_INVITATION_INDEX));

		assertThrows(WorkspaceInvitationAlreadyPendingException.class, () -> invitationService.createInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				scenario.invitee().getEmail()));
	}

	@Test
	void unrelatedIntegrityViolationIsPropagated() {
		DataIntegrityViolationException failure =
				integrityViolation("uq_workspace_invitations_token_hash");
		when(invitationRepository.saveAndFlush(any(WorkspaceInvitation.class))).thenThrow(failure);

		DataIntegrityViolationException thrown = assertThrows(
				DataIntegrityViolationException.class,
				() -> invitationService.createInvitation(
						scenario.workspace().getId(),
						scenario.requester().getId(),
						scenario.invitee().getEmail()));

		assertSame(failure, thrown);
	}

	private DataIntegrityViolationException integrityViolation(String constraintName) {
		return new DataIntegrityViolationException(
				"Database constraint violation.",
				new ConstraintViolationException(
						"Database constraint violation.",
						new SQLException("Database constraint violation."),
						"insert into workspace_invitations",
						constraintName));
	}

	private User createUser(String name) {
		return userRepository.saveAndFlush(
				new User(name, UUID.randomUUID() + "@example.test", "test-hash"));
	}

	private record Scenario(Workspace workspace, User requester, User invitee) {
	}
}
