import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Flips a picture left to right, in place. For 蓮寶's symmetric poses only (palms
 * together, on the lotus): it turns the tail of the hair bun the same way in every
 * picture. Never for a pose that uses one hand, such as writing.
 *
 *   java tools/art/Mirror.java <pose.png>...
 */
public class Mirror {
    public static void main(String[] args) throws Exception {
        for (String f : args) {
            BufferedImage in = ImageIO.read(new File(f));
            int w = in.getWidth(), h = in.getHeight();
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out.setRGB(w - 1 - x, y, in.getRGB(x, y));
            ImageIO.write(out, "png", new File(f));
        }
    }
}
