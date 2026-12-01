package ua.shelter.api;

import jakarta.servlet.http.HttpServletRequest;
import ua.shelter.exception.NotFoundException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public record RequestPath(Type type, String identity) {

    public enum Type {
        COLLECTION,
        STATS,
        ITEM
    }

    private static final String STATS_SEGMENT = "stats";

    public static RequestPath parse(HttpServletRequest request) {
        String pathInfo = request.getPathInfo();
        if (pathInfo == null || pathInfo.isEmpty() || pathInfo.equals("/")) {
            return new RequestPath(Type.COLLECTION, null);
        }
        String[] parts = pathInfo.substring(1).split("/", -1);
        if (parts.length == 2 && parts[1].isEmpty()) {
            parts = new String[]{parts[0]};
        }
        if (parts.length != 1 || parts[0].isEmpty()) {
            throw notFound(request);
        }
        if (STATS_SEGMENT.equals(parts[0])) {
            return new RequestPath(Type.STATS, null);
        }
        return new RequestPath(Type.ITEM, parts[0]);
    }

    public boolean isCollection() {
        return type == Type.COLLECTION;
    }

    public boolean isStats() {
        return type == Type.STATS;
    }

    public boolean isItem() {
        return type == Type.ITEM;
    }

    public static String encodeSegment(String identity) {
        return URLEncoder.encode(identity, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static NotFoundException notFound(HttpServletRequest request) {
        return new NotFoundException("Path not found: " + request.getRequestURI(), "Шлях не знайдено");
    }
}