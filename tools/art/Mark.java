import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Draws 蓮寶's mark, the lotus in one line of ink (LotusIcons.LOTUS_LINE, the launcher's), as a
 * PNG: for the website's favicon and touch icons, where an SVG cannot be used.
 *
 *   java tools/art/Mark.java <out.png> <size> [ground]
 *
 * The 24-unit lotus fills [size] with the launcher's proportions (its 66-of-108 safe zone, so
 * there is room round it). [ground] is a hex colour such as FFFFFF for an opaque square (a
 * home-screen icon); without it the ground is clear.
 */
public class Mark {
    /** LOTUS_LINE in absolute coordinates: one move, six cubic curves, closed. */
    private static final double[][] CURVES = {
        {12, 19}, // start
        {7.8, 19, 4.4, 15.9, 3.8, 10.8},
        {6.9, 11.0, 9.4, 12.4, 10.8, 14.7},
        {9.6, 11.2, 10.2, 7.3, 12.0, 5.0},
        {13.8, 7.3, 14.4, 11.2, 13.2, 14.7},
        {14.6, 12.4, 17.1, 11.0, 20.2, 10.8},
        {19.6, 15.9, 16.2, 19, 12, 19},
    };

    public static void main(String[] args) throws Exception {
        int size = Integer.parseInt(args[1]);
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        if (args.length > 2) {
            g.setColor(new Color(Integer.parseInt(args[2], 16)));
            g.fillRect(0, 0, size, size);
        }
        // As the launcher: the 24-unit glyph scaled 2.8 into 108, offset 20.4. A tab's favicon
        // has no room to spare, so there the lotus nearly fills its square.
        double k = size <= 32 ? size / 19.0 : size / 108.0 * 2.8;
        double off = size <= 32 ? size / 2.0 - 12 * k : size / 108.0 * 20.4;
        Path2D.Double p = new Path2D.Double();
        p.moveTo(off + CURVES[0][0] * k, off + CURVES[0][1] * k);
        for (int i = 1; i < CURVES.length; i++) {
            double[] c = CURVES[i];
            p.curveTo(off + c[0] * k, off + c[1] * k, off + c[2] * k, off + c[3] * k, off + c[4] * k, off + c[5] * k);
        }
        p.closePath();
        g.setColor(new Color(0x1F1F1F));
        double width = 1.7 * k;
        g.setStroke(new BasicStroke((float) width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(p);
        g.dispose();
        ImageIO.write(out, "png", new File(args[0]));
    }
}
