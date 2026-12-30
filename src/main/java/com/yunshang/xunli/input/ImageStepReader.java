package com.yunshang.xunli.input;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * 从截图里认出那串步数。纯 Java，不依赖 Tesseract、不联网。
 *
 * <p>做法是老派的：二值化 → 连通域 → 聚成行 → 挑"又大又像数字"的那一行
 * → 每个字形缩成 12×16 的灰度块 → 和现场渲染出来的数字模板比相似度。
 *
 * <p>它认的是"数字的形状"，不是字体，所以对微信运动、Keep、各家手环 App 的
 * 步数页都成立；前提是那串数字在截图里够大。认不准不要紧，
 * 界面上会把认到的那一行裁出来给你看，错了改一下就行。
 */
public final class ImageStepReader {

    /** 识别结果。{@code preview} 是裁出来的那一行，用来让人核对。 */
    public record Result(int value, double confidence, BufferedImage preview, String note) {}

    private static final int GW = 12, GH = 16;

    private ImageStepReader() {}

    public static Result read(BufferedImage src) {
        if (src == null) return new Result(-1, 0, null, "没有图片");

        BufferedImage img = downscale(src, 1000);
        int w = img.getWidth(), h = img.getHeight();

        double[] gray = new double[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = img.getRGB(x, y);
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                gray[y * w + x] = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
            }
        }

        double thr = otsu(gray);
        // 深色模式的截图里，深色是底不是字。先用边框判断这张图是亮底还是暗底。
        boolean darkBg = borderMedian(gray, w, h) < 0.5;
        boolean[] ink = new boolean[w * h];
        for (int i = 0; i < gray.length; i++) {
            ink[i] = darkBg ? gray[i] > thr : gray[i] < thr;
        }

        List<Comp> comps = components(ink, w, h);
        if (comps.isEmpty()) return new Result(-1, 0, null, "这张图里没找到字");

        List<List<Comp>> lines = groupLines(comps);
        List<Comp> best = pickLine(lines, h);
        if (best == null || best.size() < 2) return new Result(-1, 0, null, "没找到像步数的一行");

        best.sort(Comparator.comparingInt(c -> c.x0));

        int medH = medianHeight(best);
        StringBuilder raw = new StringBuilder();
        double confSum = 0;
        int used = 0;
        for (Comp c : best) {
            if (c.h() < medH * 0.55) continue;          // 逗号、小数点
            if (c.w() > c.h() * 1.05) continue;           // 太宽，不是数字
            int[] v = normalize(ink, w, h, c);
            Match m = classify(v);
            raw.append((char) ('0' + m.digit));
            confSum += m.score;
            used++;
        }
        if (used == 0) return new Result(-1, 0, null, "没切出数字");

        int value = raw.length() > 0 ? Integer.parseInt(raw.toString()) : -1;
        BufferedImage preview = crop(img, best, w, h);
        return new Result(value, confSum / used, preview,
                value < 0 ? "识别失败" : "认到的数字：" + value);
    }

    // =============================================================
    private static BufferedImage downscale(BufferedImage src, int maxW) {
        int w = src.getWidth(), h = src.getHeight();
        if (w <= maxW) return src;
        double s = maxW / (double) w;
        int nw = maxW, nh = Math.max(1, (int) Math.round(h * s));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    private static double borderMedian(double[] gray, int w, int h) {
        List<Double> edge = new ArrayList<>();
        for (int x = 0; x < w; x++) {
            edge.add(gray[x]);
            edge.add(gray[(h - 1) * w + x]);
        }
        for (int y = 0; y < h; y++) {
            edge.add(gray[y * w]);
            edge.add(gray[y * w + w - 1]);
        }
        edge.sort(Double::compare);
        return edge.get(edge.size() / 2);
    }

    /** Otsu：自己找阈值，浅色截图和深色截图都吃得住。 */
    private static double otsu(double[] gray) {
        int[] hist = new int[256];
        for (double v : gray) hist[(int) Math.min(255, Math.max(0, Math.round(v * 255)))]++;
        int total = gray.length;
        double sum = 0;
        for (int i = 0; i < 256; i++) sum += i * hist[i];
        double sumB = 0;
        int wB = 0;
        double best = 0, thr = 0.5;
        for (int i = 0; i < 256; i++) {
            wB += hist[i];
            if (wB == 0) continue;
            int wF = total - wB;
            if (wF == 0) break;
            sumB += i * hist[i];
            double mB = sumB / wB, mF = (sum - sumB) / wF;
            double between = (double) wB * wF * (mB - mF) * (mB - mF);
            if (between > best) {
                best = between;
                thr = i / 255.0;
            }
        }
        return thr;
    }

    private static final class Comp {
        int x0, y0, x1, y1, area;

        int w() { return x1 - x0 + 1; }

        int h() { return y1 - y0 + 1; }

        int cx() { return (x0 + x1) / 2; }

        int cy() { return (y0 + y1) / 2; }
    }

    private static List<Comp> components(boolean[] ink, int w, int h) {
        boolean[] seen = new boolean[w * h];
        List<Comp> out = new ArrayList<>();
        int[] stack = new int[w * h];
        for (int i = 0; i < ink.length; i++) {
            if (!ink[i] || seen[i]) continue;
            int sp = 0;
            stack[sp++] = i;
            seen[i] = true;
            Comp c = new Comp();
            c.x0 = c.x1 = i % w;
            c.y0 = c.y1 = i / w;
            c.area = 0;
            while (sp > 0) {
                int p = stack[--sp];
                int px = p % w, py = p / w;
                c.area++;
                if (px < c.x0) c.x0 = px;
                if (px > c.x1) c.x1 = px;
                if (py < c.y0) c.y0 = py;
                if (py > c.y1) c.y1 = py;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = px + dx, ny = py + dy;
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                        int q = ny * w + nx;
                        if (ink[q] && !seen[q]) {
                            seen[q] = true;
                            stack[sp++] = q;
                        }
                    }
                }
            }
            if (c.area >= 24) out.add(c);
        }
        return out;
    }

    private static List<List<Comp>> groupLines(List<Comp> comps) {
        List<List<Comp>> lines = new ArrayList<>();
        for (Comp c : comps) {
            List<Comp> hit = null;
            for (List<Comp> ln : lines) {
                int cy = 0;
                for (Comp m : ln) cy += m.cy();
                cy /= ln.size();
                int mh = medianHeight(ln);
                if (Math.abs(c.cy() - cy) < mh * 0.55 && c.h() <= mh * 1.6) {
                    hit = ln;
                    break;
                }
            }
            if (hit == null) {
                hit = new ArrayList<>();
                lines.add(hit);
            }
            hit.add(c);
        }
        return lines;
    }

    private static int medianHeight(List<Comp> cs) {
        int[] hs = new int[cs.size()];
        for (int i = 0; i < cs.size(); i++) hs[i] = cs.get(i).h();
        Arrays.sort(hs);
        return hs[hs.length / 2];
    }

    /** 挑"又高又长又像数字"的那一行。 */
    private static List<Comp> pickLine(List<List<Comp>> lines, int imgH) {
        List<Comp> best = null;
        double bestScore = 0;
        for (List<Comp> ln : lines) {
            if (ln.size() < 2) continue;
            int mh = medianHeight(ln);
            if (mh < imgH * 0.012) continue;
            int digits = 0;
            for (Comp c : ln) {
                double a = c.w() / (double) Math.max(1, c.h());
                if (a > 0.18 && a < 0.95 && c.h() > mh * 0.6) digits++;
            }
            if (digits < 2) continue;
            double score = mh * mh * Math.sqrt(digits);
            if (score > bestScore) {
                bestScore = score;
                best = ln;
            }
        }
        return best;
    }

    /** 字形 → 12×16 均值块，跟字体和字号无关。 */
    private static int[] normalize(boolean[] ink, int w, int h, Comp c) {
        int[] v = new int[GW * GH];
        double bw = c.w() / (double) GW, bh = c.h() / (double) GH;
        for (int gy = 0; gy < GH; gy++) {
            for (int gx = 0; gx < GW; gx++) {
                int cnt = 0, tot = 0;
                int sx = c.x0 + (int) Math.floor(gx * bw);
                int ex = c.x0 + (int) Math.ceil((gx + 1) * bw);
                int sy = c.y0 + (int) Math.floor(gy * bh);
                int ey = c.y0 + (int) Math.ceil((gy + 1) * bh);
                for (int y = sy; y < ey; y++) {
                    for (int x = sx; x < ex; x++) {
                        if (x < 0 || y < 0 || x >= w || y >= h) continue;
                        if (ink[y * w + x]) cnt++;
                        tot++;
                    }
                }
                v[gy * GW + gx] = tot == 0 ? 0 : (int) Math.round(255.0 * cnt / tot);
            }
        }
        return v;
    }

    private record Match(int digit, double score) {}

    private static final List<int[]> TEMPLATES = new ArrayList<>();
    private static final List<Integer> T_DIGIT = new ArrayList<>();

    private static void ensureTemplates() {
        if (!TEMPLATES.isEmpty()) return;
        String[] fams = {"Helvetica", "Helvetica Neue", "Arial", "PingFang SC", "SansSerif"};
        for (String fam : fams) {
            for (int style : new int[]{Font.PLAIN, Font.BOLD}) {
                for (int size : new int[]{48, 72}) {
                    Font f = new Font(fam, style, size);
                    if (!f.getFamily().equalsIgnoreCase(fam) && !fam.equals("SansSerif")) continue;
                    for (int d = 0; d <= 9; d++) {
                        int[] t = renderTemplate(String.valueOf(d), f);
                        if (t != null) {
                            TEMPLATES.add(t);
                            T_DIGIT.add(d);
                        }
                    }
                }
            }
        }
    }

    private static int[] renderTemplate(String s, Font f) {
        BufferedImage img = new BufferedImage(120, 120, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 120, 120);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(f);
        g.setColor(Color.BLACK);
        g.drawString(s, 30, 90);
        g.dispose();

        int x0 = 999, y0 = 999, x1 = -1, y1 = -1;
        boolean[] ink = new boolean[120 * 120];
        for (int y = 0; y < 120; y++) {
            for (int x = 0; x < 120; x++) {
                if ((img.getRGB(x, y) & 0xFF) < 128) {
                    ink[y * 120 + x] = true;
                    x0 = Math.min(x0, x);
                    y0 = Math.min(y0, y);
                    x1 = Math.max(x1, x);
                    y1 = Math.max(y1, y);
                }
            }
        }
        if (x1 < 0) return null;
        Comp c = new Comp();
        c.x0 = x0;
        c.y0 = y0;
        c.x1 = x1;
        c.y1 = y1;
        return normalize(ink, 120, 120, c);
    }

    private static Match classify(int[] v) {
        ensureTemplates();
        int bestDigit = -1;
        double best = -1;
        for (int i = 0; i < TEMPLATES.size(); i++) {
            int[] t = TEMPLATES.get(i);
            int diff = 0;
            for (int k = 0; k < v.length; k++) diff += Math.abs(v[k] - t[k]);
            double score = 1 - diff / (255.0 * v.length);
            if (score > best) {
                best = score;
                bestDigit = T_DIGIT.get(i);
            }
        }
        return new Match(bestDigit, best);
    }

    private static BufferedImage crop(BufferedImage img, List<Comp> line, int w, int h) {
        int x0 = 99999, y0 = 99999, x1 = -1, y1 = -1;
        for (Comp c : line) {
            x0 = Math.min(x0, c.x0);
            y0 = Math.min(y0, c.y0);
            x1 = Math.max(x1, c.x1);
            y1 = Math.max(y1, c.y1);
        }
        int pad = 8;
        x0 = Math.max(0, x0 - pad);
        y0 = Math.max(0, y0 - pad);
        x1 = Math.min(w - 1, x1 + pad);
        y1 = Math.min(h - 1, y1 + pad);
        BufferedImage sub = img.getSubimage(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0));
        BufferedImage out = new BufferedImage(sub.getWidth(), sub.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(sub, 0, 0, null);
        g.dispose();
        return out;
    }
}
