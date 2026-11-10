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
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/** Inspects final PNG files only. Never rewrites an image or performs a cutout. */
public class VerifyIcons {
    private static final int EXPECTED = 28;
    private static final int SIZE = 192;
    private static final Pattern ICON_OBJECT = Pattern.compile("\\{[^{}]*\"filename\"[^{}]*\\}");
    record Spec(String name, String filename, String set, String state) {}
    record Check(String json, boolean passed) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Usage: java VerifyIcons.java <rootPath>");
        Path root = Path.of(args[0]).toAbsolutePath().normalize();
        Path individual = root.resolve("individual");
        List<String> failures = new ArrayList<>();
        List<Spec> specs = new ArrayList<>();
        try {
            String manifest = Files.readString(root.resolve("manifest.json"), StandardCharsets.UTF_8);
            var objects = ICON_OBJECT.matcher(manifest);
            while (objects.find()) {
                String object = objects.group();
                specs.add(new Spec(field(object, "name"), field(object, "filename"),
                    field(object, "set"), field(object, "state")));
            }
        } catch (Exception e) {
            failures.add("Cannot read fixed manifest fields: " + e.getMessage());
        }
        if (specs.size() != EXPECTED) failures.add("Manifest must contain exactly 28 icon objects");
        var expectedNames = new HashSet<String>();
        for (Spec spec : specs) {
            if (!expectedNames.add(spec.filename())) failures.add("Duplicate manifest filename: " + spec.filename());
        }
        List<String> actual = new ArrayList<>();
        if (Files.isDirectory(individual)) {
            try (var files = Files.list(individual)) {
                files.filter(Files::isRegularFile).map(p -> p.getFileName().toString())
                    .filter(n -> n.toLowerCase(Locale.ROOT).endsWith(".png"))
                    .sorted().forEach(actual::add);
            }
        }
        List<String> unexpected = actual.stream().filter(n -> !expectedNames.contains(n)).toList();
        List<String> missing = expectedNames.stream().filter(n -> !actual.contains(n)).sorted().toList();
        if (actual.size() != EXPECTED) failures.add("individual/ must contain exactly 28 PNG files");
        if (!unexpected.isEmpty()) failures.add("Unexpected PNG filenames");
        if (!missing.isEmpty()) failures.add("Missing PNG filenames");

        List<Check> checks = new ArrayList<>();
        for (Spec spec : specs) checks.add(inspect(individual.resolve(spec.filename()), spec));
        boolean passed = failures.isEmpty() && checks.stream().allMatch(Check::passed);
        String report = "{\n"
            + "  \"schemaVersion\": 1,\n"
            + "  \"generatedAt\": " + q(Instant.now().toString()) + ",\n"
            + "  \"verdict\": " + q(passed ? "pass" : "fail") + ",\n"
            + "  \"scope\": \"Direct PNG files in individual/; source images are never modified.\",\n"
            + "  \"expectedPngCount\": 28,\n"
            + "  \"manifestIconCount\": " + specs.size() + ",\n"
            + "  \"actualPngCount\": " + actual.size() + ",\n"
            + "  \"expectedDimensions\": [192, 192],\n"
            + "  \"unexpectedPngFiles\": " + strings(unexpected) + ",\n"
            + "  \"missingPngFiles\": " + strings(missing) + ",\n"
            + "  \"failures\": " + strings(failures) + ",\n"
            + "  \"checks\": [\n" + String.join(",\n", checks.stream().map(Check::json).toList()) + "\n  ],\n"
            + "  \"limitations\": [\"Pixel and filename checks only; no semantic or visual quality judgment.\","
            + "\"Does not verify Android rendering, touch targets, TalkBack or device behavior.\","
            + "\"No observation of network, global caches or files outside individual/ and this report.\"]\n"
            + "}\n";
        Path output = root.resolve("verification.json");
        Files.writeString(output, report, StandardCharsets.UTF_8);
        System.out.println((passed ? "PASS: " : "FAIL: ") + output);
        if (!passed) throw new IllegalStateException("Icon verification failed; see verification.json");
    }

    private static Check inspect(Path file, Spec spec) {
        List<String> failures = new ArrayList<>();
        String sha = "";
        int width = 0, height = 0, minAlpha = 255, maxAlpha = 0;
        int left = SIZE, top = SIZE, right = -1, bottom = -1;
        long transparent = 0, partial = 0, opaque = 0, border = 0, nonBlack = 0, nearWhiteOpaque = 0;
        boolean hasAlpha = false;
        try {
            if (!Files.isRegularFile(file)) throw new IOException("Missing PNG");
            byte[] bytes = Files.readAllBytes(file);
            sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            BufferedImage image = ImageIO.read(file.toFile());
            if (image == null) throw new IOException("ImageIO could not decode PNG");
            width = image.getWidth(); height = image.getHeight();
            hasAlpha = image.getColorModel().hasAlpha();
            left = width; top = height;
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                int argb = image.getRGB(x, y), a = argb >>> 24;
                int red = (argb >>> 16) & 255, green = (argb >>> 8) & 255, blue = argb & 255;
                minAlpha = Math.min(minAlpha, a); maxAlpha = Math.max(maxAlpha, a);
                if (a == 0) { transparent++; continue; }
                if (a == 255) opaque++; else partial++;
                left = Math.min(left, x); top = Math.min(top, y);
                right = Math.max(right, x); bottom = Math.max(bottom, y);
                if (x == 0 || y == 0 || x == width - 1 || y == height - 1) border++;
                if ((argb & 0xFFFFFF) != 0) nonBlack++;
                if (a > 240 && red >= 242 && green >= 242 && blue >= 242) nearWhiteOpaque++;
            }
            if (width != SIZE || height != SIZE) failures.add("Dimensions must be 192x192");
            if (!hasAlpha) failures.add("No alpha channel");
            if (transparent == 0) failures.add("No alpha=0 pixels");
            if (right < 0) failures.add("No visible pixels");
            if (border != 0) failures.add("Visible pixels touch the image boundary");
            if (spec.set().equals("reader") && nonBlack != 0)
                failures.add("Reader alpha mask has non-black RGB in visible pixels");
            if (spec.set().equals("tabs") && spec.state().equals("off") && nearWhiteOpaque != 0)
                failures.add("Tabs-off has near-white opaque pixels, possibly an enclosed white hole");
        } catch (Exception e) {
            failures.add(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        String bounds = right < 0 ? "[]" : "[" + left + ", " + top + ", " + right + ", " + bottom + "]";
        String json = "    {"
            + "\"name\": " + q(spec.name()) + ", \"filename\": " + q(spec.filename())
            + ", \"set\": " + q(spec.set()) + ", \"state\": " + q(spec.state())
            + ", \"sha256\": " + q(sha)
            + ", \"width\": " + width + ", \"height\": " + height + ", \"hasAlphaChannel\": " + hasAlpha
            + ", \"minAlpha\": " + minAlpha + ", \"maxAlpha\": " + maxAlpha
            + ", \"transparentPixelCount\": " + transparent + ", \"opaquePixelCount\": " + opaque
            + ", \"partialPixelCount\": " + partial + ", \"visibleBounds\": " + bounds
            + ", \"nontransparentBorderPixels\": " + border + ", \"nonBlackVisiblePixelCount\": " + nonBlack
            + ", \"nearWhiteOpaquePixelCount\": " + nearWhiteOpaque
            + ", \"passed\": " + failures.isEmpty() + ", \"failures\": " + strings(failures) + "}";
        return new Check(json, failures.isEmpty());
    }

    // The manifest is fixed project data: read only its four literal string fields.
    private static String field(String object, String key) {
        var match = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"([^\"]*)\"").matcher(object);
        if (!match.find()) throw new IllegalArgumentException("Missing manifest field: " + key);
        return match.group(1);
    }

    private static String strings(List<String> values) {
        return "[" + String.join(", ", values.stream().map(VerifyIcons::q).toList()) + "]";
    }

    private static String q(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 32) out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.append('"').toString();
    }
}
