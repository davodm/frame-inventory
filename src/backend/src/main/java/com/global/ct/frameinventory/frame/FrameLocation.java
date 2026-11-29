package com.global.ct.frameinventory.frame;

public record FrameLocation(
        String siteNo,
        Long inventorySiteNo,
        String siteName,
        String address,
        String region,
        String countryCode,
        String town,
        String postcode,
        GeoPoint coordinates,
        FrameEnvironment environment,
        Integer distanceToClosestSchool,
        String panelNumber) {
}
