package ru.ithub.app;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@RestController
public class LoanController {

    private static final Logger log = LoggerFactory.getLogger(LoanController.class);
    private static final String CACHE_KEY = "loans:all";

    private static final RowMapper<Loan> ROW = (rs, n) -> new Loan(
            rs.getLong("id"), rs.getLong("reader_id"),
            rs.getString("book_title"), rs.getString("author"), rs.getInt("days"), rs.getBoolean("returned"));

    private final JdbcTemplate db;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final RestClient people;
    private final RestClient notify;

    public LoanController(JdbcTemplate db, StringRedisTemplate redis, ObjectMapper json,
            @Value("${app.people-url}") String peopleUrl,
            @Value("${app.notify-url}") String notifyUrl) {
        this.db = db;
        this.redis = redis;
        this.json = json;
        this.people = RestClient.create(peopleUrl);
        this.notify = RestClient.create(notifyUrl);
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "ok", "service", "loans-service");
    }

    @GetMapping("/loans")
    public ResponseEntity<List<Loan>> all() throws Exception {
        String cached = redis.opsForValue().get(CACHE_KEY);
        if (cached != null) {
            List<Loan> list = json.readValue(cached, new TypeReference<List<Loan>>() { });
            return ResponseEntity.ok().header("X-Cache", "HIT").body(list);
        }
        List<Loan> list = db.query("SELECT * FROM loans ORDER BY id", ROW);
        redis.opsForValue().set(CACHE_KEY, json.writeValueAsString(list), Duration.ofSeconds(30));
        return ResponseEntity.ok().header("X-Cache", "MISS").body(list);
    }

    @GetMapping("/loans/{id}")
    public ResponseEntity<Loan> one(@PathVariable("id") long id) {
        List<Loan> found = db.query("SELECT * FROM loans WHERE id = ?", ROW, id);
        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(found.get(0));
    }

    @PostMapping("/loans")
    public ResponseEntity<?> create(@RequestBody LoanInput in) {
        if (in.bookTitle() == null || in.bookTitle().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "bookTitle обязателен"));
        }
        try {
            people.get().uri("/readers/{id}", in.readerId()).retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            return ResponseEntity.badRequest().body(Map.of("error", "читатель не найден: " + in.readerId()));
        } catch (RestClientException e) {
            log.error("Сервис readers-service недоступен: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "readers-service недоступен"));
        }
        Long id = db.queryForObject(
                "INSERT INTO loans (reader_id, book_title, author, days, returned) VALUES (?, ?, ?, ?, ?) RETURNING id",
                Long.class, in.readerId(), in.bookTitle(), in.author(), in.days(), in.returned());
        redis.delete(CACHE_KEY);
        sendNotification("Новая запись — выдача книги #" + id + ": " + in.bookTitle() + " (читатель id=" + in.readerId() + ")");
        log.info("Сохранено: выдача книги, id={}", id);
        return ResponseEntity.status(HttpStatus.CREATED).body(new Loan(id, in.readerId(), in.bookTitle(), in.author(), in.days(), in.returned()));
    }

    @PutMapping("/loans/{id}")
    public ResponseEntity<?> update(@PathVariable("id") long id, @RequestBody LoanInput in) {
        int rows = db.update("UPDATE loans SET reader_id = ?, book_title = ?, author = ?, days = ?, returned = ? WHERE id = ?",
                in.readerId(), in.bookTitle(), in.author(), in.days(), in.returned(), id);
        if (rows == 0) {
            return ResponseEntity.notFound().build();
        }
        redis.delete(CACHE_KEY);
        return ResponseEntity.ok(new Loan(id, in.readerId(), in.bookTitle(), in.author(), in.days(), in.returned()));
    }

    @DeleteMapping("/loans/{id}")
    public ResponseEntity<Void> delete(@PathVariable("id") long id) {
        int rows = db.update("DELETE FROM loans WHERE id = ?", id);
        if (rows == 0) {
            return ResponseEntity.notFound().build();
        }
        redis.delete(CACHE_KEY);
        sendNotification("Удалено: выдача книги #" + id);
        return ResponseEntity.noContent().build();
    }

    private void sendNotification(String text) {
        try {
            notify.post().uri("/notify")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("message", text))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            log.warn("Уведомление не отправлено: {}", e.getMessage());
        }
    }
}
