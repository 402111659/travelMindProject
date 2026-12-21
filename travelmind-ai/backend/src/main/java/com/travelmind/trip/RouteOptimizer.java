package com.travelmind.trip;

import com.travelmind.geo.GeoPoint;
import java.util.ArrayList;
import java.util.List;

/**
 * Orders stops to cut travel: nearest neighbour to start, then 2-opt to remove crossings.
 * Works on straight-line distances, which is fast and good enough to choose an order; real road
 * distances and times are then fetched for the chosen order.
 */
public final class RouteOptimizer {
    private RouteOptimizer() {}

    /** Returns indexes into points. If start is given, the path begins from start (which is not in the result). */
    public static List<Integer> order(GeoPoint start, List<GeoPoint> points) {
        int n = points.size();
        List<Integer> route = new ArrayList<>();
        if (n == 0) return route;
        boolean[] used = new boolean[n];
        GeoPoint current = start;
        if (current == null) {
            route.add(0);
            used[0] = true;
            current = points.get(0);
        }
        while (route.size() < n) {
            int best = -1;
            double bestD = Double.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                if (used[i]) continue;
                double d = current.distanceMetersTo(points.get(i));
                if (d < bestD) {
                    bestD = d;
                    best = i;
                }
            }
            used[best] = true;
            route.add(best);
            current = points.get(best);
        }
        twoOpt(start, points, route);
        return route;
    }

    public static double pathLength(GeoPoint start, List<GeoPoint> points, List<Integer> route) {
        double total = 0;
        GeoPoint prev = start;
        for (int idx : route) {
            GeoPoint p = points.get(idx);
            if (prev != null) total += prev.distanceMetersTo(p);
            prev = p;
        }
        return total;
    }

    private static void twoOpt(GeoPoint start, List<GeoPoint> points, List<Integer> route) {
        boolean improved = true;
        int guard = 0;
        while (improved && guard++ < 100) {
            improved = false;
            double best = pathLength(start, points, route);
            for (int i = 0; i < route.size() - 1; i++) {
                for (int k = i + 1; k < route.size(); k++) {
                    reverse(route, i, k);
                    double len = pathLength(start, points, route);
                    if (len + 1e-6 < best) {
                        best = len;
                        improved = true;
                    } else {
                        reverse(route, i, k);
                    }
                }
            }
        }
    }

    private static void reverse(List<Integer> list, int i, int k) {
        while (i < k) {
            Integer tmp = list.get(i);
            list.set(i, list.get(k));
            list.set(k, tmp);
            i++;
            k--;
        }
    }
}
