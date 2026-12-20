package com.stocknews.common.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class NullablesTest {

    @Test
    void aValueComesBackAndANullIsNamed() {
        assertThat(Nullables.required("x", "answer")).isEqualTo("x");
        assertThatThrownBy(() -> Nullables.required(null, "Groww answer"))
                .isInstanceOf(IllegalStateException.class).hasMessage("No Groww answer was returned");
    }
}
