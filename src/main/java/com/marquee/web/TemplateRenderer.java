package com.marquee.web;

import java.util.Locale;
import java.util.Map;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

// Renders HTML templates using application data.
// Templates are loaded from the classpath templates directory.
public final class TemplateRenderer {

    private final TemplateEngine templateEngine;

    public TemplateRenderer() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode("HTML");
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCacheable(false);

        templateEngine = new TemplateEngine();
        templateEngine.setTemplateResolver(resolver);
    }

    // Renders a template with the supplied variables.
    public String render(String templateName, Map<String, Object> variables) {
        Context context = new Context(Locale.ROOT);
        context.setVariables(variables);

        return templateEngine.process(templateName, context);
    }
}