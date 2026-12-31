package com.marquee.web;

import com.marquee.db.DatabaseInitializer;
import com.marquee.http.Responses;
import com.marquee.http.Router;
import com.marquee.model.Film;
import com.marquee.model.Page;
import com.marquee.model.Screening;
import com.marquee.service.FilmService;
import com.marquee.service.ScreeningService;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// Handles the Encore homepage.
public final class HomeHandler {

    private static final int HOMEPAGE_ITEM_LIMIT = 8;

    private final FilmService filmService;
    private final ScreeningService screeningService;
    private final TemplateRenderer templateRenderer;
    private final DatabaseInitializer databaseInitializer;

    public HomeHandler(
            FilmService filmService,
            ScreeningService screeningService,
            TemplateRenderer templateRenderer,
            DatabaseInitializer databaseInitializer) {

        this.filmService = Objects.requireNonNull(filmService, "filmService");
        this.screeningService = Objects.requireNonNull(screeningService, "screeningService");
        this.templateRenderer = Objects.requireNonNull(templateRenderer, "templateRenderer");
        this.databaseInitializer = Objects.requireNonNull(
                databaseInitializer, "databaseInitializer"
        );
    }

    public void registerRoutes(Router router) {
        router.add("GET", "/", this::showHome);
        router.add("POST", "/sample-data", this::loadSampleData);
    }

    private void showHome(HttpExchange exchange, Map<String, String> ignored)
            throws IOException {

        Page<Film> filmPage = filmService.getAllFilms(1, HOMEPAGE_ITEM_LIMIT);
        Page<Screening> screeningPage =
                screeningService.getAllScreenings(1, HOMEPAGE_ITEM_LIMIT);

        List<Film> films = filmPage.items().stream()
                .map(Film::withoutDescription)
                .toList();

        Map<String, Object> variables = Map.of(
                "pageTitle", "Home | Encore",
                "films", films,
                "screenings", screeningPage.items()
        );

        String html = templateRenderer.render("index", variables);
        Responses.html(exchange, 200, html);
    }

    private void loadSampleData(HttpExchange exchange, Map<String, String> ignored)
            throws IOException {

        try {
            databaseInitializer.seed();

            exchange.getResponseHeaders().set("Location", "/");
            exchange.sendResponseHeaders(303, -1);
            exchange.close();

        } catch (SQLException | IOException exception) {
            throw new IllegalStateException("Unable to load sample data", exception);
        }
    }
}