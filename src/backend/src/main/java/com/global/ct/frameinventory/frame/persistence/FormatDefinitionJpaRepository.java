package com.global.ct.frameinventory.frame.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface FormatDefinitionJpaRepository
        extends JpaRepository<FormatDefinitionEntity, String> {

    Optional<FormatDefinitionEntity> findByFormatCode(String formatCode);

    List<FormatDefinitionEntity> findAllByOrderByFormatCodeAsc();
}
