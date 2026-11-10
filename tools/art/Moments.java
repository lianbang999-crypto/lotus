import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import javax.imageio.ImageIO;

/**
 * Cuts a sheet of 蓮寶's sticker moments, drawn on a flat mid-grey ground, into one transparent
 * picture each. The ground is grey so a white robe or a page can touch it and still stay white.
 *
 *   java tools/art/Moments.java <sheet.png> <out-dir> <cols> <rows> <size> name1 name2 ...
 *
 * The ground is every sizeable patch of the corner's own grey (the band of grey-ish pixels between
 * a dark line and a white fill is too thin to count). A pixel beside it that is darker than the ground
 * is the edge of a line: it keeps the line's colour, at the strength it differs from the ground.
 * What is left falls into pieces, and each piece, floating petals and raindrops too, goes to the grid
 * cell its middle lies in, so a sticker that crosses a cell's edge stays whole and leaves nothing in
 * its neighbour. Each is trimmed and centred on a square, scaled by halves to [size]. A name of "-" skips that cell.
 */
public class Moments {
    private static final int NEAR = 22;

    public static void main(String[] args) throws Exception {
        BufferedImage in = ImageIO.read(new File(args[0]));
        File dir = new File(args[1]);
        int cols = Integer.parseInt(args[2]), rows = Integer.parseInt(args[3]), size = Integer.parseInt(args[4]);
        int w = in.getWidth(), h = in.getHeight();
        int g = in.getRGB(4, 4);
        int gr = (g >> 16) & 255, gg = (g >> 8) & 255, gb = g & 255;
        boolean[] near = new boolean[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = in.getRGB(x, y);
            near[y * w + x] = Math.abs(((p >> 16) & 255) - gr) < NEAR && Math.abs(((p >> 8) & 255) - gg) < NEAR && Math.abs((p & 255) - gb) < NEAR;
        }
        // Keep only what a 5x5 window fits in, grown back: thin bands along lines are not ground.
        boolean[] seed = new boolean[w * h];
        for (int y = 2; y < h - 2; y++) for (int x = 2; x < w - 2; x++) {
            boolean all = true;
            for (int dy = -2; dy <= 2 && all; dy++) for (int dx = -2; dx <= 2 && all; dx++) all = near[(y + dy) * w + x + dx];
            seed[y * w + x] = all;
        }
        boolean[] ground = new boolean[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (!near[y * w + x]) continue;
            boolean hit = false;
            for (int dy = -3; dy <= 3 && !hit; dy++) for (int dx = -3; dx <= 3 && !hit; dx++) {
                int nx = x + dx, ny = y + dy;
                hit = nx >= 0 && ny >= 0 && nx < w && ny < h && seed[ny * w + nx];
            }
            ground[y * w + x] = hit;
        }
        // The line's colour, taken from the darkest pixels drawn.
        long lr = 0, lg = 0, lb = 0, ln = 0;
        for (int i = 0; i < w * h; i++) {
            int p = in.getRGB(i % w, i / w);
            int v = ((p >> 16) & 255) + ((p >> 8) & 255) + (p & 255);
            if (v < 240) { lr += (p >> 16) & 255; lg += (p >> 8) & 255; lb += p & 255; ln++; }
        }
        int ir = (int) (lr / Math.max(1, ln)), ig = (int) (lg / Math.max(1, ln)), ib = (int) (lb / Math.max(1, ln));
        int span = Math.max(1, (gr + gg + gb) - (ir + ig + ib));
        System.out.printf("ground %06x line %02x%02x%02x%n", g & 0xFFFFFF, ir, ig, ib);

        BufferedImage lifted = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (ground[y * w + x]) continue;
            int p = in.getRGB(x, y);
            boolean beside = false;
            for (int dy = -2; dy <= 2 && !beside; dy++) for (int dx = -2; dx <= 2 && !beside; dx++) {
                int nx = x + dx, ny = y + dy;
                beside = nx >= 0 && ny >= 0 && nx < w && ny < h && ground[ny * w + nx];
            }
            int v = ((p >> 16) & 255) + ((p >> 8) & 255) + (p & 255);
            int spread = Math.max((p >> 16) & 255, Math.max((p >> 8) & 255, p & 255)) - Math.min((p >> 16) & 255, Math.min((p >> 8) & 255, p & 255));
            if (beside && v < gr + gg + gb + 12 && spread < 60) {
                int a = Math.max(0, Math.min(255, ((gr + gg + gb) - v) * 255 / span));
                lifted.setRGB(x, y, (a << 24) | (ir << 16) | (ig << 8) | ib);
            } else {
                lifted.setRGB(x, y, 0xFF000000 | (p & 0xFFFFFF));
            }
        }

        // Pieces, each to the cell its middle lies in.
        int cw = w / cols, ch = h / rows;
        int[] owner = new int[w * h];
        java.util.Arrays.fill(owner, -1);
        int[] label = new int[w * h];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        int[][] box = new int[cols * rows][];
        for (int s = 0; s < w * h; s++) {
            if (label[s] != 0 || (lifted.getRGB(s % w, s / w) >>> 24) < 40) continue;
            java.util.ArrayList<Integer> piece = new java.util.ArrayList<>();
            q.add(s);
            label[s] = 1;
            long sx = 0, sy = 0;
            while (!q.isEmpty()) {
                int i = q.poll();
                piece.add(i);
                int x = i % w, y = i / w;
                sx += x;
                sy += y;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue;
                    int j = ny * w + nx;
                    if (label[j] == 0 && (lifted.getRGB(nx, ny) >>> 24) >= 40) { label[j] = 1; q.add(j); }
                }
            }
            if (piece.size() < 12) continue;
            int cell = Math.min(rows - 1, (int) (sy / piece.size()) / ch) * cols + Math.min(cols - 1, (int) (sx / piece.size()) / cw);
            for (int i : piece) {
                owner[i] = cell;
                int x = i % w, y = i / w;
                if (box[cell] == null) box[cell] = new int[]{x, y, x, y};
                else {
                    box[cell][0] = Math.min(box[cell][0], x);
                    box[cell][1] = Math.min(box[cell][1], y);
                    box[cell][2] = Math.max(box[cell][2], x);
                    box[cell][3] = Math.max(box[cell][3], y);
                }
            }
        }
        for (int c = 0; c < cols * rows && 5 + c < args.length; c++) {
            String name = args[5 + c];
            if (name.equals("-")) continue;
            if (box[c] == null) { System.out.println(name + ": empty"); continue; }
            int bw = box[c][2] - box[c][0] + 1, bh = box[c][3] - box[c][1] + 1, side = (int) Math.ceil(Math.max(bw, bh) * 1.04);
            BufferedImage out = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
            int ox = (side - bw) / 2 - box[c][0], oy = (side - bh) / 2 - box[c][1];
            // Soft edge pixels the piece test left out still belong to the sticker they touch.
            for (int y = Math.max(0, box[c][1] - 1); y <= Math.min(h - 1, box[c][3] + 1); y++) for (int x = Math.max(0, box[c][0] - 1); x <= Math.min(w - 1, box[c][2] + 1); x++) {
                int nx = x + ox, ny = y + oy;
                if (nx < 0 || ny < 0 || nx >= side || ny >= side) continue;
                boolean mine = owner[y * w + x] == c;
                if (!mine) for (int dy = -1; dy <= 1 && !mine; dy++) for (int dx = -1; dx <= 1 && !mine; dx++) {
                    int mx = x + dx, my = y + dy;
                    mine = mx >= 0 && my >= 0 && mx < w && my < h && owner[my * w + mx] == c;
                }
                if (mine) out.setRGB(nx, ny, lifted.getRGB(x, y));
            }
            BufferedImage small = out;
            for (int cur = side; cur > size; ) {
                int next = Math.max(size, cur / 2);
                BufferedImage s = new BufferedImage(next, next, BufferedImage.TYPE_INT_ARGB);
                var g2 = s.createGraphics();
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g2.drawImage(small, 0, 0, next, next, null);
                g2.dispose();
                small = s;
                cur = next;
            }
            ImageIO.write(small, "png", new File(dir, name + ".png"));
            System.out.println(name + " " + bw + "x" + bh);
        }
    }
}
