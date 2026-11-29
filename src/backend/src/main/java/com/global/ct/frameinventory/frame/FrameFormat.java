package com.global.ct.frameinventory.frame;

public record FrameFormat(
        String formatCode,
        String sizeGroupCode,
        DisplayType displayType,
        Byte illuminationTypeId,
        Short numberOfSlots,
        String sizeCode,
        String aspectRatioCode,
        Integer pixelHeight,
        Integer pixelWidth,
        SizeClass sizeClass) {

    public FrameFormat {
        if (illuminationTypeId != null
                && (illuminationTypeId < 1 || illuminationTypeId > 3)) {
            throw new IllegalArgumentException("illuminationTypeId must be 1, 2, or 3");
        }
        if (numberOfSlots != null && numberOfSlots < 0) {
            throw new IllegalArgumentException("numberOfSlots must not be negative");
        }
        if (pixelHeight != null && pixelHeight < 0) {
            throw new IllegalArgumentException("pixelHeight must not be negative");
        }
        if (pixelWidth != null && pixelWidth < 0) {
            throw new IllegalArgumentException("pixelWidth must not be negative");
        }
    }
}
