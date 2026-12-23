package ru.ithub.app;

public record Loan(long id, long readerId, String bookTitle, String author, int days, boolean returned) {
}
