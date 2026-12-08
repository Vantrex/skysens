package de.vantrex.skysens.backend.patchradar.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface PatchNoteJpaRepository extends JpaRepository<PatchNoteEntity, Long> {

    @Query("SELECT n FROM PatchNoteEntity n ORDER BY n.publishedAt DESC, n.threadId DESC")
    List<PatchNoteEntity> newest(Pageable page);

    @Query("SELECT n.threadId, n.complete FROM PatchNoteEntity n WHERE n.threadId IN :ids")
    List<Object[]> completeness(Collection<Long> ids);
}
