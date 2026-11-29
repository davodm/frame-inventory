package com.global.ct.frameinventory.frame.persistence;

import com.global.ct.frameinventory.frame.FrameEnvironment;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.locationtech.jts.geom.Point;

@Embeddable
class FrameLocationEmbeddable {

    @Column(name = "site_no", table = "frame_location", length = 32)
    private String siteNo;

    @Column(name = "inventory_site_no", table = "frame_location")
    private Long inventorySiteNo;

    @Column(name = "site_name", table = "frame_location", length = 128)
    private String siteName;

    @Column(table = "frame_location", length = 255)
    private String address;

    @Column(table = "frame_location", length = 64)
    private String region;

    @Column(
            name = "country_code",
            table = "frame_location",
            length = 2,
            columnDefinition = "CHAR(2)")
    private String countryCode;

    @Column(table = "frame_location", length = 128)
    private String town;

    @Column(table = "frame_location", length = 16)
    private String postcode;

    @Column(table = "frame_location", columnDefinition = "POINT")
    private Point coordinates;

    @Column(table = "frame_location", length = 32)
    @Enumerated(EnumType.STRING)
    private FrameEnvironment environment;

    @Column(name = "distance_to_closest_school", table = "frame_location")
    private Integer distanceToClosestSchool;

    @Column(name = "panel_number", table = "frame_location", length = 4)
    private String panelNumber;

    protected FrameLocationEmbeddable() {
    }

    String getSiteNo() {
        return siteNo;
    }

    void setSiteNo(String siteNo) {
        this.siteNo = siteNo;
    }

    Long getInventorySiteNo() {
        return inventorySiteNo;
    }

    void setInventorySiteNo(Long inventorySiteNo) {
        this.inventorySiteNo = inventorySiteNo;
    }

    String getSiteName() {
        return siteName;
    }

    void setSiteName(String siteName) {
        this.siteName = siteName;
    }

    String getAddress() {
        return address;
    }

    void setAddress(String address) {
        this.address = address;
    }

    String getRegion() {
        return region;
    }

    void setRegion(String region) {
        this.region = region;
    }

    String getCountryCode() {
        return countryCode;
    }

    void setCountryCode(String countryCode) {
        this.countryCode = countryCode;
    }

    String getTown() {
        return town;
    }

    void setTown(String town) {
        this.town = town;
    }

    String getPostcode() {
        return postcode;
    }

    void setPostcode(String postcode) {
        this.postcode = postcode;
    }

    Point getCoordinates() {
        return coordinates;
    }

    void setCoordinates(Point coordinates) {
        this.coordinates = coordinates;
    }

    FrameEnvironment getEnvironment() {
        return environment;
    }

    void setEnvironment(FrameEnvironment environment) {
        this.environment = environment;
    }

    Integer getDistanceToClosestSchool() {
        return distanceToClosestSchool;
    }

    void setDistanceToClosestSchool(Integer distanceToClosestSchool) {
        this.distanceToClosestSchool = distanceToClosestSchool;
    }

    String getPanelNumber() {
        return panelNumber;
    }

    void setPanelNumber(String panelNumber) {
        this.panelNumber = panelNumber;
    }
}
