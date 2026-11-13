import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * Makes a record's round label for 聽 from a ChatGPT painting: a round picture on white, square. Finds the
 * round by where the white ends, crops to it, and writes it [size] square as a JPEG; the app clips it to a
 * circle and cuts the spindle hole itself, so the corners need not be clean.
 *
 *   java tools/art/Labels.java <painting.png> <out.jpg> [size=512]
 */
public class Labels {
    public static void main(String[] args) throws Exception {
        BufferedImage in = ImageIO.read(new File(args[0]));
        int size = args.length > 2 ? Integer.parseInt(args[2]) : 512;
        int w = in.getWidth(), h = in.getHeight();
        int l = w, t = h, r = 0, b = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = in.getRGB(x, y);
            int lo = Math.min((p >> 16) & 255, Math.min((p >> 8) & 255, p & 255));
            if (lo < 236) {
                l = Math.min(l, x); t = Math.min(t, y); r = Math.max(r, x); b = Math.max(b, y);
            }
        }
        // The round is as wide as it is high: take the larger side about the middle, so a pale edge is not lost.
        int side = Math.max(r - l + 1, b - t + 1);
        int cx = (l + r) / 2, cy = (t + b) / 2;
        int x0 = Math.max(0, cx - side / 2), y0 = Math.max(0, cy - side / 2);
        side = Math.min(side, Math.min(w - x0, h - y0));
        System.out.printf("round %dx%d at %d,%d from %dx%d%n", r - l + 1, b - t + 1, l, t, w, h);
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(in.getSubimage(x0, y0, side, side).getScaledInstance(size, size, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null);
        g.dispose();
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
        ImageWriter writer = writers.next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(0.9f);
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(new File(args[1]))) {
            writer.setOutput(stream);
            writer.write(null, new IIOImage(out, null, null), param);
        }
        writer.dispose();
    }
}
