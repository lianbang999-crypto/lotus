import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import javax.imageio.ImageIO;

/**
 * Lifts a pose drawn on a white ground onto transparency, for 蓮寶's mood images.
 *
 *   java tools/art/Cutout.java <in.png> <out.png> [size] [grey] [warmth] [shadow]
 *
 * From the edges inwards, every grey-white pixel joined to the ground (no colour
 * of its own) is turned into black at the strength of its greyness: pure white
 * goes clear, the soft shadow under the lotus stays as a faint shadow. The
 * figure itself has colour (skin, cream, pink), so the fill stops at it.
 * The result is scaled to [size] (default 512) square. A picture whose petals are very
 * pale can lose their edges to the ground; give it a smaller [grey] (default 6) and
 * [warmth] (default 0.3, how much colour a darker grey may carry).
 * A near-white robe can go the other way: the default lets the ground in along its shaded
 * edge. Then give a smaller [grey] and [warmth] for the figure and [shadow], the fraction of
 * the height from which the default settings apply again, so the warm shadow under the lotus
 * still goes.
 */
public class Cutout {
    /** How far apart the channels may be for a pixel to count as grey. */
    private static int GREY = 6;
    /** How much more colour a darker grey may carry and still be ground. */
    private static double WARMTH = 0.3;
    /** Below this row the default settings apply, for the shadow under the lotus. */
    private static int SHADOW_ROW = Integer.MAX_VALUE;
    /** Darker than this is never ground, however grey. */
    private static final int FLOOR = 170;

    public static void main(String[] args) throws Exception {
        BufferedImage in = ImageIO.read(new File(args[0]));
        int size = args.length > 2 ? Integer.parseInt(args[2]) : 512;
        if (args.length > 3) GREY = Integer.parseInt(args[3]);
        if (args.length > 4) WARMTH = Double.parseDouble(args[4]);
        int w = in.getWidth(), h = in.getHeight();
        if (args.length > 5) SHADOW_ROW = (int) (h * Double.parseDouble(args[5]));
        // Premultiplied, so scaling does not drag the clear (black) ground into the edges.
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        boolean[] ground = new boolean[w * h];
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        for (int x = 0; x < w; x++) { queue.add(new int[]{x, 0}); queue.add(new int[]{x, h - 1}); }
        for (int y = 0; y < h; y++) { queue.add(new int[]{0, y}); queue.add(new int[]{w - 1, y}); }
        while (!queue.isEmpty()) {
            int[] p = queue.poll();
            int x = p[0], y = p[1];
            if (x < 0 || y < 0 || x >= w || y >= h || ground[y * w + x] || !isGround(in.getRGB(x, y), y)) continue;
            ground[y * w + x] = true;
            queue.add(new int[]{x + 1, y});
            queue.add(new int[]{x - 1, y});
            queue.add(new int[]{x, y + 1});
            queue.add(new int[]{x, y - 1});
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = in.getRGB(x, y);
                if (ground[y * w + x]) {
                    int lightest = Math.max(r(rgb), Math.max(g(rgb), b(rgb)));
                    int alpha = 255 - lightest;
                    // Faint noise in the white ground goes clear.
                    out.setRGB(x, y, alpha < 6 ? 0 : (alpha << 24));
                } else {
                    out.setRGB(x, y, 0xFF000000 | (rgb & 0xFFFFFF));
                }
            }
        }
        BufferedImage scaled = scale(out, size);
        BufferedImage png = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = png.createGraphics();
        g.drawImage(scaled, 0, 0, null);
        g.dispose();
        ImageIO.write(png, "png", new File(args[1]));
    }

    /**
     * Grey enough to be ground. The darker a pixel, the more warmth it may carry: the
     * shadow under the lotus is a warm grey, while the cream robe and the white of the
     * petals are light and plainly coloured.
     */
    private static boolean isGround(int rgb, int y) {
        int r = r(rgb), g = g(rgb), b = b(rgb);
        int lo = Math.min(r, Math.min(g, b)), hi = Math.max(r, Math.max(g, b));
        boolean shadow = y >= SHADOW_ROW;
        return lo >= FLOOR && hi - lo <= (shadow ? 6 : GREY) + (255 - lo) * (shadow ? 0.3 : WARMTH);
    }

    /** Halves until close, then one last bicubic step: smoother than one big jump. */
    private static BufferedImage scale(BufferedImage src, int size) {
        BufferedImage img = src;
        while (img.getWidth() / 2 >= size) img = resize(img, img.getWidth() / 2);
        return img.getWidth() == size ? img : resize(img, size);
    }

    private static BufferedImage resize(BufferedImage src, int size) {
        BufferedImage dst = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB_PRE);
        var g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, size, size, null);
        g.dispose();
        return dst;
    }

    private static int r(int rgb) { return (rgb >> 16) & 0xFF; }
    private static int g(int rgb) { return (rgb >> 8) & 0xFF; }
    private static int b(int rgb) { return rgb & 0xFF; }
}
