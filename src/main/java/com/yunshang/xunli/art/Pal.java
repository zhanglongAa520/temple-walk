package com.yunshang.xunli.art;

import java.awt.Color;

/** 十套色调。同一座寺换个天色，气质就变了。 */
public record Pal(
        Color skyTop, Color skyBot,
        Color far, Color near,
        Color accent
) {
    public static Pal of(String key) {
        return switch (key == null ? "papers" : key) {
            case "clear" -> new Pal(c(0xEEE8D8), c(0xDDD2B9), c(0x9EA49B), c(0x5A6159), c(0xA8382C));
            case "dawn" -> new Pal(c(0xF5E3C8), c(0xE8C9A2), c(0xA89C8B), c(0x5F5B50), c(0xA8382C));
            case "dusk" -> new Pal(c(0xF0D3B4), c(0xD9A98A), c(0x9B8578), c(0x5A4C45), c(0xA8382C));
            case "winter" -> new Pal(c(0xEDEFF1), c(0xD2D9DD), c(0x9AA6AD), c(0x4C565D), c(0xA8382C));
            case "sea" -> new Pal(c(0xE8EEF0), c(0xCBD9DD), c(0x93A6A8), c(0x4F6A68), c(0xA8382C));
            case "autumn" -> new Pal(c(0xF4E6C9), c(0xE0C49A), c(0xA29A80), c(0x5C5744), c(0xA8382C));
            case "spring" -> new Pal(c(0xF3EDE1), c(0xE9DDD1), c(0xA3A89C), c(0x5C635A), c(0xA8382C));
            case "mist" -> new Pal(c(0xEFEBE2), c(0xDBD7CB), c(0xB0B3AD), c(0x6B7069), c(0xA8382C));
            case "summer" -> new Pal(c(0xEEF0E2), c(0xD7DBC7), c(0xA2A894), c(0x566050), c(0xA8382C));
            default -> new Pal(c(0xF3ECDD), c(0xE8DDC6), c(0x9A9D95), c(0x575D56), c(0xA8382C));
        };
    }

    public static Color c(int rgb) {
        return new Color(rgb);
    }
}
