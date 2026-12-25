package com.sampmobile.launcher.download;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Fail-closed URL policy for game-data distribution.
 *
 * Configure exact HTTPS origins (scheme + host + optional port) with
 * SAMP_GAMEDATA_ALLOWED_ORIGINS. Wildcards, credentials, cleartext HTTP,
 * fragments, and cross-origin chunk URLs are rejected.
 */
public final class ManifestUrlPolicy {
    private ManifestUrlPolicy() {}

    public static String requireAllowedManifestUrl(String rawUrl, String allowedOrigins)
            throws IOException {
        URI uri = parse(rawUrl, "Manifest URL");
        String origin = origin(uri);
        if (!allowedOrigins(allowedOrigins).contains(origin)) {
            throw new IOException("Game-data manifest origin is not approved");
        }
        if (uri.getPath() == null || uri.getPath().isEmpty() || uri.getPath().endsWith("/")) {
            throw new IOException("Game-data manifest URL must identify a file");
        }
        return uri.toASCIIString();
    }

    public static String requireAllowedChunkUrl(String manifestBaseUrl, String chunkUrl,
                                                String allowedOrigins) throws IOException {
        URI base = parse(manifestBaseUrl, "Manifest base URL");
        String baseOrigin = origin(base);
        Set<String> approved = allowedOrigins(allowedOrigins);
        if (!approved.contains(baseOrigin)) {
            throw new IOException("Game-data manifest origin is not approved");
        }

        final URI relative;
        try {
            relative = new URI(chunkUrl == null ? "" : chunkUrl.trim());
        } catch (URISyntaxException error) {
            throw new IOException("Invalid game-data chunk URL");
        }
        if (relative.toString().isEmpty() || relative.getFragment() != null
                || relative.getUserInfo() != null) {
            throw new IOException("Invalid game-data chunk URL");
        }

        final URI resolved;
        try {
            resolved = base.resolve(relative).normalize();
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid game-data chunk URL");
        }
        String targetOrigin = origin(resolved);
        if (!approved.contains(targetOrigin) || !baseOrigin.equals(targetOrigin)) {
            throw new IOException("Game-data chunk URL must stay on the approved manifest origin");
        }
        if (resolved.getPath() == null || resolved.getPath().isEmpty()) {
            throw new IOException("Invalid game-data chunk URL");
        }
        return resolved.toASCIIString();
    }

    private static URI parse(String raw, String label) throws IOException {
        if (raw == null || raw.trim().isEmpty() || raw.length() > 4096) {
            throw new IOException(label + " is not configured");
        }
        try {
            URI uri = new URI(raw.trim());
            if (uri.getFragment() != null || uri.getUserInfo() != null) {
                throw new IOException(label + " contains forbidden URL components");
            }
            return uri;
        } catch (URISyntaxException error) {
            throw new IOException("Invalid " + label.toLowerCase(Locale.ROOT));
        }
    }

    private static String origin(URI uri) throws IOException {
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IOException("Game-data URLs must use HTTPS");
        }
        String host = uri.getHost();
        int port = uri.getPort();
        if (host == null || host.isEmpty() || port == 0 || port > 65535 || port < -1) {
            throw new IOException("Invalid game-data URL origin");
        }
        return "https://" + host.toLowerCase(Locale.ROOT) + (port == -1 || port == 443 ? "" : ":" + port);
    }

    private static Set<String> allowedOrigins(String raw) throws IOException {
        if (raw == null || raw.trim().isEmpty()) return Collections.emptySet();
        Set<String> result = new HashSet<>();
        for (String entry : raw.split(",", -1)) {
            String value = entry.trim();
            if (value.isEmpty()) continue;
            URI uri = parse(value, "Allowed origin");
            String normalized = origin(uri);
            String path = uri.getPath();
            if ((path != null && !path.isEmpty() && !"/".equals(path))
                    || uri.getRawQuery() != null) {
                throw new IOException("Allowed entries must be exact HTTPS origins");
            }
            result.add(normalized);
        }
        return result;
    }
}
