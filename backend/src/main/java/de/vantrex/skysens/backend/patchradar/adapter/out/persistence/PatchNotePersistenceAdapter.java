package de.vantrex.skysens.backend.patchradar.adapter.out.persistence;

import de.vantrex.skysens.backend.patchradar.application.port.out.PatchNoteStore;
import de.vantrex.skysens.backend.patchradar.domain.NoteLine;
import de.vantrex.skysens.backend.patchradar.domain.PatchNote;
import de.vantrex.skysens.backend.patchradar.domain.PatchSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code patch_note} through JPA. Only the poller writes (one thread), so {@code save} needs no native upsert. A row
 * whose lines can't be read (an unknown version) is answered with no lines rather than failing the whole list.
 */
@Repository
class PatchNotePersistenceAdapter implements PatchNoteStore {

    private final PatchNoteJpaRepository rows;
    private final JsonMapper json;

    PatchNotePersistenceAdapter(PatchNoteJpaRepository rows, JsonMapper json) {
        this.rows = rows;
        this.json = json;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Boolean> stored(Collection<Long> threadIds) {
        Map<Long, Boolean> stored = new HashMap<>();
        if (threadIds.isEmpty()) {
            return stored;
        }
        for (Object[] row : rows.completeness(threadIds)) {
            stored.put((Long) row[0], (Boolean) row[1]);
        }
        return stored;
    }

    @Override
    @Transactional
    public void save(PatchNote note) {
        rows.save(new PatchNoteEntity(note.threadId(), note.source().name(), note.title(), note.url(),
                note.publishedAt(), note.fetchedAt(), note.complete(), write(note.lines())));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatchNote> recent(int limit) {
        return rows.newest(PageRequest.of(0, limit)).stream().map(this::note).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<PatchNote> all() {
        return rows.findAll().stream().map(this::note).toList();
    }

    private PatchNote note(PatchNoteEntity row) {
        return new PatchNote(row.threadId(), PatchSource.valueOf(row.source()), row.title(), row.url(),
                row.publishedAt(), row.fetchedAt(), row.complete(), read(row.lines()));
    }

    private String write(List<NoteLine> lines) {
        List<LinesJson.Line> stored = new ArrayList<>(lines.size());
        for (NoteLine line : lines) {
            stored.add(new LinesJson.Line(line.section(), line.depth(), line.text(), line.itemIds()));
        }
        return json.writeValueAsString(new LinesJson(LinesJson.VERSION, stored));
    }

    private List<NoteLine> read(String data) {
        try {
            LinesJson stored = json.readValue(data, LinesJson.class);
            if (stored == null || stored.v() != LinesJson.VERSION || stored.lines() == null) {
                return List.of();
            }
            List<NoteLine> lines = new ArrayList<>(stored.lines().size());
            for (LinesJson.Line line : stored.lines()) {
                if (line != null && line.t() != null) {
                    lines.add(new NoteLine(line.s(), Math.max(0, line.d()), line.t(),
                            line.i() == null ? List.of() : line.i()));
                }
            }
            return lines;
        } catch (RuntimeException e) {
            return List.of();
        }
    }
}
