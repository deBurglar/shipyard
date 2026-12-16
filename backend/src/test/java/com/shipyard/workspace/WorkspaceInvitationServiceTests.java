package com.shipyard.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.persistence.EntityManager;

import com.shipyard.user.User;
import com.shipyard.user.UserNotFoundException;
import com.shipyard.user.UserRepository;

@SpringBootTest
class WorkspaceInvitationServiceTests {

	private static final Instant NOW = Instant.parse("2026-12-17T00:00:00Z");

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private WorkspaceRepository workspaceRepository;

	@Autowired
	private WorkspaceMembershipRepository membershipRepository;

	@Autowired
	private WorkspaceInvitationRepository invitationRepository;

	@Autowired
	private WorkspaceInvitationService invitationService;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private EntityManager entityManager;

	@MockitoBean
	private Clock clock;

	@BeforeEach
	void setUpClock() {
		when(clock.instant()).thenReturn(NOW);
	}

	@Test
	void ownerCanCreateInvitationAndOnlyHashIsPersisted() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);

		CreateWorkspaceInvitationResponse response = invitationService.createInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				scenario.invitee().getEmail());

		assertNotEquals(response.token(), WorkspaceInvitationTokenUtil.hashToken(response.token()));
		assertEquals(scenario.invitee().getEmail(), response.invitedEmail());
		assertEquals(NOW.plusSeconds(7 * 24 * 60 * 60), response.expiresAt());

		WorkspaceInvitation saved = invitationRepository.findById(response.invitationId()).orElseThrow();
		String expectedHash = WorkspaceInvitationTokenUtil.hashToken(response.token());
		assertEquals(expectedHash, saved.getTokenHash());
		assertEquals(WorkspaceRole.MEMBER, saved.getRole());
		assertEquals(WorkspaceInvitationStatus.PENDING, saved.getStatus());
		assertTrue(invitationRepository.findByTokenHash(expectedHash).isPresent());
		assertFalse(invitationRepository.findByTokenHash(response.token()).isPresent());
	}

	@Test
	void adminCanCreateInvitation() {
		Scenario scenario = createScenario(WorkspaceRole.ADMIN);

		CreateWorkspaceInvitationResponse response = invitationService.createInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				scenario.invitee().getEmail());

		assertTrue(invitationRepository.findById(response.invitationId()).isPresent());
	}

	@Test
	void memberCannotCreateInvitation() {
		Scenario scenario = createScenario(WorkspaceRole.MEMBER);

		assertThrows(WorkspaceAccessDeniedException.class, () -> invitationService.createInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				scenario.invitee().getEmail()));

		assertTrue(invitationRepository.findAllByWorkspace_Id(scenario.workspace().getId()).isEmpty());
	}

	@Test
	void nonmemberCannotCreateInvitation() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		User nonmember = createUser("Nonmember");

		assertThrows(WorkspaceAccessDeniedException.class, () -> invitationService.createInvitation(
				scenario.workspace().getId(),
				nonmember.getId(),
				scenario.invitee().getEmail()));
	}

	@Test
	void unknownWorkspaceReturnsNotFound() {
		User requester = createUser("Requester");

		assertThrows(WorkspaceNotFoundException.class, () -> invitationService.createInvitation(
				UUID.randomUUID(),
				requester.getId(),
				"invitee@example.test"));
	}

	@Test
	void unregisteredEmailReturnsNotFound() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);

		assertThrows(UserNotFoundException.class, () -> invitationService.createInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				"missing-" + UUID.randomUUID() + "@example.test"));
	}

	@Test
	void existingMemberCannotBeInvited() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		membershipRepository.saveAndFlush(
				new WorkspaceMembership(scenario.invitee(), scenario.workspace(), WorkspaceRole.MEMBER));

		assertThrows(WorkspaceInviteeAlreadyMemberException.class, () -> invitationService.createInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				scenario.invitee().getEmail()));
	}

	@Test
	void unexpiredPendingInvitationCannotBeDuplicated() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		invitationRepository.saveAndFlush(new WorkspaceInvitation(
				scenario.workspace(),
				scenario.invitee(),
				scenario.requester(),
				"existing-token-hash-" + UUID.randomUUID(),
				NOW.plusSeconds(1)));

		assertThrows(WorkspaceInvitationAlreadyPendingException.class, () -> invitationService.createInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				scenario.invitee().getEmail()));
	}

	@Test
	void expiredPendingInvitationIsExpiredAndReplaced() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		WorkspaceInvitation expiredInvitation = invitationRepository.saveAndFlush(new WorkspaceInvitation(
				scenario.workspace(),
				scenario.invitee(),
				scenario.requester(),
				"expired-token-hash-" + UUID.randomUUID(),
				NOW));

		CreateWorkspaceInvitationResponse response = invitationService.createInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				scenario.invitee().getEmail());

		assertEquals(WorkspaceInvitationStatus.EXPIRED,
				invitationRepository.findById(expiredInvitation.getId()).orElseThrow().getStatus());
		assertEquals(2, invitationRepository.findAllByWorkspace_Id(scenario.workspace().getId()).size());
		assertEquals(WorkspaceInvitationStatus.PENDING,
				invitationRepository.findById(response.invitationId()).orElseThrow().getStatus());
		assertTrue(invitationRepository.findPendingByWorkspaceAndInvitee(
				scenario.workspace().getId(), scenario.invitee().getId()).isPresent());
	}

	@Test
	void creationAndExpirationTransitionRollBackTogether() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		WorkspaceInvitation expiredInvitation = invitationRepository.saveAndFlush(new WorkspaceInvitation(
				scenario.workspace(),
				scenario.invitee(),
				scenario.requester(),
				"rollback-expired-token-hash-" + UUID.randomUUID(),
				NOW));

		assertThrows(IllegalStateException.class, () -> new TransactionTemplate(transactionManager)
				.executeWithoutResult(status -> {
					invitationService.createInvitation(
							scenario.workspace().getId(),
							scenario.requester().getId(),
							scenario.invitee().getEmail());
					throw new IllegalStateException("Simulated failure after invitation creation.");
				}));

		assertEquals(WorkspaceInvitationStatus.PENDING,
				invitationRepository.findById(expiredInvitation.getId()).orElseThrow().getStatus());
		assertEquals(1, invitationRepository.findAllByWorkspace_Id(scenario.workspace().getId()).size());
	}

	@Test
	void ownerCanRevokePendingInvitation() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		WorkspaceInvitation invitation = createInvitation(
				scenario, scenario.requester(), WorkspaceInvitationStatus.PENDING);

		invitationService.revokeInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				invitation.getId());

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.REVOKED);
	}

	@Test
	void adminCanRevokeInvitationCreatedByAnotherOwner() {
		Scenario scenario = createScenario(WorkspaceRole.ADMIN);
		User creator = createUser("Original owner");
		membershipRepository.saveAndFlush(
				new WorkspaceMembership(creator, scenario.workspace(), WorkspaceRole.OWNER));
		WorkspaceInvitation invitation = createInvitation(
				scenario, creator, WorkspaceInvitationStatus.PENDING);

		invitationService.revokeInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				invitation.getId());

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.REVOKED);
	}

	@Test
	void memberCannotRevokeInvitation() {
		Scenario scenario = createScenario(WorkspaceRole.MEMBER);
		WorkspaceInvitation invitation = createInvitation(
				scenario, scenario.requester(), WorkspaceInvitationStatus.PENDING);

		assertThrows(WorkspaceAccessDeniedException.class, () -> invitationService.revokeInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				invitation.getId()));

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.PENDING);
	}

	@Test
	void nonmemberCannotRevokeInvitation() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		User nonmember = createUser("Nonmember");
		WorkspaceInvitation invitation = createInvitation(
				scenario, scenario.requester(), WorkspaceInvitationStatus.PENDING);

		assertThrows(WorkspaceAccessDeniedException.class, () -> invitationService.revokeInvitation(
				scenario.workspace().getId(),
				nonmember.getId(),
				invitation.getId()));

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.PENDING);
	}

	@Test
	void unknownWorkspaceReturnsNotFoundWhenRevoking() {
		User requester = createUser("Requester");

		assertThrows(WorkspaceNotFoundException.class, () -> invitationService.revokeInvitation(
				UUID.randomUUID(),
				requester.getId(),
				UUID.randomUUID()));
	}

	@Test
	void unknownInvitationReturnsNotFoundWhenRevoking() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);

		assertThrows(WorkspaceInvitationNotFoundException.class, () -> invitationService.revokeInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				UUID.randomUUID()));
	}

	@Test
	void invitationFromAnotherWorkspaceCannotBeRevoked() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		Scenario otherScenario = createScenario(WorkspaceRole.OWNER);
		WorkspaceInvitation invitation = createInvitation(
				otherScenario, otherScenario.requester(), WorkspaceInvitationStatus.PENDING);

		assertThrows(WorkspaceInvitationNotFoundException.class, () -> invitationService.revokeInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				invitation.getId()));

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.PENDING);
	}

	@Test
	void alreadyRevokedInvitationCannotBeRevokedAgain() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		WorkspaceInvitation invitation = createInvitation(
				scenario, scenario.requester(), WorkspaceInvitationStatus.REVOKED);

		assertThrows(WorkspaceInvitationRevokedException.class, () -> invitationService.revokeInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				invitation.getId()));

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.REVOKED);
	}

	@Test
	void acceptedInvitationCannotBeRevoked() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		WorkspaceInvitation invitation = createInvitation(
				scenario, scenario.requester(), WorkspaceInvitationStatus.ACCEPTED);

		assertThrows(WorkspaceInvitationAlreadyAcceptedException.class,
				() -> invitationService.revokeInvitation(
						scenario.workspace().getId(),
						scenario.requester().getId(),
						invitation.getId()));

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.ACCEPTED);
	}

	@Test
	void expiredInvitationCannotBeRevoked() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		WorkspaceInvitation invitation = createInvitation(
				scenario, scenario.requester(), WorkspaceInvitationStatus.EXPIRED);

		assertThrows(WorkspaceInvitationExpiredException.class, () -> invitationService.revokeInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				invitation.getId()));

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.EXPIRED);
	}

	@Test
	void pendingInvitationAtExpiryIsExpiredAndCommittedInsteadOfRevoked() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		WorkspaceInvitation invitation = invitationRepository.saveAndFlush(new WorkspaceInvitation(
				scenario.workspace(),
				scenario.invitee(),
				scenario.requester(),
				"expired-on-revoke-" + UUID.randomUUID(),
				NOW));

		assertThrows(WorkspaceInvitationExpiredException.class, () -> invitationService.revokeInvitation(
				scenario.workspace().getId(),
				scenario.requester().getId(),
				invitation.getId()));

		WorkspaceInvitationStatus statusInNewTransaction =
				new TransactionTemplate(transactionManager).execute(status ->
						invitationRepository.findById(invitation.getId()).orElseThrow().getStatus());
		assertEquals(WorkspaceInvitationStatus.EXPIRED, statusInNewTransaction);
	}

	@Test
	void revocationRollsBackWhenTheTransactionFailsAfterFlush() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		WorkspaceInvitation invitation = createInvitation(
				scenario, scenario.requester(), WorkspaceInvitationStatus.PENDING);

		assertThrows(IllegalStateException.class, () -> new TransactionTemplate(transactionManager)
				.executeWithoutResult(status -> {
					invitationService.revokeInvitation(
							scenario.workspace().getId(),
							scenario.requester().getId(),
							invitation.getId());
					entityManager.flush();
					throw new IllegalStateException("Simulated failure after invitation revocation.");
				}));

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.PENDING);
	}

	@Test
	void inviteeCanAcceptAndCreatesExactlyOneMemberMembership() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		InvitationToken invitationToken = createInvitationForAcceptance(
				scenario, WorkspaceInvitationStatus.PENDING, NOW.plusSeconds(24 * 60 * 60));

		invitationService.acceptInvitation(invitationToken.rawToken(), scenario.invitee().getId());

		assertInvitationStatus(invitationToken.invitation(), WorkspaceInvitationStatus.ACCEPTED);
		WorkspaceMembership membership = membershipRepository
				.findByWorkspace_IdAndUser_Id(scenario.workspace().getId(), scenario.invitee().getId())
				.orElseThrow();
		assertEquals(WorkspaceRole.MEMBER, membership.getRole());
		Long membershipCount = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM workspace_memberships WHERE workspace_id = ? AND user_id = ?",
				Long.class,
				scenario.workspace().getId(),
				scenario.invitee().getId());
		assertEquals(1L, membershipCount);
	}

	@Test
	void wrongAuthenticatedUserCannotAcceptInvitation() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		InvitationToken invitationToken = createInvitationForAcceptance(
				scenario, WorkspaceInvitationStatus.PENDING, NOW.plusSeconds(24 * 60 * 60));
		User otherUser = createUser("Other user");

		assertThrows(WorkspaceAccessDeniedException.class, () -> invitationService.acceptInvitation(
				invitationToken.rawToken(),
				otherUser.getId()));

		assertInvitationStatus(invitationToken.invitation(), WorkspaceInvitationStatus.PENDING);
		assertFalse(membershipRepository.existsByWorkspace_IdAndUser_Id(
				scenario.workspace().getId(), scenario.invitee().getId()));
	}

	@Test
	void invalidTokenReturnsNotFound() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);

		assertThrows(WorkspaceInvitationNotFoundException.class, () -> invitationService.acceptInvitation(
				"unknown-token-" + UUID.randomUUID(),
				scenario.invitee().getId()));
	}

	@Test
	void revokedInvitationCannotBeAccepted() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		InvitationToken invitationToken = createInvitationForAcceptance(
				scenario, WorkspaceInvitationStatus.REVOKED, NOW.plusSeconds(24 * 60 * 60));

		assertThrows(WorkspaceInvitationRevokedException.class, () -> invitationService.acceptInvitation(
				invitationToken.rawToken(),
				scenario.invitee().getId()));

		assertInvitationStatus(invitationToken.invitation(), WorkspaceInvitationStatus.REVOKED);
	}

	@Test
	void previouslyExpiredInvitationCannotBeAccepted() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		InvitationToken invitationToken = createInvitationForAcceptance(
				scenario, WorkspaceInvitationStatus.EXPIRED, NOW);

		assertThrows(WorkspaceInvitationExpiredException.class, () -> invitationService.acceptInvitation(
				invitationToken.rawToken(),
				scenario.invitee().getId()));

		assertInvitationStatus(invitationToken.invitation(), WorkspaceInvitationStatus.EXPIRED);
	}

	@Test
	void pendingInvitationAtExactExpiryTransitionsAndCommitsBeforeException() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		InvitationToken invitationToken = createInvitationForAcceptance(
				scenario, WorkspaceInvitationStatus.PENDING, NOW);

		assertThrows(WorkspaceInvitationExpiredException.class, () -> invitationService.acceptInvitation(
				invitationToken.rawToken(),
				scenario.invitee().getId()));

		assertEquals(WorkspaceInvitationStatus.EXPIRED,
				loadInvitationStatusInNewTransaction(invitationToken.invitation().getId()));
		assertFalse(membershipRepository.existsByWorkspace_IdAndUser_Id(
				scenario.workspace().getId(), scenario.invitee().getId()));
	}

	@Test
	void pendingInvitationAfterExpiryTransitionsAndCommitsBeforeException() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		InvitationToken invitationToken = createInvitationForAcceptance(
				scenario, WorkspaceInvitationStatus.PENDING, NOW.minusSeconds(1));

		assertThrows(WorkspaceInvitationExpiredException.class, () -> invitationService.acceptInvitation(
				invitationToken.rawToken(),
				scenario.invitee().getId()));

		assertEquals(WorkspaceInvitationStatus.EXPIRED,
				loadInvitationStatusInNewTransaction(invitationToken.invitation().getId()));
	}

	@Test
	void alreadyAcceptedInvitationCannotBeAcceptedAgain() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		InvitationToken invitationToken = createInvitationForAcceptance(
				scenario, WorkspaceInvitationStatus.ACCEPTED, NOW.plusSeconds(24 * 60 * 60));

		assertThrows(WorkspaceInvitationAlreadyAcceptedException.class, () -> invitationService.acceptInvitation(
				invitationToken.rawToken(),
				scenario.invitee().getId()));

		assertInvitationStatus(invitationToken.invitation(), WorkspaceInvitationStatus.ACCEPTED);
	}

	@Test
	void existingMembershipIsNotDuplicatedOrChangedDuringAcceptance() {
		Scenario scenario = createScenario(WorkspaceRole.OWNER);
		WorkspaceMembership existingMembership = membershipRepository.saveAndFlush(
				new WorkspaceMembership(scenario.invitee(), scenario.workspace(), WorkspaceRole.ADMIN));
		InvitationToken invitationToken = createInvitationForAcceptance(
				scenario, WorkspaceInvitationStatus.PENDING, NOW.plusSeconds(24 * 60 * 60));

		assertThrows(WorkspaceInviteeAlreadyMemberException.class, () -> invitationService.acceptInvitation(
				invitationToken.rawToken(),
				scenario.invitee().getId()));

		assertInvitationStatus(invitationToken.invitation(), WorkspaceInvitationStatus.PENDING);
		assertEquals(WorkspaceRole.ADMIN, membershipRepository
				.findByWorkspace_IdAndUser_Id(scenario.workspace().getId(), scenario.invitee().getId())
				.orElseThrow()
				.getRole());
		assertEquals(existingMembership.getId(), membershipRepository
				.findByWorkspace_IdAndUser_Id(scenario.workspace().getId(), scenario.invitee().getId())
				.orElseThrow()
				.getId());
	}

	private WorkspaceInvitation createInvitation(
			Scenario scenario,
			User inviter,
			WorkspaceInvitationStatus status) {
		Instant expiresAt = status == WorkspaceInvitationStatus.EXPIRED
				? NOW
				: NOW.plusSeconds(24 * 60 * 60);
		WorkspaceInvitation invitation = new WorkspaceInvitation(
				scenario.workspace(),
				scenario.invitee(),
				inviter,
				"invitation-hash-" + UUID.randomUUID(),
				expiresAt);

		switch (status) {
			case PENDING -> {
			}
			case REVOKED -> invitation.revoke();
			case ACCEPTED -> invitation.accept(NOW);
			case EXPIRED -> invitation.expire(NOW);
		}

		return invitationRepository.saveAndFlush(invitation);
	}

	private InvitationToken createInvitationForAcceptance(
			Scenario scenario,
			WorkspaceInvitationStatus status,
			Instant expiresAt) {
		String rawToken = WorkspaceInvitationTokenUtil.generateToken();
		WorkspaceInvitation invitation = new WorkspaceInvitation(
				scenario.workspace(),
				scenario.invitee(),
				scenario.requester(),
				WorkspaceInvitationTokenUtil.hashToken(rawToken),
				expiresAt);

		switch (status) {
			case PENDING -> {
			}
			case REVOKED -> invitation.revoke();
			case ACCEPTED -> invitation.accept(NOW);
			case EXPIRED -> invitation.expire(NOW);
		}

		return new InvitationToken(invitationRepository.saveAndFlush(invitation), rawToken);
	}

	private WorkspaceInvitationStatus loadInvitationStatusInNewTransaction(UUID invitationId) {
		return new TransactionTemplate(transactionManager).execute(status ->
				invitationRepository.findById(invitationId).orElseThrow().getStatus());
	}

	private void assertInvitationStatus(
			WorkspaceInvitation invitation,
			WorkspaceInvitationStatus expectedStatus) {
		assertEquals(
				expectedStatus,
				invitationRepository.findById(invitation.getId()).orElseThrow().getStatus());
	}

	private Scenario createScenario(WorkspaceRole requesterRole) {
		User requester = createUser("Requester");
		User invitee = createUser("Invitee");
		Workspace workspace = workspaceRepository.saveAndFlush(
				new Workspace("Invitation " + UUID.randomUUID()));
		membershipRepository.saveAndFlush(
				new WorkspaceMembership(requester, workspace, requesterRole));

		return new Scenario(workspace, requester, invitee);
	}

	private User createUser(String name) {
		return userRepository.saveAndFlush(
				new User(name, UUID.randomUUID() + "@example.test", "test-hash"));
	}

	private record Scenario(Workspace workspace, User requester, User invitee) {
	}

	private record InvitationToken(WorkspaceInvitation invitation, String rawToken) {
	}
}
