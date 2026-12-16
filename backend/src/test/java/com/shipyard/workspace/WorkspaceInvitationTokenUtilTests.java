package com.shipyard.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;

import org.junit.jupiter.api.Test;

class WorkspaceInvitationTokenUtilTests {

	@Test
	void generatedTokenIsUrlSafeUnpaddedBase64ForThirtyTwoBytes() {
		String token = WorkspaceInvitationTokenUtil.generateToken();

		assertTrue(token.matches("[A-Za-z0-9_-]{43}"));
		assertEquals(32, Base64.getUrlDecoder().decode(token).length);
	}

	@Test
	void hashingTheSameTokenProducesTheSameLowercaseSha256Hex() {
		String hash = WorkspaceInvitationTokenUtil.hashToken("test-token");

		assertEquals(hash, WorkspaceInvitationTokenUtil.hashToken("test-token"));
		assertTrue(hash.matches("[0-9a-f]{64}"));
	}

	@Test
	void differentTokensProduceDifferentHashes() {
		assertNotEquals(
				WorkspaceInvitationTokenUtil.hashToken("first-token"),
				WorkspaceInvitationTokenUtil.hashToken("second-token"));
	}
}
