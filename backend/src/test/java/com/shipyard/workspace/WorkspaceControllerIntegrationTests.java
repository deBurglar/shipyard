package com.shipyard.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashSet;
import java.util.List;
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
}
