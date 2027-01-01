package com.stocknews.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Adds to the OpenAPI document what the annotations do not say: the meaning of every parameter and of every field of a request.
 * The texts are in {@code openapi/descriptions.properties}, because the same names (market, userId, symbol) return in dozens of
 * endpoints. A description in an annotation wins. OpenApiSnapshotTest fails for an endpoint that is not described.
 */
@Component
public class OpenApiDescriptions implements OpenApiCustomizer {
    private static final String FILE = "openapi/descriptions.properties";

    private final Properties texts;

    public OpenApiDescriptions() throws IOException {
        this.texts = PropertiesLoaderUtils.loadProperties(new ClassPathResource(FILE));
    }

    @Override
    public void customise(OpenAPI document) {
        document.getPaths().forEach((path, item) -> item.readOperations().forEach(operation -> {
            List<Parameter> parameters = operation.getParameters() == null ? List.of() : operation.getParameters();
            parameters.stream().filter(parameter -> parameter.getDescription() == null)
                    .forEach(parameter -> parameter.setDescription(describeParameter(path, parameter.getName())));
        }));
        document.getComponents().getSchemas().forEach(this::describeFields);
    }

    /** {@code name@/path} is for the endpoints below that path, and the longest path wins; {@code name} is for all others. */
    private String describeParameter(String path, String name) {
        for (String part = path; !part.isEmpty(); part = part.substring(0, part.lastIndexOf('/'))) {
            String text = texts.getProperty(name + "@" + part);
            if (text != null) {
                return text;
            }
        }
        return texts.getProperty(name);
    }

    private void describeFields(String schemaName, Schema<?> schema) {
        Map<?, ?> fields = schema.getProperties() == null ? Map.of() : schema.getProperties();
        fields.forEach((name, value) -> {
            Schema<?> field = (Schema<?>) value;
            String text = texts.getProperty(schemaName + "." + name);
            if (text != null && field.getDescription() == null) {
                field.setDescription(text);
            }
        });
    }
}
