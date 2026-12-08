package com.splitledger.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final HttpSessionSecurityContextRepository contextRepository =
            new HttpSessionSecurityContextRepository();

    public AuthController(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
    }

    @GetMapping("/csrf")
    public CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getHeaderName(), token.getToken());
    }

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(
            @Valid @RequestBody RegisterRequest req,
            HttpServletRequest request,
            HttpServletResponse response) {
        String userId = UpiValidator.normalizeUserId(req.email());
        if (userRepository.existsByEmailIgnoreCase(userId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "User ID is already taken. Please choose another or sign in.");
        }
        String validUpi = UpiValidator.validateUpiOrNull(req.upiId());
        User user = new User(req.name().trim(), userId, passwordEncoder.encode(req.password()));
        if (validUpi != null) {
            user.setUpiId(validUpi);
        }
        User saved = userRepository.save(user);
        authenticateSession(userId, req.password(), request, response);
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(saved));
    }

    @PostMapping("/login")
    public UserResponse login(
            @Valid @RequestBody LoginRequest req,
            HttpServletRequest request,
            HttpServletResponse response) {
        String email = UpiValidator.normalizeUserId(req.email());
        try {
            authenticateSession(email, req.password(), request, response);
        } catch (BadCredentialsException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid User ID or password.");
        }
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found."));
        return toDto(user);
    }

    @PostMapping("/logout")
    public MessageResponse logout(HttpServletRequest request) {
        if (request.getSession(false) != null) {
            request.getSession(false).invalidate();
        }
        SecurityContextHolder.clearContext();
        return new MessageResponse("Logged out");
    }

    @GetMapping("/me")
    public UserResponse me(Authentication authentication) {
        return toDto(requireUser(authentication));
    }

    @PatchMapping("/me/upi")
    public UserResponse updateUpi(
            @Valid @RequestBody UpdateUpiRequest req,
            Authentication authentication) {
        User user = requireUser(authentication);
        user.setUpiId(UpiValidator.validateUpiOrNull(req.upiId()));
        return toDto(userRepository.save(user));
    }

    private User requireUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || "anonymousUser".equals(authentication.getPrincipal())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not signed in");
        }
        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));
    }

    private UserResponse toDto(User user) {
        return new UserResponse(user.getId(), user.getName(), user.getEmail(), user.getUpiId());
    }

    private void authenticateSession(
            String email, String rawPassword, HttpServletRequest request, HttpServletResponse response) {
        Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(email, rawPassword));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
    }

    public record RegisterRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(min = 3, max = 80) String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @Size(max = 120) String upiId) {}

    public record LoginRequest(
            @NotBlank @Size(min = 3, max = 80) String email,
            @NotBlank String password) {}

    public record UpdateUpiRequest(@Size(max = 120) String upiId) {}
    public record CsrfResponse(String headerName, String token) {}
    public record MessageResponse(String message) {}
    public record UserResponse(Long id, String name, String email, String upiId) {}
}
