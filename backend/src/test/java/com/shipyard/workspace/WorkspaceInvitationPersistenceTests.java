package com.shipyard.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.shipyard.user.User;
import com.shipyard.user.UserRepository;

import jakarta.persistence.EntityManager;

@SpringBootTest
@Transactional
class WorkspaceInvitationPersistenceTests {

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private WorkspaceRepository workspaceRepository;

	@Autowired
	private WorkspaceInvitationRepository invitationRepository;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void invitationPersistsRelationshipsEmailSnapshotAndMemberRole() {
		InvitationScenario scenario = createScenario();
		Instant expiresAt = Instant.now().plusSeconds(3600).truncatedTo(ChronoUnit.MICROS);
		WorkspaceInvitation invitation = invitationRepository.saveAndFlush(
				new WorkspaceInvitation(
						scenario.workspace(),
						scenario.invitee(),
						scenario.inviter(),
						"hash-" + UUID.randomUUID(),
						expiresAt));

		UUID invitationId = invitation.getId();
		String tokenHash = invitation.getTokenHash();
		entityManager.clear();

		WorkspaceInvitation persisted = invitationRepository.findById(invitationId).orElseThrow();
		assertNotNull(persisted.getId());
		assertEquals(scenario.workspace().getId(), persisted.getWorkspace().getId());
		assertEquals(scenario.invitee().getId(), persisted.getInvitee().getId());
		assertEquals(scenario.inviter().getId(), persisted.getInviter().getId());
		assertEquals(scenario.invitee().getEmail(), persisted.getInvitedEmail());
		assertEquals(WorkspaceRole.MEMBER, persisted.getRole());
		assertEquals(WorkspaceInvitationStatus.PENDING, persisted.getStatus());
		assertEquals(expiresAt, persisted.getExpiresAt());
		assertNotNull(persisted.getCreatedAt());
		assertNull(persisted.getAcceptedAt());
		assertEquals(tokenHash, persisted.getTokenHash());

		assertTrue(invitationRepository.findByTokenHash(tokenHash).isPresent());
		assertTrue(invitationRepository.findByWorkspace_IdAndId(
				scenario.workspace().getId(), invitationId).isPresent());
		assertEquals(1, invitationRepository.findAllByWorkspace_Id(scenario.workspace().getId()).size());
		assertTrue(invitationRepository.findPendingByWorkspaceAndInvitee(
				scenario.workspace().getId(), scenario.invitee().getId()).isPresent());
		assertTrue(invitationRepository.findByTokenHashForUpdate(tokenHash).isPresent());
		assertTrue(invitationRepository.findByWorkspaceAndIdForUpdate(
				scenario.workspace().getId(), invitationId).isPresent());
		assertTrue(invitationRepository.findPendingByWorkspaceAndInviteeForUpdate(
				scenario.workspace().getId(), scenario.invitee().getId()).isPresent());
	}

	@Test
	void invitationStatusesPersistAsStringsAndAcceptanceTimestampIsRecorded() {
		InvitationScenario scenario = createScenario();
		Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
		WorkspaceInvitation accepted = invitationRepository.saveAndFlush(
				newInvitation(scenario, "accepted-hash", now.plusSeconds(3600)));
		accepted.accept(now);
		entityManager.flush();

		WorkspaceInvitation revoked = invitationRepository.saveAndFlush(
				newInvitation(scenario, "revoked-hash", now.plusSeconds(3600)));
		revoked.revoke();
		entityManager.flush();

		WorkspaceInvitation expired = invitationRepository.saveAndFlush(
				newInvitation(scenario, "expired-hash", now.minusSeconds(1)));
		expired.expire(now);
		invitationRepository.flush();
		entityManager.clear();

		assertEquals(WorkspaceInvitationStatus.ACCEPTED,
				invitationRepository.findByTokenHash("accepted-hash").orElseThrow().getStatus());
		assertEquals(WorkspaceInvitationStatus.REVOKED,
				invitationRepository.findByTokenHash("revoked-hash").orElseThrow().getStatus());
		assertEquals(WorkspaceInvitationStatus.EXPIRED,
				invitationRepository.findByTokenHash("expired-hash").orElseThrow().getStatus());
		assertNotNull(invitationRepository.findByTokenHash("accepted-hash").orElseThrow().getAcceptedAt());
		assertNull(invitationRepository.findByTokenHash("revoked-hash").orElseThrow().getAcceptedAt());
		assertNull(invitationRepository.findByTokenHash("expired-hash").orElseThrow().getAcceptedAt());
		assertEquals("ACCEPTED", jdbcTemplate.queryForObject(
				"SELECT status FROM workspace_invitations WHERE token_hash = ?",
				String.class,
				"accepted-hash"));
	}

	@Test
	void tokenHashMustBeUnique() {
		InvitationScenario first = createScenario();
		InvitationScenario second = createScenario();
		invitationRepository.saveAndFlush(newInvitation(first, "duplicate-hash", Instant.now().plusSeconds(3600)));

		assertThrows(DataIntegrityViolationException.class, () -> invitationRepository.saveAndFlush(
				newInvitation(second, "duplicate-hash", Instant.now().plusSeconds(3600))));
	}

	@Test
	void onlyOnePendingInvitationCanExistForWorkspaceAndInvitee() {
		InvitationScenario scenario = createScenario();
		invitationRepository.saveAndFlush(
				newInvitation(scenario, "first-pending-hash", Instant.now().plusSeconds(3600)));

		assertThrows(DataIntegrityViolationException.class, () -> invitationRepository.saveAndFlush(
				newInvitation(scenario, "second-pending-hash", Instant.now().plusSeconds(3600))));
	}

	@Test
	void newPendingInvitationIsAllowedAfterPreviousInvitationIsAcceptedRevokedOrExpired() {
		InvitationScenario scenario = createScenario();
		Instant now = Instant.now();

		WorkspaceInvitation accepted = invitationRepository.saveAndFlush(
				newInvitation(scenario, "accepted-before-new-hash", now.plusSeconds(3600)));
		accepted.accept(now);
		entityManager.flush();
		invitationRepository.saveAndFlush(
				newInvitation(scenario, "new-after-accepted-hash", now.plusSeconds(3600)));

		WorkspaceInvitation revoked = invitationRepository.findPendingByWorkspaceAndInvitee(
				scenario.workspace().getId(), scenario.invitee().getId()).orElseThrow();
		revoked.revoke();
		entityManager.flush();
		invitationRepository.saveAndFlush(
				newInvitation(scenario, "new-after-revoked-hash", now.plusSeconds(3600)));

		WorkspaceInvitation expired = invitationRepository.findPendingByWorkspaceAndInvitee(
				scenario.workspace().getId(), scenario.invitee().getId()).orElseThrow();
		expired.expire(now.plusSeconds(3600));
		entityManager.flush();
		invitationRepository.saveAndFlush(
				newInvitation(scenario, "new-after-expired-hash", now.plusSeconds(7200)));

		assertEquals(4, invitationRepository.findAllByWorkspace_Id(scenario.workspace().getId()).size());
	}

	@Test
	void workspaceForeignKeyIsEnforced() {
		InvitationScenario scenario = createScenario();

		assertThrows(DataIntegrityViolationException.class, () -> insertRawInvitation(
				UUID.randomUUID(),
				UUID.randomUUID(),
				scenario.invitee().getId(),
				scenario.inviter().getId(),
				"missing-workspace-hash"));
	}

	@Test
	void inviteeForeignKeyIsEnforced() {
		InvitationScenario scenario = createScenario();

		assertThrows(DataIntegrityViolationException.class, () -> insertRawInvitation(
				UUID.randomUUID(),
				scenario.workspace().getId(),
				UUID.randomUUID(),
				scenario.inviter().getId(),
				"missing-invitee-hash"));
	}

	@Test
	void inviterForeignKeyIsEnforced() {
		InvitationScenario scenario = createScenario();

		assertThrows(DataIntegrityViolationException.class, () -> insertRawInvitation(
				UUID.randomUUID(),
				scenario.workspace().getId(),
				scenario.invitee().getId(),
				UUID.randomUUID(),
				"missing-inviter-hash"));
	}

	@Test
	void databaseRejectsInvitationRolesOtherThanMember() {
		InvitationScenario scenario = createScenario();

		assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
				INSERT INTO workspace_invitations (
					id, workspace_id, invitee_user_id, inviter_user_id, invited_email,
					token_hash, role, status, expires_at
				) VALUES (?, ?, ?, ?, ?, ?, 'ADMIN', 'PENDING', CURRENT_TIMESTAMP + INTERVAL '1 hour')
				""",
				UUID.randomUUID(),
				scenario.workspace().getId(),
				scenario.invitee().getId(),
				scenario.inviter().getId(),
				scenario.invitee().getEmail(),
				"non-member-role-hash"));
	}

	@Test
	void databaseRejectsAcceptedInvitationAtExpirationTime() {
		InvitationScenario scenario = createScenario();

		assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
				INSERT INTO workspace_invitations (
					id, workspace_id, invitee_user_id, inviter_user_id, invited_email,
					token_hash, role, status, expires_at, accepted_at
				) VALUES (?, ?, ?, ?, ?, ?, 'MEMBER', 'ACCEPTED',
					CURRENT_TIMESTAMP + INTERVAL '1 hour',
					CURRENT_TIMESTAMP + INTERVAL '1 hour')
				""",
				UUID.randomUUID(),
				scenario.workspace().getId(),
				scenario.invitee().getId(),
				scenario.inviter().getId(),
				scenario.invitee().getEmail(),
				"accepted-at-expiry-hash"));
	}

	@Test
	void databaseRejectsAcceptedInvitationAfterExpirationTime() {
		InvitationScenario scenario = createScenario();

		assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
				INSERT INTO workspace_invitations (
					id, workspace_id, invitee_user_id, inviter_user_id, invited_email,
					token_hash, role, status, expires_at, accepted_at
				) VALUES (?, ?, ?, ?, ?, ?, 'MEMBER', 'ACCEPTED',
					CURRENT_TIMESTAMP + INTERVAL '1 hour',
					CURRENT_TIMESTAMP + INTERVAL '2 hours')
				""",
				UUID.randomUUID(),
				scenario.workspace().getId(),
				scenario.invitee().getId(),
				scenario.inviter().getId(),
				scenario.invitee().getEmail(),
				"accepted-after-expiry-hash"));
	}

	private WorkspaceInvitation newInvitation(
			InvitationScenario scenario,
			String tokenHash,
			Instant expiresAt) {
		return new WorkspaceInvitation(
				scenario.workspace(),
				scenario.invitee(),
				scenario.inviter(),
				tokenHash,
				expiresAt);
	}

	private InvitationScenario createScenario() {
		User invitee = userRepository.saveAndFlush(
				new User("Invitee", UUID.randomUUID() + "@example.test", "test-hash"));
		User inviter = userRepository.saveAndFlush(
				new User("Inviter", UUID.randomUUID() + "@example.test", "test-hash"));
		Workspace workspace = workspaceRepository.saveAndFlush(
				new Workspace("Invitation " + UUID.randomUUID()));
		return new InvitationScenario(workspace, invitee, inviter);
	}

	private void insertRawInvitation(
			UUID invitationId,
			UUID workspaceId,
			UUID inviteeId,
			UUID inviterId,
			String tokenHash) {
		jdbcTemplate.update("""
				INSERT INTO workspace_invitations (
					id, workspace_id, invitee_user_id, inviter_user_id, invited_email,
					token_hash, role, status, expires_at
				) VALUES (?, ?, ?, ?, 'invitee@example.test', ?, 'MEMBER', 'PENDING',
					CURRENT_TIMESTAMP + INTERVAL '1 hour')
				""",
				invitationId,
				workspaceId,
				inviteeId,
				inviterId,
				tokenHash);
	}

	private record InvitationScenario(Workspace workspace, User invitee, User inviter) {
	}
}
