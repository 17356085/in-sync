package com.example.notification.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record AccountClosureRequest(@NotNull @Positive Long userId) {
}
