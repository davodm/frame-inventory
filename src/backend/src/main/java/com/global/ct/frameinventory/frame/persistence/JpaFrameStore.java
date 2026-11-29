package com.global.ct.frameinventory.frame.persistence;

import com.global.ct.frameinventory.frame.FieldChange;
import com.global.ct.frameinventory.frame.Frame;
import com.global.ct.frameinventory.frame.FrameAlreadyExistsException;
import com.global.ct.frameinventory.frame.FrameChange;
import com.global.ct.frameinventory.frame.FrameChangeDraft;
import com.global.ct.frameinventory.frame.FrameChangeType;
import com.global.ct.frameinventory.frame.FrameNotFoundException;
import com.global.ct.frameinventory.frame.FrameOptions;
import com.global.ct.frameinventory.frame.FrameStore;
import com.global.ct.frameinventory.frame.FrameVersionConflictException;
import com.global.ct.frameinventory.frame.FrameWrite;
import com.global.ct.frameinventory.frame.UnknownFormatException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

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
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Frame save(FrameWrite write) {
        Frame frame = write.frame();
        boolean creating = write.change().type() == FrameChangeType.CREATED;
        Set<Long> existingLinks = creating ? Set.of() : linkedFrameIds(frame.frameId());
        LinkDelta links = LinkDelta.between(existingLinks, frame.linkedFrameIds());
        Set<Long> affectedPeers = links.affectedPeers();
        lockFrames(frame, creating, affectedPeers);
        if (!creating && !existingLinks.equals(linkedFrameIds(frame.frameId()))) {
            throw new FrameVersionConflictException(frame.frameId());
        }

        FrameEntity entity = resolveEntity(frame.frameId(), creating);
        FormatDefinitionEntity definition = resolveFormat(frame);
        Map<Long, FrameEntity> peers = affectedPeers.isEmpty()
                ? Map.of()
                : frameRepository.findByFrameIdIn(affectedPeers).stream()
                        .collect(Collectors.toMap(FrameEntity::getFrameId, Function.identity()));

        Instant previousUpdate = entity.getUpdatedAt();
        mapper.apply(frame, entity, definition);
        if (!creating) {
            Instant requestedUpdate = frame.updatedAt();
            if (!peers.isEmpty() && write.change().changedAt().isAfter(requestedUpdate)) {
                requestedUpdate = write.change().changedAt();
            }
            entity.setUpdatedAt(advanceUpdatedAt(previousUpdate, requestedUpdate));
        }
        for (FrameEntity peer : peers.values()) {
            peer.setUpdatedAt(advanceUpdatedAt(peer.getUpdatedAt(), write.change().changedAt()));
        }
        try {
            frameRepository.saveAndFlush(entity);
        } catch (OptimisticLockingFailureException exception) {
            throw new FrameVersionConflictException(
                    frame.frameId(), frame.version(), entity.getVersion());
        }
        applyLinkDelta(entity, peers, links);

        List<FieldChange> changes = new ArrayList<>(write.change().fieldChanges());
        List<FrameChangeEntity> history = new ArrayList<>();
        for (long peerId : affectedPeers) {
            boolean added = links.added().contains(peerId);
            changes.add(linkChange(peerId, added));
            history.add(changeEvent(peers.get(peerId), FrameChangeType.UPDATED, write.change(),
                    List.of(linkChange(frame.frameId(), added))));
        }
        history.addFirst(changeEvent(entity, write.change().type(), write.change(), changes));
        changeRepository.saveAllAndFlush(history);

        return mapper.toDomain(entity, frame.linkedFrameIds());
    }

    private FrameChangeEntity changeEvent(
            FrameEntity entity, FrameChangeType type, FrameChangeDraft draft, List<FieldChange> changes) {
        return new FrameChangeEntity(
                entity,
                entity.getVersion(),
                type,
                draft.source(),
                draft.actor(),
                draft.changedAt(),
                draft.importJobId(),
                mapper.toJson(changes));
    }

    private static Instant advanceUpdatedAt(Instant previous, Instant requested) {
        Instant candidate = requested.truncatedTo(ChronoUnit.MICROS);
        return candidate.isAfter(previous) ? candidate : previous.plus(1, ChronoUnit.MICROS);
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
    public OptionValues findOptionValues() {
        List<ObservedLocation> locations = frameRepository.findDistinctLocationValues().stream()
                .map(location -> new ObservedLocation(location.getRegion(), location.getTown()))
                .toList();
        List<FrameOptions.Format> formats = formatDefinitionRepository.findAllByOrderByFormatCodeAsc().stream()
                .map(format -> new FrameOptions.Format(format.getFormatCode(), format.getSizeGroupCode()))
                .toList();
        return new OptionValues(locations, formats);
    }

    private void lockFrames(Frame frame, boolean creating, Set<Long> affectedPeers) {
        var affectedIds = new TreeSet<>(affectedPeers);
        if (!creating) {
            affectedIds.add(frame.frameId());
        }

        // Lock scalar rows in a consistent order before Hibernate can flush any child inserts.
        for (long id : affectedIds) {
            long version = frameRepository.lockVersionByFrameId(id)
                    .orElseThrow(() -> new FrameNotFoundException(id));
            if (id == frame.frameId() && version != frame.version()) {
                throw new FrameVersionConflictException(id, frame.version(), version);
            }
        }
    }

    private FrameEntity resolveEntity(long frameId, boolean creating) {
        if (creating) {
            if (frameRepository.existsByFrameId(frameId)) {
                throw new FrameAlreadyExistsException(frameId);
            }
            FrameEntity created = new FrameEntity();
            created.setFrameId(frameId);
            return created;
        }

        return frameRepository.findAggregateByFrameId(frameId)
                .orElseThrow(() -> new FrameNotFoundException(frameId));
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

    private Set<Long> linkedFrameIds(long frameId) {
        return Set.copyOf(linkRepository.findPeerBusinessIds(frameId));
    }

    private void applyLinkDelta(FrameEntity frame, Map<Long, FrameEntity> peers, LinkDelta links) {
        if (!links.removed().isEmpty()) {
            linkRepository.deleteAllByIdInBatch(links.removed().stream()
                    .map(id -> new FrameLinkId(frame.getId(), peers.get(id).getId()))
                    .toList());
        }
        if (!links.added().isEmpty()) {
            linkRepository.saveAll(links.added().stream()
                    .map(id -> new FrameLinkEntity(frame.getId(), peers.get(id).getId()))
                    .toList());
        }
    }

    private static FieldChange linkChange(long peerId, boolean added) {
        String value = Long.toString(peerId);
        return new FieldChange("linkedFrameIds." + value, added ? null : value, added ? value : null);
    }

    private record LinkDelta(Set<Long> added, Set<Long> removed) {
        static LinkDelta between(Set<Long> before, Set<Long> after) {
            Set<Long> added = new HashSet<>(after);
            added.removeAll(before);
            Set<Long> removed = new HashSet<>(before);
            removed.removeAll(after);
            return new LinkDelta(added, removed);
        }

        Set<Long> affectedPeers() {
            Set<Long> all = new TreeSet<>(added);
            all.addAll(removed);
            return all;
        }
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
