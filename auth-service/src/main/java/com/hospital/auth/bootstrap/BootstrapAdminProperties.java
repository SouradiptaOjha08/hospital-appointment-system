package com.hospital.auth.bootstrap;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings under {@code hospital.bootstrap-admin.*}: the first ADMIN account of an environment without demo data.
 *
 * @param username login name of the admin to create
 * @param email    its e-mail address
 * @param password raw password (from a Kubernetes Secret); blank = feature off. Only its BCrypt hash is stored.
 */
@ConfigurationProperties("hospital.bootstrap-admin")
public record BootstrapAdminProperties(
        @DefaultValue("admin") String username,
        @DefaultValue("admin@hospital.local") String email,
        String password) {

    /** Never print the password, e.g. when the properties end up in a log line or the actuator. */
    @Override
    public String toString() {
        return "BootstrapAdminProperties[username=" + username + ", email=" + email + ", password=****]";
    }
}
