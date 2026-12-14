package com.shipyard.workspace;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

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
}
