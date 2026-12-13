package com.stocknews.controller;

import com.stocknews.dto.PromptDtos.Detail;
import com.stocknews.dto.PromptDtos.SaveRequest;
import com.stocknews.dto.PromptDtos.Summary;
import com.stocknews.service.PromptService;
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

/** The AI analysis prompts edited on the Admin page. The app has no login, so anyone who reaches it can edit them. */
@RestController
@RequestMapping("/api/prompts")
@RequiredArgsConstructor
@Tag(name = "AI prompts", description = "View and edit the prompts of the AI analyses")
public class PromptController {

    private final PromptService promptService;

    @GetMapping
    @Operation(summary = "List the editable prompts")
    public List<Summary> findAll() {
        return promptService.findAll();
    }

    @GetMapping("/{key}")
    @Operation(summary = "Get the prompt in use")
    public Detail find(@PathVariable String key) {
        return promptService.find(key);
    }

    @PutMapping("/{key}")
    @Operation(summary = "Create or replace the saved prompt, in the database and in its text file")
    public Detail save(@PathVariable String key, @Valid @RequestBody SaveRequest request) {
        return promptService.save(key, request.content());
    }

    @DeleteMapping("/{key}")
    @Operation(summary = "Delete the saved prompt and go back to the text before the first save")
    public Detail delete(@PathVariable String key) {
        return promptService.delete(key);
    }
}
