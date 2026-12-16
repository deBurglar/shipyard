package com.shipyard.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.shipyard.user.User;
import com.shipyard.user.UserRepository;

import jakarta.persistence.EntityManager;

@SpringBootTest
class WorkspaceInvitationAcceptanceTransactionTests {

	private static final Instant NOW = Instant.parse("2026-12-17T00:00:00Z");
	private static final String WORKSPACE_MEMBERSHIP_UNIQUE_CONSTRAINT =
			"uq_workspace_memberships_workspace_user";

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private WorkspaceRepository workspaceRepository;

	@Autowired
	private WorkspaceInvitationRepository invitationRepository;

	@Autowired
	private WorkspaceInvitationService invitationService;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoBean
	private WorkspaceMembershipRepository membershipRepository;

	@MockitoBean
	private Clock clock;

	@BeforeEach
	void setUpClock() {
		when(clock.instant()).thenReturn(NOW);
	}

	@Test
	void membershipInsertFailureRollsBackInvitationAcceptance() {
		InvitationScenario scenario = createScenario();
		doAnswer(invocation -> {
			entityManager.persist(invocation.getArgument(0));
			entityManager.flush();
			throw new IllegalStateException("Simulated membership insert failure.");
		}).when(membershipRepository).saveAndFlush(any(WorkspaceMembership.class));

		assertThrows(IllegalStateException.class, () -> invitationService.acceptInvitation(
				scenario.rawToken(),
				scenario.invitee().getId()));

		assertEquals(
				WorkspaceInvitationStatus.PENDING,
				invitationRepository.findById(scenario.invitation().getId()).orElseThrow().getStatus());
		assertEquals(0L, membershipCount(scenario));
	}

	@Test
	void exactMembershipUniqueConstraintMapsToAlreadyMember() {
		InvitationScenario scenario = createScenario();
		when(membershipRepository.saveAndFlush(any(WorkspaceMembership.class)))
				.thenThrow(integrityViolation(WORKSPACE_MEMBERSHIP_UNIQUE_CONSTRAINT));

		assertThrows(WorkspaceInviteeAlreadyMemberException.class, () -> invitationService.acceptInvitation(
				scenario.rawToken(),
				scenario.invitee().getId()));

		assertEquals(
				WorkspaceInvitationStatus.PENDING,
				invitationRepository.findById(scenario.invitation().getId()).orElseThrow().getStatus());
		assertEquals(0L, membershipCount(scenario));
	}

	@Test
	void unrelatedMembershipIntegrityViolationIsPropagatedAndRolledBack() {
		InvitationScenario scenario = createScenario();
		DataIntegrityViolationException failure =
				integrityViolation("fk_workspace_memberships_user");
		when(membershipRepository.saveAndFlush(any(WorkspaceMembership.class))).thenThrow(failure);

		DataIntegrityViolationException thrown = assertThrows(
				DataIntegrityViolationException.class,
				() -> invitationService.acceptInvitation(
						scenario.rawToken(),
						scenario.invitee().getId()));

		assertSame(failure, thrown);
		assertEquals(
				WorkspaceInvitationStatus.PENDING,
				invitationRepository.findById(scenario.invitation().getId()).orElseThrow().getStatus());
		assertEquals(0L, membershipCount(scenario));
	}

	private InvitationScenario createScenario() {
		User invitee = userRepository.saveAndFlush(
				new User("Invitee", UUID.randomUUID() + "@example.test", "test-hash"));
		User inviter = userRepository.saveAndFlush(
				new User("Inviter", UUID.randomUUID() + "@example.test", "test-hash"));
		Workspace workspace = workspaceRepository.saveAndFlush(
				new Workspace("Acceptance rollback " + UUID.randomUUID()));
		String rawToken = WorkspaceInvitationTokenUtil.generateToken();
		WorkspaceInvitation invitation = invitationRepository.saveAndFlush(new WorkspaceInvitation(
				workspace,
				invitee,
				inviter,
				WorkspaceInvitationTokenUtil.hashToken(rawToken),
				NOW.plusSeconds(24 * 60 * 60)));

		when(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), invitee.getId()))
				.thenReturn(false);

		return new InvitationScenario(workspace, invitee, invitation, rawToken);
	}

	private long membershipCount(InvitationScenario scenario) {
		return jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM workspace_memberships WHERE workspace_id = ? AND user_id = ?",
				Long.class,
				scenario.workspace().getId(),
				scenario.invitee().getId());
	}

	private DataIntegrityViolationException integrityViolation(String constraintName) {
		return new DataIntegrityViolationException(
				"Database constraint violation.",
				new ConstraintViolationException(
						"Database constraint violation.",
						new SQLException("Database constraint violation."),
						"insert into workspace_memberships",
						constraintName));
	}

	private record InvitationScenario(
			Workspace workspace,
			User invitee,
			WorkspaceInvitation invitation,
			String rawToken) {
	}
}
