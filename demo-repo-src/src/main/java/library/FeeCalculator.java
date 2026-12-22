package library;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Late fees: 25 cents per day after the due date, capped at 10.00. */
public class FeeCalculator {
    static final int CENTS_PER_DAY = 25;
    static final int CAP_CENTS = 1000;

    public int lateFeeCents(LocalDate dueOn, LocalDate returnedOn) {
        if (returnedOn.isBefore(dueOn)) {
            return 0;
        }
        long daysLate = ChronoUnit.DAYS.between(dueOn, returnedOn) + 1;
        return (int) Math.min(daysLate * CENTS_PER_DAY, CAP_CENTS);
    }
}
