package com.shipyard;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.shipyard.config.JwtService;
import com.shipyard.user.User;
import com.shipyard.user.UserRepository;

import com.jayway.jsonpath.JsonPath;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

@SpringBootTest
@AutoConfigureMockMvc
class JwtAuthenticationIntegrationTests {

    private static final String TEST_PASSWORD = "correct-horse-battery-staple";
    private static final String RATE_LIMIT_TEST_ADDRESS = "192.0.2.42";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    private String validToken;
    private String testEmail;
    private UUID testUserId;

    @BeforeEach
    void setUp() {
        testEmail = UUID.randomUUID() + "@example.test";

        User user = userRepository.saveAndFlush(
            new User(
                "JWT Test User",
                testEmail,
                passwordEncoder.encode(TEST_PASSWORD))
        );

        testUserId = user.getId();
        validToken = jwtService.generateToken(user.getId());
    }

    @Test
    void protectedEndpointRejectsRequestWithoutToken() throws Exception {
        mockMvc.perform(get("/actuator/info"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpointAcceptsValidToken() throws Exception {
        mockMvc.perform(get("/actuator/info")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken))
            .andExpect(status().isOk());
    }

    @Test
    void protectedEndpointRejectsMalformedToken() throws Exception {
        mockMvc.perform(get("/actuator/info")
                .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.token.value"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void currentUserEndpointReturnsAuthenticatedUsersProfile() throws Exception {
        mockMvc.perform(get("/api/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + validToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.displayName").value("JWT Test User"))
            .andExpect(jsonPath("$.email").value(testEmail))
            .andExpect(jsonPath("$.id").isNotEmpty());
    }

    @Test
    void currentUserEndpointRejectsRequestWithoutToken() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void loginReturnsUsableAccessToken() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginRequest(testEmail, TEST_PASSWORD)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken").isNotEmpty())
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andReturn();

        String accessToken = JsonPath.read(
                loginResult.getResponse().getContentAsString(),
                "$.accessToken");

        mockMvc.perform(get("/api/auth/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(testUserId.toString()))
            .andExpect(jsonPath("$.email").value(testEmail))
            .andExpect(jsonPath("$.displayName").value("JWT Test User"));
    }

    @Test
    void loginRejectsIncorrectPassword() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginRequest(testEmail, "incorrect-password")))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Invalid email or password."));
    }

    @Test
    void loginRejectsUnknownEmail() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(loginRequest(UUID.randomUUID() + "@example.test", TEST_PASSWORD)))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Invalid email or password."));
    }

    @Test
    void protectedEndpointRejectsExpiredToken() throws Exception {
        SecretKey signingKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret));
        Instant now = Instant.now();
        String expiredToken = Jwts.builder()
            .subject(testUserId.toString())
            .issuedAt(Date.from(now.minusSeconds(120)))
            .expiration(Date.from(now.minusSeconds(60)))
            .signWith(signingKey, Jwts.SIG.HS256)
            .compact();

        mockMvc.perform(get("/actuator/info")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void loginRateLimitRejectsRequestsAfterConfiguredAttempts() throws Exception {
        String request = loginRequest(UUID.randomUUID() + "@example.test", TEST_PASSWORD);

        for (int attempt = 0; attempt < 10; attempt++) {
            mockMvc.perform(post("/api/auth/login")
                    .with(mockRequest -> {
                        mockRequest.setRemoteAddr(RATE_LIMIT_TEST_ADDRESS);
                        return mockRequest;
                    })
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(request))
                .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/api/auth/login")
                .with(mockRequest -> {
                    mockRequest.setRemoteAddr(RATE_LIMIT_TEST_ADDRESS);
                    return mockRequest;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(request))
            .andExpect(status().is(429))
            .andExpect(jsonPath("$.message").value(
                    "Too many login attempts. Please try again later."));
    }

    private String loginRequest(String email, String password) {
        return """
                {"email":"%s","password":"%s"}
                """.formatted(email, password);
    }
}