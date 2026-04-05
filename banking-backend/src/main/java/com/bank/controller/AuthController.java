package com.bank.controller;

import com.bank.dto.*;
import com.bank.model.User;
import com.bank.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Register, login, OTP, and token refresh — no JWT required")
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "Register new user", description = "Create a new CUSTOMER account")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Registration successful"),
            @ApiResponse(responseCode = "400", description = "Validation error or username/email already exists")
    })
    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@Valid @RequestBody RegisterRequest request) {
        User user = authService.register(request);
        return ResponseEntity.ok(Map.of(
                "message", "User registered successfully",
                "userId", user.getId().toString(),
                "username", user.getUsername()
        ));
    }

    @Operation(summary = "Login", description = "Authenticate and receive JWT access token + refresh token")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Login successful"),
            @ApiResponse(responseCode = "401", description = "Invalid credentials")
    })
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @Operation(summary = "Send OTP", description = "Send a 6-digit OTP to the given phone number (stored in Redis, TTL 5 min)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OTP sent")
    })
    @PostMapping("/send-otp")
    public ResponseEntity<Map<String, String>> sendOtp(@Valid @RequestBody OtpRequest request) {
        authService.sendOtp(request.getPhoneNumber());
        return ResponseEntity.ok(Map.of("message", "OTP sent"));
    }

    @Operation(summary = "Verify OTP", description = "Validate OTP for the given phone number")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Verification result returned")
    })
    @PostMapping("/verify-otp")
    public ResponseEntity<Map<String, Object>> verifyOtp(@Valid @RequestBody OtpVerifyRequest request) {
        boolean valid = authService.verifyOtp(request.getPhoneNumber(), request.getOtp());
        return ResponseEntity.ok(Map.of("valid", valid));
    }

    @Operation(summary = "Refresh token", description = "Exchange a valid refresh token for a new access token + refresh token pair")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "New tokens issued"),
            @ApiResponse(responseCode = "400", description = "Invalid refresh token")
    })
    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(authService.refreshToken(request.getRefreshToken()));
    }
}
