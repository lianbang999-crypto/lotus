import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * Draws 蓮寶's mark (`tools/icons/mark.path`, written by `tools/icons/mark.py` with the brush) as a PNG, for the
 * website's icons, where an SVG cannot be used. Run from the project's root:
 *
 *   java tools/art/Mark.java tile <out.png> <size>           a home-screen icon, as the app's icon: the mark in 石青
 *                                                            on white, to the square's edge (the device rounds it)
 *   java tools/art/Mark.java mark <out.png> <size> [ink]     the mark alone in 石青 (or [ink]), on a clear ground
 *
 * The mark is filled shapes of straight edges (M, L, Z only), filled non-zero. The icon's share matches `mark.py`'s
 * ICON_MARK.
 */
public class Mark {
    static final int SHIQING = 0x2F5E80;

    public static void main(String[] args) throws Exception {
        String mode = args[0];
        File out = new File(args[1]);
        int size = Integer.parseInt(args[2]);
        Path2D.Double mark = read("tools/icons/mark.path");
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        switch (mode) {
            case "tile" -> {
                // As the app's icon: a launcher shows the middle 72dp of the 108, the mark 50dp of it.
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, size, size);
                g.setColor(new Color(SHIQING));
                double k = size / 72.0;
                g.scale(k, k);
                g.fill(placed(mark, 72, 50.0 / 72));
            }
            case "mark" -> {
                g.setColor(new Color(args.length > 3 ? Integer.parseInt(args[3], 16) : SHIQING));
                g.fill(placed(mark, size, .94));
            }
            default -> throw new IllegalArgumentException("tile or mark: " + mode);
        }
        g.dispose();
        ImageIO.write(image, "png", out);
    }

    /** The mark with its bounds' longer side [share] of a [side] square, in the square's middle. */
    static java.awt.Shape placed(Path2D.Double mark, double side, double share) {
        var b = mark.getBounds2D();
        double k = side * share / Math.max(b.getWidth(), b.getHeight());
        var t = new AffineTransform();
        t.translate(side / 2 - b.getCenterX() * k, side / 2 - b.getCenterY() * k);
        t.scale(k, k);
        return t.createTransformedShape(mark);
    }

    static Path2D.Double read(String file) throws Exception {
        String d = Files.readString(Path.of(file));
        Path2D.Double path = new Path2D.Double(Path2D.WIND_NON_ZERO);
        Matcher m = Pattern.compile("([MLZ])|(-?\\d*\\.?\\d+)").matcher(d);
        char cmd = 'M';
        double[] xy = new double[2];
        int n = 0;
        while (m.find()) {
            if (m.group(1) != null) {
                cmd = m.group(1).charAt(0);
                if (cmd == 'Z') path.closePath();
                n = 0;
                continue;
            }
            xy[n++] = Double.parseDouble(m.group(2));
            if (n == 2) {
                if (cmd == 'M') {
                    path.moveTo(xy[0], xy[1]);
                    cmd = 'L';
                } else {
                    path.lineTo(xy[0], xy[1]);
                }
                n = 0;
            }
        }
        return path;
    }
}
