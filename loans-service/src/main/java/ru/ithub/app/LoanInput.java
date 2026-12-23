package ru.ithub.app;

public record LoanInput(long readerId, String bookTitle, String author, int days, boolean returned) {
}
