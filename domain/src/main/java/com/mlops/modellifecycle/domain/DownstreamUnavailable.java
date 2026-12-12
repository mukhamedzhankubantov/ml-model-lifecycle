package com.mlops.modellifecycle.domain;

public class DownstreamUnavailable extends RuntimeException {
    public DownstreamUnavailable(String message) {
        super(message);
    }
}
