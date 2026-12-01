package ua.shelter.api;

import jakarta.servlet.http.HttpServletRequest;
import ua.shelter.exception.BadRequestException;
import ua.shelter.repository.SortOrder;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

public final class QueryParams {

    public static final String SORT = "sort";
    public static final String ORDER = "order";
    public static final String LIMIT = "limit";
    public static final String OFFSET = "offset";

    private static final Set<String> COMMON = Set.of(SORT, ORDER, LIMIT, OFFSET);

    private final Map<String, String> values;

    private QueryParams(Map<String, String> values) {
        this.values = Map.copyOf(values);
    }

    public static QueryParams parse(HttpServletRequest request, Set<String> filterNames) {
        Set<String> allowed = new TreeSet<>(COMMON);
        allowed.addAll(filterNames);

        Map<String, String> values = new LinkedHashMap<>();
        for (Map.Entry<String, String[]> entry : request.getParameterMap().entrySet()) {
            String name = entry.getKey();
            String[] raw = entry.getValue();
            if (!allowed.contains(name)) {
                throw bad("Unknown query parameter: " + name,
                        "Невідомий параметр запиту '" + name + "'. Дозволені: " + String.join(", ", allowed));
            }
            if (raw.length != 1) {
                throw bad("Query parameter repeated: " + name,
                        "Параметр '" + name + "' можна вказати лише один раз");
            }
            if (raw[0].isBlank()) {
                throw bad("Query parameter is blank: " + name,
                        "Параметр '" + name + "' не може бути порожнім");
            }
            values.put(name, raw[0].trim());
        }

        QueryParams params = new QueryParams(values);
        params.order();
        params.limit();
        params.offset();
        return params;
    }

    public Optional<String> text(String name) {
        return Optional.ofNullable(values.get(name));
    }

    public Optional<Integer> integer(String name) {
        String raw = values.get(name);
        if (raw == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(Integer.parseInt(raw));
        } catch (NumberFormatException e) {
            throw bad("Query parameter is not an integer: " + name + "=" + raw,
                    "Параметр '" + name + "' має бути цілим числом, отримано: " + raw);
        }
    }

    public Optional<LocalDate> date(String name) {
        String raw = values.get(name);
        if (raw == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(raw));
        } catch (DateTimeParseException e) {
            throw bad("Query parameter is not an ISO date: " + name + "=" + raw,
                    "Параметр '" + name + "' має бути датою у форматі РРРР-ММ-ДД, отримано: " + raw);
        }
    }

    public SortOrder order() {
        String raw = values.get(ORDER);
        if (raw == null) {
            return SortOrder.ASC;
        }
        try {
            return SortOrder.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw bad("Unknown order: " + raw,
                    "Параметр 'order' має бути ASC або DESC, отримано: " + raw);
        }
    }

    public Optional<Integer> limit() {
        return nonNegative(LIMIT);
    }

    public int offset() {
        return nonNegative(OFFSET).orElse(0);
    }

    public <T> Optional<Comparator<T>> comparator(Map<String, Comparator<T>> comparators) {
        String name = values.get(SORT);
        if (name == null) {
            return Optional.empty();
        }
        Comparator<T> comparator = comparators.get(name);
        if (comparator == null) {
            throw bad("Unknown sort field: " + name,
                    "Невідоме поле сортування '" + name + "'. Доступні: "
                            + String.join(", ", new TreeSet<>(comparators.keySet())));
        }
        return Optional.of(order().orient(comparator));
    }

    public <T> List<T> paginate(List<T> items) {
        int from = Math.min(offset(), items.size());
        int to = limit()
                .map(limit -> (int) Math.min((long) from + limit, items.size()))
                .orElse(items.size());
        return List.copyOf(items.subList(from, to));
    }

    private Optional<Integer> nonNegative(String name) {
        Optional<Integer> value = integer(name);
        if (value.isPresent() && value.get() < 0) {
            throw bad("Query parameter must not be negative: " + name + "=" + value.get(),
                    "Параметр '" + name + "' не може бути від'ємним, отримано: " + value.get());
        }
        return value;
    }

    private static BadRequestException bad(String message, String userMessage) {
        return new BadRequestException(message, userMessage);
    }
}