package com.yunshang.xunli.data;

import java.util.List;

/**
 * 出发城市。不需要精确到街道——起点只决定"你从哪座寺出发"，差几十公里无所谓。
 *
 * <p>没有做 IP 定位：那要走网络、要第三方服务、还会被代理骗；
 * 也不做系统定位：Java 调不动 CoreLocation。选一次，比猜错强。
 */
public final class Cities {

    public record City(String name, String province, double lon, double lat) {}

    private Cities() {}

    private static void c(List<City> l, String n, String p, double lon, double lat) {
        l.add(new City(n, p, lon, lat));
    }

    public static final List<City> ALL = List.of(
            new City("北京", "北京", 116.41, 39.90),
            new City("天津", "天津", 117.20, 39.08),
            new City("上海", "上海", 121.47, 31.23),
            new City("重庆", "重庆", 106.55, 29.56),
            new City("石家庄", "河北", 114.51, 38.04),
            new City("保定", "河北", 115.46, 38.87),
            new City("秦皇岛", "河北", 119.60, 39.94),
            new City("太原", "山西", 112.55, 37.87),
            new City("大同", "山西", 113.30, 40.08),
            new City("忻州", "山西", 112.73, 38.42),
            new City("呼和浩特", "内蒙古", 111.75, 40.84),
            new City("沈阳", "辽宁", 123.43, 41.80),
            new City("大连", "辽宁", 121.62, 38.92),
            new City("长春", "吉林", 125.32, 43.82),
            new City("哈尔滨", "黑龙江", 126.53, 45.80),
            new City("南京", "江苏", 118.80, 32.06),
            new City("苏州", "江苏", 120.62, 31.32),
            new City("无锡", "江苏", 120.31, 31.49),
            new City("扬州", "江苏", 119.41, 32.39),
            new City("徐州", "江苏", 117.28, 34.21),
            new City("杭州", "浙江", 120.15, 30.28),
            new City("宁波", "浙江", 121.55, 29.87),
            new City("温州", "浙江", 120.70, 28.00),
            new City("舟山", "浙江", 122.21, 29.99),
            new City("台州", "浙江", 121.42, 28.66),
            new City("合肥", "安徽", 117.28, 31.86),
            new City("池州", "安徽", 117.49, 30.66),
            new City("福州", "福建", 119.30, 26.08),
            new City("厦门", "福建", 118.09, 24.48),
            new City("泉州", "福建", 118.68, 24.87),
            new City("南昌", "江西", 115.86, 28.68),
            new City("济南", "山东", 117.00, 36.65),
            new City("青岛", "山东", 120.38, 36.07),
            new City("烟台", "山东", 121.39, 37.54),
            new City("郑州", "河南", 113.63, 34.75),
            new City("洛阳", "河南", 112.45, 34.62),
            new City("开封", "河南", 114.31, 34.80),
            new City("武汉", "湖北", 114.31, 30.59),
            new City("长沙", "湖南", 112.94, 28.23),
            new City("广州", "广东", 113.26, 23.13),
            new City("深圳", "广东", 114.06, 22.55),
            new City("韶关", "广东", 113.60, 24.81),
            new City("南宁", "广西", 108.37, 22.82),
            new City("桂林", "广西", 110.29, 25.27),
            new City("海口", "海南", 110.20, 20.04),
            new City("成都", "四川", 104.07, 30.57),
            new City("乐山", "四川", 103.77, 29.55),
            new City("贵阳", "贵州", 106.63, 26.65),
            new City("昆明", "云南", 102.83, 24.88),
            new City("大理", "云南", 100.27, 25.61),
            new City("拉萨", "西藏", 91.14, 29.65),
            new City("西安", "陕西", 108.94, 34.34),
            new City("宝鸡", "陕西", 107.14, 34.36),
            new City("兰州", "甘肃", 103.83, 36.06),
            new City("敦煌", "甘肃", 94.66, 40.14),
            new City("西宁", "青海", 101.78, 36.62),
            new City("银川", "宁夏", 106.23, 38.49),
            new City("乌鲁木齐", "新疆", 87.62, 43.79),
            new City("香港", "香港", 114.17, 22.32),
            new City("台北", "台湾", 121.56, 25.04)
    );

    public static City byName(String name) {
        for (City c : ALL) if (c.name().equals(name)) return c;
        return ALL.get(0);
    }
}
