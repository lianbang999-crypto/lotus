import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Copies one region of a picture into another, with a soft edge. For 蓮寶's blink: the
 * eyes-shut picture is drawn by editing the pose, but an edit never leaves the rest
 * exactly alike, so only the eyes are taken from it and everything else stays the pose.
 * The two are then cut out with the same settings and lie on top of each other exactly.
 *
 *   java tools/art/Patch.java <base.png> <from.png> <out.png> <left> <top> <right> <bottom> [feather]
 *
 * The box is in fractions of the size; [feather] (default 0.02) is how far, as a fraction
 * of the width, the edge fades from one picture into the other. Run it on the raw pictures,
 * before tools/art/Cutout.java.
 */
public class Patch {
    public static void main(String[] args) throws Exception {
        BufferedImage base = ImageIO.read(new File(args[0])), from = ImageIO.read(new File(args[1]));
        int w = base.getWidth(), h = base.getHeight();
        if (from.getWidth() != w || from.getHeight() != h) throw new IllegalArgumentException("pictures differ in size");
        double l = Double.parseDouble(args[3]) * w, t = Double.parseDouble(args[4]) * h;
        double r = Double.parseDouble(args[5]) * w, b = Double.parseDouble(args[6]) * h;
        double feather = (args.length > 7 ? Double.parseDouble(args[7]) : 0.02) * w;
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                // How far inside the box, in feather widths: 0 at the edge and outside, 1 well inside.
                double inside = Math.min(Math.min(x - l, r - x), Math.min(y - t, b - y)) / feather;
                double k = Math.max(0, Math.min(1, inside));
                k = k * k * (3 - 2 * k);
                int u = base.getRGB(x, y), v = from.getRGB(x, y);
                int red = mix((u >> 16) & 255, (v >> 16) & 255, k), g = mix((u >> 8) & 255, (v >> 8) & 255, k), bl = mix(u & 255, v & 255, k);
                out.setRGB(x, y, (red << 16) | (g << 8) | bl);
            }
        }
        ImageIO.write(out, "png", new File(args[2]));
    }

    private static int mix(int a, int b, double k) {
        return (int) Math.round(a + (b - a) * k);
    }
}
