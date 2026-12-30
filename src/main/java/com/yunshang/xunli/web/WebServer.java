package com.yunshang.xunli.web;

import com.sun.net.httpserver.*;
import com.yunshang.xunli.art.SceneRenderer;
import com.yunshang.xunli.data.Cities;
import com.yunshang.xunli.data.Temples;
import com.yunshang.xunli.db.FirebaseSqlClient;
import com.yunshang.xunli.input.HealthImport;
import com.yunshang.xunli.input.ImageStepReader;
import com.yunshang.xunli.model.Temple;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.SQLException;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;
import java.util.zip.*;
import static com.yunshang.xunli.web.Json.object;

/** Multi-user HTTP backend. All drawing is headless; audio belongs to the browser. */
public final class WebServer implements AutoCloseable {
    private static final int UPLOAD_LIMIT = 20 * 1024 * 1024;
    private static final String COOKIE = "xunli_session";
    private final HttpServer server;
    private final ExecutorService executor = Executors.newFixedThreadPool(8);
    private final FirebaseSqlClient sql;
    private final AuthStore auth;
    private final Path data;
    private final Set<String> origins;
    private final boolean secureCookie;
    private final ConcurrentHashMap<String, UserJourney> journeys = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, byte[]> images = new ConcurrentHashMap<>();
    private final Map<String, ArrayDeque<Long>> attempts = new HashMap<>();

    public WebServer(String host, int port, Path data, Set<String> origins, boolean secureCookie) throws IOException, SQLException {
        this(host, port, data, origins, secureCookie, FirebaseSqlClient.fromEnv());
    }

    public WebServer(String host, int port, Path data, Set<String> origins, boolean secureCookie, FirebaseSqlClient sql) throws IOException, SQLException {
        this.data = data.toAbsolutePath(); this.origins = Set.copyOf(origins); this.secureCookie = secureCookie;
        this.sql = sql;
        if (sql != null) {
            auth = new AuthStore(sql);
        } else {
            Files.createDirectories(this.data.resolve("users"));
            auth = new AuthStore(this.data.resolve("accounts.db"));
        }
        server = HttpServer.create(new InetSocketAddress(host, port), 64);
        server.createContext("/", this::handle); server.setExecutor(executor);
    }
    public void start() { server.start(); }
    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        TimeZone.setDefault(TimeZone.getTimeZone(env("XUNLI_ZONE", "Asia/Shanghai")));
        int port = Integer.parseInt(env("BACKEND_PORT", "8080"));
        String host = env("BACKEND_HOST", "127.0.0.1");
        Set<String> origins = Arrays.stream(env("FRONTEND_ORIGINS", "http://127.0.0.1:5173,http://localhost:5173").split(","))
                .map(String::trim).filter(value -> !value.isEmpty()).collect(Collectors.toSet());
        WebServer app = new WebServer(host, port, Path.of(env("XUNLI_DATA_DIR", "data/web")), origins,
                Boolean.parseBoolean(env("COOKIE_SECURE", "false")));
        Runtime.getRuntime().addShutdownHook(new Thread(app::close));
        app.start();
        System.out.printf("云上巡礼后端 http://%s:%d · 数据 %s%n", host, port,
                app.sql != null ? "Firebase SQL (PostgreSQL)" : app.data);
    }
    /**
     * 校验写请求的 Origin 是否可信：优先匹配静态白名单；当开启 auto 模式且经本机前端代理转发时，
     * 按 X-Forwarded-Proto 与 X-Forwarded-Host 动态校验精确同源。
     *
     * @param exchange HTTP 请求上下文
     * @param origin   浏览器上报的 Origin 请求头
     * @return 来源可信返回 true，否则返回 false
     */
    private boolean isTrustedOrigin(HttpExchange exchange, String origin) {
        if (origin == null || origin.isEmpty()) return false;
        if (origins.contains(origin)) return true;
        if (!origins.contains("auto") || !exchange.getRemoteAddress().getAddress().isLoopbackAddress()) return false;
        String forwardedHost = exchange.getRequestHeaders().getFirst("X-Forwarded-Host");
        if (forwardedHost == null || forwardedHost.isBlank()) return false;
        String host = forwardedHost.trim();
        if (!host.matches("[A-Za-z0-9.\\-:\\[\\]]+")) return false;
        String forwardedProto = exchange.getRequestHeaders().getFirst("X-Forwarded-Proto");
        String proto = forwardedProto == null ? "" : forwardedProto.trim().toLowerCase(Locale.ROOT);
        if (secureCookie ? !proto.equals("https") : (!proto.equals("http") && !proto.equals("https"))) return false;
        return origin.equalsIgnoreCase(proto + "://" + host);
    }

    private static String env(String key, String fallback) { return System.getenv().getOrDefault(key, fallback); }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            String path = exchange.getRequestURI().getPath(), method = exchange.getRequestMethod();
            if (!method.equals("GET") && !method.equals("POST")) throw new ApiError(405, "不支持这个请求方法");
            if (method.equals("POST") && !isTrustedOrigin(exchange, exchange.getRequestHeaders().getFirst("Origin"))) {
                throw new ApiError(403, "请求来源不受信任，请从本站操作");
            }
            if (path.equals("/api/health")) { requireGet(method); json(exchange, 200, object("status", "ok")); return; }
            if (path.equals("/api/catalog")) {
                requireGet(method);
                json(exchange, 200, object("temples", Temples.all(), "cities", Cities.ALL,
                        "outlines", List.of(Temples.CHINA, Temples.HAINAN, Temples.TAIWAN))); return;
            }
            if (path.matches("/api/temples/[^/]+/image")) {
                requireGet(method); String id = path.split("/")[3];
                Temple temple = Temples.byId(id);
                if (temple == null) throw new ApiError(404, "没有这座寺庙");
                byte[] bytes = images.computeIfAbsent(id, key -> png(SceneRenderer.render(temple, 900, 600)));
                exchange.getResponseHeaders().set("Cache-Control", "public, max-age=86400");
                bytes(exchange, 200, "image/png", bytes); return;
            }
            if (path.equals("/api/auth/register") || path.equals("/api/auth/login")) {
                requirePost(method); rateLimit(exchange);
                Map<String, String> form = form(exchange);
                AuthStore.Login login = path.endsWith("register") ? auth.register(required(form, "username"), required(form, "password"))
                        : auth.login(required(form, "username"), required(form, "password"));
                cookie(exchange, login.token(), 604800);
                json(exchange, 200, object("user", login.user())); return;
            }
            String token = token(exchange);
            AuthStore.User user = auth.authenticate(token);
            if (user == null) throw new ApiError(401, "请先登录，或重新登录继续行脚");
            if (path.equals("/api/auth/me")) { requireGet(method); json(exchange, 200, object("user", user)); return; }
            if (path.equals("/api/auth/logout")) {
                requirePost(method); auth.logout(token); cookie(exchange, "", 0);
                json(exchange, 200, object("ok", true)); return;
            }
            if (path.startsWith("/api/import/")) {
                requirePost(method);
                json(exchange, 200, importFile(exchange, path)); return;
            }
            UserJourney runtime = runtime(user);
            if (path.startsWith("/api/checkins/")) {
                handleCheckin(exchange, path, method, runtime);
                return;
            }
            synchronized (runtime) {
                if (path.equals("/api/state")) requireGet(method);
                else {
                    requirePost(method);
                    Map<String, String> f = form(exchange);
                    switch (path) {
                        case "/api/journey/start" -> {
                            String city = required(f, "city");
                            if (Cities.ALL.stream().noneMatch(c -> c.name().equals(city))) throw new ApiError(400, "请选择列表中的城市");
                            runtime.stopTabs(); runtime.journey.setHomeCity(city); runtime.journey.markOnboarded();
                        }
                        case "/api/journey/body" -> runtime.journey.setBody(number(f, "height", 120, 220), number(f, "weight", 30, 160));
                        case "/api/journey/speed" -> runtime.journey.setSpeedMode(integer(f, "mode", 0, 2));
                        case "/api/journey/backfill" -> {
                            if (!runtime.journey.isStarted()) throw new ApiError(400, "请先选择出发城市");
                            runtime.journey.backfill(integer(f, "steps", 1, 1_000_000));
                        }
                        case "/api/journey/heartbeat" -> {
                            String tab = required(f, "tabId");
                            if (!tab.matches("[a-zA-Z0-9_-]{1,80}")) throw new ApiError(400, "页面标识不正确");
                            runtime.heartbeat(tab, bool(f, "active"));
                        }
                        case "/api/journey/preferences" -> {
                            boolean sound = bool(f, "sound"), music = bool(f, "music");
                            runtime.repo.setKv("sound_on", sound ? "1" : "0");
                            runtime.repo.setKv("music_on", music ? "1" : "0");
                        }
                        case "/api/journey/reset" -> {
                            if (!bool(f, "confirm")) throw new ApiError(400, "请先确认清空进度");
                            runtime.stopTabs(); runtime.journey.reset();
                        }
                        default -> throw new ApiError(404, "没有这个接口");
                    }
                    runtime.journey.flush();
                }
                json(exchange, 200, runtime.state());
            }
        } catch (ApiError error) {
            json(exchange, error.status, object("error", error.getMessage()));
        } catch (IllegalArgumentException error) {
            json(exchange, 400, object("error", error.getMessage() == null ? "输入格式不正确" : error.getMessage()));
        } catch (Exception error) {
            System.err.println("请求处理失败: " + error.getClass().getSimpleName());
            json(exchange, 500, object("error", "暂时无法完成操作，请稍后重试"));
        } finally { exchange.close(); }
    }

    private UserJourney runtime(AuthStore.User user) throws SQLException {
        UserJourney current = journeys.get(user.id());
        if (current != null) return current;
        synchronized (journeys) {
            current = journeys.get(user.id());
            if (current == null) {
                current = sql != null
                        ? new UserJourney(sql, user.id())
                        : new UserJourney(data.resolve("users").resolve(user.id() + ".db"));
                journeys.put(user.id(), current);
            }
            return current;
        }
    }

    private static final int CHECKIN_LIMIT = 2 * 1024 * 1024;

    private void handleCheckin(HttpExchange exchange, String path, String method, UserJourney runtime) throws Exception {
        String rest = path.substring("/api/checkins/".length());
        boolean isDelete = rest.endsWith("/delete");
        String templeId = isDelete ? rest.substring(0, rest.length() - "/delete".length()) : rest;
        if (templeId.isEmpty() || templeId.contains("/") || Temples.byId(templeId) == null) {
            throw new ApiError(404, "没有这座寺庙");
        }
        if (isDelete) {
            requirePost(method);
            synchronized (runtime) {
                runtime.repo.deleteCheckin(templeId);
                json(exchange, 200, runtime.state());
            }
            return;
        }
        if (method.equals("GET")) {
            byte[] data;
            synchronized (runtime) {
                data = runtime.repo.getCheckinImage(templeId);
            }
            if (data == null || data.length == 0) throw new ApiError(404, "尚未在此寺打卡");
            boolean isPng = data.length >= 8 && (data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G';
            exchange.getResponseHeaders().set("Cache-Control", "private, no-store");
            bytes(exchange, 200, isPng ? "image/png" : "image/jpeg", data);
            return;
        }
        requirePost(method);
        byte[] content = limitedCheckin(exchange.getRequestBody());
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new ApiError(400, "无法读取打卡照，请重试");
            ImageReader reader = readers.next();
            try {
                String fmt = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!fmt.equals("jpeg") && !fmt.equals("jpg") && !fmt.equals("png")) {
                    throw new ApiError(400, "仅支持 JPEG 或 PNG 格式的打卡照");
                }
                reader.setInput(input, true, true);
                if (reader.getWidth(0) > 4096 || reader.getHeight(0) > 4096) {
                    throw new ApiError(400, "打卡照尺寸过大，请重试");
                }
            } finally {
                reader.dispose();
            }
        }
        synchronized (runtime) {
            if (!runtime.journey.visited().contains(templeId)) {
                throw new ApiError(403, "仅抵达此寺后方可云上打卡");
            }
            runtime.repo.saveCheckin(templeId, content);
            json(exchange, 200, runtime.state());
        }
    }

    private static byte[] limitedCheckin(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(CHECKIN_LIMIT + 1);
        if (bytes.length > CHECKIN_LIMIT) throw new ApiError(413, "打卡照超过 2 MB 上限");
        if (bytes.length == 0) throw new ApiError(400, "未收到打卡照内容");
        return bytes;
    }

    private Map<String, Object> importFile(HttpExchange exchange, String path) throws Exception {
        if (!path.equals("/api/import/image") && !path.equals("/api/import/health")) throw new ApiError(404, "没有这个接口");
        byte[] content = limited(exchange.getRequestBody(), UPLOAD_LIMIT);
        if (path.endsWith("image")) {
            BufferedImage img;
            try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
                Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) throw new ApiError(400, "无法读取图片，请选择 PNG 或 JPG 截图");
                ImageReader reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    if ((long) reader.getWidth(0) * reader.getHeight(0) > 16_000_000L) throw new ApiError(400, "图片过大，请先裁剪步数区域");
                    img = reader.read(0);
                } finally { reader.dispose(); }
            }
            ImageStepReader.Result result = ImageStepReader.read(img);
            if (result.value() < 0) throw new ApiError(400, result.note());
            return object("steps", result.value(), "confidence", result.confidence(), "note", result.note(),
                    "preview", result.preview() == null ? null : "data:image/png;base64," + Base64.getEncoder().encodeToString(png(result.preview())));
        }
        Map<String, String> query = decodeForm(exchange.getRequestURI().getRawQuery());
        LocalDate date;
        try { date = LocalDate.parse(required(query, "date")); }
        catch (RuntimeException error) { throw new ApiError(400, "请选择有效日期"); }
        String filename = exchange.getRequestHeaders().getFirst("X-Filename");
        filename = filename == null ? "" : URLDecoder.decode(filename, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
        String extension = filename.contains(".") ? filename.substring(filename.lastIndexOf('.')) : "";
        if (!Set.of(".csv", ".xml", ".zip").contains(extension)) throw new ApiError(400, "请选择 .csv、.xml 或 .zip 健康数据");
        if (extension.equals(".zip")) { content = unzipExport(content); extension = ".xml"; }
        Path temp = Files.createTempFile("xunli-import-", extension);
        try {
            Files.write(temp, content);
            HealthImport.Result result = HealthImport.read(temp, date);
            if (result.steps() < 0) throw new ApiError(400, "无法识别这份健康数据，或所选日期没有步数记录");
            return object("steps", result.steps(), "source", result.source(), "note", result.note());
        } finally { Files.deleteIfExists(temp); }
    }
    private static byte[] unzipExport(byte[] zipped) throws IOException {
        try (ZipInputStream input = new ZipInputStream(new ByteArrayInputStream(zipped))) {
            ZipEntry entry; int entries = 0, expanded = 0;
            while ((entry = input.getNextEntry()) != null) {
                if (++entries > 1000) throw new ApiError(400, "压缩包内容过多，请上传 export.xml");
                byte[] bytes = limited(input, 64 * 1024 * 1024 - expanded);
                expanded += bytes.length;
                if (!entry.isDirectory() && (entry.getName().equals("export.xml") || entry.getName().endsWith("/export.xml"))) return bytes;
            }
        }
        throw new ApiError(400, "压缩包里没有 export.xml");
    }
    private static byte[] limited(InputStream input, int maximum) throws IOException {
        byte[] bytes = input.readNBytes(maximum + 1);
        if (bytes.length > maximum) throw new ApiError(413, "文件过大：上传限 20 MB，解压后限 64 MB");
        return bytes;
    }
    private static Map<String, String> form(HttpExchange e) throws IOException {
        String type = e.getRequestHeaders().getFirst("Content-Type");
        if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("application/x-www-form-urlencoded")) throw new ApiError(415, "请求格式不正确");
        return decodeForm(new String(limited(e.getRequestBody(), 16 * 1024), StandardCharsets.UTF_8));
    }
    private static Map<String, String> decodeForm(String text) {
        Map<String, String> values = new HashMap<>();
        if (text == null || text.isEmpty()) return values;
        for (String pair : text.split("&")) {
            String[] fields = pair.split("=", 2);
            String key = URLDecoder.decode(fields[0], StandardCharsets.UTF_8);
            String value = URLDecoder.decode(fields.length > 1 ? fields[1] : "", StandardCharsets.UTF_8);
            if (values.putIfAbsent(key, value) != null) throw new ApiError(400, "参数重复");
        }
        return values;
    }
    private static String required(Map<String, String> f, String key) {
        String value = f.get(key);
        if (value == null || value.isEmpty()) throw new ApiError(400, "请填写 " + key);
        return value;
    }
    private static double number(Map<String, String> f, String key, double min, double max) {
        double n;
        try { n = Double.parseDouble(required(f, key)); }
        catch (NumberFormatException error) { throw new ApiError(400, "请填写有效数值"); }
        if (!Double.isFinite(n) || n < min || n > max) throw new ApiError(400, "数值应在 " + min + " 至 " + max + " 之间");
        return n;
    }
    private static int integer(Map<String, String> f, String key, int min, int max) {
        String value = required(f, key);
        if (!value.matches("[0-9]{1,9}")) throw new ApiError(400, "请填写有效整数");
        int n = Integer.parseInt(value);
        if (n < min || n > max) throw new ApiError(400, "数值超出允许范围");
        return n;
    }
    private static boolean bool(Map<String, String> f, String key) {
        String value = required(f, key);
        if (!value.equals("true") && !value.equals("false")) throw new ApiError(400, "选项格式不正确");
        return value.equals("true");
    }
    private synchronized void rateLimit(HttpExchange exchange) {
        long now = System.currentTimeMillis();
        attempts.entrySet().removeIf(e -> e.getValue().isEmpty() || now - e.getValue().peekLast() > 60_000);
        String address = exchange.getRemoteAddress().getAddress().getHostAddress();
        // Only the local frontend proxy is trusted to supply a client address.
        // Its proxy always replaces this header rather than appending browser input.
        if (exchange.getRemoteAddress().getAddress().isLoopbackAddress()) {
            String forwarded = exchange.getRequestHeaders().getFirst("X-Forwarded-For");
            if (forwarded != null && forwarded.length() <= 64 && forwarded.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}|[0-9a-fA-F]*:[0-9a-fA-F:.]+")) {
                try { address = InetAddress.getByName(forwarded).getHostAddress(); }
                catch (UnknownHostException ignored) { /* Use socket address for malformed values. */ }
            }
        }
        ArrayDeque<Long> times = attempts.computeIfAbsent(address, ignored -> new ArrayDeque<>());
        while (!times.isEmpty() && now - times.peekFirst() > 60_000) times.removeFirst();
        if (times.size() >= 60) throw new ApiError(429, "操作过于频繁，请稍后再试");
        times.addLast(now);
    }
    private void cookie(HttpExchange e, String value, int maxAge) {
        e.getResponseHeaders().add("Set-Cookie", COOKIE + "=" + value + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=" + maxAge + (secureCookie ? "; Secure" : ""));
    }
    private static String token(HttpExchange e) {
        String cookies = e.getRequestHeaders().getFirst("Cookie");
        if (cookies != null) for (String cookie : cookies.split(";")) {
            String[] pair = cookie.trim().split("=", 2);
            if (pair.length == 2 && pair[0].equals(COOKIE)) return pair[1];
        }
        return null;
    }
    private static void requireGet(String method) { if (!method.equals("GET")) throw new ApiError(405, "请使用 GET"); }
    private static void requirePost(String method) { if (!method.equals("POST")) throw new ApiError(405, "请使用 POST"); }
    private static byte[] png(BufferedImage img) {
        try { ByteArrayOutputStream output = new ByteArrayOutputStream(); ImageIO.write(img, "png", output); return output.toByteArray(); }
        catch (IOException error) { throw new IllegalStateException("无法生成图片", error); }
    }
    private static void json(HttpExchange e, int status, Object value) throws IOException { bytes(e, status, "application/json; charset=utf-8", Json.encode(value).getBytes(StandardCharsets.UTF_8)); }
    private static void bytes(HttpExchange e, int status, String type, byte[] bytes) throws IOException {
        e.getResponseHeaders().set("Content-Type", type); e.sendResponseHeaders(status, bytes.length);
        e.getResponseBody().write(bytes);
    }
    @Override public void close() {
        server.stop(1); executor.shutdown();
        try { if (!executor.awaitTermination(5, TimeUnit.SECONDS)) executor.shutdownNow(); }
        catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        journeys.values().forEach(UserJourney::close);
        try { auth.close(); } catch (SQLException ignored) { System.err.println("账户数据库关闭失败"); }
    }
    private static final class ApiError extends RuntimeException {
        final int status;
        ApiError(int status, String message) { super(message); this.status = status; }
    }
}
