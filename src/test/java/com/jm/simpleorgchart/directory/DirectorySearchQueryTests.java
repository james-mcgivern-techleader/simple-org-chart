package com.jm.simpleorgchart.directory;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;

class DirectorySearchQueryTests {
    @Test void quotesUnicodeTermsAndTreatsOperatorsAsData() {
        assertThat(DirectorySearchQuery.of("  ÉLODIE\u2003O'Reilly ", 0, 25).prefixQuery())
            .isEqualTo("'ÉLODIE':* & 'O''Reilly':*");
        assertThat(DirectorySearchQuery.of("a|b c\\d", 0, 25).prefixQuery()).isEqualTo("'a|b':* & 'c\\\\d':*");
    }
    @Test void boundsCodePointsTokensAndPages() {
        assertThatThrownBy(() -> DirectorySearchQuery.of("a".repeat(257), 0, 25)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DirectorySearchQuery.of("a ".repeat(9), 0, 25)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DirectorySearchQuery.of("𐐀".repeat(65), 0, 25)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DirectorySearchQuery.of("a", -1, 25)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DirectorySearchQuery.of("a", 0, 101)).isInstanceOf(IllegalArgumentException.class);
        assertThat(DirectorySearchQuery.of(null, 0, 25).prefixQuery()).isEmpty();
    }
}
