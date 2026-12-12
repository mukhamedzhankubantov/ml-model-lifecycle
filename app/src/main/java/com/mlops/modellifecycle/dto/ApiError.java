package com.mlops.modellifecycle.dto;

public record ApiError(String code, String message, String correlationId) {
}