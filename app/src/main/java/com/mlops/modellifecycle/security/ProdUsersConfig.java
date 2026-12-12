package com.mlops.modellifecycle.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;

/** The same two accounts on the server. The passwords come from the host's environment, not from git. */
@Configuration
@Profile("prod")
@EnableConfigurationProperties(UserAccountProperties.class)
public class ProdUsersConfig {

    @Bean
    public UserDetailsService prodUsers(UserAccountProperties props, PasswordEncoder encoder) {
        return UserAccounts.inMemory(props, encoder);
    }
}
