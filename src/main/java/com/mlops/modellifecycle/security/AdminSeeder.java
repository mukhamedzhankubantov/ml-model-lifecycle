package com.mlops.modellifecycle.security;

import com.mlops.modellifecycle.config.AdminProperties;
import com.mlops.modellifecycle.persistence.UserJdbc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class AdminSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AdminSeeder.class);

    private final UserJdbc users;
    private final PasswordEncoder encoder;
    private final AdminProperties admin;

    public AdminSeeder(UserJdbc users, PasswordEncoder encoder, AdminProperties admin) {
        this.users = users;
        this.encoder = encoder;
        this.admin = admin;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.roleExists(Roles.ADMIN)) {
            return;
        }
        try {
            users.insert(admin.username(), encoder.encode(admin.password()), Roles.ADMIN);
            log.info("the one admin account was created, user={}", admin.username());
        } catch (DuplicateKeyException ex) {
            log.warn("admin account was not created: the admin exists or the username is taken");
        }
    }
}
