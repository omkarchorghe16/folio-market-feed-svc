package com.stocknews.ai;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PartialJsonTest {

    private static String complete(String text) {
        return PartialJson.complete(text).orElse(null);
    }

    @Test
    void keepsTheCompleteValuesAndClosesWhatIsOpen() {
        assertEquals("{\"a\":\"x\"}", complete("{\"a\":\"x\",\"b\":\"hal"));
        assertEquals("{\"a\":[{\"n\":1}]}", complete("{\"a\":[{\"n\":1},{\"n"));
        assertEquals("{\"a\":[1]}", complete("{\"a\":[1,\"second that is not fin"));
        assertEquals("{\"a\":{\"b\":2}}", complete("{\"a\":{\"b\":2}"));
    }

    @Test
    void readsNoStructureInsideTexts() {
        assertEquals("{\"a\":\"x, {[\\\" y\"}", complete("{\"a\":\"x, {[\\\" y\",\"b\":\"]},"));
    }

    @Test
    void leavesAWholeAnswerAloneAndGivesNothingBeforeTheFirstValue() {
        assertEquals("{\"a\":1}", complete("{\"a\":1}"));
        assertEquals(Optional.empty(), PartialJson.complete(""));
        assertEquals(Optional.empty(), PartialJson.complete("{\"a\":[\"not fin"));
    }
}
