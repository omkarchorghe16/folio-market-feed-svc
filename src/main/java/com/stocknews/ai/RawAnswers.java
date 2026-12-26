package com.stocknews.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/** Keeps and reads the providers' own answers. Keeping one never fails an analysis. */
@Service
@Slf4j
public class RawAnswers {
    /** One request's answer. part names the share of the analysis it is, such as CORE or COMPETITION. */
    public record Part(String part, String model, String text) {
    }

    private final RawAnswerRepository repository;
    private final ObjectMapper objectMapper;

    public RawAnswers(RawAnswerRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    /** An instant the database keeps exactly, for the generatedAt of an analysis and of its answer. */
    public static Instant exact(Instant instant) {
        return instant.truncatedTo(ChronoUnit.MICROS);
    }

    public void keep(String kind, String subject, AiProvider provider, Instant generatedAt, List<Part> parts) {
        try {
            RawAnswer saved = repository.findByKindAndSubjectAndProvider(kind, subject, provider.name())
                    .orElseGet(RawAnswer::new);
            saved.setKind(kind);
            saved.setSubject(subject);
            saved.setProvider(provider.name());
            saved.setGeneratedAt(generatedAt);
            saved.setParts(objectMapper.writeValueAsString(parts));
            repository.save(saved);
            repository.deleteByKindAndSubjectAndProviderNot(kind, subject, provider.name());
        } catch (JsonProcessingException | RuntimeException exception) {
            log.warn("Raw answer not kept: kind={} provider={} exceptionType={}", kind, provider,
                    exception.getClass().getSimpleName());
        }
    }

    public Optional<List<Part>> find(String kind, AiProvider provider, Instant generatedAt) {
        return repository.findFirstByKindAndProviderAndGeneratedAt(kind, provider.name(), exact(generatedAt))
                .flatMap(saved -> {
                    try {
                        return Optional.of(objectMapper.readValue(saved.getParts(), new TypeReference<List<Part>>() {
                        }));
                    } catch (JsonProcessingException exception) {
                        log.warn("Unreadable raw answer: kind={} provider={}", kind, provider);
                        return Optional.empty();
                    }
                });
    }
}
