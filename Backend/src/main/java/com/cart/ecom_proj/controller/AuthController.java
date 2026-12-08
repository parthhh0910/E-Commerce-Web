package com.cart.ecom_proj.controller;

import com.cart.ecom_proj.model.User;
import com.cart.ecom_proj.repo.UserRepo;
import com.cart.ecom_proj.security.JwtService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@RestController
@CrossOrigin
@RequestMapping("/api/auth")
public class AuthController {

    @Autowired
    private UserRepo userRepo;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuthenticationManager authenticationManager;

    @Autowired
    private JwtService jwtService;

    private Map<String, Object> toUserResponse(User user) {
        Map<String, Object> response = new HashMap<>();
        response.put("id", user.getId());
        response.put("name", user.getName());
        response.put("email", user.getEmail());
        response.put("phone", user.getPhone());
        response.put("address", user.getAddress());
        response.put("role", user.getRole());
        return response;
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody User user) {
        if (user.getEmail() == null || user.getEmail().trim().isEmpty()
                || user.getPassword() == null || user.getPassword().isEmpty()) {
            return new ResponseEntity<>("Email and password are required", HttpStatus.BAD_REQUEST);
        }

        String normalizedEmail = user.getEmail().trim().toLowerCase();
        if (userRepo.findByEmail(normalizedEmail).isPresent()) {
            return new ResponseEntity<>("Email already registered", HttpStatus.CONFLICT);
        }

        user.setEmail(normalizedEmail);
        user.setPassword(passwordEncoder.encode(user.getPassword()));
        user.setRole("USER");

        User saved = userRepo.save(user);
        return new ResponseEntity<>(toUserResponse(saved), HttpStatus.CREATED);
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> credentials) {
        String rawEmail = credentials.get("email");
        String password = credentials.get("password");

        if (rawEmail == null || rawEmail.trim().isEmpty() || password == null || password.isEmpty()) {
            return new ResponseEntity<>("Email and password are required", HttpStatus.BAD_REQUEST);
        }

        String email = rawEmail.trim().toLowerCase();

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, password)
            );
        } catch (AuthenticationException ex) {
            return new ResponseEntity<>("Invalid email or password", HttpStatus.UNAUTHORIZED);
        }

        Optional<User> userOpt = userRepo.findByEmail(email);
        if (!userOpt.isPresent()) {
            return new ResponseEntity<>("Invalid email or password", HttpStatus.UNAUTHORIZED);
        }

        User user = userOpt.get();
        String token = jwtService.generateToken(user);

        Map<String, Object> response = toUserResponse(user);
        response.put("token", token);
        response.put("type", "Bearer");
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @GetMapping("/me")
    public ResponseEntity<?> getCurrentUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return new ResponseEntity<>("Unauthorized", HttpStatus.UNAUTHORIZED);
        }
        Optional<User> userOpt = userRepo.findByEmail(authentication.getName());
        if (!userOpt.isPresent()) {
            return new ResponseEntity<>("User not found", HttpStatus.NOT_FOUND);
        }
        return new ResponseEntity<>(toUserResponse(userOpt.get()), HttpStatus.OK);
    }

    @PutMapping("/profile/{id}")
    public ResponseEntity<?> updateProfile(
            @PathVariable int id,
            @RequestBody User updated,
            Authentication authentication
    ) {
        Optional<User> userOpt = userRepo.findById(id);
        if (!userOpt.isPresent()) {
            return new ResponseEntity<>("User not found", HttpStatus.NOT_FOUND);
        }

        User user = userOpt.get();
        if (authentication == null || !user.getEmail().equalsIgnoreCase(authentication.getName())) {
            return new ResponseEntity<>("Forbidden", HttpStatus.FORBIDDEN);
        }

        user.setName(updated.getName());
        user.setPhone(updated.getPhone());
        user.setAddress(updated.getAddress());
        if (updated.getPassword() != null && !updated.getPassword().trim().isEmpty()) {
            user.setPassword(passwordEncoder.encode(updated.getPassword()));
        }

        User saved = userRepo.save(user);
        return new ResponseEntity<>(toUserResponse(saved), HttpStatus.OK);
    }
}
