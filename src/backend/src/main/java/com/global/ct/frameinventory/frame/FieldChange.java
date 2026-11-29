package com.global.ct.frameinventory.frame;

public record FieldChange(String field, String before, String after) {

    public FieldChange {
        if (field == null || field.isBlank()) {
            throw new IllegalArgumentException("field is required");
        }
    }
}
