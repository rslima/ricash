package com.rslima.ricash.web;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PagesTest {

    private final Pages pages = new Pages();

    @Test
    void sizeWithinLimit_isKept() {
        assertThat(pages.of(2, 200).getPageSize()).isEqualTo(200);
        assertThat(pages.of(2, 200).getPageNumber()).isEqualTo(2);
    }

    @Test
    void oversizedPage_isClampedToMax() {
        assertThat(pages.of(0, 1_000_000).getPageSize()).isEqualTo(Pages.MAX_PAGE_SIZE);
    }

    @Test
    void invalidValues_stillRejected() {
        // IllegalArgumentException renders as a 400 via GlobalExceptionHandler.
        assertThatThrownBy(() -> pages.of(-1, 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> pages.of(0, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
