package com.mlops.modellifecycle.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** The two accounts of the product. There is no user table: names and passwords come from yaml or the host. */
@ConfigurationProperties(prefix = "app.users")
public record UserAccountProperties(Account scientist, Account lead) {

    public UserAccountProperties {
        if (scientist == null || lead == null) {
            throw new IllegalArgumentException("app.users.scientist and app.users.lead are both required");
        }
    }

    public record Account(String username, String password) {
        public Account {
            if (username == null || username.isBlank() || password == null || password.isBlank()) {
                throw new IllegalArgumentException("a user needs a username and a password");
            }
        }

        @Override
        public String toString() {
            return "Account[username=" + username + ", password=***]";
        }
    }
}
