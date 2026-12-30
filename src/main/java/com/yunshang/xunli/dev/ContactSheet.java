package com.yunshang.xunli.dev;

import com.yunshang.xunli.art.SceneRenderer;
import com.yunshang.xunli.data.Temples;
import com.yunshang.xunli.model.Temple;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;

/** 开发工具：把 33 张图排成一张图鉴，用来比对"每座寺是不是真的不一样"。 */
public final class ContactSheet {

    public static void main(String[] args) throws Exception {
        write(Path.of(args.length > 0 ? args[0] : "scenes.png"), 6, 300, 200, 26);
    }

    public static void write(java.nio.file.Path out, int cols, int cw, int ch, int label) throws Exception {
        List<Temple> all = Temples.all();
        int rows = (all.size() + cols - 1) / cols;

        BufferedImage sheet = new BufferedImage(cols * cw, rows * (ch + label), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(0xF4EFE4));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());

        for (int i = 0; i < all.size(); i++) {
            int c = i % cols, r = i / cols;
            int x = c * cw, y = r * (ch + label);
            BufferedImage img = SceneRenderer.render(all.get(i), cw, ch);
            g.drawImage(img, x, y, null);
            g.setColor(new Color(0x1E1B17));
            g.setFont(new Font("Songti SC", Font.PLAIN, 14));
            g.drawString(all.get(i).name() + "　" + all.get(i).feature(), x + 10, y + ch + 18);
        }
        g.dispose();
        ImageIO.write(sheet, "png", out.toFile());
        System.out.println("  " + out.getFileName() + "  " + sheet.getWidth() + "x" + sheet.getHeight());
    }
}
