package com.marquee.web;

import com.google.gson.Gson;
import com.marquee.db.DatabaseInitializer;
import com.marquee.db.DatabaseManager;
import com.marquee.db.transactions.TransactionManager;
import com.marquee.logging.AppLogger;
import com.marquee.logging.AppLoggerImpl;
import com.marquee.repository.SqliteFilmRepository;
import com.marquee.repository.SqliteGenreRepository;
import com.marquee.repository.SqliteScreeningRepository;
import com.marquee.service.FilmService;
import com.marquee.service.ScreeningService;
import com.marquee.http.Router;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomeHandlerTest {

    @TempDir
    Path tempDir;

    @Test
    void loadSampleDataRedirectsToHomepageAfterSuccessfulSeed() throws Exception {
        DatabaseManager databaseManager =
                new DatabaseManager(tempDir.resolve("success.db"));

        DatabaseInitializer databaseInitializer =
                new DatabaseInitializer(databaseManager);

        databaseInitializer.initialize();

        Router router = createRouter(databaseManager, databaseInitializer);

        StubHttpExchange exchange =
                new StubHttpExchange("POST", "/sample-data");

        router.handle(exchange);

        assertEquals(303, exchange.getResponseCode());
        assertEquals("/", exchange.getResponseHeaders().getFirst("Location"));
        assertTrue(exchange.isClosed());
    }

    @Test
    void loadSampleDataReturnsServerErrorWhenSeedingFails() throws Exception {
        // Using a directory as the database file path causes SQLite to fail.
        DatabaseManager databaseManager = new DatabaseManager(tempDir);

        DatabaseInitializer databaseInitializer =
                new DatabaseInitializer(databaseManager);

        Router router = createRouter(databaseManager, databaseInitializer);

        StubHttpExchange exchange =
                new StubHttpExchange("POST", "/sample-data");

        router.handle(exchange);

        assertEquals(500, exchange.getResponseCode());
    }

    @Test
    void loadSampleDataPropagatesResponseIOException() throws Exception {
        DatabaseManager databaseManager =
                new DatabaseManager(tempDir.resolve("io-failure.db"));

        DatabaseInitializer databaseInitializer =
                new DatabaseInitializer(databaseManager);

        databaseInitializer.initialize();

        Router router = createRouter(databaseManager, databaseInitializer);

        StubHttpExchange exchange =
                new StubHttpExchange("POST", "/sample-data", true);

        assertThrows(IOException.class, () -> router.handle(exchange));
    }

    private Router createRouter(
            DatabaseManager databaseManager,
            DatabaseInitializer databaseInitializer) throws IOException {

        AppLogger logger = new AppLoggerImpl(
                tempDir.resolve("test.log"),
                null,
                new Gson(),
                Clock.systemUTC()
        );

        TransactionManager transactionManager =
                new TransactionManager(databaseManager);

        SqliteFilmRepository filmRepository =
                new SqliteFilmRepository(databaseManager, transactionManager);

        SqliteGenreRepository genreRepository =
                new SqliteGenreRepository(databaseManager, transactionManager);

        SqliteScreeningRepository screeningRepository =
                new SqliteScreeningRepository(databaseManager, transactionManager);

        FilmService filmService =
                new FilmService(filmRepository, genreRepository, logger);

        ScreeningService screeningService =
                new ScreeningService(screeningRepository, filmRepository, logger);

        HomeHandler homeHandler = new HomeHandler(
                filmService,
                screeningService,
                new TemplateRenderer(),
                databaseInitializer
        );

        Router router = new Router(logger);
        homeHandler.registerRoutes(router);

        return router;
    }
}