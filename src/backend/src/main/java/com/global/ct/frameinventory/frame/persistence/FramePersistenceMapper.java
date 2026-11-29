package com.global.ct.frameinventory.frame.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.global.ct.frameinventory.frame.ChangeDetector;
import com.global.ct.frameinventory.frame.FieldChange;
import com.global.ct.frameinventory.frame.Frame;
import com.global.ct.frameinventory.frame.FrameChange;
import com.global.ct.frameinventory.frame.FrameCommercial;
import com.global.ct.frameinventory.frame.FrameExternalReference;
import com.global.ct.frameinventory.frame.FrameFormat;
import com.global.ct.frameinventory.frame.FrameLocation;
import com.global.ct.frameinventory.frame.GeoPoint;
import java.util.List;
import java.util.Set;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.stereotype.Component;

@Component
class FramePersistenceMapper {

    private static final int WGS_84_SRID = 4326;
    private static final GeometryFactory GEOMETRY_FACTORY =
            new GeometryFactory(new PrecisionModel(), WGS_84_SRID);

    private final ObjectMapper objectMapper;
    private final ObjectReader historyReader;

    FramePersistenceMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        historyReader = objectMapper.readerFor(new TypeReference<List<FrameChangeJson>>() { })
                .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    void apply(
            Frame source,
            FrameEntity target,
            FormatDefinitionEntity formatDefinition) {
        target.setDescription(source.description());
        target.setStatus(source.status());
        target.setStatusReason(source.statusReason());
        if (target.isNew()) {
            target.setCreatedAt(source.createdAt());
        }
        target.setUpdatedAt(source.updatedAt());
        target.setLocation(toEmbeddable(source.location()));
        target.setFrameFormat(toEmbeddable(source.format(), formatDefinition));
        target.setCommercial(toEmbeddable(source.commercial()));
        target.reconcileExternalReferences(source.externalReferences());
    }

    Frame toDomain(FrameEntity source, Set<Long> linkedFrameIds) {
        FrameFormatEmbeddable format = source.getFrameFormat();
        FormatDefinitionEntity definition =
                format == null ? null : format.getFormatDefinition();
        return new Frame(
                source.getFrameId(),
                source.getDescription(),
                source.getStatus(),
                source.getStatusReason(),
                source.getCreatedAt(),
                source.getUpdatedAt(),
                source.getVersion(),
                toDomain(source.getLocation()),
                toDomain(format, definition),
                toDomain(source.getCommercial()),
                source.getExternalReferences().stream()
                        .map(reference -> new FrameExternalReference(
                                reference.getSystem(),
                                reference.getType(),
                                reference.getValue()))
                        .toList(),
                linkedFrameIds);
    }

    FrameChange toDomain(FrameChangeEntity source, long frameId) {
        return new FrameChange(
                source.getId(),
                frameId,
                source.getFrameVersion(),
                source.getType(),
                source.getSource(),
                source.getActor(),
                source.getChangedAt(),
                source.getImportJobId(),
                fromJson(source.getFieldChanges()).stream()
                        .map(change -> new FieldChange(
                                change.field(), ChangeDetector.labelFor(change.field()), change.before(), change.after()))
                        .toList());
    }

    String toJson(List<FieldChange> changes) {
        List<FrameChangeJson> jsonChanges = changes.stream()
                .map(change -> new FrameChangeJson(
                        change.field(), change.from(), change.to()))
                .toList();
        try {
            return objectMapper.writeValueAsString(jsonChanges);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Could not serialize frame changes", exception);
        }
    }

    private FrameLocationEmbeddable toEmbeddable(FrameLocation source) {
        FrameLocationEmbeddable target = new FrameLocationEmbeddable();
        target.setSiteNo(source.siteNo());
        target.setInventorySiteNo(source.inventorySiteNo());
        target.setSiteName(source.siteName());
        target.setAddress(source.address());
        target.setRegion(source.region());
        target.setCountryCode(source.countryCode());
        target.setTown(source.town());
        target.setPostcode(source.postcode());
        target.setCoordinates(toPoint(source.coordinates()));
        target.setEnvironment(source.environment());
        target.setDistanceToClosestSchool(source.distanceToClosestSchool());
        target.setPanelNumber(source.panelNumber());
        return target;
    }

    private FrameFormatEmbeddable toEmbeddable(
            FrameFormat source,
            FormatDefinitionEntity formatDefinition) {
        FrameFormatEmbeddable target = new FrameFormatEmbeddable();
        target.setFormatDefinition(formatDefinition);
        target.setDisplayType(source.displayType());
        target.setIlluminationTypeId(source.illuminationTypeId());
        target.setNumberOfSlots(source.numberOfSlots());
        target.setSizeCode(source.sizeCode());
        target.setAspectRatioCode(source.aspectRatioCode());
        target.setPixelHeight(source.pixelHeight());
        target.setPixelWidth(source.pixelWidth());
        target.setSizeClass(source.sizeClass());
        return target;
    }

    private FrameCommercialEmbeddable toEmbeddable(FrameCommercial source) {
        FrameCommercialEmbeddable target = new FrameCommercialEmbeddable();
        target.setImpactWeight(source.impactWeight());
        target.setProductionRateCard(source.productionRateCard());
        target.setPricingGrade(source.pricingGrade());
        target.setPremium(source.premium());
        return target;
    }

    private FrameLocation toDomain(FrameLocationEmbeddable source) {
        if (source == null) {
            return new FrameLocation(
                    null, null, null, null, null, null,
                    null, null, null, null, null, null);
        }
        return new FrameLocation(
                source.getSiteNo(),
                source.getInventorySiteNo(),
                source.getSiteName(),
                source.getAddress(),
                source.getRegion(),
                source.getCountryCode(),
                source.getTown(),
                source.getPostcode(),
                toGeoPoint(source.getCoordinates()),
                source.getEnvironment(),
                source.getDistanceToClosestSchool(),
                source.getPanelNumber());
    }

    private FrameCommercial toDomain(FrameCommercialEmbeddable source) {
        if (source == null) {
            return new FrameCommercial(null, null, null, null);
        }
        return new FrameCommercial(
                source.getImpactWeight(),
                source.getProductionRateCard(),
                source.getPricingGrade(),
                source.getPremium());
    }

    private FrameFormat toDomain(
            FrameFormatEmbeddable source,
            FormatDefinitionEntity definition) {
        if (source == null) {
            return new FrameFormat(
                    null, null, null, null, null,
                    null, null, null, null, null);
        }
        return new FrameFormat(
                definition == null ? null : definition.getFormatCode(),
                definition == null ? null : definition.getSizeGroupCode(),
                source.getDisplayType(),
                source.getIlluminationTypeId(),
                source.getNumberOfSlots(),
                source.getSizeCode(),
                source.getAspectRatioCode(),
                source.getPixelHeight(),
                source.getPixelWidth(),
                source.getSizeClass());
    }

    private Point toPoint(GeoPoint source) {
        if (source == null) {
            return null;
        }
        Point point = GEOMETRY_FACTORY.createPoint(
                new Coordinate(source.longitude(), source.latitude()));
        point.setSRID(WGS_84_SRID);
        return point;
    }

    private GeoPoint toGeoPoint(Point source) {
        if (source == null) {
            return null;
        }
        return new GeoPoint(source.getY(), source.getX());
    }

    private List<FrameChangeJson> fromJson(String json) {
        try {
            return historyReader.readValue(json);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not deserialize frame changes", exception);
        }
    }
}
