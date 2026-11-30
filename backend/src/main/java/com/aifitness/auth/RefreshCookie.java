package com.aifitness.auth;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Cookie del token di rinnovo: HttpOnly (JavaScript non lo legge, quindi un eventuale script iniettato non può
 * rubarlo), SameSite=Strict (non parte da altri siti) e limitato ai percorsi di autenticazione.
 */
@Component
public class RefreshCookie {

    public static final String NAME = "formaai_refresh";
    static final String PATH = "/api/v1/auth";

    private final boolean secure;

    public RefreshCookie(@Value("${app.auth.cookie-secure:true}") boolean secure) {
        this.secure = secure;
    }

    public HttpHeaders set(String token, Duration ttl) {
        return header(ResponseCookie.from(NAME, token).maxAge(ttl));
    }

    public HttpHeaders clear() {
        return header(ResponseCookie.from(NAME, "").maxAge(Duration.ZERO));
    }

    private HttpHeaders header(ResponseCookie.ResponseCookieBuilder builder) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.SET_COOKIE,
            builder.httpOnly(true).secure(secure).sameSite("Strict").path(PATH).build().toString());
        return headers;
    }
}
