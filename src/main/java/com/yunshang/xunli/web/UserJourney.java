package com.yunshang.xunli.web;

import com.yunshang.xunli.core.DayPhase;
import com.yunshang.xunli.core.Journey;
import com.yunshang.xunli.data.Temples;
import com.yunshang.xunli.db.FirebaseSqlClient;
import com.yunshang.xunli.db.Repo;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import static com.yunshang.xunli.web.Json.object;

/** One account owns one database and one clock shared by all its tabs. Guard with this monitor. */
final class UserJourney implements AutoCloseable {
    final Repo repo;
    final Journey journey;
    private final Map<String, Long> tabs = new HashMap<>();
    private long lastPulse;
    private static final long LEASE_NANOS = 5_000_000_000L;

    UserJourney(FirebaseSqlClient sql, String userId) throws SQLException {
        repo = new Repo(sql, userId);
        journey = Journey.open(repo);
    }

    UserJourney(Path file) throws SQLException {
        repo = new Repo(file);
        repo.seedTemples(Temples.all());
        journey = Journey.open(repo);
    }

    void heartbeat(String tab, boolean active) throws SQLException {
        long now = System.nanoTime();
        tabs.entrySet().removeIf(e -> now - e.getValue() > LEASE_NANOS);
        boolean hadTab = tabs.containsKey(tab);
        if (!tabs.isEmpty() && (active || hadTab) && lastPulse > 0 && now - lastPulse <= LEASE_NANOS) {
            journey.tick((now - lastPulse) / 1_000_000_000.0);
        }
        if (active) {
            if (tabs.size() >= 32 && !hadTab) throw new IllegalArgumentException("打开的行脚页面过多，请关闭一些页面");
            tabs.put(tab, now);
        } else tabs.remove(tab);
        if (active || hadTab) lastPulse = now;
        journey.flush();
    }

    Map<String, Object> state() throws SQLException {
        DayPhase phase = DayPhase.now();
        return object("started", journey.isStarted(), "firstRun", journey.isFirstRun(),
                "homeCity", journey.homeCity(), "height", journey.heightCm(), "weight", journey.weightKg(),
                "speedMode", journey.speedMode(), "speedCaption", journey.speedCaption(),
                "stride", journey.strideM(), "cadence", journey.cadence(), "paceKmh", journey.paceMps() * 3.6,
                "dailySteps", journey.dailySteps(), "totalKm", journey.totalKm(), "todayKm", journey.todayKm(),
                "totalSteps", journey.totalSteps(), "todaySteps", journey.todaySteps(), "kcal", journey.kcal(),
                "day", journey.day(), "legKm", journey.progress(), "legTotal", journey.legTotal(),
                "ratio", journey.ratio(), "secondsToTarget", journey.secondsToTarget(),
                "secondsForRest", journey.secondsForRest(), "remainingKm", journey.remainingTotalKm(),
                "targetId", journey.target() == null ? null : journey.target().id(),
                "lastVisitedId", journey.lastVisitedId(), "visited", List.copyOf(journey.visited()),
                "route", journey.routeOrder(), "visits", journey.visits(), "checkins", repo.checkins(), "streak", journey.streak(),
                "lastOpenAgo", journey.lastOpenAgo(), "preferences", object("sound", !"0".equals(repo.getKv("sound_on", "1")),
                        "music", !"0".equals(repo.getKv("music_on", "1"))),
                "phase", object("name", phase.name().toLowerCase(Locale.ROOT), "label", phase.label()),
                "serverTime", Instant.now().toString());
    }

    void stopTabs() { tabs.clear(); lastPulse = 0; }
    @Override public void close() { repo.close(); }
}
