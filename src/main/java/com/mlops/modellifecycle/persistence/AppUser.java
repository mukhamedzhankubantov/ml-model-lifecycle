package com.mlops.modellifecycle.persistence;

public record AppUser(String username, String passwordHash, String role) {

    @Override
    public String toString() {
        return "AppUser[username=" + username + ", role=" + role + "]";
    }
}
