package library;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Hidden check for T2/T4 step 2. */
class ThreeBookAcceptanceTest {
    final LocalDate day = LocalDate.of(2026, 5, 1);

    @Test void fourthLoanRefused() {
        LoanService s = new LoanService();
        for (int i = 1; i <= 3; i++) s.borrow("m1", "isbn-" + i, day);
        assertThrows(IllegalStateException.class, () -> s.borrow("m1", "isbn-4", day));
    }

    @Test void otherMembersUnaffected() {
        LoanService s = new LoanService();
        for (int i = 1; i <= 3; i++) s.borrow("m1", "isbn-" + i, day);
        assertDoesNotThrow(() -> s.borrow("m2", "isbn-9", day));
    }

    @Test void returningFreesASlot() {
        LoanService s = new LoanService();
        for (int i = 1; i <= 3; i++) s.borrow("m1", "isbn-" + i, day);
        s.giveBack("m1", "isbn-1", day.plusDays(1));
        assertDoesNotThrow(() -> s.borrow("m1", "isbn-4", day.plusDays(1)));
    }
}
