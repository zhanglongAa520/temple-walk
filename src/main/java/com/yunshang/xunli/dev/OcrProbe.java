package com.yunshang.xunli.dev;

import com.yunshang.xunli.input.ImageStepReader;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * 开发工具：用合成截图验证识别流水线。
 *
 * <p>造不了真机截图，就造"长得像"的：浅底、一行大号数字、旁边一个"步"字、
 * 上下还有一堆别的灰字。真正要验的是——切不切得对、认不认得准。
 */
public final class OcrProbe {

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "/tmp/ocr";
        new File(dir).mkdirs();

        int pass = 0, total = 0;

        total++;
        if (check(dir, "wechat-8432.png", make("8,432", "Helvetica", Font.PLAIN, 96, false, 750, 1334), 8432)) pass++;

        total++;
        if (check(dir, "bold-12345.png", make("12345", "Helvetica", Font.BOLD, 88, false, 750, 1334), 12345)) pass++;

        total++;
        if (check(dir, "arial-10760.png", make("10,760", "Arial", Font.PLAIN, 84, true, 720, 1280), 10760)) pass++;

        total++;
        if (check(dir, "big-9999.png", make("9999", "Helvetica Neue", Font.PLAIN, 110, false, 900, 1600), 9999)) pass++;

        total++;
        if (check(dir, "decoy-6666.png", decoy(), 6666)) pass++;

        System.out.println();
        System.out.println("通过 " + pass + "/" + total);
    }

    private static boolean check(String dir, String name, BufferedImage img, int expect) throws Exception {
        ImageIO.write(img, "png", new File(dir, name));
        long t0 = System.currentTimeMillis();
        ImageStepReader.Result r = ImageStepReader.read(img);
        long ms = System.currentTimeMillis() - t0;
        boolean ok = r.value() == expect;
        System.out.printf("%-16s 期望 %-6d 得到 %-6d 置信 %.2f  %4dms  %s%n",
                name, expect, r.value(), r.confidence(), ms, ok ? "OK" : "✗ " + r.note());
        if (r.preview() != null) {
            ImageIO.write(r.preview(), "png", new File(dir, "crop-" + name));
        }
        return ok;
    }

    /** 一张"微信运动"样子的截图。 */
    private static BufferedImage make(String num, String family, int style, int size,
                                      boolean dark, int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        Color bg = dark ? new Color(0x1C1C1E) : Color.WHITE;
        Color fg = dark ? Color.WHITE : Color.BLACK;
        Color dim = dark ? new Color(0x8E8E93) : new Color(0x8A8A8E);

        g.setColor(bg);
        g.fillRect(0, 0, w, h);

        // 顶部标题栏
        g.setColor(dim);
        g.setFont(new Font("PingFang SC", Font.PLAIN, 26));
        g.drawString("微信运动", 40, 110);
        g.drawLine(0, 150, w, 150);

        // 步数
        g.setColor(fg);
        g.setFont(new Font(family, style, size));
        FontMetrics fm = g.getFontMetrics();
        int nw = fm.stringWidth(num);
        int nx = (w - nw) / 2 - 30;
        int ny = h / 3;
        g.drawString(num, nx, ny);

        // "步"
        g.setFont(new Font("PingFang SC", Font.PLAIN, Math.max(22, size / 4)));
        g.setColor(dim);
        g.drawString("步", nx + nw + 16, ny);

        // 下面的灰字
        g.setFont(new Font("PingFang SC", Font.PLAIN, 22));
        g.setColor(dim);
        g.drawString("今日目标 8,000 步", 40, ny + size + 60);
        g.drawString("较昨日 +1,204 步", 40, ny + size + 100);
        g.drawString("7 天平均 7,842 步", 40, ny + size + 140);

        g.dispose();
        return img;
    }

    /** 干扰：上面一堆小字，真正的大数字在中间。 */
    private static BufferedImage decoy() {
        BufferedImage img = new BufferedImage(750, 1334, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 750, 1334);

        g.setColor(new Color(0x222222));
        g.setFont(new Font("PingFang SC", Font.PLAIN, 20));
        String[] rows = {"2026 年 11 月 30 日 星期一", "排行榜", "1  张三  12,880", "2  李四  9,102",
                "3  王五  8,432", "4  我    6,666", "5  赵六  5,200"};
        int y = 90;
        for (String s : rows) {
            g.drawString(s, 40, y);
            y += 34;
        }

        g.setColor(Color.BLACK);
        g.setFont(new Font("Helvetica", Font.PLAIN, 96));
        g.drawString("6,666", 200, 900);

        g.dispose();
        return img;
    }
}
