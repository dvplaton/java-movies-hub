package ru.practicum.moviehub.http;

import com.google.gson.Gson;
import org.junit.jupiter.api.*;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Year;

import static org.junit.jupiter.api.Assertions.*;

public class MoviesApiTest {
    private static final int PORT = 8080;
    private static final String BASE = "http://localhost:" + PORT;
    private static final Gson gson = new Gson();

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
        assertEquals("[]", resp.body().trim());
    }

    @Test
    void getMovies_whenNotEmpty_returnsList() throws Exception {
        store.add(new Movie("Matrix", 1999));

        HttpResponse<String> resp = get("/movies");

        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("Matrix"));
        assertTrue(resp.body().contains("1999"));
    }

    // --- POST /movies ---

    @Test
    void postMovies_withValidData_creates() throws Exception {
        HttpResponse<String> resp = postJson("/movies",
                "{\"title\":\"Inception\",\"year\":2010}");

        assertEquals(201, resp.statusCode());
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
        assertTrue(resp.body().contains("название"));
    }

    @Test
    void postMovies_withTooLongTitle_returns422() throws Exception {
        String longTitle = "a".repeat(101);
        HttpResponse<String> resp = postJson("/movies",
                "{\"title\":\"" + longTitle + "\",\"year\":2010}");

        assertEquals(422, resp.statusCode());
    }

    @Test
    void postMovies_withInvalidYear_returns422() throws Exception {
        HttpResponse<String> resp = postJson("/movies",
                "{\"title\":\"Ok\",\"year\":1800}");

        assertEquals(422, resp.statusCode());

        int futureYear = Year.now().getValue() + 5;
        HttpResponse<String> resp2 = postJson("/movies",
                "{\"title\":\"Ok\",\"year\":" + futureYear + "}");

        assertEquals(422, resp2.statusCode());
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
    }

    // --- GET /movies/{id} ---

    @Test
    void getMovieById_whenExists_returnsMovie() throws Exception {
        Movie saved = store.add(new Movie("Dune", 2021));

        HttpResponse<String> resp = get("/movies/" + saved.getId());

        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("Dune"));
    }

    @Test
    void getMovieById_whenNotFound_returns404() throws Exception {
        HttpResponse<String> resp = get("/movies/999");

        assertEquals(404, resp.statusCode());
    }

    @Test
    void getMovieById_whenIdNotNumber_returns400() throws Exception {
        HttpResponse<String> resp = get("/movies/abc");

        assertEquals(400, resp.statusCode());
    }

    // --- DELETE /movies/{id} ---

    @Test
    void deleteMovie_whenExists_returns204() throws Exception {
        Movie saved = store.add(new Movie("Tenet", 2020));

        HttpResponse<String> resp = delete("/movies/" + saved.getId());

        assertEquals(204, resp.statusCode());
        assertFalse(store.findById(saved.getId()).isPresent());
    }

    @Test
    void deleteMovie_whenNotFound_returns404() throws Exception {
        HttpResponse<String> resp = delete("/movies/999");

        assertEquals(404, resp.statusCode());
    }

    @Test
    void deleteMovie_whenIdNotNumber_returns400() throws Exception {
        HttpResponse<String> resp = delete("/movies/abc");

        assertEquals(400, resp.statusCode());
    }

    // --- GET /movies?year=YYYY ---

    @Test
    void filterByYear_returnsMatching() throws Exception {
        store.add(new Movie("A", 2000));
        store.add(new Movie("B", 2001));
        store.add(new Movie("C", 2000));

        HttpResponse<String> resp = get("/movies?year=2000");

        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("A"));
        assertTrue(resp.body().contains("C"));
        assertFalse(resp.body().contains("B"));
    }

    @Test
    void filterByYear_whenNoMatch_returnsEmpty() throws Exception {
        store.add(new Movie("A", 2000));

        HttpResponse<String> resp = get("/movies?year=1999");

        assertEquals(200, resp.statusCode());
        assertEquals("[]", resp.body().trim());
    }

    @Test
    void filterByYear_whenNotNumber_returns400() throws Exception {
        HttpResponse<String> resp = get("/movies?year=abc");

        assertEquals(400, resp.statusCode());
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
                .header("Content-Type", "application/json; charset=UTF-8")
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
        assertEquals("application/json; charset=UTF-8",
                resp.headers().firstValue("Content-Type").orElse(""));
    }
}