# Library Loans

A tiny lending service for a neighbourhood library.

## Rules
- A loan lasts 14 days.
- Returning a book late costs 25 cents per day after the due date, capped at 10.00.
  Returning it on the due date is free.
- A member may have at most 3 books on loan at the same time.

## Build
    mvn -q test
