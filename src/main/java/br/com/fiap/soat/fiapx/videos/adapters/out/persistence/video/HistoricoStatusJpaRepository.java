package br.com.fiap.soat.fiapx.videos.adapters.out.persistence.video;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface HistoricoStatusJpaRepository extends JpaRepository<HistoricoStatusEntity, Long> {

    List<HistoricoStatusEntity> findByVideoIdOrderById(UUID videoId);
}
