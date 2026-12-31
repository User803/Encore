package com.marquee;

import com.google.gson.Gson;
import com.marquee.db.DatabaseInitializer;
import com.marquee.db.DatabaseManager;
import com.marquee.db.transactions.TransactionManager;
import com.marquee.handler.FilmHandler;
import com.marquee.handler.GenreHandler;
import com.marquee.handler.ScreeningHandler;
import com.marquee.http.RequestLoggingHandler;
import com.marquee.http.Router;
import com.marquee.logging.AppLog;
import com.marquee.logging.AppLogger;
import com.marquee.logging.AppLoggerImpl;
import com.marquee.repository.FilmRepository;
import com.marquee.repository.GenreRepository;
import com.marquee.repository.LogRepository;
import com.marquee.repository.ScreeningRepository;
import com.marquee.repository.SqliteFilmRepository;
import com.marquee.repository.SqliteGenreRepository;
import com.marquee.repository.SqliteLogRepository;
import com.marquee.repository.SqliteScreeningRepository;
import com.marquee.service.FilmService;
import com.marquee.service.GenreService;
import com.marquee.service.ScreeningService;
import com.marquee.web.*;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// Application composition root responsible for constructing dependencies and managing the HTTP server lifecycle.
public final class Main {

    private static final int DEFAULT_PORT = 8080;

    private static volatile HttpServer runningServer;
    private static volatile ExecutorService runningExecutor;

    private Main() { }

    // Resolves application settings using environment variables, system properties and defaults.
    public static void main(String[] args) throws IOException, SQLException {
        start(
                resolvePort(setting("PORT", "marquee.port")),
                DatabaseManager.resolveDatabasePath(
                        setting("MARQUEE_DB_PATH", "marquee.db.path")
                ),
                AppLoggerImpl.resolveLogFile(
                        setting("MARQUEE_LOG_PATH", "marquee.log.path")
                ),
                System.out
        );
    }

    // Environment variables take precedence over system properties.
    static String setting(String environmentVariable, String systemProperty) {
        String fromEnvironment = System.getenv(environmentVariable);

        return fromEnvironment != null
                ? fromEnvironment
                : System.getProperty(systemProperty);
    }

    static int resolvePort(String configured) {
        return configured == null || configured.isBlank()
                ? DEFAULT_PORT
                : Integer.parseInt(configured.trim());
    }

    // Creates an executor for normal application startup.
    public static HttpServer start(
            int port,
            Path databasePath,
            Path logFile,
            PrintStream out) throws IOException, SQLException {

        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

        return start(port, databasePath, logFile, out, executor);
    }

    // Allows tests to supply and manage the executor used by the server.
    static HttpServer start(
            int port,
            Path databasePath,
            Path logFile,
            PrintStream out,
            ExecutorService executor
    ) throws IOException, SQLException {

        // Install the bootstrap logger before initializing the database.
        AppLogger bootstrapLog = new AppLoggerImpl(
                logFile,
                null,
                new Gson(),
                Clock.systemUTC(),
                System.err
        );

        AppLog.install(bootstrapLog);

        bootstrapLog.info(null, "app.starting", Map.of());

        // Initialize the database and record the outcome.
        DatabaseManager databaseManager = new DatabaseManager(databasePath);

        DatabaseInitializer databaseInitializer = new DatabaseInitializer(databaseManager);

        try {
            databaseInitializer.initialize();

            bootstrapLog.info(
                    null,
                    "db.init.succeeded",
                    Map.of("db", "sqlite")
            );

        } catch (SQLException | IOException e) {
            bootstrapLog.error(
                    null,
                    "db.init.failed",
                    Map.of("db", "sqlite"),
                    e
            );

            executor.close();
            throw e;
        }

        // Replace the bootstrap logger with the database-backed logger.
        TransactionManager transactionManager = new TransactionManager(databaseManager);

        LogRepository logRepository = new SqliteLogRepository(databaseManager, transactionManager);

        AppLogger log = new AppLoggerImpl(
                logFile,
                logRepository,
                new Gson(),
                Clock.systemUTC(),
                System.err
        );

        AppLog.upgrade(log);

        // Construct repositories and services.
        FilmRepository filmRepository = new SqliteFilmRepository(databaseManager, transactionManager);

        GenreRepository genreRepository = new SqliteGenreRepository(databaseManager, transactionManager);

        ScreeningRepository screeningRepository = new SqliteScreeningRepository(databaseManager, transactionManager);

        FilmService filmService = new FilmService(filmRepository, genreRepository, log);

        GenreService genreService = new GenreService(genreRepository, log);

        ScreeningService screeningService = new ScreeningService(screeningRepository, filmRepository, log);

        // Construct shared web components.
        ContentNegotiator contentNegotiator = new ContentNegotiator();

        TemplateRenderer templateRenderer = new TemplateRenderer();

        HtmlErrorRenderer htmlErrorRenderer = new HtmlErrorRenderer(templateRenderer);

        // Register HTTP routes.
        Router router = new Router(
                log,
                contentNegotiator,
                htmlErrorRenderer
        );

        new HomeHandler(
                filmService,
                screeningService,
                templateRenderer,
                databaseInitializer
        ).registerRoutes(router);

        new FilmHandler(
                filmService,
                screeningService,
                contentNegotiator,
                templateRenderer
        ).registerRoutes(router);

        new GenreHandler(genreService).registerRoutes(router);

        new ScreeningHandler(
                screeningService,
                contentNegotiator,
                templateRenderer
        ).registerRoutes(router);

        // Register static resources and application routes, then start the HTTP server.
        HttpServer server = HttpServer.create(
                new InetSocketAddress(port),
                0
        );

        server.createContext("/css/", new StaticResourceHandler());
        server.createContext("/images/", new StaticResourceHandler());
        server.createContext("/", new RequestLoggingHandler(log, router));

        server.setExecutor(executor);

        runningServer = server;
        runningExecutor = executor;

        Runtime.getRuntime().addShutdownHook(
                new Thread(Main::stopRunningServer, "marquee-shutdown")
        );

        server.start();

        int boundPort = server.getAddress().getPort();

        log.info(
                null,
                "app.listening",
                Map.of("port", boundPort)
        );

        out.println(
                "Marquee listening on :" + boundPort + " (logs: " + logFile + ")"
        );

        return server;
    }

    // Stops the server and executor owned by the main application instance.
    private static void stopRunningServer() {
        HttpServer server = runningServer;
        ExecutorService executor = runningExecutor;

        runningServer = null;
        runningExecutor = null;

        if (server != null) {
            server.stop(0);
        }

        if (executor != null) {
            executor.close();
        }
    }

    // Provides deterministic application cleanup for tests.
    static void stopForTests() {
        stopRunningServer();
    }
}