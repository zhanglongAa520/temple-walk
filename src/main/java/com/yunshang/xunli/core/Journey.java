package com.yunshang.xunli.core;

import com.yunshang.xunli.data.Cities;
import com.yunshang.xunli.data.Temples;
import com.yunshang.xunli.db.Repo;
import com.yunshang.xunli.model.Temple;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 行脚逻辑。
 *
 * <p>根据身高体重估算步幅与步频；页面可见时由后端心跳按真实时间推进，
 * 停止心跳后不补算离线时间，也支持手动补登步数。
 *
 * <p>三条换算：
 * <ul>
 *   <li>步幅 = 身高 × 0.00415（170 cm → 0.706 m，是真人走路的量级）</li>
 *   <li>步频 = 105 + (170 − 身高) × 0.25 步/分（矮一点的人步子快一点，速度大致持平）</li>
 *   <li>步数 = 里程 ÷ 步幅 —— 个高的人走同样的路，步数更少</li>
 * </ul>
 *
 * <p>天数不再是计数器，而是<b>算出来的</b>：一天走 {@link #DAILY_KM} 公里，
 * 走了多少公里就是第几天。所以"第几天"和"走了多远"永远对得上。
 *
 * <p>体重不参与距离——它决定消耗多少热量。
 */
public final class Journey {

    /** 一天走 6 公里。相当于一个普通成年人一天的日常活动量。 */
    public static final double DAILY_KM = 6.0;

    /** 倍速档：现实 1 秒 = 虚拟多少秒。 */
    private static final int[] SPEED = {180, 300, 420};
    private static final String[] SPEED_TXT = {"3 分", "5 分", "7 分"};

    private final Repo repo;

    private double kmOnLeg;
    private double totalKm;
    private double todayKm;
    private LocalDate today = LocalDate.now();

    private String targetId;
    private String lastVisitedId;
    private String homeCityId = "北京";

    private double heightCm = 170;
    private double weightKg = 65;
    private int speedMode = 1;

    private int lastOpenAgo;
    private boolean firstRun;

    private List<String> routeOrder;
    private final Set<String> visited = new LinkedHashSet<>();
    private List<Repo.Visit> visitCache;
    private int streakCache = -1;
    private String activityMarked;

    private Journey(Repo repo) {
        this.repo = repo;
    }

    // =============================================================
    public static Journey open(Repo repo) throws SQLException {
        Journey j = new Journey(repo);
        j.visited.addAll(repo.visitedIds());

        List<Repo.Visit> vs = repo.visits();
        if (!vs.isEmpty()) j.lastVisitedId = vs.get(vs.size() - 1).templeId();

        Repo.State st = repo.loadState(1);
        j.kmOnLeg = st.kmOnLeg();
        j.totalKm = st.totalKm();
        j.todayKm = LocalDate.now().toString().equals(repo.getKv("today_date", "")) ? st.todayKm() : 0;
        j.targetId = (st.targetId() == null || st.targetId().isBlank()) ? null : st.targetId();

        try {
            String last = repo.getKv("last_open", "");
            if (!last.isBlank()) {
                j.lastOpenAgo = (int) Math.max(0,
                        ChronoUnit.DAYS.between(LocalDate.parse(last), LocalDate.now()));
            }
            repo.setKv("last_open", LocalDate.now().toString());

            String hc = repo.getKv("home_city", null);
            j.homeCityId = hc == null ? "北京" : hc;
            j.firstRun = repo.getKv("onboarded", null) == null;
            repo.setKv("home_city", j.homeCityId);

            j.heightCm = parse(repo.getKv("height", "170"), 170);
            j.weightKg = parse(repo.getKv("weight", "65"), 65);
            j.speedMode = Math.max(0, Math.min(2, (int) parse(repo.getKv("speed", "1"), 1)));

            String ro = repo.getKv("route", "");
            if (!ro.isBlank()) j.routeOrder = new ArrayList<>(Arrays.asList(ro.split(",")));
        } catch (SQLException ignored) {
        }

        // 第一次打开先不种起点：等他选了"我在哪"，路才从那儿开始。
        // 老库（已经有 onboarded 标记）却没到访记录，才兜底落到北京。
        if (vs.isEmpty()) {
            boolean onboarded = false;
            try {
                onboarded = repo.getKv("onboarded", null) != null;
            } catch (SQLException ignored) {
            }
            if (onboarded) {
                j.seedStart(Temples.nearestTemple(116.41, 39.90));
            }
        }

        Set<String> catalogIds = new HashSet<>();
        for (Temple temple : Temples.all()) catalogIds.add(temple.id());
        if (j.routeOrder == null || j.routeOrder.size() != catalogIds.size()
                || !new HashSet<>(j.routeOrder).equals(catalogIds)) {
            // 扩充目录时保留当前路段，新增地点从当前目的地之后继续规划。
            String from = j.targetId != null && catalogIds.contains(j.targetId)
                    && !j.visited.contains(j.targetId) ? j.targetId
                    : j.lastVisitedId == null ? Temples.HOME_ID : j.lastVisitedId;
            j.replan(from);
        }
        if (j.targetId == null || j.visited.contains(j.targetId)) {
            j.pickNextTarget();
        }
        j.save();
        return j;
    }

    private static double parse(String s, double def) {
        try {
            return Double.parseDouble(s);
        } catch (Exception e) {
            return def;
        }
    }

    // =============================================================
    // 身体 → 走路
    // =============================================================

    /** 步幅（米）：身高 × 0.415。 */
    public double strideM() {
        return heightCm / 100.0 * 0.415;
    }

    /** 步频（步/分）。 */
    public double cadence() {
        return 105 + (170 - heightCm) * 0.25;
    }

    /** 走路速度（米/秒）。 */
    public double paceMps() {
        return strideM() * cadence() / 60.0;
    }

    public int multiplier() {
        return SPEED[Math.max(0, Math.min(2, speedMode))];
    }

    public String speedName() {
        return SPEED_TXT[Math.max(0, Math.min(2, speedMode))];
    }

    /** 这一档倍速换算成人话：现实 1 秒 ≈ 虚拟几分钟。 */
    public String speedCaption() {
        int sec = multiplier();
        if (sec < 60) return "1 秒 ≈ " + sec + " 秒";
        return "1 秒 ≈ " + (sec / 60) + " 分钟";
    }

    public double heightCm() {
        return heightCm;
    }

    public double weightKg() {
        return weightKg;
    }

    public int speedMode() {
        return speedMode;
    }

    public void setBody(double heightCm, double weightKg) {
        this.heightCm = Math.max(120, Math.min(220, heightCm));
        this.weightKg = Math.max(30, Math.min(160, weightKg));
        try {
            repo.setKv("height", String.valueOf(this.heightCm));
            repo.setKv("weight", String.valueOf(this.weightKg));
        } catch (SQLException ignored) {
        }
        save();
    }

    public void setSpeedMode(int m) {
        speedMode = Math.max(0, Math.min(2, m));
        try {
            repo.setKv("speed", String.valueOf(speedMode));
        } catch (SQLException ignored) {
        }
    }

    /** 一天走多少步：一天的距离 ÷ 步幅。个越高，步数越少。 */
    public double dailySteps() {
        return DAILY_KM * 1000 / strideM();
    }

    /** 累计步数。 */
    public double totalSteps() {
        return totalKm * 1000 / strideM();
    }

    /** 累计消耗（千卡）：走路约 0.6 kcal / kg / km。 */
    public double kcal() {
        return totalKm * 0.6 * weightKg;
    }

    /** 今天已经走了多少步（按今天的里程折）。 */
    public double todaySteps() {
        return todayKm() * 1000 / strideM();
    }

    // =============================================================
    // 时钟
    // =============================================================

    /**
     * 由后端根据页面心跳计算经过的真实时间并调用。
     *
     * @param realSeconds 上次有效心跳以来经过的真实秒数
     * @return 本次抵达的寺庙；没到就是 null
     */
    public Temple tick(double realSeconds) {
        if (realSeconds <= 0 || targetId == null) return null;
        double km = paceMps() * realSeconds * multiplier() / 1000.0;
        return advance(km);
    }

    /** 补登：没开着的那些路，事后用真实步数补回来。 */
    public Temple backfill(int steps) {
        if (steps <= 0 || targetId == null) return null;
        return advance(steps * strideM() / 1000.0);
    }

    private Temple advance(double km) {
        if (km <= 0 || targetId == null || lastVisitedId == null) return null;
        km = Math.min(km, remainingTotalKm());
        if (km <= 0) return null;
        rollDay();

        totalKm += km;
        kmOnLeg += km;
        todayKm += km;
        streakCache = -1;
        String d = LocalDate.now().toString();
        if (!d.equals(activityMarked)) {
            activityMarked = d;
            try {
                repo.markActivity(LocalDate.now());
            } catch (SQLException ignored) {
            }
        }

        Temple arrived = null;
        int guard = 0;
        while (targetId != null && kmOnLeg >= legTotal() && guard++ < Temples.all().size()) {
            double total = legTotal();
            kmOnLeg -= total;
            String id = targetId;
            markVisited(id, totalKm - kmOnLeg);
            arrived = Temples.byId(id);
            pickNextTarget();
        }

        save();
        return arrived;
    }

    private void rollDay() {
        LocalDate now = LocalDate.now();
        if (!now.equals(today)) {
            today = now;
            todayKm = 0;
            streakCache = -1;
        }
    }

    // =============================================================
    // 进度 / 路线
    // =============================================================
    public Temple target() {
        return targetId == null ? null : Temples.byId(targetId);
    }

    public double legTotal() {
        Temple from = Temples.byId(lastVisitedId);
        Temple to = target();
        if (from == null || to == null) return 0;
        return Math.max(1, Temples.roadKm(from, to));
    }

    public double progress() {
        return kmOnLeg;
    }

    public double ratio() {
        double t = legTotal();
        return t <= 0 ? 1 : Math.min(1, kmOnLeg / t);
    }

    /** 第几天：走的路 ÷ 一天的路。不是数出来的，是算出来的。 */
    public int day() {
        return 1 + (int) Math.floor(totalKm / DAILY_KM);
    }

    public double totalKm() {
        return totalKm;
    }

    public double todayKm() {
        rollDay();
        return todayKm;
    }

    /** 从当前位置把剩下的所有寺都走完，还有多少公里。 */
    public double remainingTotalKm() {
        if (targetId == null) return 0;
        double sum = Math.max(0, legTotal() - kmOnLeg);
        List<String> seq = routeOrder != null ? routeOrder : Temples.ROUTE;
        int idx = seq.indexOf(targetId);
        if (idx < 0) return sum;
        Temple prev = target();
        for (int i = idx + 1; i < seq.size(); i++) {
            Temple next = Temples.byId(seq.get(i));
            if (next == null || visited.contains(next.id())) continue;
            sum += Temples.roadKm(prev, next);
            prev = next;
        }
        return sum;
    }

    /** 按当前这一档，把剩下的全走完还要多少秒真实时间。 */
    public double secondsForRest() {
        double perSecond = paceMps() * multiplier() / 1000.0;
        return remainingTotalKm() / Math.max(1e-6, perSecond);
    }

    /** 按当前这一档的速度，走完这一程还要多少秒真实时间。 */
    public double secondsToTarget() {
        double remain = Math.max(0, legTotal() - kmOnLeg);
        double perSecond = paceMps() * multiplier() / 1000.0;   // 每秒多少公里
        return remain / Math.max(1e-6, perSecond);
    }

    public Set<String> visited() {
        return visited;
    }

    public String lastVisitedId() {
        return lastVisitedId;
    }

    public Temple lastVisited() {
        return lastVisitedId == null ? null : Temples.byId(lastVisitedId);
    }

    public List<Repo.Visit> visits() {
        if (visitCache == null) {
            try {
                visitCache = repo.visits();
            } catch (SQLException e) {
                visitCache = List.of();
            }
        }
        return visitCache;
    }

    public int streak() {
        if (streakCache >= 0) return streakCache;
        int n = 0;
        try {
            Set<LocalDate> set = new HashSet<>(repo.activityDates());
            LocalDate d = LocalDate.now();
            if (!set.contains(d)) d = d.minusDays(1);
            while (set.contains(d)) {
                n++;
                d = d.minusDays(1);
            }
        } catch (SQLException ignored) {
        }
        streakCache = n;
        return n;
    }

    public int lastOpenAgo() {
        return lastOpenAgo;
    }

    // =============================================================
    // 起点 / 路线
    // =============================================================
    public String homeCity() {
        return homeCityId;
    }

    public List<String> routeOrder() {
        return routeOrder == null ? Temples.ROUTE : routeOrder;
    }

    /** 还没有起点：等他选城市。 */
    public boolean isStarted() {
        return !visited.isEmpty();
    }

    private void seedStart(Temple t) {
        try {
            repo.clearVisits();
            repo.addVisit(t.id(), 1, 0);
        } catch (SQLException ignored) {
        }
        visited.clear();
        visited.add(t.id());
        lastVisitedId = t.id();
        visitCache = null;
        totalKm = 0;
        kmOnLeg = 0;
        todayKm = 0;
        streakCache = -1;
    }

    public boolean isFirstRun() {
        return firstRun;
    }

    public void markOnboarded() {
        firstRun = false;
        if (visited.isEmpty()) {
            seedStart(Temples.nearestTemple(116.41, 39.90));
        }
        try {
            repo.setKv("onboarded", "1");
        } catch (SQLException ignored) {
        }
    }

    public void setHomeCity(String name) {
        homeCityId = name;
        try {
            repo.setKv("home_city", name);
        } catch (SQLException ignored) {
        }

        // 判断"还没真正开始"看的是到访记录，不是里程——
        // 页面开始心跳后就在走，用里程判断的话永远都是"走过了"。
        if (visited.size() <= 1) {
            Cities.City c = Cities.byName(name);
            seedStart(Temples.nearestTemple(c.lon(), c.lat()));
        }

        replan();
        pickNextTarget();
        save();
    }

    public void replan() {
        String from = lastVisitedId == null ? Temples.HOME_ID : lastVisitedId;
        replan(from);
    }

    private void replan(String from) {
        List<String> planned = Route.plan(from);

        List<String> out = new ArrayList<>();
        for (Repo.Visit v : visits()) out.add(v.templeId());
        for (String id : planned) {
            if (!visited.contains(id)) out.add(id);
        }
        routeOrder = out;
        try {
            repo.setKv("route", String.join(",", out));
        } catch (SQLException ignored) {
        }
    }

    public void reset() {
        try {
            repo.clearProgress();
        } catch (SQLException e) {
            throw new IllegalStateException("无法清空行脚进度", e);
        }
        visited.clear();
        visitCache = null;
        targetId = null;
        lastVisitedId = null;
        totalKm = 0;
        kmOnLeg = 0;
        todayKm = 0;
        today = LocalDate.now();
        activityMarked = null;
        streakCache = -1;
        Cities.City city = Cities.byName(homeCityId);
        seedStart(Temples.nearestTemple(city.lon(), city.lat()));
        replan();
        pickNextTarget();
        save();
    }

    // =============================================================
    private void pickNextTarget() {
        targetId = null;
        if (visited.isEmpty()) return;          // 还没选起点，谁也不是目的地
        List<String> seq = routeOrder != null ? routeOrder : Temples.ROUTE;
        for (String id : seq) {
            if (!visited.contains(id)) {
                targetId = id;
                return;
            }
        }
    }

    private void markVisited(String id, double km) {
        visited.add(id);
        lastVisitedId = id;
        try {
            repo.addVisit(id, 1 + (int) Math.floor(km / DAILY_KM), km);
        } catch (SQLException ignored) {
        }
        visitCache = null;
    }

    /** Every acknowledged API mutation persists before its response is sent. */
    public void flush() throws SQLException {
        rollDay();
        repo.saveState(new Repo.State(day(), kmOnLeg, targetId,
                (int) Math.round(todaySteps()), todayKm, totalKm));
        repo.setKv("today_date", today.toString());
    }

    private void save() {
        try {
            flush();
        } catch (SQLException e) {
            throw new IllegalStateException("无法保存行脚进度", e);
        }
    }
}
