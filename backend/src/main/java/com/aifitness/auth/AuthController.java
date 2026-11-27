
package com.aifitness.auth;

import com.aifitness.security.JwtService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final AuthService authService;
    private final JwtService jwtService;

    public AuthController(
            UserRepository users,
            PasswordEncoder encoder,
            AuthService authService,
            JwtService jwtService
    ) {
        this.users = users;
        this.encoder = encoder;
        this.authService = authService;
        this.jwtService = jwtService;
    }

    public record RegisterRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 12, max = 128) String password
    ) {}

    public record RegisterResponse(
            UUID id,
            String email
    ) {}

    public record LoginRequest(
            String email,
            String password
    ) {}

    public record LoginResponse(
            UUID id,
            String email,
            String accessToken,
            String tokenType
    ) {}

    @PostMapping("/register")
    public ResponseEntity<?> register(
            @Valid @RequestBody RegisterRequest req
    ) {

        String email = req.email()
                .trim()
                .toLowerCase(Locale.ROOT);

        if (users.existsByEmail(email)) {
            return ResponseEntity.status(409)
                    .body(Map.of(
                            "error",
                            "EMAIL_ALREADY_REGISTERED"
                    ));
        }

        User user = users.save(
                new User(
                        email,
                        encoder.encode(req.password())
                )
        );

        return ResponseEntity.status(201)
                .body(new RegisterResponse(
                        user.id,
                        user.email
                ));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @RequestBody LoginRequest req
    ) {

        Optional<User> authenticatedUser =
                authService.authenticate(
                        req.email(),
                        req.password()
                );

        if (authenticatedUser.isEmpty()) {
            return ResponseEntity.status(401)
                    .body(Map.of(
                            "error",
                            "INVALID_CREDENTIALS"
                    ));
        }

        User user = authenticatedUser.get();

        String accessToken = jwtService.generateToken(user);

        return ResponseEntity.ok(
                new LoginResponse(
                        user.id,
                        user.email,
                        accessToken,
                        "Bearer"
                )
        );
    }
}
