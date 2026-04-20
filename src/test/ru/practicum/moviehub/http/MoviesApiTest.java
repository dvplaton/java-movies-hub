package ru.practicum.moviehub.http;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import org.junit.jupiter.api.*;
import ru.practicum.moviehub.api.ErrorResponse;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Year;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class MoviesApiTest {
    private static final int PORT = 8080;
    private static final String BASE = "http://localhost:" + PORT;
    private static final String CT_JSON = "application/json; charset=UTF-8";
    private static final Gson gson = new Gson();
    private static final Type MOVIE_LIST_TYPE = new TypeToken<List<Movie>>() {}.getType();

    private static MoviesStore store;
    private static MoviesServer server;
    private static HttpClient client;

    @BeforeAll
    static void beforeAll() {
        store = new MoviesStore();
        server = new MoviesServer(store, PORT);
        server.start();
        client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    @AfterAll
    static void afterAll() {
        server.stop();
    }

    @BeforeEach
    void cleanStore() {
        store.clear();
    }

    // --- GET /movies ---

    @Test
    void getMovies_whenEmpty_returnsEmptyArray() throws Exception {
        HttpResponse<String> resp = get("/movies");

        assertEquals(200, resp.statusCode());
        assertContentTypeJson(resp);

        List<Movie> movies = gson.fromJson(resp.body(), MOVIE_LIST_TYPE);
        assertNotNull(movies);
        assertTrue(movies.isEmpty());
    }

    @Test
    void getMovies_whenNotEmpty_returnsList() throws Exception {
        store.add(new Movie("Matrix", 1999));
        store.add(new Movie("Inception", 2010));

        HttpResponse<String> resp = get("/movies");

        assertEquals(200, resp.statusCode());
        assertContentTypeJson(resp);

        List<Movie> movies = gson.fromJson(resp.body(), MOVIE_LIST_TYPE);
        assertEquals(2, movies.size());
        assertTrue(movies.stream().anyMatch(m -> "Matrix".equals(m.getTitle()) && m.getYear() == 1999));
        assertTrue(movies.stream().anyMatch(m -> "Inception".equals(m.getTitle()) && m.getYear() == 2010));
    }

    // --- POST /movies ---

    @Test
    void postMovies_withValidData_creates() throws Exception {
        HttpResponse<String> resp = postJson("/movies",
                "{\"title\":\"Inception\",\"year\":2010}");

        assertEquals(201, resp.statusCode());
        assertContentTypeJson(resp);

        Movie created = gson.fromJson(resp.body(), Movie.class);
        assertNotNull(created.getId());
        assertEquals("Inception", created.getTitle());
        assertEquals(2010, created.getYear());
    }

    @Test
    void postMovies_withEmptyTitle_returns422() throws Exception {
        HttpResponse<String> resp = postJson("/movies",
                "{\"title\":\"\",\"year\":2010}");

        assertEquals(422, resp.statusCode());
        assertContentTypeJson(resp);

        ErrorResponse err = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Ошибка валидации", err.getError());
        assertNotNull(err.getDetails());
        assertTrue(err.getDetails().stream().anyMatch(d -> d.contains("название")));
    }

    @Test
    void postMovies_withTooLongTitle_returns422() throws Exception {
        String longTitle = "a".repeat(101);
        HttpResponse<String> resp = postJson("/movies",
                "{\"title\":\"" + longTitle + "\",\"year\":2010}");

        assertEquals(422, resp.statusCode());
        assertContentTypeJson(resp);

        ErrorResponse err = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Ошибка валидации", err.getError());
        assertNotNull(err.getDetails());
        assertTrue(err.getDetails().stream().anyMatch(d -> d.contains("100")));
    }

    @Test
    void postMovies_withYearTooSmall_returns422() throws Exception {
        HttpResponse<String> resp = postJson("/movies",
                "{\"title\":\"Ok\",\"year\":1887}");

        assertEquals(422, resp.statusCode());
        assertContentTypeJson(resp);

        ErrorResponse err = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Ошибка валидации", err.getError());
        assertTrue(err.getDetails().stream().anyMatch(d -> d.contains("год")));
    }

    @Test
    void postMovies_withYearTooBig_returns422() throws Exception {
        int tooBig = Year.now().getValue() + 2;
        HttpResponse<String> resp = postJson("/movies",
                "{\"title\":\"Ok\",\"year\":" + tooBig + "}");

        assertEquals(422, resp.statusCode());
        assertContentTypeJson(resp);

        ErrorResponse err = gson.fromJson(resp.body(), ErrorResponse.class);
        assertTrue(err.getDetails().stream().anyMatch(d -> d.contains("год")));
    }

    @Test
    void postMovies_withYearLowerBound_isAccepted() throws Exception {
        HttpResponse<String> resp = postJson("/movies",
                "{\"title\":\"Earliest\",\"year\":1888}");

        assertEquals(201, resp.statusCode());
        assertContentTypeJson(resp);

        Movie created = gson.fromJson(resp.body(), Movie.class);
        assertEquals(1888, created.getYear());
    }

    @Test
    void postMovies_withYearUpperBound_isAccepted() throws Exception {
        int upper = Year.now().getValue() + 1;
        HttpResponse<String> resp = postJson("/movies",
                "{\"title\":\"Future\",\"year\":" + upper + "}");

        assertEquals(201, resp.statusCode());
        assertContentTypeJson(resp);

        Movie created = gson.fromJson(resp.body(), Movie.class);
        assertEquals(upper, created.getYear());
    }

    @Test
    void postMovies_withWrongContentType_returns415() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + "/movies"))
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString("{\"title\":\"X\",\"year\":2000}"))
                .build();
        HttpResponse<String> resp = client.send(req,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        assertEquals(415, resp.statusCode());
    }

    @Test
    void postMovies_withMalformedJson_returns400() throws Exception {
        HttpResponse<String> resp = postJson("/movies", "{not json}");

        assertEquals(400, resp.statusCode());
        assertContentTypeJson(resp);

        ErrorResponse err = gson.fromJson(resp.body(), ErrorResponse.class);
        assertNotNull(err.getError());
    }

    // --- GET /movies/{id} ---

    @Test
    void getMovieById_whenExists_returnsMovie() throws Exception {
        Movie saved = store.add(new Movie("Dune", 2021));

        HttpResponse<String> resp = get("/movies/" + saved.getId());

        assertEquals(200, resp.statusCode());
        assertContentTypeJson(resp);

        Movie got = gson.fromJson(resp.body(), Movie.class);
        assertEquals(saved.getId(), got.getId());
        assertEquals("Dune", got.getTitle());
        assertEquals(2021, got.getYear());
    }

    @Test
    void getMovieById_whenNotFound_returns404() throws Exception {
        HttpResponse<String> resp = get("/movies/999");

        assertEquals(404, resp.statusCode());
        assertContentTypeJson(resp);

        ErrorResponse err = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Фильм не найден", err.getError());
    }

    @Test
    void getMovieById_whenIdNotNumber_returns400() throws Exception {
        HttpResponse<String> resp = get("/movies/abc");

        assertEquals(400, resp.statusCode());
        assertContentTypeJson(resp);

        ErrorResponse err = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Некорректный ID", err.getError());
    }

    // --- DELETE /movies/{id} ---

    @Test
    void deleteMovie_whenExists_returns204() throws Exception {
        Movie saved = store.add(new Movie("Tenet", 2020));

        HttpResponse<String> resp = delete("/movies/" + saved.getId());

        assertEquals(204, resp.statusCode());
        assertTrue(resp.body().isEmpty());
        assertFalse(store.findById(saved.getId()).isPresent());
    }

    @Test
    void deleteMovie_whenNotFound_returns404() throws Exception {
        HttpResponse<String> resp = delete("/movies/999");

        assertEquals(404, resp.statusCode());
        assertContentTypeJson(resp);

        ErrorResponse err = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Фильм не найден", err.getError());
    }

    @Test
    void deleteMovie_whenIdNotNumber_returns400() throws Exception {
        HttpResponse<String> resp = delete("/movies/abc");

        assertEquals(400, resp.statusCode());
        assertContentTypeJson(resp);

        ErrorResponse err = gson.fromJson(resp.body(), ErrorResponse.class);
        assertEquals("Некорректный ID", err.getError());
    }

    // --- GET /movies?year=YYYY ---

    @Test
    void filterByYear_returnsMatching() throws Exception {
        store.add(new Movie("A", 2000));
        store.add(new Movie("B", 2001));
        store.add(new Movie("C", 2000));

        HttpResponse<String> resp = get("/movies?year=2000");

        assertEquals(200, resp.statusCode());
        assertContentTypeJson(resp);

        List<Movie> movies = gson.fromJson(resp.body(), MOVIE_LIST_TYPE);
        assertEquals(2, movies.size());
        assertTrue(movies.stream().allMatch(m -> m.getYear() == 2000));
    }

    @Test
    void filterByYear_whenNoMatch_returnsEmpty() throws Exception {
        store.add(new Movie("A", 2000));

        HttpResponse<String> resp = get("/movies?year=1999");

        assertEquals(200, resp.statusCode());
        assertContentTypeJson(resp);

        List<Movie> movies = gson.fromJson(resp.body(), MOVIE_LIST_TYPE);
        assertTrue(movies.isEmpty());
    }

    @Test
    void filterByYear_whenNotNumber_returns400() throws Exception {
        HttpResponse<String> resp = get("/movies?year=abc");

        assertEquals(400, resp.statusCode());
        assertContentTypeJson(resp);

        ErrorResponse err = gson.fromJson(resp.body(), ErrorResponse.class);
        assertNotNull(err.getError());
        assertTrue(err.getError().contains("year"));
    }

    // --- 405 Method Not Allowed ---

    @Test
    void putMovies_returns405() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + "/movies"))
                .header("Content-Type", CT_JSON)
                .PUT(HttpRequest.BodyPublishers.ofString("{\"title\":\"X\",\"year\":2020}"))
                .build();
        HttpResponse<String> resp = client.send(req,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        assertEquals(405, resp.statusCode());
        assertContentTypeJson(resp);
    }

    @Test
    void patchMovies_returns405() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + "/movies"))
                .header("Content-Type", CT_JSON)
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        HttpResponse<String> resp = client.send(req,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        assertEquals(405, resp.statusCode());
        assertContentTypeJson(resp);
    }

    @Test
    void deleteMoviesWithoutId_returns405() throws Exception {
        HttpResponse<String> resp = delete("/movies");

        assertEquals(405, resp.statusCode());
        assertContentTypeJson(resp);
    }

    // --- helpers ---

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + path))
                .GET()
                .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> postJson(String path, String json) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + path))
                .header("Content-Type", CT_JSON)
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> delete(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + path))
                .DELETE()
                .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private void assertContentTypeJson(HttpResponse<String> resp) {
        assertEquals(CT_JSON,
                resp.headers().firstValue("Content-Type").orElse(""),
                "Ответ должен содержать Content-Type: " + CT_JSON);
    }
}