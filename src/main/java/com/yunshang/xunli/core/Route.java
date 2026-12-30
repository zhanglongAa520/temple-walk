package com.yunshang.xunli.core;

import com.yunshang.xunli.data.Temples;
import com.yunshang.xunli.model.Temple;

import java.util.ArrayList;
import java.util.List;

/**
 * 路线规划：从你的起点出发，把所有寺串成一条不折返的路。
 *
 * <p>两步：先"最近邻"贪心出一条初稿，再用 2-opt 反复把交叉的线段解开。
 * 几十个点做这个很快，效果比手排一条固定线路好——
 * 起点换到昆明，整条线就得是另一个样子。
 */
public final class Route {

    private Route() {}

    public static List<String> plan(String startId) {
        List<Temple> all = Temples.all();
        int n = all.size();
        int start = 0;
        for (int i = 0; i < n; i++) {
            if (all.get(i).id().equals(startId)) {
                start = i;
                break;
            }
        }

        double[][] d = new double[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                double km = Temples.roadKm(all.get(i), all.get(j));
                d[i][j] = km;
                d[j][i] = km;
            }
        }

        int[] order = greedy(d, n, start);
        twoOpt(order, d);

        List<String> out = new ArrayList<>(n);
        for (int i : order) out.add(all.get(i).id());
        return out;
    }

    private static int[] greedy(double[][] d, int n, int start) {
        int[] order = new int[n];
        boolean[] used = new boolean[n];
        order[0] = start;
        used[start] = true;
        int cur = start;
        for (int k = 1; k < n; k++) {
            int best = -1;
            double bd = Double.MAX_VALUE;
            for (int j = 0; j < n; j++) {
                if (used[j]) continue;
                if (d[cur][j] < bd) {
                    bd = d[cur][j];
                    best = j;
                }
            }
            order[k] = best;
            used[best] = true;
            cur = best;
        }
        return order;
    }

    private static void twoOpt(int[] o, double[][] d) {
        int n = o.length;
        boolean improved = true;
        int guard = 0;
        while (improved && guard++ < 60) {
            improved = false;
            for (int i = 1; i < n - 1; i++) {
                for (int j = i + 1; j < n; j++) {
                    double delta;
                    if (j == n - 1) {
                        delta = d[o[i - 1]][o[j]] - d[o[i - 1]][o[i]];
                    } else {
                        delta = d[o[i - 1]][o[j]] + d[o[i]][o[j + 1]]
                                - d[o[i - 1]][o[i]] - d[o[j]][o[j + 1]];
                    }
                    if (delta < -1e-6) {
                        for (int a = i, b = j; a < b; a++, b--) {
                            int tmp = o[a];
                            o[a] = o[b];
                            o[b] = tmp;
                        }
                        improved = true;
                    }
                }
            }
        }
    }
}
