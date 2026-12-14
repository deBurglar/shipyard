package com.shipyard.workspace;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AddWorkspaceMemberRequest(
		@NotBlank @Email @Size(max = 255) String email) {
}
