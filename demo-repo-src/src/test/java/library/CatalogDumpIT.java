package library;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Slow test: prints the whole catalog 400 times (debug output). Run with -Pintegration. */
@Tag("integration")
class CatalogDumpIT {
    @Test
    void dumpCatalog() {
        Catalog catalog = new Catalog();
        for (int round = 1; round <= 400; round++) {
            for (Book b : catalog.publishedBetween(0, 3000)) {
                System.out.println(round + " " + b);
            }
        }
    }
}
