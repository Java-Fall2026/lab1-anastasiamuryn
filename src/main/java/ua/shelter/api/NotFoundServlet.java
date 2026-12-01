package ua.shelter.api;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ua.shelter.exception.NotFoundException;

public class NotFoundServlet extends HttpServlet {

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response) {
        throw new NotFoundException("Path not found: " + request.getRequestURI(), "Шлях не знайдено");
    }
}