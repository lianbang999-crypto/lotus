import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * A proof sheet: each picture at 24, 48, 96 and 128 px, on the light and the dark ground,
 * as the app shows it (chat header 48dp, panel 84dp, home 128dp). If 蓮寶 cannot be told
 * at 24 px, or shows a white rim on dark, the art is not done.
 *
 *   java tools/art/Sizes.java <out.png> <pose.png>...
 */
public class Sizes {
    private static final int[] SIZES = {24, 48, 96, 128};
    private static final int GAP = 16;

    public static void main(String[] args) throws Exception {
        int n = args.length - 1;
        int rowW = GAP;
        for (int s : SIZES) rowW += s + GAP;
        int rowH = 128 + GAP * 2;
        BufferedImage out = new BufferedImage(rowW * 2, rowH * n, BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, rowW, rowH * n);
        g.setColor(new Color(0x12, 0x12, 0x12));
        g.fillRect(rowW, 0, rowW, rowH * n);
        for (int i = 0; i < n; i++) {
            BufferedImage img = ImageIO.read(new File(args[i + 1]));
            for (int half = 0; half < 2; half++) {
                int x = half * rowW + GAP;
                for (int s : SIZES) {
                    int y = i * rowH + GAP + (128 - s);
                    g.drawImage(img, x, y, s, s, null);
                    x += s + GAP;
                }
            }
        }
        g.dispose();
        ImageIO.write(out, "png", new File(args[0]));
    }
}
