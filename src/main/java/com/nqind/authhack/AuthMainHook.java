package com.nqind.authhack;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.inject.Inject;
import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PreLoginEvent;
import com.velocitypowered.api.event.connection.PreLoginEvent.PreLoginComponentResult;
import com.velocitypowered.api.event.player.GameProfileRequestEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.InboundConnection;
import com.velocitypowered.api.util.GameProfile;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Lets players who logged in on the AuthHack website join without a Mojang session.
 *
 * <p>On pre-login, asks the AuthHack backend whether this username logged in there from this IP
 * within the last hour. If so, the player skips online-mode authentication and gets the UUID the
 * backend has on file. On any failure the normal Mojang login applies.
 */
public class AuthMainHook {
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final String DEFAULT_CONFIG = """
            # AuthHack backend check endpoint: <AuthHack website URL>/api/check
            api_url=https://example.com/authhack/api/check
            # One of the backend's AUTHHACK_API_TOKENS. AuthHack stays disabled while this is empty.
            api_token=
            """;

    private final Logger logger;
    private final Path dataDirectory;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    /** Profiles approved in PreLoginEvent, applied in the GameProfileRequestEvent that follows. */
    private final Cache<InboundConnection, GameProfile> approved = CacheBuilder.newBuilder()
            .expireAfterWrite(30, TimeUnit.SECONDS)
            .build();
    private volatile URI apiUrl;
    private volatile String apiToken;

    @Inject
    public AuthMainHook(Logger logger, @DataDirectory Path dataDirectory) {
        this.logger = logger;
        this.dataDirectory = dataDirectory;

        logger.info("h");
    }

    @Subscribe
    public void onProxyInitialization(ProxyInitializeEvent event) {
        Path file = dataDirectory.resolve("config.properties");
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(dataDirectory);
                Files.writeString(file, DEFAULT_CONFIG);
            }
            Properties config = new Properties();
            try (Reader reader = Files.newBufferedReader(file)) {
                config.load(reader);
            }
            String url = config.getProperty("api_url", "").trim();
            String token = config.getProperty("api_token", "").trim();
            if (url.isEmpty() || token.isEmpty()) {
                logger.warn("AuthHack is disabled: set api_url and api_token in {}", file);
                return;
            }
            apiToken = token;
            apiUrl = URI.create(url);
            logger.info("AuthHack checks logins against {}", apiUrl);
        } catch (IOException | IllegalArgumentException e) {
            logger.error("AuthHack is disabled: cannot load {}", file, e);
        }
    }

    @Subscribe
    public EventTask onPreLogin(PreLoginEvent event) {
        URI url = apiUrl;
        if (url == null || !event.getResult().isAllowed()) {
            return null;
        }
        InboundConnection connection = event.getConnection();
        String username = event.getUsername();
        String ip = connection.getRemoteAddress().getAddress().getHostAddress();

        JsonObject body = new JsonObject();
        body.addProperty("username", username);
        body.addProperty("ip", ip);
        HttpRequest request = HttpRequest.newBuilder(url)
                .timeout(TIMEOUT)
                .header("Authorization", "Bearer " + apiToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();

        return EventTask.resumeWhenComplete(client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenAccept(response -> {
                    if (response.statusCode() != 200) {
                        logger.warn("AuthHack backend answered HTTP {} for {}: {}",
                                response.statusCode(), username, response.body());
                        return;
                    }
                    JsonObject result = JsonParser.parseString(response.body()).getAsJsonObject();
                    if (!result.get("allowed").getAsBoolean()) {
                        return;
                    }
                    UUID uuid = UUID.fromString(result.get("uuid").getAsString());
                    approved.put(connection, new GameProfile(uuid, username, List.of()));
                    event.setResult(PreLoginComponentResult.forceOfflineMode());
                    logger.info("AuthHack lets {} in from {} without Mojang authentication", username, ip);
                })
                .exceptionally(e -> {
                    logger.warn("AuthHack check for {} failed, using normal login: {}", username, e.toString());
                    return null;
                }));
    }

    @Subscribe
    public void onGameProfileRequest(GameProfileRequestEvent event) {
        GameProfile profile = approved.getIfPresent(event.getConnection());
        if (profile != null && !event.isOnlineMode()) {
            approved.invalidate(event.getConnection());
            event.setGameProfile(profile);
        }
    }
}
