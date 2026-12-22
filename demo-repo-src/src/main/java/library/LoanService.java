package library;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class LoanService {
    static final int LOAN_DAYS = 14;

    private final List<Loan> active = new ArrayList<>();
    private final FeeCalculator fees = new FeeCalculator();

    public Loan borrow(String memberId, String isbn, LocalDate today) {
        Loan loan = new Loan(memberId, isbn, today, today.plusDays(LOAN_DAYS));
        active.add(loan);
        return loan;
    }

    /** Returns the late fee in cents. */
    public int giveBack(String memberId, String isbn, LocalDate today) {
        Loan loan = active.stream()
                .filter(l -> l.memberId().equals(memberId) && l.isbn().equals(isbn))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("no such loan"));
        active.remove(loan);
        return fees.lateFeeCents(loan.dueOn(), today);
    }

    public List<Loan> loansOf(String memberId) {
        return active.stream().filter(l -> l.memberId().equals(memberId)).toList();
    }
}
