import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Joins the top of one picture to the bottom of another, blending between two rows.
 * For two pictures drawn by editing the same one (so their lower part is the same lotus):
 * the pose comes from the first, the lotus from the second, and every pose ends up on
 * one and the same lotus.
 *
 *   java tools/art/Splice.java <top.png> <bottom.png> <out.png> <from> <to>
 *
 * <from> and <to> are fractions of the height: above <from> is all top, below <to> all
 * bottom, and in between the two are mixed in proportion. Run it on the raw pictures,
 * before tools/art/Cutout.java.
 */
public class Splice {
    public static void main(String[] args) throws Exception {
        BufferedImage top = ImageIO.read(new File(args[0])), bottom = ImageIO.read(new File(args[1]));
        int w = top.getWidth(), h = top.getHeight();
        if (bottom.getWidth() != w || bottom.getHeight() != h) throw new IllegalArgumentException("pictures differ in size");
        int from = (int) (h * Double.parseDouble(args[3])), to = (int) (h * Double.parseDouble(args[4]));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            double t = y <= from ? 0 : y >= to ? 1 : (double) (y - from) / (to - from);
            for (int x = 0; x < w; x++) {
                int u = top.getRGB(x, y), v = bottom.getRGB(x, y);
                int r = mix((u >> 16) & 255, (v >> 16) & 255, t), g = mix((u >> 8) & 255, (v >> 8) & 255, t), b = mix(u & 255, v & 255, t);
                out.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
        }
        ImageIO.write(out, "png", new File(args[2]));
    }

    private static int mix(int a, int b, double t) { return (int) Math.round(a * (1 - t) + b * t); }
}
