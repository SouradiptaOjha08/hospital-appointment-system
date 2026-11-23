package com.hospital.appointment.client;

import feign.Request;
import feign.Response;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DownstreamErrorDecoderTest {

    private final DownstreamErrorDecoder decoder = new DownstreamErrorDecoder();

    @ParameterizedTest(name = "HTTP {0} -> {1}")
    @CsvSource({
            "404, DownstreamNotFoundException",
            "400, DownstreamClientException",
            "403, DownstreamClientException",
            "500, DownstreamServerException",
            "503, DownstreamServerException"})
    void mapsStatusToRetryableOrNot(int status, String expected) {
        Response response = Response.builder()
                .status(status)
                .request(Request.create(Request.HttpMethod.GET, "http://x/api", Map.of(), null,
                        StandardCharsets.UTF_8, null))
                .build();

        Exception e = decoder.decode("DoctorClient#byId(Long)", response);

        assertThat(e.getClass().getSimpleName()).isEqualTo(expected);
        assertThat(e).hasMessageContaining("HTTP " + status);
        if (e instanceof DownstreamClientException client) {
            assertThat(client.status()).isEqualTo(status);
        }
    }
}
