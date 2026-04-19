package ru.practicum.moviehub.http;

import com.sun.net.httpserver.HttpExchange;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class MoviesHandler extends BaseHttpHandler {
    private final MoviesStore store;

    public MoviesHandler(MoviesStore store) {
        this.store = store;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();

        // Маршрутизация: /movies или /movies/{id}
        String[] parts = path.split("/");

        // parts[0] = "", parts[1] = "movies", parts[2] = id (если есть)
        if (parts.length == 2) {
            handleCollection(ex, method);
        } else if (parts.length == 3) {
            handleItem(ex, method, parts[2]);
        } else {
            sendError(ex, 404, "Не найдено");
        }
    }

    private void handleCollection(HttpExchange ex, String method) throws IOException {
        if (method.equalsIgnoreCase("GET")) {
            handleGetList(ex);
        } else if (method.equalsIgnoreCase("POST")) {
            handleCreate(ex);
        } else {
            sendMethodNotAllowed(ex);
        }
    }

    private void handleItem(HttpExchange ex, String method, String idStr) throws IOException {
        long id;
        try {
            id = Long.parseLong(idStr);
        } catch (NumberFormatException e) {
            sendError(ex, 400, "Некорректный ID");
            return;
        }

        if (method.equalsIgnoreCase("GET")) {
            Optional<Movie> movie = store.findById(id);
            if (movie.isPresent()) {
                sendJson(ex, 200, gson.toJson(movie.get()));
            } else {
                sendError(ex, 404, "Фильм не найден");
            }
        } else if (method.equalsIgnoreCase("DELETE")) {
            if (store.deleteById(id)) {
                sendNoContent(ex);
            } else {
                sendError(ex, 404, "Фильм не найден");
            }
        } else {
            sendMethodNotAllowed(ex);
        }
    }

    private void handleGetList(HttpExchange ex) throws IOException {
        String query = ex.getRequestURI().getQuery();
        if (query == null || query.isEmpty()) {
            sendJson(ex, 200, gson.toJson(store.findAll()));
            return;
        }

        // Парсим параметр year
        String yearParam = null;
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && kv[0].equals("year")) {
                yearParam = kv[1];
                break;
            }
        }

        if (yearParam == null) {
            sendJson(ex, 200, gson.toJson(store.findAll()));
            return;
        }

        try {
            int year = Integer.parseInt(yearParam);
            sendJson(ex, 200, gson.toJson(store.findByYear(year)));
        } catch (NumberFormatException e) {
            sendError(ex, 400, "Некорректный параметр запроса — 'year'");
        }
    }

    private void handleCreate(HttpExchange ex) throws IOException {
        // Проверка Content-Type
        String contentType = ex.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.toLowerCase().contains("application/json")) {
            sendError(ex, 415, "Ожидается Content-Type: application/json");
            return;
        }

        // Читаем тело
        String body;
        try (InputStream is = ex.getRequestBody()) {
            body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }

        // Парсим JSON
        Movie movie;
        try {
            movie = gson.fromJson(body, Movie.class);
        } catch (Exception e) {
            sendError(ex, 400, "Некорректный JSON");
            return;
        }

        if (movie == null) {
            sendError(ex, 400, "Некорректный JSON");
            return;
        }

        // Валидация
        List<String> errors = validate(movie);
        if (!errors.isEmpty()) {
            sendValidationError(ex, errors);
            return;
        }

        // Сохраняем
        Movie saved = store.add(movie);
        sendJson(ex, 201, gson.toJson(saved));
    }

    private List<String> validate(Movie movie) {
        List<String> errors = new ArrayList<>();

        String title = movie.getTitle();
        if (title == null || title.trim().isEmpty()) {
            errors.add("название не должно быть пустым");
        } else if (title.length() > 100) {
            errors.add("название не должно превышать 100 символов");
        }

        int maxYear = Year.now().getValue() + 1;
        if (movie.getYear() < 1888 || movie.getYear() > maxYear) {
            errors.add("год должен быть между 1888 и " + maxYear);
        }

        return errors;
    }
}