package com.hospital.auth.bootstrap;

import com.hospital.auth.entity.Role;
import com.hospital.auth.entity.User;
import com.hospital.auth.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Whole application on H2 without seed data (like prod): the configured admin exists and can log in. */
@SpringBootTest(properties = {
        "hospital.bootstrap-admin.username=Root.Admin",
        "hospital.bootstrap-admin.email=root@hospital.example",
        "hospital.bootstrap-admin.password=Bootstrap123"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BootstrapAdminIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;

    @AfterEach
    void cleanDatabase() {
        userRepository.deleteAll();     // the H2 database is shared with other test classes
    }

    @Test
    void createsAdminAtStartupThatCanLogIn() throws Exception {
        User admin = userRepository.findByUsername("root.admin").orElseThrow();
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.getPasswordHash()).startsWith("$2").doesNotContain("Bootstrap123");

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"root.admin\",\"password\":\"Bootstrap123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }
}
