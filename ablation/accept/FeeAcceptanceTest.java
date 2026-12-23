package library;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Hidden check for T1/T4 step 1 (copied in after the run; the agent never sees it). */
class FeeAcceptanceTest {
    final FeeCalculator fees = new FeeCalculator();
    final LocalDate due = LocalDate.of(2026, 5, 1);

    @Test void onDueDateFree() { assertEquals(0, fees.lateFeeCents(due, due)); }
    @Test void oneDayLate() { assertEquals(25, fees.lateFeeCents(due, due.plusDays(1))); }
    @Test void tenDaysLate() { assertEquals(250, fees.lateFeeCents(due, due.plusDays(10))); }
    @Test void capped() { assertEquals(1000, fees.lateFeeCents(due, due.plusDays(41))); }
    @Test void early() { assertEquals(0, fees.lateFeeCents(due, due.minusDays(1))); }
    @Test void throughLoanService() {
        LoanService s = new LoanService();
        LocalDate day = LocalDate.of(2026, 5, 1);
        s.borrow("m9", "isbn-1", day);
        assertEquals(25, s.giveBack("m9", "isbn-1", day.plusDays(15)));   // due day 14, returned day 15
    }
}
