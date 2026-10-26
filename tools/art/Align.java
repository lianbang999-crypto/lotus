import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Registers 蓮寶's poses on the master, so that changing pose never makes the figure jump.
 *
 *   java tools/art/Align.java <master.png> <pose.png>... [--write]
 *   java tools/art/Align.java --apply <scale> <dx> <dy> <pose.png>
 *
 * The second form moves a picture whose lotus is not the open one (the closed bud of the
 * lotus birth) exactly as its neighbour frame was moved, so the two still line up.
 *
 * The lotus is the one part every pose shares, so it is the reference: its width, its
 * centre line and its base (the lowest solid row). Each pose is scaled and moved until its
 * lotus matches the master's. Prints, per pose, the offset before and the residual after;
 * with --write the pose file is replaced by the aligned one (same size, transparent).
 * Inputs are cut-out PNGs (tools/art/Cutout.java).
 */
public class Align {
    /** Solid enough to be the figure, not the faint shadow under it. */
    private static final int SOLID = 128;
    /** The bottom share of the figure that is all lotus. */
    private static final double BAND = 0.12;

    record Lotus(double left, double right, double base) {
        double width() { return right - left; }
        double centre() { return (left + right) / 2; }
    }

    public static void main(String[] args) throws Exception {
        if (args[0].equals("--apply")) {
            File f = new File(args[4]);
            ImageIO.write(transform(ImageIO.read(f), Double.parseDouble(args[1]), Double.parseDouble(args[2]), Double.parseDouble(args[3])), "png", f);
            return;
        }
        boolean write = false;
        java.util.List<String> files = new java.util.ArrayList<>();
        for (String a : args) if (a.equals("--write")) write = true; else files.add(a);
        Lotus master = measure(ImageIO.read(new File(files.get(0))));
        System.out.printf("master  width %.1f  centre %.1f  base %.1f%n", master.width(), master.centre(), master.base());
        for (String f : files.subList(1, files.size())) {
            BufferedImage img = ImageIO.read(new File(f));
            Lotus l = measure(img);
            double s = master.width() / l.width();
            double dx = master.centre() - l.centre() * s;
            double dy = master.base() - l.base() * s;
            BufferedImage out = transform(img, s, dx, dy);
            Lotus after = measure(out);
            System.out.printf("%-22s before: scale %+5.1f%%  x %+5.1f  y %+5.1f   after: width %+4.1f  x %+4.1f  y %+4.1f px   (--apply %.5f %.2f %.2f)%n",
                new File(f).getName(), (s - 1) * 100, master.centre() - l.centre(), master.base() - l.base(),
                after.width() - master.width(), after.centre() - master.centre(), after.base() - master.base(), s, dx, dy);
            if (write) ImageIO.write(out, "png", new File(f));
        }
    }

    static Lotus measure(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int top = h, bottom = -1;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (alpha(img, x, y) >= SOLID) { top = Math.min(top, y); bottom = Math.max(bottom, y); }
        }
        if (bottom < 0) throw new IllegalArgumentException("nothing solid in the image");
        int from = (int) (bottom - (bottom - top) * BAND);
        int left = w, right = -1;
        for (int y = from; y <= bottom; y++) for (int x = 0; x < w; x++) {
            if (alpha(img, x, y) >= SOLID) { left = Math.min(left, x); right = Math.max(right, x); }
        }
        return new Lotus(left, right + 1, bottom + 1);
    }

    static BufferedImage transform(BufferedImage src, double s, double dx, double dy) {
        BufferedImage dst = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE);
        var g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.translate(dx, dy);
        g.scale(s, s);
        g.drawImage(src, 0, 0, null);
        g.dispose();
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        var g2 = out.createGraphics();
        g2.drawImage(dst, 0, 0, null);
        g2.dispose();
        return out;
    }

    private static int alpha(BufferedImage img, int x, int y) { return (img.getRGB(x, y) >>> 24) & 0xFF; }
}
