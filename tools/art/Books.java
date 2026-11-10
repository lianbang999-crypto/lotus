import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Makes the shelf's books from one master (a thread-bound cover drawn in ChatGPT on white):
 * trims it to the book, lifts the ground, and repaints its cover in each set's colour, so every
 * book has the same outline and the same title slip in the same place.
 *
 *   java tools/art/Books.java <master.png> <out-dir> <width> name=RRGGBB ...
 *
 * Only the cover's own blue moves: pixels are read as a mix of the cover colour and whatever
 * they blend into, so the brown line, the cream slip and the white thread stay as drawn.
 * Prints the slip's place as fractions of the picture, for BookArt.kt.
 */
public class Books {
    public static void main(String[] args) throws Exception {
        BufferedImage in = ImageIO.read(new File(args[0]));
        File dir = new File(args[1]);
        int width = Integer.parseInt(args[2]);
        int w = in.getWidth(), h = in.getHeight();
        int l = w, t = h, r = 0, b = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = in.getRGB(x, y);
            if (Math.min((p >> 16) & 255, Math.min((p >> 8) & 255, p & 255)) < 200) {
                l = Math.min(l, x); t = Math.min(t, y); r = Math.max(r, x); b = Math.max(b, y);
            }
        }
        int bw = r - l + 1, bh = b - t + 1;
        System.out.printf("book %dx%d at %d,%d ratio %.3f%n", bw, bh, l, t, (double) bw / bh);
        int cover = in.getRGB(l + bw * 6 / 10, t + bh * 8 / 10) & 0xFFFFFF;
        System.out.printf("cover %06x%n", cover);

        // The slip: the cream run across the middle of its height, then up and down from there.
        int sy = t + bh * 4 / 10, sl = -1, sr = -1;
        for (int x = l; x < r; x++) if (isCream(in.getRGB(x, sy))) { if (sl < 0) sl = x; sr = x; }
        int sx = (sl + sr) / 2, st = sy, sb = sy;
        while (isCream(in.getRGB(sx, st - 1))) st--;
        while (isCream(in.getRGB(sx, sb + 1))) sb++;
        System.out.printf("slip left %.3f top %.3f width %.3f height %.3f%n",
            (double) (sl - l) / bw, (double) (st - t) / bh, (double) (sr - sl + 1) / bw, (double) (sb - st + 1) / bh);

        // Everything outside the rounded book: flood from the corners over near-white.
        boolean[][] ground = new boolean[bh][bw];
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        for (int y = 0; y < bh; y++) { q.add(new int[]{0, y}); q.add(new int[]{bw - 1, y}); }
        for (int x = 0; x < bw; x++) { q.add(new int[]{x, 0}); q.add(new int[]{x, bh - 1}); }
        while (!q.isEmpty()) {
            int[] c = q.poll();
            int x = c[0], y = c[1];
            if (x < 0 || y < 0 || x >= bw || y >= bh || ground[y][x]) continue;
            int p = in.getRGB(l + x, t + y);
            if (Math.min((p >> 16) & 255, Math.min((p >> 8) & 255, p & 255)) < 150) continue;
            int sat = Math.max((p >> 16) & 255, Math.max((p >> 8) & 255, p & 255)) - Math.min((p >> 16) & 255, Math.min((p >> 8) & 255, p & 255));
            if (sat > 40) continue;
            ground[y][x] = true;
            q.add(new int[]{x + 1, y}); q.add(new int[]{x - 1, y}); q.add(new int[]{x, y + 1}); q.add(new int[]{x, y - 1});
        }

        for (int a = 3; a < args.length; a++) {
            String name = args[a].substring(0, args[a].indexOf('='));
            int target = Integer.parseInt(args[a].substring(args[a].indexOf('=') + 1), 16);
            BufferedImage out = new BufferedImage(bw, bh, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) {
                if (ground[y][x]) continue;
                out.setRGB(x, y, 0xFF000000 | repaint(in.getRGB(l + x, t + y) & 0xFFFFFF, cover, target));
            }
            int height = Math.round(width * (float) bh / bw);
            BufferedImage small = out;
            for (int cw = bw; cw > width; ) { // halve, then a last step: keeps the thin line even
                int nw = Math.max(width, cw / 2), nh = Math.round(nw * (float) bh / bw);
                BufferedImage s = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
                var g = s.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.drawImage(small, 0, 0, nw, nh, null);
                g.dispose();
                small = s;
                cw = nw;
            }
            ImageIO.write(small, "png", new File(dir, name + ".png"));
            System.out.println(name + " " + small.getWidth() + "x" + small.getHeight());
        }
    }

    private static boolean isCream(int p) {
        int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
        return r > 235 && g > 225 && b > 200 && b < 245 && r > b;
    }

    /** Moves [p] by how much of [cover] it holds: the flat cover becomes [target] whole; the edge of a line, in part. */
    private static int repaint(int p, int cover, int target) {
        int[] c = {(p >> 16) & 255, (p >> 8) & 255, p & 255};
        int[] f = {(cover >> 16) & 255, (cover >> 8) & 255, cover & 255};
        int[] n = {(target >> 16) & 255, (target >> 8) & 255, target & 255};
        // The flat parts come out truly flat: the drawing's faint speckle only makes a heavier file.
        if (near(c, f)) return target;
        if (c[0] > 245 && c[1] > 235 && c[2] > 215 && c[2] < 242) return SLIP;
        double blue = (c[2] - c[0]) / (double) Math.max(1, f[2] - f[0]);
        double t = Math.max(0, Math.min(1, blue));
        int out = 0;
        for (int i = 0; i < 3; i++) out = (out << 8) | clamp((int) Math.round(c[i] + t * (n[i] - f[i])));
        return out;
    }

    private static final int SLIP = 0xFDF4E5;

    private static boolean near(int[] a, int[] b) {
        return Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]) < 24;
    }

    private static int clamp(int v) { return Math.max(0, Math.min(255, v)); }
}
