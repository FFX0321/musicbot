package com.musicbot;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.arbjerg.lavalink.client.Helpers;
import dev.arbjerg.lavalink.client.LavalinkClient;
import dev.arbjerg.lavalink.client.Link;
import dev.arbjerg.lavalink.client.NodeOptions;
import dev.arbjerg.lavalink.client.player.LavalinkLoadResult;
import dev.arbjerg.lavalink.client.player.PlaylistLoaded;
import dev.arbjerg.lavalink.client.player.SearchResult;
import dev.arbjerg.lavalink.client.player.Track;
import dev.arbjerg.lavalink.client.player.TrackLoaded;
import dev.arbjerg.lavalink.client.event.EmittedEvent;
import dev.arbjerg.lavalink.client.event.PlayerUpdateEvent;
import dev.arbjerg.lavalink.client.event.ReadyEvent;
import dev.arbjerg.lavalink.client.event.StatsEvent;
import dev.arbjerg.lavalink.client.event.TrackEndEvent;
import dev.arbjerg.lavalink.client.event.TrackExceptionEvent;
import dev.arbjerg.lavalink.client.event.TrackStartEvent;
import dev.arbjerg.lavalink.client.event.TrackStuckEvent;
import dev.arbjerg.lavalink.client.event.WebSocketClosedEvent;
import dev.arbjerg.lavalink.client.loadbalancing.RegionGroup;
import dev.arbjerg.lavalink.client.loadbalancing.builtin.VoiceRegionPenaltyProvider;
import dev.arbjerg.lavalink.libraries.jda.JDAVoiceUpdateListener;
import dev.arbjerg.lavalink.protocol.v4.Message;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.channel.middleman.AudioChannel;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.cache.CacheFlag;

import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpCookie;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Main extends ListenerAdapter {

    private static final String PREFIX = "!";
    // 한글 명령어 + 영어 별칭. 영문 키보드로 친 한글(wotod -> 재생)은 아래 변환기로 이 집합과 대조한다.
    private static final Set<String> KNOWN_COMMANDS = Set.of(
            "대시보드", "dashboard", "eotlqhem",
            "입장", "join", "dlqwkd",
            "퇴장", "나가", "leave", "stop", "disconnect", "dc","xhlwkd",
            "재생", "p", "play", "wotod",
            "스킵", "s", "skip", "next", "tmzlq",
            "일시정지", "pause", "dlftlwjdwl",
            "재개", "다시재생", "resume","woro",
            "볼륨", "vol", "volume", "qhffba",
            "현재곡", "np", "nowplaying", "now","gusworhr",
            "대기열", "큐", "q", "queue","eorlduf",
            "반복", "loop", "repeat", "qksqhr");
    private static final Set<String> REPEAT_ARGS = Set.of("한곡", "track", "전체", "queue", "해제", "off");
    private static final String INITIAL_CHARS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
    private static final String MEDIAL_CHARS = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ";
    // 초성 인덱스 -> 종성 인덱스 (없으면 -1)
    private static final int[] FINAL_BY_INITIAL = {1, 2, 4, 7, -1, 8, 16, 17, -1, 19, 20, 21, 22, -1, 23, 24, 25, 26, 27};

    private record JamoToken(boolean vowel, int index) {}
    private static final int DEFAULT_VOLUME = 30;
    private static final int MAX_HISTORY_SIZE = 30;
    private static final Gson GSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private static final Map<String, String> ENV = loadEnv();
    private static final String TOKEN_ENV_KEY = getEnv("DISCORD_TOKEN_KEY", "DISCORD_TOKEN");
    private static final String DISCORD_TOKEN = getEnv(TOKEN_ENV_KEY, "");
    private static final boolean DASHBOARD_ENABLED = !"false".equalsIgnoreCase(getEnv("DASHBOARD_ENABLED", "true"));
    private static final int LISTEN_PORT = DASHBOARD_ENABLED
            ? 9080
            : Integer.parseInt(getEnv("BOT_API_PORT", "9082"));
    private static final List<String> BOT_PEERS = parsePeers(getEnv("BOT_PEERS", ""));
    private static final String OAUTH_CLIENT_ID = getEnv("DISCORD_OAUTH_CLIENT_ID", "");
    private static final String OAUTH_CLIENT_SECRET = getEnv("DISCORD_OAUTH_CLIENT_SECRET", "");
    private static final String OAUTH_REDIRECT_URI = getEnv("DISCORD_OAUTH_REDIRECT_URI", "http://127.0.0.1:9080/auth/callback");
    private static final String MANAGE_PASSWORD = getEnv("MANAGE_PASSWORD", "");
    private static final String DASHBOARD_URL = resolveDashboardUrl();

    private static volatile JDA jdaRef;
    private static volatile LavalinkClient lavalinkRef;

    private static final long BOT_STARTED_AT_MS = System.currentTimeMillis();
    private static final Path UPTIME_FILE = Path.of("uptime_history.json");
    private static final ScheduledExecutorService UPTIME_SCHEDULER = Executors.newSingleThreadScheduledExecutor();
    private static final Map<Long, Integer> hourlyUpMinutes = new ConcurrentHashMap<>();
    private static final List<Long> bootHistory = Collections.synchronizedList(new ArrayList<>());
    private static volatile long firstRecordedHour = System.currentTimeMillis() / 3600_000L;

    record TrackInfo(String title, String author, long durationMs, String uri, String requestedBy, String artworkUrl) {}
    record HistoryItem(TrackInfo track, long playedAtMs) {}
    record PlayerSnapshot(long positionMs, long updatedAtMs, boolean connected) {}

    enum RepeatMode { OFF, TRACK, QUEUE }

    static class OAuthSession {
        final String sessionId;
        final String userId;
        final String username;
        final String avatar;
        final Set<String> guildIds = ConcurrentHashMap.newKeySet();
        final long expiresAtMs;
        volatile boolean adminVerified = false;

        OAuthSession(String sessionId, String userId, String username, String avatar, Set<String> initialGuildIds, long expiresAtMs) {
            this.sessionId = sessionId;
            this.userId = userId;
            this.username = username;
            this.avatar = avatar;
            if (initialGuildIds != null) {
                this.guildIds.addAll(initialGuildIds);
            }
            this.expiresAtMs = expiresAtMs;
        }
    }

    private static final Map<Long, Deque<Track>> queues = new ConcurrentHashMap<>();
    private static final Map<Long, Deque<HistoryItem>> playHistory = new ConcurrentHashMap<>();
    private static final Map<Long, TrackInfo> nowPlaying = new ConcurrentHashMap<>();
    private static final Map<Long, Track> nowPlayingRaw = new ConcurrentHashMap<>();
    private static final Map<Long, Boolean> voiceConnected = new ConcurrentHashMap<>();
    private static final Map<Long, Integer> volumes = new ConcurrentHashMap<>();
    private static final Map<Long, Boolean> paused = new ConcurrentHashMap<>();
    private static final Map<Long, PlayerSnapshot> playerSnapshots = new ConcurrentHashMap<>();
    private static final Map<Long, RepeatMode> repeatModes = new ConcurrentHashMap<>();
    private static final Map<Long, Set<Long>> skipVotes = new ConcurrentHashMap<>();
    private static final Map<Long, Long> lastTextChannelId = new ConcurrentHashMap<>();
    private static final Map<String, String> requesterNames = new ConcurrentHashMap<>();

    private static final Map<String, Track> dashboardSearchIds = new ConcurrentHashMap<>();
    private static final Map<String, String> dashboardSearchUris = new ConcurrentHashMap<>();
    private static final Map<String, OAuthSession> oauthSessions = new ConcurrentHashMap<>();
    private static final Map<String, Long> oauthStates = new ConcurrentHashMap<>();

    private static final String LOGIN_HTML = """
            <!DOCTYPE html>
            <html lang="ko" class="dark">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>Music Bot Login</title>
                <script src="https://cdn.tailwindcss.com"></script>
                <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.4.0/css/all.min.css">
                <style>
                    @import url('https://fonts.googleapis.com/css2?family=Pretendard:wght@400;600;700&display=swap');
                    body { font-family: 'Pretendard', sans-serif; background-color: #09090b; color: #fafafa; }
                </style>
            </head>
            <body class="min-h-screen flex items-center justify-center p-4 bg-[#09090b]">
                <div class="w-full max-w-sm bg-[#121215] border border-white/10 rounded-2xl p-8 text-center shadow-2xl">
                    <div class="w-14 h-14 rounded-2xl bg-white text-black flex items-center justify-center mx-auto mb-5 text-2xl font-bold shadow">
                        <i class="fa-solid fa-music"></i>
                    </div>
                    <h1 class="text-xl font-bold text-white">뮤직봇 웹 대시보드</h1>
                    <p class="text-xs text-zinc-400 mt-2 mb-7">Discord 계정으로 로그인하여 서버 음악을 제어하세요.</p>
                    <a href="/auth/login" class="w-full py-3 px-4 rounded-xl bg-white hover:bg-zinc-200 text-black font-semibold text-sm flex items-center justify-center gap-2 transition">
                        <i class="fa-brands fa-discord text-base"></i> Discord로 로그인
                    </a>
                    <a href="/status" class="mt-3 w-full py-2.5 px-4 rounded-xl bg-zinc-900 hover:bg-zinc-800 text-zinc-300 border border-white/10 font-medium text-xs flex items-center justify-center gap-2 transition">
                        <i class="fa-solid fa-signal"></i> 봇 가동 상태 확인 (로그인 불필요)
                    </a>
                </div>
            </body>
            </html>
            """;

    public static void main(String[] args) throws Exception {
        String token = resolveToken();
        if (token.isBlank()) {
            System.err.println("[오류] " + TOKEN_ENV_KEY + " 환경변수가 설정되지 않았습니다.");
            return;
        }

        startUptimeTracker();
        startDashboardServer();

        long botUserId = Helpers.getUserIdFromToken(token);
        LavalinkClient lavalink = new LavalinkClient(botUserId);
        lavalink.getLoadBalancer().addPenaltyProvider(new VoiceRegionPenaltyProvider());

        NodeOptions nodeOptions = new NodeOptions.Builder()
                .setName("local-node")
                .setServerUri(URI.create("ws://127.0.0.1:2333/v4/websocket"))
                .setPassword("youshallnotpass")
                .setRegionFilter(RegionGroup.US)
                .build();
        lavalink.addNode(nodeOptions);
        registerLavalinkListeners(lavalink);
        lavalinkRef = lavalink;

        JDABuilder builder = JDABuilder.createDefault(
                        token,
                        GatewayIntent.GUILD_MESSAGES,
                        GatewayIntent.MESSAGE_CONTENT,
                        GatewayIntent.GUILD_VOICE_STATES
                )
                .disableCache(CacheFlag.EMOJI, CacheFlag.STICKER, CacheFlag.SCHEDULED_EVENTS)
                .setVoiceDispatchInterceptor(new JDAVoiceUpdateListener(lavalink))
                .addEventListeners(new Main());

        jdaRef = builder.build();
        try {
            jdaRef.awaitReady();
            System.out.println("[JDA] 봇 준비 완료! 접속된 서버 수: " + jdaRef.getGuilds().size());
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private static String resolveDashboardUrl() {
        String explicit = getEnv("DASHBOARD_URL", "").trim();
        if (!explicit.isEmpty()) {
            return explicit;
        }
        try {
            URI uri = URI.create(OAUTH_REDIRECT_URI);
            if (uri.getScheme() != null && uri.getHost() != null) {
                int port = uri.getPort();
                if (port > 0 && port != 80 && port != 443) {
                    return uri.getScheme() + "://" + uri.getHost() + ":" + port;
                }
                return uri.getScheme() + "://" + uri.getHost();
            }
        } catch (Exception ignored) {
        }
        return "http://127.0.0.1:9080";
    }

    private static List<String> parsePeers(String raw) {
        List<String> peers = new ArrayList<>();
        if (raw == null || raw.isBlank()) return peers;
        for (String part : raw.split(",")) {
            String peer = part.trim();
            while (peer.endsWith("/")) {
                peer = peer.substring(0, peer.length() - 1);
            }
            if (!peer.isEmpty()) peers.add(peer);
        }
        return peers;
    }

    private static String resolveToken() throws InterruptedException {
        if (!DISCORD_TOKEN.isBlank() || DASHBOARD_ENABLED) return DISCORD_TOKEN;
        System.out.println("[JDA] " + TOKEN_ENV_KEY + " 가 없습니다. 대시보드 없는 두 번째 프로세스로 대기합니다.");
        String token = "";
        while (token.isBlank()) {
            Thread.sleep(15000);
            token = readEnvFileKey(TOKEN_ENV_KEY);
        }
        System.out.println("[JDA] " + TOKEN_ENV_KEY + " 를 확인했습니다. 접속합니다.");
        return token;
    }

    private static String readEnvFileKey(String key) {
        String envPath = System.getenv("MUSICBOT_ENV_FILE");
        Path path = (envPath != null && !envPath.isBlank()) ? Path.of(envPath) : Path.of(".env");
        if (!Files.exists(path)) return "";
        try {
            for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                int idx = trimmed.indexOf('=');
                if (idx <= 0) continue;
                String k = trimmed.substring(0, idx).trim();
                if (!k.equals(key)) continue;
                String v = trimmed.substring(idx + 1).trim();
                if ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))) {
                    v = v.substring(1, v.length() - 1);
                }
                return v.trim();
            }
        } catch (IOException ignored) {
        }
        return "";
    }

    /**
     * Convert a typed string (e.g. wotod, qhffba) to a known command.
     * Handles Korean two-bulshik input by mapping initial+medial to full Hangul.
     * Also lowercases and trims for case-insensitive matching.
     */
    private static String normalizeCommand(String input) {
        if (input == null || input.isBlank()) return input;
        String s = input.toLowerCase(Locale.ROOT).trim();
        // 직접 매핑된 별칭이 있으면 바로 반환
        if (KNOWN_COMMANDS.contains(s)) return s;
        // 초성+중성 조합으로 한글 단어 변환 시도 (wotod -> 재생, qhffba -> 볼륨 등)
        String hangul = jamoToHangul(s);
        if (hangul != null) return hangul;
        return s; // 매칭 안 되면 원문 반환 (default case에 걸림)
    }

    /**
     * Convert a string of jamo (initial+medial) to full Hangul if possible.
     * e.g. "wotod" -> "재생", "qhffba" -> "볼륨"
     */
    private static String jamoToHangul(String input) {
        // 초성 매핑 (a=ㄱ, b=ㄲ, c=ㄴ, d=ㄷ, e=ㄸ, f=ㄹ, g=ㅁ, h=ㅂ, i=ㅃ, j=ㅅ, k=ㅆ, l=ㅇ, m=ㅈ, n=ㅉ, o=ㅊ, p=ㅋ, q=ㅌ, r=ㅍ, s=ㅎ)
        // 중성 매핑 (a=ㅏ, e=ㅐ, i=ㅑ, o=ㅒ, u=ㅓ, w=ㅔ, y=ㅕ, t=ㅖ, ...)
        // 종성 매핑은 선택 사항이며, 여기서는 초성+중성만으로 완성품 생성
        if (input.length() < 2) return null;

        char first = input.charAt(0);
        char second = input.charAt(1);

        // 초성 인덱스 찾기
        int initIdx = -1;
        for (int i = 0; i < INITIAL_CHARS.length(); i++) {
            if (INITIAL_CHARS.charAt(i) == first) {
                initIdx = i;
                break;
            }
        }
        if (initIdx < 0) return null; // 초성이 아니면 변환 불가

        // 중성 인덱스 찾기
        int medIdx = -1;
        for (int i = 0; i < MEDIAL_CHARS.length(); i++) {
            if (MEDIAL_CHARS.charAt(i) == second) {
                medIdx = i;
                break;
            }
        }
        if (medIdx < 0) return null; // 중성이 아니면 변환 불가

        // 초성 인덱스를 기반으로 종성 인덱스 결정 (있다면)
        int finalIdx = FINAL_BY_INITIAL[initIdx];

        // 완성된 글자 색인 계산 (초성 * 21(중성 개수) + 중성 인덱스 + (종성 인덱스가 있으면 추가))
        // 여기서는 초성*21 + 중성 로만 계산 (종성 없음 가정)
        char base = (char) (0xAC00 + initIdx * 21 + medIdx);
        String result = String.valueOf(base);

        // 만약 종성이 있으면 추가 (선택 사항)
        if (finalIdx >= 0 && finalIdx < 28) {
            result = result + (char) (0x11A7 + finalIdx); // 종성 문자 범위
        }

        return result;
    }

    private static String[] oauthCredentials() {
        String token2 = readEnvFileKey("DISCORD_TOKEN_2");
        String secret2 = readEnvFileKey("DISCORD_OAUTH_CLIENT_SECRET_2");
        if (!token2.isBlank() && !secret2.isBlank()) {
            try {
                long applicationId = Helpers.getUserIdFromToken(token2);
                return new String[]{Long.toString(applicationId), secret2.trim()};
            } catch (RuntimeException ignored) {
            }
        }
        return new String[]{OAUTH_CLIENT_ID, OAUTH_CLIENT_SECRET};
    }

    private static void writeEnvFileKey(String key, String value) throws IOException {
        String envPath = System.getenv("MUSICBOT_ENV_FILE");
        Path path = (envPath != null && !envPath.isBlank()) ? Path.of(envPath) : Path.of(".env");
        List<String> lines = Files.exists(path)
                ? new ArrayList<>(Files.readAllLines(path, StandardCharsets.UTF_8))
                : new ArrayList<>();
        String newLine = key + "=" + value;
        boolean replaced = false;
        for (int i = 0; i < lines.size(); i++) {
            String trimmed = lines.get(i).trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            int idx = trimmed.indexOf('=');
            if (idx <= 0) continue;
            if (trimmed.substring(0, idx).trim().equals(key)) {
                lines.set(i, newLine);
                replaced = true;
            }
        }
        if (!replaced) lines.add(newLine);
        Files.write(path, lines, StandardCharsets.UTF_8);
    }

    private static void recordHistory(long guildId, TrackInfo info) {
        if (info == null) return;
        Deque<HistoryItem> hist = playHistory.computeIfAbsent(guildId, k -> new ConcurrentLinkedDeque<>());
        hist.addFirst(new HistoryItem(info, System.currentTimeMillis()));
        while (hist.size() > MAX_HISTORY_SIZE) {
            hist.removeLast();
        }
    }

    private static void startUptimeTracker() {
        loadUptimeHistory();
        long nowMs = System.currentTimeMillis();
        long currentHour = nowMs / 3600_000L;
        if (firstRecordedHour <= 0 || currentHour < firstRecordedHour) {
            firstRecordedHour = currentHour;
        }
        bootHistory.add(nowMs);
        while (bootHistory.size() > 20) {
            bootHistory.remove(0);
        }
        hourlyUpMinutes.merge(currentHour, 1, (oldVal, one) -> Math.min(60, oldVal + 1));
        saveUptimeHistory();

        UPTIME_SCHEDULER.scheduleAtFixedRate(() -> {
            try {
                boolean isUp = (jdaRef != null && jdaRef.getStatus() == JDA.Status.CONNECTED);
                if (isUp) {
                    long hr = System.currentTimeMillis() / 3600_000L;
                    hourlyUpMinutes.merge(hr, 1, (oldVal, one) -> Math.min(60, oldVal + 1));
                }
                long cutoffHour = (System.currentTimeMillis() / 3600_000L) - 168;
                hourlyUpMinutes.keySet().removeIf(h -> h < cutoffHour);
                saveUptimeHistory();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }, 1, 1, TimeUnit.MINUTES);
    }

    private static synchronized void loadUptimeHistory() {
        if (!Files.exists(UPTIME_FILE)) return;
        try {
            String raw = Files.readString(UPTIME_FILE, StandardCharsets.UTF_8);
            JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
            if (obj.has("firstHour")) {
                firstRecordedHour = obj.get("firstHour").getAsLong();
            }
            if (obj.has("hours") && obj.get("hours").isJsonObject()) {
                JsonObject hrs = obj.getAsJsonObject("hours");
                for (Map.Entry<String, JsonElement> entry : hrs.entrySet()) {
                    try {
                        long hr = Long.parseLong(entry.getKey());
                        int mins = entry.getValue().getAsInt();
                        hourlyUpMinutes.put(hr, mins);
                    } catch (NumberFormatException ignored) {}
                }
            }
            if (obj.has("boots") && obj.get("boots").isJsonArray()) {
                for (JsonElement el : obj.getAsJsonArray("boots")) {
                    bootHistory.add(el.getAsLong());
                }
            }
        } catch (Exception e) {
            System.err.println("[Uptime] 기록 파일 로드 실패: " + e.getMessage());
        }
    }

    private static synchronized void saveUptimeHistory() {
        try {
            JsonObject out = new JsonObject();
            out.addProperty("firstHour", firstRecordedHour);
            JsonObject hrs = new JsonObject();
            for (Map.Entry<Long, Integer> e : hourlyUpMinutes.entrySet()) {
                hrs.addProperty(String.valueOf(e.getKey()), e.getValue());
            }
            out.add("hours", hrs);
            JsonArray bootsArr = new JsonArray();
            synchronized (bootHistory) {
                for (Long b : bootHistory) {
                    bootsArr.add(b);
                }
            }
            out.add("boots", bootsArr);
            Files.writeString(UPTIME_FILE, GSON.toJson(out), StandardCharsets.UTF_8);
        } catch (Exception e) {
            System.err.println("[Uptime] 기록 파일 저장 실패: " + e.getMessage());
        }
    }

    private static String buildUptimeJson() {
        JsonObject out = new JsonObject();
        out.addProperty("ok", true);
        boolean online = (jdaRef != null && jdaRef.getStatus() == JDA.Status.CONNECTED);
        long ping = (jdaRef != null) ? jdaRef.getGatewayPing() : -1L;
        long nowMs = System.currentTimeMillis();
        long currentHour = nowMs / 3600_000L;

        out.addProperty("online", online);
        out.addProperty("pingMs", ping);
        out.addProperty("startedAtMs", BOT_STARTED_AT_MS);
        out.addProperty("uptimeMs", nowMs - BOT_STARTED_AT_MS);

        JsonArray hoursArr = new JsonArray();
        int recordedHoursCount = 0;
        int upHoursCount = 0;

        for (int i = 71; i >= 0; i--) {
            long h = currentHour - i;
            JsonObject hObj = new JsonObject();
            hObj.addProperty("hourEpoch", h);
            hObj.addProperty("timestampMs", h * 3600_000L);
            int upMins = hourlyUpMinutes.getOrDefault(h, 0);
            hObj.addProperty("upMinutes", upMins);

            String status;
            if (h < firstRecordedHour && upMins == 0) {
                status = "NODATA";
            } else {
                recordedHoursCount++;
                if (upMins >= 45 || (h == currentHour && online)) {
                    status = "UP";
                    upHoursCount++;
                } else if (upMins > 0) {
                    status = "PARTIAL";
                    upHoursCount++;
                } else {
                    status = "DOWN";
                }
            }
            hObj.addProperty("status", status);
            hoursArr.add(hObj);
        }

        double pct = recordedHoursCount > 0 ? (upHoursCount * 100.0 / recordedHoursCount) : 100.0;
        out.addProperty("uptimePercent", pct);
        out.add("hours", hoursArr);

        JsonArray bootsArr = new JsonArray();
        synchronized (bootHistory) {
            for (Long b : bootHistory) {
                bootsArr.add(b);
            }
        }
        out.add("boots", bootsArr);
        return out.toString();
    }

    private static void registerLavalinkListeners(LavalinkClient lavalink) {
        lavalink.on(ReadyEvent.class).subscribe(event ->
                System.out.println("[Lavalink] 노드 준비 완료! 세션 ID: " + event.getSessionId()));

        lavalink.on(StatsEvent.class).subscribe(event -> {});

        lavalink.on(EmittedEvent.class).subscribe(event -> {
            if (event instanceof TrackStartEvent startEvent) {
                long guildId = startEvent.getGuildId();
                Track track = startEvent.getTrack();
                TrackInfo info = toTrackInfo(guildId, track);
                nowPlaying.put(guildId, info);
                nowPlayingRaw.put(guildId, track);
                paused.put(guildId, false);
                skipVotes.remove(guildId);
                playerSnapshots.put(guildId, new PlayerSnapshot(0L, System.currentTimeMillis(), true));
                recordHistory(guildId, info);
                System.out.println("[TrackStart] guild=" + guildId + " title=" + track.getInfo().getTitle());
            } else if (event instanceof TrackEndEvent endEvent) {
                long guildId = endEvent.getGuildId();
                Message.EmittedEvent.TrackEndEvent.AudioTrackEndReason reason = endEvent.getEndReason();
                System.out.println("[TrackEnd] guild=" + guildId + " reason=" + reason);
                if (reason.getMayStartNext()) {
                    advanceQueue(guildId, endEvent.getTrack(), false);
                }
            } else if (event instanceof TrackExceptionEvent excEvent) {
                long guildId = excEvent.getGuildId();
                System.err.println("[TrackException] guild=" + guildId + " err=" + excEvent.getException().getMessage());
                advanceQueue(guildId, excEvent.getTrack(), true);
            } else if (event instanceof TrackStuckEvent stuckEvent) {
                long guildId = stuckEvent.getGuildId();
                System.err.println("[TrackStuck] guild=" + guildId + " thresholdMs=" + stuckEvent.getThresholdMs());
                advanceQueue(guildId, stuckEvent.getTrack(), true);
            } else if (event instanceof WebSocketClosedEvent wsEvent) {
                System.out.println("[WebSocketClosed] guild=" + wsEvent.getGuildId() + " code=" + wsEvent.getCode() + " reason=" + wsEvent.getReason());
            }
        });

        lavalink.on(PlayerUpdateEvent.class).subscribe(event -> {
            long guildId = event.getGuildId();
            var state = event.getState();
            playerSnapshots.put(guildId, new PlayerSnapshot(
                    Math.max(0L, state.getPosition()),
                    System.currentTimeMillis(),
                    Boolean.TRUE.equals(voiceConnected.get(guildId))
            ));
        });
    }

    private static void advanceQueue(long guildId, Track endedTrack, boolean forceSkip) {
        if (lavalinkRef == null) return;
        Deque<Track> q = queues.computeIfAbsent(guildId, k -> new ConcurrentLinkedDeque<>());
        RepeatMode mode = repeatModes.getOrDefault(guildId, RepeatMode.OFF);

        Track next = null;
        if (!forceSkip && mode == RepeatMode.TRACK && endedTrack != null) {
            next = endedTrack.makeClone();
        } else {
            if (mode == RepeatMode.QUEUE && endedTrack != null) {
                q.offerLast(endedTrack.makeClone());
            }
            next = q.pollFirst();
        }

        Link link = lavalinkRef.getOrCreateLink(guildId);
        if (next != null) {
            Track toPlay = next;
            int vol = volumes.getOrDefault(guildId, DEFAULT_VOLUME);
            TrackInfo nextInfo = toTrackInfo(guildId, toPlay);
            nowPlaying.put(guildId, nextInfo);
            nowPlayingRaw.put(guildId, toPlay);
            paused.put(guildId, false);
            playerSnapshots.put(guildId, new PlayerSnapshot(0L, System.currentTimeMillis(), true));

            link.createOrUpdatePlayer()
                    .setTrack(toPlay)
                    .setVolume(vol)
                    .setPaused(false)
                    .subscribe();
        } else {
            nowPlaying.remove(guildId);
            nowPlayingRaw.remove(guildId);
            paused.put(guildId, false);
            skipVotes.remove(guildId);
            playerSnapshots.put(guildId, new PlayerSnapshot(0L, System.currentTimeMillis(), Boolean.TRUE.equals(voiceConnected.get(guildId))));

            link.createOrUpdatePlayer()
                    .setTrack(null)
                    .setPaused(false)
                    .subscribe();
        }
    }

    @Override
    public void onReady(net.dv8tion.jda.api.events.session.ReadyEvent event) {
        System.out.println("[JDA] 로그인 성공: " + event.getJDA().getSelfUser().getAsTag());
    }

    @Override
    public void onGuildVoiceUpdate(GuildVoiceUpdateEvent event) {
        if (jdaRef == null) return;
        long selfId = jdaRef.getSelfUser().getIdLong();
        Guild guild = event.getGuild();
        long guildId = guild.getIdLong();

        if (event.getMember().getIdLong() == selfId) {
            boolean connected = event.getChannelJoined() != null;
            voiceConnected.put(guildId, connected);
            if (!connected) {
                nowPlaying.remove(guildId);
                nowPlayingRaw.remove(guildId);
                paused.put(guildId, false);
                skipVotes.remove(guildId);
            }
        }
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (event.getAuthor().isBot() || !event.isFromGuild()) return;
        String raw = event.getMessage().getContentRaw().trim();
        if (!raw.startsWith(PREFIX)) return;

        Guild guild = event.getGuild();
        long guildId = guild.getIdLong();
        MessageChannel channel = event.getChannel();
        lastTextChannelId.put(guildId, channel.getIdLong());

        String withoutPrefix = raw.substring(PREFIX.length()).trim();
        if (withoutPrefix.isEmpty()) return;
        String[] parts = withoutPrefix.split("\\s+", 2);
        // 대소문자 구분이 필요한 자판 변환(shift=쌍자음)을 위해 소문자화 전에 정규화한다.
        String cmd = normalizeCommand(parts[0]);
        String arg = parts.length > 1 ? parts[1].trim() : "";

        switch (cmd) {
            case "대시보드", "dashboard", "eotlqhem" -> {
                EmbedBuilder eb = new EmbedBuilder()
                        .setColor(Color.WHITE)
                        .setTitle(" 웹 뮤직 대시보드")
                        .setDescription("아래 주소에서 실시간 노래 검색, 대기열 제어, 72시간 봇 가동 상태를 확인할 수 있습니다.\n\n **대시보드 바로가기:** " + DASHBOARD_URL)
                        .setFooter(event.getJDA().getSelfUser().getName(), event.getJDA().getSelfUser().getEffectiveAvatarUrl());
                channel.sendMessageEmbeds(eb.build()).queue();
            }
            case "입장", "join", "dlqwkd" -> handleJoinCommand(event, null);
            case "퇴장", "나가", "leave", "stop", "disconnect", "dc", "xhlwkd" -> handleLeaveCommand(event);
            case "재생", "p", "play", "wotod" -> {
                if (arg.isEmpty()) {
                    sendEmbed(channel, "사용법: `!재생 <노래 제목 또는 URL>`");
                    return;
                }
                handlePlayCommand(event, arg);
            }
            case "스킵", "s", "skip", "next", "tmzlq" -> handleSkipCommand(event);
            case "일시정지", "pause", "dlftlwjdwl" -> handlePauseCommand(event, true);
            case "재개", "다시재생", "resume", "woro" -> handlePauseCommand(event, false);
            case "볼륨", "vol", "volume", "qhffba" -> handleVolumeCommand(event, arg);
            case "현재곡", "np", "nowplaying", "now", "gusworhr" -> sendNowPlayingEmbed(channel, guildId);
            case "대기열", "큐", "q", "queue", "eorlduf" -> sendQueueEmbed(channel, guildId);
            case "반복", "loop", "repeat", "qksqhr" -> handleRepeatCommand(event, arg);
            default -> {}
        }
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        if (!event.isFromGuild() || event.getGuild() == null) return;
        long guildId = event.getGuild().getIdLong();
        String id = event.getComponentId();
        switch (id) {
            case "music:pause_resume" -> {
                boolean curPaused = paused.getOrDefault(guildId, false);
                setPausedState(guildId, !curPaused);
                event.replyEmbeds(messageEmbed(!curPaused ? "일시정지했습니다." : "재생을 재개했습니다.")).setEphemeral(true).queue();
            }
            case "music:skip" -> {
                advanceQueue(guildId, nowPlayingRaw.get(guildId), true);
                event.replyEmbeds(messageEmbed("다음 곡으로 넘어갑니다.")).setEphemeral(true).queue();
            }
            case "music:queue" -> {
                event.deferReply(true).queue();
                Deque<Track> q = queues.getOrDefault(guildId, new ConcurrentLinkedDeque<>());
                if (q.isEmpty()) {
                    event.getHook().sendMessageEmbeds(messageEmbed("대기열이 비어 있습니다.")).queue();
                } else {
                    StringBuilder sb = new StringBuilder();
                    int idx = 1;
                    for (Track t : q) {
                        if (idx > 10) {
                            sb.append("...외 ").append(q.size() - 10).append("곡");
                            break;
                        }
                        sb.append(idx++).append(". ").append(t.getInfo().getTitle()).append("\n");
                    }
                    event.getHook().sendMessageEmbeds(messageEmbed(sb.toString())).queue();
                }
            }
        }
    }

    private void handleJoinCommand(MessageReceivedEvent event, AudioChannel targetChannel) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (member == null) return;

        AudioChannel channelToJoin = targetChannel;
        if (channelToJoin == null) {
            GuildVoiceState vs = member.getVoiceState();
            if (vs == null || !vs.inAudioChannel() || vs.getChannel() == null) {
                sendEmbed(event.getChannel(), "먼저 음성 채널에 입장해 주세요.");
                return;
            }
            channelToJoin = vs.getChannel();
        }

        guild.getAudioManager().openAudioConnection(channelToJoin);
        voiceConnected.put(guild.getIdLong(), true);
        volumes.putIfAbsent(guild.getIdLong(), DEFAULT_VOLUME);
        sendEmbed(event.getChannel(), "**" + channelToJoin.getName() + "** 채널에 입장했습니다.");
    }

    private void handleLeaveCommand(MessageReceivedEvent event) {
        Guild guild = event.getGuild();
        long guildId = guild.getIdLong();
        queues.remove(guildId);
        nowPlaying.remove(guildId);
        nowPlayingRaw.remove(guildId);
        paused.put(guildId, false);
        voiceConnected.put(guildId, false);
        if (lavalinkRef != null) {
            lavalinkRef.getOrCreateLink(guildId).destroy().subscribe();
        }
        guild.getAudioManager().closeAudioConnection();
        sendEmbed(event.getChannel(), "음성 채널에서 퇴장하고 대기열을 초기화했습니다.");
    }

    private void handlePlayCommand(MessageReceivedEvent event, String query) {
        Guild guild = event.getGuild();
        Member member = event.getMember();
        if (member == null || lavalinkRef == null) return;

        GuildVoiceState vs = member.getVoiceState();
        if (!Boolean.TRUE.equals(voiceConnected.get(guild.getIdLong()))) {
            if (vs != null && vs.inAudioChannel() && vs.getChannel() != null) {
                guild.getAudioManager().openAudioConnection(vs.getChannel());
                voiceConnected.put(guild.getIdLong(), true);
                volumes.putIfAbsent(guild.getIdLong(), DEFAULT_VOLUME);
            } else {
                sendEmbed(event.getChannel(), "먼저 음성 채널에 입장해 주세요.");
                return;
            }
        }

        String identifier = (query.startsWith("http://") || query.startsWith("https://"))
                ? query
                : "ytsearch:" + query;

        long guildId = guild.getIdLong();
        String requester = member.getEffectiveName();
        Link link = lavalinkRef.getOrCreateLink(guildId);

        link.loadItem(identifier).subscribe(result -> {
            if (result instanceof TrackLoaded trackLoaded) {
                Track track = trackLoaded.getTrack();
                enqueueOrPlay(guildId, track, requester, event.getChannel());
            } else if (result instanceof SearchResult searchResult) {
                List<Track> tracks = searchResult.getTracks();
                if (tracks.isEmpty()) {
                    sendEmbed(event.getChannel(), "검색 결과가 없습니다.");
                    return;
                }
                Track first = tracks.get(0);
                enqueueOrPlay(guildId, first, requester, event.getChannel());
            } else if (result instanceof PlaylistLoaded playlistLoaded) {
                List<Track> tracks = playlistLoaded.getTracks();
                if (tracks.isEmpty()) {
                    sendEmbed(event.getChannel(), "재생목록이 비어 있습니다.");
                    return;
                }
                for (Track t : tracks) {
                    rememberRequester(guildId, t, requester);
                }
                Deque<Track> q = queues.computeIfAbsent(guildId, k -> new ConcurrentLinkedDeque<>());
                for (Track t : tracks) {
                    q.offerLast(t);
                }
                sendEmbed(event.getChannel(), "재생목록에서 **" + tracks.size() + "곡**을 대기열에 추가했습니다.");
                if (!nowPlaying.containsKey(guildId)) {
                    advanceQueue(guildId, null, true);
                }
            } else {
                sendEmbed(event.getChannel(), "트랙을 불러오지 못했습니다.");
            }
        });
    }

    private static void enqueueOrPlay(long guildId, Track track, String requester, MessageChannel notifyChannel) {
        rememberRequester(guildId, track, requester);
        Deque<Track> q = queues.computeIfAbsent(guildId, k -> new ConcurrentLinkedDeque<>());

        if (!nowPlaying.containsKey(guildId)) {
            TrackInfo info = toTrackInfo(guildId, track);
            nowPlaying.put(guildId, info);
            nowPlayingRaw.put(guildId, track);
            paused.put(guildId, false);
            int vol = volumes.getOrDefault(guildId, DEFAULT_VOLUME);
            lavalinkRef.getOrCreateLink(guildId)
                    .createOrUpdatePlayer()
                    .setTrack(track)
                    .setVolume(vol)
                    .setPaused(false)
                    .subscribe();
            if (notifyChannel != null) {
                sendEmbed(notifyChannel, "재생을 시작합니다: **" + track.getInfo().getTitle() + "** (신청자: " + requester + ")");
            }
        } else {
            q.offerLast(track);
            if (notifyChannel != null) {
                sendEmbed(notifyChannel, "대기열에 추가했습니다: **" + track.getInfo().getTitle() + "** (대기열 " + q.size() + "번째)");
            }
        }
    }

    private void handleSkipCommand(MessageReceivedEvent event) {
        long guildId = event.getGuild().getIdLong();
        if (!nowPlaying.containsKey(guildId)) {
            sendEmbed(event.getChannel(), "현재 재생 중인 곡이 없습니다.");
            return;
        }
        advanceQueue(guildId, nowPlayingRaw.get(guildId), true);
        sendEmbed(event.getChannel(), "현재 곡을 건너뛰었습니다.");
    }

    private void handlePauseCommand(MessageReceivedEvent event, boolean pauseTarget) {
        long guildId = event.getGuild().getIdLong();
        setPausedState(guildId, pauseTarget);
        sendEmbed(event.getChannel(), pauseTarget ? "일시정지했습니다." : "재생을 재개했습니다.");
    }

    private static void setPausedState(long guildId, boolean pauseTarget) {
        paused.put(guildId, pauseTarget);
        if (lavalinkRef != null) {
            lavalinkRef.getOrCreateLink(guildId)
                    .createOrUpdatePlayer()
                    .setPaused(pauseTarget)
                    .subscribe();
        }
    }

    private void handleVolumeCommand(MessageReceivedEvent event, String arg) {
        long guildId = event.getGuild().getIdLong();
        if (arg.isEmpty()) {
            int cur = volumes.getOrDefault(guildId, DEFAULT_VOLUME);
            sendEmbed(event.getChannel(), "현재 볼륨은 **" + cur + "%**입니다.");
            return;
        }
        try {
            int vol = Integer.parseInt(arg);
            vol = Math.max(0, Math.min(100, vol));
            volumes.put(guildId, vol);
            if (lavalinkRef != null) {
                lavalinkRef.getOrCreateLink(guildId)
                        .createOrUpdatePlayer()
                        .setVolume(vol)
                        .subscribe();
            }
            sendEmbed(event.getChannel(), "볼륨을 **" + vol + "%**로 설정했습니다.");
        } catch (NumberFormatException e) {
            sendEmbed(event.getChannel(), "0부터 100 사이의 숫자를 입력해 주세요.");
        }
    }

    private void handleRepeatCommand(MessageReceivedEvent event, String arg) {
        long guildId = event.getGuild().getIdLong();
        RepeatMode nextMode;
        if ("한곡".equals(arg) || "track".equalsIgnoreCase(arg)) {
            nextMode = RepeatMode.TRACK;
        } else if ("전체".equals(arg) || "queue".equalsIgnoreCase(arg)) {
            nextMode = RepeatMode.QUEUE;
        } else if ("해제".equals(arg) || "off".equalsIgnoreCase(arg)) {
            nextMode = RepeatMode.OFF;
        } else {
            RepeatMode cur = repeatModes.getOrDefault(guildId, RepeatMode.OFF);
            nextMode = switch (cur) {
                case OFF -> RepeatMode.TRACK;
                case TRACK -> RepeatMode.QUEUE;
                case QUEUE -> RepeatMode.OFF;
            };
        }
        repeatModes.put(guildId, nextMode);
        String label = switch (nextMode) {
            case OFF -> "반복 해제";
            case TRACK -> "한 곡 반복";
            case QUEUE -> "대기열 전체 반복";
        };
        sendEmbed(event.getChannel(), "반복 모드: **" + label + "**");
    }

    private void sendNowPlayingEmbed(MessageChannel channel, long guildId) {
        TrackInfo np = nowPlaying.get(guildId);
        if (np == null) {
            sendEmbed(channel, "현재 재생 중인 곡이 없습니다.");
            return;
        }
        EmbedBuilder eb = new EmbedBuilder()
                .setColor(Color.WHITE)
                .setTitle(" 현재 재생 중")
                .setDescription("**[" + np.title() + "](" + np.uri() + ")**\n아티스트: " + np.author() + "\n신청자: " + np.requestedBy());
        if (np.artworkUrl() != null && !np.artworkUrl().isBlank()) {
            eb.setThumbnail(np.artworkUrl());
        }
        channel.sendMessageEmbeds(eb.build())
                .setComponents(ActionRow.of(
                        Button.secondary("music:pause_resume", "\uC77C\uC2DC\uC815\uC9C0/\uC7AC\uAC1C"),
                        Button.secondary("music:skip", "\uAC74\uB108\uB6F0\uAE30"),
                        Button.secondary("music:queue", "\uB300\uAE30\uC5F4")
                )).queue();
    }

    private void sendQueueEmbed(MessageChannel channel, long guildId) {
        Deque<Track> q = queues.getOrDefault(guildId, new ConcurrentLinkedDeque<>());
        TrackInfo np = nowPlaying.get(guildId);
        EmbedBuilder eb = new EmbedBuilder()
                .setColor(Color.WHITE)
                .setTitle(" 재생 대기열 (" + q.size() + "곡)");
        StringBuilder sb = new StringBuilder();
        if (np != null) {
            sb.append("**현재 재생:** ").append(np.title()).append(" (신청: ").append(np.requestedBy()).append(")\n\n");
        }
        if (q.isEmpty()) {
            sb.append("대기열에 예약된 곡이 없습니다.");
        } else {
            int i = 1;
            for (Track t : q) {
                if (i > 10) {
                    sb.append("\n...외 ").append(q.size() - 10).append("곡");
                    break;
                }
                TrackInfo ti = toTrackInfo(guildId, t);
                sb.append("`").append(i++).append(".` **").append(ti.title()).append("** - ").append(ti.author())
                        .append(" (신청: ").append(ti.requestedBy()).append(")\n");
            }
        }
        eb.setDescription(sb.toString());
        channel.sendMessageEmbeds(eb.build()).queue();
    }

    private static net.dv8tion.jda.api.entities.MessageEmbed messageEmbed(String description) {
        return new EmbedBuilder().setColor(Color.WHITE).setDescription(description).build();
    }

    private static void sendEmbed(MessageChannel channel, String description) {
        channel.sendMessageEmbeds(messageEmbed(description)).queue();
    }

    private static void rememberRequester(long guildId, Track track, String requester) {
        if (track == null || requester == null) return;
        String key = guildId + ":" + track.getInfo().getIdentifier();
        requesterNames.put(key, requester);
    }

    private static TrackInfo toTrackInfo(long guildId, Track track) {
        var info = track.getInfo();
        String key = guildId + ":" + info.getIdentifier();
        String req = requesterNames.getOrDefault(key, "대시보드");
        String art = info.getArtworkUrl();
        if ((art == null || art.isBlank()) && info.getUri() != null) {
            String ytId = extractYoutubeId(info.getUri());
            if (ytId != null) {
                art = "https://img.youtube.com/vi/" + ytId + "/hqdefault.jpg";
            }
        }
        return new TrackInfo(
                info.getTitle(),
                info.getAuthor(),
                info.getLength(),
                info.getUri() != null ? info.getUri() : "",
                req,
                art != null ? art : ""
        );
    }

    private static String extractYoutubeId(String uri) {
        Pattern p = Pattern.compile("(?:v=|youtu\\.be/|shorts/)([A-Za-z0-9_-]{11})");
        Matcher m = p.matcher(uri);
        return m.find() ? m.group(1) : null;
    }

    // ==================== HTTP DASHBOARD SERVER ====================

    private static void startDashboardServer() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", LISTEN_PORT), 0);
        server.setExecutor(Executors.newCachedThreadPool());

        server.createContext("/", ex -> {
            if (!DASHBOARD_ENABLED) {
                sendJson(ex, 404, errorJson("dashboard disabled"));
                return;
            }
            String path = ex.getRequestURI().getPath();
            if ("/status".equals(path)) {
                serveDashboardHtml(ex);
                return;
            }
            if ("/login".equals(path)) {
                sendHtml(ex, 200, LOGIN_HTML);
                return;
            }
            if ("/".equals(path) || "/index.html".equals(path)) {
                OAuthSession session = getSession(ex);
                if (session == null) {
                    sendHtml(ex, 200, LOGIN_HTML);
                } else {
                    serveDashboardHtml(ex);
                }
                return;
            }
            sendJson(ex, 404, errorJson("Not found"));
        });

        server.createContext("/auth/login", ex -> {
            String[] creds = oauthCredentials();
            if (creds[0].isBlank()) {
                sendHtml(ex, 500, "<h3>Discord OAuth 클라이언트 ID가 없습니다.</h3>");
                return;
            }
            if (creds[1].isBlank()) {
                sendHtml(ex, 500, "<h3>Discord OAuth Client Secret이 없습니다.</h3>");
                return;
            }
            String state = randomToken(16);
            oauthStates.put(state, System.currentTimeMillis() + 600_000L);
            String url = "https://discord.com/api/oauth2/authorize?client_id="
                    + URLEncoder.encode(creds[0], StandardCharsets.UTF_8)
                    + "&redirect_uri=" + URLEncoder.encode(OAUTH_REDIRECT_URI, StandardCharsets.UTF_8)
                    + "&response_type=code&scope=identify%20guilds&state="
                    + URLEncoder.encode(state, StandardCharsets.UTF_8);
            redirect(ex, url);
        });

        server.createContext("/auth/callback", ex -> {
            Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
            String code = q.get("code");
            String state = q.get("state");
            if (code == null || state == null || !oauthStates.containsKey(state)) {
                redirect(ex, "/login");
                return;
            }
            oauthStates.remove(state);

            try {
                String[] creds = oauthCredentials();
                String form = "client_id=" + URLEncoder.encode(creds[0], StandardCharsets.UTF_8)
                        + "&client_secret=" + URLEncoder.encode(creds[1], StandardCharsets.UTF_8)
                        + "&grant_type=authorization_code"
                        + "&code=" + URLEncoder.encode(code, StandardCharsets.UTF_8)
                        + "&redirect_uri=" + URLEncoder.encode(OAUTH_REDIRECT_URI, StandardCharsets.UTF_8);

                HttpRequest tokenReq = HttpRequest.newBuilder(URI.create("https://discord.com/api/v10/oauth2/token"))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form))
                        .build();
                HttpResponse<String> tokenRes = HTTP.send(tokenReq, HttpResponse.BodyHandlers.ofString());
                if (tokenRes.statusCode() != 200) {
                    redirect(ex, "/login");
                    return;
                }
                JsonObject tokenObj = JsonParser.parseString(tokenRes.body()).getAsJsonObject();
                String accessToken = tokenObj.get("access_token").getAsString();

                HttpRequest meReq = HttpRequest.newBuilder(URI.create("https://discord.com/api/v10/users/@me"))
                        .header("Authorization", "Bearer " + accessToken)
                        .GET().build();
                HttpResponse<String> meRes = HTTP.send(meReq, HttpResponse.BodyHandlers.ofString());
                JsonObject meObj = JsonParser.parseString(meRes.body()).getAsJsonObject();
                String userId = meObj.get("id").getAsString();
                String username = meObj.has("global_name") && !meObj.get("global_name").isJsonNull()
                        ? meObj.get("global_name").getAsString()
                        : meObj.get("username").getAsString();
                String avatar = meObj.has("avatar") && !meObj.get("avatar").isJsonNull()
                        ? meObj.get("avatar").getAsString()
                        : "";

                HttpRequest guildsReq = HttpRequest.newBuilder(URI.create("https://discord.com/api/v10/users/@me/guilds"))
                        .header("Authorization", "Bearer " + accessToken)
                        .GET().build();
                HttpResponse<String> guildsRes = HTTP.send(guildsReq, HttpResponse.BodyHandlers.ofString());
                Set<String> guildIds = ConcurrentHashMap.newKeySet();
                if (guildsRes.statusCode() == 200) {
                    JsonArray gArr = JsonParser.parseString(guildsRes.body()).getAsJsonArray();
                    for (JsonElement el : gArr) {
                        guildIds.add(el.getAsJsonObject().get("id").getAsString());
                    }
                }

                String sid = randomToken(32);
                OAuthSession session = new OAuthSession(sid, userId, username, avatar, guildIds, System.currentTimeMillis() + 86400_000L * 7);
                oauthSessions.put(sid, session);

                ex.getResponseHeaders().add("Set-Cookie", "mb_session=" + sid + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=604800");
                redirect(ex, "/");
            } catch (Exception e) {
                e.printStackTrace();
                redirect(ex, "/login");
            }
        });

        server.createContext("/auth/logout", ex -> {
            OAuthSession s = getSession(ex);
            if (s != null) {
                oauthSessions.remove(s.sessionId);
            }
            ex.getResponseHeaders().add("Set-Cookie", "mb_session=; Path=/; HttpOnly; Max-Age=0");
            redirect(ex, "/login");
        });

        server.createContext("/api/uptime", ex -> {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errorJson("Method not allowed"));
                return;
            }
            sendJson(ex, 200, buildUptimeJson());
        });

        server.createContext("/api/me", ex -> {
            OAuthSession session = requireSession(ex);
            if (session == null) return;
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            out.addProperty("id", session.userId);
            out.addProperty("username", session.username);
            out.addProperty("avatar", session.avatar);
            out.addProperty("adminVerified", session.adminVerified);

            if (jdaRef != null && jdaRef.getSelfUser() != null) {
                out.addProperty("botName", jdaRef.getSelfUser().getName());
                out.addProperty("botAvatar", jdaRef.getSelfUser().getEffectiveAvatarUrl());
            } else {
                out.addProperty("botName", "Music Bot");
                out.addProperty("botAvatar", "");
            }
            JsonArray botNames = new JsonArray();
            if (out.has("botName")) botNames.add(out.get("botName").getAsString());
            for (JsonObject peer : fetchPeerProfiles(session)) {
                if (!peer.has("botName")) continue;
                String name = peer.get("botName").getAsString();
                if (name.isBlank() || botNames.contains(peer.get("botName"))) continue;
                botNames.add(name);
            }
            if (botNames.size() > 1) {
                StringBuilder joined = new StringBuilder();
                for (JsonElement el : botNames) {
                    if (joined.length() > 0) joined.append(" · ");
                    joined.append(el.getAsString());
                }
                out.addProperty("botName", joined.toString());
            }
            out.add("bots", botNames);
            sendJson(ex, 200, out.toString());
        });

        server.createContext("/api/admin/verify", ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errorJson("Method not allowed"));
                return;
            }
            OAuthSession session = requireSession(ex);
            if (session == null) return;

            if (MANAGE_PASSWORD.isBlank()) {
                sendJson(ex, 400, errorJson("서버 .env에 MANAGE_PASSWORD가 설정되지 않았습니다."));
                return;
            }
            JsonObject body = readJsonBody(ex);
            String pw = body.has("password") && !body.get("password").isJsonNull() ? body.get("password").getAsString() : "";
            if (MANAGE_PASSWORD.equals(pw)) {
                session.adminVerified = true;
                JsonObject out = new JsonObject();
                out.addProperty("ok", true);
                sendJson(ex, 200, out.toString());
            } else {
                sendJson(ex, 403, errorJson("비밀번호가 올바르지 않습니다."));
            }
        });

        server.createContext("/api/admin/second-token", ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errorJson("Method not allowed"));
                return;
            }
            OAuthSession session = requireSession(ex);
            if (session == null) return;
            if (!session.adminVerified) {
                sendJson(ex, 403, errorJson("관리자 인증이 필요합니다."));
                return;
            }
            JsonObject body = readJsonBody(ex);
            String token = body.has("token") && !body.get("token").isJsonNull() ? body.get("token").getAsString().trim() : "";
            if (token.isBlank() || token.chars().anyMatch(ch -> Character.isWhitespace(ch))) {
                sendJson(ex, 400, errorJson("토큰을 한 줄로 입력해 주세요."));
                return;
            }
            try {
                writeEnvFileKey("DISCORD_TOKEN_2", token);
            } catch (IOException e) {
                sendJson(ex, 500, errorJson("토큰을 저장하지 못했습니다."));
                return;
            }
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            sendJson(ex, 200, out.toString());
        });

        server.createContext("/api/admin/second-oauth-secret", ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                sendJson(ex, 405, errorJson("Method not allowed"));
                return;
            }
            OAuthSession session = requireSession(ex);
            if (session == null) return;
            if (!session.adminVerified) {
                sendJson(ex, 403, errorJson("관리자 인증이 필요합니다."));
                return;
            }
            JsonObject body = readJsonBody(ex);
            String secret = body.has("secret") && !body.get("secret").isJsonNull() ? body.get("secret").getAsString().trim() : "";
            if (secret.isBlank() || secret.chars().anyMatch(Character::isWhitespace)) {
                sendJson(ex, 400, errorJson("Client Secret을 한 줄로 입력해 주세요."));
                return;
            }
            try {
                writeEnvFileKey("DISCORD_OAUTH_CLIENT_SECRET_2", secret);
            } catch (IOException e) {
                sendJson(ex, 500, errorJson("Client Secret을 저장하지 못했습니다."));
                return;
            }
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            sendJson(ex, 200, out.toString());
        });

        server.createContext("/api/guilds", ex -> {
            String method = ex.getRequestMethod().toUpperCase(Locale.ROOT);
            String path = ex.getRequestURI().getPath();

            if ("/api/guilds".equals(path) || "/api/guilds/".equals(path)) {
                if (!"GET".equals(method)) {
                    sendJson(ex, 405, errorJson("Method not allowed"));
                    return;
                }
                OAuthSession session = requireSession(ex);
                if (session == null) return;
                JsonArray arr = new JsonArray();
                List<Guild> botGuilds = jdaRef != null ? jdaRef.getGuilds() : List.of();
                for (Guild g : botGuilds) {
                    if (canAccessGuild(g, session)) {
                        arr.add(guildItem(g));
                    }
                }
                JsonArray remote = fetchPeerGuilds(session);
                if (arr.isEmpty() && remote.isEmpty() && !botGuilds.isEmpty()) {
                    for (Guild g : botGuilds) {
                        session.guildIds.add(g.getId());
                        arr.add(guildItem(g));
                    }
                } else {
                    arr.addAll(remote);
                }
                JsonObject out = new JsonObject();
                out.addProperty("ok", true);
                out.add("guilds", arr);
                sendJson(ex, 200, out.toString());
                return;
            }

            handleGuildSubroute(ex, method, path);
        });

        server.start();
        if (DASHBOARD_ENABLED) {
            System.out.println("[Dashboard] 웹 서버 시작: http://127.0.0.1:" + LISTEN_PORT + " (외부 주소: " + DASHBOARD_URL + ")");
            if (!BOT_PEERS.isEmpty()) {
                System.out.println("[Dashboard] 다른 봇 프로세스: " + String.join(", ", BOT_PEERS));
            }
        } else {
            System.out.println("[BotAPI] 대시보드 없이 내부 API만 엽니다: http://127.0.0.1:" + LISTEN_PORT);
        }
    }

    private static Member findMember(Guild guild, String userId) {
        if (guild == null || userId == null || userId.isBlank()) return null;
        Member cached = guild.getMemberById(userId);
        if (cached != null) return cached;
        try {
            return guild.retrieveMemberById(userId).complete();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void handleGuildSubroute(HttpExchange ex, String method, String path) throws IOException {
        OAuthSession session = requireSession(ex);
        if (session == null) return;

        String sub = path.substring("/api/guilds/".length());
        String[] segs = sub.split("/");
        if (segs.length == 0 || segs[0].isBlank()) {
            sendJson(ex, 404, errorJson("Guild ID required"));
            return;
        }

        long guildId;
        try {
            guildId = Long.parseLong(segs[0]);
        } catch (NumberFormatException e) {
            sendJson(ex, 400, errorJson("Invalid guild ID"));
            return;
        }

        Guild guild = jdaRef != null ? jdaRef.getGuildById(guildId) : null;
        if (guild == null) {
            if (proxyGuildToPeer(ex, session)) return;
            sendJson(ex, 404, errorJson("해당 서버를 담당하는 봇이 없습니다."));
            return;
        }
        if (!canAccessGuild(guild, session)) {
            sendJson(ex, 403, errorJson("해당 서버에 접근 권한이 없습니다."));
            return;
        }

        String action = segs.length > 1 ? segs[1] : "";

        if (action.isEmpty() && "GET".equals(method)) {
            sendJson(ex, 200, guildState(guild, session).toString());
            return;
        }

        if ("voice-channels".equals(action) && "GET".equals(method)) {
            JsonArray arr = new JsonArray();
            for (VoiceChannel vc : guild.getVoiceChannels()) {
                JsonObject ch = new JsonObject();
                ch.addProperty("id", vc.getId());
                ch.addProperty("name", vc.getName());
                arr.add(ch);
            }
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            out.add("channels", arr);
            sendJson(ex, 200, out.toString());
            return;
        }

        if ("join".equals(action) && "POST".equals(method)) {
            JsonObject body = readJsonBody(ex);
            String channelId = body.has("channelId") && !body.get("channelId").isJsonNull()
                    ? body.get("channelId").getAsString().trim() : "";

            AudioChannel target = null;
            if (!channelId.isEmpty()) {
                target = guild.getVoiceChannelById(channelId);
            }
            if (target == null) {
                Member m = findMember(guild, session.userId);
                if (m != null && m.getVoiceState() != null && m.getVoiceState().inAudioChannel()) {
                    target = m.getVoiceState().getChannel();
                }
            }
            if (target == null) {
                sendJson(ex, 400, errorJson("입장할 음성 채널을 선택하거나 먼저 음성 채널에 들어가 주세요."));
                return;
            }
            guild.getAudioManager().openAudioConnection(target);
            voiceConnected.put(guildId, true);
            volumes.putIfAbsent(guildId, DEFAULT_VOLUME);

            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            sendJson(ex, 200, out.toString());
            return;
        }

        if ("search".equals(action) && "POST".equals(method)) {
            JsonObject body = readJsonBody(ex);
            String query = body.has("query") && !body.get("query").isJsonNull() ? body.get("query").getAsString().trim() : "";
            if (query.isEmpty()) {
                sendJson(ex, 400, errorJson("검색어를 입력해주세요."));
                return;
            }
            String identifier = (query.startsWith("http://") || query.startsWith("https://")) ? query : "ytsearch:" + query;
            LavalinkLoadResult lr = lavalinkRef.getOrCreateLink(guildId).loadItem(identifier).block(Duration.ofSeconds(12));
            JsonArray results = new JsonArray();

            List<Track> tracks = new ArrayList<>();
            if (lr instanceof TrackLoaded tl) {
                tracks.add(tl.getTrack());
            } else if (lr instanceof SearchResult sr) {
                tracks.addAll(sr.getTracks());
            } else if (lr instanceof PlaylistLoaded pl) {
                tracks.addAll(pl.getTracks());
            }

            for (int i = 0; i < Math.min(8, tracks.size()); i++) {
                Track t = tracks.get(i);
                String sid = UUID.randomUUID().toString();
                dashboardSearchIds.put(sid, t);
                if (t.getInfo().getUri() != null) {
                    dashboardSearchUris.put(sid, t.getInfo().getUri());
                }
                TrackInfo ti = toTrackInfo(guildId, t);
                JsonObject item = new JsonObject();
                item.addProperty("id", sid);
                item.addProperty("title", ti.title());
                item.addProperty("author", ti.author());
                item.addProperty("durationMs", ti.durationMs());
                item.addProperty("uri", ti.uri());
                item.addProperty("artworkUrl", ti.artworkUrl());
                results.add(item);
            }
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            out.add("results", results);
            sendJson(ex, 200, out.toString());
            return;
        }

        if ("queue".equals(action)) {
            if ("POST".equals(method)) {
                JsonObject body = readJsonBody(ex);
                String searchId = body.has("searchId") ? body.get("searchId").getAsString() : "";
                Track track = dashboardSearchIds.get(searchId);
                if (track == null) {
                    sendJson(ex, 404, errorJson("검색 세션이 만료되었습니다. 다시 검색해주세요: " + searchId));
                    return;
                }
                if (!Boolean.TRUE.equals(voiceConnected.get(guildId))) {
                    Member m = findMember(guild, session.userId);
                    if (m != null && m.getVoiceState() != null && m.getVoiceState().inAudioChannel()) {
                        guild.getAudioManager().openAudioConnection(m.getVoiceState().getChannel());
                        voiceConnected.put(guildId, true);
                        volumes.putIfAbsent(guildId, DEFAULT_VOLUME);
                    } else {
                        sendJson(ex, 400, errorJson("봇이 음성 채널에 없습니다. 상단에서 채널 입장을 먼저 눌러주세요."));
                        return;
                    }
                }
                Track clone = track.makeClone();
                enqueueOrPlay(guildId, clone, session.username, null);
                JsonObject out = new JsonObject();
                out.addProperty("ok", true);
                sendJson(ex, 200, out.toString());
                return;
            }
            if ("DELETE".equals(method)) {
                Deque<Track> q = queues.get(guildId);
                if (q != null) q.clear();
                JsonObject out = new JsonObject();
                out.addProperty("ok", true);
                sendJson(ex, 200, out.toString());
                return;
            }
        }

        if ("queue-remove".equals(action) && "POST".equals(method)) {
            JsonObject body = readJsonBody(ex);
            int index = body.has("index") ? body.get("index").getAsInt() : -1;
            Deque<Track> q = queues.get(guildId);
            if (q != null && index >= 0 && index < q.size()) {
                List<Track> list = new ArrayList<>(q);
                list.remove(index);
                q.clear();
                q.addAll(list);
            }
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            sendJson(ex, 200, out.toString());
            return;
        }

        if ("queue-move".equals(action) && "POST".equals(method)) {
            JsonObject body = readJsonBody(ex);
            int fromIndex = body.has("fromIndex") ? body.get("fromIndex").getAsInt() : -1;
            int toIndex = body.has("toIndex") ? body.get("toIndex").getAsInt() : -1;
            Deque<Track> q = queues.get(guildId);
            if (q != null && fromIndex >= 0 && toIndex >= 0 && fromIndex < q.size() && toIndex < q.size() && fromIndex != toIndex) {
                List<Track> list = new ArrayList<>(q);
                Track chosen = list.remove(fromIndex);
                list.add(toIndex, chosen);
                q.clear();
                q.addAll(list);
            }
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            sendJson(ex, 200, out.toString());
            return;
        }

        if ("queue-play".equals(action) && "POST".equals(method)) {
            JsonObject body = readJsonBody(ex);
            int index = body.has("index") ? body.get("index").getAsInt() : -1;
            Deque<Track> q = queues.get(guildId);
            if (q != null && index >= 0 && index < q.size()) {
                List<Track> list = new ArrayList<>(q);
                Track chosen = list.remove(index);
                q.clear();
                q.addAll(list);
                q.offerFirst(chosen);
                advanceQueue(guildId, nowPlayingRaw.get(guildId), true);
            }
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            sendJson(ex, 200, out.toString());
            return;
        }

        if ("pause".equals(action) && "POST".equals(method)) {
            setPausedState(guildId, true);
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            sendJson(ex, 200, out.toString());
            return;
        }

        if ("resume".equals(action) && "POST".equals(method)) {
            setPausedState(guildId, false);
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            sendJson(ex, 200, out.toString());
            return;
        }

        if ("skip".equals(action) && "POST".equals(method)) {
            advanceQueue(guildId, nowPlayingRaw.get(guildId), true);
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            sendJson(ex, 200, out.toString());
            return;
        }

        if ("repeat".equals(action) && "POST".equals(method)) {
            JsonObject body = readJsonBody(ex);
            RepeatMode mode;
            if (body.has("mode") && !body.get("mode").isJsonNull()) {
                try {
                    mode = RepeatMode.valueOf(body.get("mode").getAsString().trim().toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    sendJson(ex, 400, errorJson("?? ??? ??? ???."));
                    return;
                }
            } else {
                RepeatMode current = repeatModes.getOrDefault(guildId, RepeatMode.OFF);
                mode = switch (current) {
                    case OFF -> RepeatMode.TRACK;
                    case TRACK -> RepeatMode.QUEUE;
                    case QUEUE -> RepeatMode.OFF;
                };
            }
            if (mode == RepeatMode.OFF) repeatModes.remove(guildId);
            else repeatModes.put(guildId, mode);
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            out.addProperty("repeatMode", mode.name());
            sendJson(ex, 200, out.toString());
            return;
        }

        if ("volume".equals(action) && "POST".equals(method)) {
            if (!isUserInBotVoice(guild, session.userId)) {
                sendJson(ex, 403, errorJson("봇과 같은 음성 채널에 있을 때만 볼륨을 조절할 수 있습니다."));
                return;
            }
            JsonObject body = readJsonBody(ex);
            int vol = body.has("volume") ? body.get("volume").getAsInt() : DEFAULT_VOLUME;
            vol = Math.max(0, Math.min(100, vol));
            volumes.put(guildId, vol);
            if (lavalinkRef != null) {
                lavalinkRef.getOrCreateLink(guildId)
                        .createOrUpdatePlayer()
                        .setVolume(vol)
                        .subscribe();
            }
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            out.addProperty("volume", vol);
            sendJson(ex, 200, out.toString());
            return;
        }

        if ("seek".equals(action) && "POST".equals(method)) {
            if (!isUserInBotVoice(guild, session.userId)) {
                sendJson(ex, 403, errorJson("봇과 같은 음성 채널에 있을 때만 재생 위치를 변경할 수 있습니다."));
                return;
            }
            JsonObject body = readJsonBody(ex);
            long positionMs = body.has("positionMs") ? body.get("positionMs").getAsLong() : -1L;
            TrackInfo playing = nowPlaying.get(guildId);
            if (positionMs < 0 || playing == null) {
                sendJson(ex, 400, errorJson("이동할 재생 위치가 올바르지 않습니다."));
                return;
            }
            positionMs = Math.min(positionMs, playing.durationMs());
            if (lavalinkRef != null) {
                lavalinkRef.getOrCreateLink(guildId)
                        .createOrUpdatePlayer()
                        .setPosition(positionMs)
                        .subscribe();
            }
            playerSnapshots.put(guildId, new PlayerSnapshot(positionMs, System.currentTimeMillis(), true));
            JsonObject out = new JsonObject();
            out.addProperty("ok", true);
            out.addProperty("positionMs", positionMs);
            sendJson(ex, 200, out.toString());
            return;
        }

        sendJson(ex, 404, errorJson("Unknown endpoint"));
    }

    private static JsonObject guildState(Guild guild, OAuthSession session) {
        long guildId = guild.getIdLong();
        JsonObject out = new JsonObject();
        out.addProperty("ok", true);

        JsonObject gObj = new JsonObject();
        gObj.addProperty("id", guild.getId());
        gObj.addProperty("name", guild.getName());
        if (jdaRef != null && jdaRef.getSelfUser() != null) {
            gObj.addProperty("bot", jdaRef.getSelfUser().getName());
        }
        out.add("guild", gObj);

        boolean connected = Boolean.TRUE.equals(voiceConnected.get(guildId));
        boolean inVoice = isUserInBotVoice(guild, session.userId);
        out.addProperty("connected", connected);
        out.addProperty("userInVoice", inVoice);
        out.addProperty("volumeAllowed", inVoice);

        boolean lavaConnected = lavalinkRef != null && !lavalinkRef.getNodes().isEmpty();
        out.addProperty("lavalinkKnown", lavaConnected);
        out.addProperty("lavalinkConnected", lavaConnected);

        TrackInfo np = nowPlaying.get(guildId);
        if (np != null) {
            out.add("playing", trackInfoJson(np));
        } else {
            out.add("playing", null);
        }

        PlayerSnapshot snap = playerSnapshots.get(guildId);
        long pos = 0L;
        long updatedAt = System.currentTimeMillis();
        if (snap != null && np != null) {
            pos = snap.positionMs();
            if (!paused.getOrDefault(guildId, false)) {
                pos += Math.max(0L, System.currentTimeMillis() - snap.updatedAtMs());
            }
            pos = Math.min(pos, np.durationMs());
            updatedAt = snap.updatedAtMs();
        }
        out.addProperty("positionMs", pos);
        out.addProperty("updatedAtMs", updatedAt);
        out.addProperty("paused", paused.getOrDefault(guildId, false));
        out.addProperty("repeatMode", repeatModes.getOrDefault(guildId, RepeatMode.OFF).name());
        out.addProperty("volume", volumes.getOrDefault(guildId, DEFAULT_VOLUME));

        JsonArray qArr = new JsonArray();
        Deque<Track> q = queues.getOrDefault(guildId, new ConcurrentLinkedDeque<>());
        for (Track t : q) {
            qArr.add(trackInfoJson(toTrackInfo(guildId, t)));
        }
        out.add("queue", qArr);

        JsonArray hArr = new JsonArray();
        Deque<HistoryItem> hist = playHistory.getOrDefault(guildId, new ConcurrentLinkedDeque<>());
        for (HistoryItem item : hist) {
            JsonObject hObj = trackInfoJson(item.track());
            hObj.addProperty("playedAtMs", item.playedAtMs());
            hArr.add(hObj);
        }
        out.add("history", hArr);

        return out;
    }

    private static JsonObject trackInfoJson(TrackInfo ti) {
        JsonObject o = new JsonObject();
        o.addProperty("title", ti.title());
        o.addProperty("author", ti.author());
        o.addProperty("durationMs", ti.durationMs());
        o.addProperty("uri", ti.uri());
        o.addProperty("requestedBy", ti.requestedBy());
        o.addProperty("artworkUrl", ti.artworkUrl());
        return o;
    }

    private static boolean canAccessGuild(Guild guild, OAuthSession session) {
        if (guild == null || session == null) return false;
        if (session.guildIds.contains(guild.getId())) return true;
        Member m = findMember(guild, session.userId);
        if (m != null) {
            session.guildIds.add(guild.getId());
            return true;
        }
        return false;
    }

    private static boolean isUserInBotVoice(Guild guild, String userId) {
        Member m = findMember(guild, userId);
        if (m == null || m.getVoiceState() == null || !m.getVoiceState().inAudioChannel()) return false;
        Member self = guild.getSelfMember();
        if (self.getVoiceState() == null || !self.getVoiceState().inAudioChannel()) return true;
        return Objects.equals(m.getVoiceState().getChannel(), self.getVoiceState().getChannel());
    }

    private static void serveDashboardHtml(HttpExchange ex) throws IOException {
        Path p = Path.of("index.html");
        if (Files.exists(p)) {
            byte[] bytes = Files.readAllBytes(p);
            Headers h = ex.getResponseHeaders();
            h.set("Content-Type", "text/html; charset=utf-8");
            h.set("Cache-Control", "no-store");
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(bytes);
            }
        } else {
            sendHtml(ex, 404, "<h3>index.html 파일을 찾을 수 없습니다.</h3>");
        }
    }

    private static OAuthSession getSession(HttpExchange ex) {
        String cookieHeader = ex.getRequestHeaders().getFirst("Cookie");
        if (cookieHeader == null) return null;
        for (String part : cookieHeader.split(";")) {
            String trimmed = part.trim();
            if (trimmed.startsWith("mb_session=")) {
                String sid = trimmed.substring("mb_session=".length()).trim();
                OAuthSession s = oauthSessions.get(sid);
                if (s != null && s.expiresAtMs > System.currentTimeMillis()) {
                    return s;
                }
            }
        }
        return null;
    }

    private static OAuthSession requireSession(HttpExchange ex) throws IOException {
        if (!DASHBOARD_ENABLED) {
            if (!isLoopback(ex)) {
                sendJson(ex, 403, errorJson("internal only"));
                return null;
            }
            String userId = headerOrEmpty(ex, "X-Musicbot-User-Id");
            String username = headerOrEmpty(ex, "X-Musicbot-Username");
            if (username.isBlank()) username = "dashboard";
            else username = URLDecoder.decode(username, StandardCharsets.UTF_8);
            OAuthSession internal = new OAuthSession("internal", userId, username, "", Set.of(), Long.MAX_VALUE);
            return internal;
        }
        OAuthSession s = getSession(ex);
        if (s == null) {
            sendJson(ex, 401, errorJson("로그인이 필요합니다."));
            return null;
        }
        return s;
    }

    private static boolean isLoopback(HttpExchange ex) {
        if (ex.getRemoteAddress() == null || ex.getRemoteAddress().getAddress() == null) return false;
        return ex.getRemoteAddress().getAddress().isLoopbackAddress();
    }

    private static String headerOrEmpty(HttpExchange ex, String name) {
        String value = ex.getRequestHeaders().getFirst(name);
        return value == null ? "" : value.trim();
    }

    private static JsonObject guildItem(Guild guild) {
        JsonObject item = new JsonObject();
        item.addProperty("id", guild.getId());
        item.addProperty("name", guild.getName());
        if (jdaRef != null && jdaRef.getSelfUser() != null) {
            item.addProperty("bot", jdaRef.getSelfUser().getName());
        }
        return item;
    }

    private static JsonArray fetchPeerGuilds(OAuthSession session) {
        JsonArray all = new JsonArray();
        if (!DASHBOARD_ENABLED || BOT_PEERS.isEmpty() || session == null) return all;
        for (String peer : BOT_PEERS) {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(peer + "/api/guilds"))
                        .timeout(Duration.ofSeconds(5))
                        .header("X-Musicbot-User-Id", session.userId == null ? "" : session.userId)
                        .header("X-Musicbot-Username", URLEncoder.encode(
                                session.username == null ? "dashboard" : session.username, StandardCharsets.UTF_8))
                        .GET()
                        .build();
                HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() != 200) continue;
                JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                if (obj.has("guilds") && obj.get("guilds").isJsonArray()) {
                    all.addAll(obj.getAsJsonArray("guilds"));
                }
            } catch (Exception e) {
                System.err.println("[Dashboard] 다른 봇 서버 목록을 가져오지 못했습니다: " + peer);
            }
        }
        return all;
    }

    private static List<JsonObject> fetchPeerProfiles(OAuthSession session) {
        List<JsonObject> profiles = new ArrayList<>();
        if (!DASHBOARD_ENABLED || BOT_PEERS.isEmpty() || session == null) return profiles;
        for (String peer : BOT_PEERS) {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(peer + "/api/me"))
                        .timeout(Duration.ofSeconds(5))
                        .header("X-Musicbot-User-Id", session.userId == null ? "" : session.userId)
                        .header("X-Musicbot-Username", URLEncoder.encode(
                                session.username == null ? "dashboard" : session.username, StandardCharsets.UTF_8))
                        .GET()
                        .build();
                HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() != 200) continue;
                JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                profiles.add(obj);
            } catch (Exception e) {
                System.err.println("[Dashboard] 다른 봇 정보를 가져오지 못했습니다: " + peer);
            }
        }
        return profiles;
    }

    private static boolean proxyGuildToPeer(HttpExchange ex, OAuthSession session) throws IOException {
        if (!DASHBOARD_ENABLED || BOT_PEERS.isEmpty() || session == null) return false;
        String path = ex.getRequestURI().getRawPath();
        String query = ex.getRequestURI().getRawQuery();
        byte[] body;
        try (InputStream is = ex.getRequestBody()) {
            body = is.readAllBytes();
        }
        String method = ex.getRequestMethod().toUpperCase(Locale.ROOT);
        for (String peer : BOT_PEERS) {
            try {
                String suffix = (query == null || query.isBlank()) ? "" : "?" + query;
                HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(peer + path + suffix))
                        .timeout(Duration.ofSeconds(20))
                        .header("X-Musicbot-User-Id", session.userId == null ? "" : session.userId)
                        .header("X-Musicbot-Username", URLEncoder.encode(
                                session.username == null ? "dashboard" : session.username, StandardCharsets.UTF_8));
                if (body.length == 0 || "GET".equals(method) || "DELETE".equals(method)) {
                    builder.method(method, HttpRequest.BodyPublishers.noBody());
                } else {
                    builder.header("Content-Type", "application/json");
                    builder.method(method, HttpRequest.BodyPublishers.ofByteArray(body));
                }
                HttpResponse<byte[]> resp = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
                if (resp.statusCode() == 404) continue;
                byte[] respBody = resp.body() == null ? new byte[0] : resp.body();
                ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
                ex.sendResponseHeaders(resp.statusCode(), respBody.length);
                try (OutputStream os = ex.getResponseBody()) {
                    os.write(respBody);
                }
                return true;
            } catch (Exception e) {
                System.err.println("[Dashboard] 다른 봇으로 요청을 넘기지 못했습니다: " + peer);
            }
        }
        return false;
    }

    private static JsonObject readJsonBody(HttpExchange ex) throws IOException {
        try (InputStream is = ex.getRequestBody()) {
            String body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            if (body.isBlank()) return new JsonObject();
            return JsonParser.parseString(body).getAsJsonObject();
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    private static void sendJson(HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "application/json; charset=utf-8");
        h.set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void sendHtml(HttpExchange ex, int status, String html) throws IOException {
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", "text/html; charset=utf-8");
        h.set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void redirect(HttpExchange ex, String location) throws IOException {
        ex.getResponseHeaders().set("Location", location);
        ex.sendResponseHeaders(302, -1);
        ex.close();
    }

    private static String errorJson(String msg) {
        JsonObject o = new JsonObject();
        o.addProperty("ok", false);
        o.addProperty("error", msg);
        return o.toString();
    }

    private static String randomToken(int byteLen) {
        byte[] b = new byte[byteLen];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> map = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) return map;
        for (String pair : rawQuery.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    private static Map<String, String> loadEnv() {
        Map<String, String> map = new HashMap<>(System.getenv());
        String envPath = System.getenv("MUSICBOT_ENV_FILE");
        Path p = (envPath != null && !envPath.isBlank()) ? Path.of(envPath) : Path.of(".env");
        if (Files.exists(p)) {
            try {
                for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                    int idx = trimmed.indexOf('=');
                    if (idx > 0) {
                        String k = trimmed.substring(0, idx).trim();
                        String v = trimmed.substring(idx + 1).trim();
                        if ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))) {
                            v = v.substring(1, v.length() - 1);
                        }
                        map.put(k, v);
                    }
                }
            } catch (IOException ignored) {}
        }
        return map;
    }

    private static String getEnv(String key, String def) {
        String v = ENV.get(key);
        return (v != null && !v.isBlank()) ? v.trim() : def;
    }
}
