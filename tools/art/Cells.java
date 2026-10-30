import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Cuts a sheet of small pictures drawn on plain white (Lifebear's way: thin outline, flat fill,
 * no die-cut edge) into one white square per picture, ready for tools/art/Cutout.java.
 *
 *   java tools/art/Cells.java <sheet.png> <out-prefix> <cols> <rows> [margin]
 *
 * Each grid cell is trimmed to what is drawn in it (anything darker or more coloured than near
 * white), then centred on a white square with [margin] (default 0.08) of its side left free all
 * round, so every picture fills its square alike. Files are <out-prefix>1.png, 2.png … in
 * reading order.
 */
public class Cells {
    public static void main(String[] args) throws Exception {
        BufferedImage in = ImageIO.read(new File(args[0]));
        String prefix = args[1];
        int cols = Integer.parseInt(args[2]), rows = Integer.parseInt(args[3]);
        double margin = args.length > 4 ? Double.parseDouble(args[4]) : 0.08;
        int cw = in.getWidth() / cols, ch = in.getHeight() / rows;
        int n = 0;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int x0 = c * cw, y0 = r * ch, l = x0 + cw, t = y0 + ch, right = x0, bottom = y0;
                for (int y = y0; y < y0 + ch; y++) {
                    for (int x = x0; x < x0 + cw; x++) {
                        int p = in.getRGB(x, y);
                        int lo = Math.min((p >> 16) & 255, Math.min((p >> 8) & 255, p & 255));
                        if (lo < 235) { l = Math.min(l, x); t = Math.min(t, y); right = Math.max(right, x); bottom = Math.max(bottom, y); }
                    }
                }
                n++;
                if (right < l) { System.out.println("cell " + n + ": empty"); continue; }
                int w = right - l + 1, h = bottom - t + 1, side = (int) Math.ceil(Math.max(w, h) / (1 - 2 * margin));
                BufferedImage out = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
                var g = out.createGraphics();
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, side, side);
                g.drawImage(in.getSubimage(l, t, w, h), (side - w) / 2, (side - h) / 2, null);
                g.dispose();
                ImageIO.write(out, "png", new File(prefix + n + ".png"));
                System.out.println("cell " + n + ": " + w + "x" + h);
            }
        }
    }
}
