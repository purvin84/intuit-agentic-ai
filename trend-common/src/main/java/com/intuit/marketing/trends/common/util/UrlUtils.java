package com.intuit.marketing.trends.common.util;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * URL validation, normalization, and filtering utilities.
 * Helps prevent honeypot traps, infinite loops, and duplicate crawling.
 */
public final class UrlUtils {

    private static final Set<String> EXCLUDED_EXTENSIONS = Set.of(
            ".pdf", ".jpg", ".jpeg", ".png", ".gif", ".svg", ".ico",
            ".mp3", ".mp4", ".avi", ".mov", ".zip", ".tar", ".gz",
            ".exe", ".dmg", ".css", ".js", ".woff", ".woff2", ".ttf"
    );

    private static final Set<String> TRAP_PATTERNS = Set.of(
            "calendar", "logout", "signout", "delete", "remove",
            "unsubscribe", "print", "mailto:", "javascript:",
            "tel:", "ftp:", "#"
    );

    private static final Pattern SESSION_ID_PATTERN = Pattern.compile(
            "[?&](session_?id|sid|jsessionid|phpsessid)=[^&]*", Pattern.CASE_INSENSITIVE
    );

    private UrlUtils() {}

    public static boolean isValidCrawlUrl(String url) {
        if (url == null || url.isBlank()) return false;

        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equals("http") && !scheme.equals("https"))) {
                return false;
            }

            String host = uri.getHost();
            if (host == null || host.isEmpty()) return false;

            // Check excluded extensions
            String path = uri.getPath() != null ? uri.getPath().toLowerCase() : "";
            for (String ext : EXCLUDED_EXTENSIONS) {
                if (path.endsWith(ext)) return false;
            }

            // Check trap patterns
            String urlLower = url.toLowerCase();
            for (String trap : TRAP_PATTERNS) {
                if (urlLower.contains(trap)) return false;
            }

            return true;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    public static String normalize(String url) {
        if (url == null) return null;

        try {
            URI uri = new URI(url.trim());

            // Remove fragment
            String normalized = new URI(
                    uri.getScheme(),
                    uri.getAuthority(),
                    uri.getPath(),
                    uri.getQuery(),
                    null
            ).toString();

            // Remove session IDs (strip the param and its value)
            normalized = SESSION_ID_PATTERN.matcher(normalized).replaceAll("");
            // Clean up leftover ? or & at end
            normalized = normalized.replaceAll("[?&]$", "");

            // Remove trailing slash
            if (normalized.endsWith("/") && normalized.length() > 1) {
                normalized = normalized.substring(0, normalized.length() - 1);
            }

            return normalized;
        } catch (URISyntaxException e) {
            return url.trim();
        }
    }

    public static String extractDomain(String url) {
        try {
            URI uri = new URI(url);
            return uri.getHost();
        } catch (URISyntaxException e) {
            return null;
        }
    }

    public static boolean isSameDomain(String url1, String url2) {
        String domain1 = extractDomain(url1);
        String domain2 = extractDomain(url2);
        return domain1 != null && domain1.equals(domain2);
    }
}
