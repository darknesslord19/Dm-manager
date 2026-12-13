package com.darkneslord.dmmanager;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
/** Dönen 3B DM klasörü: paralel levhalar (arka kapak, kağıtlar, ön kapak). */
final class LogoView extends View {
    private static final class Decal { int color; List<double[][]> polys = new ArrayList<>(); }
    private static final class Slab {
        double[][] poly; double z0, z1; int color; Decal front, back;
        Slab(double[][] p, double a, double b, int c) { poly = p; z0 = a; z1 = b; color = c; }
        Slab(double[][] p, double a, double b, int c, Decal f, Decal k) { this(p, a, b, c); front = f; back = k; }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Slab back, front;
    private final Decal signature;
    private final Matrix matrix = new Matrix();
    private final Paint name = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG);
    private final List<Slab> inner = new ArrayList<>(), walls = new ArrayList<>();
    private double cy, sy, cx, sx, cz, sz, cs, ss, scale;
    private double ry = -25, spin, roll, from, to, rollFrom;
    private long last, tapAt = -100000, resume;
    private boolean open;

    private static double[][] round(double[]... pts) {
        List<double[]> r = new ArrayList<>();
        for (int i = 0; i < pts.length; i++) {
            double[] p = pts[i], a = pts[(i + pts.length - 1) % pts.length], b = pts[(i + 1) % pts.length];
            double rad = p.length > 2 ? p[2] : 0;
            if (rad == 0) { r.add(new double[]{p[0], p[1]}); continue; }
            double[] u = toward(p, a, rad), v = toward(p, b, rad);
            for (double t = 0; t <= 1; t += 0.25)
                r.add(new double[]{(1 - t) * (1 - t) * u[0] + 2 * (1 - t) * t * p[0] + t * t * v[0],
                        (1 - t) * (1 - t) * u[1] + 2 * (1 - t) * t * p[1] + t * t * v[1]});
        }
        return r.toArray(new double[0][]);
    }

    private static double[] toward(double[] p, double[] q, double r) {
        double dx = q[0] - p[0], dy = q[1] - p[1], l = Math.hypot(dx, dy), k = Math.min(r, l / 2) / l;
        return new double[]{p[0] + dx * k, p[1] + dy * k};
    }

    private static double[][] rect(double x0, double y0, double x1, double y1, double r) {
        return round(new double[]{x0, y0, r}, new double[]{x1, y0, r}, new double[]{x1, y1, r}, new double[]{x0, y1, r});
    }

    /** Kalın çizgileri düzlem üstünde çokgenlere çevirir. */
    private static Decal decal(int color, double width, double[][]... lines) {
        Decal d = new Decal();
        d.color = color;
        for (double[][] line : lines)
            for (int i = 1; i < line.length; i++) {
                double[] a = line[i - 1], b = line[i];
                double ang = Math.atan2(b[1] - a[1], b[0] - a[0]);
                double[][] o = new double[14][];
                for (int k = 0; k <= 6; k++) {
                    double t = ang + Math.PI / 2 + Math.PI * k / 6, u = ang - Math.PI / 2 + Math.PI * k / 6;
                    o[k] = new double[]{a[0] + Math.cos(t) * width / 2, a[1] + Math.sin(t) * width / 2};
                    o[7 + k] = new double[]{b[0] + Math.cos(u) * width / 2, b[1] + Math.sin(u) * width / 2};
                }
                d.polys.add(o);
            }
        return d;
    }

    private static double[][] line(double... v) {
        double[][] r = new double[v.length / 2][];
        for (int i = 0; i < r.length; i++) r[i] = new double[]{v[2 * i], v[2 * i + 1]};
        return r;
    }

    LogoView(Context c) {
        super(c);
        double[][] folder = round(new double[]{-34, -19, 7}, new double[]{-10, -19, 3}, new double[]{0, -10, 3},
                new double[]{34, -10, 7}, new double[]{34, 30, 7}, new double[]{-34, 30, 7});
        double[][] d = new double[28][];
        d[0] = new double[]{-22, 0};
        d[1] = new double[]{-22, 20};
        for (int i = 0; i < 25; i++) {
            double t = Math.PI / 2 - Math.PI * i / 24;
            d[2 + i] = new double[]{-17 + 10 * Math.cos(t), 10 + 10 * Math.sin(t)};
        }
        d[27] = new double[]{-22, 0};
        double[][] m = line(5, 20, 5, 0, 13.5, 11, 22, 0, 22, 20);
        for (double[][] letter : new double[][][]{d, m})
            for (int i = 0; i < letter.length; i++) letter[i] = new double[]{letter[i][0] * 0.7, 8 + (letter[i][1] - 10) * 0.7};
        double[][] md = new double[d.length][], mm = new double[m.length][];
        for (int i = 0; i < d.length; i++) md[i] = new double[]{-d[i][0], d[i][1]};
        for (int i = 0; i < m.length; i++) mm[i] = new double[]{-m[i][0], m[i][1]};
        back = new Slab(folder, -9, -5, 0xff2d3741, null, decal(0xff161d23, 4, md, mm));
        front = new Slab(folder, 5, 9, 0xff2f3a45, decal(Color.WHITE, 4, d, m), null);
        signature = decal(0xff59636e, 0.5, line(-28, 21, 28, 21));
        inner.add(new Slab(rect(-7, -31, 29, 22, 5), -4.2, -3, 0xff42a5f5));
        inner.add(new Slab(round(new double[]{-29, -17, 3}, new double[]{5, -28, 4}, new double[]{29, -15, 3}, new double[]{29, 22, 2}, new double[]{-29, 22, 2}), -2.4, -1.3, 0xfff58468));
        inner.add(new Slab(rect(-26, -24, 13, 22, 3), -0.8, -0.1, 0xffdee2e6));
        inner.add(new Slab(rect(-22, -38, 11, 22, 5), 0.8, 2.3, 0xfff0f2f4,
                decal(0xff4a6cf0, 3.6, line(-15, -28, -21, -23, -15, -18), line(-5, -28, 1, -23, -5, -18)),
                decal(0xffaab4bb, 2.2, line(-19, -29, 3, -29), line(-19, -22, 3, -22), line(-19, -15, -4, -15))));
        inner.add(new Slab(rect(-27, -18, 9, 22, 3), 3, 3.7, 0xffcdd3d9));
        inner.add(new Slab(rect(-34, 23, 34, 30, 2), -5, 5, 0xff262f38));
        walls.add(new Slab(rect(-34, 12, -30, 23, 1), -5, 5, 0xff262f38));
        walls.add(new Slab(rect(30, 12, 34, 23, 1), -5, 5, 0xff262f38));
    }

    /** Dokununca öne (ya da arkaya) döner ve alt tarafı sallanır. */
    void tap(boolean stay, boolean showBack) {
        open = stay;
        tapAt = SystemClock.uptimeMillis();
        from = ry;
        to = showBack ? Math.round((ry - 180) / 360) * 360 + 180 : Math.round(ry / 360) * 360;
        rollFrom = roll;
        spin = 0;
        resume = tapAt + 2200;
        invalidate();
    }

    private double[] turn(double x, double y, double z) {
        double a = x * cy + z * sy, d = -x * sy + z * cy, b = y * cx - d * sx;
        d = y * sx + d * cx;
        double e = a * cz - b * sz;
        b = a * sz + b * cz;
        // Sallanma: üst kenar sabit, alt taraf öne arkaya.
        double yy = (b + 26) * cs - d * ss - 26;
        d = (b + 26) * ss + d * cs;
        return new double[]{e, yy, d};
    }

    private double[] project(double x, double y, double z) {
        double[] v = turn(x, y, z);
        double k = 320 / (320 - v[2]);
        return new double[]{(55 + v[0] * k) * scale, (57 + v[1] * k) * scale, v[2]};
    }

    private static double area(double[][] q) {
        double s = 0;
        for (int i = 0; i < q.length; i++) {
            double[] p = q[i], n = q[(i + 1) % q.length];
            s += p[0] * n[1] - n[0] * p[1];
        }
        return s;
    }

    private double[] normal(double x, double y, double z) {
        double[] v = turn(x, y, z), o = turn(0, 0, 0);
        return new double[]{v[0] - o[0], v[1] - o[1], v[2] - o[2]};
    }

    private void polygon(Canvas c, double[][] q, int color) {
        path.rewind();
        path.moveTo((float) q[0][0], (float) q[0][1]);
        for (int i = 1; i < q.length; i++) path.lineTo((float) q[i][0], (float) q[i][1]);
        path.close();
        paint.setColor(color);
        c.drawPath(path, paint);
    }

    private int lit(int color, double[] n) {
        double l = 0.74 + 0.3 * Math.max(0, n[0] * -0.35 + n[1] * -0.55 + n[2] * 0.76);
        return Color.rgb((int) Math.min(255, Color.red(color) * l), (int) Math.min(255, Color.green(color) * l), (int) Math.min(255, Color.blue(color) * l));
    }

    private void solid(Canvas c, Slab s) {
        int n = s.poly.length;
        double[][] f = new double[n][], b = new double[n][];
        for (int i = 0; i < n; i++) {
            f[i] = project(s.poly[i][0], s.poly[i][1], s.z1);
            b[i] = project(s.poly[i][0], s.poly[i][1], s.z0);
        }
        List<double[][]> sides = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            double[] p = s.poly[i], q = s.poly[j];
            double nx = q[1] - p[1], ny = p[0] - q[0], l = Math.max(1e-6, Math.hypot(nx, ny));
            double[][] quad = {f[i], b[i], b[j], f[j]};
            if (area(quad) > 0) sides.add(new double[][]{f[i], b[i], b[j], f[j], {nx / l, ny / l}});
        }
        sides.sort((u, v) -> Double.compare(u[0][2] + u[1][2] + u[2][2] + u[3][2], v[0][2] + v[1][2] + v[2][2] + v[3][2]));
        for (double[][] e : sides) polygon(c, new double[][]{e[0], e[1], e[2], e[3]}, lit(s.color, normal(e[4][0], e[4][1], 0)));
        face(c, area(f) > 0, f, s, s.z1, s.front, 1);
        face(c, area(b) < 0, b, s, s.z0, s.back, -1);
        // Ön ve arka kapağın alt köşesinde imza.
        if (s == front && area(f) > 0) sign(c, s.z1, 1);
        if (s == back && area(b) < 0) sign(c, s.z0, -1);
    }

    private void face(Canvas c, boolean seen, double[][] q, Slab s, double z, Decal d, int dir) {
        if (!seen) return;
        polygon(c, q, lit(s.color, normal(0, 0, dir)));
        if (d == null) return;
        for (double[][] g : d.polys) {
            double[][] p = new double[g.length][];
            for (int i = 0; i < g.length; i++) p[i] = project(g[i][0], g[i][1], z);
            polygon(c, p, d.color);
        }
    }

    /** Kapağın düzlemine yazı: düzlemin dört köşesi ekrana izdüşürülür. Arkadan da düz okunur. */
    private void sign(Canvas c, double z, int dir) {
        for (double[][] g : signature.polys) {
            double[][] p = new double[g.length][];
            for (int i = 0; i < g.length; i++) p[i] = project(g[i][0], g[i][1], z);
            polygon(c, p, signature.color);
        }
        float[] flat = {-340, 200, 340, 200, 340, 300, -340, 300}, screen = new float[8];
        for (int i = 0; i < 4; i++) {
            double[] q = project(dir * flat[2 * i] / 10.0, flat[2 * i + 1] / 10.0, z);
            screen[2 * i] = (float) q[0];
            screen[2 * i + 1] = (float) q[1];
        }
        matrix.setPolyToPoly(flat, 0, screen, 0, 4);
        name.setColor(0xffaeb8c2);
        name.setTextSize(52);
        name.setTextAlign(Paint.Align.RIGHT);
        c.save();
        c.concat(matrix);
        c.drawText("Darknes Lord", 290, 272, name);
        c.restore();
    }

    private double axis(double x, double y, double z) {
        double[] n = normal(x, y, z), p = turn(0, 0, 0);
        return n[0] * -p[0] + n[1] * -p[1] + n[2] * (320 - p[2]);
    }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        double dt = Math.min(50, last == 0 ? 16 : now - last), since = (now - tapAt) / 1000.0, swing = 0;
        last = now;
        if (since < 0.45) {
            double k = since / 0.45, e = 1 - Math.pow(1 - k, 3);
            ry = from + (to - from) * e;
            roll = rollFrom * (1 - e);
        } else if (!open && now > resume) {
            spin += dt / 1000;
            ry += dt * 0.012;
            roll = 11 * Math.sin(spin * Math.PI / 6);
        } else if (since < 1.2) {
            ry = to;
            roll = 0;
        }
        if (since < 1.2) swing = 42 * Math.exp(-since / 0.28) * Math.sin(since * Math.PI * 2 / 0.5);
        double r = Math.toRadians(ry), x = Math.toRadians(-9), z = Math.toRadians(roll), w = Math.toRadians(swing);
        cy = Math.cos(r); sy = Math.sin(r); cx = Math.cos(x); sx = Math.sin(x);
        cz = Math.cos(z); sz = Math.sin(z); cs = Math.cos(w); ss = Math.sin(w);
        scale = Math.min(getWidth(), getHeight()) / 110.0;
        double camZ = axis(0, 0, 1), camX = axis(1, 0, 0);
        boolean frontNear = Math.abs(7 - camZ) < Math.abs(-7 - camZ);
        solid(c, frontNear ? back : front);
        solid(c, walls.get(camX > 0 ? 0 : 1));
        int sheets = inner.size() - 1;
        for (int i = 0; i < sheets; i++) solid(c, inner.get(camZ > 0 ? i : sheets - 1 - i));
        solid(c, inner.get(sheets));
        solid(c, walls.get(camX > 0 ? 1 : 0));
        solid(c, frontNear ? front : back);
        postInvalidateOnAnimation();
    }
}
