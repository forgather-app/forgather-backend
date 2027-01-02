package com.forgather.global.ops;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum OpsLevel {

    INFO(0x3498DB),
    WARN(0xFEE75C),
    ERROR(0xED4245);

    private final int color;
}
