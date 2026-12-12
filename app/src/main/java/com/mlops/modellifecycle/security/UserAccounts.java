package com.mlops.modellifecycle.security;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

/** Builds the two accounts with BCrypt hashes. The plain password never leaves this method. */
final class UserAccounts {

    private UserAccounts() {
    }

    static UserDetailsService inMemory(UserAccountProperties props, PasswordEncoder encoder) {
        return new InMemoryUserDetailsManager(
                User.withUsername(props.scientist().username())
                        .password(encoder.encode(props.scientist().password()))
                        .roles(Roles.SCIENTIST)
                        .build(),
                User.withUsername(props.lead().username())
                        .password(encoder.encode(props.lead().password()))
                        .roles(Roles.LEAD)
                        .build());
    }
}
