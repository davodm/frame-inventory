package com.global.ct.frameinventory.frame.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "format_definition")
class FormatDefinitionEntity {

    @Id
    @Column(name = "format_code", length = 32)
    private String formatCode;

    @Column(name = "size_group_code", nullable = false, length = 8)
    private String sizeGroupCode;

    protected FormatDefinitionEntity() {
    }

    String getFormatCode() {
        return formatCode;
    }

    String getSizeGroupCode() {
        return sizeGroupCode;
    }
}
