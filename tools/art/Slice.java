import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import javax.imageio.ImageIO;

/**
 * Cuts a sheet of die-cut stickers drawn on a flat grey ground into one transparent picture each.
 *
 *   java tools/art/Slice.java <sheet.png> <out-prefix> <cols> <rows> [size] [box]
 *
 * Every sticker's outline is its white border, so the ground is everything grey (and any soft
 * shadow the drawing put under a sticker) that can be reached from the sheet's edge without
 * crossing white or colour. There, alpha comes from how far a pixel has gone from the ground
 * towards the border's white, and its colour is that white: the edge stays clean on light and
 * dark, and shadows go. Each grid cell is then trimmed to its sticker and centred on a square
 * of [box] sheet pixels (so stickers keep the sizes they were drawn at; 0 fits each one to the
 * square), scaled to [size] (default 192). Files are <out-prefix>1.png, 2.png … in reading order.
 */
public class Slice {
    /** How far the channels of a grey pixel may spread: the ground and its shadows are neutral. */
    private static final int NEUTRAL = 16;

    public static void main(String[] args) throws Exception {
        BufferedImage in = ImageIO.read(new File(args[0]));
        String prefix = args[1];
        int cols = Integer.parseInt(args[2]), rows = Integer.parseInt(args[3]);
        int size = args.length > 4 ? Integer.parseInt(args[4]) : 192;
        int box = args.length > 5 ? Integer.parseInt(args[5]) : 0;
        int w = in.getWidth(), h = in.getHeight();
        double ground = groundOf(in), white = whiteOf(in, ground);

        boolean[] bg = new boolean[w * h];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int x = 0; x < w; x++) { q.add(new int[]{x, 0}); q.add(new int[]{x, h - 1}); }
        for (int y = 0; y < h; y++) { q.add(new int[]{0, y}); q.add(new int[]{w - 1, y}); }
        fill(in, bg, q, white);
        // Ground showing through a hole (the middle of a ring of beads) is ground too: any
        // sizeable patch of the ground's own grey that the edge could not reach.
        boolean[] checked = bg.clone();
        for (int start = 0; start < w * h; start++) {
            if (checked[start] || !isGround(in.getRGB(start % w, start / w), ground)) continue;
            java.util.List<int[]> patch = new java.util.ArrayList<>();
            ArrayDeque<int[]> p = new ArrayDeque<>();
            p.add(new int[]{start % w, start / w});
            checked[start] = true;
            while (!p.isEmpty()) {
                int[] c = p.poll();
                patch.add(c);
                for (int d = 0; d < 4; d++) {
                    int nx = c[0] + (d == 0 ? 1 : d == 1 ? -1 : 0), ny = c[1] + (d == 2 ? 1 : d == 3 ? -1 : 0);
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h || checked[ny * w + nx] || !isGround(in.getRGB(nx, ny), ground)) continue;
                    checked[ny * w + nx] = true;
                    p.add(new int[]{nx, ny});
                }
            }
            if (patch.size() >= 200) { q.addAll(patch); fill(in, bg, q, white); }
        }

        int wb = (int) Math.round(white);
        int whiteRgb = wb << 16 | wb << 8 | wb;
        BufferedImage cut = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int rgb = in.getRGB(x, y);
            if (!bg[y * w + x]) { cut.setRGB(x, y, 0xFF000000 | (rgb & 0xFFFFFF)); continue; }
            // The border's soft edge is a pixel or two wide; light haze further out is ground.
            if (!nearSticker(bg, w, h, x, y, 2)) continue;
            // Part ground (or shadow), part white border: keep only the white's share.
            double a = (luma(rgb) - ground - 6) / (white - ground - 6);
            if (a <= 0) continue;
            cut.setRGB(x, y, (int) Math.round(Math.min(1, a) * 255) << 24 | whiteRgb);
        }

        // A sticker may reach over its grid line, or come in pieces (a sun's rays): each piece
        // goes to the cell its centre is in.
        int[] cellOf = new int[w * h];
        java.util.Arrays.fill(cellOf, -1);
        int[] l = new int[cols * rows], r = new int[cols * rows], t = new int[cols * rows], b = new int[cols * rows];
        java.util.Arrays.fill(l, w); java.util.Arrays.fill(t, h); java.util.Arrays.fill(r, -1); java.util.Arrays.fill(b, -1);
        boolean[] seen = new boolean[w * h];
        for (int start = 0; start < w * h; start++) {
            if (seen[start] || cut.getRGB(start % w, start / w) >>> 24 == 0) continue;
            java.util.List<Integer> piece = new java.util.ArrayList<>();
            int pl = w, pr = -1, pt = h, pb = -1;
            ArrayDeque<Integer> stack = new ArrayDeque<>();
            stack.push(start);
            seen[start] = true;
            while (!stack.isEmpty()) {
                int i = stack.pop(), x = i % w, y = i / w;
                piece.add(i);
                pl = Math.min(pl, x); pr = Math.max(pr, x); pt = Math.min(pt, y); pb = Math.max(pb, y);
                for (int d = 0; d < 4; d++) {
                    int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), ny = y + (d == 2 ? 1 : d == 3 ? -1 : 0);
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                    int j = ny * w + nx;
                    if (!seen[j] && cut.getRGB(nx, ny) >>> 24 != 0) { seen[j] = true; stack.push(j); }
                }
            }
            if (piece.size() < 30) continue; // a speck
            int cell = Math.min(rows - 1, (pt + pb) / 2 * rows / h) * cols + Math.min(cols - 1, (pl + pr) / 2 * cols / w);
            for (int i : piece) cellOf[i] = cell;
            l[cell] = Math.min(l[cell], pl); r[cell] = Math.max(r[cell], pr); t[cell] = Math.min(t[cell], pt); b[cell] = Math.max(b[cell], pb);
        }

        for (int cell = 0; cell < cols * rows; cell++) {
            int n = cell + 1;
            if (r[cell] < 0) { System.out.println("cell " + n + ": empty"); continue; }
            int cw = r[cell] - l[cell] + 1, ch = b[cell] - t[cell] + 1;
            int side = box > 0 ? box : (int) Math.ceil(Math.max(cw, ch) * 1.06);
            if (Math.max(cw, ch) > side) System.out.printf("cell %d is %dx%d, larger than the box%n", n, cw, ch);
            BufferedImage sticker = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < ch; y++) for (int x = 0; x < cw; x++) {
                int i = (t[cell] + y) * w + l[cell] + x;
                if (cellOf[i] == cell) sticker.setRGB(x, y, cut.getRGB(l[cell] + x, t[cell] + y));
            }
            BufferedImage square = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB_PRE);
            var g = square.createGraphics();
            g.drawImage(sticker, (side - cw) / 2, (side - ch) / 2, null);
            g.dispose();
            ImageIO.write(scale(square, size), "png", new File(prefix + n + ".png"));
            System.out.printf("cell %d: %dx%d at (%d,%d)%n", n, cw, ch, l[cell], t[cell]);
        }
    }

    /** Marks as ground everything grey reachable from [q] without crossing white or colour. */
    private static void fill(BufferedImage in, boolean[] bg, ArrayDeque<int[]> q, double white) {
        int w = in.getWidth(), h = in.getHeight();
        while (!q.isEmpty()) {
            int[] p = q.poll();
            int x = p[0], y = p[1];
            if (x < 0 || y < 0 || x >= w || y >= h || bg[y * w + x]) continue;
            int rgb = in.getRGB(x, y);
            if (spread(rgb) > NEUTRAL || luma(rgb) >= white - 4) continue;
            bg[y * w + x] = true;
            q.add(new int[]{x + 1, y}); q.add(new int[]{x - 1, y}); q.add(new int[]{x, y + 1}); q.add(new int[]{x, y - 1});
        }
    }

    private static boolean nearSticker(boolean[] bg, int w, int h, int x, int y, int reach) {
        for (int dy = -reach; dy <= reach; dy++) for (int dx = -reach; dx <= reach; dx++) {
            int nx = x + dx, ny = y + dy;
            if (nx >= 0 && ny >= 0 && nx < w && ny < h && !bg[ny * w + nx]) return true;
        }
        return false;
    }

    private static boolean isGround(int rgb, double ground) {
        return spread(rgb) <= NEUTRAL && Math.abs(luma(rgb) - ground) < 8;
    }

    /** The ground's brightness, read at the four corners. */
    private static double groundOf(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        return (luma(img.getRGB(4, 4)) + luma(img.getRGB(w - 5, 4)) + luma(img.getRGB(4, h - 5)) + luma(img.getRGB(w - 5, h - 5))) / 4;
    }

    /** The border's white: the brightest common neutral value on the sheet. */
    private static double whiteOf(BufferedImage img, double ground) {
        int[] count = new int[256];
        for (int y = 0; y < img.getHeight(); y += 2) for (int x = 0; x < img.getWidth(); x += 2) {
            int rgb = img.getRGB(x, y);
            if (spread(rgb) <= NEUTRAL) count[(int) Math.round(luma(rgb))]++;
        }
        int best = 255;
        for (int v = 255; v > ground + 60; v--) if (count[v] > count[best]) best = v;
        return best;
    }

    private static int spread(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
    }

    private static double luma(int rgb) {
        return 0.299 * ((rgb >> 16) & 255) + 0.587 * ((rgb >> 8) & 255) + 0.114 * (rgb & 255);
    }

    private static BufferedImage scale(BufferedImage src, int size) {
        BufferedImage img = src;
        while (img.getWidth() / 2 >= size) img = resize(img, img.getWidth() / 2);
        BufferedImage pre = img.getWidth() == size ? img : resize(img, size);
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        g.drawImage(pre, 0, 0, null);
        g.dispose();
        return out;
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
}
