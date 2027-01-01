package com.stocknews.prompt;

import com.stocknews.prompt.PromptDtos.Detail;
import com.stocknews.prompt.PromptDtos.SaveRequest;
import com.stocknews.prompt.PromptDtos.Summary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The AI analysis prompts edited on the Admin page. Only an admin may call them (AdminOnlyFilter). */
@RestController
@RequestMapping("/api/prompts")
@RequiredArgsConstructor
@Tag(name = "AI prompts", description = "View and edit the prompts of the AI analyses")
public class PromptController {

    private final PromptService promptService;

    @GetMapping
    @Operation(summary = "List the editable prompts",
            description = "Admin only. Every AI prompt with its title, what it is used for, and whether an own text "
                    + "is saved.")
    public List<Summary> findAll() {
        return promptService.findAll();
    }

    @GetMapping("/{key}")
    @Operation(summary = "Get the prompt in use",
            description = "Admin only. The saved text, or the built-in one when none is saved, with the "
                    + "placeholders it may hold. 404 for an unknown key.")
    public Detail find(@PathVariable String key) {
        return promptService.find(key);
    }

    @PutMapping("/{key}")
    @Operation(summary = "Create or replace the saved prompt",
            description = "Admin only. The text is used from the next analysis on. Saved analyses are kept. 404 for "
                    + "an unknown key.")
    public Detail save(@PathVariable String key, @Valid @RequestBody SaveRequest request) {
        return promptService.save(key, request.content());
    }

    @DeleteMapping("/{key}")
    @Operation(summary = "Delete the saved prompt and go back to the built-in text",
            description = "Admin only. The built-in text is in use again from the next analysis on. Saved analyses "
                    + "are kept.")
    public Detail delete(@PathVariable String key) {
        return promptService.delete(key);
    }
}
