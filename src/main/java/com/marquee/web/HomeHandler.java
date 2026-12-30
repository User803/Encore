package com.marquee.web;

import com.marquee.http.Responses;
import com.marquee.http.Router;
import com.marquee.model.Film;
import com.marquee.model.Page;
import com.marquee.model.Screening;
import com.marquee.service.FilmService;
import com.marquee.service.ScreeningService;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// Handles the Encore homepage.
public final class HomeHandler {

    private static final int HOMEPAGE_ITEM_LIMIT = 8;

    private final FilmService filmService;
    private final ScreeningService screeningService;
    private final TemplateRenderer templateRenderer;

    public HomeHandler(
            FilmService filmService,
            ScreeningService screeningService,
            TemplateRenderer templateRenderer) {

        this.filmService = Objects.requireNonNull(filmService, "filmService");
        this.screeningService = Objects.requireNonNull(screeningService, "screeningService");
        this.templateRenderer = Objects.requireNonNull(templateRenderer, "templateRenderer");
    }

    public void registerRoutes(Router router) {
        router.add("GET", "/", this::showHome);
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
}