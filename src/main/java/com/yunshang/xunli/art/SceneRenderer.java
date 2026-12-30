package com.yunshang.xunli.art;

import com.yunshang.xunli.model.Temple;

import java.awt.*;
import java.awt.image.BufferedImage;

/**
 * 把一座寺"画"出来。
 *
 * <p>三层组合：背景（山 / 海 / 崖 / 城 / 田）+ 主体（殿 / 塔 / 佛 / 桥 / 水榭）+ 前景（松 / 银杏 / 樱 / 荷 / 石阶 / 雪 / 雾）。
 * 每座寺的三层组合与色调都不同，所以 33 张图互相认得出来。
 */
public final class SceneRenderer {

    private SceneRenderer() {}

    private static final double CX = 300;
    private static final Color SUN = Pal.c(0xFCF7EC);

    public static BufferedImage render(Temple t, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.scale(w / (double) InkKit.W, h / (double) InkKit.H);
        paint(g, t);
        g.dispose();
        return img;
    }

    /** 在 600 × 400 的逻辑坐标里绘制。 */
    public static void paint(Graphics2D g, Temple t) {
        Pal p = Pal.of(t.pal());
        long seed = Math.abs(t.id().hashCode()) * 31L + 7;

        InkKit.sky(g, p);
        double by = background(g, t, p, seed);
        midground(g, t, p, by, seed);
        foreground(g, t, p, by, seed);
        InkKit.vignette(g);
        InkKit.frame(g);
    }

    // ---------------------------------------------------------------
    private static double background(Graphics2D g, Temple t, Pal p, long seed) {
        switch (t.bg()) {
            case "hills" -> {
                InkKit.sun(g, 474, 74, 26, SUN);
                InkKit.birds(g, seed + 3);
                InkKit.ridge(g, 250, 58, 272, p.far(), 0.28, seed + 11, 7);
                InkKit.ridge(g, 300, 44, 328, p.near(), 0.40, seed + 23, 6);
                InkKit.mistBand(g, 294, 16, 0.20);
                InkKit.ground(g, 336, p, 0.26);
                return 336;
            }
            case "mountains" -> {
                InkKit.sun(g, 148, 66, 22, SUN);
                InkKit.ridge(g, 212, 106, 240, p.far(), 0.22, seed + 5, 5);
                InkKit.ridge(g, 266, 86, 300, p.near(), 0.32, seed + 9, 5);
                InkKit.ridge(g, 322, 52, 350, p.near(), 0.46, seed + 13, 6);
                InkKit.mistBand(g, 246, 14, 0.18);
                InkKit.mistBand(g, 292, 12, 0.16);
                InkKit.ground(g, 340, p, 0.24);
                return 340;
            }
            case "cliff" -> {
                InkKit.sun(g, 132, 68, 22, SUN);
                InkKit.ridge(g, 318, 46, 340, p.far(), 0.22, seed + 7, 6);
                InkKit.mistBand(g, 306, 18, 0.24);
                InkKit.ground(g, 340, p, 0.20);
                InkKit.cliff(g, p);
                return 300;
            }
            case "sea" -> {
                InkKit.sun(g, 300, 72, 28, SUN);
                InkKit.sea(g, 250, p);
                InkKit.mistBand(g, 242, 12, 0.28);
                InkKit.ground(g, 332, p, 0.18);
                return 324;
            }
            case "river" -> {
                InkKit.sun(g, 470, 68, 24, SUN);
                InkKit.ridge(g, 248, 34, 268, p.far(), 0.26, seed + 17, 7);
                InkKit.mistBand(g, 262, 12, 0.34);
                InkKit.river(g, 286, p);
                InkKit.ground(g, 326, p, 0.16);
                return 320;
            }
            case "city" -> {
                InkKit.sun(g, 476, 68, 24, SUN);
                InkKit.skyline(g, 306, p);
                InkKit.cityWall(g, 306, 30, p.near());
                InkKit.ground(g, 338, p, 0.14);
                return 336;
            }
            case "field" -> {
                InkKit.sun(g, 146, 68, 22, SUN);
                InkKit.ridge(g, 230, 42, 250, p.far(), 0.22, seed + 19, 6);
                InkKit.field(g, 282, p);
                InkKit.ground(g, 334, p, 0.18);
                return 332;
            }
            default -> {
                InkKit.ridge(g, 300, 44, 328, p.near(), 0.34, seed + 23, 6);
                InkKit.ground(g, 336, p, 0.26);
                return 336;
            }
        }
    }

    // ---------------------------------------------------------------
    private static void midground(Graphics2D g, Temple t, Pal p, double by, long seed) {
        switch (t.mid()) {
            case "hallRoyal" -> InkKit.hallRoyal(g, CX, by, 194, 120);
            case "hall" -> {
                int v = Math.floorMod(t.id().hashCode(), 3);
                Color roof = switch (v) {
                    case 1 -> new Color(0x3D4A40);
                    case 2 -> new Color(0x4A423A);
                    default -> InkKit.ROOF_DARK;
                };
                InkKit.hall(g, CX + (v - 1) * 16, by,
                        166 + v * 16, 98 + v * 8,
                        v == 1 ? new Color(0xD3C7AE) : InkKit.WALL_WARM, roof, v == 2 ? 2 : 1);
            }
            case "hallCross" -> InkKit.hallCross(g, CX, by, 204, 120);
            case "hallOctagon" -> InkKit.hallOctagon(g, CX, by, 182, 120);
            case "hallWall" -> InkKit.hallWall(g, CX, by, 184, 142);
            case "timberGate" -> {
                if ("cliff".equals(t.bg())) {
                    InkKit.timberGate(g, CX + 46, 286, 148, 138,
                            new Color(0xCBBD9F), InkKit.ROOF_DARK, true);
                } else {
                    InkKit.timberGate(g, CX, by, 164, 152,
                            new Color(0xCBBD9F), InkKit.ROOF_DARK, false);
                }
            }
            case "bronzeHall" -> InkKit.bronzeHall(g, CX, by, 134, 104);
            case "goldenHall" -> InkKit.goldenHall(g, CX, by, 188, 120);
            case "pagoda7" -> InkKit.pagoda(g, CX, by, 7, 106, 33, 0.28,
                    new Color(0xB3A78D), InkKit.ROOF_DARK);
            case "pagoda13" -> InkKit.pagoda(g, CX, by, 13, 96, 16, 0.20,
                    new Color(0xADA28A), InkKit.ROOF_DARK);
            case "pagodaSui" -> InkKit.pagoda(g, CX + 52, by, 9, 72, 25, 0.12,
                    new Color(0xA79C84), InkKit.ROOF_DARK);
            case "pagodaSmall" -> InkKit.pagoda(g, CX + 40, by - 26, 5, 66, 21, 0.22,
                    new Color(0xB3A78D), InkKit.ROOF_DARK);
            case "twinPagoda" -> InkKit.twinPagoda(g, CX, by, 342);
            case "stupaWhite" -> InkKit.stupaWhite(g, CX, by, 1.28);
            case "stupaForest" -> InkKit.stupaForest(g, CX, by);
            case "ironStupa" -> InkKit.ironStupa(g, CX, by);
            case "buddha" -> InkKit.buddha(g, CX, by, 1.28);
            case "waterPavilion" -> InkKit.waterPavilion(g, CX, by, 212, 122);
            case "bridge" -> InkKit.bridge(g, CX, by);
            case "hehe" -> InkKit.hehe(g, CX, by, 252, 244);
            case "bellTower" -> InkKit.bellTower(g, CX, by, 170, 140);
            case "none" -> {
                if ("cliff".equals(t.bg())) {
                    InkKit.hall(g, 196, 300, 108, 58, new Color(0xCBBD9F), InkKit.ROOF_DARK, 1);
                }
            }
            default -> { }
        }
    }

    // ---------------------------------------------------------------
    private static void foreground(Graphics2D g, Temple t, Pal p, double by, long seed) {
        switch (t.fg()) {
            case "pines" -> InkKit.pines(g, by + 4, seed + 31, 4);
            case "ginkgo" -> InkKit.ginkgo(g, 436, by + 12);
            case "cherry" -> InkKit.cherry(g, by + 4, seed + 37);
            case "lotus" -> InkKit.lotus(g, by + 2, seed + 41);
            case "water" -> InkKit.water(g, by + 4, p);
            case "rice" -> InkKit.rice(g, by + 6, seed + 43);
            case "steps" -> InkKit.steps(g, by + 14, CX, 202);
            case "niches" -> InkKit.niches(g, 442, by);
            case "stones" -> InkKit.stones(g, by + 4, seed + 47);
            case "snow" -> InkKit.snow(g, by, seed + 53);
            case "roots" -> InkKit.roots(g, by + 6);
            case "mist" -> InkKit.fogOverlay(g, seed + 59);
            case "wall" -> InkKit.lowWall(g, by + 10);
            default -> { }
        }
    }
}
