package com.hospital.auth.bootstrap;

import com.hospital.auth.dto.CreateUserRequest;
import com.hospital.auth.entity.Role;
import com.hospital.auth.exception.DuplicateUserException;
import com.hospital.auth.repository.UserRepository;
import com.hospital.auth.service.UserService;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BootstrapAdminRunnerTest {

    private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATOR = VALIDATORS.getValidator();

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserService userService;

    @AfterAll
    static void closeValidators() {
        VALIDATORS.close();
    }

    private BootstrapAdminRunner runner(String username, String email, String password) {
        return new BootstrapAdminRunner(new BootstrapAdminProperties(username, email, password),
                userRepository, userService, VALIDATOR);
    }

    @Test
    void doesNothingWithoutPassword() {
        runner("admin", "admin@hospital.local", "").run(null);
        runner("admin", "admin@hospital.local", null).run(null);

        verifyNoInteractions(userRepository, userService);
    }

    @Test
    void createsAdminWhenNoneExists() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);

        runner("admin", "admin@hospital.local", "Str0ngPassword").run(null);

        ArgumentCaptor<CreateUserRequest> request = ArgumentCaptor.forClass(CreateUserRequest.class);
        verify(userService).createUser(request.capture());
        assertThat(request.getValue().role()).isEqualTo(Role.ADMIN);
        assertThat(request.getValue().username()).isEqualTo("admin");
        assertThat(request.getValue().password()).isEqualTo("Str0ngPassword");
    }

    @Test
    void leavesAnExistingAdminAlone() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(true);

        runner("admin", "admin@hospital.local", "Str0ngPassword").run(null);

        verify(userService, never()).createUser(any());
    }

    @Test
    void failsStartupOnWeakPasswordOrBadEmail() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);

        assertThatThrownBy(() -> runner("admin", "not-an-email", "short").run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("email")
                .hasMessageContaining("password")
                .hasMessageNotContaining("short");          // never echo the configured password
        verify(userService, never()).createUser(any());
    }

    @Test
    void anotherReplicaWinningTheRaceIsNotAnError() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);
        doThrow(new DataIntegrityViolationException("uk_users_username")).when(userService).createUser(any());

        assertThatCode(() -> runner("admin", "admin@hospital.local", "Str0ngPassword").run(null))
                .doesNotThrowAnyException();
    }

    @Test
    void takenUsernameIsLoggedNotFatal() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);
        doThrow(new DuplicateUserException("Username 'admin' is already taken")).when(userService).createUser(any());

        assertThatCode(() -> runner("admin", "admin@hospital.local", "Str0ngPassword").run(null))
                .doesNotThrowAnyException();
    }

    @Test
    void toStringHidesThePassword() {
        assertThat(new BootstrapAdminProperties("admin", "a@b.c", "Str0ngPassword").toString())
                .doesNotContain("Str0ngPassword")
                .contains("****");
    }
}
