import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Mechanical extraction of an evenly spaced icon sheet drawn on near-white.
 *
 * java ExtractIcons.java <sheet> <prefix> <cols> <rows> [size=192] [color|mono] [foreground=34383D]
 *
 * All cells use one scale: the sheet's longest visible bound occupies 82% of the output.
 * Each visible bound is centred separately; paired states therefore share scale and centre.
 * color removes near-white everywhere, including closed holes, and unmattes edge pixels.
 * mono solves coverage against the stated foreground and white, then writes a black tint mask.
 * Mono components are assigned by their centre on the full sheet, so a stroke crossing a grid
 * line is kept whole. Isolated components smaller than 8 source pixels are discarded as specks.
 * No vector tracing, redrawing or changes to the source file take place.
 */
public class ExtractIcons {
    record Bounds(int left, int top, int right, int bottom) {
        int width() { return right - left + 1; }
        int height() { return bottom - top + 1; }
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 4 || args.length > 7)
            throw new IllegalArgumentException("Usage: <sheet> <prefix> <cols> <rows> [size=192] [color|mono] [foreground=34383D]");
        BufferedImage input = ImageIO.read(Path.of(args[0]).toFile());
        if (input == null) throw new IllegalArgumentException("ImageIO could not read the source");
        int cols = Integer.parseInt(args[2]), rows = Integer.parseInt(args[3]);
        int size = args.length > 4 ? Integer.parseInt(args[4]) : 192;
        String mode = args.length > 5 ? args[5] : "color";
        if (cols < 1 || rows < 1 || size < 1 || !List.of("color", "mono").contains(mode))
            throw new IllegalArgumentException("Invalid grid, size or mode");
        int foreground = Integer.parseInt(args.length > 6 ? args[6].replace("#", "") : "34383D", 16);
        List<BufferedImage> cells = new ArrayList<>();
        List<Bounds> bounds = new ArrayList<>();
        if (mode.equals("mono")) {
            monoCells(input, cols, rows, foreground, cells, bounds);
        } else for (int row = 0; row < rows; row++) for (int col = 0; col < cols; col++) {
            int x0 = col * input.getWidth() / cols, x1 = (col + 1) * input.getWidth() / cols;
            int y0 = row * input.getHeight() / rows, y1 = (row + 1) * input.getHeight() / rows;
            BufferedImage source = input.getSubimage(x0, y0, x1 - x0, y1 - y0);
            BufferedImage cell = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
            int left = source.getWidth(), top = source.getHeight(), right = -1, bottom = -1;
            for (int y = 0; y < source.getHeight(); y++) for (int x = 0; x < source.getWidth(); x++) {
                int value = color(source, x, y);
                cell.setRGB(x, y, value);
                if ((value >>> 24) >= 8) {
                    left = Math.min(left, x); top = Math.min(top, y);
                    right = Math.max(right, x); bottom = Math.max(bottom, y);
                }
            }
            if (right < left) throw new IllegalArgumentException("Empty cell " + (cells.size() + 1));
            Bounds box = new Bounds(Math.max(0, left - 1), Math.max(0, top - 1),
                Math.min(cell.getWidth() - 1, right + 1), Math.min(cell.getHeight() - 1, bottom + 1));
            cells.add(cell); bounds.add(box);
        }
        int longest = bounds.stream().mapToInt(box -> Math.max(box.width(), box.height())).max().orElseThrow();
        int commonSide = (int) Math.ceil(longest / 0.82);
        Path parent = Path.of(args[1] + "1.png").toAbsolutePath().getParent();
        Files.createDirectories(parent);
        // Refuse a partial overwrite of an earlier export.
        for (int i = 0; i < cells.size(); i++) {
            if (Files.exists(Path.of(args[1] + (i + 1) + ".png")))
                throw new IllegalArgumentException("Output already exists: " + args[1] + (i + 1) + ".png");
        }
        for (int i = 0; i < cells.size(); i++) {
            Bounds box = bounds.get(i);
            BufferedImage square = new BufferedImage(commonSide, commonSide, BufferedImage.TYPE_INT_ARGB_PRE);
            var g = square.createGraphics();
            g.drawImage(cells.get(i).getSubimage(box.left(), box.top(), box.width(), box.height()),
                (commonSide - box.width()) / 2, (commonSide - box.height()) / 2, null);
            g.dispose();
            BufferedImage output = scale(square, size);
            if (!ImageIO.write(output, "png", Path.of(args[1] + (i + 1) + ".png").toFile()))
                throw new IllegalStateException("No PNG writer");
            System.out.printf("cell %d: %dx%d, common side %d, %s%n", i + 1, box.width(), box.height(), commonSide, mode);
        }
    }

    private static void monoCells(BufferedImage input, int cols, int rows, int foreground,
                                  List<BufferedImage> cells, List<Bounds> bounds) {
        int width = input.getWidth(), height = input.getHeight(), count = cols * rows;
        int[] pixels = new int[width * height], cellOf = new int[pixels.length];
        Arrays.fill(cellOf, -1);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++)
            pixels[y * width + x] = mono(input.getRGB(x, y), foreground);
        boolean[] seen = new boolean[pixels.length];
        int[] left = new int[count], top = new int[count], right = new int[count], bottom = new int[count];
        Arrays.fill(left, width); Arrays.fill(top, height);
        Arrays.fill(right, -1); Arrays.fill(bottom, -1);
        for (int start = 0; start < pixels.length; start++) {
            if (seen[start] || pixels[start] >>> 24 == 0) continue;
            List<Integer> piece = new ArrayList<>();
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            int l = width, t = height, r = -1, b = -1;
            seen[start] = true; queue.add(start);
            while (!queue.isEmpty()) {
                int pixel = queue.removeFirst(), x = pixel % width, y = pixel / width;
                piece.add(pixel);
                l = Math.min(l, x); t = Math.min(t, y); r = Math.max(r, x); b = Math.max(b, y);
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue;
                    int neighbor = ny * width + nx;
                    if (!seen[neighbor] && pixels[neighbor] >>> 24 != 0) {
                        seen[neighbor] = true; queue.add(neighbor);
                    }
                }
            }
            if (piece.size() < 8) continue;
            int col = Math.min(cols - 1, (l + r) / 2 * cols / width);
            int row = Math.min(rows - 1, (t + b) / 2 * rows / height), cell = row * cols + col;
            for (int pixel : piece) cellOf[pixel] = cell;
            left[cell] = Math.min(left[cell], l); top[cell] = Math.min(top[cell], t);
            right[cell] = Math.max(right[cell], r); bottom[cell] = Math.max(bottom[cell], b);
        }
        for (int cell = 0; cell < count; cell++) {
            if (right[cell] < left[cell]) throw new IllegalArgumentException("Empty mono cell " + (cell + 1));
            int w = right[cell] - left[cell] + 1, h = bottom[cell] - top[cell] + 1;
            BufferedImage art = new BufferedImage(w + 2, h + 2, BufferedImage.TYPE_INT_ARGB);
            for (int y = top[cell]; y <= bottom[cell]; y++) for (int x = left[cell]; x <= right[cell]; x++) {
                int pixel = y * width + x;
                if (cellOf[pixel] == cell) art.setRGB(x - left[cell] + 1, y - top[cell] + 1, pixels[pixel]);
            }
            cells.add(art); bounds.add(new Bounds(0, 0, w + 1, h + 1));
        }
    }

    private static int mono(int argb, int foreground) {
        int rgb = onWhite(argb);
        if (nearWhite(rgb)) return 0;
        double numerator = 0, denominator = 0;
        for (int shift : new int[]{16, 8, 0}) {
            double d = 255 - ((foreground >> shift) & 255);
            numerator += (255 - ((rgb >> shift) & 255)) * d;
            denominator += d * d;
        }
        double alpha = Math.min(1, numerator / Math.max(1, denominator));
        if (alpha < 0.025) return 0;
        if (alpha > 0.985) alpha = 1;
        return (int) Math.round(alpha * 255) << 24;
    }

    private static int color(BufferedImage source, int x, int y) {
        int rgb = onWhite(source.getRGB(x, y));
        if (nearWhite(rgb)) return 0;
        boolean edge = false;
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
            int nx = x + dx, ny = y + dy;
            if (nx < 0 || ny < 0 || nx >= source.getWidth() || ny >= source.getHeight()
                || nearWhite(onWhite(source.getRGB(nx, ny)))) edge = true;
        }
        if (!edge) return 0xFF000000 | rgb;
        // Only a narrow edge is unmatted. A nearby darker colour is accepted when it and
        // white reconstruct the observed pixel; coloured interiors retain their original RGB.
        int best = rgb;
        double bestAlpha = 1, bestContrast = contrast(rgb);
        for (int dy = -3; dy <= 3; dy++) for (int dx = -3; dx <= 3; dx++) {
            int nx = x + dx, ny = y + dy;
            if (nx < 0 || ny < 0 || nx >= source.getWidth() || ny >= source.getHeight()) continue;
            int candidate = onWhite(source.getRGB(nx, ny));
            double c = contrast(candidate);
            if (c <= bestContrast) continue;
            double num = 0, den = 0;
            for (int shift : new int[]{16, 8, 0}) {
                double d = 255 - ((candidate >> shift) & 255);
                num += (255 - ((rgb >> shift) & 255)) * d;
                den += d * d;
            }
            double alpha = Math.min(1, num / Math.max(1, den)), error = 0;
            for (int shift : new int[]{16, 8, 0}) {
                double reconstructed = 255 + alpha * (((candidate >> shift) & 255) - 255);
                error += Math.pow(reconstructed - ((rgb >> shift) & 255), 2);
            }
            if (error <= 48 && alpha >= 0.025) {
                best = candidate; bestAlpha = alpha; bestContrast = c;
            }
        }
        return (int) Math.round(bestAlpha * 255) << 24 | best;
    }

    private static boolean nearWhite(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        int low = Math.min(r, Math.min(g, b)), high = Math.max(r, Math.max(g, b));
        return low >= 242 && high - low <= 12;
    }

    private static double contrast(int rgb) {
        return 255 - Math.min((rgb >> 16) & 255, Math.min((rgb >> 8) & 255, rgb & 255));
    }

    private static int onWhite(int argb) {
        double alpha = (argb >>> 24) / 255.0;
        int out = 0;
        for (int shift : new int[]{16, 8, 0}) {
            int c = (int) Math.round(255 + alpha * (((argb >> shift) & 255) - 255));
            out |= c << shift;
        }
        return out;
    }

    private static BufferedImage scale(BufferedImage input, int size) {
        while (input.getWidth() / 2 >= size) input = resize(input, input.getWidth() / 2);
        return input.getWidth() == size ? input : resize(input, size);
    }

    private static BufferedImage resize(BufferedImage input, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(input, 0, 0, size, size, null); g.dispose();
        return out;
    }
}
