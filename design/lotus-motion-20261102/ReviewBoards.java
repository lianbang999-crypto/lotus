import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/** Labels/crops design boards only. No character redraw, background removal or animation. */
public class ReviewBoards {
    record Board(String id, String title, String subtitle, int cols, int rows, int cellWidth,
                 String[] ids, String[] labels, String[] captions) {}
    static final Color INK = new Color(0x34383D), MUTED = new Color(0x777C83);
    static final Font FONT = font();
    static final Board[] BOARDS = {
        new Board("states", "蓮寶 · 日常狀態設計", "8 個關鍵姿態 · 狀態與動作規格見 MOTION-DESIGN.md", 4, 2, 300,
            new String[]{"idle","blink","working","waiting","writing","success","retry","greeting"},
            new String[]{"待命","眨眼","查閱","等你確認","記下","做好了","需要重試","合掌問候"},
            new String[]{"安穩坐姿 · 慢呼吸","輕合雙眼 · 約 120ms","低頭看無字小冊","微傾一次 · 安靜等候","持久寫入後 · 一筆短記","點頭一次 · 收回待命","淺低頭 · 溫和回正","合掌微躬 · 約 1.2 秒"}),
        new Board("startup", "蓮寶 · 首次開場分鏡", "2.6 秒節奏提案 · 固定鏡頭 · 隨時可略過", 3, 2, 340,
            new String[]{"bud","slight-open","peek","unfold","prayer-bow","idle-match"},
            new String[]{"0.0s · 花苞","0.4s · 微開","0.9s · 露面","1.4s · 展開","1.9s · 合掌","2.6s · 待命"},
            new String[]{"花苞安靜停住","外側花瓣輕鬆開","髮髻與眼睛露出","完整坐姿 · 雙手合起","一次淺微躬身","停回主頁中性姿態"}),
        new Board("colors", "蓮寶 · 蓮座配色", "四種平行外觀方案 · 一段動畫固定花色", 2, 2, 400,
            new String[]{"pink","ivory","cyan-blue","lotus-purple"},
            new String[]{"淡粉蓮","米白蓮","淡青藍蓮","淡藕紫蓮"},
            new String[]{"原圖花色","柔和米白","低飽和淡青藍","低飽和淡藕紫"})
    };

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Usage: java ReviewBoards.java <root>");
        Path root = Path.of(args[0]).toAbsolutePath().normalize();
        List<String> records = new ArrayList<>();
        Files.createDirectories(root.resolve("review"));
        for (Board b : BOARDS) {
            Path src = root.resolve("source/" + b.id + ".png");
            BufferedImage image = ImageIO.read(src.toFile());
            if (image == null) throw new IllegalArgumentException("Unreadable source: " + src);
            Path panelDir = root.resolve("panels/" + b.id);
            Path out = root.resolve("review/" + b.id + "-labeled.png");
            if (Files.exists(out)) throw new IllegalStateException("Output already exists: " + out);
            Files.createDirectories(panelDir);
            int gap = 20, margin = 32, header = 110, caption = 76;
            int artH = (int)Math.round(b.cellWidth * (image.getHeight() / (double)b.rows) / (image.getWidth() / (double)b.cols));
            int cellH = artH + caption;
            BufferedImage canvas = new BufferedImage(margin * 2 + b.cols * b.cellWidth + (b.cols - 1) * gap,
                header + b.rows * cellH + (b.rows - 1) * gap + 36, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = canvas.createGraphics();
            g.setColor(Color.WHITE); g.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            text(g, b.title, margin, 45, 30, INK);
            text(g, b.subtitle, margin, 78, 17, MUTED);
            List<String> panels = new ArrayList<>();
            for (int i = 0; i < b.ids.length; i++) {
                int col = i % b.cols, row = i / b.cols;
                int x0 = col * image.getWidth() / b.cols, x1 = (col + 1) * image.getWidth() / b.cols;
                int y0 = row * image.getHeight() / b.rows, y1 = (row + 1) * image.getHeight() / b.rows;
                BufferedImage crop = image.getSubimage(x0, y0, x1 - x0, y1 - y0);
                double variance = variance(crop);
                if (variance < 1) throw new IllegalStateException("Uniform/empty design cell: " + b.id + "/" + i);
                String panelName = String.format(Locale.ROOT, "%02d-%s.png", i + 1, b.ids[i]);
                Path panel = panelDir.resolve(panelName);
                if (Files.exists(panel)) throw new IllegalStateException("Output already exists: " + panel);
                ImageIO.write(crop, "png", panel.toFile());
                int x = margin + col * (b.cellWidth + gap), y = header + row * (cellH + gap);
                g.drawImage(crop, x, y, b.cellWidth, artH, null);
                center(g, b.labels[i], x + b.cellWidth / 2, y + artH + 31, 22, INK);
                center(g, b.captions[i], x + b.cellWidth / 2, y + artH + 58, 15, MUTED);
                panels.add("{\"file\":" + q("panels/" + b.id + "/" + panelName) + ",\"width\":" + crop.getWidth()
                    + ",\"height\":" + crop.getHeight() + ",\"variance\":" + String.format(Locale.ROOT,"%.3f",variance)
                    + ",\"sha256\":" + q(sha(panel)) + "}");
            }
            g.dispose(); ImageIO.write(canvas, "png", out.toFile());
            records.add("{\"id\":"+q(b.id)+",\"source\":"+q("source/"+b.id+".png")+",\"width\":"+image.getWidth()
                +",\"height\":"+image.getHeight()+",\"sourceSha256\":"+q(sha(src))+",\"review\":"+q("review/"+b.id+"-labeled.png")
                +",\"panels\":["+String.join(",",panels)+"]}");
        }
        String report = "{\"generatedAt\":"+q(Instant.now().toString())+",\"scope\":\"Mechanical cropping and review labels; not production sprites or playable animation\",\"panelCount\":18,\"boards\":["+String.join(",",records)+"]}\n";
        Files.writeString(root.resolve("board-export.json"),report,StandardCharsets.UTF_8);
        System.out.println("Wrote 3 review boards and 18 unchanged-content design panels");
    }
    static Font font() {
        var available = new HashSet<>(Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for(String name : List.of("PingFang TC","PingFang HK","Hiragino Sans GB","Heiti TC","Noto Sans CJK TC","Dialog"))
            if(available.contains(name)) return new Font(name,Font.PLAIN,20);
        return new Font(Font.SANS_SERIF,Font.PLAIN,20);
    }
    static void text(Graphics2D g,String s,int x,int y,int size,Color color) {
        g.setColor(color);g.setFont(FONT.deriveFont((float)size));g.drawString(s,x,y);
    }
    static void center(Graphics2D g,String s,int x,int y,int size,Color color) {
        g.setFont(FONT.deriveFont((float)size));text(g,s,x-g.getFontMetrics().stringWidth(s)/2,y,size,color);
    }
    static double variance(BufferedImage image) {
        double sum=0,squares=0;long count=0;
        for(int y=0;y<image.getHeight();y+=3)for(int x=0;x<image.getWidth();x+=3) {
            int c=image.getRGB(x,y);double v=(((c>>16)&255)+((c>>8)&255)+(c&255))/3.0;sum+=v;squares+=v*v;count++;
        }
        return squares/count-Math.pow(sum/count,2);
    }
    static String sha(Path file) throws Exception {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));}
    static String q(String s) {return "\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\"";}
}
