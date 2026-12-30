package com.yunshang.xunli.input;

import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 从健康 App 的导出文件里取某一天的步数。
 *
 * <p>认两种：
 * <ul>
 *   <li><b>Apple 健康导出</b>——健康 App 里"导出所有健康数据"得到的 export.zip / export.xml，
 *       手表、手环只要同步进了健康就在里面</li>
 *   <li><b>各家 CSV</b>——小米运动、华为运动健康、Zepp、Garmin 导出的表格，
 *       按表头找"日期"和"步数"两列</li>
 * </ul>
 *
 * <p>Apple 的导出是原始采样，同一段时间手机和手表可能各记一份。
 * 直接相加会翻倍，所以按来源分组、取记录最多的那一路——宁可少一点，不要凭空多一倍。
 */
public final class HealthImport {

    public record Result(int steps, String source, String note) {}

    private HealthImport() {}

    public static Result read(Path file, LocalDate day) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        try {
            if (name.endsWith(".zip")) return appleZip(file, day);
            if (name.endsWith(".xml")) {
                try (InputStream input = Files.newInputStream(file)) { return appleXml(input, day); }
            }
            if (name.endsWith(".csv") || name.endsWith(".txt")) return csv(file, day);
            return new Result(-1, "", "只认 .zip / .xml / .csv");
        } catch (Exception e) {
            return new Result(-1, "", "读不了：" + e.getMessage());
        }
    }

    // ---------------------------------------------------------------
    private static Result appleZip(Path file, LocalDate day) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(
                new BufferedInputStream(Files.newInputStream(file)))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (e.getName().endsWith("export.xml")) {
                    return appleXml(zis, day);
                }
            }
        }
        return new Result(-1, "", "这个压缩包里没找到 export.xml");
    }

    private static Result appleXml(InputStream in, LocalDate day) throws Exception {
        SAXParserFactory f = SAXParserFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", false);
        f.setFeature("http://xml.org/sax/features/external-general-entities", false);
        f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        f.setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true);
        f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        SAXParser parser = f.newSAXParser();
        parser.setProperty(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
        parser.setProperty(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

        StepsHandler h = new StepsHandler(day.toString());
        parser.parse(new BufferedInputStream(in), h);
        if (h.perSource.isEmpty()) {
            return new Result(-1, "", "这一天没有步数记录");
        }
        String bestSrc = null;
        int best = -1;
        for (Map.Entry<String, Integer> en : h.perSource.entrySet()) {
            if (en.getValue() > best) {
                best = en.getValue();
                bestSrc = en.getKey();
            }
        }
        return new Result(best, bestSrc, "Apple 健康 · " + h.perSource.size() + " 路来源取最多的一路");
    }

    private static final class StepsHandler extends DefaultHandler {
        final String target;
        final Map<String, Integer> perSource = new HashMap<>();

        StepsHandler(String target) {
            this.target = target;
        }

        @Override
        public void startElement(String uri, String local, String qName, Attributes a) {
            if (!"Record".equals(qName)) return;
            String type = a.getValue("type");
            if (type == null || !type.endsWith("StepCount")) return;
            String start = a.getValue("startDate");
            if (start == null || start.length() < 10) return;
            if (!start.startsWith(target)) return;
            double v;
            try {
                v = Double.parseDouble(a.getValue("value"));
            } catch (Exception e) {
                return;
            }
            String src = a.getValue("sourceName");
            perSource.merge(src == null ? "未知来源" : src, (int) Math.round(v), Integer::sum);
        }
    }

    // ---------------------------------------------------------------
    private static Result csv(Path file, LocalDate day) throws Exception {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.isEmpty()) return new Result(-1, "", "空文件");

        int header = -1;
        char delim = ',';
        for (int i = 0; i < Math.min(lines.size(), 12); i++) {
            String l = lines.get(i);
            if (l.isBlank()) continue;
            if (l.contains("步") || l.toLowerCase(Locale.ROOT).contains("step")) {
                header = i;
                if (l.contains("\t")) delim = '\t';
                else if (l.contains(";") && !l.contains(",")) delim = ';';
                break;
            }
        }
        if (header < 0) return new Result(-1, "", "没找到表头（要有一列叫「步数」或 steps）");

        String[] head = split(lines.get(header), delim);
        int stepCol = -1, dateCol = -1;
        for (int i = 0; i < head.length; i++) {
            String h = head[i].trim().toLowerCase(Locale.ROOT);
            if (stepCol < 0 && (h.contains("步数") || h.contains("steps") || h.contains("step count"))) stepCol = i;
            if (dateCol < 0 && (h.contains("日期") || h.contains("时间") || h.contains("date") || h.contains("time"))) dateCol = i;
        }
        if (stepCol < 0) return new Result(-1, "", "表头里没有「步数」列");

        int sum = 0, rows = 0, matched = 0;
        boolean anyDate = false;
        for (int i = header + 1; i < lines.size(); i++) {
            String l = lines.get(i);
            if (l.isBlank()) continue;
            String[] c = split(l, delim);
            if (stepCol >= c.length) continue;
            int v = digits(c[stepCol]);
            if (v < 0) continue;
            rows++;
            if (dateCol >= 0 && dateCol < c.length) {
                anyDate = true;
                String d = c[dateCol].trim();
                String want = day.toString();
                String want2 = want.replace('-', '/');
                if (!(d.startsWith(want) || d.startsWith(want2))) continue;
            }
            sum += v;
            matched++;
        }
        if (rows == 0) return new Result(-1, "", "表里没有步数数据");
        String note = anyDate
                ? "CSV · 匹配到 " + matched + " 行"
                : "CSV · 没有日期列，整表相加（" + rows + " 行）";
        return new Result(sum, "CSV", note);
    }

    /** 认引号的 CSV 切分：'"8,432",6.2' 不能被中间那个逗号切开。 */
    private static String[] split(String line, char d) {
        List<String> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (q && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    sb.append('"');
                    i++;
                } else {
                    q = !q;
                }
            } else if (ch == d && !q) {
                out.add(sb.toString());
                sb.setLength(0);
            } else {
                sb.append(ch);
            }
        }
        out.add(sb.toString());
        return out.toArray(new String[0]);
    }

    private static int digits(String s) {
        StringBuilder sb = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if (ch >= '0' && ch <= '9') sb.append(ch);
        }
        if (sb.length() == 0 || sb.length() > 9) return -1;
        return Integer.parseInt(sb.toString());
    }
}
