package com.yunshang.xunli.core;

import java.awt.Color;
import java.time.LocalTime;

/**
 * 一天里的四个段落。跟真实时钟走，不是随机。
 *
 * <p>晨钟暮鼓不是装饰——它是"今天打开会看到不一样"的来源。
 * 同一座寺，卯时是冷青的，酉时是暖橙的，夜里只剩一盏灯。
 */
public enum DayPhase {

    DAWN("卯时 · 晨钟", new Color(0x6B8CA8), 0.07f),
    DAY("", null, 0f),
    DUSK("酉时 · 暮鼓", new Color(0xC97B4A), 0.10f),
    NIGHT("夜里 · 一盏灯", new Color(0x24333F), 0.17f);

    private final String label;
    private final Color tint;
    private final float alpha;

    DayPhase(String label, Color tint, float alpha) {
        this.label = label;
        this.tint = tint;
        this.alpha = alpha;
    }

    public String label() {
        return label;
    }

    public Color tint() {
        return tint;
    }

    public float alpha() {
        return alpha;
    }

    public boolean hasRitual() {
        return label != null && !label.isEmpty();
    }

    /** 夜里纸会暗一点，但字还得看得清。 */
    public float paperShade() {
        return this == NIGHT ? 0.10f : 0f;
    }

    public static DayPhase now() {
        String forced = System.getProperty("xunli.phase");
        if (forced != null) {
            try {
                return valueOf(forced.toUpperCase());
            } catch (Exception ignored) {
            }
        }
        int h = LocalTime.now().getHour();
        if (h >= 5 && h < 7) return DAWN;
        if (h >= 7 && h < 17) return DAY;
        if (h >= 17 && h < 19) return DUSK;
        return NIGHT;
    }
}
