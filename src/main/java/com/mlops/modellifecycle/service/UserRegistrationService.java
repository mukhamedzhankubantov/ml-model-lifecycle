package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.UsernameTaken;
import com.mlops.modellifecycle.persistence.UserJdbc;
import com.mlops.modellifecycle.security.Roles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class UserRegistrationService {
    private static final Logger log = LoggerFactory.getLogger(UserRegistrationService.class);

    private final UserJdbc users;
    private final PasswordEncoder encoder;

    public UserRegistrationService(UserJdbc users, PasswordEncoder encoder) {
        this.users = users;
        this.encoder = encoder;
    }

    public String register(String username, String password) {
        String name = username.trim();
        if (users.findByUsername(name).isPresent()) {
            throw new UsernameTaken(name);
        }
        try {
            users.insert(name, encoder.encode(password), Roles.USER);
        } catch (DuplicateKeyException ex) {
            throw new UsernameTaken(name);
        }
        log.info("registered, user={}, role={}", name, Roles.USER);
        return Roles.USER;
    }
}
