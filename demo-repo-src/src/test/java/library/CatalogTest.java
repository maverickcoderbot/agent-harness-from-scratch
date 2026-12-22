package library;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CatalogTest {
    final Catalog catalog = new Catalog();

    @Test
    void seedHas129Books() {
        assertEquals(129, catalog.size());
    }

    @Test
    void findByAuthor_isCaseInsensitive() {
        assertEquals(6, catalog.findByAuthor("jane austen").size());
    }
}
