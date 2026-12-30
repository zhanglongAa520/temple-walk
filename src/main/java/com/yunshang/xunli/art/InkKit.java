package com.yunshang.xunli.art;

import java.awt.*;
import java.awt.geom.*;
import java.util.Random;

/**
 * 水墨构件库。全部坐标系固定为 600 × 400，由调用方缩放到目标尺寸。
 *
 * <p>约定：地面线 {@link #GROUND} = 332，建筑一律以 baseY 为落地点。
 */
public final class InkKit {

    private InkKit() {}

    public static final int W = 600;
    public static final int H = 400;
    public static final double GROUND = 332;

    public static final Color INK = new Color(0x1E1B17);
    public static final Color ZHU = new Color(0xA8382C);
    public static final Color JIN = new Color(0xA98B52);
    public static final Color PAPER = new Color(0xF4EFE4);
    public static final Color TILE = new Color(0x3A3733);
    public static final Color ROOF_DARK = new Color(0x2E2B26);
    public static final Color WALL_WARM = new Color(0xD9CDB6);
    public static final Color BRONZE = new Color(0xB08D57);
    public static final Color YELLOW_WALL = new Color(0xD8B26A);

    private static Path2D.Double tri(double x1, double y1, double x2, double y2, double x3, double y3) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(x1, y1);
        p.lineTo(x2, y2);
        p.lineTo(x3, y3);
        p.closePath();
        return p;
    }

    public static Color a(Color c, double alpha) {
        int al = (int) Math.round(Math.max(0, Math.min(1, alpha)) * 255);
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), al);
    }

    // =========================================================
    // 背景
    // =========================================================

    public static void sky(Graphics2D g, Pal p) {
        g.setPaint(new GradientPaint(0, 0, p.skyTop(), 0, H, p.skyBot()));
        g.fillRect(0, 0, W, H);
        // 天光
        g.setPaint(new RadialGradientPaint(
                new Point2D.Double(W * 0.62, H * 0.16), 165,
                new float[]{0f, 1f},
                new Color[]{a(Color.WHITE, 0.26), a(Color.WHITE, 0.0)}));
        g.fillRect(0, 0, W, H);
    }

    public static void sun(Graphics2D g, double x, double y, double r, Color c) {
        g.setColor(a(c, 0.55));
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
        g.setColor(a(c, 0.16));
        g.fill(new Ellipse2D.Double(x - r * 1.55, y - r * 1.55, r * 3.1, r * 3.1));
    }

    /** 一层山。n 越大越碎，amp 越大越高。 */
    public static void ridge(Graphics2D g, double baseY, double amp, double fillTo, Color c, double alpha,
                             long seed, int n) {
        Random r = new Random(seed);
        Path2D.Double p = new Path2D.Double();
        p.moveTo(-40, baseY);
        double step = (W + 80.0) / n;
        double y0 = baseY - amp * (0.45 + 0.45 * r.nextDouble());
        p.lineTo(-40, y0);
        for (int i = 1; i <= n; i++) {
            double x = -40 + step * i;
            double peak = baseY - amp * (0.35 + 0.65 * r.nextDouble());
            p.lineTo(x - step * 0.5, peak);
            p.lineTo(x, baseY - amp * 0.08 * r.nextDouble());
        }
        p.lineTo(W + 40, baseY - amp * 0.2);
        p.lineTo(W + 40, fillTo);
        p.lineTo(-40, fillTo);
        p.closePath();
        g.setColor(a(c, alpha));
        g.fill(p);
    }

    public static void mistBand(Graphics2D g, double y, double h, double alpha) {
        g.setColor(a(PAPER, alpha));
        g.fill(new RoundRectangle2D.Double(-20, y, W + 40, h, h, h));
    }

    /** 崖壁：右侧一整块岩石，左缘是折线。 */
    public static void cliff(Graphics2D g, Pal p) {
        double[][] edge = {
                {0.52, -0.06}, {0.56, 0.13}, {0.44, 0.29}, {0.49, 0.46},
                {0.41, 0.62}, {0.47, 0.77}, {0.39, 0.91}, {0.37, 1.04}
        };

        // 远侧岩层：偏暗，制造厚度
        Path2D.Double back = new Path2D.Double();
        back.moveTo(W * (edge[0][0] + 0.13), H * edge[0][1]);
        for (int i = 1; i < edge.length; i++) back.lineTo(W * (edge[i][0] + 0.13), H * edge[i][1]);
        back.lineTo(W + 10, H + 10);
        back.lineTo(W + 10, -10);
        back.closePath();
        g.setColor(a(p.near(), 0.46));
        g.fill(back);

        // 主岩体
        Path2D.Double front = new Path2D.Double();
        front.moveTo(W * edge[0][0], H * edge[0][1]);
        for (int i = 1; i < edge.length; i++) front.lineTo(W * edge[i][0], H * edge[i][1]);
        front.lineTo(W + 10, H + 10);
        front.lineTo(W + 10, -10);
        front.closePath();
        g.setPaint(new LinearGradientPaint(
                new Point2D.Double(W * 0.45, 0), new Point2D.Double(W, H),
                new float[]{0f, 0.5f, 1f},
                new Color[]{a(p.near(), 0.34), a(p.near(), 0.60), a(p.near(), 0.80)}));
        g.fill(front);

        // 竖向裂纹
        Random r = new Random(17);
        g.setStroke(new BasicStroke(1.1f));
        for (int i = 0; i < 12; i++) {
            double y = 20 + r.nextDouble() * (H - 40);
            double x1 = W * (0.44 + r.nextDouble() * 0.14);
            double len = 40 + r.nextDouble() * 120;
            g.setColor(a(INK, 0.06 + r.nextDouble() * 0.07));
            g.draw(new Line2D.Double(x1, y, Math.min(W, x1 + len), y + (r.nextDouble() - 0.5) * 22));
        }
        // 岩层线
        for (int i = 0; i < 7; i++) {
            double y = 60 + i * 46 + r.nextDouble() * 12;
            g.setColor(a(PAPER, 0.14));
            g.draw(new Line2D.Double(W * 0.46, y, W, y + (r.nextDouble() - 0.5) * 8));
        }
        // 边缘受光
        g.setStroke(new BasicStroke(1.8f));
        g.setColor(a(PAPER, 0.42));
        Path2D.Double rim = new Path2D.Double();
        rim.moveTo(W * edge[0][0], H * edge[0][1]);
        for (int i = 1; i < edge.length; i++) rim.lineTo(W * edge[i][0], H * edge[i][1]);
        g.draw(rim);
        // 底部压暗
        g.setPaint(new GradientPaint(0, (float) (H - 90), a(INK, 0.0), 0, H, a(INK, 0.20)));
        g.fill(new Rectangle2D.Double(0, H - 90, W, 90));
    }

    public static void sea(Graphics2D g, double horizon, Pal p) {
        int hy = (int) horizon;
        g.setColor(a(new Color(0x8FA8AA), 0.30));
        g.fillRect(0, hy, W, H - hy);
        g.setStroke(new BasicStroke(1f));
        Random r = new Random(3);
        for (int i = 0; i < 26; i++) {
            double y = hy + 6 + Math.pow(i / 26.0, 1.5) * (H - hy);
            double x = r.nextDouble() * W * 0.85;
            double len = 20 + r.nextDouble() * 80 * (y - hy) / 80;
            g.setColor(a(new Color(0x5C7A78), 0.05 + 0.18 * (y - hy) / (H - hy)));
            g.draw(new Line2D.Double(x, y, x + len, y));
        }
        // 远岛
        Path2D.Double isle = new Path2D.Double();
        isle.moveTo(W * 0.14, hy + 1);
        isle.lineTo(W * 0.20, hy - 16);
        isle.lineTo(W * 0.26, hy - 6);
        isle.lineTo(W * 0.31, hy - 20);
        isle.lineTo(W * 0.36, hy + 1);
        isle.closePath();
        g.setColor(a(p.far(), 0.38));
        g.fill(isle);
    }

    public static void river(Graphics2D g, double y, Pal p) {
        g.setColor(a(new Color(0x93A6A8), 0.26));
        g.fillRect(0, (int) y, W, (int) (H - y));
        g.setStroke(new BasicStroke(1f));
        Random r = new Random(11);
        for (int i = 0; i < 16; i++) {
            double ly = y + 8 + r.nextDouble() * (H - y);
            double x = r.nextDouble() * W;
            g.setColor(a(new Color(0x4F6A68), 0.16));
            g.draw(new Line2D.Double(x, ly, x + 40 + r.nextDouble() * 90, ly));
        }
    }

    /** 稻田：近大远小的横条。 */
    public static void field(Graphics2D g, double horizon, Pal p) {
        g.setColor(a(new Color(0xC9B36A), 0.22));
        g.fillRect(0, (int) horizon, W, H - (int) horizon);
        g.setStroke(new BasicStroke(1f));
        for (int i = 0; i < 14; i++) {
            double t = i / 14.0;
            double y = horizon + Math.pow(t, 1.8) * (H - horizon);
            g.setColor(a(new Color(0x8A7A45), 0.10 + 0.16 * t));
            g.draw(new Line2D.Double(0, y, W, y));
        }
        // 田埂
        for (int i = 0; i < 5; i++) {
            double xb = W * (0.1 + i * 0.22);
            g.setColor(a(new Color(0x8A7A45), 0.10));
            g.draw(new Line2D.Double(W / 2 + (xb - W / 2) * 0.25, horizon, xb, H));
        }
    }

    /** 城市天际线 + 城墙。 */
    public static void skyline(Graphics2D g, double horizon, Pal p) {
        Random r = new Random(23);
        double x = -10;
        while (x < W + 10) {
            double w = 26 + r.nextDouble() * 46;
            double h = 20 + r.nextDouble() * 70;
            g.setColor(a(p.far(), 0.24));
            g.fill(new Rectangle2D.Double(x, horizon - h, w, h + 10));
            // 窗
            g.setColor(a(PAPER, 0.5));
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) {
                    if (r.nextBoolean()) continue;
                    g.fill(new Rectangle2D.Double(x + 6 + i * (w / 3.4), horizon - h + 8 + j * 14, 5, 7));
                }
            }
            x += w + 6 + r.nextDouble() * 14;
        }
    }

    /** 城墙带。 */
    public static void cityWall(Graphics2D g, double y, double h, Color c) {
        g.setColor(a(c, 0.55));
        g.fill(new Rectangle2D.Double(-10, y, W + 20, h));
        g.setColor(a(PAPER, 0.55));
        for (double x = 0; x < W; x += 26) {
            g.fill(new Rectangle2D.Double(x, y - 7, 14, 8));
        }
        g.setColor(a(INK, 0.12));
        g.fill(new Rectangle2D.Double(-10, y + h - 3, W + 20, 3));
    }

    public static void ground(Graphics2D g, double y, Pal p, double alpha) {
        Path2D.Double d = new Path2D.Double();
        d.moveTo(-30, H + 30);
        d.lineTo(-30, y + 16);
        d.quadTo(W * 0.20, y - 8, W * 0.44, y + 6);
        d.quadTo(W * 0.70, y + 20, W + 30, y - 6);
        d.lineTo(W + 30, H + 30);
        d.closePath();
        g.setPaint(new GradientPaint(0, (float) y, a(p.near(), alpha * 0.55),
                0, H, a(p.near(), Math.min(1, alpha * 1.5))));
        g.fill(d);

        // 坡顶亮边
        g.setColor(a(PAPER, 0.30));
        g.setStroke(new BasicStroke(1.4f));
        Path2D.Double edge = new Path2D.Double();
        edge.moveTo(-30, y + 16);
        edge.quadTo(W * 0.20, y - 8, W * 0.44, y + 6);
        edge.quadTo(W * 0.70, y + 20, W + 30, y - 6);
        g.draw(edge);

        // 前景笔触
        Random r = new Random(91);
        g.setStroke(new BasicStroke(1.2f));
        for (int i = 0; i < 14; i++) {
            double yy = y + 18 + Math.pow(r.nextDouble(), 0.8) * (H - y - 10);
            double x = r.nextDouble() * W;
            g.setColor(a(INK, 0.04 + r.nextDouble() * 0.05));
            g.draw(new Line2D.Double(x, yy, x + 40 + r.nextDouble() * 110, yy + (r.nextDouble() - 0.5) * 3));
        }
    }
    // =========================================================
    // 屋顶 / 建筑
    // =========================================================

    /** 一条中国式屋顶。y 是檐口线，向上抬 rise。 */
    public static void roof(Graphics2D g, double cx, double y, double w, double rise, Color col) {
        double half = w / 2;
        Path2D.Double p = new Path2D.Double();
        p.moveTo(cx - half, y - rise * 0.10);
        p.quadTo(cx - half * 0.74, y - rise * 0.34, cx - half * 0.56, y - rise * 0.76);
        p.lineTo(cx - half * 0.44, y - rise);
        p.lineTo(cx + half * 0.44, y - rise);
        p.lineTo(cx + half * 0.56, y - rise * 0.76);
        p.quadTo(cx + half * 0.74, y - rise * 0.34, cx + half, y - rise * 0.10);
        p.closePath();
        g.setColor(col);
        g.fill(p);

        // 正脊
        g.setColor(a(INK, 0.55));
        g.fill(new Rectangle2D.Double(cx - half * 0.44, y - rise - 2.4, w * 0.44, 2.6));
        // 鸱吻
        g.fill(tri(cx - half * 0.46, y - rise - 2.4, cx - half * 0.40, y - rise - 9, cx - half * 0.36, y - rise - 2.4));
        g.fill(tri(cx + half * 0.46, y - rise - 2.4, cx + half * 0.40, y - rise - 9, cx + half * 0.36, y - rise - 2.4));
    }

    /** 檐（塔用，扁而翘）。 */
    public static void eave(Graphics2D g, double cx, double y, double w, double rise, Color col) {
        double half = w * 0.5;
        Path2D.Double p = new Path2D.Double();
        p.moveTo(cx - half, y + rise * 0.18);
        p.quadTo(cx - half * 0.58, y - rise * 0.30, cx, y - rise);
        p.quadTo(cx + half * 0.58, y - rise * 0.30, cx + half, y + rise * 0.18);
        p.closePath();
        g.setColor(col);
        g.fill(p);
    }

    /** 台基。 */
    private static void podium(Graphics2D g, double cx, double baseY, double w) {
        g.setColor(a(INK, 0.07));
        g.fill(new Rectangle2D.Double(cx - w * 0.74, baseY + 15, w * 1.48, 5));
        g.setColor(a(PAPER, 0.94));
        g.fill(new Rectangle2D.Double(cx - w * 0.71, baseY, w * 1.42, 13));
        g.setColor(a(INK, 0.18));
        g.fill(new Rectangle2D.Double(cx - w * 0.71, baseY + 13, w * 1.42, 3));
        g.setColor(a(INK, 0.22));
        for (double x = cx - w * 0.69; x < cx + w * 0.69; x += 10) {
            g.fill(new Rectangle2D.Double(x, baseY - 7, 1.7, 7));
        }
        g.setColor(a(INK, 0.18));
        g.fill(new Rectangle2D.Double(cx - w * 0.71, baseY - 1.5, w * 1.42, 1.5));
    }

    /**
     * 一座殿。
     *
     * @param tiers 1 = 单檐，2 = 重檐
     */
    public static void hall(Graphics2D g, double cx, double baseY, double w, double h,
                            Color wall, Color roofCol, int tiers) {
        podium(g, cx, baseY, w);
        double bh = tiers >= 2 ? h * 0.70 : h * 0.78;
        double bw = w * 0.80;

        // 墙身
        g.setColor(wall);
        g.fill(new Rectangle2D.Double(cx - bw / 2, baseY - bh, bw, bh));
        // 门窗
        g.setColor(a(INK, 0.52));
        g.fill(new Rectangle2D.Double(cx - bw * 0.13, baseY - bh * 0.76, bw * 0.26, bh * 0.76));
        g.setColor(a(INK, 0.26));
        for (int i = 0; i < 2; i++) {
            g.fill(new Rectangle2D.Double(cx - bw * 0.40 + i * bw * 0.09, baseY - bh * 0.60, bw * 0.06, bh * 0.24));
            g.fill(new Rectangle2D.Double(cx + bw * 0.34 - i * bw * 0.09, baseY - bh * 0.60, bw * 0.06, bh * 0.24));
        }
        // 檐下阴
        g.setColor(a(INK, 0.17));
        g.fill(new Rectangle2D.Double(cx - bw / 2, baseY - bh, bw, 5));

        if (tiers >= 2) {
            roof(g, cx, baseY - bh * 0.40, w * 1.38, h * 0.20, roofCol);
            roof(g, cx, baseY - bh, w * 1.16, h * 0.58, roofCol);
        } else {
            roof(g, cx, baseY - bh, w * 1.28, h * 0.62, roofCol);
        }
    }

    /** 黄瓦重檐大殿（雍和宫）。 */
    public static void hallRoyal(Graphics2D g, double cx, double baseY, double w, double h) {
        hall(g, cx, baseY, w, h, new Color(0x8E3A2E), new Color(0xC79A45), 2);
        // 汉白玉高台
        g.setColor(a(PAPER, 0.85));
        g.fill(new Rectangle2D.Double(cx - w * 0.72, baseY + 14, w * 1.44, 10));
        g.setColor(a(INK, 0.12));
        g.fill(new Rectangle2D.Double(cx - w * 0.72, baseY + 24, w * 1.44, 2.5));
    }

    /** 十字歇山（隆兴寺摩尼殿）。 */
    public static void hallCross(Graphics2D g, double cx, double baseY, double w, double h) {
        podium(g, cx, baseY, w);
        // 后面的横殿
        g.setColor(new Color(0xCBBFA6));
        g.fill(new Rectangle2D.Double(cx - w * 0.62, baseY - h * 0.72, w * 1.24, h * 0.72));
        roof(g, cx, baseY - h * 0.72, w * 1.30, h * 0.34, ROOF_DARK);
        // 前面的殿
        hall(g, cx, baseY, w * 0.80, h * 0.92, new Color(0xD5C9AE), ROOF_DARK, 1);
        // 十字脊
        roof(g, cx, baseY - h * 0.98, w * 0.34, h * 0.26, ROOF_DARK);
    }

    /** 八角攒尖（相国寺八角琉璃殿）。 */
    public static void hallOctagon(Graphics2D g, double cx, double baseY, double w, double h) {
        podium(g, cx, baseY, w);
        // 八角身
        double r = w * 0.42;
        Path2D.Double body = new Path2D.Double();
        for (int i = 0; i < 8; i++) {
            double ang = Math.PI / 8 + i * Math.PI / 4;
            double x = cx + Math.cos(ang) * r;
            double y = baseY - h * 0.45 + Math.sin(ang) * r * 0.30;
            if (i == 0) body.moveTo(x, y); else body.lineTo(x, y);
        }
        body.lineTo(cx + r, baseY);
        body.lineTo(cx - r, baseY);
        body.closePath();
        g.setColor(new Color(0xCFC0A2));
        g.fill(body);
        // 琉璃顶：八角锥
        Path2D.Double cone = new Path2D.Double();
        for (int i = 0; i < 8; i++) {
            double ang = Math.PI / 8 + i * Math.PI / 4;
            double x = cx + Math.cos(ang) * r * 1.28;
            double y = baseY - h * 0.45 + Math.sin(ang) * r * 0.38;
            if (i == 0) cone.moveTo(x, y); else cone.lineTo(x, y);
        }
        cone.closePath();
        g.setColor(new Color(0x4A5B4E));
        g.fill(cone);
        g.setColor(new Color(0x566B5B));
        g.fill(tri(cx, baseY - h * 0.45 - r * 0.38 - h * 0.55,
                cx + r * 0.55, baseY - h * 0.45,
                cx - r * 0.55, baseY - h * 0.45));
        // 宝顶
        g.setColor(a(JIN, 0.95));
        g.fill(new Ellipse2D.Double(cx - 5, baseY - h * 0.45 - r * 0.38 - h * 0.55 - 10, 10, 10));
    }

    /** 黄墙山门（法喜寺）。 */
    public static void hallWall(Graphics2D g, double cx, double baseY, double w, double h) {
        // 后面的殿
        hall(g, cx, baseY - 26, w * 0.72, h * 0.62, new Color(0xC9BBA0), ROOF_DARK, 1);
        // 黄墙
        double wy = baseY - h * 0.52;
        g.setColor(new Color(0xD9AE63));
        g.fill(new Rectangle2D.Double(cx - w * 0.78, wy, w * 1.56, baseY - wy));
        // 墙顶瓦
        g.setColor(ROOF_DARK);
        g.fill(new Rectangle2D.Double(cx - w * 0.82, wy - 7, w * 1.64, 8));
        // 门洞
        Path2D.Double door = new Path2D.Double();
        door.moveTo(cx - w * 0.14, baseY);
        door.lineTo(cx - w * 0.14, wy + 26);
        door.quadTo(cx, wy + 8, cx + w * 0.14, wy + 26);
        door.lineTo(cx + w * 0.14, baseY);
        door.closePath();
        g.setColor(a(INK, 0.62));
        g.fill(door);
    }

    /** 二层楼阁 + 大斗拱（独乐寺 / 悬空寺）。 */
    public static void timberGate(Graphics2D g, double cx, double baseY, double w, double h,
                                  Color wall, Color roofCol, boolean onCliff) {
        if (!onCliff) podium(g, cx, baseY, w * 0.8);
        // 下层
        g.setColor(wall);
        g.fill(new Rectangle2D.Double(cx - w * 0.40, baseY - h * 0.46, w * 0.80, h * 0.46));
        // 大斗拱：一排阶梯小块
        g.setColor(a(INK, 0.62));
        for (double x = cx - w * 0.40; x < cx + w * 0.40; x += 11) {
            g.fill(new Rectangle2D.Double(x, baseY - h * 0.46 - 7, 6, 7));
            g.fill(new Rectangle2D.Double(x - 3, baseY - h * 0.46 - 11, 12, 4));
        }
        roof(g, cx, baseY - h * 0.46, w * 1.04, h * 0.20, roofCol);
        // 上层
        g.setColor(a(wall, 1.0));
        g.fill(new Rectangle2D.Double(cx - w * 0.30, baseY - h * 0.90, w * 0.60, h * 0.44));
        // 平坐栏杆
        g.setColor(a(INK, 0.45));
        g.fill(new Rectangle2D.Double(cx - w * 0.34, baseY - h * 0.48, w * 0.68, 2));
        for (double x = cx - w * 0.32; x < cx + w * 0.32; x += 8) {
            g.fill(new Rectangle2D.Double(x, baseY - h * 0.52, 1.5, 5));
        }
        roof(g, cx, baseY - h * 0.90, w * 0.86, h * 0.30, roofCol);

        if (onCliff) {
            // 细木柱
            g.setBackground(new Color(0, 0, 0, 0));
            g.setColor(a(INK, 0.55));
            for (double x = cx - w * 0.38; x < cx + w * 0.38; x += 14) {
                g.setStroke(new BasicStroke(1.4f));
                g.draw(new Line2D.Double(x, baseY, x, baseY + 40));
            }
        }
    }

    /** 铜殿（显通寺）。 */
    public static void bronzeHall(Graphics2D g, double cx, double baseY, double w, double h) {
        podium(g, cx, baseY, w);
        LinearGradientPaint gp = new LinearGradientPaint(
                new Point2D.Double(cx - w * 0.4, 0), new Point2D.Double(cx + w * 0.4, 0),
                new float[]{0f, 0.45f, 1f},
                new Color[]{a(BRONZE, 0.95), a(new Color(0xE3C483), 0.98), a(BRONZE, 0.9)});
        g.setPaint(gp);
        g.fill(new Rectangle2D.Double(cx - w * 0.34, baseY - h, w * 0.68, h));
        roof(g, cx, baseY - h, w * 0.86, h * 0.42, a(new Color(0xC9A45C), 1));
        // 宝珠
        g.setColor(a(new Color(0xE8CC8C), 1));
        g.fill(new Ellipse2D.Double(cx - 5, baseY - h - h * 0.42 - 13, 10, 10));
        g.setColor(a(INK, 0.25));
        g.fill(new Rectangle2D.Double(cx - 1.5, baseY - h - h * 0.42 - 4, 3, 5));
    }

    /** 藏式白墙金顶（大召寺 / 大昭寺）。 */
    public static void goldenHall(Graphics2D g, double cx, double baseY, double w, double h) {
        podium(g, cx, baseY, w);
        g.setColor(new Color(0xE6DECD));
        g.fill(new Rectangle2D.Double(cx - w * 0.46, baseY - h, w * 0.92, h));
        // 藏式梯形窗
        g.setColor(a(INK, 0.55));
        for (int i = -1; i <= 1; i++) {
            double x = cx + i * w * 0.26;
            Path2D.Double win = new Path2D.Double();
            win.moveTo(x - 12, baseY - h * 0.28);
            win.lineTo(x - 9, baseY - h * 0.62);
            win.lineTo(x + 9, baseY - h * 0.62);
            win.lineTo(x + 12, baseY - h * 0.28);
            win.closePath();
            g.fill(win);
        }
        // 金顶
        LinearGradientPaint gp = new LinearGradientPaint(
                new Point2D.Double(cx - w * 0.5, 0), new Point2D.Double(cx + w * 0.5, 0),
                new float[]{0f, 0.4f, 1f},
                new Color[]{a(new Color(0xB8892F), 1), a(new Color(0xEBC878), 1), a(new Color(0xB8892F), 1)});
        g.setPaint(gp);
        Path2D.Double gold = new Path2D.Double();
        gold.moveTo(cx - w * 0.62, baseY - h);
        gold.lineTo(cx - w * 0.46, baseY - h - h * 0.30);
        gold.lineTo(cx + w * 0.46, baseY - h - h * 0.30);
        gold.lineTo(cx + w * 0.62, baseY - h);
        gold.closePath();
        g.fill(gold);
        // 金顶上的宝瓶
        g.setColor(a(new Color(0xEBC878), 1));
        g.fill(new Ellipse2D.Double(cx - 6, baseY - h - h * 0.30 - 14, 12, 12));
        // 幡
        g.setColor(a(new Color(0xB8432F), 0.55));
        for (int i = -1; i <= 1; i++) {
            double x = cx + i * w * 0.22;
            g.fill(new Rectangle2D.Double(x, baseY - h + 6, 3, h * 0.42));
        }
    }

    // =========================================================
    // 塔 / 塔林
    // =========================================================

    /**
     * 通用楼阁式塔。
     *
     * @param tiers 层数
     * @param wBase 底层宽
     * @param tierH 层高
     * @param shrink 收分系数（0~0.5）
     */
    public static void pagoda(Graphics2D g, double cx, double baseY, int tiers,
                              double wBase, double tierH, double shrink, Color body, Color roofCol) {
        podium(g, cx, baseY, wBase * 0.9);
        double y = baseY;
        for (int i = 0; i < tiers; i++) {
            double w = wBase * (1 - shrink * i / Math.max(1.0, tiers - 1));
            g.setColor(body);
            g.fill(new Rectangle2D.Double(cx - w * 0.30, y - tierH, w * 0.60, tierH));
            g.setColor(a(INK, 0.35));
            g.fill(new Rectangle2D.Double(cx - w * 0.30, y - tierH, w * 0.60, 1.6));
            g.setColor(roofCol);
            eave(g, cx, y - tierH + 1, w * 1.24, tierH * 0.42, roofCol);
            y -= tierH;
        }
        // 刹
        double top = y;
        g.setColor(a(INK, 0.75));
        g.fill(new Rectangle2D.Double(cx - 1.6, top - 20, 3.2, 20));
        for (int i = 0; i < 4; i++) {
            g.fill(new Rectangle2D.Double(cx - 6 + i * 0.6, top - 18 + i * 4, 12 - i * 1.2, 1.8));
        }
        g.fill(new Ellipse2D.Double(cx - 3.4, top - 26, 6.8, 6.8));
    }

    /** 单座小塔（塔林用）。 */
    private static void smallStupa(Graphics2D g, double cx, double by, double w, double h, Color c) {
        g.setColor(c);
        g.fill(new Rectangle2D.Double(cx - w * 0.5, by - h * 0.10, w, h * 0.10));
        Path2D.Double body = new Path2D.Double();
        body.moveTo(cx - w * 0.36, by - h * 0.10);
        body.lineTo(cx - w * 0.26, by - h * 0.62);
        body.lineTo(cx + w * 0.26, by - h * 0.62);
        body.lineTo(cx + w * 0.36, by - h * 0.10);
        body.closePath();
        g.fill(body);
        g.fill(new Ellipse2D.Double(cx - w * 0.30, by - h * 0.72, w * 0.60, h * 0.16));
        g.fill(new Rectangle2D.Double(cx - w * 0.05, by - h * 0.86, w * 0.10, h * 0.16));
        g.fill(new Ellipse2D.Double(cx - w * 0.08, by - h * 0.94, w * 0.16, h * 0.10));
    }

    /** 塔林（少林寺）。 */
    public static void stupaForest(Graphics2D g, double cx, double baseY) {
        Random r = new Random(41);
        double[] order = {-150, -96, -46, 8, 62, 118, 168};
        for (double dx : order) {
            double h = 54 + r.nextDouble() * 54;
            double w = 36 + r.nextDouble() * 20;
            smallStupa(g, cx + dx, baseY + r.nextDouble() * 14, w, h, a(new Color(0x6E6A61), 0.88));
        }
    }

    /** 藏式白塔。 */
    public static void stupaWhite(Graphics2D g, double cx, double baseY, double s) {
        Color white = new Color(0xE9E4D8);
        g.setColor(white);
        g.fill(new Rectangle2D.Double(cx - 54 * s, baseY - 12 * s, 108 * s, 12 * s));
        g.fill(new Rectangle2D.Double(cx - 46 * s, baseY - 26 * s, 92 * s, 15 * s));
        g.fill(new Rectangle2D.Double(cx - 38 * s, baseY - 40 * s, 76 * s, 15 * s));
        // 瓶身
        Path2D.Double body = new Path2D.Double();
        body.moveTo(cx - 32 * s, baseY - 40 * s);
        body.curveTo(cx - 34 * s, baseY - 78 * s, cx - 22 * s, baseY - 96 * s, cx, baseY - 96 * s);
        body.curveTo(cx + 22 * s, baseY - 96 * s, cx + 34 * s, baseY - 78 * s, cx + 32 * s, baseY - 40 * s);
        body.closePath();
        g.fill(body);
        g.setColor(a(INK, 0.10));
        g.fill(new Rectangle2D.Double(cx - 32 * s, baseY - 44 * s, 64 * s, 4 * s));
        // 颈
        g.setColor(white);
        g.fill(new Rectangle2D.Double(cx - 8 * s, baseY - 108 * s, 16 * s, 14 * s));
        // 相轮
        g.setColor(a(new Color(0xC9A45C), 0.95));
        for (int i = 0; i < 9; i++) {
            double w = (18 - i * 1.4) * s;
            g.fill(new Rectangle2D.Double(cx - w / 2, baseY - 110 * s - i * 4.2 * s, w, 2.4 * s));
        }
        // 宝盖 + 宝珠
        g.fill(new Ellipse2D.Double(cx - 13 * s, baseY - 152 * s, 26 * s, 8 * s));
        g.fill(new Ellipse2D.Double(cx - 4.5 * s, baseY - 162 * s, 9 * s, 9 * s));
    }

    /** 铁塔（光孝寺），瘦而密。 */
    public static void ironStupa(Graphics2D g, double cx, double baseY) {
        pagoda(g, cx, baseY, 8, 54, 17, 0.30, new Color(0x4A4740), new Color(0x3A3733));
    }

    /** 坐佛（雪窦寺露天弥勒）。 */
    public static void buddha(Graphics2D g, double cx, double baseY, double s) {
        // 背光
        g.setColor(a(JIN, 0.16));
        g.fill(new Ellipse2D.Double(cx - 92 * s, baseY - 190 * s, 184 * s, 184 * s));
        g.setColor(a(JIN, 0.10));
        g.fill(new Ellipse2D.Double(cx - 118 * s, baseY - 216 * s, 236 * s, 236 * s));

        Color body = a(new Color(0x8C8375), 0.92);
        // 莲座
        g.setColor(a(new Color(0xB9AE96), 0.95));
        g.fill(new Ellipse2D.Double(cx - 74 * s, baseY - 24 * s, 148 * s, 30 * s));
        g.setColor(a(new Color(0xA2967E), 0.9));
        for (int i = -3; i <= 3; i++) {
            g.fill(new Ellipse2D.Double(cx + i * 21 * s - 9 * s, baseY - 20 * s, 18 * s, 14 * s));
        }
        // 身
        Path2D.Double b = new Path2D.Double();
        b.moveTo(cx - 52 * s, baseY - 20 * s);
        b.curveTo(cx - 58 * s, baseY - 82 * s, cx - 44 * s, baseY - 104 * s, cx, baseY - 106 * s);
        b.curveTo(cx + 44 * s, baseY - 104 * s, cx + 58 * s, baseY - 82 * s, cx + 52 * s, baseY - 20 * s);
        b.closePath();
        g.setColor(body);
        g.fill(b);
        // 头
        g.fill(new Ellipse2D.Double(cx - 25 * s, baseY - 146 * s, 50 * s, 52 * s));
        // 肉髻
        g.fill(new Ellipse2D.Double(cx - 11 * s, baseY - 160 * s, 22 * s, 20 * s));
        // 耳
        g.fill(new Ellipse2D.Double(cx - 30 * s, baseY - 132 * s, 8 * s, 26 * s));
        g.fill(new Ellipse2D.Double(cx + 22 * s, baseY - 132 * s, 8 * s, 26 * s));
    }

    /** 双塔（开元寺东西塔）。 */
    public static void twinPagoda(Graphics2D g, double cx, double baseY, double w) {
        Color stone = new Color(0x8B8578);
        Color roof = new Color(0x6E685C);
        pagoda(g, cx - w * 0.52, baseY, 5, 46, 30, 0.26, stone, roof);
        pagoda(g, cx + w * 0.50, baseY, 5, 42, 26, 0.26, stone, roof);
    }

    /** 池中水榭（圆通寺）。 */
    public static void waterPavilion(Graphics2D g, double cx, double baseY, double w, double h) {
        // 水面
        river(g, baseY - 26, Pal.of("clear"));
        // 台
        g.setColor(a(PAPER, 0.9));
        g.fill(new Rectangle2D.Double(cx - w * 0.46, baseY - 26, w * 0.92, 8));
        // 柱
        g.setColor(a(INK, 0.55));
        for (int i = -1; i <= 1; i++) {
            g.fill(new Rectangle2D.Double(cx + i * w * 0.30 - 1.6, baseY - h * 0.62, 3.2, h * 0.36));
        }
        // 攒尖顶
        Path2D.Double r = new Path2D.Double();
        r.moveTo(cx - w * 0.52, baseY - h * 0.62);
        r.lineTo(cx, baseY - h * 1.10);
        r.lineTo(cx + w * 0.52, baseY - h * 0.62);
        r.closePath();
        g.setColor(ROOF_DARK);
        g.fill(r);
        g.setColor(a(JIN, 0.9));
        g.fill(new Ellipse2D.Double(cx - 4, baseY - h * 1.10 - 9, 8, 8));
        // 倒影
        g.setColor(a(ROOF_DARK, 0.16));
        Path2D.Double rf = new Path2D.Double();
        rf.moveTo(cx - w * 0.52, baseY - 20);
        rf.lineTo(cx, baseY + 14);
        rf.lineTo(cx + w * 0.52, baseY - 20);
        rf.closePath();
        g.fill(rf);
    }

    /** 拱桥（寒山寺枫桥）。 */
    public static void bridge(Graphics2D g, double cx, double baseY) {
        // 桥面
        Path2D.Double arc = new Path2D.Double();
        arc.moveTo(cx - 150, baseY);
        arc.quadTo(cx - 76, baseY - 62, cx, baseY - 62);
        arc.quadTo(cx + 76, baseY - 62, cx + 150, baseY);
        arc.lineTo(cx + 150, baseY + 9);
        arc.quadTo(cx + 76, baseY - 50, cx, baseY - 50);
        arc.quadTo(cx - 76, baseY - 50, cx - 150, baseY + 9);
        arc.closePath();
        g.setColor(a(new Color(0xB3A88F), 0.95));
        g.fill(arc);
        // 栏
        g.setColor(a(INK, 0.45));
        for (double t = 0.05; t < 1; t += 0.09) {
            double x = cx - 150 + t * 300;
            double y = baseY - 62 * (1 - Math.pow((x - cx) / 76.0, 2));
            g.fill(new Rectangle2D.Double(x, y - 12, 2, 12));
        }
        // 桥洞倒影
        g.setColor(a(INK, 0.08));
        g.fill(new Ellipse2D.Double(cx - 62, baseY - 6, 124, 42));
    }

    /** 钟楼（极乐寺）。 */
    public static void bellTower(Graphics2D g, double cx, double baseY, double w, double h) {
        podium(g, cx, baseY, w);
        g.setColor(a(new Color(0xA8A294), 1));
        g.fill(new Rectangle2D.Double(cx - w * 0.34, baseY - h, w * 0.68, h));
        // 门窗
        g.setColor(a(INK, 0.55));
        g.fill(new Rectangle2D.Double(cx - w * 0.10, baseY - h * 0.45, w * 0.20, h * 0.45));
        // 钟
        g.setColor(a(new Color(0x6E7A6A), 0.95));
        Path2D.Double bell = new Path2D.Double();
        bell.moveTo(cx - 15, baseY - h * 0.58);
        bell.lineTo(cx - 18, baseY - h * 0.76);
        bell.lineTo(cx + 18, baseY - h * 0.76);
        bell.lineTo(cx + 15, baseY - h * 0.58);
        bell.closePath();
        g.fill(bell);
        roof(g, cx, baseY - h, w * 0.92, h * 0.34, a(new Color(0x5E6B5C), 1));
    }

    /** 合十舍利塔（法门寺）。 */
    public static void hehe(Graphics2D g, double cx, double baseY, double w, double h) {
        // 台
        g.setColor(a(PAPER, 0.9));
        g.fill(new Rectangle2D.Double(cx - w * 0.30, baseY - 12, w * 0.60, 12));
        // 双手合十：两片弧形
        g.setColor(a(new Color(0xB6AC97), 1));
        Path2D.Double l = new Path2D.Double();
        l.moveTo(cx - 30, baseY - 12);
        l.curveTo(cx - 44, baseY - h * 0.45, cx - 30, baseY - h * 0.82, cx - 6, baseY - h);
        l.lineTo(cx - 2, baseY - h);
        l.curveTo(cx - 14, baseY - h * 0.72, cx - 16, baseY - h * 0.42, cx - 12, baseY - 12);
        l.closePath();
        g.fill(l);
        Path2D.Double r = new Path2D.Double();
        r.moveTo(cx + 30, baseY - 12);
        r.curveTo(cx + 44, baseY - h * 0.45, cx + 30, baseY - h * 0.82, cx + 6, baseY - h);
        r.lineTo(cx + 2, baseY - h);
        r.curveTo(cx + 14, baseY - h * 0.72, cx + 16, baseY - h * 0.42, cx + 12, baseY - 12);
        r.closePath();
        g.fill(r);
        // 中间的光
        g.setColor(a(JIN, 0.40));
        g.fill(new Rectangle2D.Double(cx - 3, baseY - h * 0.96, 6, h * 0.9));
    }

    // =========================================================
    // 前景
    // =========================================================

    public static void pines(Graphics2D g, double baseY, long seed, int count) {
        Random r = new Random(seed);
        for (int i = 0; i < count; i++) {
            double x = 30 + r.nextDouble() * (W - 60);
            double h = 60 + r.nextDouble() * 90;
            double s = 0.7 + r.nextDouble() * 0.6;
            double by = baseY + 20 + r.nextDouble() * 24;
            Color c = a(new Color(0x3E4A3E), 0.72 + r.nextDouble() * 0.2);
            g.setColor(c);
            g.fill(new Rectangle2D.Double(x - 2 * s, by - h * 0.34, 4 * s, h * 0.34));
            for (int k = 0; k < 3; k++) {
                double ty = by - h * (0.30 + k * 0.22);
                double tw = (34 - k * 7) * s;
                Path2D.Double p = new Path2D.Double();
                p.moveTo(x - tw, ty);
                p.lineTo(x, ty - h * 0.30);
                p.lineTo(x + tw, ty);
                p.closePath();
                g.fill(p);
            }
        }
    }

    public static void ginkgo(Graphics2D g, double cx, double baseY) {
        Random r = new Random(9);
        g.setColor(a(new Color(0x5A4A32), 0.9));
        g.fill(new Rectangle2D.Double(cx - 5, baseY - 70, 10, 70));
        g.setStroke(new BasicStroke(3f));
        g.draw(new Line2D.Double(cx, baseY - 60, cx - 26, baseY - 96));
        g.draw(new Line2D.Double(cx, baseY - 66, cx + 28, baseY - 100));
        for (int i = 0; i < 26; i++) {
            double ang = r.nextDouble() * Math.PI * 2;
            double rad = Math.sqrt(r.nextDouble()) * 58;
            double x = cx + Math.cos(ang) * rad * 1.15;
            double y = baseY - 108 + Math.sin(ang) * rad * 0.72;
            double s = 10 + r.nextDouble() * 16;
            g.setColor(a(new Color(0xD9A93F), 0.30 + r.nextDouble() * 0.35));
            g.fill(new Ellipse2D.Double(x - s / 2, y - s / 2, s, s));
        }
        // 落叶
        for (int i = 0; i < 22; i++) {
            double x = cx - 120 + r.nextDouble() * 240;
            double y = baseY + 6 + r.nextDouble() * 40;
            g.setColor(a(new Color(0xC99A38), 0.35));
            g.fill(new Ellipse2D.Double(x, y, 5, 3.4));
        }
    }

    public static void cherry(Graphics2D g, double baseY, long seed) {
        Random r = new Random(seed);
        for (int i = 0; i < 4; i++) {
            double x = 60 + r.nextDouble() * (W - 120);
            double h = 82 + r.nextDouble() * 50;
            double by = baseY + 12 + r.nextDouble() * 22;
            g.setColor(a(new Color(0x5B4A42), 0.85));
            g.fill(new Rectangle2D.Double(x - 3, by - h * 0.55, 6, h * 0.55));
            for (int k = 0; k < 14; k++) {
                double ang = r.nextDouble() * Math.PI * 2;
                double rad = Math.sqrt(r.nextDouble()) * 40;
                double px = x + Math.cos(ang) * rad;
                double py = by - h * 0.68 + Math.sin(ang) * rad * 0.6;
                g.setColor(a(new Color(0xE3A8B4), 0.34 + r.nextDouble() * 0.28));
                g.fill(new Ellipse2D.Double(px - 8, py - 7, 16, 14));
            }
        }
        // 花瓣
        for (int i = 0; i < 40; i++) {
            double x = r.nextDouble() * W;
            double y = r.nextDouble() * (H - 40);
            g.setColor(a(new Color(0xE8B4BE), 0.45 + r.nextDouble() * 0.3));
            g.fill(new Ellipse2D.Double(x, y, 4.5, 3));
        }
    }

    public static void lotus(Graphics2D g, double baseY, long seed) {
        Random r = new Random(seed);
        // 水面
        g.setColor(a(new Color(0x8FA8A0), 0.16));
        g.fill(new Rectangle2D.Double(0, baseY - 30, W, H - baseY + 30));
        for (int i = 0; i < 16; i++) {
            double x = r.nextDouble() * W;
            double y = baseY - 24 + r.nextDouble() * 70;
            double s = 16 + r.nextDouble() * 22;
            g.setColor(a(new Color(0x5F7A5E), 0.42));
            g.fill(new Ellipse2D.Double(x, y, s, s * 0.42));
        }
        for (int i = 0; i < 7; i++) {
            double x = 50 + r.nextDouble() * (W - 100);
            double y = baseY - 20 + r.nextDouble() * 56;
            double s = 7 + r.nextDouble() * 6;
            g.setColor(a(new Color(0xD98A94), 0.55));
            for (int k = 0; k < 5; k++) {
                double ang = -Math.PI / 2 + (k - 2) * 0.42;
                g.fill(new Ellipse2D.Double(
                        x + Math.cos(ang) * s * 0.6 - 3,
                        y + Math.sin(ang) * s * 0.6 - s * 0.7, 6, s * 1.4));
            }
        }
    }

    public static void water(Graphics2D g, double y, Pal p) {
        g.setColor(a(new Color(0x7E9A98), 0.14));
        g.fill(new Rectangle2D.Double(0, y, W, H - y));
        g.setStroke(new BasicStroke(1f));
        Random r = new Random(17);
        for (int i = 0; i < 20; i++) {
            double yy = y + 4 + Math.pow(r.nextDouble(), 1.6) * (H - y);
            double x = r.nextDouble() * W;
            g.setColor(a(new Color(0x4F6A68), 0.13));
            g.draw(new Line2D.Double(x, yy, x + 30 + r.nextDouble() * 70, yy));
        }
    }

    public static void rice(Graphics2D g, double baseY, long seed) {
        Random r = new Random(seed);
        g.setStroke(new BasicStroke(1.1f));
        for (int i = 0; i < 90; i++) {
            double x = r.nextDouble() * W;
            double y = baseY + 4 + Math.pow(r.nextDouble(), 0.7) * 60;
            double h = 8 + r.nextDouble() * 18;
            g.setColor(a(new Color(0x9A8B45), 0.30 + r.nextDouble() * 0.25));
            g.draw(new Line2D.Double(x, y, x + (r.nextDouble() - 0.5) * 4, y - h));
        }
    }

    public static void steps(Graphics2D g, double baseY, double cx, double topY) {
        int n = 12;
        for (int i = 0; i < n; i++) {
            double t = i / (double) n;
            double y = baseY + 30 - t * (baseY + 30 - topY);
            double w = 210 * (1 - t * 0.72);
            g.setColor(a(new Color(0xB8AE96), 0.55 + t * 0.25));
            g.fill(new Rectangle2D.Double(cx - w / 2, y, w, 5 + t * 2));
            g.setColor(a(INK, 0.06));
            g.fill(new Rectangle2D.Double(cx - w / 2, y + 5 + t * 2, w, 1.6));
        }
    }

    public static void niches(Graphics2D g, double cx, double baseY) {
        Random r = new Random(31);
        for (int row = 0; row < 5; row++) {
            for (int col = 0; col < 7; col++) {
                if (r.nextDouble() < 0.18) continue;
                double x = cx - 116 + col * 34 + (row % 2) * 10;
                double y = baseY - 130 + row * 30;
                double s = 13 + r.nextDouble() * 4;
                Path2D.Double n = new Path2D.Double();
                n.moveTo(x - s / 2, y + s);
                n.lineTo(x - s / 2, y + s * 0.35);
                n.quadTo(x, y - s * 0.45, x + s / 2, y + s * 0.35);
                n.lineTo(x + s / 2, y + s);
                n.closePath();
                g.setColor(a(INK, 0.30));
                g.fill(n);
            }
        }
    }

    public static void stones(Graphics2D g, double baseY, long seed) {
        Random r = new Random(seed);
        for (int i = 0; i < 9; i++) {
            double x = r.nextDouble() * W;
            double y = baseY + 6 + r.nextDouble() * 40;
            double w = 14 + r.nextDouble() * 34;
            double h = w * (0.32 + r.nextDouble() * 0.3);
            g.setColor(a(new Color(0x8E8878), 0.42 + r.nextDouble() * 0.22));
            g.fill(new Ellipse2D.Double(x, y, w, h));
        }
    }

    public static void snow(Graphics2D g, double baseY, long seed) {
        Random r = new Random(seed);
        g.setColor(a(Color.WHITE, 0.72));
        Path2D.Double d = new Path2D.Double();
        d.moveTo(-20, H + 20);
        d.lineTo(-20, baseY + 26);
        d.quadTo(W * 0.3, baseY + 4, W * 0.55, baseY + 16);
        d.quadTo(W * 0.8, baseY + 28, W + 20, baseY + 8);
        d.lineTo(W + 20, H + 20);
        d.closePath();
        g.fill(d);
        for (int i = 0; i < 70; i++) {
            double x = r.nextDouble() * W;
            double y = r.nextDouble() * H;
            double s = 1.2 + r.nextDouble() * 2.6;
            g.setColor(a(Color.WHITE, 0.35 + r.nextDouble() * 0.5));
            g.fill(new Ellipse2D.Double(x, y, s, s));
        }
    }

    public static void roots(Graphics2D g, double baseY) {
        Random r = new Random(53);
        // 水
        g.setColor(a(new Color(0x7E9A98), 0.16));
        g.fill(new Rectangle2D.Double(0, baseY, W, H - baseY));
        for (int i = 0; i < 3; i++) {
            double x = 90 + r.nextDouble() * (W - 180);
            double h = 70 + r.nextDouble() * 60;
            g.setColor(a(new Color(0x5B4A3A), 0.75));
            g.fill(new Rectangle2D.Double(x - 3.5, baseY - h, 7, h));
            g.setStroke(new BasicStroke(2.4f));
            for (int k = 0; k < 5; k++) {
                double ex = x + (k - 2) * 16;
                g.setColor(a(new Color(0x5B4A3A), 0.55));
                g.draw(new Line2D.Double(x, baseY - 12, ex, baseY + 6));
            }
        }
    }

    public static void lowWall(Graphics2D g, double baseY) {
        g.setColor(new Color(0xD9AE63));
        g.fill(new Rectangle2D.Double(-10, baseY - 30, W + 20, 30));
        g.setColor(ROOF_DARK);
        g.fill(new Rectangle2D.Double(-10, baseY - 36, W + 20, 7));
        g.setColor(a(INK, 0.08));
        g.fill(new Rectangle2D.Double(-10, baseY - 2, W + 20, 3));
    }

    public static void fogOverlay(Graphics2D g, long seed) {
        Random r = new Random(seed);
        for (int i = 0; i < 4; i++) {
            double y = 200 + i * 42 + r.nextDouble() * 16;
            mistBand(g, y, 18 + r.nextDouble() * 16, 0.16 + r.nextDouble() * 0.16);
        }
    }

    public static void birds(Graphics2D g, long seed) {
        Random r = new Random(seed);
        g.setStroke(new BasicStroke(1.1f));
        for (int i = 0; i < 3; i++) {
            double x = 90 + r.nextDouble() * (W - 180);
            double y = 60 + r.nextDouble() * 70;
            double s = 4 + r.nextDouble() * 4;
            g.setColor(a(INK, 0.35));
            g.draw(new QuadCurve2D.Double(x - s, y, x, y - s * 0.9, x + s, y));
        }
    }

    /** 暗角 + 纸感。 */
    public static void vignette(Graphics2D g) {
        g.setPaint(new RadialGradientPaint(
                new Point2D.Double(W * 0.5, H * 0.46), (float) (W * 0.78),
                new float[]{0.55f, 1f},
                new Color[]{a(INK, 0.0), a(INK, 0.14)}));
        g.fillRect(0, 0, W, H);
    }

    public static void frame(Graphics2D g) {
        g.setColor(a(INK, 0.16));
        g.setStroke(new BasicStroke(1.2f));
        g.draw(new Rectangle2D.Double(0.6, 0.6, W - 1.2, H - 1.2));
    }
}
