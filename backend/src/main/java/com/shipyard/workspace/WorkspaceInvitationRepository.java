package com.shipyard.workspace;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface WorkspaceInvitationRepository extends JpaRepository<WorkspaceInvitation, UUID> {

	Optional<WorkspaceInvitation> findByTokenHash(String tokenHash);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select invitation from WorkspaceInvitation invitation where invitation.tokenHash = :tokenHash")
	Optional<WorkspaceInvitation> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

	Optional<WorkspaceInvitation> findByWorkspace_IdAndId(UUID workspaceId, UUID invitationId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select invitation from WorkspaceInvitation invitation
			where invitation.workspace.id = :workspaceId and invitation.id = :invitationId
			""")
	Optional<WorkspaceInvitation> findByWorkspaceAndIdForUpdate(
			@Param("workspaceId") UUID workspaceId,
			@Param("invitationId") UUID invitationId);

	List<WorkspaceInvitation> findAllByWorkspace_Id(UUID workspaceId);

	@Query("""
			select invitation from WorkspaceInvitation invitation
			where invitation.workspace.id = :workspaceId
				and invitation.invitee.id = :inviteeId
				and invitation.status = com.shipyard.workspace.WorkspaceInvitationStatus.PENDING
			""")
	Optional<WorkspaceInvitation> findPendingByWorkspaceAndInvitee(
			@Param("workspaceId") UUID workspaceId,
			@Param("inviteeId") UUID inviteeId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select invitation from WorkspaceInvitation invitation
			where invitation.workspace.id = :workspaceId
				and invitation.invitee.id = :inviteeId
				and invitation.status = com.shipyard.workspace.WorkspaceInvitationStatus.PENDING
			""")
	Optional<WorkspaceInvitation> findPendingByWorkspaceAndInviteeForUpdate(
			@Param("workspaceId") UUID workspaceId,
			@Param("inviteeId") UUID inviteeId);
}
