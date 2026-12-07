package dev.octocraft.logistics;

import dev.octocraft.world.Route;

/** A shipment's path through block centres, measured along its length: points at a distance from the start. */
public final class PathWalk {
    public final double[] xs, zs, at;
    public final double length;

    public PathWalk(long[] pts) {
        xs = new double[pts.length];
        zs = new double[pts.length];
        at = new double[pts.length];
        for (int i = 0; i < pts.length; i++) {
            xs[i] = Route.x(pts[i]) + 0.5;
            zs[i] = Route.z(pts[i]) + 0.5;
            if (i > 0) at[i] = at[i - 1] + Math.hypot(xs[i] - xs[i - 1], zs[i] - zs[i - 1]);
        }
        length = pts.length == 0 ? 0 : at[pts.length - 1];
    }

    /**
     * x, z at distance d from the start; before the start and past the end the line carries straight on (so a
     * vehicle half out of its depot lies in line with the way it leaves)
     */
    public double[] at(double d) {
        if (xs.length == 0) return new double[] {0, 0};
        if (xs.length == 1) return new double[] {xs[0], zs[0]};
        if (d <= 0) {
            double l = Math.max(1e-6, at[1]);
            return new double[] {xs[0] + (xs[1] - xs[0]) / l * d, zs[0] + (zs[1] - zs[0]) / l * d};
        }
        int n = xs.length;
        if (d >= length) {
            double l = Math.max(1e-6, at[n - 1] - at[n - 2]);
            return new double[] {xs[n - 1] + (xs[n - 1] - xs[n - 2]) / l * (d - length), zs[n - 1] + (zs[n - 1] - zs[n - 2]) / l * (d - length)};
        }
        for (int i = 1; i < xs.length; i++)
            if (at[i] >= d) {
                double l = at[i] - at[i - 1], t = l == 0 ? 1 : (d - at[i - 1]) / l;
                return new double[] {xs[i - 1] + (xs[i] - xs[i - 1]) * t, zs[i - 1] + (zs[i] - zs[i - 1]) * t};
            }
        return new double[] {xs[xs.length - 1], zs[zs.length - 1]};
    }

    /** the unit direction of travel at distance d */
    public double[] dir(double d) {
        double[] a = at(d - 0.75), b = at(d + 0.75);
        double dx = b[0] - a[0], dz = b[1] - a[1], l = Math.hypot(dx, dz);
        return l < 1e-6 ? new double[] {1, 0} : new double[] {dx / l, dz / l};
    }

    /** x, z at distance d and q metres to the side (+ = left of the direction of travel) */
    public double[] at(double d, double q) {
        double[] p = at(d);
        if (q == 0) return p;
        double[] f = dir(d);
        return new double[] {p[0] + f[1] * q, p[1] - f[0] * q};
    }
}
