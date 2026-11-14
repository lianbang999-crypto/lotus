import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.Arrays;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * Lifts a mural fragment off the old paper it was painted on (ChatGPT's 十二月花, `daily_mural_*`), so that in the
 * app it lies on the app's own painted wall, in the light and in the dark.
 *
 *   java tools/art/Fragments.java <in.jpg> <out-name> [tolerance]
 *
 * The paper's colour is read from the picture's two sides. From the edges inwards, every pixel near that colour and
 * joined to the edge is paper (the fragment's own pale plaster stops the fill at its border); near the border the
 * fragment fades in over a few steps of colour, so its broken edge stays soft. The fragment is cut to what it covers
 * and written as two files: `<out-name>.jpg`, its colours (the paper under it filled flat, for a small file), and
 * `<out-name>_mask.png`, its shape as alpha alone. The app joins the two once when it loads them.
 */
public class Fragments {
    public static void main(String[] args) throws Exception {
        BufferedImage in = ImageIO.read(new File(args[0]));
        String out = args[1];
        int tol = args.length > 2 ? Integer.parseInt(args[2]) : 26;
        int w = in.getWidth(), h = in.getHeight();
        int[] px = in.getRGB(0, 0, w, h, null, 0, w);

        // The paper: the median of the outer eighth on either side.
        int side = w / 8;
        int n = 0;
        int[][] ch = new int[3][side * 2 * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (x >= side && x < w - side) continue;
                int c = px[y * w + x];
                ch[0][n] = (c >> 16) & 255;
                ch[1][n] = (c >> 8) & 255;
                ch[2][n] = c & 255;
                n++;
            }
        }
        int[] paper = new int[3];
        for (int k = 0; k < 3; k++) {
            int[] a = Arrays.copyOf(ch[k], n);
            Arrays.sort(a);
            paper[k] = a[n / 2];
        }

        // Distance of each pixel from the paper.
        int[] dist = new int[w * h];
        for (int i = 0; i < w * h; i++) {
            int c = px[i];
            int dr = ((c >> 16) & 255) - paper[0], dg = ((c >> 8) & 255) - paper[1], db = (c & 255) - paper[2];
            dist[i] = (int) Math.sqrt(dr * dr * 0.9 + dg * dg * 1.2 + db * db * 0.9);
        }

        // Paper is what is near the paper's colour and joined to the edge.
        boolean[] ground = new boolean[w * h];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int x = 0; x < w; x++) { seed(q, ground, dist, x, tol); seed(q, ground, dist, (h - 1) * w + x, tol); }
        for (int y = 0; y < h; y++) { seed(q, ground, dist, y * w, tol); seed(q, ground, dist, y * w + w - 1, tol); }
        while (!q.isEmpty()) {
            int i = q.poll();
            int x = i % w, y = i / w;
            if (x > 0) seed(q, ground, dist, i - 1, tol);
            if (x < w - 1) seed(q, ground, dist, i + 1, tol);
            if (y > 0) seed(q, ground, dist, i - w, tol);
            if (y < h - 1) seed(q, ground, dist, i + w, tol);
        }

        // The paper's own faint clouds and fibres leave small islands; the fragment is the largest piece.
        int[] label = new int[w * h];
        int best = 0, bestSize = 0, next = 0;
        for (int s = 0; s < w * h; s++) {
            if (ground[s] || label[s] != 0) continue;
            next++;
            int size = 0;
            q.add(s);
            label[s] = next;
            while (!q.isEmpty()) {
                int i = q.poll();
                size++;
                int x = i % w, y = i / w;
                int[] near = { x > 0 ? i - 1 : -1, x < w - 1 ? i + 1 : -1, y > 0 ? i - w : -1, y < h - 1 ? i + w : -1 };
                for (int j : near) if (j >= 0 && !ground[j] && label[j] == 0) { label[j] = next; q.add(j); }
            }
            if (size > bestSize) { bestSize = size; best = next; }
        }
        for (int i = 0; i < w * h; i++) if (label[i] != best) ground[i] = true;

        // Alpha: the fragment whole, its edge feathered over two pixels.
        float[] a = new float[w * h];
        for (int i = 0; i < w * h; i++) a[i] = ground[i] ? 0f : 1f;
        a = blur(blur(a, w, h), w, h);

        // What the fragment covers, with a little room.
        int x0 = w, y0 = h, x1 = 0, y1 = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (a[y * w + x] > 0.5f) {
            x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
        }
        int pad = 6;
        x0 = Math.max(0, x0 - pad); y0 = Math.max(0, y0 - pad); x1 = Math.min(w - 1, x1 + pad); y1 = Math.min(h - 1, y1 + pad);
        int cw = x1 - x0 + 1, chh = y1 - y0 + 1;

        BufferedImage color = new BufferedImage(cw, chh, BufferedImage.TYPE_INT_RGB);
        BufferedImage mask = new BufferedImage(cw, chh, BufferedImage.TYPE_INT_ARGB);
        int flat = (paper[0] << 16) | (paper[1] << 8) | paper[2];
        for (int y = 0; y < chh; y++) for (int x = 0; x < cw; x++) {
            int i = (y + y0) * w + (x + x0);
            int al = Math.round(a[i] * 255);
            color.setRGB(x, y, al == 0 ? flat : px[i] & 0xFFFFFF);
            mask.setRGB(x, y, al << 24);
        }
        writeJpeg(color, new File(out + ".jpg"), 0.86f);
        ImageIO.write(mask, "png", new File(out + "_mask.png"));
        System.out.printf("%s paper=#%02X%02X%02X fragment %dx%d at %d,%d%n", out, paper[0], paper[1], paper[2], cw, chh, x0, y0);
    }

    private static void seed(ArrayDeque<Integer> q, boolean[] ground, int[] dist, int i, int tol) {
        if (ground[i] || dist[i] > tol) return;
        ground[i] = true;
        q.add(i);
    }

    private static float[] blur(float[] a, int w, int h) {
        float[] b = new float[a.length];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float s = 0; int c = 0;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                int xx = x + dx, yy = y + dy;
                if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
                s += a[yy * w + xx]; c++;
            }
            b[y * w + x] = s / c;
        }
        return b;
    }

    private static void writeJpeg(BufferedImage img, File f, float quality) throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam p = writer.getDefaultWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(quality);
        try (ImageOutputStream s = ImageIO.createImageOutputStream(f)) {
            writer.setOutput(s);
            writer.write(null, new IIOImage(img, null, null), p);
        }
        writer.dispose();
    }
}
