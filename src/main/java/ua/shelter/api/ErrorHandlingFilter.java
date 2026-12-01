package ua.shelter.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.shelter.exception.ApiException;
import ua.shelter.exception.DuplicateIdentityException;
import ua.shelter.exception.RequestValidationException;

import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public class ErrorHandlingFilter implements Filter {

    private static final Logger log = LoggerFactory.getLogger(ErrorHandlingFilter.class);

    private final JsonSupport json;

    public ErrorHandlingFilter(JsonSupport json) {
        this.json = Objects.requireNonNull(json, "JsonSupport must not be null");
    }

    @Override
    public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) servletRequest;
        HttpServletResponse response = (HttpServletResponse) servletResponse;
        try {
            chain.doFilter(request, response);
        } catch (Exception e) {
            handle(e, request, response);
        }
    }

    private void handle(Exception exception, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        Throwable cause = unwrap(exception);
        ApiError error = toError(cause, request.getRequestURI());

        if (error.status() == HttpServletResponse.SC_INTERNAL_SERVER_ERROR) {
            log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), exception);
        }
        if (response.isCommitted()) {
            log.warn("Response already committed, cannot write error {} for {}", error.status(),
                    request.getRequestURI());
            return;
        }
        response.resetBuffer();
        json.write(response, error.status(), error);
    }

    private static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while (current instanceof ServletException && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static ApiError toError(Throwable cause, String path) {
        if (cause instanceof RequestValidationException ex) {
            List<ApiError.Violation> violations = ex.violations().stream()
                    .map(v -> new ApiError.Violation(fieldOf(v.getPropertyPath().toString()), v.getMessage()))
                    .sorted(Comparator.comparing(ApiError.Violation::field)
                            .thenComparing(ApiError.Violation::message))
                    .toList();
            return ApiError.of(ex.status(), ex.userMessage(), path, violations);
        }
        if (cause instanceof ApiException ex) {
            return ApiError.of(ex.status(), ex.userMessage(), path);
        }
        if (cause instanceof DuplicateIdentityException) {
            return ApiError.of(HttpServletResponse.SC_CONFLICT,
                    "Запис з таким ідентифікатором уже існує", path);
        }
        if (cause instanceof UnrecognizedPropertyException ex) {
            return ApiError.of(HttpServletResponse.SC_BAD_REQUEST,
                    "Невідоме поле у тілі запиту: " + ex.getPropertyName(), path);
        }
        if (cause instanceof JsonProcessingException) {
            return ApiError.of(HttpServletResponse.SC_BAD_REQUEST,
                    "Тіло запиту має некоректний формат або містить некоректні значення", path);
        }
        return ApiError.of(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                "Внутрішня помилка сервера", path);
    }

    private static String fieldOf(String propertyPath) {
        return propertyPath.isEmpty() ? "body" : propertyPath;
    }
}