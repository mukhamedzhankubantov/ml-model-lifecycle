package com.mlops.modellifecycle.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.admin")
public record AdminProperties(String username, String password) {

    public AdminProperties {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("app.admin.username must not be blank");
        }
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("app.admin.password must be at least 8 characters");
        }
    }

    @Override
    public String toString() {
        return "AdminProperties[username=" + username + ", password=***]";
    }
}
