package com.shipyard.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.shipyard.config.JwtService;
import com.shipyard.user.User;
import com.shipyard.user.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
class WorkspaceInvitationControllerIntegrationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtService jwtService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private WorkspaceService workspaceService;

	@Autowired
	private WorkspaceMembershipRepository membershipRepository;

	@Autowired
	private WorkspaceInvitationRepository invitationRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User owner;
	private String ownerToken;

	@BeforeEach
	void setUp() {
		owner = createUser("Workspace invitation owner");
		ownerToken = jwtService.generateToken(owner.getId());
	}

	@Test
	void ownerCanCreateInvitationAndOnlyRawTokenIsReturnedOnce() throws Exception {
		Workspace workspace = createWorkspace(owner);
		User invitee = createUser("Invitee");

		MvcResult result = createInvitationRequest(workspace.getId(), ownerToken, invitee.getEmail())
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.invitationId").isNotEmpty())
				.andExpect(jsonPath("$.invitedEmail").value(invitee.getEmail()))
				.andExpect(jsonPath("$.expiresAt").isNotEmpty())
				.andExpect(jsonPath("$.token").isNotEmpty())
				.andExpect(jsonPath("$.tokenHash").doesNotExist())
				.andExpect(jsonPath("$.workspace").doesNotExist())
				.andExpect(jsonPath("$.invitee").doesNotExist())
				.andExpect(jsonPath("$.inviter").doesNotExist())
				.andExpect(jsonPath("$.role").doesNotExist())
				.andExpect(jsonPath("$.status").doesNotExist())
				.andExpect(jsonPath("$.passwordHash").doesNotExist())
				.andReturn();

		String responseBody = result.getResponse().getContentAsString();
		String rawToken = JsonPath.read(responseBody, "$.token");
		assertEquals(1, countOccurrences(responseBody, rawToken));

		String invitationId = JsonPath.read(responseBody, "$.invitationId");
		WorkspaceInvitation saved = invitationRepository.findById(UUID.fromString(invitationId)).orElseThrow();
		String tokenHash = WorkspaceInvitationTokenUtil.hashToken(rawToken);
		assertEquals(tokenHash, saved.getTokenHash());
		assertTrue(invitationRepository.findByTokenHash(tokenHash).isPresent());
		assertFalse(invitationRepository.findByTokenHash(rawToken).isPresent());
		assertEquals(WorkspaceRole.MEMBER, saved.getRole());
	}

	@Test
	void adminCanCreateInvitation() throws Exception {
		Workspace workspace = createWorkspace(owner);
		User admin = createUser("Workspace admin");
		addMember(workspace, admin, WorkspaceRole.ADMIN);
		User invitee = createUser("Invitee");

		createInvitationRequest(workspace.getId(), tokenFor(admin), invitee.getEmail())
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.invitedEmail").value(invitee.getEmail()))
				.andExpect(jsonPath("$.token").isNotEmpty());
	}

	@Test
	void memberCannotCreateOrRevokeInvitations() throws Exception {
		Workspace workspace = createWorkspace(owner);
		User member = createUser("Workspace member");
		User invitee = createUser("Invitee");
		addMember(workspace, member, WorkspaceRole.MEMBER);
		InvitationFixture invitation = createInvitation(
				workspace, owner, invitee, WorkspaceInvitationStatus.PENDING);

		createInvitationRequest(workspace.getId(), tokenFor(member), invitee.getEmail())
				.andExpect(status().isForbidden());
		revokeInvitationRequest(workspace.getId(), tokenFor(member), invitation.invitation().getId())
				.andExpect(status().isForbidden());

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.PENDING);
	}

	@Test
	void nonmemberCannotCreateOrRevokeInvitations() throws Exception {
		Workspace workspace = createWorkspace(owner);
		User nonmember = createUser("Nonmember");
		User invitee = createUser("Invitee");
		InvitationFixture invitation = createInvitation(
				workspace, owner, invitee, WorkspaceInvitationStatus.PENDING);
		String nonmemberToken = tokenFor(nonmember);

		createInvitationRequest(workspace.getId(), nonmemberToken, invitee.getEmail())
				.andExpect(status().isForbidden());
		revokeInvitationRequest(workspace.getId(), nonmemberToken, invitation.invitation().getId())
				.andExpect(status().isForbidden());

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.PENDING);
	}

	@Test
	void invitationEndpointsRequireAuthentication() throws Exception {
		Workspace workspace = createWorkspace(owner);
		User invitee = createUser("Invitee");
		InvitationFixture invitation = createInvitation(
				workspace, owner, invitee, WorkspaceInvitationStatus.PENDING);

		mockMvc.perform(post("/api/workspaces/{workspaceId}/invitations", workspace.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\"}".formatted(invitee.getEmail())))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(delete(
				"/api/workspaces/{workspaceId}/invitations/{invitationId}",
				workspace.getId(),
				invitation.invitation().getId()))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/invitations/accept")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"token\":\"%s\"}".formatted(invitation.rawToken())))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void invalidInvitationRequestBodiesReturnBadRequest() throws Exception {
		Workspace workspace = createWorkspace(owner);

		createInvitationRequest(workspace.getId(), ownerToken, "not-an-email")
				.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/workspaces/{workspaceId}/invitations", workspace.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"   \"}"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(post("/api/invitations/accept")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"token\":\" \"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void unknownWorkspaceAndUnregisteredInviteeReturnNotFound() throws Exception {
		User invitee = createUser("Invitee");
		createInvitationRequest(UUID.randomUUID(), ownerToken, invitee.getEmail())
				.andExpect(status().isNotFound());

		Workspace workspace = createWorkspace(owner);
		createInvitationRequest(
				workspace.getId(),
				ownerToken,
				"missing-" + UUID.randomUUID() + "@example.test")
				.andExpect(status().isNotFound());
	}

	@Test
	void existingMemberAndDuplicatePendingInvitationReturnConflict() throws Exception {
		Workspace workspace = createWorkspace(owner);
		User member = createUser("Existing member");
		addMember(workspace, member, WorkspaceRole.MEMBER);

		createInvitationRequest(workspace.getId(), ownerToken, member.getEmail())
				.andExpect(status().isConflict());

		User invitee = createUser("Invitee");
		createInvitation(workspace, owner, invitee, WorkspaceInvitationStatus.PENDING);
		createInvitationRequest(workspace.getId(), ownerToken, invitee.getEmail())
				.andExpect(status().isConflict());
	}

	@Test
	void ownerCanRevokePendingInvitationWithNoContent() throws Exception {
		Workspace workspace = createWorkspace(owner);
		User invitee = createUser("Invitee");
		InvitationFixture invitation = createInvitation(
				workspace, owner, invitee, WorkspaceInvitationStatus.PENDING);

		revokeInvitationRequest(workspace.getId(), ownerToken, invitation.invitation().getId())
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.REVOKED);
	}

	@Test
	void adminCanRevokeInvitationCreatedByAnotherOwner() throws Exception {
		Workspace workspace = createWorkspace(owner);
		User admin = createUser("Workspace admin");
		addMember(workspace, admin, WorkspaceRole.ADMIN);
		User invitee = createUser("Invitee");
		InvitationFixture invitation = createInvitation(
				workspace, owner, invitee, WorkspaceInvitationStatus.PENDING);

		revokeInvitationRequest(workspace.getId(), tokenFor(admin), invitation.invitation().getId())
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.REVOKED);
	}

	@Test
	void unknownInvitationReturnsNotFoundWhenRevoking() throws Exception {
		Workspace workspace = createWorkspace(owner);

		revokeInvitationRequest(workspace.getId(), ownerToken, UUID.randomUUID())
				.andExpect(status().isNotFound());
	}

	@Test
	void invalidInvitationTokenReturnsNotFound() throws Exception {
		User invitee = createUser("Invitee");

		acceptInvitationRequest("invalid-token-" + UUID.randomUUID(), tokenFor(invitee))
				.andExpect(status().isNotFound());
	}

	@Test
	void wrongAuthenticatedInviteeCannotAcceptInvitation() throws Exception {
		Workspace workspace = createWorkspace(owner);
		User invitee = createUser("Invitee");
		User otherUser = createUser("Other user");
		InvitationFixture invitation = createInvitation(
				workspace, owner, invitee, WorkspaceInvitationStatus.PENDING);

		acceptInvitationRequest(invitation.rawToken(), tokenFor(otherUser))
				.andExpect(status().isForbidden());

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.PENDING);
		assertFalse(membershipRepository.existsByWorkspace_IdAndUser_Id(
				workspace.getId(), invitee.getId()));
	}

	@Test
	void expiredAndRevokedInvitationsReturnGone() throws Exception {
		Workspace workspace = createWorkspace(owner);
		User expiredInvitee = createUser("Expired invitee");
		User revokedInvitee = createUser("Revoked invitee");
		InvitationFixture expired = createInvitation(
				workspace, owner, expiredInvitee, WorkspaceInvitationStatus.EXPIRED);
		InvitationFixture revoked = createInvitation(
				workspace, owner, revokedInvitee, WorkspaceInvitationStatus.REVOKED);

		acceptInvitationRequest(expired.rawToken(), tokenFor(expiredInvitee))
				.andExpect(status().isGone());
		acceptInvitationRequest(revoked.rawToken(), tokenFor(revokedInvitee))
				.andExpect(status().isGone());
	}

	@Test
	void alreadyAcceptedInvitationReturnsConflict() throws Exception {
		Workspace workspace = createWorkspace(owner);
		User invitee = createUser("Invitee");
		InvitationFixture accepted = createInvitation(
				workspace, owner, invitee, WorkspaceInvitationStatus.ACCEPTED);

		acceptInvitationRequest(accepted.rawToken(), tokenFor(invitee))
				.andExpect(status().isConflict());
	}

	@Test
	void successfulAcceptanceReturnsNoContentAndCreatesMemberExactlyOnce() throws Exception {
		Workspace workspace = createWorkspace(owner);
		User invitee = createUser("Invitee");
		InvitationFixture invitation = createInvitation(
				workspace, owner, invitee, WorkspaceInvitationStatus.PENDING);

		acceptInvitationRequest(invitation.rawToken(), tokenFor(invitee))
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));

		assertInvitationStatus(invitation, WorkspaceInvitationStatus.ACCEPTED);
		WorkspaceMembership membership = membershipRepository
				.findByWorkspace_IdAndUser_Id(workspace.getId(), invitee.getId())
				.orElseThrow();
		assertEquals(WorkspaceRole.MEMBER, membership.getRole());
		Long membershipCount = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM workspace_memberships WHERE workspace_id = ? AND user_id = ?",
				Long.class,
				workspace.getId(),
				invitee.getId());
		assertEquals(1L, membershipCount);
	}

	private ResultActions createInvitationRequest(UUID workspaceId, String token, String email) throws Exception {
		return mockMvc.perform(post("/api/workspaces/{workspaceId}/invitations", workspaceId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\"}".formatted(email)));
	}

	private ResultActions revokeInvitationRequest(UUID workspaceId, String token, UUID invitationId)
			throws Exception {
		return mockMvc.perform(delete(
				"/api/workspaces/{workspaceId}/invitations/{invitationId}", workspaceId, invitationId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions acceptInvitationRequest(String rawToken, String authenticationToken) throws Exception {
		return mockMvc.perform(post("/api/invitations/accept")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + authenticationToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"token\":\"%s\"}".formatted(rawToken)));
	}

	private Workspace createWorkspace(User workspaceOwner) {
		return workspaceService.createWorkspace(
				"Invitation workspace " + UUID.randomUUID(),
				workspaceOwner.getId());
	}

	private User createUser(String displayName) {
		return userRepository.saveAndFlush(
				new User(displayName, UUID.randomUUID() + "@example.test", "test-password-hash"));
	}

	private String tokenFor(User user) {
		return jwtService.generateToken(user.getId());
	}

	private void addMember(Workspace workspace, User user, WorkspaceRole role) {
		membershipRepository.saveAndFlush(new WorkspaceMembership(user, workspace, role));
	}

	private InvitationFixture createInvitation(
			Workspace workspace,
			User inviter,
			User invitee,
			WorkspaceInvitationStatus status) {
		String rawToken = WorkspaceInvitationTokenUtil.generateToken();
		Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
		Instant expiresAt = status == WorkspaceInvitationStatus.EXPIRED
				? now.minusSeconds(1)
				: now.plusSeconds(24 * 60 * 60);
		WorkspaceInvitation invitation = new WorkspaceInvitation(
				workspace,
				invitee,
				inviter,
				WorkspaceInvitationTokenUtil.hashToken(rawToken),
				expiresAt);

		switch (status) {
			case PENDING -> {
			}
			case REVOKED -> invitation.revoke();
			case ACCEPTED -> invitation.accept(now);
			case EXPIRED -> invitation.expire(now);
		}

		return new InvitationFixture(invitationRepository.saveAndFlush(invitation), rawToken);
	}

	private void assertInvitationStatus(
			InvitationFixture fixture,
			WorkspaceInvitationStatus expectedStatus) {
		assertEquals(
				expectedStatus,
				invitationRepository.findById(fixture.invitation().getId()).orElseThrow().getStatus());
	}

	private int countOccurrences(String text, String value) {
		assertNotNull(value);
		int count = 0;
		int start = 0;
		while ((start = text.indexOf(value, start)) >= 0) {
			count++;
			start += value.length();
		}
		return count;
	}

	private record InvitationFixture(WorkspaceInvitation invitation, String rawToken) {
	}
}
