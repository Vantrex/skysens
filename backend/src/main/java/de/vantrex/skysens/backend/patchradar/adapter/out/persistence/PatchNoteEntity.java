package de.vantrex.skysens.backend.patchradar.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A row of {@code patch_note} (schema: Flyway V8). */
@Entity
@Table(name = "patch_note")
class PatchNoteEntity {

    @Id
    @Column(name = "thread_id")
    private Long threadId;

    @Column(name = "source", nullable = false, length = 8)
    private String source;

    @Column(name = "title", nullable = false, length = 300)
    private String title;

    @Column(name = "url", nullable = false, length = 500)
    private String url;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    @Column(name = "complete", nullable = false)
    private boolean complete;

    /** {@code JSONB}: {@link LinesJson}. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "lines", nullable = false)
    private String lines;

    protected PatchNoteEntity() {
    }

    PatchNoteEntity(Long threadId, String source, String title, String url, Instant publishedAt, Instant fetchedAt,
            boolean complete, String lines) {
        this.threadId = threadId;
        this.source = source;
        this.title = title;
        this.url = url;
        this.publishedAt = publishedAt;
        this.fetchedAt = fetchedAt;
        this.complete = complete;
        this.lines = lines;
    }

    Long threadId() {
        return threadId;
    }

    String source() {
        return source;
    }

    String title() {
        return title;
    }

    String url() {
        return url;
    }

    Instant publishedAt() {
        return publishedAt;
    }

    Instant fetchedAt() {
        return fetchedAt;
    }

    boolean complete() {
        return complete;
    }

    String lines() {
        return lines;
    }
}
