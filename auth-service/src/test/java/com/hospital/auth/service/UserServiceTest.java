package com.hospital.auth.service;

import com.hospital.auth.dto.CreateUserRequest;
import com.hospital.auth.dto.RegisterRequest;
import com.hospital.auth.dto.UserResponse;
import com.hospital.auth.entity.Role;
import com.hospital.auth.entity.User;
import com.hospital.auth.exception.DuplicateUserException;
import com.hospital.auth.exception.ResourceNotFoundException;
import com.hospital.auth.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @InjectMocks
    private UserService userService;

    @Test
    void registerNormalisesInputHashesPasswordAndAssignsPatientRole() {
        when(passwordEncoder.encode("Secret123")).thenReturn("bcrypt-hash");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse response = userService.register(new RegisterRequest("  Priya ", "Priya@Example.COM", "Secret123"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getUsername()).isEqualTo("priya");
        assertThat(saved.getValue().getEmail()).isEqualTo("priya@example.com");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("bcrypt-hash");
        assertThat(response.role()).isEqualTo(Role.PATIENT);
    }

    @Test
    void rejectsTakenUsername() {
        when(userRepository.existsByUsername("priya")).thenReturn(true);

        assertThatThrownBy(() -> userService.register(new RegisterRequest("priya", "p@example.com", "Secret123")))
                .isInstanceOf(DuplicateUserException.class)
                .hasMessageContaining("Username");
        verify(userRepository, never()).save(any());
    }

    @Test
    void rejectsTakenEmail() {
        when(userRepository.existsByEmail("p@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(
                new CreateUserRequest("dr.new", "p@example.com", "Secret123", Role.DOCTOR)))
                .isInstanceOf(DuplicateUserException.class)
                .hasMessageContaining("Email");
    }

    @Test
    void getByIdThrowsWhenMissing() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getById(99L)).isInstanceOf(ResourceNotFoundException.class);
    }
}
