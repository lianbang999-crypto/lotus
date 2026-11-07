import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import javax.imageio.ImageIO;

/** Cuts the plain 蓮寶 on flat grey into the layers the interactive trial moves. */
public class RigLayers {
    static int W, H;
    static int[] px;

    static int r(int c) { return (c >> 16) & 255; }
    static int g(int c) { return (c >> 8) & 255; }
    static int b(int c) { return c & 255; }
    static int at(int x, int y) { return y * W + x; }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("posture")) { posture(a); return; }
        BufferedImage ta = ImageIO.read(new File(a[0]));
        BufferedImage tb = ImageIO.read(new File(a[1]));
        File out = new File(a[2]);
        out.mkdirs();

        // Stitch: find how far the second tile sits below the first.
        int best = 506;
        long bestErr = Long.MAX_VALUE;
        for (int dy = 496; dy <= 516; dy++) {
            long err = 0;
            for (int y = dy; y < ta.getHeight(); y += 3) {
                for (int x = 100; x < 700; x += 5) {
                    int p = ta.getRGB(x, y), q = tb.getRGB(x, y - dy);
                    err += Math.abs(r(p) - r(q)) + Math.abs(g(p) - g(q)) + Math.abs(b(p) - b(q));
                }
            }
            if (err < bestErr) { bestErr = err; best = dy; }
        }
        System.out.println("dy=" + best);
        W = ta.getWidth();
        H = best + tb.getHeight();
        px = new int[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                px[at(x, y)] = (y < best + 40) ? ta.getRGB(x, y) : tb.getRGB(x, y - best);
            }
        }

        // The grey ground, flooded in from the corners.
        boolean[] bg = new boolean[W * H];
        int gr = px[at(4, 4)];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[] {0, 0}); q.add(new int[] {W - 1, 0}); q.add(new int[] {0, H - 1}); q.add(new int[] {W - 1, H - 1});
        while (!q.isEmpty()) {
            int[] p = q.poll();
            if (p[0] < 0 || p[1] < 0 || p[0] >= W || p[1] >= H || bg[at(p[0], p[1])]) continue;
            int c = px[at(p[0], p[1])];
            int d = Math.abs(r(c) - r(gr)) + Math.abs(g(c) - g(gr)) + Math.abs(b(c) - b(gr));
            if (d > 42) continue;
            bg[at(p[0], p[1])] = true;
            q.add(new int[] {p[0] + 1, p[1]}); q.add(new int[] {p[0] - 1, p[1]});
            q.add(new int[] {p[0], p[1] + 1}); q.add(new int[] {p[0], p[1] - 1});
        }
        float[] inside = new float[W * H];
        for (int i = 0; i < inside.length; i++) inside[i] = bg[i] ? 0 : 1;
        inside = crisp(erode(inside, 2));

        // Which part each pixel belongs to. Head: above the chin line.
        float[] head = new float[W * H], hair = new float[W * H], body = new float[W * H], bib = new float[W * H], arms = new float[W * H];
        int tip = 950;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int i = at(x, y);
                float al = inside[i];
                if (al == 0) continue;
                double dx = x - 400;
                double chin = Math.abs(dx) <= 150 ? 564 - 0.00115 * dx * dx : 545;
                float h = smooth((float) (chin - y));
                int c = px[i];
                double lum = 0.3 * r(c) + 0.59 * g(c) + 0.11 * b(c);
                boolean dark = lum < 118 && y < 195 && x > 195 && x < 515;
                if (dark) hair[i] = al;
                head[i] = h * al;
                body[i] = (1 - h) * al;
                // Bib: red or gold inside its outline.
                if (y > 612 && inBib(x, y) && r(c) - b(c) > 104) bib[i] = 1;
                // What stays above the bib: the arms beside it and the hands in front.
                if (y > 590 && (x <= 244 || x >= 556 || inHand(x, y))) arms[i] = 1;
            }
        }
        // The arms' cut across the body is feathered, so it leaves no line where it lies on the same colour.
        for (int k = 0; k < 24; k++) arms = soften(arms);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int i = at(x, y);
            double dx = x - 400;
            double chin = Math.abs(dx) <= 150 ? 564 - 0.00115 * dx * dx : 545;
            arms[i] *= (1 - smooth((float) (chin - y))) * inside[i];
        }
        bib = soften(erode(dilate(bib, 3), 3));
        for (int i = 0; i < bib.length; i++) bib[i] = Math.min(bib[i], inside[i]);
        hair = soften(dilate(hair, 1));
        for (int i = 0; i < hair.length; i++) hair[i] = Math.min(hair[i], inside[i]);

        // The head with no hair and no face: the skin grown in from around each hole.
        int[] headPx = px.clone();
        boolean[] hole = new boolean[W * H];
        float[] headA = head.clone();
        boolean[] hairWide = new boolean[W * H];
        float[] wide = dilate(hair, 9);
        for (int i = 0; i < wide.length; i++) hairWide[i] = wide[i] > 0.02f;
        for (int y = 0; y < 600; y++) {
            for (int x = 0; x < W; x++) {
                int i = at(x, y);
                boolean inSkull = sq((x - 410) / 252.0) + sq((y - 345) / 260.0) < 1;
                if (hairWide[i]) {
                    if (inSkull) { hole[i] = true; headA[i] = 1; } else { headA[i] = 0; headPx[i] = 0xFFFDE2D2; }
                } else if (y < 200 && bg[i]) {
                    // No grey may run into the skull from outside.
                    headPx[i] = 0xFFFDE2D2;
                }
                if (ell(x, y, 300, 385, 37, 37) || ell(x, y, 497, 385, 37, 37)
                    || ell(x, y, 279, 290, 40, 24) || ell(x, y, 517, 290, 40, 24)
                    || ell(x, y, 399, 455, 46, 21)) hole[i] = true;
            }
        }
        grow(headPx, hole, 0xFFFDE2D2, 2600);
        headA = crisp(headA);

        // The body: under the chin a neck, and under the bib's lower edge whatever lies beside it.
        int[] bodyPx = px.clone();
        float[] bodyA = body.clone();
        // The straps are cloth too, and go their own way: under them the shoulders simply carry on.
        float[] straps = new float[W * H];
        for (int y = 556; y < 622; y++) for (int x = 280; x < 520; x++) {
            int c = px[at(x, y)];
            if (x > 345 && x < 455) continue;
            straps[at(x, y)] = clothness(c) * inside[at(x, y)];
        }
        boolean[] underStraps = new boolean[W * H];
        float[] wideStraps = dilate(straps, 3);
        for (int i = 0; i < straps.length; i++) underStraps[i] = wideStraps[i] > .02f;
        grow(bodyPx, underStraps, 0xFFFBDCC8, 600);
        // Hidden behind the head at rest: a neck, each column carrying up the colour just under the chin.
        for (int x = 250; x < 550; x++) {
            double dx = x - 400;
            int cy = (int) (Math.abs(dx) <= 150 ? 564 - 0.00115 * dx * dx : 545) + 3;
            int src = cy;
            while (src < 640 && bg[at(x, src)]) src++;
            int col = bodyPx[at(x, src)];
            for (int y = 480; y < cy; y++) {
                int i = at(x, y);
                if (head[i] > 0.5f && ell(x, y, 400, 560, 132, 80)) { bodyPx[i] = col; bodyA[i] = 1; }
            }
        }
        // Under the bib: belly and shorts simply carry on, so nothing shows when it swings.
        float[] wideBib = dilate(bib, 7);
        boolean[] under = new boolean[W * H];
        for (int y = 618; y < H; y++) for (int x = 0; x < W; x++) if (wideBib[at(x, y)] > 0.02f) under[at(x, y)] = true;
        grow(bodyPx, under, 0xFFFBDCC8, 1600);

        // Hands and feet, feathered, so each can turn a little on what lies under it.
        float[] handL = new float[W * H], handR = new float[W * H], footL = new float[W * H], footR = new float[W * H];
        for (int y = 780; y < H; y++) for (int x = 0; x < W; x++) {
            int i = at(x, y);
            if (inHand(x, y)) { if (x < 400) handL[i] = 1; else handR[i] = 1; }
            if (ell(x, y, 338, 1072, 70, 72)) footL[i] = 1;
            if (ell(x, y, 462, 1072, 70, 72)) footR[i] = 1;
        }
        for (int k = 0; k < 8; k++) { handL = soften(handL); handR = soften(handR); footL = soften(footL); footR = soften(footR); }
        for (int i = 0; i < inside.length; i++) { handL[i] *= inside[i]; handR[i] *= inside[i]; footL[i] *= inside[i]; footR[i] *= inside[i]; }
        write(out, "hand_l", px, handL);
        write(out, "hand_r", px, handR);
        write(out, "foot_l", px, footL);
        write(out, "foot_r", px, footR);
        write(out, "head", headPx, headA);
        write(out, "hair", px, hair);
        write(out, "body", bodyPx, bodyA);
        // The bib's cloth as plain light and shade, for any colour to be laid over; its gold stays as it is.
        int[] clothPx = px.clone();
        boolean[] gold = new boolean[W * H];
        float[] trim = new float[W * H];
        for (int i = 0; i < bib.length; i++) {
            if (bib[i] <= 0) continue;
            float g0 = goldness(px[i]);
            trim[i] = bib[i] * g0;
            gold[i] = g0 > .15f;
            clothPx[i] = shade(px[i]);
        }
        grow(clothPx, gold, 0xFFC8C8C8, 300);
        write(out, "cloth", clothPx, bib);
        write(out, "trim", px, trim);
        int[] strapPx = px.clone();
        for (int i = 0; i < straps.length; i++) if (straps[i] > 0) strapPx[i] = shade(px[i]);
        write(out, "straps", strapPx, straps);
        write(out, "arms", px, arms);
    }

    /**
     * One posture from its own picture, fitted to the master by its head: `posture top bottom dyGuess out name scale cx footY headCy headRx headRy earBottom clothBottom [hipY]` (footY, headCy, earBottom and clothBottom in the stitched picture).
     * Everything below the chin (the head is the master's own); cloth as plain shade, under a body with holes for it.
     */
    static void posture(String[] a) throws Exception {
        BufferedImage ta = ImageIO.read(new File(a[1]));
        BufferedImage tb = ImageIO.read(new File(a[2]));
        int dy = Integer.parseInt(a[3]);
        File out = new File(a[4]);
        out.mkdirs();
        String name = a[5];
        float scale = Float.parseFloat(a[6]), cx = Float.parseFloat(a[7]), footY = Float.parseFloat(a[8]);
        float hcy = Float.parseFloat(a[9]), hrx = Float.parseFloat(a[10]), hry = Float.parseFloat(a[11]), earBottom = Float.parseFloat(a[12]);
        float clothBottom = Float.parseFloat(a[13]);
        float hipY = a.length > 14 ? Float.parseFloat(a[14]) : -1;
        // The second tile's true place: the page's own scale is not the screenshot's.
        long bestErr = Long.MAX_VALUE;
        int guess = dy;
        for (int d = guess - 40; d <= guess + 40; d++) {
            long err = 0;
            for (int y = d; y < ta.getHeight(); y += 3) for (int x = 100; x < 700; x += 5) {
                int p = ta.getRGB(x, y), o = tb.getRGB(x, y - d);
                err += Math.abs(r(p) - r(o)) + Math.abs(g(p) - g(o)) + Math.abs(b(p) - b(o));
            }
            err = err * 1000 / Math.max(1, ta.getHeight() - d);
            if (err < bestErr) { bestErr = err; dy = d; }
        }
        System.out.println("dy=" + dy);
        W = ta.getWidth();
        H = dy + tb.getHeight();
        px = new int[W * H];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) px[at(x, y)] = y < dy + 40 ? ta.getRGB(x, y) : tb.getRGB(x, y - dy);
        boolean[] bg = new boolean[W * H];
        int gr = px[at(W - 6, 4)];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[] {W - 1, 0}); q.add(new int[] {0, H - 1}); q.add(new int[] {W - 1, H - 1}); q.add(new int[] {0, 0});
        while (!q.isEmpty()) {
            int[] p = q.poll();
            if (p[0] < 0 || p[1] < 0 || p[0] >= W || p[1] >= H || bg[at(p[0], p[1])]) continue;
            int c = px[at(p[0], p[1])];
            if (Math.abs(r(c) - r(gr)) + Math.abs(g(c) - g(gr)) + Math.abs(b(c) - b(gr)) > 42) continue;
            bg[at(p[0], p[1])] = true;
            q.add(new int[] {p[0] + 1, p[1]}); q.add(new int[] {p[0] - 1, p[1]});
            q.add(new int[] {p[0], p[1] + 1}); q.add(new int[] {p[0], p[1] - 1});
        }
        // The ground also shows where an arm closes on the body, out of the flood's reach; no skin or cloth is grey.
        for (int i = 0; i < bg.length; i++) {
            int c = px[i];
            if (Math.abs(r(c) - r(gr)) + Math.abs(g(c) - g(gr)) + Math.abs(b(c) - b(gr)) <= 30) bg[i] = true;
        }
        float[] inside = new float[W * H];
        for (int i = 0; i < inside.length; i++) inside[i] = bg[i] ? 0 : 1;
        inside = crisp(erode(inside, 2));
        float[] below = new float[W * H], cloth = new float[W * H];
        int[] bodyPx = px.clone();
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int i = at(x, y);
            double dx = x - cx;
            double line = Math.abs(dx) < hrx ? hcy + hry * Math.sqrt(1 - dx * dx / (hrx * hrx)) : earBottom;
            below[i] = smooth((float) (y - line - 1));
            cloth[i] = y < clothBottom ? below[i] * clothness(px[i]) * inside[i] : 0;
        }
        cloth = wholeCloth(cloth);
        // The neck: each column carries up what is just under the chin, for when the head bobs.
        float[] bodyExtra = new float[W * H];
        for (int x = Math.round(cx - hrx * .72f); x <= Math.round(cx + hrx * .72f); x++) {
            double dx = x - cx;
            int line = (int) (hcy + hry * Math.sqrt(1 - dx * dx / (hrx * hrx)));
            int col = px[at(x, Math.min(H - 1, line + 5))];
            for (int y = line - 46; y <= line + 2; y++) { bodyPx[at(x, y)] = col; bodyExtra[at(x, y)] = 1; }
        }
        float[] bodyA = new float[W * H];
        for (int i = 0; i < bodyA.length; i++) bodyA[i] = Math.max(below[i] * inside[i] * (1 - cloth[i]), bodyExtra[i]);
        // The shade of the cloth, carried a little beyond its edge so the body's holes never show the ground.
        int[] clothPx = px.clone();
        boolean[] notCloth = new boolean[W * H];
        for (int i = 0; i < cloth.length; i++) {
            notCloth[i] = cloth[i] < .7f;
            if (!notCloth[i]) clothPx[i] = shade(px[i]);
        }
        float[] clothA = dilate(cloth, 3);
        grow(clothPx, notCloth, 0xFFC8C8C8, 80);
        for (int i = 0; i < clothA.length; i++) clothA[i] = Math.min(clothA[i], inside[i]);
        if (hipY < 0) {
            place(out, name + "_body", bodyPx, bodyA, scale, cx, footY);
        } else {
            // Standing: the legs go on their own, reaching up under the shorts so a turn at the hip leaves no gap.
            float[] torso = new float[W * H], legL = new float[W * H], legR = new float[W * H];
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
                int i = at(x, y);
                // The hands stay with the torso, whatever their height.
                boolean beside = Math.abs(x - cx) >= 190;
                torso[i] = beside ? bodyA[i] : bodyA[i] * smooth((hipY + 14 - y) / 8f);
                float leg = beside ? 0 : bodyA[i] * smooth((y - hipY + 30) / 6f);
                if (x < cx) legL[i] = leg * smooth((cx - x) / 2f); else legR[i] = leg * smooth((x - cx) / 2f);
            }
            place(out, name + "_torso", bodyPx, torso, scale, cx, footY);
            place(out, name + "_leg_l", bodyPx, legL, scale, cx, footY);
            place(out, name + "_leg_r", bodyPx, legR, scale, cx, footY);
        }
        place(out, name + "_cloth", clothPx, clothA, scale, cx, footY);
    }

    /** Only the large pieces of cloth, and their sheen, which by colour alone reads as a hole in them; never their gold. */
    static float[] wholeCloth(float[] m) {
        int[] mark = new int[m.length];
        int n = 0;
        int[] sizes = new int[100000];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int i = 0; i < m.length; i++) {
            if (m[i] < .5f || mark[i] != 0) continue;
            n++;
            mark[i] = n;
            q.add(i);
            while (!q.isEmpty()) {
                int k = q.poll();
                sizes[n]++;
                for (int o : new int[] {k - 1, k + 1, k - W, k + W}) {
                    if (o < 0 || o >= m.length || m[o] < .5f || mark[o] != 0) continue;
                    mark[o] = n;
                    q.add(o);
                }
            }
        }
        float[] kept = new float[m.length];
        float[] near = new float[m.length];
        for (int i = 0; i < m.length; i++) near[i] = mark[i] != 0 && sizes[mark[i]] >= 500 ? 1 : 0;
        float[] wide = dilate(near, 2);
        for (int i = 0; i < m.length; i++) kept[i] = wide[i] > 0 ? m[i] : 0;
        // Flood from outside; what is not reached lies inside the cloth.
        boolean[] outside = new boolean[m.length];
        for (int x = 0; x < W; x++) q.add(at(x, 0));
        while (!q.isEmpty()) {
            int k = q.poll();
            if (k < 0 || k >= m.length || outside[k] || near[k] > 0) continue;
            outside[k] = true;
            q.add(k - 1); q.add(k + 1); q.add(k - W); q.add(k + W);
        }
        for (int i = 0; i < m.length; i++) if (!outside[i] && near[i] == 0) {
            int c = px[i];
            if (g(c) - b(c) < 62 && (r(c) - b(c)) > 30) kept[i] = 1;
        }
        return kept;
    }

    /** Red cloth, by colour, softly: not skin, gold, hair or the shorts. */
    static float clothness(int c) {
        float a = Math.max(0, Math.min(1, (r(c) - b(c) - 60) / 30f));
        float d = Math.max(0, Math.min(1, (146 - g(c)) / 24f));
        return r(c) > 110 ? a * d : 0;
    }

    static float goldness(int c) { return Math.max(0, Math.min(1, (g(c) - b(c) - 25) / 35f)); }

    /** The cloth's light and shade with its colour gone; a plain part of it comes out at about 200. */
    static int shade(int c) {
        float lit = (r(c) * .6f + g(c) * .25f + b(c) * .15f) / 166f * 200f;
        int v = Math.max(0, Math.min(255, Math.round(200f + (lit - 200f) * .55f)));
        return 0xFF000000 | (v << 16) | (v << 8) | v;
    }

    /** Writes a layer fitted to the master's space, its feet where the master's are, at the layers' 0.8. */
    static void place(File dir, String name, int[] p, float[] al, float scale, float cx, float footY) throws Exception {
        BufferedImage im = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < p.length; i++) {
            int v = Math.round(Math.max(0, Math.min(1, al[i])) * 255);
            im.setRGB(i % W, i / W, (v << 24) | (p[i] & 0xFFFFFF));
        }
        int w2 = 640, h2 = 1200;
        BufferedImage s = new BufferedImage(w2, h2, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = s.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        double k = scale * .8;
        g.setTransform(new java.awt.geom.AffineTransform(k, 0, 0, k, 320 - cx * k, 1136 * .8 + 200 - footY * k));
        g.drawImage(im, 0, 0, null);
        g.dispose();
        int x0 = w2, y0 = h2, x1 = -1, y1 = -1;
        for (int y = 0; y < h2; y++) for (int x = 0; x < w2; x++) {
            if ((s.getRGB(x, y) >>> 24) > 0) { x0 = Math.min(x0, x); y0 = Math.min(y0, y); x1 = Math.max(x1, x); y1 = Math.max(y1, y); }
        }
        BufferedImage cut = s.getSubimage(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
        ImageIO.write(cut, "png", new File(dir, name + ".png"));
        // 200 was added above so a tall figure fits: the place printed is in the layers' own space.
        System.out.println(name + " " + x0 + " " + (y0 - 200) + " " + cut.getWidth() + " " + cut.getHeight() + " " + new File(dir, name + ".png").length() / 1024 + "KB");
    }

    static double sq(double v) { return v * v; }
    static boolean ell(int x, int y, int cx, int cy, int rx, int ry) { return sq((x - cx) / (double) rx) + sq((y - cy) / (double) ry) < 1; }
    static float smooth(float d) { return d <= -1.5f ? 0 : d >= 1.5f ? 1 : (d + 1.5f) / 3f; }

    /** The bib's outline, a little outside it. */
    static boolean inBib(int x, int y) {
        int[][] poly = {{322, 608}, {482, 608}, {566, 730}, {578, 760}, {570, 826}, {402, 958}, {232, 826}, {222, 760}, {236, 730}};
        return inPoly(poly, x, y);
    }

    static boolean inHand(int x, int y) {
        int[][] left = {{244, 816}, {282, 868}, {282, 895}, {250, 912}, {205, 922}, {170, 905}, {136, 870}, {150, 830}, {195, 815}};
        int[][] right = new int[left.length][2];
        for (int i = 0; i < left.length; i++) { right[i][0] = 800 - left[i][0]; right[i][1] = left[i][1]; }
        return inPoly(left, x, y) || inPoly(right, x, y);
    }

    static boolean inPoly(int[][] p, int x, int y) {
        boolean in = false;
        for (int i = 0, j = p.length - 1; i < p.length; j = i++) {
            if ((p[i][1] > y) != (p[j][1] > y) && x < (p[j][0] - p[i][0]) * (double) (y - p[i][1]) / (p[j][1] - p[i][1]) + p[i][0]) in = !in;
        }
        return in;
    }

    static boolean edgeWithin(float[] m, int x, int y, int d) {
        for (int k = 0; k < 16; k++) {
            double t = k * Math.PI / 8;
            int nx = (int) (x + Math.cos(t) * d), ny = (int) (y + Math.sin(t) * d);
            if (nx < 0 || ny < 0 || nx >= W || ny >= H || m[at(nx, ny)] < 0.5f) return true;
        }
        return false;
    }

    static float[] erode(float[] m, int n) {
        for (int k = 0; k < n; k++) {
            float[] o = new float[m.length];
            for (int y = 1; y < H - 1; y++) for (int x = 1; x < W - 1; x++) {
                int i = at(x, y);
                o[i] = Math.min(m[i], Math.min(m[i - 1], Math.min(m[i + 1], Math.min(m[i - W], m[i + W]))));
            }
            m = o;
        }
        return m;
    }

    static float[] dilate(float[] m, int n) {
        for (int k = 0; k < n; k++) {
            float[] o = new float[m.length];
            for (int y = 1; y < H - 1; y++) for (int x = 1; x < W - 1; x++) {
                int i = at(x, y);
                o[i] = Math.max(m[i], Math.max(m[i - 1], Math.max(m[i + 1], Math.max(m[i - W], m[i + W]))));
            }
            m = o;
        }
        return m;
    }

    /** A clean edge from a stepped mask: blurred, then drawn back up to two or three pixels of fall. */
    static float[] crisp(float[] m) {
        for (int k = 0; k < 3; k++) m = soften(m);
        float[] o = new float[m.length];
        for (int i = 0; i < m.length; i++) {
            float t = Math.max(0, Math.min(1, (m[i] - .3f) / .4f));
            o[i] = t * t * (3 - 2 * t);
        }
        return o;
    }

    static float[] soften(float[] m) {
        float[] o = new float[m.length];
        for (int y = 1; y < H - 1; y++) for (int x = 1; x < W - 1; x++) {
            int i = at(x, y);
            o[i] = (m[i] * 4 + (m[i - 1] + m[i + 1] + m[i - W] + m[i + W]) * 2 + m[i - W - 1] + m[i - W + 1] + m[i + W - 1] + m[i + W + 1]) / 16f;
        }
        return o;
    }

    /** Fills the holes by repeatedly averaging their neighbours, so the skin simply carries on. */
    static void grow(int[] p, boolean[] hole, int seed, int passes) {
        float[] cr = new float[p.length], cg = new float[p.length], cb = new float[p.length];
        for (int i = 0; i < p.length; i++) {
            int c = hole[i] ? seed : p[i];
            cr[i] = r(c); cg[i] = g(c); cb[i] = b(c);
        }
        int[] list = java.util.stream.IntStream.range(0, p.length).filter(i -> hole[i]).toArray();
        for (int k = 0; k < passes; k++) {
            for (int i : list) {
                if (i - W < 0 || i + W >= p.length) continue;
                cr[i] = (cr[i - 1] + cr[i + 1] + cr[i - W] + cr[i + W]) / 4;
                cg[i] = (cg[i - 1] + cg[i + 1] + cg[i - W] + cg[i + W]) / 4;
                cb[i] = (cb[i - 1] + cb[i + 1] + cb[i - W] + cb[i + W]) / 4;
            }
        }
        for (int i : list) p[i] = 0xFF000000 | ((int) cr[i] << 16) | ((int) cg[i] << 8) | (int) cb[i];
    }

    /** Each marked pixel takes the colour of the nearest pixel outside the bib. */
    static void growFromOutside(int[] p, boolean[] mark, float[] bib) {
        int[] nearest = new int[p.length];
        java.util.Arrays.fill(nearest, -1);
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int y = 780; y < H; y++) for (int x = 0; x < W; x++) {
            int i = at(x, y);
            if (bib[i] < 0.02f) { nearest[i] = i; q.add(i); }
        }
        while (!q.isEmpty()) {
            int i = q.poll();
            int[] ns = {i - 1, i + 1, i - W, i + W};
            for (int n : ns) {
                if (n < 0 || n >= p.length || nearest[n] != -1 || bib[n] < 0.02f) continue;
                nearest[n] = nearest[i];
                q.add(n);
            }
        }
        for (int i = 0; i < p.length; i++) if (mark[i] && nearest[i] >= 0) p[i] = p[nearest[i]];
    }

    static void write(File dir, String name, int[] p, float[] a) throws Exception {
        BufferedImage im = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < p.length; i++) {
            int al = Math.round(Math.max(0, Math.min(1, a[i])) * 255);
            im.setRGB(i % W, i / W, (al << 24) | (p[i] & 0xFFFFFF));
        }
        int w2 = 640, h2 = Math.round(H * 640f / W);
        BufferedImage s = new BufferedImage(w2, h2, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = s.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(im, 0, 0, w2, h2, null);
        g.dispose();
        // Only what the layer holds; its place goes in the table the app reads.
        int x0 = w2, y0 = h2, x1 = -1, y1 = -1;
        for (int y = 0; y < h2; y++) for (int x = 0; x < w2; x++) {
            if ((s.getRGB(x, y) >>> 24) > 0) { x0 = Math.min(x0, x); y0 = Math.min(y0, y); x1 = Math.max(x1, x); y1 = Math.max(y1, y); }
        }
        BufferedImage cut = s.getSubimage(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
        ImageIO.write(cut, "png", new File(dir, name + ".png"));
        System.out.println(name + " " + x0 + " " + y0 + " " + cut.getWidth() + " " + cut.getHeight() + " " + new File(dir, name + ".png").length() / 1024 + "KB");
    }
}
