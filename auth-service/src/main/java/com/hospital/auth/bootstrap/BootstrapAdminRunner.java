package com.hospital.auth.bootstrap;

import com.hospital.auth.dto.CreateUserRequest;
import com.hospital.auth.entity.Role;
import com.hospital.auth.exception.DuplicateUserException;
import com.hospital.auth.repository.UserRepository;
import com.hospital.auth.service.UserService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Creates the first ADMIN at startup when an environment has none (prod has no demo seed, so without this nobody
 * could create doctors). Runs once per start, after Flyway; does nothing when:
 * <ul>
 *   <li>no password is configured (the default: local, test, docker use the seeded admin), or</li>
 *   <li>any ADMIN already exists (so rotating the Secret later never resets a changed password).</li>
 * </ul>
 * A weak or malformed configuration stops the application: better a failed rollout than a silent prod without
 * an admin. Two replicas starting at once: the unique index lets one win; the other logs and carries on.
 */
@Component
@EnableConfigurationProperties(BootstrapAdminProperties.class)
public class BootstrapAdminRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdminRunner.class);

    private final BootstrapAdminProperties properties;
    private final UserRepository userRepository;
    private final UserService userService;
    private final Validator validator;

    public BootstrapAdminRunner(BootstrapAdminProperties properties, UserRepository userRepository,
                                UserService userService, Validator validator) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.userService = userService;
        this.validator = validator;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!StringUtils.hasText(properties.password())) {
            log.debug("No bootstrap admin password configured; skipping");
            return;
        }
        if (userRepository.existsByRole(Role.ADMIN)) {
            log.info("An ADMIN account exists; bootstrap admin not needed");
            return;
        }
        // Same rules as POST /api/auth/users (length, letter + digit, username characters).
        CreateUserRequest request = new CreateUserRequest(
                properties.username(), properties.email(), properties.password(), Role.ADMIN);
        Set<ConstraintViolation<CreateUserRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            String problems = violations.stream()
                    .map(v -> v.getPropertyPath() + " " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining(", "));
            throw new IllegalStateException("Invalid hospital.bootstrap-admin settings: " + problems);
        }
        try {
            userService.createUser(request);
            log.info("Created bootstrap admin '{}'", request.username().trim().toLowerCase(Locale.ROOT));
        } catch (DuplicateUserException | DataIntegrityViolationException e) {
            // Another replica created it first, or the name is taken by a non-admin account.
            log.warn("Bootstrap admin not created: {}", e.getMessage());
        }
    }
}
