package library;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Hidden check for T3/T4 step 3. */
class MemberImportAcceptanceTest {
    @Test void skipsLinesWithoutExactlyThreeFields() {
        List<Member> m = new MemberImport().parse(List.of(
                "m1, Ada Lovelace, ada@example.org", "m2, Alan Turing", "m3, Grace Hopper, grace@example.org, extra", "",
                "m4, Edsger Dijkstra, ed@example.org"));
        assertEquals(List.of("m1", "m4"), m.stream().map(Member::id).toList());
    }
}
