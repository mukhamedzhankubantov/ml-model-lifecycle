package com.mlops.modellifecycle.domain;

/** Someone who neither owns a draft nor is the admin tried to change it. */
public class NotOwner extends RuntimeException {
    public NotOwner() {
        super("only the owner or the admin can change a draft");
    }
}
