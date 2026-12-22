package library;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class FeeCalculatorTest {
    final FeeCalculator fees = new FeeCalculator();
    final LocalDate due = LocalDate.of(2026, 3, 10);

    @Test
    void returnedEarly_noFee() {
        assertEquals(0, fees.lateFeeCents(due, due.minusDays(2)));
    }

    @Test
    void returnedOnDueDate_noFee() {
        assertEquals(0, fees.lateFeeCents(due, due));
    }

    @Test
    void threeDaysLate_75cents() {
        assertEquals(75, fees.lateFeeCents(due, due.plusDays(3)));
    }

    @Test
    void veryLate_cappedAt10() {
        assertEquals(1000, fees.lateFeeCents(due, due.plusDays(365)));
    }
}
