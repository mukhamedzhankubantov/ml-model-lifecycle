package com.mlops.modellifecycle.service;

import com.mlops.modellifecycle.domain.UserSummary;
import com.mlops.modellifecycle.persistence.UserJdbc;
import com.mlops.modellifecycle.security.Roles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class UserDirectoryService {
    private final UserJdbc users;

    public UserDirectoryService(UserJdbc users) {
        this.users = users;
    }

    @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
    @Transactional(readOnly = true)
    public List<UserSummary> list() {
        return users.summaries();
    }
}
