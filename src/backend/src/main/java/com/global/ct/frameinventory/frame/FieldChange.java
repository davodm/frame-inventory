package com.global.ct.frameinventory.frame;

public record FieldChange(String field, String label, String from, String to) {

    public FieldChange {
        if (field == null || field.isBlank()) {
            throw new IllegalArgumentException("field is required");
        }
        if (label == null || label.isBlank()) {
            throw new IllegalArgumentException("label is required");
        }
    }
}
