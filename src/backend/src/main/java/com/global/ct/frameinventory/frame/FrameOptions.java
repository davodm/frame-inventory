package com.global.ct.frameinventory.frame;

import java.util.List;

public record FrameOptions(List<String> regions, List<Town> towns, List<Format> formats) {

    public record Town(String region, String town) {
    }

    public record Format(String formatCode, String sizeGroupCode) {
    }
}
