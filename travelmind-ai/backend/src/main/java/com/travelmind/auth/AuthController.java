package com.travelmind.auth;

import com.travelmind.auth.AuthDtos.AuthResponse;
import com.travelmind.auth.AuthDtos.LoginRequest;
import com.travelmind.auth.AuthDtos.RegisterRequest;
import com.travelmind.common.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Clock;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final RateLimiter limiter = new RateLimiter(20, 15 * 60_000L, Clock.systemUTC());

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest req, HttpServletRequest http) {
        limiter.check("register:" + http.getRemoteAddr(), "Too many attempts. Try again in a few minutes.");
        return authService.register(req);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest http) {
        limiter.check("login:" + http.getRemoteAddr(), "Too many attempts. Try again in a few minutes.");
        return authService.login(req);
    }
}
