package com.shipyard.workspace;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WorkspaceMembershipRepository extends JpaRepository<WorkspaceMembership, UUID> {

	@EntityGraph(attributePaths = "user")
	List<WorkspaceMembership> findAllByWorkspace_Id(UUID workspaceId);

	Optional<WorkspaceMembership> findByWorkspace_IdAndUser_Id(UUID workspaceId, UUID userId);

	List<WorkspaceMembership> findAllByUser_Id(UUID userId);

	boolean existsByWorkspace_IdAndUser_Id(UUID workspaceId, UUID userId);

	boolean existsByWorkspace_IdAndRoleAndUser_IdNot(UUID workspaceId, WorkspaceRole role, UUID userId);

}
