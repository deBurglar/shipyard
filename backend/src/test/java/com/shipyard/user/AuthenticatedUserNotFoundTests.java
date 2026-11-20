package com.shipyard.user;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AuthenticatedUserNotFoundTests {

    @Test
    void currentUserReturnsUnauthorizedWhenAuthenticatedUserDisappears() throws Exception {
        UUID userId = UUID.randomUUID();
        UserRepository userRepository = mock(UserRepository.class);
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        AuthController controller = new AuthController(
                mock(UserRegistrationService.class),
                mock(UserLoginService.class),
                userRepository);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        Authentication authentication = new UsernamePasswordAuthenticationToken(
                userId,
                null,
                List.of());

        mockMvc.perform(get("/api/auth/me").principal(authentication))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication is no longer valid."));
    }
}
