package com.mlops.modellifecycle.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;

/** The two dev users, for the laptop. Their passwords are in application-dev.yaml and are labeled dev-only. */
@Configuration
@Profile("dev")
@EnableConfigurationProperties(UserAccountProperties.class)
public class DevUsersConfig {

    @Bean
    public UserDetailsService devUsers(UserAccountProperties props, PasswordEncoder encoder) {
        return UserAccounts.inMemory(props, encoder);
    }
}
