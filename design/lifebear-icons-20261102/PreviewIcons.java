import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * Reads the small fixed manifest and final individual/ PNGs; writes previews only.
 * java PreviewIcons.java <root>
 * Literal preview sizes are px, not Android dp. Monochrome icons are tinted on dark paper;
 * selected tab artwork retains its exported colours so dark-background issues stay visible.
 */
public class PreviewIcons {
    private static final Color INK = new Color(0x34383D), MUTED = new Color(0x777C83);
    private static final Color DARK = new Color(0x25282C);
    private static final Font FONT = chooseFont();
    record Icon(String name, String filename, String set, int row, int col, String state, BufferedImage art) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Usage: java PreviewIcons.java <root>");
        Path root = Path.of(args[0]);
        List<Icon> icons = readIcons(root);
        if (icons.size() != 28 || icons.stream().filter(i -> i.set().equals("tabs")).count() != 8
            || icons.stream().filter(i -> i.set().equals("reader")).count() != 20)
            throw new IllegalArgumentException("Expected 8 tabs and 20 reader icons");
        Files.createDirectories(root.resolve("preview"));
        ImageIO.write(overview(icons), "png", root.resolve("preview/overview.png").toFile());
        ImageIO.write(sizeCheck(icons), "png", root.resolve("preview/size-check.png").toFile());
        System.out.println("Wrote preview/overview.png and preview/size-check.png");
    }

    private static List<Icon> readIcons(Path root) throws Exception {
        String json = Files.readString(root.resolve("manifest.json"), StandardCharsets.UTF_8);
        Matcher objects = Pattern.compile("\\{[^{}]*\"filename\"[^{}]*}").matcher(json);
        List<Icon> out = new ArrayList<>();
        Set<String> filenames = new HashSet<>();
        while (objects.find()) {
            String object = objects.group(), filename = string(object, "filename");
            if (!filenames.add(filename) || !filename.equals(Path.of(filename).getFileName().toString()))
                throw new IllegalArgumentException("Duplicate or nonlocal filename: " + filename);
            BufferedImage art = ImageIO.read(root.resolve("individual").resolve(filename).toFile());
            if (art == null) throw new IllegalArgumentException("Unreadable PNG: " + filename);
            out.add(new Icon(string(object, "name"), filename, string(object, "set"), number(object, "row"),
                number(object, "col"), string(object, "state"), art));
        }
        return out;
    }

    private static String string(String object, String key) {
        Matcher match = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(object);
        if (!match.find()) throw new IllegalArgumentException("Missing string " + key);
        return match.group(1);
    }

    private static int number(String object, String key) {
        Matcher match = Pattern.compile("\"" + key + "\"\\s*:\\s*(\\d+)").matcher(object);
        if (!match.find()) throw new IllegalArgumentException("Missing number " + key);
        return Integer.parseInt(match.group(1));
    }

    private static BufferedImage overview(List<Icon> icons) {
        BufferedImage sheet = canvas(1280, 1210, Color.WHITE);
        Graphics2D g = graphics(sheet);
        text(g, "蓮寶 · Lifebear 極簡圖示", 40, 49, 29, INK);
        text(g, "底部導航 · 灰線未選中 / 柔色選中", 40, 88, 18, MUTED);
        for (Icon icon : icons) if (icon.set().equals("tabs")) {
            int x = 32 + (icon.col() - 1) * 304, y = 109 + (icon.row() - 1) * 171;
            draw(g, icon, x + 100, y + 3, 104, false);
            centered(g, icon.name(), x + 152, y + 140, 18, INK);
        }
        g.setColor(new Color(0xE7E9EB)); g.drawLine(40, 463, 1240, 463);
        text(g, "閱讀器與書架 · 20 個單色功能圖示", 40, 506, 20, INK);
        for (Icon icon : icons) if (icon.set().equals("reader")) {
            int x = 40 + (icon.col() - 1) * 240, y = 531 + (icon.row() - 1) * 158;
            draw(g, icon, x + 75, y + 2, 90, false);
            centered(g, icon.name(), x + 120, y + 124, 18, INK);
        }
        text(g, "原創圖稿的切圖與縮放預覽 · 未作向量重描", 40, 1181, 15, MUTED);
        g.dispose();
        return sheet;
    }

    private static BufferedImage sizeCheck(List<Icon> icons) {
        int top = 150, rowH = 64, height = top + icons.size() * rowH + 84;
        BufferedImage sheet = canvas(1200, height, Color.WHITE);
        Graphics2D g = graphics(sheet);
        text(g, "小尺寸與深淺底預覽", 32, 46, 28, INK);
        text(g, "底欄 30px／閱讀器 24px；另附 48px。請以 100% 檢視，像素不等同 Android dp。", 32, 80, 16, MUTED);
        g.setColor(DARK); g.fillRect(688, 106, 480, icons.size() * rowH + 44);
        centered(g, "實際尺寸 · 淺底", 340, 132, 16, MUTED);
        centered(g, "48px · 淺底", 535, 132, 16, MUTED);
        centered(g, "實際尺寸 · 深底", 812, 132, 16, new Color(0xC7CBCF));
        centered(g, "48px · 深底", 1043, 132, 16, new Color(0xC7CBCF));
        for (int i = 0; i < icons.size(); i++) {
            Icon icon = icons.get(i);
            int y = top + i * rowH, cy = y + rowH / 2, size = icon.set().equals("tabs") ? 30 : 24;
            text(g, icon.name(), 32, cy + 6, 17, INK);
            draw(g, icon, 340 - size / 2, cy - size / 2, size, false);
            draw(g, icon, 535 - 24, cy - 24, 48, false);
            draw(g, icon, 812 - size / 2, cy - size / 2, size, true);
            draw(g, icon, 1043 - 24, cy - 24, 48, true);
            g.setColor(new Color(0xECEEF0)); g.drawLine(32, y + rowH - 1, 663, y + rowH - 1);
            g.setColor(new Color(0x3C4046)); g.drawLine(688, y + rowH - 1, 1167, y + rowH - 1);
        }
        text(g, "單色圖在深底按 alpha 反色；彩色選中態保留原色，以便看見深底適配限制。", 32, height - 42, 15, MUTED);
        g.dispose();
        return sheet;
    }

    private static void draw(Graphics2D g, Icon icon, int x, int y, int size, boolean dark) {
        BufferedImage art = icon.art();
        if (icon.set().equals("reader") || (dark && icon.state().equals("off"))) {
            Color color = dark ? new Color(0xECEEF0) : INK;
            BufferedImage tinted = new BufferedImage(art.getWidth(), art.getHeight(), BufferedImage.TYPE_INT_ARGB);
            for (int py = 0; py < art.getHeight(); py++) for (int px = 0; px < art.getWidth(); px++)
                tinted.setRGB(px, py, (art.getRGB(px, py) & 0xFF000000) | (color.getRGB() & 0xFFFFFF));
            art = tinted;
        }
        g.drawImage(art, x, y, size, size, null);
    }

    private static BufferedImage canvas(int width, int height, Color color) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics(); g.setColor(color); g.fillRect(0, 0, width, height); g.dispose();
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

    private static void centered(Graphics2D g, String value, int cx, int baseline, int size, Color color) {
        g.setFont(FONT.deriveFont((float) size));
        text(g, value, cx - g.getFontMetrics().stringWidth(value) / 2, baseline, size, color);
    }

    private static Font chooseFont() {
        Set<String> families = Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (String family : List.of("PingFang TC", "Heiti TC", "Noto Sans CJK TC", "Songti TC", "Arial Unicode MS"))
            if (families.contains(family)) return new Font(family, Font.PLAIN, 16);
        return new Font(Font.SANS_SERIF, Font.PLAIN, 16);
    }
}
