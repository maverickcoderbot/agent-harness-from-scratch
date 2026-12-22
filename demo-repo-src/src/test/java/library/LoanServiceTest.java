package library;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class LoanServiceTest {
    final LocalDate today = LocalDate.of(2026, 3, 1);

    @Test
    void borrow_dueIn14Days() {
        LoanService s = new LoanService();
        Loan loan = s.borrow("m1", "978-0-1000-2000-0", today);
        assertEquals(today.plusDays(14), loan.dueOn());
    }

    @Test
    void giveBack_onTime_noFee() {
        LoanService s = new LoanService();
        s.borrow("m1", "978-0-1000-2000-0", today);
        assertEquals(0, s.giveBack("m1", "978-0-1000-2000-0", today.plusDays(5)));
        assertEquals(0, s.loansOf("m1").size());
    }
}
