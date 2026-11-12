import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * Draws 蓮寶's mark (`tools/icons/mark.path`, written by `tools/icons/mark.py` with the icons' pen) as a PNG, for
 * the website's small favicons, where an SVG cannot be used.
 *
 *   java tools/art/Mark.java <out.png> <size> [ink] [ground]      (from the project's root)
 *
 * The mark is filled shapes of straight edges (M, L, Z only), filled non-zero. It nearly fills [size], centred on
 * its own bounds. [ink] is a hex colour (B5523B, the site's 朱砂, by default); [ground] an opaque square, else clear.
 */
public class Mark {
    public static void main(String[] args) throws Exception {
        int size = Integer.parseInt(args[1]);
        int ink = args.length > 2 ? Integer.parseInt(args[2], 16) : 0xB5523B;
        // Run from the project's root, as the other tools in tools/art are.
        String d = Files.readString(Path.of("tools/icons/mark.path"));
        Path2D.Double mark = new Path2D.Double(Path2D.WIND_NON_ZERO);
        Matcher m = Pattern.compile("([MLZ])|(-?\\d*\\.?\\d+)").matcher(d);
        char cmd = 'M';
        double[] xy = new double[2];
        int n = 0;
        while (m.find()) {
            if (m.group(1) != null) {
                cmd = m.group(1).charAt(0);
                if (cmd == 'Z') mark.closePath();
                n = 0;
                continue;
            }
            xy[n++] = Double.parseDouble(m.group(2));
            if (n == 2) {
                if (cmd == 'M') {
                    mark.moveTo(xy[0], xy[1]);
                    cmd = 'L';
                } else {
                    mark.lineTo(xy[0], xy[1]);
                }
                n = 0;
            }
        }
        var b = mark.getBounds2D();
        double side = Math.max(b.getWidth(), b.getHeight());
        double k = size * .94 / side;
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        if (args.length > 3) {
            g.setColor(new Color(Integer.parseInt(args[3], 16)));
            g.fillRect(0, 0, size, size);
        }
        g.translate(size / 2.0 - b.getCenterX() * k, size / 2.0 - b.getCenterY() * k);
        g.scale(k, k);
        g.setColor(new Color(ink));
        g.fill(mark);
        g.dispose();
        ImageIO.write(out, "png", new File(args[0]));
    }
}
