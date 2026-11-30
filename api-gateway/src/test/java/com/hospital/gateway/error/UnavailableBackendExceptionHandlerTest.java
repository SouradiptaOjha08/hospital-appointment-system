package com.hospital.gateway.error;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationServiceException;

import java.io.IOException;
import java.net.ConnectException;

import static org.assertj.core.api.Assertions.assertThat;

class UnavailableBackendExceptionHandlerTest {

    @Test
    void connectionErrorsAnywhereInTheCauseChainCount() {
        assertThat(UnavailableBackendExceptionHandler.isUnavailable(new ConnectException("refused"))).isTrue();
        assertThat(UnavailableBackendExceptionHandler.isUnavailable(
                new IllegalStateException("wrapped", new ConnectException("refused")))).isTrue();
    }

    @Test
    void keysThatCannotBeFetchedCount() {
        assertThat(UnavailableBackendExceptionHandler.isUnavailable(
                new AuthenticationServiceException("I/O error on GET request"))).isTrue();
    }

    @Test
    void otherErrorsAreLeftToSpringBoot() {
        assertThat(UnavailableBackendExceptionHandler.isUnavailable(new IOException("broken pipe"))).isFalse();
        assertThat(UnavailableBackendExceptionHandler.isUnavailable(new IllegalArgumentException("bug"))).isFalse();
    }
}
