package com.yunshang.xunli.db;

import com.yunshang.xunli.model.Temple;
import com.yunshang.xunli.web.Json;

import java.nio.file.Path;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 数据库持久层：支持本地 SQLite（单文件）以及云端 Firebase SQL Connect（PostgreSQL）。
 */
public final class Repo implements AutoCloseable {

    /** 到过一座寺。 */
    public record Visit(String templeId, int day, double km, String at) {}

    /** 进度快照。 */
    public record State(int day, double kmOnLeg, String targetId, int todaySteps, double todayKm, double totalKm) {}

    private record WalkDay(int steps, double km) {}

    private static final DateTimeFormatter LOCAL_DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Connection c;
    private final Path file;
    private final FirebaseSqlClient sql;
    private final String userId;
    private final String encodedUserId;
    private final Map<String, String> kvCache = new HashMap<>();
    private final List<Visit> visitsCache = new ArrayList<>();
    private final Set<String> visitedSet = new HashSet<>();
    private final Map<Integer, WalkDay> walkDaysCache = new HashMap<>();
    private final Set<String> activityCache = new HashSet<>();
    private final Map<String, String> checkinsMetaCache = new HashMap<>();

    public Repo(FirebaseSqlClient sql, String userId) throws SQLException {
        this.c = null;
        this.file = null;
        this.sql = Objects.requireNonNull(sql, "sql");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.encodedUserId = FirebaseSqlClient.urlEncode(userId);
        loadFromPostgres();
    }

    public Repo(Path file) throws SQLException {
        this.sql = null;
        this.userId = null;
        this.encodedUserId = null;
        this.file = file;
        this.c = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement s = c.createStatement()) {
            s.execute("PRAGMA journal_mode=WAL");
            s.execute("PRAGMA foreign_keys=ON");
        }
        init();
    }

    private void loadFromPostgres() throws SQLException {
        for (Map<String, Object> row : sql.getList("user_kv?user_id=eq." + encodedUserId + "&select=k,v")) {
            String k = FirebaseSqlClient.str(row, "k");
            String v = FirebaseSqlClient.str(row, "v");
            if (k != null && v != null) kvCache.put(k, v);
        }
        for (Map<String, Object> row : sql.getList("visits?user_id=eq." + encodedUserId + "&select=temple_id,day,km,visited_at&order=id.asc")) {
            String templeId = FirebaseSqlClient.str(row, "temple_id");
            int day = (int) FirebaseSqlClient.num(row, "day", 1);
            double km = FirebaseSqlClient.dbl(row, "km", 0);
            String at = FirebaseSqlClient.str(row, "visited_at");
            if (templeId != null) {
                visitsCache.add(new Visit(templeId, day, km, at == null ? "" : at));
                visitedSet.add(templeId);
            }
        }
        for (Map<String, Object> row : sql.getList("walk_days?user_id=eq." + encodedUserId + "&select=day,steps,km")) {
            int day = (int) FirebaseSqlClient.num(row, "day", 0);
            int steps = (int) FirebaseSqlClient.num(row, "steps", 0);
            double km = FirebaseSqlClient.dbl(row, "km", 0);
            if (day > 0) walkDaysCache.put(day, new WalkDay(steps, km));
        }
        for (Map<String, Object> row : sql.getList("user_activity?user_id=eq." + encodedUserId + "&select=d")) {
            String d = FirebaseSqlClient.str(row, "d");
            if (d != null) activityCache.add(d);
        }
        for (Map<String, Object> row : sql.getList("checkins?user_id=eq." + encodedUserId + "&select=temple_id,updated_at")) {
            String templeId = FirebaseSqlClient.str(row, "temple_id");
            String updatedAt = FirebaseSqlClient.str(row, "updated_at");
            if (templeId != null) checkinsMetaCache.put(templeId, updatedAt == null ? "" : updatedAt);
        }
    }

    public Path file() {
        return file;
    }

    private void init() throws SQLException {
        try (Statement s = c.createStatement()) {
            s.execute("""
                    CREATE TABLE IF NOT EXISTS temple (
                      id       TEXT PRIMARY KEY,
                      name     TEXT NOT NULL,
                      city     TEXT,
                      province TEXT,
                      lon      REAL,
                      lat      REAL,
                      bg       TEXT,
                      mid      TEXT,
                      fg       TEXT,
                      pal      TEXT,
                      feature  TEXT,
                      blurb    TEXT
                    )""");
            s.execute("""
                    CREATE TABLE IF NOT EXISTS visit (
                      id        INTEGER PRIMARY KEY AUTOINCREMENT,
                      temple_id TEXT NOT NULL UNIQUE REFERENCES temple(id),
                      day       INTEGER NOT NULL,
                      km        REAL NOT NULL,
                      at        TEXT NOT NULL
                    )""");
            s.execute("""
                    CREATE TABLE IF NOT EXISTS walk_day (
                      day   INTEGER PRIMARY KEY,
                      steps INTEGER NOT NULL DEFAULT 0,
                      km    REAL NOT NULL DEFAULT 0
                    )""");
            s.execute("CREATE TABLE IF NOT EXISTS kv (k TEXT PRIMARY KEY, v TEXT)");
            s.execute("CREATE TABLE IF NOT EXISTS activity (d TEXT PRIMARY KEY)");
            s.execute("CREATE TABLE IF NOT EXISTS checkin (temple_id TEXT PRIMARY KEY, image BLOB NOT NULL, updated_at TEXT NOT NULL)");
        }
    }

    // ---------------------------------------------------------------
    public void seedTemples(List<Temple> all) throws SQLException {
        if (sql != null) return;
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO temple(id,name,city,province,lon,lat,bg,mid,fg,pal,feature,blurb)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT(id) DO UPDATE SET
                  name=excluded.name, city=excluded.city, province=excluded.province,
                  lon=excluded.lon, lat=excluded.lat, bg=excluded.bg, mid=excluded.mid,
                  fg=excluded.fg, pal=excluded.pal, feature=excluded.feature, blurb=excluded.blurb
                """)) {
            c.setAutoCommit(false);
            for (Temple t : all) {
                ps.setString(1, t.id());
                ps.setString(2, t.name());
                ps.setString(3, t.city());
                ps.setString(4, t.province());
                ps.setDouble(5, t.lon());
                ps.setDouble(6, t.lat());
                ps.setString(7, t.bg());
                ps.setString(8, t.mid());
                ps.setString(9, t.fg());
                ps.setString(10, t.pal());
                ps.setString(11, t.feature());
                ps.setString(12, t.blurb());
                ps.addBatch();
            }
            ps.executeBatch();
            c.setAutoCommit(true);
        }
    }

    // ---------------------------------------------------------------
    public State loadState(int fallbackDay) throws SQLException {
        Map<String, String> kv;
        if (sql != null) {
            kv = kvCache;
        } else {
            kv = new HashMap<>();
            try (Statement s = c.createStatement();
                 ResultSet rs = s.executeQuery("SELECT k, v FROM kv")) {
                while (rs.next()) kv.put(rs.getString(1), rs.getString(2));
            }
        }
        int day = kv.containsKey("day") ? Integer.parseInt(kv.get("day")) : fallbackDay;
        double km = kv.containsKey("km") ? Double.parseDouble(kv.get("km")) : 0;
        String target = kv.get("target");
        int steps = kv.containsKey("today_steps") ? Integer.parseInt(kv.get("today_steps")) : 0;
        double tkm = kv.containsKey("today_km") ? Double.parseDouble(kv.get("today_km")) : 0;
        double total = kv.containsKey("total_km") ? Double.parseDouble(kv.get("total_km")) : 0;
        return new State(day, km, target, steps, tkm, total);
    }

    public void saveState(State st) throws SQLException {
        if (sql != null) {
            Map<String, String> next = new LinkedHashMap<>();
            next.put("day", String.valueOf(st.day()));
            next.put("km", String.valueOf(st.kmOnLeg()));
            next.put("target", st.targetId() == null ? "" : st.targetId());
            next.put("today_steps", String.valueOf(st.todaySteps()));
            next.put("today_km", String.valueOf(st.todayKm()));
            next.put("total_km", String.valueOf(st.totalKm()));
            List<Map<String, Object>> batch = new ArrayList<>(next.size());
            for (var entry : next.entrySet()) {
                if (!entry.getValue().equals(kvCache.get(entry.getKey()))) {
                    batch.add(Json.object("user_id", userId, "k", entry.getKey(), "v", entry.getValue()));
                }
            }
            if (!batch.isEmpty()) {
                sql.postJson("user_kv?on_conflict=user_id,k", batch, "resolution=merge-duplicates,return=minimal");
                kvCache.putAll(next);
            }
            return;
        }
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO kv(k,v) VALUES(?,?) ON CONFLICT(k) DO UPDATE SET v=excluded.v")) {
            put(ps, "day", String.valueOf(st.day()));
            put(ps, "km", String.valueOf(st.kmOnLeg()));
            put(ps, "target", st.targetId() == null ? "" : st.targetId());
            put(ps, "today_steps", String.valueOf(st.todaySteps()));
            put(ps, "today_km", String.valueOf(st.todayKm()));
            put(ps, "total_km", String.valueOf(st.totalKm()));
            ps.executeBatch();
        }
    }

    private static void put(PreparedStatement ps, String k, String v) throws SQLException {
        ps.setString(1, k);
        ps.setString(2, v);
        ps.addBatch();
    }

    // ---------------------------------------------------------------
    public void addVisit(String templeId, int day, double km) throws SQLException {
        if (sql != null) {
            if (visitedSet.contains(templeId)) return;
            String at = LocalDateTime.now().format(LOCAL_DATETIME);
            Map<String, Object> row = Json.object(
                    "user_id", userId,
                    "temple_id", templeId,
                    "day", day,
                    "km", km,
                    "visited_at", at
            );
            sql.postJson("visits?on_conflict=user_id,temple_id", List.of(row), "resolution=ignore-duplicates,return=minimal");
            visitedSet.add(templeId);
            visitsCache.add(new Visit(templeId, day, km, at));
            return;
        }
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT OR IGNORE INTO visit(temple_id, day, km, at) VALUES(?,?,?,datetime('now','localtime'))")) {
            ps.setString(1, templeId);
            ps.setInt(2, day);
            ps.setDouble(3, km);
            ps.executeUpdate();
        }
    }

    public List<Visit> visits() throws SQLException {
        if (sql != null) return List.copyOf(visitsCache);
        List<Visit> out = new ArrayList<>();
        try (Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                     "SELECT temple_id, day, km, at FROM visit ORDER BY id ASC")) {
            while (rs.next()) {
                out.add(new Visit(rs.getString(1), rs.getInt(2), rs.getDouble(3), rs.getString(4)));
            }
        }
        return out;
    }

    public Set<String> visitedIds() throws SQLException {
        if (sql != null) return new HashSet<>(visitedSet);
        Set<String> out = new HashSet<>();
        for (Visit v : visits()) out.add(v.templeId());
        return out;
    }

    public void logDay(int day, int steps, double km) throws SQLException {
        if (sql != null) {
            WalkDay existing = walkDaysCache.get(day);
            if (existing != null && existing.steps() == steps && Double.compare(existing.km(), km) == 0) return;
            Map<String, Object> row = Json.object(
                    "user_id", userId,
                    "day", day,
                    "steps", steps,
                    "km", km
            );
            sql.postJson("walk_days?on_conflict=user_id,day", List.of(row), "resolution=merge-duplicates,return=minimal");
            walkDaysCache.put(day, new WalkDay(steps, km));
            return;
        }
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO walk_day(day, steps, km) VALUES(?,?,?)
                ON CONFLICT(day) DO UPDATE SET steps=excluded.steps, km=excluded.km
                """)) {
            ps.setInt(1, day);
            ps.setInt(2, steps);
            ps.setDouble(3, km);
            ps.executeUpdate();
        }
    }

    public int totalSteps() throws SQLException {
        if (sql != null) {
            int sum = 0;
            for (WalkDay d : walkDaysCache.values()) sum += d.steps();
            return sum;
        }
        try (Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT COALESCE(SUM(steps),0) FROM walk_day")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    /** 记一个"今天走过"的日历日。连续天数就是这张表的连续段。 */
    public void markActivity(LocalDate d) throws SQLException {
        if (sql != null) {
            String ds = d.toString();
            if (activityCache.contains(ds)) return;
            sql.postJson("user_activity?on_conflict=user_id,d",
                    List.of(Json.object("user_id", userId, "d", ds)),
                    "resolution=ignore-duplicates,return=minimal");
            activityCache.add(ds);
            return;
        }
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT OR IGNORE INTO activity(d) VALUES(?)")) {
            ps.setString(1, d.toString());
            ps.executeUpdate();
        }
    }

    public java.util.List<LocalDate> activityDates() throws SQLException {
        if (sql != null) {
            List<LocalDate> out = new ArrayList<>(activityCache.size());
            for (String s : activityCache) {
                try { out.add(LocalDate.parse(s)); } catch (Exception ignored) {}
            }
            out.sort(Comparator.reverseOrder());
            return out;
        }
        java.util.List<LocalDate> out = new java.util.ArrayList<>();
        try (Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT d FROM activity ORDER BY d DESC")) {
            while (rs.next()) {
                try {
                    out.add(LocalDate.parse(rs.getString(1)));
                } catch (Exception ignored) {
                }
            }
        }
        return out;
    }

    /** 有记录的那些天，平均每天走了多少（真实公里）。 */
    public double[] avgKm() throws SQLException {
        if (sql != null) {
            double sum = 0;
            int count = 0;
            for (WalkDay d : walkDaysCache.values()) {
                if (d.km() > 0) { sum += d.km(); count++; }
            }
            return new double[]{sum, count};
        }
        try (Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                     "SELECT COALESCE(SUM(km),0), COUNT(*) FROM walk_day WHERE km > 0")) {
            if (rs.next()) return new double[]{rs.getDouble(1), rs.getInt(2)};
        }
        return new double[]{0, 0};
    }

    public String getKv(String k, String def) throws SQLException {
        if (sql != null) return kvCache.getOrDefault(k, def);
        try (PreparedStatement ps = c.prepareStatement("SELECT v FROM kv WHERE k=?")) {
            ps.setString(1, k);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : def;
            }
        }
    }

    public void setKv(String k, String v) throws SQLException {
        if (sql != null) {
            String val = v == null ? "" : v;
            if (val.equals(kvCache.get(k))) return;
            sql.postJson("user_kv?on_conflict=user_id,k",
                    List.of(Json.object("user_id", userId, "k", k, "v", val)),
                    "resolution=merge-duplicates,return=minimal");
            kvCache.put(k, val);
            return;
        }
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO kv(k,v) VALUES(?,?) ON CONFLICT(k) DO UPDATE SET v=excluded.v")) {
            ps.setString(1, k);
            ps.setString(2, v);
            ps.executeUpdate();
        }
    }

    public Map<String, String> checkins() throws SQLException {
        if (sql != null) return new LinkedHashMap<>(checkinsMetaCache);
        Map<String, String> out = new LinkedHashMap<>();
        try (Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT temple_id, updated_at FROM checkin")) {
            while (rs.next()) out.put(rs.getString(1), rs.getString(2));
        }
        return out;
    }

    public byte[] getCheckinImage(String templeId) throws SQLException {
        if (sql != null) {
            if (!checkinsMetaCache.containsKey(templeId)) return null;
            List<Map<String, Object>> rows = sql.getList(
                    "checkins?user_id=eq." + encodedUserId
                            + "&temple_id=eq." + FirebaseSqlClient.urlEncode(templeId)
                            + "&select=image_b64&limit=1");
            if (rows.isEmpty()) return null;
            String b64 = FirebaseSqlClient.str(rows.get(0), "image_b64");
            if (b64 == null || b64.isBlank()) return null;
            return Base64.getDecoder().decode(b64);
        }
        try (PreparedStatement ps = c.prepareStatement("SELECT image FROM checkin WHERE temple_id=?")) {
            ps.setString(1, templeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBytes(1) : null;
            }
        }
    }

    public void saveCheckin(String templeId, byte[] imageBytes) throws SQLException {
        String updatedAt = LocalDateTime.now().format(LOCAL_DATETIME);
        if (sql != null) {
            Map<String, Object> row = Json.object(
                    "user_id", userId,
                    "temple_id", templeId,
                    "image_b64", Base64.getEncoder().encodeToString(imageBytes),
                    "updated_at", updatedAt
            );
            sql.postJson("checkins?on_conflict=user_id,temple_id", List.of(row), "resolution=merge-duplicates,return=minimal");
            checkinsMetaCache.put(templeId, updatedAt);
            return;
        }
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO checkin(temple_id, image, updated_at) VALUES(?,?,?)
                ON CONFLICT(temple_id) DO UPDATE SET image=excluded.image, updated_at=excluded.updated_at
                """)) {
            ps.setString(1, templeId);
            ps.setBytes(2, imageBytes);
            ps.setString(3, updatedAt);
            ps.executeUpdate();
        }
    }

    public void deleteCheckin(String templeId) throws SQLException {
        if (sql != null) {
            sql.delete("checkins?user_id=eq." + encodedUserId
                    + "&temple_id=eq." + FirebaseSqlClient.urlEncode(templeId));
            checkinsMetaCache.remove(templeId);
            return;
        }
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM checkin WHERE temple_id=?")) {
            ps.setString(1, templeId);
            ps.executeUpdate();
        }
    }

    public void clearVisits() throws SQLException {
        if (sql != null) {
            sql.delete("visits?user_id=eq." + encodedUserId);
            visitsCache.clear();
            visitedSet.clear();
            return;
        }
        try (Statement s = c.createStatement()) {
            s.execute("DELETE FROM visit");
        }
    }

    /** Clear this account's journey while retaining its body, city and preferences. */
    public void clearProgress() throws SQLException {
        if (sql != null) {
            sql.delete("visits?user_id=eq." + encodedUserId);
            sql.delete("walk_days?user_id=eq." + encodedUserId);
            sql.delete("user_activity?user_id=eq." + encodedUserId);
            sql.delete("checkins?user_id=eq." + encodedUserId);
            visitsCache.clear();
            visitedSet.clear();
            walkDaysCache.clear();
            activityCache.clear();
            checkinsMetaCache.clear();
            return;
        }
        try (Statement s = c.createStatement()) {
            s.execute("DELETE FROM visit");
            s.execute("DELETE FROM walk_day");
            s.execute("DELETE FROM activity");
            s.execute("DELETE FROM checkin");
        }
    }

    public void clearAll() throws SQLException {
        if (sql != null) {
            clearProgress();
            sql.delete("user_kv?user_id=eq." + encodedUserId);
            kvCache.clear();
            return;
        }
        try (Statement s = c.createStatement()) {
            s.execute("DELETE FROM visit");
            s.execute("DELETE FROM walk_day");
            s.execute("DELETE FROM kv");
            s.execute("DELETE FROM activity");
            s.execute("DELETE FROM checkin");
        }
    }

    @Override
    public void close() {
        if (c == null) return;
        try {
            c.close();
        } catch (SQLException ignored) {
        }
    }
}
