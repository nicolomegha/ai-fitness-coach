
package com.aifitness.auth;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public AuthService(
            UserRepository users,
            PasswordEncoder passwordEncoder
    ) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    public Optional<User> authenticate(
            String email,
            String password
    ) {
        if (email == null || password == null) {
            return Optional.empty();
        }

        String normalizedEmail = email.trim()
                .toLowerCase(Locale.ROOT);

        Optional<User> user = users.findByEmail(normalizedEmail);

        if (user.isEmpty()) {
            return Optional.empty();
        }

        boolean validPassword = passwordEncoder.matches(
                password,
                user.get().passwordHash
        );

        if (!validPassword) {
            return Optional.empty();
        }

        return user;
    }
}
