package com.yunshang.xunli.model;

/**
 * 一座古刹。
 *
 * <p>{@code bg / mid / fg} 三个字段决定这张"照片"长什么样：
 * 背景（山、海、崖、城、田）、主体建筑（大殿、塔、佛、桥、水榭）、
 * 前景（松、银杏、樱、荷、石阶、雪、雾）。
 * 每座寺的组合是唯一的，所以 33 座寺有 33 张不同的画。
 *
 * <p>{@code feature} 是这座寺最认得出来的一件事，显示在界面上。
 */
public record Temple(
        String id,
        String name,
        String city,
        String province,
        double lon,
        double lat,
        String bg,
        String mid,
        String fg,
        String pal,
        String feature,
        String blurb
) {
    public String where() {
        return province + " · " + city;
    }
}
