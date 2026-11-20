package com.shipyard.user;

import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.shipyard.config.JwtService;

@Service
public class UserLoginService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final String dummyPasswordHash;

    public UserLoginService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    public LoginResponse login(String email, String rawPassword) {

        User user = userRepository.findByEmail(email)
                .orElse(null);

        if (user == null) {
            passwordEncoder.matches(rawPassword, dummyPasswordHash);
            throw new InvalidCredentialsException("Invalid email or password.");
        }

        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw new InvalidCredentialsException(
                    "Invalid email or password.");
        }

        String token = jwtService.generateToken(user.getId());

        return new LoginResponse(
                user.getId(),
                user.getDisplayName(),
                user.getEmail(),
                token,
                "Bearer",
                jwtService.getExpirationMs()
        );
    }
}