package com.shipyard.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.shipyard.config.JwtService;
import com.shipyard.user.User;
import com.shipyard.user.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class WorkspaceControllerIntegrationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtService jwtService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private WorkspaceMembershipRepository membershipRepository;

	@Autowired
	private WorkspaceInvitationRepository invitationRepository;

	@Autowired
	private WorkspaceRepository workspaceRepository;

	@Autowired
	private WorkspaceService workspaceService;

	private UUID userId;
	private String validToken;

	@BeforeEach
	void setUp() {
		User user = userRepository.saveAndFlush(
				new User("Workspace Test User", UUID.randomUUID() + "@example.test", "test-hash"));
		userId = user.getId();
		validToken = jwtService.generateToken(userId);
	}

	@Test
	void authenticatedRequestCreatesWorkspaceAndPersistsCreatorAsOwner() throws Exception {
		mockMvc.perform(post("/api/workspaces")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Harbor Labs\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNotEmpty())
				.andExpect(jsonPath("$.name").value("Harbor Labs"))
				.andExpect(jsonPath("$.createdAt").isNotEmpty());

		WorkspaceMembership membership = membershipRepository.findAllByUser_Id(userId).stream()
				.findFirst()
				.orElseThrow();
		assertEquals(WorkspaceRole.OWNER, membership.getRole());
		assertEquals("Harbor Labs", membership.getWorkspace().getName());
	}

	@Test
	void unauthenticatedRequestIsRejected() throws Exception {
		mockMvc.perform(post("/api/workspaces")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Harbor Labs\"}"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void blankWorkspaceNameIsRejected() throws Exception {
		mockMvc.perform(post("/api/workspaces")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"   \"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void workspaceNameOver100CharactersIsRejected() throws Exception {
		String name = "a".repeat(101);

		mockMvc.perform(post("/api/workspaces")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"%s\"}".formatted(name)))
				.andExpect(status().isBadRequest());
	}

	@Test
	void authenticatedUserReceivesTheirWorkspaces() throws Exception {
		workspaceService.createWorkspace("Harbor Labs", userId);
		workspaceService.createWorkspace("Compiler Team", userId);

		MvcResult result = mockMvc.perform(get("/api/workspaces")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isArray())
				.andExpect(jsonPath("$.length()").value(2))
				.andReturn();

		List<String> names = JsonPath.read(result.getResponse().getContentAsString(), "$[*].name");
		assertEquals(Set.of("Harbor Labs", "Compiler Team"), new HashSet<>(names));
	}

	@Test
	void authenticatedUserCannotSeeAnotherUsersWorkspaces() throws Exception {
		User otherUser = userRepository.saveAndFlush(
				new User("Another User", UUID.randomUUID() + "@example.test", "test-hash"));
		workspaceService.createWorkspace("My Workspace", userId);
		workspaceService.createWorkspace("Other Workspace", otherUser.getId());

		MvcResult result = mockMvc.perform(get("/api/workspaces")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isArray())
				.andExpect(jsonPath("$.length()").value(1))
				.andReturn();

		List<String> names = JsonPath.read(result.getResponse().getContentAsString(), "$[*].name");
		assertEquals(List.of("My Workspace"), names);
	}

	@Test
	void authenticatedUserWithoutWorkspacesReceivesEmptyArray() throws Exception {
		mockMvc.perform(get("/api/workspaces")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken))
				.andExpect(status().isOk())
				.andExpect(content().json("[]"));
	}

	@Test
	void unauthenticatedWorkspaceListRequestIsRejected() throws Exception {
		mockMvc.perform(get("/api/workspaces"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void workspaceOwnerCanRetrieveWorkspace() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Harbor Labs", userId);

		mockMvc.perform(get("/api/workspaces/{workspaceId}", workspace.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(workspace.getId().toString()))
				.andExpect(jsonPath("$.name").value("Harbor Labs"))
				.andExpect(jsonPath("$.createdAt").isNotEmpty());
	}

	@Test
	void anotherMemberCanRetrieveWorkspace() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Harbor Labs", userId);
		User member = userRepository.saveAndFlush(
				new User("Workspace Member", UUID.randomUUID() + "@example.test", "test-hash"));
		membershipRepository.saveAndFlush(
				new WorkspaceMembership(member, workspace, WorkspaceRole.MEMBER));
		String memberToken = jwtService.generateToken(member.getId());

		mockMvc.perform(get("/api/workspaces/{workspaceId}", workspace.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(workspace.getId().toString()))
				.andExpect(jsonPath("$.name").value("Harbor Labs"));
	}

	@Test
	void nonMemberCannotRetrieveWorkspaceDetails() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Private Workspace", userId);
		User nonMember = userRepository.saveAndFlush(
				new User("Non-member User", UUID.randomUUID() + "@example.test", "test-hash"));
		String nonMemberToken = jwtService.generateToken(nonMember.getId());

		mockMvc.perform(get("/api/workspaces/{workspaceId}", workspace.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + nonMemberToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("You are not a member of this workspace."))
				.andExpect(jsonPath("$.id").doesNotExist());
	}

	@Test
	void nonExistentWorkspaceReturnsNotFound() throws Exception {
		mockMvc.perform(get("/api/workspaces/{workspaceId}", UUID.randomUUID())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Workspace not found."));
	}

	@Test
	void unauthenticatedWorkspaceDetailsRequestIsRejected() throws Exception {
		mockMvc.perform(get("/api/workspaces/{workspaceId}", UUID.randomUUID()))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void ownerCanListWorkspaceMembers() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member List", userId);
		User admin = createUser("Workspace Admin");
		addMember(workspace, admin, WorkspaceRole.ADMIN);

		MvcResult result = mockMvc.perform(get("/api/workspaces/{workspaceId}/members", workspace.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isArray())
				.andExpect(jsonPath("$.length()").value(2))
				.andReturn();

		assertMemberResponse(result, userRepository.findById(userId).orElseThrow(), WorkspaceRole.OWNER);
		assertMemberResponse(result, admin, WorkspaceRole.ADMIN);
	}

	@Test
	void adminCanListWorkspaceMembers() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member List", userId);
		User admin = createUser("Workspace Admin");
		User member = createUser("Workspace Member");
		addMember(workspace, admin, WorkspaceRole.ADMIN);
		addMember(workspace, member, WorkspaceRole.MEMBER);
		String adminToken = jwtService.generateToken(admin.getId());

		MvcResult result = mockMvc.perform(get("/api/workspaces/{workspaceId}/members", workspace.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(3))
				.andReturn();

		assertMemberResponse(result, admin, WorkspaceRole.ADMIN);
	}

	@Test
	void memberCanListWorkspaceMembers() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member List", userId);
		User member = createUser("Workspace Member");
		addMember(workspace, member, WorkspaceRole.MEMBER);
		String memberToken = jwtService.generateToken(member.getId());

		MvcResult result = mockMvc.perform(get("/api/workspaces/{workspaceId}/members", workspace.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2))
				.andReturn();

		assertMemberResponse(result, member, WorkspaceRole.MEMBER);
	}

	@Test
	void nonMemberCannotListWorkspaceMembers() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member List", userId);
		User nonMember = createUser("Non-member");
		String nonMemberToken = jwtService.generateToken(nonMember.getId());

		mockMvc.perform(get("/api/workspaces/{workspaceId}/members", workspace.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + nonMemberToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("You are not a member of this workspace."));
	}

	@Test
	void unknownWorkspaceReturnsNotFoundWhenListingMembers() throws Exception {
		mockMvc.perform(get("/api/workspaces/{workspaceId}/members", UUID.randomUUID())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Workspace not found."));
	}

	@Test
	void unauthenticatedRequestCannotListWorkspaceMembers() throws Exception {
		mockMvc.perform(get("/api/workspaces/{workspaceId}/members", UUID.randomUUID()))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void ownerCanAddExistingUserAsMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Add", userId);
		User newMember = createUser("New Workspace Member");

		mockMvc.perform(post("/api/workspaces/{workspaceId}/members", workspace.getId())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"role\":\"OWNER\"}".formatted(newMember.getEmail())))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.userId").value(newMember.getId().toString()))
				.andExpect(jsonPath("$.displayName").value(newMember.getDisplayName()))
				.andExpect(jsonPath("$.email").value(newMember.getEmail()))
				.andExpect(jsonPath("$.role").value(WorkspaceRole.MEMBER.name()))
				.andExpect(jsonPath("$.joinedAt").isNotEmpty())
				.andExpect(jsonPath("$.passwordHash").doesNotExist());

		WorkspaceMembership membership = membershipRepository
				.findByWorkspace_IdAndUser_Id(workspace.getId(), newMember.getId())
				.orElseThrow();
		assertEquals(WorkspaceRole.MEMBER, membership.getRole());
	}

	@Test
	void adminCanAddExistingUserAsMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Add", userId);
		User admin = createUser("Workspace Admin");
		addMember(workspace, admin, WorkspaceRole.ADMIN);
		User newMember = createUser("New Workspace Member");
		String adminToken = jwtService.generateToken(admin.getId());

		addWorkspaceMemberRequest(workspace.getId(), adminToken, newMember.getEmail())
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.userId").value(newMember.getId().toString()))
				.andExpect(jsonPath("$.role").value(WorkspaceRole.MEMBER.name()))
				.andExpect(jsonPath("$.passwordHash").doesNotExist());

		WorkspaceMembership membership = membershipRepository
				.findByWorkspace_IdAndUser_Id(workspace.getId(), newMember.getId())
				.orElseThrow();
		assertEquals(WorkspaceRole.MEMBER, membership.getRole());
	}

	@Test
	void memberCannotAddUsers() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Add", userId);
		User member = createUser("Workspace Member");
		addMember(workspace, member, WorkspaceRole.MEMBER);
		User target = createUser("Target User");
		String memberToken = jwtService.generateToken(member.getId());

		addWorkspaceMemberRequest(workspace.getId(), memberToken, target.getEmail())
				.andExpect(status().isForbidden());

		assertFalse(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), target.getId()));
	}

	@Test
	void nonMemberCannotAddUsers() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Add", userId);
		User nonMember = createUser("Non-member");
		User target = createUser("Target User");
		String nonMemberToken = jwtService.generateToken(nonMember.getId());

		addWorkspaceMemberRequest(workspace.getId(), nonMemberToken, target.getEmail())
				.andExpect(status().isForbidden());

		assertFalse(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), target.getId()));
	}

	@Test
	void unknownWorkspaceReturnsNotFoundWhenAddingMember() throws Exception {
		User target = createUser("Target User");

		addWorkspaceMemberRequest(UUID.randomUUID(), validToken, target.getEmail())
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Workspace not found."));
	}

	@Test
	void unknownEmailReturnsNotFoundWhenAddingMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Add", userId);

		addWorkspaceMemberRequest(workspace.getId(), validToken, UUID.randomUUID() + "@example.test")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("User not found."));
	}

	@Test
	void duplicateMembershipReturnsConflictWhenAddingMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Add", userId);
		User existingMember = createUser("Existing Member");
		addMember(workspace, existingMember, WorkspaceRole.MEMBER);

		addWorkspaceMemberRequest(workspace.getId(), validToken, existingMember.getEmail())
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("User is already a member of this workspace."));
	}

	@Test
	void pendingInvitationReturnsConflictAndRemainsUnchangedWhenAddingMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Add", userId);
		User invitee = createUser("Invited User");
		Instant expiresAt = Instant.now().plus(1, ChronoUnit.DAYS);
		String tokenHash = "pending-token-hash-" + UUID.randomUUID();
		WorkspaceInvitation invitation = invitationRepository.saveAndFlush(new WorkspaceInvitation(
				workspace,
				invitee,
				userRepository.findById(userId).orElseThrow(),
				tokenHash,
				expiresAt));

		addWorkspaceMemberRequest(workspace.getId(), validToken, invitee.getEmail())
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(
						"A pending invitation already exists for this user in this workspace."));

		assertFalse(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), invitee.getId()));
		WorkspaceInvitation persisted = invitationRepository.findById(invitation.getId()).orElseThrow();
		assertEquals(WorkspaceInvitationStatus.PENDING, persisted.getStatus());
		assertEquals(expiresAt, persisted.getExpiresAt());
		assertEquals(tokenHash, persisted.getTokenHash());
	}

	@Test
	void expiredPendingInvitationDoesNotBlockDirectMemberAddition() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Add", userId);
		User invitee = createUser("Previously Invited User");
		Instant expiresAt = Instant.now().minus(1, ChronoUnit.SECONDS);
		WorkspaceInvitation invitation = invitationRepository.saveAndFlush(new WorkspaceInvitation(
				workspace,
				invitee,
				userRepository.findById(userId).orElseThrow(),
				"expired-token-hash-" + UUID.randomUUID(),
				expiresAt));

		addWorkspaceMemberRequest(workspace.getId(), validToken, invitee.getEmail())
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.role").value(WorkspaceRole.MEMBER.name()));

		assertTrue(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), invitee.getId()));
		assertEquals(
				WorkspaceInvitationStatus.PENDING,
				invitationRepository.findById(invitation.getId()).orElseThrow().getStatus());
	}

	@Test
	void invalidEmailIsRejectedWhenAddingMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Add", userId);

		addWorkspaceMemberRequest(workspace.getId(), validToken, "not-an-email")
				.andExpect(status().isBadRequest());
	}

	@Test
	void unauthenticatedRequestCannotAddWorkspaceMembers() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Add", userId);
		User target = createUser("Target User");

		mockMvc.perform(post("/api/workspaces/{workspaceId}/members", workspace.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\"}".formatted(target.getEmail())))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void ownerCanRemoveMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);
		User member = createUser("Workspace Member");
		addMember(workspace, member, WorkspaceRole.MEMBER);

		removeWorkspaceMemberRequest(workspace.getId(), validToken, member.getId())
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));

		assertFalse(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), member.getId()));
	}

	@Test
	void ownerCanRemoveAdmin() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);
		User admin = createUser("Workspace Admin");
		addMember(workspace, admin, WorkspaceRole.ADMIN);

		removeWorkspaceMemberRequest(workspace.getId(), validToken, admin.getId())
				.andExpect(status().isNoContent());

		assertFalse(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), admin.getId()));
	}

	@Test
	void adminCanRemoveMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);
		User admin = createUser("Workspace Admin");
		User member = createUser("Workspace Member");
		addMember(workspace, admin, WorkspaceRole.ADMIN);
		addMember(workspace, member, WorkspaceRole.MEMBER);
		String adminToken = jwtService.generateToken(admin.getId());

		removeWorkspaceMemberRequest(workspace.getId(), adminToken, member.getId())
				.andExpect(status().isNoContent());

		assertFalse(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), member.getId()));
	}

	@Test
	void adminCannotRemoveAnotherAdmin() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);
		User admin = createUser("Workspace Admin");
		User otherAdmin = createUser("Another Admin");
		addMember(workspace, admin, WorkspaceRole.ADMIN);
		addMember(workspace, otherAdmin, WorkspaceRole.ADMIN);
		String adminToken = jwtService.generateToken(admin.getId());

		removeWorkspaceMemberRequest(workspace.getId(), adminToken, otherAdmin.getId())
				.andExpect(status().isForbidden());

		assertEquals(WorkspaceRole.ADMIN,
				membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), otherAdmin.getId())
						.orElseThrow()
						.getRole());
	}

	@Test
	void adminCannotRemoveOwner() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);
		User admin = createUser("Workspace Admin");
		addMember(workspace, admin, WorkspaceRole.ADMIN);
		String adminToken = jwtService.generateToken(admin.getId());

		removeWorkspaceMemberRequest(workspace.getId(), adminToken, userId)
				.andExpect(status().isForbidden());

		assertTrue(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), userId));
	}

	@Test
	void memberCannotRemoveAnotherMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);
		User member = createUser("Workspace Member");
		User target = createUser("Target Member");
		addMember(workspace, member, WorkspaceRole.MEMBER);
		addMember(workspace, target, WorkspaceRole.MEMBER);
		String memberToken = jwtService.generateToken(member.getId());

		removeWorkspaceMemberRequest(workspace.getId(), memberToken, target.getId())
				.andExpect(status().isForbidden());

		assertTrue(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), target.getId()));
	}

	@Test
	void nonMemberCannotRemoveWorkspaceMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);
		User nonMember = createUser("Non-member");
		User target = createUser("Workspace Member");
		addMember(workspace, target, WorkspaceRole.MEMBER);
		String nonMemberToken = jwtService.generateToken(nonMember.getId());

		removeWorkspaceMemberRequest(workspace.getId(), nonMemberToken, target.getId())
				.andExpect(status().isForbidden());

		assertTrue(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), target.getId()));
	}

	@Test
	void cannotRemoveNonexistentWorkspaceMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);

		removeWorkspaceMemberRequest(workspace.getId(), validToken, UUID.randomUUID())
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Workspace member not found."));
	}

	@Test
	void ownerCannotRemoveAnotherOwner() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);
		User otherOwner = createUser("Another Owner");
		addMember(workspace, otherOwner, WorkspaceRole.OWNER);

		removeWorkspaceMemberRequest(workspace.getId(), validToken, otherOwner.getId())
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("Workspace owners cannot be removed."));

		assertTrue(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), otherOwner.getId()));
	}

	@Test
	void cannotRemoveYourself() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);

		removeWorkspaceMemberRequest(workspace.getId(), validToken, userId)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("You cannot remove yourself from this workspace."));

		assertTrue(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), userId));
	}

	@Test
	void memberCannotRemoveThemselves() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);
		User member = createUser("Workspace Member");
		addMember(workspace, member, WorkspaceRole.MEMBER);
		String memberToken = jwtService.generateToken(member.getId());

		removeWorkspaceMemberRequest(workspace.getId(), memberToken, member.getId())
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("You cannot remove yourself from this workspace."));

		assertTrue(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), member.getId()));
	}

	@Test
	void adminCannotRemoveThemselves() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);
		User admin = createUser("Workspace Admin");
		addMember(workspace, admin, WorkspaceRole.ADMIN);
		String adminToken = jwtService.generateToken(admin.getId());

		removeWorkspaceMemberRequest(workspace.getId(), adminToken, admin.getId())
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("You cannot remove yourself from this workspace."));

		assertTrue(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), admin.getId()));
	}

	@Test
	void nonMemberCannotRemoveThemselves() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);
		User nonMember = createUser("Non-member");
		String nonMemberToken = jwtService.generateToken(nonMember.getId());

		removeWorkspaceMemberRequest(workspace.getId(), nonMemberToken, nonMember.getId())
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("You are not a member of this workspace."));
	}

	@Test
	void cannotRemoveMemberFromNonexistentWorkspace() throws Exception {
		removeWorkspaceMemberRequest(UUID.randomUUID(), validToken, UUID.randomUUID())
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Workspace not found."));
	}

	@Test
	void unauthenticatedRequestCannotRemoveWorkspaceMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Member Removal", userId);
		User member = createUser("Workspace Member");
		addMember(workspace, member, WorkspaceRole.MEMBER);

		mockMvc.perform(delete(
				"/api/workspaces/{workspaceId}/members/{userId}", workspace.getId(), member.getId()))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void memberCanLeaveWorkspace() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Workspace Leave", userId);
		User member = createUser("Workspace Member");
		addMember(workspace, member, WorkspaceRole.MEMBER);
		String memberToken = jwtService.generateToken(member.getId());

		leaveWorkspaceRequest(workspace.getId(), memberToken)
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));

		assertFalse(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), member.getId()));
		assertTrue(workspaceRepository.existsById(workspace.getId()));
		assertTrue(userRepository.existsById(member.getId()));
	}

	@Test
	void adminCanLeaveWorkspace() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Workspace Leave", userId);
		User admin = createUser("Workspace Admin");
		addMember(workspace, admin, WorkspaceRole.ADMIN);
		String adminToken = jwtService.generateToken(admin.getId());

		leaveWorkspaceRequest(workspace.getId(), adminToken)
				.andExpect(status().isNoContent());

		assertFalse(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), admin.getId()));
		assertTrue(workspaceRepository.existsById(workspace.getId()));
		assertTrue(userRepository.existsById(admin.getId()));
	}

	@Test
	void ownerCanLeaveWhenAnotherOwnerRemains() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Workspace Leave", userId);
		User otherOwner = createUser("Another Owner");
		addMember(workspace, otherOwner, WorkspaceRole.OWNER);

		leaveWorkspaceRequest(workspace.getId(), validToken)
				.andExpect(status().isNoContent());

		assertFalse(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), userId));
		assertTrue(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), otherOwner.getId()));
		assertTrue(workspaceRepository.existsById(workspace.getId()));
		assertTrue(userRepository.existsById(userId));
	}

	@Test
	void soleOwnerCannotLeaveWorkspace() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Workspace Leave", userId);

		leaveWorkspaceRequest(workspace.getId(), validToken)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("The sole owner cannot leave this workspace."));

		assertTrue(membershipRepository.existsByWorkspace_IdAndUser_Id(workspace.getId(), userId));
		assertTrue(workspaceRepository.existsById(workspace.getId()));
	}

	@Test
	void nonMemberCannotLeaveWorkspace() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Workspace Leave", userId);
		User nonMember = createUser("Non-member");
		String nonMemberToken = jwtService.generateToken(nonMember.getId());

		leaveWorkspaceRequest(workspace.getId(), nonMemberToken)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Workspace member not found."));
	}

	@Test
	void cannotLeaveNonexistentWorkspace() throws Exception {
		leaveWorkspaceRequest(UUID.randomUUID(), validToken)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Workspace not found."));
	}

	@Test
	void unauthenticatedRequestCannotLeaveWorkspace() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Workspace Leave", userId);

		mockMvc.perform(delete("/api/workspaces/{workspaceId}/members/me", workspace.getId()))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void ownerTransfersOwnershipToMember() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Ownership Transfer", userId);
		User member = createUser("Workspace Member");
		addMember(workspace, member, WorkspaceRole.MEMBER);

		transferOwnershipRequest(workspace.getId(), validToken,
				"{\"targetUserId\":\"%s\"}".formatted(member.getId()))
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));

		assertEquals(WorkspaceRole.ADMIN,
				membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), userId)
						.orElseThrow()
						.getRole());
		assertEquals(WorkspaceRole.OWNER,
				membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), member.getId())
						.orElseThrow()
						.getRole());
	}

	@Test
	void ownerTransfersOwnershipToAdmin() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Ownership Transfer", userId);
		User admin = createUser("Workspace Admin");
		addMember(workspace, admin, WorkspaceRole.ADMIN);

		transferOwnershipRequest(workspace.getId(), validToken,
				"{\"targetUserId\":\"%s\"}".formatted(admin.getId()))
				.andExpect(status().isNoContent());

		assertEquals(WorkspaceRole.ADMIN,
				membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), userId)
						.orElseThrow()
						.getRole());
		assertEquals(WorkspaceRole.OWNER,
				membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), admin.getId())
						.orElseThrow()
						.getRole());
	}

	@Test
	void ownerTransfersOwnershipToAnotherOwner() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Ownership Transfer", userId);
		User otherOwner = createUser("Another Owner");
		addMember(workspace, otherOwner, WorkspaceRole.OWNER);

		transferOwnershipRequest(workspace.getId(), validToken,
				"{\"targetUserId\":\"%s\"}".formatted(otherOwner.getId()))
				.andExpect(status().isNoContent());

		assertEquals(WorkspaceRole.ADMIN,
				membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), userId)
						.orElseThrow()
						.getRole());
		assertEquals(WorkspaceRole.OWNER,
				membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), otherOwner.getId())
						.orElseThrow()
						.getRole());
	}

	@Test
	void adminCannotTransferOwnership() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Ownership Transfer", userId);
		User admin = createUser("Workspace Admin");
		User member = createUser("Workspace Member");
		addMember(workspace, admin, WorkspaceRole.ADMIN);
		addMember(workspace, member, WorkspaceRole.MEMBER);
		String adminToken = jwtService.generateToken(admin.getId());

		transferOwnershipRequest(workspace.getId(), adminToken,
				"{\"targetUserId\":\"%s\"}".formatted(member.getId()))
				.andExpect(status().isForbidden());

		assertEquals(WorkspaceRole.OWNER,
				membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), userId)
						.orElseThrow()
						.getRole());
		assertEquals(WorkspaceRole.ADMIN,
				membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), admin.getId())
						.orElseThrow()
						.getRole());
	}

	@Test
	void memberCannotTransferOwnership() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Ownership Transfer", userId);
		User member = createUser("Workspace Member");
		User target = createUser("Target Member");
		addMember(workspace, member, WorkspaceRole.MEMBER);
		addMember(workspace, target, WorkspaceRole.MEMBER);
		String memberToken = jwtService.generateToken(member.getId());

		transferOwnershipRequest(workspace.getId(), memberToken,
				"{\"targetUserId\":\"%s\"}".formatted(target.getId()))
				.andExpect(status().isForbidden());

		assertEquals(WorkspaceRole.OWNER,
				membershipRepository.findByWorkspace_IdAndUser_Id(workspace.getId(), userId)
						.orElseThrow()
						.getRole());
	}

	@Test
	void nonMemberCannotTransferOwnership() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Ownership Transfer", userId);
		User nonMember = createUser("Non-member");
		User member = createUser("Workspace Member");
		addMember(workspace, member, WorkspaceRole.MEMBER);
		String nonMemberToken = jwtService.generateToken(nonMember.getId());

		transferOwnershipRequest(workspace.getId(), nonMemberToken,
				"{\"targetUserId\":\"%s\"}".formatted(member.getId()))
				.andExpect(status().isForbidden());
	}

	@Test
	void ownerCannotTransferOwnershipToThemselves() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Ownership Transfer", userId);

		transferOwnershipRequest(workspace.getId(), validToken,
				"{\"targetUserId\":\"%s\"}".formatted(userId))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("You cannot transfer ownership to yourself."));
	}

	@Test
	void transferOwnershipToMissingWorkspaceReturnsNotFound() throws Exception {
		transferOwnershipRequest(UUID.randomUUID(), validToken,
				"{\"targetUserId\":\"%s\"}".formatted(UUID.randomUUID()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Workspace not found."));
	}

	@Test
	void transferOwnershipToMissingMemberReturnsNotFound() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Ownership Transfer", userId);

		transferOwnershipRequest(workspace.getId(), validToken,
				"{\"targetUserId\":\"%s\"}".formatted(UUID.randomUUID()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Workspace member not found."));
	}

	@Test
	void unauthenticatedRequestCannotTransferOwnership() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Ownership Transfer", userId);
		User member = createUser("Workspace Member");
		addMember(workspace, member, WorkspaceRole.MEMBER);

		mockMvc.perform(put("/api/workspaces/{workspaceId}/owner", workspace.getId())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"targetUserId\":\"%s\"}".formatted(member.getId())))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void invalidTargetUserIdIsRejected() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Ownership Transfer", userId);

		transferOwnershipRequest(workspace.getId(), validToken, "{\"targetUserId\":\"not-a-uuid\"}")
				.andExpect(status().isBadRequest());
	}

	@Test
	void missingTargetUserIdIsRejected() throws Exception {
		Workspace workspace = workspaceService.createWorkspace("Ownership Transfer", userId);

		transferOwnershipRequest(workspace.getId(), validToken, "{}")
				.andExpect(status().isBadRequest());
	}

	private User createUser(String displayName) {
		return userRepository.saveAndFlush(
				new User(displayName, UUID.randomUUID() + "@example.test", "test-hash"));
	}

	private void addMember(Workspace workspace, User user, WorkspaceRole role) {
		membershipRepository.saveAndFlush(new WorkspaceMembership(user, workspace, role));
	}

	private ResultActions addWorkspaceMemberRequest(UUID workspaceId, String token, String email) throws Exception {
		return mockMvc.perform(post("/api/workspaces/{workspaceId}/members", workspaceId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\"}".formatted(email)));
	}

	private ResultActions removeWorkspaceMemberRequest(UUID workspaceId, String token, UUID targetUserId)
			throws Exception {
		return mockMvc.perform(delete(
				"/api/workspaces/{workspaceId}/members/{userId}", workspaceId, targetUserId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions leaveWorkspaceRequest(UUID workspaceId, String token) throws Exception {
		return mockMvc.perform(delete("/api/workspaces/{workspaceId}/members/me", workspaceId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
	}

	private ResultActions transferOwnershipRequest(UUID workspaceId, String token, String requestBody)
			throws Exception {
		return mockMvc.perform(put("/api/workspaces/{workspaceId}/owner", workspaceId)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestBody));
	}

	private void assertMemberResponse(MvcResult result, User expectedUser, WorkspaceRole role) throws Exception {
		List<Map<String, Object>> members = JsonPath.read(
				result.getResponse().getContentAsString(), "$");
		members.forEach(member -> assertFalse(member.containsKey("passwordHash")));
		Map<String, Object> response = members.stream()
				.filter(member -> expectedUser.getId().toString().equals(member.get("userId")))
				.findFirst()
				.orElseThrow();

		assertEquals(expectedUser.getDisplayName(), response.get("displayName"));
		assertEquals(expectedUser.getEmail(), response.get("email"));
		assertEquals(role.name(), response.get("role"));
		assertNotNull(response.get("joinedAt"));
	}
}
