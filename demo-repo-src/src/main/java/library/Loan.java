package library;

import java.time.LocalDate;

public record Loan(String memberId, String isbn, LocalDate borrowedOn, LocalDate dueOn) {}
