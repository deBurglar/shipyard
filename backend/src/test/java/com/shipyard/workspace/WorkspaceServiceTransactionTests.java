package com.shipyard.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.persistence.EntityManager;

import com.shipyard.user.User;
import com.shipyard.user.UserRepository;

@SpringBootTest
class WorkspaceServiceTransactionTests {

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private WorkspaceRepository workspaceRepository;

	@Autowired
	private WorkspaceService workspaceService;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@MockitoBean
	private WorkspaceMembershipRepository membershipRepository;

	@Test
	void workspaceInsertRollsBackWhenOwnerMembershipSaveFails() {
		User user = userRepository.saveAndFlush(
				new User("Grace Hopper", UUID.randomUUID() + "@example.test", "test-hash"));
		String workspaceName = "Rollback Test " + UUID.randomUUID();
		when(membershipRepository.save(any(WorkspaceMembership.class)))
				.thenThrow(new IllegalStateException("Membership save failed."));

		assertThrows(IllegalStateException.class,
				() -> workspaceService.createWorkspace(workspaceName, user.getId()));

		assertTrue(workspaceRepository.findAll().stream()
				.noneMatch(workspace -> workspace.getName().equals(workspaceName)));
	}

	@Test
	void memberInsertRollsBackWhenRepositoryFailsAfterInsert() {
		WorkspaceAdditionScenario scenario = createWorkspaceAdditionScenario();
		when(membershipRepository.saveAndFlush(any(WorkspaceMembership.class))).thenAnswer(invocation -> {
			entityManager.persist(invocation.getArgument(0));
			entityManager.flush();
			throw new IllegalStateException("Membership insert failed.");
		});

		assertThrows(IllegalStateException.class,
				() -> workspaceService.addWorkspaceMember(
						scenario.workspace().getId(),
						scenario.requester().getId(),
						scenario.target().getEmail()));

		Long membershipCount = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM workspace_memberships WHERE workspace_id = ? AND user_id = ?",
				Long.class,
				scenario.workspace().getId(),
				scenario.target().getId());
		assertEquals(0L, membershipCount);
	}

	@Test
	void memberDeleteRollsBackWhenRepositoryFailsAfterDelete() {
		WorkspaceRemovalScenario scenario = createWorkspaceRemovalScenario();
		doAnswer(invocation -> {
			WorkspaceMembership managedMembership = entityManager.merge(invocation.getArgument(0));
			entityManager.remove(managedMembership);
			entityManager.flush();
			throw new IllegalStateException("Membership deletion failed.");
		}).when(membershipRepository).delete(any(WorkspaceMembership.class));

		assertThrows(IllegalStateException.class,
				() -> workspaceService.removeWorkspaceMember(
						scenario.workspace().getId(),
						scenario.requester().getId(),
						scenario.target().getId()));

		Long membershipCount = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM workspace_memberships WHERE workspace_id = ? AND user_id = ?",
				Long.class,
				scenario.workspace().getId(),
				scenario.target().getId());
		assertEquals(1L, membershipCount);
	}

	@Test
	void workspaceLeaveRollsBackWhenRepositoryFailsAfterDelete() {
		WorkspaceLeaveScenario scenario = createWorkspaceLeaveScenario();
		doAnswer(invocation -> {
			WorkspaceMembership managedMembership = entityManager.merge(invocation.getArgument(0));
			entityManager.remove(managedMembership);
			entityManager.flush();
			throw new IllegalStateException("Workspace leave failed.");
		}).when(membershipRepository).delete(any(WorkspaceMembership.class));

		assertThrows(IllegalStateException.class,
				() -> workspaceService.leaveWorkspace(
						scenario.workspace().getId(),
						scenario.member().getId()));

		Long membershipCount = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM workspace_memberships WHERE workspace_id = ? AND user_id = ?",
				Long.class,
				scenario.workspace().getId(),
				scenario.member().getId());
		assertEquals(1L, membershipCount);
	}

	@Test
	void ownershipTransferRollsBackWhenFailureOccursAfterRoleChangesAreFlushed() {
		OwnershipTransferScenario scenario = createOwnershipTransferScenario();

		assertThrows(IllegalStateException.class, () -> new TransactionTemplate(transactionManager)
				.executeWithoutResult(status -> {
					workspaceService.transferWorkspaceOwnership(
							scenario.workspace().getId(),
							scenario.requester().getId(),
							scenario.target().getId());
					entityManager.flush();
					throw new IllegalStateException("Ownership transfer failed.");
				}));

		String requesterRole = jdbcTemplate.queryForObject(
				"SELECT role FROM workspace_memberships WHERE workspace_id = ? AND user_id = ?",
				String.class,
				scenario.workspace().getId(),
				scenario.requester().getId());
		String targetRole = jdbcTemplate.queryForObject(
				"SELECT role FROM workspace_memberships WHERE workspace_id = ? AND user_id = ?",
				String.class,
				scenario.workspace().getId(),
				scenario.target().getId());
		assertEquals(WorkspaceRole.OWNER.name(), requesterRole);
		assertEquals(WorkspaceRole.MEMBER.name(), targetRole);
	}

	@Test
	void unrelatedIntegrityViolationIsNotTranslatedToDuplicateMembership() {
		WorkspaceAdditionScenario scenario = createWorkspaceAdditionScenario();
		DataIntegrityViolationException failure = new DataIntegrityViolationException(
				"Foreign key violation.",
				new ConstraintViolationException(
						"Foreign key violation.",
						new SQLException("Foreign key violation."),
						"insert into workspace_memberships",
						"fk_workspace_memberships_user"));
		when(membershipRepository.saveAndFlush(any(WorkspaceMembership.class))).thenThrow(failure);

		DataIntegrityViolationException thrown = assertThrows(
				DataIntegrityViolationException.class,
				() -> workspaceService.addWorkspaceMember(
						scenario.workspace().getId(),
						scenario.requester().getId(),
						scenario.target().getEmail()));

		assertSame(failure, thrown);
	}

	@Test
	void workspaceMembershipUniqueViolationIsTranslatedToDuplicateMembership() {
		WorkspaceAdditionScenario scenario = createWorkspaceAdditionScenario();
		when(membershipRepository.saveAndFlush(any(WorkspaceMembership.class))).thenThrow(
				new DataIntegrityViolationException(
						"Duplicate membership.",
						new ConstraintViolationException(
								"Duplicate membership.",
								new SQLException("Duplicate membership."),
								"insert into workspace_memberships",
								"uq_workspace_memberships_workspace_user")));

		assertThrows(WorkspaceMembershipAlreadyExistsException.class,
				() -> workspaceService.addWorkspaceMember(
						scenario.workspace().getId(),
						scenario.requester().getId(),
						scenario.target().getEmail()));
	}

	private WorkspaceAdditionScenario createWorkspaceAdditionScenario() {
		User requester = userRepository.saveAndFlush(
				new User("Workspace Owner", UUID.randomUUID() + "@example.test", "test-hash"));
		User target = userRepository.saveAndFlush(
				new User("Target User", UUID.randomUUID() + "@example.test", "test-hash"));
		Workspace workspace = workspaceRepository.saveAndFlush(
				new Workspace("Member Add " + UUID.randomUUID()));
		WorkspaceMembership requesterMembership =
				new WorkspaceMembership(requester, workspace, WorkspaceRole.OWNER);

		when(membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), requester.getId()))
				.thenReturn(Optional.of(requesterMembership));
		when(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), target.getId()))
				.thenReturn(false);

		return new WorkspaceAdditionScenario(workspace, requester, target);
	}

	private WorkspaceRemovalScenario createWorkspaceRemovalScenario() {
		User requester = userRepository.saveAndFlush(
				new User("Workspace Owner", UUID.randomUUID() + "@example.test", "test-hash"));
		User target = userRepository.saveAndFlush(
				new User("Target User", UUID.randomUUID() + "@example.test", "test-hash"));
		Workspace workspace = workspaceRepository.saveAndFlush(
				new Workspace("Member Removal " + UUID.randomUUID()));
		WorkspaceMembership requesterMembership =
				new WorkspaceMembership(requester, workspace, WorkspaceRole.OWNER);
		WorkspaceMembership targetMembership =
				new WorkspaceMembership(target, workspace, WorkspaceRole.MEMBER);

		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			entityManager.persist(requesterMembership);
			entityManager.persist(targetMembership);
			entityManager.flush();
		});

		when(membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), requester.getId()))
				.thenReturn(Optional.of(requesterMembership));
		when(membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), target.getId()))
				.thenReturn(Optional.of(targetMembership));

		return new WorkspaceRemovalScenario(workspace, requester, target);
	}

	private WorkspaceLeaveScenario createWorkspaceLeaveScenario() {
		User member = userRepository.saveAndFlush(
				new User("Workspace Member", UUID.randomUUID() + "@example.test", "test-hash"));
		Workspace workspace = workspaceRepository.saveAndFlush(
				new Workspace("Workspace Leave " + UUID.randomUUID()));
		WorkspaceMembership membership =
				new WorkspaceMembership(member, workspace, WorkspaceRole.MEMBER);

		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			entityManager.persist(membership);
			entityManager.flush();
		});

		when(membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), member.getId()))
				.thenReturn(Optional.of(membership));

		return new WorkspaceLeaveScenario(workspace, member);
	}

	private OwnershipTransferScenario createOwnershipTransferScenario() {
		User requester = userRepository.saveAndFlush(
				new User("Workspace Owner", UUID.randomUUID() + "@example.test", "test-hash"));
		User target = userRepository.saveAndFlush(
				new User("Workspace Member", UUID.randomUUID() + "@example.test", "test-hash"));
		Workspace workspace = workspaceRepository.saveAndFlush(
				new Workspace("Ownership Transfer " + UUID.randomUUID()));
		WorkspaceMembership requesterMembership =
				new WorkspaceMembership(requester, workspace, WorkspaceRole.OWNER);
		WorkspaceMembership targetMembership =
				new WorkspaceMembership(target, workspace, WorkspaceRole.MEMBER);

		new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
			entityManager.persist(requesterMembership);
			entityManager.persist(targetMembership);
			entityManager.flush();
		});

		UUID requesterMembershipId = requesterMembership.getId();
		UUID targetMembershipId = targetMembership.getId();
		when(membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), requester.getId()))
				.thenAnswer(invocation -> Optional.ofNullable(
						entityManager.find(WorkspaceMembership.class, requesterMembershipId)));
		when(membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), target.getId()))
				.thenAnswer(invocation -> Optional.ofNullable(
						entityManager.find(WorkspaceMembership.class, targetMembershipId)));

		return new OwnershipTransferScenario(workspace, requester, target);
	}

	private record WorkspaceAdditionScenario(Workspace workspace, User requester, User target) {
	}

	private record WorkspaceRemovalScenario(Workspace workspace, User requester, User target) {
	}

	private record WorkspaceLeaveScenario(Workspace workspace, User member) {
	}

	private record OwnershipTransferScenario(Workspace workspace, User requester, User target) {
	}
}
