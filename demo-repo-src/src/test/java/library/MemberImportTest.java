package library;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class MemberImportTest {
    @Test
    void parsesOneMember() {
        List<Member> m = new MemberImport().parse(List.of("m1, Ada Lovelace, ada@example.org"));
        assertEquals("ada@example.org", m.get(0).email());
    }
}
