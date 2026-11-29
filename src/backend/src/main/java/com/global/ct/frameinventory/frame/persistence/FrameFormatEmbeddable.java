package com.global.ct.frameinventory.frame.persistence;

import com.global.ct.frameinventory.frame.DisplayType;
import com.global.ct.frameinventory.frame.SizeClass;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

@Embeddable
class FrameFormatEmbeddable {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "format_code", table = "frame_format")
    private FormatDefinitionEntity formatDefinition;

    @Column(name = "display_type", table = "frame_format", length = 16)
    @Enumerated(EnumType.STRING)
    private DisplayType displayType;

    @Column(name = "illumination_type_id", table = "frame_format")
    private Byte illuminationTypeId;

    @Column(name = "number_of_slots", table = "frame_format")
    private Short numberOfSlots;

    @Column(name = "size_code", table = "frame_format", length = 16)
    private String sizeCode;

    @Column(name = "aspect_ratio_code", table = "frame_format", length = 64)
    private String aspectRatioCode;

    @Column(name = "pixel_height", table = "frame_format")
    private Integer pixelHeight;

    @Column(name = "pixel_width", table = "frame_format")
    private Integer pixelWidth;

    @Column(name = "size_class", table = "frame_format", length = 32)
    @Enumerated(EnumType.STRING)
    private SizeClass sizeClass;

    protected FrameFormatEmbeddable() {
    }

    FormatDefinitionEntity getFormatDefinition() {
        return formatDefinition;
    }

    void setFormatDefinition(FormatDefinitionEntity formatDefinition) {
        this.formatDefinition = formatDefinition;
    }

    DisplayType getDisplayType() {
        return displayType;
    }

    void setDisplayType(DisplayType displayType) {
        this.displayType = displayType;
    }

    Byte getIlluminationTypeId() {
        return illuminationTypeId;
    }

    void setIlluminationTypeId(Byte illuminationTypeId) {
        this.illuminationTypeId = illuminationTypeId;
    }

    Short getNumberOfSlots() {
        return numberOfSlots;
    }

    void setNumberOfSlots(Short numberOfSlots) {
        this.numberOfSlots = numberOfSlots;
    }

    String getSizeCode() {
        return sizeCode;
    }

    void setSizeCode(String sizeCode) {
        this.sizeCode = sizeCode;
    }

    String getAspectRatioCode() {
        return aspectRatioCode;
    }

    void setAspectRatioCode(String aspectRatioCode) {
        this.aspectRatioCode = aspectRatioCode;
    }

    Integer getPixelHeight() {
        return pixelHeight;
    }

    void setPixelHeight(Integer pixelHeight) {
        this.pixelHeight = pixelHeight;
    }

    Integer getPixelWidth() {
        return pixelWidth;
    }

    void setPixelWidth(Integer pixelWidth) {
        this.pixelWidth = pixelWidth;
    }

    SizeClass getSizeClass() {
        return sizeClass;
    }

    void setSizeClass(SizeClass sizeClass) {
        this.sizeClass = sizeClass;
    }
}
