package br.com.fiap.soat.fiapx.videos.adapters.out.persistence.video;

import br.com.fiap.soat.fiapx.videos.domain.video.StatusVideo;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface VideoJpaRepository extends JpaRepository<VideoEntity, UUID> {

    Optional<VideoEntity> findByIdAndUsuarioId(UUID id, String usuarioId);

    Page<VideoEntity> findByUsuarioId(String usuarioId, Pageable pageable);

    long countByUsuarioId(String usuarioId);

    int countByUsuarioIdAndStatusIn(String usuarioId, Collection<StatusVideo> status);
}
