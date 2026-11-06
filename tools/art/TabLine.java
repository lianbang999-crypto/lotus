import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * A tab's resting icon from its chosen one: only the dark line is kept, as an alpha mask the app
 * tints grey, so the two states are the same drawing and nothing jumps when a tab is chosen.
 *
 *   java tools/art/TabLine.java <on.png> <off.png>
 */
public class TabLine {
    public static void main(String[] args) throws Exception {
        BufferedImage in = ImageIO.read(new File(args[0]));
        BufferedImage out = new BufferedImage(in.getWidth(), in.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < in.getHeight(); y++) for (int x = 0; x < in.getWidth(); x++) {
            int p = in.getRGB(x, y);
            int lum = (((p >> 16) & 255) * 30 + ((p >> 8) & 255) * 59 + (p & 255) * 11) / 100;
            int line = Math.max(0, Math.min(255, (115 - lum) * 255 / 45));
            int a = (p >>> 24) * line / 255;
            out.setRGB(x, y, a << 24);
        }
        ImageIO.write(out, "png", new File(args[1]));
    }
}
