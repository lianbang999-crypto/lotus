import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Lifts a sheet of pictures drawn on a plain mid-grey ground onto transparency and saves each
 * picture on its own, for the website's ornaments (drawn on grey so their cream fills survive).
 *
 *   java tools/art/Pieces.java <sheet.png> <out-prefix> [pad] [ink|colour] [one]
 *
 * With [ink] the sheet is line art in one dark colour on white: every pixel's darkness becomes its
 * opacity and its colour black, so the white inside closed shapes goes clear too and the app can
 * tint the line to its own ink. With [one] everything drawn is kept as a single picture (for an
 * ornament whose thin parts do not touch, cropped from its sheet first).
 *
 * From the edges inwards, every pixel joined to the ground that is near the ground's own grey
 * goes clear; a pixel between the ground and the drawing (the anti-aliased edge) keeps the
 * drawing's colour at the strength it differs from the ground. What is left falls into separate
 * pieces; tiny specks (under 1/2000 of the sheet) join the nearest piece or are dropped. Each
 * piece is cropped with [pad] pixels (default 12) free all round and saved as
 * <out-prefix>1.png, 2.png … from top to bottom, left to right.
 */
public class Pieces {
    public static void main(String[] args) throws Exception {
        BufferedImage in = ImageIO.read(new File(args[0]));
        String prefix = args[1];
        int pad = args.length > 2 ? Integer.parseInt(args[2]) : 12;
        boolean ink = args.length > 3 && args[3].equals("ink");
        boolean one = args.length > 4 && args[4].equals("one");
        int w = in.getWidth(), h = in.getHeight();

        // The ground is the median of the border pixels.
        List<Integer> border = new ArrayList<>();
        for (int x = 0; x < w; x++) { border.add(in.getRGB(x, 0)); border.add(in.getRGB(x, h - 1)); }
        for (int y = 0; y < h; y++) { border.add(in.getRGB(0, y)); border.add(in.getRGB(w - 1, y)); }
        int[] g = median(border);

        // Alpha by how far each pixel is from the ground; near enough and joined to the edge is clear.
        float[] alpha = new float[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) alpha[y * w + x] = -1;
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int x = 0; x < w; x++) { q.add(new int[] {x, 0}); q.add(new int[] {x, h - 1}); }
        for (int y = 0; y < h; y++) { q.add(new int[] {0, y}); q.add(new int[] {w - 1, y}); }
        while (!q.isEmpty()) {
            int[] p = q.poll();
            int x = p[0], y = p[1];
            if (x < 0 || y < 0 || x >= w || y >= h || alpha[y * w + x] >= 0) continue;
            double d = dist(in.getRGB(x, y), g);
            if (d < 14) {
                alpha[y * w + x] = 0;
                q.add(new int[] {x + 1, y}); q.add(new int[] {x - 1, y});
                q.add(new int[] {x, y + 1}); q.add(new int[] {x, y - 1});
            } else {
                alpha[y * w + x] = (float) Math.min(1, (d - 14) / 46);
            }
        }
        if (ink) {
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int p = in.getRGB(x, y);
                int lum = (((p >> 16) & 255) * 299 + ((p >> 8) & 255) * 587 + (p & 255) * 114) / 1000;
                alpha[y * w + x] = (float) Math.max(0, Math.min(1, (235 - lum) / 175.0));
            }
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float a = alpha[y * w + x];
                if (a < 0) a = 1;
                if (ink) {
                    out.setRGB(x, y, Math.round(a * 255) << 24);
                    continue;
                }
                int p = in.getRGB(x, y);
                int r = unmix((p >> 16) & 255, g[0], a), gg = unmix((p >> 8) & 255, g[1], a), b = unmix(p & 255, g[2], a);
                out.setRGB(x, y, (Math.round(a * 255) << 24) | (r << 16) | (gg << 8) | b);
                alpha[y * w + x] = a;
            }
        }

        // Pieces: joined opaque-enough pixels, each with its bounds.
        int[] label = new int[w * h];
        List<int[]> boxes = new ArrayList<>();
        for (int i = 0; i < w * h; i++) {
            if (label[i] != 0 || alpha[i] < 0.2f) continue;
            int id = boxes.size() + 1, count = 0;
            int[] box = {w, h, 0, 0, 0};
            q.add(new int[] {i % w, i / w});
            label[i] = id;
            while (!q.isEmpty()) {
                int[] p = q.poll();
                int x = p[0], y = p[1];
                count++;
                box[0] = Math.min(box[0], x); box[1] = Math.min(box[1], y);
                box[2] = Math.max(box[2], x); box[3] = Math.max(box[3], y);
                for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                    int j = ny * w + nx;
                    if (label[j] == 0 && alpha[j] >= 0.2f) { label[j] = id; q.add(new int[] {nx, ny}); }
                }
            }
            box[4] = count;
            boxes.add(box);
        }
        int min = w * h / 2000;
        List<int[]> big = new ArrayList<>();
        for (int[] b : boxes) if (b[4] >= min) big.add(b);
        // A speck near a piece (steam, a petal) widens that piece's box.
        for (int[] s : boxes) {
            if (s[4] >= min) continue;
            for (int[] b : big) {
                if (s[0] > b[2] + 40 || s[2] < b[0] - 40 || s[1] > b[3] + 40 || s[3] < b[1] - 40) continue;
                b[0] = Math.min(b[0], s[0]); b[1] = Math.min(b[1], s[1]);
                b[2] = Math.max(b[2], s[2]); b[3] = Math.max(b[3], s[3]);
                break;
            }
        }
        if (one && !big.isEmpty()) {
            int[] all = big.get(0).clone();
            for (int[] b : big) {
                all[0] = Math.min(all[0], b[0]); all[1] = Math.min(all[1], b[1]);
                all[2] = Math.max(all[2], b[2]); all[3] = Math.max(all[3], b[3]);
            }
            big = new ArrayList<>(List.of(all));
        }
        int rowH = h / 6;
        big.sort((a, b) -> a[1] / rowH != b[1] / rowH ? a[1] / rowH - b[1] / rowH : a[0] - b[0]);
        int n = 0;
        for (int[] b : big) {
            int x0 = Math.max(0, b[0] - pad), y0 = Math.max(0, b[1] - pad);
            int x1 = Math.min(w - 1, b[2] + pad), y1 = Math.min(h - 1, b[3] + pad);
            BufferedImage piece = out.getSubimage(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
            File f = new File(prefix + (++n) + ".png");
            ImageIO.write(piece, "png", f);
            System.out.println(f + " " + piece.getWidth() + "x" + piece.getHeight());
        }
    }

    /** The drawing's own colour, from a pixel that is [a] drawing over the ground. */
    private static int unmix(int c, int ground, float a) {
        if (a <= 0) return 0;
        return Math.max(0, Math.min(255, Math.round((c - (1 - a) * ground) / a)));
    }

    private static double dist(int p, int[] g) {
        int r = ((p >> 16) & 255) - g[0], gg = ((p >> 8) & 255) - g[1], b = (p & 255) - g[2];
        return Math.sqrt(r * r + gg * gg + b * b);
    }

    private static int[] median(List<Integer> ps) {
        int[][] c = new int[3][ps.size()];
        for (int i = 0; i < ps.size(); i++) {
            int p = ps.get(i);
            c[0][i] = (p >> 16) & 255; c[1][i] = (p >> 8) & 255; c[2][i] = p & 255;
        }
        int[] m = new int[3];
        for (int k = 0; k < 3; k++) { java.util.Arrays.sort(c[k]); m[k] = c[k][c[k].length / 2]; }
        return m;
    }
}
