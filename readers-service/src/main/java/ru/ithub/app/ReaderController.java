package ru.ithub.app;

import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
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

@RestController
public class ReaderController {

    private static final Logger log = LoggerFactory.getLogger(ReaderController.class);

    private static final RowMapper<Reader> ROW = (rs, n) -> new Reader(
            rs.getLong("id"), rs.getString("full_name"), rs.getString("phone"));

    private final JdbcTemplate db;

    public ReaderController(JdbcTemplate db) {
        this.db = db;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "ok", "service", "readers-service");
    }

    @GetMapping("/readers")
    public List<Reader> all() {
        return db.query("SELECT * FROM readers ORDER BY id", ROW);
    }

    @GetMapping("/readers/{id}")
    public ResponseEntity<Reader> one(@PathVariable("id") long id) {
        List<Reader> found = db.query("SELECT * FROM readers WHERE id = ?", ROW, id);
        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(found.get(0));
    }

    @PostMapping("/readers")
    public ResponseEntity<?> create(@RequestBody ReaderInput in) {
        if (in.fullName() == null || in.fullName().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "fullName обязателен"));
        }
        Long id = db.queryForObject(
                "INSERT INTO readers (full_name, phone) VALUES (?, ?) RETURNING id",
                Long.class, in.fullName(), in.phone());
        log.info("Сохранено: читатель, id={}", id);
        return ResponseEntity.status(HttpStatus.CREATED).body(new Reader(id, in.fullName(), in.phone()));
    }

    @PutMapping("/readers/{id}")
    public ResponseEntity<?> update(@PathVariable("id") long id, @RequestBody ReaderInput in) {
        int rows = db.update("UPDATE readers SET full_name = ?, phone = ? WHERE id = ?",
                in.fullName(), in.phone(), id);
        if (rows == 0) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(new Reader(id, in.fullName(), in.phone()));
    }

    @DeleteMapping("/readers/{id}")
    public ResponseEntity<Void> delete(@PathVariable("id") long id) {
        int rows = db.update("DELETE FROM readers WHERE id = ?", id);
        if (rows == 0) {
            return ResponseEntity.notFound().build();
        }
        log.info("Удалено: читатель, id={}", id);
        return ResponseEntity.noContent().build();
    }
}
