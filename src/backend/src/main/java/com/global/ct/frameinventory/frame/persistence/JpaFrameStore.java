package com.global.ct.frameinventory.frame.persistence;

import com.global.ct.frameinventory.frame.Frame;
import com.global.ct.frameinventory.frame.FrameAlreadyExistsException;
import com.global.ct.frameinventory.frame.FrameChange;
import com.global.ct.frameinventory.frame.FrameChangeType;
import com.global.ct.frameinventory.frame.FrameNotFoundException;
import com.global.ct.frameinventory.frame.FrameOptions;
import com.global.ct.frameinventory.frame.FrameStore;
import com.global.ct.frameinventory.frame.FrameVersionConflictException;
import com.global.ct.frameinventory.frame.FrameWrite;
import com.global.ct.frameinventory.frame.UnknownFormatException;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Repository
class JpaFrameStore implements FrameStore {

    private static final int MAX_BATCH_SIZE = 500;

    private final FrameJpaRepository frameRepository;
    private final FormatDefinitionJpaRepository formatDefinitionRepository;
    private final FrameChangeJpaRepository changeRepository;
    private final FrameLinkJpaRepository linkRepository;
    private final FramePersistenceMapper mapper;

    JpaFrameStore(
            FrameJpaRepository frameRepository,
            FormatDefinitionJpaRepository formatDefinitionRepository,
            FrameChangeJpaRepository changeRepository,
            FrameLinkJpaRepository linkRepository,
            FramePersistenceMapper mapper) {
        this.frameRepository = frameRepository;
        this.formatDefinitionRepository = formatDefinitionRepository;
        this.changeRepository = changeRepository;
        this.linkRepository = linkRepository;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public Frame save(FrameWrite write) {
        Frame frame = write.frame();
        FrameEntity entity = resolveEntity(write);
        FormatDefinitionEntity definition = resolveFormat(frame);

        mapper.apply(frame, entity, definition);
        try {
            frameRepository.saveAndFlush(entity);
        } catch (OptimisticLockingFailureException exception) {
            throw new FrameVersionConflictException(
                    frame.frameId(), frame.version(), entity.getVersion());
        }
        Set<Long> existingLinks = write.change().type() == FrameChangeType.CREATED
                ? Set.of()
                : loadLinks(List.of(entity)).getOrDefault(entity.getId(), Set.of());
        if (!existingLinks.equals(frame.linkedFrameIds())) {
            replaceLinks(entity, frame.linkedFrameIds());
        }

        FrameChangeEntity change = new FrameChangeEntity(
                entity,
                entity.getVersion(),
                write.change().type(),
                write.change().source(),
                write.change().actor(),
                write.change().changedAt(),
                write.change().importJobId(),
                mapper.toJson(write.change().fieldChanges()));
        changeRepository.saveAndFlush(change);

        return mapper.toDomain(entity, frame.linkedFrameIds());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Frame> findByFrameId(long frameId) {
        Optional<FrameEntity> entity = frameRepository.findAggregateByFrameId(frameId);
        if (entity.isEmpty()) {
            return Optional.empty();
        }
        Map<Long, Set<Long>> links = loadLinks(List.of(entity.orElseThrow()));
        return entity.map(value -> mapper.toDomain(
                value,
                links.getOrDefault(value.getId(), Set.of())));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Frame> findByFrameIds(Collection<Long> frameIds) {
        if (frameIds.isEmpty()) {
            return List.of();
        }
        List<FrameEntity> entities = frameRepository.findAggregatesByFrameIds(frameIds);
        Map<Long, Set<Long>> links = loadLinks(entities);
        return entities.stream()
                .map(entity -> mapper.toDomain(
                        entity,
                        links.getOrDefault(entity.getId(), Set.of())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Frame> findBatchAfter(long frameIdExclusive, int limit) {
        if (limit < 1 || limit > MAX_BATCH_SIZE) {
            throw new IllegalArgumentException("limit must be between 1 and 500");
        }
        List<Long> ids = frameRepository.findFrameIdsAfter(
                frameIdExclusive,
                PageRequest.of(0, limit));
        return findByFrameIds(ids);
    }

    @Override
    @Transactional(readOnly = true)
    public List<FrameChange> findHistory(long frameId) {
        return changeRepository.findHistory(frameId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public FrameOptions findOptions() {
        var locations = frameRepository.findDistinctLocationValues();
        List<String> regions = locations.stream()
                .map(FrameJpaRepository.LocationValues::getRegion)
                .filter(StringUtils::hasText)
                .distinct()
                .sorted()
                .toList();
        List<FrameOptions.Town> towns = locations.stream()
                .filter(location -> StringUtils.hasText(location.getTown()))
                .map(location -> new FrameOptions.Town(
                        StringUtils.hasText(location.getRegion()) ? location.getRegion() : null,
                        location.getTown()))
                .distinct()
                .sorted(Comparator.comparing(FrameOptions.Town::region,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(FrameOptions.Town::town))
                .toList();
        List<FrameOptions.Format> formats = formatDefinitionRepository.findAllByOrderByFormatCodeAsc().stream()
                .map(format -> new FrameOptions.Format(format.getFormatCode(), format.getSizeGroupCode()))
                .toList();
        return new FrameOptions(regions, towns, formats);
    }

    private FrameEntity resolveEntity(FrameWrite write) {
        long frameId = write.frame().frameId();
        Optional<FrameEntity> existing = frameRepository.findAggregateByFrameId(frameId);

        if (write.change().type() == FrameChangeType.CREATED) {
            if (existing.isPresent()) {
                throw new FrameAlreadyExistsException(frameId);
            }
            FrameEntity created = new FrameEntity();
            created.setFrameId(frameId);
            return created;
        }

        FrameEntity entity = existing.orElseThrow(() -> new FrameNotFoundException(frameId));
        if (write.frame().version() != entity.getVersion()) {
            throw new FrameVersionConflictException(
                    frameId, write.frame().version(), entity.getVersion());
        }
        return entity;
    }

    private FormatDefinitionEntity resolveFormat(Frame frame) {
        String formatCode = frame.format().formatCode();
        if (formatCode == null) {
            return null;
        }
        // Query by code so Hibernate reads the stored identifier for the exact comparison.
        return formatDefinitionRepository.findByFormatCode(formatCode)
                .filter(definition -> formatCode.equals(definition.getFormatCode()))
                .orElseThrow(() -> new UnknownFormatException(formatCode));
    }

    private void replaceLinks(FrameEntity frame, Set<Long> linkedFrameIds) {
        linkRepository.deleteTouching(frame.getId());
        if (linkedFrameIds.isEmpty()) {
            return;
        }

        List<FrameEntity> linkedFrames =
                frameRepository.findAggregatesByFrameIds(linkedFrameIds);
        Map<Long, FrameEntity> byBusinessId = new HashMap<>();
        linkedFrames.forEach(linked -> byBusinessId.put(linked.getFrameId(), linked));
        for (long linkedFrameId : linkedFrameIds) {
            if (!byBusinessId.containsKey(linkedFrameId)) {
                throw new FrameNotFoundException(linkedFrameId);
            }
        }

        List<FrameLinkEntity> links = linkedFrames.stream()
                .map(linked -> new FrameLinkEntity(frame.getId(), linked.getId()))
                .toList();
        linkRepository.saveAllAndFlush(links);
    }

    private Map<Long, Set<Long>> loadLinks(List<FrameEntity> frames) {
        if (frames.isEmpty()) {
            return Map.of();
        }
        Set<Long> sourcePks = frames.stream()
                .map(FrameEntity::getId)
                .collect(java.util.stream.Collectors.toSet());
        List<FrameLinkEntity> links = linkRepository.findTouching(sourcePks);
        if (links.isEmpty()) {
            return Map.of();
        }

        Set<Long> allPks = new HashSet<>();
        for (FrameLinkEntity link : links) {
            allPks.add(link.getId().getLowerFramePk());
            allPks.add(link.getId().getUpperFramePk());
        }
        Map<Long, Long> businessIdByPk = new HashMap<>();
        frameRepository.findAllById(allPks)
                .forEach(frame -> businessIdByPk.put(frame.getId(), frame.getFrameId()));

        Map<Long, Set<Long>> result = new HashMap<>();
        for (FrameLinkEntity link : links) {
            long lower = link.getId().getLowerFramePk();
            long upper = link.getId().getUpperFramePk();
            if (sourcePks.contains(lower)) {
                result.computeIfAbsent(lower, ignored -> new HashSet<>())
                        .add(businessIdByPk.get(upper));
            }
            if (sourcePks.contains(upper)) {
                result.computeIfAbsent(upper, ignored -> new HashSet<>())
                        .add(businessIdByPk.get(lower));
            }
        }
        return result;
    }
}
