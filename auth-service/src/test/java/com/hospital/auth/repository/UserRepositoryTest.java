package com.hospital.auth.repository;

import com.hospital.auth.config.JpaAuditingConfig;
import com.hospital.auth.entity.Role;
import com.hospital.auth.entity.User;
import com.hospital.auth.security.SecurityAuditorAware;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Repository slice: real Flyway schema on H2 (MySQL mode), only JPA beans loaded.
 * replace = NONE keeps our own H2 URL instead of Spring's default embedded database.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({JpaAuditingConfig.class, SecurityAuditorAware.class})
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Test
    void savesUserAndFillsAuditColumns() {
        User saved = userRepository.saveAndFlush(new User("priya", "priya@example.com", "hash", Role.PATIENT));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getVersion()).isZero();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        assertThat(saved.getCreatedBy()).isEqualTo("anonymous");
        assertThat(userRepository.findByUsername("priya")).isPresent();
        assertThat(userRepository.existsByEmail("priya@example.com")).isTrue();
    }

    @Test
    void uniqueIndexRejectsDuplicateUsername() {
        userRepository.saveAndFlush(new User("rahul", "rahul@example.com", "hash", Role.PATIENT));

        assertThatThrownBy(() ->
                userRepository.saveAndFlush(new User("rahul", "other@example.com", "hash", Role.PATIENT)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
