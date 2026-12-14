package com.shipyard.workspace;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shipyard.user.AuthenticatedUserNotFoundException;
import com.shipyard.user.User;
import com.shipyard.user.UserRepository;

@Service
public class WorkspaceService {

	private final UserRepository userRepository;
	private final WorkspaceRepository workspaceRepository;
	private final WorkspaceMembershipRepository membershipRepository;

	public WorkspaceService(
			UserRepository userRepository,
			WorkspaceRepository workspaceRepository,
			WorkspaceMembershipRepository membershipRepository) {
		this.userRepository = userRepository;
		this.workspaceRepository = workspaceRepository;
		this.membershipRepository = membershipRepository;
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
}
