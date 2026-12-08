package com.cart.ecom_proj;

import com.cart.ecom_proj.model.User;
import com.cart.ecom_proj.repo.UserRepo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1",
        "spring.datasource.driverClassName=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class AuthJwtBcryptTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepo userRepo;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void registerLoginProfileAndProtectedRoutesWorkWithBcryptAndJwt() throws Exception {
        String email = "jwt-" + UUID.randomUUID() + "@example.com";
        String rawPassword = "SecretPassword123!";

        Map<String, String> registerPayload = new HashMap<>();
        registerPayload.put("name", "JWT Tester");
        registerPayload.put("email", email);
        registerPayload.put("password", rawPassword);
        registerPayload.put("phone", "9876543210");
        registerPayload.put("address", "123 Security Lane");

        MvcResult regResult = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registerPayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andReturn();

        JsonNode regJson = objectMapper.readTree(regResult.getResponse().getContentAsString());
        int userId = regJson.get("id").asInt();

        User savedUser = userRepo.findByEmail(email).orElseThrow(AssertionError::new);
        assertNotEquals(rawPassword, savedUser.getPassword());
        assertTrue(savedUser.getPassword().startsWith("$2"));
        assertTrue(passwordEncoder.matches(rawPassword, savedUser.getPassword()));

        // Wrong password fails
        Map<String, String> badLogin = new HashMap<>();
        badLogin.put("email", email);
        badLogin.put("password", "WrongPassword");
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badLogin)))
                .andExpect(status().isUnauthorized());

        // Valid login returns JWT
        Map<String, String> loginPayload = new HashMap<>();
        loginPayload.put("email", email);
        loginPayload.put("password", rawPassword);
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.type").value("Bearer"))
                .andExpect(jsonPath("$.email").value(email))
                .andReturn();

        JsonNode loginJson = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        String token = loginJson.get("token").asText();

        // Protected route without token -> 401
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());

        // Public products endpoint without token -> 200
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk());

        // Protected /api/auth/me with JWT -> 200
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        // Update profile + password with JWT -> re-hashes password with BCrypt
        String newPassword = "NewSecretPassword456!";
        Map<String, String> updatePayload = new HashMap<>();
        updatePayload.put("name", "JWT Tester Updated");
        updatePayload.put("phone", "1112223333");
        updatePayload.put("address", "456 Updated Ave");
        updatePayload.put("password", newPassword);

        mockMvc.perform(put("/api/auth/profile/" + userId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updatePayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("JWT Tester Updated"))
                .andExpect(jsonPath("$.password").doesNotExist());

        // Login with new password succeeds
        Map<String, String> newLogin = new HashMap<>();
        newLogin.put("email", email);
        newLogin.put("password", newPassword);
        MvcResult newLoginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newLogin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        String newToken = objectMapper.readTree(newLoginResult.getResponse().getContentAsString()).get("token").asText();

        // Orders endpoint requires JWT
        mockMvc.perform(get("/api/orders/user/" + email))
                .andExpect(status().isUnauthorized());

        // Orders endpoint succeeds with JWT for own email and forbids other emails
        mockMvc.perform(get("/api/orders/user/" + email)
                        .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/orders/user/other@example.com")
                        .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isForbidden());
    }
}
