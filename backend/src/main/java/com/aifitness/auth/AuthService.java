package com.aifitness.auth;

import java.util.Locale;
import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    /** Hash di una password casuale: con un'email inesistente si fa comunque un confronto, con gli stessi tempi. */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.dummyHash = passwordEncoder.encode(Tokens.random());
    }

    public static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    public Optional<User> authenticate(String email, String password) {
        if (email == null || password == null) {
            return Optional.empty();
        }
        Optional<User> user = users.findByEmail(normalize(email));
        // Il confronto si fa anche se l'utente non esiste: dai tempi di risposta non si capisce se l'email è registrata.
        boolean validPassword = passwordEncoder.matches(password, user.map(u -> u.passwordHash).orElse(dummyHash));
        return validPassword ? user : Optional.empty();
    }
}
