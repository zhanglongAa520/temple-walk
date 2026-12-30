package com.yunshang.xunli.dev;

import com.yunshang.xunli.input.HealthImport;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

/** 开发工具：造一份 Apple 健康导出和一份 CSV，验证导入取数对不对。 */
public final class HealthProbe {

    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args.length > 0 ? args[0] : "/tmp/health");
        Files.createDirectories(dir);
        LocalDate today = LocalDate.now();
        String d = today.toString();
        String yesterday = today.minusDays(1).toString();

        // Apple 健康：手机和手表各记一份，同一天不该相加
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <HealthData locale="zh_CN">
                 <Record type="HKQuantityTypeIdentifierStepCount" sourceName="Apple Watch" unit="count" startDate="%s 08:00:00 +0800" endDate="%s 09:00:00 +0800" value="4200"/>
                 <Record type="HKQuantityTypeIdentifierStepCount" sourceName="Apple Watch" unit="count" startDate="%s 15:00:00 +0800" endDate="%s 16:00:00 +0800" value="3100"/>
                 <Record type="HKQuantityTypeIdentifierStepCount" sourceName="iPhone" unit="count" startDate="%s 10:00:00 +0800" endDate="%s 11:00:00 +0800" value="5000"/>
                 <Record type="HKQuantityTypeIdentifierStepCount" sourceName="iPhone" unit="count" startDate="%s 18:00:00 +0800" endDate="%s 19:00:00 +0800" value="900"/>
                 <Record type="HKQuantityTypeIdentifierStepCount" sourceName="Apple Watch" unit="count" startDate="%s 08:00:00 +0800" endDate="%s 09:00:00 +0800" value="12000"/>
                 <Record type="HKQuantityTypeIdentifierHeartRate" sourceName="Apple Watch" unit="count" startDate="%s 08:00:00 +0800" endDate="%s 09:00:00 +0800" value="88"/>
                </HealthData>
                """.formatted(d, d, d, d, d, d, d, d, yesterday, yesterday, d, d);

        Path x = dir.resolve("export.xml");
        Files.writeString(x, xml, StandardCharsets.UTF_8);
        var r1 = HealthImport.read(x, today);
        System.out.printf("Apple 健康 → %,d 步  [%s]  %s%n", r1.steps(), r1.source(), r1.note());
        System.out.println("  期望 7,300（手表 4200+3100，手机 5000+900，取多的那一路；昨天那条不算）");

        String csv = """
                日期,步数,距离(km)
                %s,"8,432",6.2
                %s,"9,100",6.7
                """.formatted(d, yesterday);
        Path c = dir.resolve("mifit.csv");
        Files.writeString(c, csv, StandardCharsets.UTF_8);
        var r2 = HealthImport.read(c, today);
        System.out.printf("小米 CSV   → %,d 步  [%s]  %s%n", r2.steps(), r2.source(), r2.note());
        System.out.println("  期望 8,432");

        String csv2 = """
                时间\t步数
                %s 23:59\t10760
                """.formatted(d);
        Path c2 = dir.resolve("huawei.csv");
        Files.writeString(c2, csv2, StandardCharsets.UTF_8);
        var r3 = HealthImport.read(c2, today);
        System.out.printf("华为 CSV   → %,d 步  [%s]  %s%n", r3.steps(), r3.source(), r3.note());
        System.out.println("  期望 10,760（Tab 分隔）");
    }
}
