package com.auth_service.Authentication.Service.service;

import com.auth_service.Authentication.Service.config.JwtUtil;
import com.auth_service.Authentication.Service.dto.*;
import com.auth_service.Authentication.Service.model.User;
import com.auth_service.Authentication.Service.model.UserType;
import com.auth_service.Authentication.Service.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class AuthenticationService {

    private final UserRepository userRepository;
    private final JwtUtil jwtUtil;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    // Map to store refresh tokens (String userId -> String token)
    private final ConcurrentHashMap<String, String> refreshTokens = new ConcurrentHashMap<>();

    // --- REGISTER ---
    public AuthResponse register(RegisterRequest request) {
        if (userRepository.findByEmail(request.getEmail()).isPresent()) {
            throw new RuntimeException("Email already registered");
        }

        User user = new User();
        user.setEmail(request.getEmail());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setFirstName(request.getFirstName());
        user.setUserType(UserType.valueOf(request.getUserType().toUpperCase()));

        User savedUser = userRepository.save(user);

        String token = jwtUtil.generateToken(savedUser.getEmail());
        String userIdStr = String.valueOf(savedUser.getUserId());
        refreshTokens.put(userIdStr, token);

        return new AuthResponse(true, token, userIdStr);
    }

    // --- LOGIN ---
    public AuthResponse login(LoginRequest request) {
        Optional<User> userOpt = userRepository.findByEmail(request.getEmail());
        if (userOpt.isEmpty() || !passwordEncoder.matches(request.getPassword(), userOpt.get().getPassword())) {
            throw new RuntimeException("Invalid email or password");
        }

        User user = userOpt.get();
        String token = jwtUtil.generateToken(user.getEmail());
        String userIdStr = String.valueOf(user.getUserId());
        refreshTokens.put(userIdStr, token);

        return new AuthResponse(true, token, userIdStr);
    }

    // --- REFRESH TOKEN ---
    public AuthResponse refreshToken(String oldToken) {
        if (!jwtUtil.validateToken(oldToken)) throw new RuntimeException("Invalid token");

        String email = jwtUtil.extractEmail(oldToken);
        Optional<User> userOpt = userRepository.findByEmail(email);
        User user = userOpt.orElseThrow(() -> new RuntimeException("User not found"));

        String newToken = jwtUtil.generateToken(email);
        String userIdStr = String.valueOf(user.getUserId());
        refreshTokens.put(userIdStr, newToken);

        return new AuthResponse(true, newToken, userIdStr);
    }

    // --- LOGOUT ---
    public void logout(String authHeader) {
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            String email = jwtUtil.extractEmail(token);
            userRepository.findByEmail(email).ifPresent(user -> refreshTokens.remove(String.valueOf(user.getUserId())));
        }
    }

    // --- VERIFY TOKEN ---
    public boolean verifyToken(String token) {
        return jwtUtil.validateToken(token);
    }

    // --- PASSWORD RESET REQUEST ---
    public void requestPasswordReset(PasswordResetRequest request) {
        userRepository.findByEmail(request.getEmail()).ifPresent(user -> {
            String resetToken = UUID.randomUUID().toString();
            user.setResetToken(resetToken);
            userRepository.save(user);
            // Here you would normally send email; for now, print mock link
            System.out.println("Password reset link: http://localhost:3001/auth/password-reset/" + resetToken);
        });
    }

    // --- RESET PASSWORD ---
    public void resetPassword(String token, PasswordUpdateRequest request) {
        User user = userRepository.findByResetToken(token)
                .orElseThrow(() -> new RuntimeException("Invalid password reset token"));
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setResetToken(null);
        userRepository.save(user);
    }
}
