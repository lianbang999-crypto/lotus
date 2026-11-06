import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

/**
 * Read-only inspection of individual PNGs, with contact sheets written under preview/.
 * Run in Java 21 source-file mode so no .class files enter the project:
 *   java ExportPreview.java /absolute/path/to/dunhuang-stickers-20261102
 * Writes verification.json even when images fail; an image failure ends with a nonzero exit.
 * No source PNG is rewritten. Pixel sizes on size-check.png are literal image pixels, not dp.
 */
public class ExportPreview {
    private static final int EXPECTED = 20;
    private static final int PIXEL_SIZE = 192;
    private static final Color INK = new Color(0x302D2A);
    private static final Color MUTED = new Color(0x77716A);
    private static final Color FAIL = new Color(0xA42E27);
    private static final Color DARK = new Color(0x222426);
    private static final Font FONT = chooseFont();

    record StickerSpec(String name, String filename, int row, int col, String category) {}
    record Inspection(StickerSpec spec, BufferedImage image, Map<String, Object> report,
                      List<String> failures) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Usage: java ExportPreview.java <rootPath>");
        Path root = Path.of(args[0]).toAbsolutePath().normalize();
        List<StickerSpec> specs = readManifest(root.resolve("manifest.json"));
        Path individual = root.resolve("individual");
        List<String> actual = new ArrayList<>();
        if (Files.isDirectory(individual)) {
            try (var stream = Files.list(individual)) {
                stream.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .filter(n -> n.toLowerCase(Locale.ROOT).endsWith(".png"))
                    .sorted().forEach(actual::add);
            }
        }
        Set<String> expected = new HashSet<>();
        specs.forEach(s -> expected.add(s.filename()));
        List<String> extras = actual.stream().filter(n -> !expected.contains(n)).toList();
        List<Inspection> checks = new ArrayList<>();
        for (StickerSpec spec : specs) checks.add(inspect(individual.resolve(spec.filename()), spec));
        boolean passed = actual.size() == EXPECTED && extras.isEmpty()
            && checks.stream().allMatch(c -> c.failures().isEmpty());

        Path preview = root.resolve("preview");
        Files.createDirectories(preview);
        writePng(overview(checks), preview.resolve("overview.png"));
        writePng(sizeCheck(checks), preview.resolve("size-check.png"));

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("generatedAt", Instant.now().toString());
        report.put("verdict", passed ? "pass" : "fail");
        report.put("scope", "Direct PNG files in individual/; source PNGs are never changed.");
        report.put("expectedPngCount", EXPECTED);
        report.put("actualPngCount", actual.size());
        report.put("unexpectedPngFiles", extras);
        report.put("expectedDimensions", List.of(PIXEL_SIZE, PIXEL_SIZE));
        report.put("checks", checks.stream().map(Inspection::report).toList());
        report.put("previews", List.of("preview/overview.png", "preview/size-check.png"));
        report.put("limitations", List.of(
            "Names and row/column positions follow manifest.json; semantic correspondence requires visual review.",
            "Alpha and dimensions are measured; visual quality, small-size legibility and absence of gray fringes require visual review.",
            "Preview pixel sizes are literal pixels; Android dp-to-pixel conversion depends on device density.",
            "This verifies the design files only, not integration into the Android application."));
        Files.writeString(root.resolve("verification.json"), Json.write(report) + "\n", StandardCharsets.UTF_8);
        System.out.println((passed ? "PASS" : "FAIL") + ": " + root.resolve("verification.json"));
        if (!passed) throw new IllegalStateException("PNG verification failed; inspect verification.json and previews.");
    }

    private static Inspection inspect(Path path, StickerSpec spec) {
        Map<String, Object> report = new LinkedHashMap<>();
        List<String> failures = new ArrayList<>();
        report.put("name", spec.name());
        report.put("filename", spec.filename());
        report.put("row", spec.row());
        report.put("col", spec.col());
        report.put("category", spec.category());
        BufferedImage image = null;
        try {
            if (!Files.isRegularFile(path)) throw new IOException("Missing image");
            byte[] bytes = Files.readAllBytes(path);
            report.put("byteSize", bytes.length);
            report.put("sha256", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
            image = ImageIO.read(path.toFile());
            if (image == null) throw new IOException("ImageIO could not decode image");
            int w = image.getWidth(), h = image.getHeight();
            boolean hasAlpha = image.getColorModel().hasAlpha();
            long transparent = 0, partial = 0, opaque = 0, borderVisible = 0;
            int left = w, top = h, right = -1, bottom = -1, minAlpha = 255, maxAlpha = 0;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int a = image.getRGB(x, y) >>> 24;
                minAlpha = Math.min(minAlpha, a);
                maxAlpha = Math.max(maxAlpha, a);
                if (a == 0) transparent++; else if (a == 255) opaque++; else partial++;
                if (a > 0) {
                    left = Math.min(left, x); top = Math.min(top, y);
                    right = Math.max(right, x); bottom = Math.max(bottom, y);
                    if (x == 0 || y == 0 || x == w - 1 || y == h - 1) borderVisible++;
                }
            }
            report.put("width", w); report.put("height", h); report.put("hasAlphaChannel", hasAlpha);
            report.put("minAlpha", minAlpha); report.put("maxAlpha", maxAlpha);
            report.put("transparentPixels", transparent); report.put("partiallyTransparentPixels", partial);
            report.put("opaquePixels", opaque); report.put("nontransparentBorderPixels", borderVisible);
            report.put("nonempty", right >= 0);
            report.put("visibleBounds", right >= 0 ? List.of(left, top, right, bottom) : List.of());
            if (w != PIXEL_SIZE || h != PIXEL_SIZE) failures.add("Dimensions must be 192x192");
            if (!hasAlpha) failures.add("No alpha channel");
            if (transparent == 0) failures.add("No pixels with alpha 0");
            if (opaque == 0) failures.add("No pixels with alpha 255");
            if (right < 0) failures.add("Image is empty");
            if (borderVisible != 0) failures.add("Nontransparent pixels touch the image boundary");
        } catch (Exception e) {
            failures.add(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        report.put("passed", failures.isEmpty());
        report.put("failures", failures);
        return new Inspection(spec, image, report, failures);
    }

    private static BufferedImage overview(List<Inspection> checks) {
        int margin = 36, cellW = 240, cellH = 248, gap = 12, top = 112;
        BufferedImage canvas = canvas(1320, 1176, new Color(0xF6F3EE));
        Graphics2D g = graphics(canvas);
        text(g, "敦煌小日子 · 20 張貼紙", margin, 49, 30, INK);
        text(g, "花與雲 / 器物與日常 · 淺底總覽 · 圖案僅作縮放排版", margin, 80, 16, MUTED);
        for (int i = 0; i < checks.size(); i++) {
            Inspection c = checks.get(i);
            int x = margin + (c.spec().col() - 1) * (cellW + gap);
            int y = top + (c.spec().row() - 1) * (cellH + gap);
            g.setColor(Color.WHITE); g.fillRoundRect(x, y, cellW, cellH, 18, 18);
            drawArt(g, c, x + 40, y + 13, 160, Color.WHITE);
            centeredText(g, String.format(Locale.ROOT, "%02d  %s", i + 1, c.spec().name()),
                x + cellW / 2, y + 203, 20, INK);
            centeredText(g, c.failures().isEmpty() ? c.spec().category() : "檔案檢查未通過",
                x + cellW / 2, y + 229, 14, c.failures().isEmpty() ? MUTED : FAIL);
        }
        g.dispose();
        return canvas;
    }

    private static BufferedImage sizeCheck(List<Inspection> checks) {
        int width = 1340, top = 166, rowH = 82, height = top + EXPECTED * rowH + 68;
        int lightX = 226, darkX = 776, panelW = 520;
        int[] centers = {84, 260, 436}, sizes = {16, 24, 44};
        BufferedImage canvas = canvas(width, height, new Color(0xF6F3EE));
        Graphics2D g = graphics(canvas);
        text(g, "敦煌小日子 · 小尺寸與深淺底檢查", 36, 47, 28, INK);
        text(g, "每行為同一張圖；16 / 24 / 44px 均按實際像素繪製。請以 100% 檢視。", 36, 79, 16, MUTED);
        g.setColor(Color.WHITE); g.fillRect(lightX, 104, panelW, EXPECTED * rowH + top - 104);
        g.setColor(DARK); g.fillRect(darkX, 104, panelW, EXPECTED * rowH + top - 104);
        text(g, "名稱", 36, 142, 16, MUTED);
        for (int s = 0; s < sizes.length; s++) {
            centeredText(g, sizes[s] + "px · 淺底", lightX + centers[s], 143, 15, MUTED);
            centeredText(g, sizes[s] + "px · 深底", darkX + centers[s], 143, 15, new Color(0xD3D1CD));
        }
        for (int i = 0; i < checks.size(); i++) {
            Inspection c = checks.get(i);
            int y = top + i * rowH, cy = y + rowH / 2;
            text(g, String.format(Locale.ROOT, "%02d  %s", i + 1, c.spec().name()), 36, cy + 1, 18, INK);
            text(g, c.spec().category(), 36, cy + 23, 12, MUTED);
            for (int s = 0; s < sizes.length; s++) {
                int size = sizes[s];
                drawArt(g, c, lightX + centers[s] - size / 2, cy - size / 2, size, Color.WHITE);
                drawArt(g, c, darkX + centers[s] - size / 2, cy - size / 2, size, DARK);
            }
            g.setColor(new Color(0xECE9E4)); g.drawLine(36, y + rowH - 1, lightX + panelW, y + rowH - 1);
            g.setColor(new Color(0x37393B)); g.drawLine(darkX, y + rowH - 1, darkX + panelW - 1, y + rowH - 1);
        }
        text(g, "像素與透明度檢查見 verification.json；題材對應、灰邊與辨識度仍需逐張目視確認。",
            36, height - 28, 15, MUTED);
        g.dispose();
        return canvas;
    }

    private static void drawArt(Graphics2D g, Inspection c, int x, int y, int size, Color bg) {
        if (c.image() != null) {
            g.drawImage(c.image(), x, y, size, size, null);
        } else {
            g.setColor(bg.equals(DARK) ? new Color(0xF4A69D) : FAIL);
            g.drawRect(x, y, Math.max(1, size - 1), Math.max(1, size - 1));
            g.drawLine(x, y, x + size - 1, y + size - 1);
            g.drawLine(x + size - 1, y, x, y + size - 1);
        }
    }

    private static BufferedImage canvas(int w, int h, Color background) {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(background); g.fillRect(0, 0, w, h); g.dispose();
        return image;
    }

    private static Graphics2D graphics(BufferedImage image) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        return g;
    }

    private static void text(Graphics2D g, String value, int x, int baseline, int size, Color color) {
        g.setFont(FONT.deriveFont((float) size)); g.setColor(color); g.drawString(value, x, baseline);
    }

    private static void centeredText(Graphics2D g, String value, int center, int baseline, int size, Color color) {
        g.setFont(FONT.deriveFont((float) size));
        text(g, value, center - g.getFontMetrics().stringWidth(value) / 2, baseline, size, color);
    }

    private static Font chooseFont() {
        Set<String> available = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (String family : List.of("PingFang TC", "Heiti TC", "Noto Sans CJK TC", "Songti TC", "Arial Unicode MS")) {
            if (available.contains(family)) {
                Font font = new Font(family, Font.PLAIN, 16);
                if (font.canDisplayUpTo("敦煌蓮花寶相花器物與日常") == -1) return font;
            }
        }
        return new Font(Font.SANS_SERIF, Font.PLAIN, 16);
    }

    private static void writePng(BufferedImage image, Path path) throws IOException {
        if (!ImageIO.write(image, "png", path.toFile())) throw new IOException("No PNG writer: " + path);
    }

    private static List<StickerSpec> readManifest(Path path) throws IOException {
        Object parsed = new Json(Files.readString(path, StandardCharsets.UTF_8)).read();
        if (!(parsed instanceof Map<?, ?> manifest)) throw new IllegalArgumentException("Manifest must be an object");
        if (!Integer.valueOf(5).equals(integer(manifest.get("columns")))
            || !Integer.valueOf(4).equals(integer(manifest.get("rows")))
            || !Integer.valueOf(PIXEL_SIZE).equals(integer(manifest.get("pixelSize")))) {
            throw new IllegalArgumentException("Manifest must specify 5 columns, 4 rows, and pixelSize 192");
        }
        if (!(manifest.get("stickers") instanceof List<?> entries) || entries.size() != EXPECTED)
            throw new IllegalArgumentException("Manifest must contain exactly 20 stickers");
        List<StickerSpec> specs = new ArrayList<>();
        Set<String> names = new HashSet<>(), filenames = new HashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            if (!(entries.get(i) instanceof Map<?, ?> item)) throw new IllegalArgumentException("Invalid sticker entry");
            StickerSpec s = new StickerSpec(string(item.get("name")), string(item.get("filename")),
                integer(item.get("row")), integer(item.get("col")), string(item.get("category")));
            if (!s.filename().matches("sticker_dunhuang_[a-z0-9_]+\\.png"))
                throw new IllegalArgumentException("Unsafe or unexpected filename: " + s.filename());
            if (s.row() != i / 5 + 1 || s.col() != i % 5 + 1)
                throw new IllegalArgumentException("Manifest entries must be in 5x4 reading order");
            if (!names.add(s.name()) || !filenames.add(s.filename()))
                throw new IllegalArgumentException("Duplicate manifest name or filename");
            if (!List.of("花與雲", "器物與日常").contains(s.category()))
                throw new IllegalArgumentException("Unknown category: " + s.category());
            specs.add(s);
        }
        return specs;
    }

    private static String string(Object value) {
        if (!(value instanceof String s) || s.isBlank()) throw new IllegalArgumentException("Expected nonempty string");
        return s;
    }

    private static int integer(Object value) {
        if (!(value instanceof Long number) || number < Integer.MIN_VALUE || number > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Expected integer");
        return number.intValue();
    }

    /** Minimal strict JSON reader/writer; no external dependencies or script engines. */
    private static final class Json {
        private final String source;
        private int pos;
        Json(String source) { this.source = source; }
        Object read() {
            Object value = value(); space();
            if (pos != source.length()) throw error("Trailing JSON content");
            return value;
        }
        private Object value() {
            space();
            if (pos >= source.length()) throw error("Unexpected end");
            char c = source.charAt(pos);
            if (c == '"') return quoted();
            if (c == '{') {
                pos++; Map<String, Object> map = new LinkedHashMap<>(); space();
                if (take('}')) return map;
                do {
                    space(); String key = quoted(); space(); require(':');
                    if (map.containsKey(key)) throw error("Duplicate key");
                    map.put(key, value()); space();
                    if (take('}')) return map;
                    require(',');
                } while (true);
            }
            if (c == '[') {
                pos++; List<Object> list = new ArrayList<>(); space();
                if (take(']')) return list;
                do {
                    list.add(value()); space();
                    if (take(']')) return list;
                    require(',');
                } while (true);
            }
            for (String token : List.of("true", "false", "null")) {
                if (source.startsWith(token, pos)) {
                    pos += token.length();
                    return token.equals("null") ? null : token.equals("true");
                }
            }
            int start = pos;
            if (take('-') && pos == source.length()) throw error("Invalid number");
            if (take('0')) {
                if (pos < source.length() && Character.isDigit(source.charAt(pos))) throw error("Leading zero");
            } else {
                int digits = pos;
                while (pos < source.length() && source.charAt(pos) >= '0' && source.charAt(pos) <= '9') pos++;
                if (pos == digits) throw error("Expected JSON value");
            }
            // This manifest intentionally permits integer numbers only.
            try { return Long.parseLong(source.substring(start, pos)); }
            catch (NumberFormatException e) { throw error("Invalid integer"); }
        }
        private String quoted() {
            require('"'); StringBuilder out = new StringBuilder();
            while (pos < source.length()) {
                char c = source.charAt(pos++);
                if (c == '"') return out.toString();
                if (c < 0x20) throw error("Control character in string");
                if (c != '\\') { out.append(c); continue; }
                if (pos == source.length()) throw error("Incomplete escape");
                char e = source.charAt(pos++);
                switch (e) {
                    case '"', '\\', '/' -> out.append(e);
                    case 'b' -> out.append('\b'); case 'f' -> out.append('\f');
                    case 'n' -> out.append('\n'); case 'r' -> out.append('\r'); case 't' -> out.append('\t');
                    case 'u' -> {
                        if (pos + 4 > source.length()) throw error("Incomplete Unicode escape");
                        try { out.append((char) Integer.parseInt(source.substring(pos, pos + 4), 16)); }
                        catch (NumberFormatException ex) { throw error("Invalid Unicode escape"); }
                        pos += 4;
                    }
                    default -> throw error("Unknown escape");
                }
            }
            throw error("Unterminated string");
        }
        private boolean take(char c) {
            if (pos < source.length() && source.charAt(pos) == c) { pos++; return true; }
            return false;
        }
        private void require(char c) { if (!take(c)) throw error("Expected " + c); }
        private void space() {
            while (pos < source.length() && " \n\r\t".indexOf(source.charAt(pos)) >= 0) pos++;
        }
        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at JSON offset " + pos);
        }
        static String write(Object value) {
            if (value == null) return "null";
            if (value instanceof String s) {
                StringBuilder out = new StringBuilder("\"");
                for (int i = 0; i < s.length(); i++) {
                    char c = s.charAt(i);
                    switch (c) {
                        case '"' -> out.append("\\\""); case '\\' -> out.append("\\\\");
                        case '\n' -> out.append("\\n"); case '\r' -> out.append("\\r"); case '\t' -> out.append("\\t");
                        default -> {
                            if (c < 0x20) out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                            else out.append(c);
                        }
                    }
                }
                return out.append('"').toString();
            }
            if (value instanceof Boolean || value instanceof Number) return value.toString();
            if (value instanceof List<?> list)
                return "[" + String.join(",", list.stream().map(Json::write).toList()) + "]";
            if (value instanceof Map<?, ?> map) {
                List<String> fields = new ArrayList<>();
                map.forEach((k, v) -> fields.add(write(k.toString()) + ":" + write(v)));
                return "{" + String.join(",", fields) + "}";
            }
            throw new IllegalArgumentException("Unsupported JSON type: " + value.getClass());
        }
    }
}
