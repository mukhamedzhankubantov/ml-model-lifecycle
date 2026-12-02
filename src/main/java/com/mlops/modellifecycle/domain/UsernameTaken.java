package com.mlops.modellifecycle.domain;

public class UsernameTaken extends RuntimeException {
    public UsernameTaken(String username) {
        super("username is already taken: " + username);
    }
}
