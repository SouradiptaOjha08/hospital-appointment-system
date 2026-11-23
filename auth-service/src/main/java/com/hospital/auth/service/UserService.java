package com.hospital.auth.service;

import com.hospital.auth.dto.CreateUserRequest;
import com.hospital.auth.dto.RegisterRequest;
import com.hospital.auth.dto.UserResponse;
import com.hospital.auth.entity.Role;
import com.hospital.auth.entity.User;
import com.hospital.auth.exception.DuplicateUserException;
import com.hospital.auth.exception.ResourceNotFoundException;
import com.hospital.auth.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/** Account management. Usernames and emails are stored lower-case so lookups are case-insensitive. */
@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        return create(request.username(), request.email(), request.password(), Role.PATIENT);
    }

    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        return create(request.username(), request.email(), request.password(), request.role());
    }

    @Transactional(readOnly = true)
    public UserResponse getById(Long id) {
        return userRepository.findById(id)
                .map(UserResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("User " + id + " not found"));
    }

    private UserResponse create(String rawUsername, String rawEmail, String password, Role role) {
        String username = normalize(rawUsername);
        String email = normalize(rawEmail);
        // Friendly checks first; the unique indexes are the real guarantee under concurrency.
        if (userRepository.existsByUsername(username)) {
            throw new DuplicateUserException("Username '" + username + "' is already taken");
        }
        if (userRepository.existsByEmail(email)) {
            throw new DuplicateUserException("Email '" + email + "' is already registered");
        }
        User user = userRepository.save(new User(username, email, passwordEncoder.encode(password), role));
        log.info("Created user id={} role={}", user.getId(), role); // never log passwords or emails
        return UserResponse.from(user);
    }

    private static String normalize(String value) {
        return value.trim().toLowerCase(Locale.ROOT);
    }
}
