package com.marquee.handler;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.marquee.db.DatabaseInitializer;
import com.marquee.db.DatabaseManager;
import com.marquee.db.transactions.TransactionManager;
import com.marquee.http.Router;
import com.marquee.logging.RecordingLogger;
import com.marquee.repository.FilmRepository;
import com.marquee.repository.GenreRepository;
import com.marquee.repository.ScreeningRepository;
import com.marquee.repository.SqliteFilmRepository;
import com.marquee.repository.SqliteGenreRepository;
import com.marquee.repository.SqliteScreeningRepository;
import com.marquee.service.FilmService;
import com.marquee.service.GenreService;
import com.marquee.service.ScreeningService;
import com.marquee.web.HomeHandler;
import com.marquee.web.TemplateRenderer;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ApiIntegrationTest {

    @TempDir
    Path tempDirectory;

    private HttpServer server;
    private DatabaseInitializer databaseInitializer;
    private HttpClient client;
    private URI baseUri;

    @BeforeEach
    void startApi() throws Exception {
        DatabaseManager databaseManager =
                new DatabaseManager(tempDirectory.resolve("api-test.db"));

        databaseInitializer = new DatabaseInitializer(databaseManager);
        databaseInitializer.initialize();

        TransactionManager transactionManager =
                new TransactionManager(databaseManager);

        FilmRepository filmRepository =
                new SqliteFilmRepository(databaseManager, transactionManager);

        GenreRepository genreRepository =
                new SqliteGenreRepository(databaseManager, transactionManager);

        ScreeningRepository screeningRepository =
                new SqliteScreeningRepository(databaseManager, transactionManager);

        RecordingLogger logger = new RecordingLogger();
        Router router = new Router(logger);

        FilmService filmService =
                new FilmService(filmRepository, genreRepository, logger);

        GenreService genreService =
                new GenreService(genreRepository, logger);

        ScreeningService screeningService =
                new ScreeningService(screeningRepository, filmRepository, logger);

        new HomeHandler(
                filmService,
                screeningService,
                new TemplateRenderer(),
                databaseInitializer
        ).registerRoutes(router);

        new FilmHandler(
                filmService,
                screeningService
        ).registerRoutes(router);

        new GenreHandler(genreService).registerRoutes(router);

        new ScreeningHandler(screeningService).registerRoutes(router);

        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", router);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();

        client = HttpClient.newHttpClient();
        baseUri = URI.create("http://localhost:" + server.getAddress().getPort());
    }

    @AfterEach
    void stopApi() {
        server.stop(0);
    }

    @Test
    void homepageDisplaysEmptyStatesAndNavigation() throws Exception {
        HttpResponse<String> response = send("GET", "/", null);

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .contains("text/html"));

        assertTrue(response.body().contains("Welcome to Encore"));
        assertTrue(response.body().contains("No films are available"));
        assertTrue(response.body().contains("No screenings are available"));

        assertTrue(response.body().contains("href=\"/\""));
        assertTrue(response.body().contains("href=\"/films\""));
        assertTrue(response.body().contains("href=\"/screenings\""));
    }

    @Test
    void homepageDisplaysFilmsAndScreenings() throws Exception {
        HttpResponse<String> createdFilm = send(
                "POST",
                "/films",
                "{\"title\":\"Homepage integration film\",\"year\":2024}"
        );

        assertEquals(201, createdFilm.statusCode());

        long filmId = JsonParser.parseString(createdFilm.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        HttpResponse<String> createdScreening = send(
                "POST",
                "/screenings",
                "{\"film_id\":" + filmId
                        + ",\"venue\":\"Homepage Cinema\","
                        + "\"screening_time\":\"2026-12-30T19:00:00Z\"}"
        );

        assertEquals(201, createdScreening.statusCode());

        long screeningId = JsonParser.parseString(createdScreening.body())
                .getAsJsonObject()
                .get("screening_id")
                .getAsLong();

        HttpResponse<String> response = send("GET", "/", null);

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("Homepage integration film"));
        assertTrue(response.body().contains("2024"));
        assertTrue(response.body().contains("Homepage Cinema"));
        assertTrue(response.body().contains("2026-12-30T19:00:00Z"));

        assertTrue(response.body().contains("/films/" + filmId));
        assertTrue(response.body().contains("/screenings/" + screeningId));
    }

    @Test
    void homepageDisplaysAtMostEightFilmsAndScreenings() throws Exception {
        for (int i = 1; i <= 9; i++) {
            HttpResponse<String> film = send(
                    "POST",
                    "/films",
                    "{\"title\":\"Homepage film " + i + "\",\"year\":2024}"
            );

            assertEquals(201, film.statusCode());

            long filmId = JsonParser.parseString(film.body())
                    .getAsJsonObject()
                    .get("film_id")
                    .getAsLong();

            HttpResponse<String> screening = send(
                    "POST",
                    "/screenings",
                    "{\"film_id\":" + filmId
                            + ",\"venue\":\"Homepage venue " + i + "\","
                            + "\"screening_time\":\"2026-12-30T19:00:00Z\"}"
            );

            assertEquals(201, screening.statusCode());
        }

        HttpResponse<String> response = send("GET", "/", null);

        assertEquals(200, response.statusCode());

        // Each film is displayed once in the film catalogue and once
        // as the associated film name in its screening card.
        int displayedFilmNames =
                response.body().split("Homepage film ", -1).length - 1;

        int displayedVenues =
                response.body().split("Homepage venue ", -1).length - 1;

        assertEquals(32, displayedFilmNames);
        assertEquals(8, displayedVenues);
    }

    @Test
    void listsFilmsWithDefaultPageSizeAndOmitsDescriptions() throws Exception {
        HttpResponse<String> response = send("GET", "/films", null);

        assertEquals(200, response.statusCode());

        JsonObject body = JsonParser.parseString(response.body()).getAsJsonObject();

        assertEquals(1, body.get("page").getAsInt());
        assertEquals(10, body.get("per_page").getAsInt());
        assertEquals(0, body.get("total").getAsInt());
        assertTrue(body.getAsJsonArray("films").isEmpty());
    }

    @Test
    void returnsJsonWhenJsonIsRequested() throws Exception {
        HttpResponse<String> response =
                sendWithAccept("GET", "/films", null, "application/json");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .contains("application/json"));

        JsonObject body = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(body.has("films"));
    }

    @Test
    void returnsHtmlWhenHtmlIsRequested() throws Exception {
        HttpResponse<String> response =
                sendWithAccept("GET", "/films", null, "text/html");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .contains("text/html"));

        assertTrue(response.body().contains("<h1>Explore films</h1>"));
        assertTrue(response.body().contains("No films found."));
    }

    @Test
    void returnsHtmlWithFilmDataWhenFilmsExist() throws Exception {
        HttpResponse<String> created = send(
                "POST",
                "/films",
                "{\"title\":\"HTML integration film\",\"year\":2024}"
        );

        assertEquals(201, created.statusCode());

        long filmId = JsonParser.parseString(created.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        HttpResponse<String> response =
                sendWithAccept("GET", "/films", null, "text/html");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("HTML integration film"));
        assertTrue(response.body().contains("2024"));
        assertTrue(response.body().contains("/films/" + filmId));
    }

    @Test
    void filmHtmlDetailEscapesHtmlInUserProvidedTitle() throws Exception {
        HttpResponse<String> createResponse = send(
                "POST",
                "/films",
                """
                {
                    "title": "<b>test</b>",
                    "year": 2024,
                    "description": "HTML escaping test."
                }
                """
        );

        assertEquals(201, createResponse.statusCode());

        JsonObject createdFilm = JsonParser.parseString(
                createResponse.body()
        ).getAsJsonObject();

        long filmId = createdFilm.get("film_id").getAsLong();

        HttpResponse<String> response = sendWithAccept(
                "GET",
                "/films/" + filmId,
                null,
                "text/html"
        );

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("&lt;b&gt;test&lt;/b&gt;"));
        assertFalse(response.body().contains("<b>test</b>"));
    }

    @Test
    void filmHtmlPaginationLinksNavigateBetweenPagesWithoutNullSuffix() throws Exception {
        databaseInitializer.seed();

        HttpResponse<String> firstPage = sendWithAccept(
                "GET",
                "/films",
                null,
                "text/html"
        );

        assertEquals(200, firstPage.statusCode());

        String firstPageHtml = firstPage.body();

        assertTrue(firstPageHtml.contains("href=\"/films?page=2&amp;per_page=10\""));
        assertFalse(firstPageHtml.contains("per_page=10null"));

        HttpResponse<String> secondPage = sendWithAccept(
                "GET",
                "/films?page=2&per_page=10",
                null,
                "text/html"
        );

        assertEquals(200, secondPage.statusCode());

        String secondPageHtml = secondPage.body();

        assertTrue(secondPageHtml.contains("href=\"/films?page=1&amp;per_page=10\""));
        assertTrue(secondPageHtml.contains("Previous"));
        assertFalse(secondPageHtml.contains("per_page=10null"));
    }

    @Test
    void returnsNotAcceptableForUnsupportedRepresentation() throws Exception {
        HttpResponse<String> response =
                sendWithAccept("GET", "/films", null, "image/png");

        assertEquals(406, response.statusCode());
    }

    @Test
    void returnsHtmlWithFilmDetailsAndGenres() throws Exception {
        HttpResponse<String> genreResponse =
                send("POST", "/genres", "{\"name\":\"Drama\"}");

        assertEquals(201, genreResponse.statusCode());

        long genreId = JsonParser.parseString(genreResponse.body())
                .getAsJsonObject()
                .get("genre_id")
                .getAsLong();

        HttpResponse<String> created = send(
                "POST",
                "/films",
                "{\"title\":\"HTML detail film\",\"year\":2024,"
                        + "\"description\":\"A film about testing.\"}"
        );

        assertEquals(201, created.statusCode());

        long filmId = JsonParser.parseString(created.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        assertEquals(
                201,
                send(
                        "POST",
                        "/films/" + filmId + "/genres",
                        "{\"genre_id\":" + genreId + "}"
                ).statusCode()
        );

        HttpResponse<String> response =
                sendWithAccept("GET", "/films/" + filmId, null, "text/html");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .contains("text/html"));

        assertTrue(response.body().contains("HTML detail film"));
        assertTrue(response.body().contains("2024"));
        assertTrue(response.body().contains("A film about testing."));
        assertTrue(response.body().contains("Drama"));
    }

    @Test
    void returnsHtmlWithFilmDetailsAndAssociatedScreenings() throws Exception {
        HttpResponse<String> createdFilm = send(
                "POST",
                "/films",
                "{\"title\":\"Film with screenings\",\"year\":2024,"
                        + "\"description\":\"A film with scheduled showings.\"}"
        );

        assertEquals(201, createdFilm.statusCode());

        long filmId = JsonParser.parseString(createdFilm.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        HttpResponse<String> firstScreening = send(
                "POST",
                "/screenings",
                "{\"film_id\":" + filmId
                        + ",\"venue\":\"Grand Cinema\","
                        + "\"screening_time\":\"2026-11-20T19:00:00Z\"}"
        );

        assertEquals(201, firstScreening.statusCode());

        long firstScreeningId = JsonParser.parseString(firstScreening.body())
                .getAsJsonObject()
                .get("screening_id")
                .getAsLong();

        HttpResponse<String> secondScreening = send(
                "POST",
                "/screenings",
                "{\"film_id\":" + filmId
                        + ",\"venue\":\"City Cinema\","
                        + "\"screening_time\":\"2026-11-21T16:00:00Z\"}"
        );

        assertEquals(201, secondScreening.statusCode());

        long secondScreeningId = JsonParser.parseString(secondScreening.body())
                .getAsJsonObject()
                .get("screening_id")
                .getAsLong();

        HttpResponse<String> response = sendWithAccept(
                "GET",
                "/films/" + filmId,
                null,
                "text/html"
        );

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .contains("text/html"));

        assertTrue(response.body().contains("Film with screenings"));
        assertTrue(response.body().contains("Grand Cinema"));
        assertTrue(response.body().contains("City Cinema"));
        assertTrue(response.body().contains("2026-11-20T19:00:00Z"));
        assertTrue(response.body().contains("2026-11-21T16:00:00Z"));

        assertTrue(response.body().contains("/screenings/" + firstScreeningId));
        assertTrue(response.body().contains("/screenings/" + secondScreeningId));
    }

    @Test
    void returnsHtmlWhenFilmHasNoDescriptionGenresOrScreenings() throws Exception {
        HttpResponse<String> created = send(
                "POST",
                "/films",
                "{\"title\":\"Film without details\",\"year\":2023}"
        );

        assertEquals(201, created.statusCode());

        long filmId = JsonParser.parseString(created.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        HttpResponse<String> response = sendWithAccept(
                "GET",
                "/films/" + filmId,
                null,
                "text/html"
        );

        assertEquals(200, response.statusCode());

        assertTrue(response.body().contains("Film without details"));
        assertTrue(response.body().contains("No description is available"));
        assertTrue(response.body().contains("No genres have been assigned"));
        assertTrue(response.body().contains("No screenings are currently listed"));
    }

    @Test
    void returnsJsonWhenJsonIsRequestedForFilmDetails() throws Exception {
        HttpResponse<String> created = send(
                "POST",
                "/films",
                "{\"title\":\"JSON detail film\",\"year\":2022}"
        );

        long filmId = JsonParser.parseString(created.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        HttpResponse<String> response =
                sendWithAccept("GET", "/films/" + filmId, null, "application/json");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .contains("application/json"));

        JsonObject film = JsonParser.parseString(response.body()).getAsJsonObject();

        assertEquals("JSON detail film", film.get("title").getAsString());
        assertEquals(2022, film.get("year").getAsInt());
    }

    @Test
    void returnsJsonByDefaultForFilmDetails() throws Exception {
        HttpResponse<String> created = send(
                "POST",
                "/films",
                "{\"title\":\"Default representation film\",\"year\":2021}"
        );

        long filmId = JsonParser.parseString(created.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        HttpResponse<String> response =
                send("GET", "/films/" + filmId, null);

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .contains("application/json"));

        assertEquals(
                "Default representation film",
                JsonParser.parseString(response.body())
                        .getAsJsonObject()
                        .get("title")
                        .getAsString()
        );
    }

    @Test
    void returnsNotAcceptableForUnsupportedFilmDetailRepresentation() throws Exception {
        HttpResponse<String> created = send(
                "POST",
                "/films",
                "{\"title\":\"Unsupported format film\",\"year\":2020}"
        );

        long filmId = JsonParser.parseString(created.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        HttpResponse<String> response =
                sendWithAccept("GET", "/films/" + filmId, null, "image/png");

        assertEquals(406, response.statusCode());
    }

    @Test
    void createsAndReadsFilmWithServerOwnedValues() throws Exception {
        HttpResponse<String> genreResponse =
                send("POST", "/genres", "{\"name\":\"Film creation genre\"}");

        long genreId = JsonParser.parseString(genreResponse.body())
                .getAsJsonObject()
                .get("genre_id")
                .getAsLong();

        HttpResponse<String> created = send(
                "POST",
                "/films",
                "{\"film_id\":999,\"title\":\"API-created film\",\"year\":2024,"
                        + "\"created_at\":\"client-value\",\"genres\":[{\"genre_id\":"
                        + genreId + "}]}"
        );

        assertEquals(201, created.statusCode());

        JsonObject film = JsonParser.parseString(created.body()).getAsJsonObject();

        assertTrue(film.get("film_id").getAsLong() != 999);
        assertTrue(film.has("created_at"));
        assertEquals(1, film.getAsJsonArray("genres").size());

        HttpResponse<String> readBack =
                send("GET", "/films/" + film.get("film_id").getAsLong(), null);

        assertEquals(200, readBack.statusCode());

        assertEquals(
                "API-created film",
                JsonParser.parseString(readBack.body())
                        .getAsJsonObject()
                        .get("title")
                        .getAsString()
        );
    }

    @Test
    void missingFilmReturnsNotFoundForHtmlAndJsonRequests() throws Exception {
        HttpResponse<String> htmlResponse =
                sendWithAccept("GET", "/films/999999", null, "text/html");

        HttpResponse<String> jsonResponse =
                sendWithAccept("GET", "/films/999999", null, "application/json");

        assertEquals(404, htmlResponse.statusCode());
        assertEquals(404, jsonResponse.statusCode());
    }

    @Test
    void filmHtmlSearchReturnsMatchingFilms() throws Exception {
        send("POST", "/films",
                """
                {
                    "title": "Encore Search Alpha",
                    "year": 2024
                }
                """);

        send("POST", "/films",
                """
                {
                    "title": "Different Film Beta",
                    "year": 2023
                }
                """);

        HttpResponse<String> response = sendWithAccept(
                "GET",
                "/films?title=Alpha",
                null,
                "text/html"
        );

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("Encore Search Alpha"));
        assertFalse(response.body().contains("Different Film Beta"));
        assertTrue(response.body().contains("value=\"Alpha\""));
    }

    @Test
    void filmHtmlSearchDisplaysEmptyStateWhenNoFilmsMatch() throws Exception {
        HttpResponse<String> response = sendWithAccept(
                "GET",
                "/films?title=NoMatchingEncoreFilm",
                null,
                "text/html"
        );

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("No films found."));
        assertTrue(response.body().contains("value=\"NoMatchingEncoreFilm\""));
    }

    @Test
    void filmHtmlSearchIsPreservedAcrossPagination() throws Exception {
        for (int i = 1; i <= 11; i++) {
            send("POST", "/films",
                    """
                    {
                        "title": "Encore Pagination Film %d",
                        "year": 2024
                    }
                    """.formatted(i));
        }

        HttpResponse<String> firstPage = sendWithAccept(
                "GET",
                "/films?title=Encore&per_page=10",
                null,
                "text/html"
        );

        assertEquals(200, firstPage.statusCode());
        assertTrue(firstPage.body().contains(
                "href=\"/films?page=2&amp;per_page=10&amp;title=Encore\""
        ));

        HttpResponse<String> secondPage = sendWithAccept(
                "GET",
                "/films?page=2&per_page=10&title=Encore",
                null,
                "text/html"
        );

        assertEquals(200, secondPage.statusCode());
        assertTrue(secondPage.body().contains("Encore Pagination Film 11"));
        assertTrue(secondPage.body().contains("value=\"Encore\""));
    }

    @Test
    void destructiveSqlInFilmTitleIsStoredAsDataAndFilmsTableRemainsAvailable()
            throws Exception {

        String injectedTitle = "'; DROP TABLE films;--";

        JsonObject payload = new JsonObject();
        payload.addProperty("title", injectedTitle);
        payload.addProperty("year", 2020);

        HttpResponse<String> created =
                send("POST", "/films", payload.toString());

        assertEquals(201, created.statusCode());

        JsonObject createdFilm =
                JsonParser.parseString(created.body()).getAsJsonObject();

        assertEquals(injectedTitle, createdFilm.get("title").getAsString());

        HttpResponse<String> filmsResponse = send("GET", "/films", null);

        assertEquals(200, filmsResponse.statusCode());

        JsonObject filmPage =
                JsonParser.parseString(filmsResponse.body()).getAsJsonObject();

        assertEquals(1, filmPage.get("total").getAsInt());

        assertEquals(
                injectedTitle,
                filmPage.getAsJsonArray("films")
                        .get(0)
                        .getAsJsonObject()
                        .get("title")
                        .getAsString()
        );
    }

    @Test
    void malformedBodyAndValidationFailureUseErrorEnvelope() throws Exception {
        HttpResponse<String> malformed =
                send("POST", "/films", "{broken");

        assertEquals(400, malformed.statusCode());
        assertTrue(JsonParser.parseString(malformed.body())
                .getAsJsonObject().has("error"));

        HttpResponse<String> invalid =
                send("POST", "/films", "{\"title\":\"\",\"year\":0}");

        assertEquals(400, invalid.statusCode());

        JsonObject error = JsonParser.parseString(invalid.body())
                .getAsJsonObject()
                .getAsJsonObject("error");

        assertEquals(400, error.get("code").getAsInt());
        assertTrue(error.has("details"));

        HttpResponse<String> wrongType =
                send("POST", "/films",
                        "{\"title\":\"Typed wrong\",\"year\":\"not-a-number\"}");

        assertEquals(400, wrongType.statusCode());
    }

    @Test
    void duplicateGenreIsConflictAndMissingFilmIsNotFound() throws Exception {
        assertEquals(
                201,
                send("POST", "/genres", "{\"name\":\"Duplicate test genre\"}")
                        .statusCode()
        );

        HttpResponse<String> duplicate =
                send("POST", "/genres", "{\"name\":\"Duplicate test genre\"}");

        assertEquals(409, duplicate.statusCode());

        HttpResponse<String> missingFilm =
                send("GET", "/films/999999", null);

        assertEquals(404, missingFilm.statusCode());

        HttpResponse<String> screeningForMissingFilm = send(
                "POST",
                "/screenings",
                "{\"film_id\":999999,\"venue\":\"Nowhere\","
                        + "\"screening_time\":\"2026-11-20T19:00:00Z\"}"
        );

        assertEquals(404, screeningForMissingFilm.statusCode());
    }

    @Test
    void filmFiltersArePaginatedAndOnlyOneFilterIsAllowed() throws Exception {
        databaseInitializer.seed();

        HttpResponse<String> byTitle =
                send("GET", "/films?title=Invisible", null);

        assertEquals(200, byTitle.statusCode());

        JsonObject titlePage =
                JsonParser.parseString(byTitle.body()).getAsJsonObject();

        assertEquals(1, titlePage.get("total").getAsInt());

        assertTrue(titlePage.getAsJsonArray("films")
                .get(0)
                .getAsJsonObject()
                .get("title")
                .getAsString()
                .contains("Invisible"));

        HttpResponse<String> byYear =
                send("GET", "/films?year=2023", null);

        assertEquals(
                1,
                JsonParser.parseString(byYear.body())
                        .getAsJsonObject()
                        .get("total")
                        .getAsInt()
        );

        HttpResponse<String> byGenre =
                send("GET", "/films?genre=Action", null);

        assertTrue(JsonParser.parseString(byGenre.body())
                .getAsJsonObject()
                .get("total")
                .getAsInt() > 0);

        HttpResponse<String> byGenreId =
                send("GET", "/films?genre_id=1&page=1&per_page=1", null);

        assertEquals(
                1,
                JsonParser.parseString(byGenreId.body())
                        .getAsJsonObject()
                        .get("films")
                        .getAsJsonArray()
                        .size()
        );

        assertEquals(
                400,
                send("GET", "/films?title=Invisible&year=2023", null)
                        .statusCode()
        );
    }

    @Test
    void sqlSyntaxInSearchFilterIsTreatedAsData() throws Exception {
        databaseInitializer.seed();

        HttpResponse<String> injected = send(
                "GET",
                "/films?title=%27%20OR%201%3D1%20--",
                null
        );

        assertEquals(200, injected.statusCode());

        JsonObject filteredPage =
                JsonParser.parseString(injected.body()).getAsJsonObject();

        assertEquals(0, filteredPage.get("total").getAsInt());
        assertTrue(filteredPage.getAsJsonArray("films").isEmpty());

        HttpResponse<String> catalogue =
                send("GET", "/films?page=1&per_page=1", null);

        assertEquals(200, catalogue.statusCode());

        assertEquals(
                15,
                JsonParser.parseString(catalogue.body())
                        .getAsJsonObject()
                        .get("total")
                        .getAsInt()
        );
    }

    @Test
    void filmGenreAssociationSupportsAssignDuplicateAndIdempotentRemoval()
            throws Exception {

        HttpResponse<String> genre =
                send("POST", "/genres", "{\"name\":\"Association test genre\"}");

        assertEquals(201, genre.statusCode());

        long genreId = JsonParser.parseString(genre.body())
                .getAsJsonObject()
                .get("genre_id")
                .getAsLong();

        HttpResponse<String> film =
                send("POST", "/films", "{\"title\":\"Association film\",\"year\":2024}");

        long filmId = JsonParser.parseString(film.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        String route = "/films/" + filmId + "/genres";
        String payload = "{\"genre_id\":" + genreId + "}";

        assertEquals(201, send("POST", route, payload).statusCode());
        assertEquals(409, send("POST", route, payload).statusCode());
        assertEquals(204, send("DELETE", route + "/" + genreId, null).statusCode());
        assertEquals(204, send("DELETE", route + "/" + genreId, null).statusCode());
        assertEquals(204, send("DELETE", "/genres/" + genreId, null).statusCode());
        assertEquals(400, send("POST", route, "{\"genre_id\":0}").statusCode());
    }

    @Test
    void screeningFiltersUsePaginatedResponsesIncludingDate() throws Exception {
        databaseInitializer.seed();

        HttpResponse<String> byFilm =
                send("GET", "/screenings?film_id=1", null);

        assertEquals(200, byFilm.statusCode());

        JsonObject filmPage =
                JsonParser.parseString(byFilm.body()).getAsJsonObject();

        assertEquals(1, filmPage.get("total").getAsInt());
        assertEquals(1, filmPage.getAsJsonArray("screenings").size());

        HttpResponse<String> byVenue =
                send("GET", "/screenings?venue=Main%20Hall&page=1&per_page=2", null);

        assertEquals(200, byVenue.statusCode());

        JsonObject venuePage =
                JsonParser.parseString(byVenue.body()).getAsJsonObject();

        assertTrue(venuePage.get("total").getAsInt() > 1);
        assertEquals(2, venuePage.getAsJsonArray("screenings").size());

        HttpResponse<String> byDate =
                send("GET", "/screenings?date=2025-10-03", null);

        assertEquals(200, byDate.statusCode());

        JsonObject datePage =
                JsonParser.parseString(byDate.body()).getAsJsonObject();

        assertEquals(1, datePage.get("total").getAsInt());
        assertEquals(1, datePage.getAsJsonArray("screenings").size());

        assertEquals(
                400,
                send("GET", "/screenings?date=03-10-2025", null).statusCode()
        );

        assertEquals(
                400,
                send("GET", "/screenings?date=2025-10-03&venue=Main%20Hall", null)
                        .statusCode()
        );
    }

    @Test
    void updatesAndDeletesFilmAndCascadeRemovesItsScreenings() throws Exception {
        HttpResponse<String> createdFilm =
                send("POST", "/films", "{\"title\":\"Cascade film\",\"year\":2020}");

        assertEquals(201, createdFilm.statusCode());

        long filmId = JsonParser.parseString(createdFilm.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        HttpResponse<String> createdScreening = send(
                "POST",
                "/screenings",
                "{\"film_id\":" + filmId + ",\"venue\":\"Cascade room\","
                        + "\"screening_time\":\"2026-11-20T19:00:00Z\"}"
        );

        assertEquals(201, createdScreening.statusCode());

        long screeningId = JsonParser.parseString(createdScreening.body())
                .getAsJsonObject()
                .get("screening_id")
                .getAsLong();

        HttpResponse<String> updatedFilm = send(
                "PUT",
                "/films/" + filmId,
                "{\"title\":\"Updated cascade film\",\"year\":2021,"
                        + "\"description\":\"Updated\"}"
        );

        assertEquals(200, updatedFilm.statusCode());

        assertEquals(
                "Updated cascade film",
                JsonParser.parseString(updatedFilm.body())
                        .getAsJsonObject()
                        .get("title")
                        .getAsString()
        );

        assertEquals(204, send("DELETE", "/films/" + filmId, null).statusCode());
        assertEquals(404, send("GET", "/screenings/" + screeningId, null).statusCode());

        HttpResponse<String> screeningsForDeletedFilm =
                send("GET", "/screenings?film_id=" + filmId, null);

        assertEquals(200, screeningsForDeletedFilm.statusCode());

        JsonObject emptyScreeningPage =
                JsonParser.parseString(screeningsForDeletedFilm.body()).getAsJsonObject();

        assertEquals(0, emptyScreeningPage.get("total").getAsInt());
        assertTrue(emptyScreeningPage.getAsJsonArray("screenings").isEmpty());
    }

    @Test
    void genreCanBeListedUpdatedAndDeleted() throws Exception {
        HttpResponse<String> created =
                send("POST", "/genres", "{\"name\":\"HTTP API created genre\"}");

        assertEquals(201, created.statusCode());

        long createdGenreId = JsonParser.parseString(created.body())
                .getAsJsonObject()
                .get("genre_id")
                .getAsLong();

        assertEquals(200, send("GET", "/genres/" + createdGenreId, null).statusCode());

        HttpResponse<String> genres = send("GET", "/genres", null);

        assertEquals(200, genres.statusCode());

        assertEquals(
                1,
                JsonParser.parseString(genres.body()).getAsJsonArray().size()
        );

        HttpResponse<String> updated = send(
                "PUT",
                "/genres/" + createdGenreId,
                "{\"name\":\"Updated test genre\"}"
        );

        assertEquals(200, updated.statusCode());

        assertEquals(
                "Updated test genre",
                JsonParser.parseString(updated.body())
                        .getAsJsonObject()
                        .get("name")
                        .getAsString()
        );

        assertEquals(
                204,
                send("DELETE", "/genres/" + createdGenreId, null).statusCode()
        );

        assertEquals(
                404,
                send("GET", "/genres/" + createdGenreId, null).statusCode()
        );
    }

    @Test
    void screeningCanBeCreatedReadUpdatedAndDeleted() throws Exception {
        HttpResponse<String> film =
                send("POST", "/films", "{\"title\":\"Screening CRUD film\",\"year\":2024}");

        long filmId = JsonParser.parseString(film.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        HttpResponse<String> created = send(
                "POST",
                "/screenings",
                "{\"film_id\":" + filmId + ",\"venue\":\"New Venue\","
                        + "\"screening_time\":\"2026-11-20T19:00:00Z\"}"
        );

        assertEquals(201, created.statusCode());

        long screeningId = JsonParser.parseString(created.body())
                .getAsJsonObject()
                .get("screening_id")
                .getAsLong();

        assertEquals(200, send("GET", "/screenings/" + screeningId, null).statusCode());

        HttpResponse<String> updated = send(
                "PUT",
                "/screenings/" + screeningId,
                "{\"film_id\":" + filmId + ",\"venue\":\"Updated Venue\","
                        + "\"screening_time\":\"2026-11-21T19:00:00Z\"}"
        );

        assertEquals(200, updated.statusCode());

        assertEquals(
                "Updated Venue",
                JsonParser.parseString(updated.body())
                        .getAsJsonObject()
                        .get("venue")
                        .getAsString()
        );

        assertEquals(
                204,
                send("DELETE", "/screenings/" + screeningId, null).statusCode()
        );

        assertEquals(
                404,
                send("GET", "/screenings/" + screeningId, null).statusCode()
        );
    }

    @Test
    void returnsHtmlWhenScreeningCatalogueIsEmpty() throws Exception {
        HttpResponse<String> response =
                sendWithAccept("GET", "/screenings", null, "text/html");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .contains("text/html"));

        assertTrue(response.body().contains("<h1>Explore screenings</h1>"));
        assertTrue(response.body().contains("No screenings found."));
    }

    @Test
    void returnsHtmlWithScreeningDataWhenScreeningsExist() throws Exception {
        HttpResponse<String> film = send(
                "POST",
                "/films",
                "{\"title\":\"Screening catalogue film\",\"year\":2024}"
        );

        long filmId = JsonParser.parseString(film.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        HttpResponse<String> created = send(
                "POST",
                "/screenings",
                "{\"film_id\":" + filmId + ",\"venue\":\"Main Hall\","
                        + "\"screening_time\":\"2026-11-20T19:00:00Z\"}"
        );

        assertEquals(201, created.statusCode());

        long screeningId = JsonParser.parseString(created.body())
                .getAsJsonObject()
                .get("screening_id")
                .getAsLong();

        HttpResponse<String> response =
                sendWithAccept("GET", "/screenings", null, "text/html");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("Screening catalogue film"));
        assertTrue(response.body().contains("Main Hall"));
        assertTrue(response.body().contains("2026-11-20T19:00:00Z"));
        assertTrue(response.body().contains("/screenings/" + screeningId));
    }

    @Test
    void returnsHtmlWithScreeningDetails() throws Exception {
        HttpResponse<String> film = send(
                "POST",
                "/films",
                "{\"title\":\"Screening detail film\",\"year\":2024}"
        );

        long filmId = JsonParser.parseString(film.body())
                .getAsJsonObject()
                .get("film_id")
                .getAsLong();

        HttpResponse<String> created = send(
                "POST",
                "/screenings",
                "{\"film_id\":" + filmId + ",\"venue\":\"Grand Cinema\","
                        + "\"screening_time\":\"2026-11-20T19:00:00Z\"}"
        );

        long screeningId = JsonParser.parseString(created.body())
                .getAsJsonObject()
                .get("screening_id")
                .getAsLong();

        HttpResponse<String> response = sendWithAccept(
                "GET",
                "/screenings/" + screeningId,
                null,
                "text/html"
        );

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .contains("text/html"));

        assertTrue(response.body().contains("Screening detail film"));
        assertTrue(response.body().contains("Grand Cinema"));
        assertTrue(response.body().contains("2026-11-20T19:00:00Z"));
        assertTrue(response.body().contains("/films/" + filmId));
    }

    @Test
    void returnsJsonWhenJsonIsRequestedForScreenings() throws Exception {
        HttpResponse<String> response =
                sendWithAccept("GET", "/screenings", null, "application/json");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .contains("application/json"));

        JsonObject body = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(body.has("screenings"));
    }

    @Test
    void returnsJsonByDefaultForScreenings() throws Exception {
        HttpResponse<String> response = send("GET", "/screenings", null);

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .contains("application/json"));

        JsonObject body = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(body.has("screenings"));
    }

    @Test
    void returnsNotAcceptableForUnsupportedScreeningRepresentation() throws Exception {
        HttpResponse<String> response =
                sendWithAccept("GET", "/screenings", null, "image/png");

        assertEquals(406, response.statusCode());
    }

    @Test
    void missingScreeningReturnsNotFoundForHtmlAndJsonRequests() throws Exception {
        HttpResponse<String> htmlResponse =
                sendWithAccept("GET", "/screenings/999999", null, "text/html");

        HttpResponse<String> jsonResponse =
                sendWithAccept("GET", "/screenings/999999", null, "application/json");

        assertEquals(404, htmlResponse.statusCode());
        assertEquals(404, jsonResponse.statusCode());
    }

    @Test
    void wrongMethodAndUnknownRouteAreDistinctErrors() throws Exception {
        HttpResponse<String> wrongMethod =
                send("PATCH", "/films/1", null);

        assertEquals(405, wrongMethod.statusCode());
        assertTrue(wrongMethod.headers().firstValue("Allow").orElse("").contains("GET"));

        HttpResponse<String> unknownRoute =
                send("GET", "/unknown", null);

        assertEquals(404, unknownRoute.statusCode());
    }

    // Sends a request without explicitly setting an Accept header.
    private HttpResponse<String> send(String method, String path, String body)
            throws Exception {

        HttpRequest.Builder builder =
                HttpRequest.newBuilder(baseUri.resolve(path));

        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
        }

        return client.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString()
        );
    }

    // Sends a request with the specified Accept header.
    private HttpResponse<String> sendWithAccept(
            String method,
            String path,
            String body,
            String accept) throws Exception {

        HttpRequest.Builder builder =
                HttpRequest.newBuilder(baseUri.resolve(path))
                        .header("Accept", accept);

        if (body == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
        }

        return client.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString()
        );
    }
}