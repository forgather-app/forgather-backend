package com.forgather.global.ops;

public record OpsMessage(
    OpsLevel level,
    String title,
    String body
) {
}
