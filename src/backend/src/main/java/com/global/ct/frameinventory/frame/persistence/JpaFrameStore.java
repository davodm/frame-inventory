package com.global.ct.frameinventory.frame.persistence;

import com.global.ct.frameinventory.frame.ChangeDetector;
import com.global.ct.frameinventory.frame.FieldChange;
import com.global.ct.frameinventory.frame.Frame;
import com.global.ct.frameinventory.frame.FrameAlreadyExistsException;
import com.global.ct.frameinventory.frame.FrameChange;
import com.global.ct.frameinventory.frame.FrameChangeDraft;
import com.global.ct.frameinventory.frame.FrameChangeSource;
import com.global.ct.frameinventory.frame.FrameChangeType;
import com.global.ct.frameinventory.frame.FrameEditableState;
import com.global.ct.frameinventory.frame.FrameImportCandidate;
import com.global.ct.frameinventory.frame.FrameImportConflictException;
import com.global.ct.frameinventory.frame.FrameImportGroup;
import com.global.ct.frameinventory.frame.FrameImportOutcome;
import com.global.ct.frameinventory.frame.FrameImportResult;
import com.global.ct.frameinventory.frame.FrameNotFoundException;
import com.global.ct.frameinventory.frame.FrameOptions;
import com.global.ct.frameinventory.frame.FrameSnapshot;
import com.global.ct.frameinventory.frame.FrameStore;
import com.global.ct.frameinventory.frame.FrameVersion;
import com.global.ct.frameinventory.frame.FrameVersionConflictException;
import com.global.ct.frameinventory.frame.FrameWrite;
import com.global.ct.frameinventory.frame.UnknownFormatException;
import com.global.ct.frameinventory.frame.search.SearchOutbox;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Repository
class JpaFrameStore implements FrameStore {

    private static final Logger LOGGER = LoggerFactory.getLogger(JpaFrameStore.class);
    private static final int MAX_BATCH_SIZE = 500;
    private static final String LINK_FIELD = "linkedFrameIds";

    private final FrameJpaRepository frameRepository;
    private final FormatDefinitionJpaRepository formatDefinitionRepository;
    private final FrameChangeJpaRepository changeRepository;
    private final FrameLinkJpaRepository linkRepository;
    private final FramePersistenceMapper mapper;
    private final SearchOutbox searchOutbox;
    private final Clock clock;

    JpaFrameStore(
            FrameJpaRepository frameRepository,
            FormatDefinitionJpaRepository formatDefinitionRepository,
            FrameChangeJpaRepository changeRepository,
            FrameLinkJpaRepository linkRepository,
            FramePersistenceMapper mapper,
            SearchOutbox searchOutbox,
            Clock clock) {
        this.frameRepository = frameRepository;
        this.formatDefinitionRepository = formatDefinitionRepository;
        this.changeRepository = changeRepository;
        this.linkRepository = linkRepository;
        this.mapper = mapper;
        this.searchOutbox = searchOutbox;
        this.clock = clock;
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
        Instant changedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);

        FrameEntity entity = resolveEntity(frame.frameId(), creating);
        FormatDefinitionEntity definition = resolveFormat(frame);
        Map<Long, FrameEntity> peers = affectedPeers.isEmpty()
                ? Map.of()
                : frameRepository.findByFrameIdIn(affectedPeers).stream()
                        .collect(Collectors.toMap(FrameEntity::getFrameId, Function.identity()));

        Instant previousUpdate = entity.getUpdatedAt();
        mapper.apply(frame, entity, definition);
        if (!creating) {
            entity.setUpdatedAt(advanceUpdatedAt(previousUpdate, changedAt));
        }
        for (FrameEntity peer : peers.values()) {
            peer.setUpdatedAt(advanceUpdatedAt(peer.getUpdatedAt(), changedAt));
        }
        try {
            frameRepository.saveAndFlush(entity);
        } catch (OptimisticLockingFailureException exception) {
            throw new FrameVersionConflictException(
                    frame.frameId(), frame.version(), entity.getVersion());
        }
        applyLinkDelta(entity, peers, links);

        List<FieldChange> changes = new ArrayList<>(write.change().fieldChanges());
        changes.addAll(links.fieldChanges());
        List<FrameChangeEntity> history = new ArrayList<>();
        for (long peerId : affectedPeers) {
            history.add(changeEvent(peers.get(peerId), FrameChangeType.UPDATED, write.change(), changedAt,
                    List.of(linkChange(frame.frameId(), links.added().contains(peerId)))));
        }
        history.addFirst(changeEvent(entity, write.change().type(), write.change(), changedAt, changes));
        recordChanges(history);

        return mapper.toDomain(entity, frame.linkedFrameIds());
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public FrameImportResult importGroup(FrameImportGroup group) {
        Map<Long, FrameImportCandidate> candidates = indexImportCandidates(group);
        LockedImportFrames locked = lockAndLoadImportFrames(candidates);
        Map<Long, Set<Long>> finalLinks = reconcileImportLinks(candidates, locked);
        ImportChanges changes = planImportChanges(candidates, locked, finalLinks);

        saveImportFrames(candidates, group.formatCodes(), locked, changes);
        saveImportLinks(locked.entities(), locked.currentLinks(), finalLinks);
        recordImportChanges(group, locked, changes);
        return new FrameImportResult(changes.outcomes());
    }

    private static Map<Long, FrameImportCandidate> indexImportCandidates(FrameImportGroup group) {
        return group.candidates().stream()
                .sorted(java.util.Comparator.comparingLong(FrameImportCandidate::frameId))
                .collect(Collectors.toMap(
                        FrameImportCandidate::frameId,
                        Function.identity(),
                        (first, ignored) -> first,
                        LinkedHashMap::new));
    }

    private LockedImportFrames lockAndLoadImportFrames(Map<Long, FrameImportCandidate> candidates) {
        Set<Long> candidateIds = candidates.keySet();

        // Keep managed frame state out of the persistence context until the rows are locked.
        Map<Long, Set<Long>> beforeLockLinks = new HashMap<>();
        for (var link : linkRepository.findTouchingByBusinessIds(candidateIds)) {
            beforeLockLinks.computeIfAbsent(link.getFrameId(), ignored -> new HashSet<>()).add(link.getPeerId());
        }
        Set<Long> relatedIds = new TreeSet<>(candidateIds);
        candidates.values().stream()
                .flatMap(candidate -> candidate.linkedFrameIds().stream())
                .forEach(relatedIds::add);
        beforeLockLinks.values().forEach(relatedIds::addAll);

        Set<Long> existingRelatedIds = new TreeSet<>(frameRepository.findExistingFrameIds(relatedIds));
        for (long frameId : existingRelatedIds) {
            frameRepository.lockVersionByFrameId(frameId)
                    .orElseThrow(() -> new FrameNotFoundException(frameId));
        }
        Instant changedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);

        List<FrameEntity> existingEntities = frameRepository.findAggregatesByFrameIds(existingRelatedIds);
        Map<Long, FrameEntity> entities = existingEntities.stream()
                .collect(Collectors.toMap(FrameEntity::getFrameId, Function.identity()));
        Map<Long, Set<Long>> currentLinks = linksByBusinessId(existingEntities);
        for (long candidateId : candidateIds) {
            if (!beforeLockLinks.getOrDefault(candidateId, Set.of())
                    .equals(currentLinks.getOrDefault(candidateId, Set.of()))) {
                throw new FrameImportConflictException();
            }
        }
        return new LockedImportFrames(relatedIds, changedAt, existingEntities, entities, currentLinks);
    }

    private static Map<Long, Set<Long>> reconcileImportLinks(
            Map<Long, FrameImportCandidate> candidates, LockedImportFrames locked) {
        for (FrameImportCandidate candidate : candidates.values()) {
            for (long linkedId : candidate.linkedFrameIds()) {
                if (!candidates.containsKey(linkedId) && !locked.entities().containsKey(linkedId)) {
                    throw new FrameNotFoundException(linkedId);
                }
            }
        }

        Map<Long, Set<Long>> finalLinks = mutableLinks(locked.currentLinks(), locked.relatedIds());
        for (FrameImportCandidate candidate : candidates.values()) {
            long frameId = candidate.frameId();
            Set<Long> previous = new HashSet<>(finalLinks.getOrDefault(frameId, Set.of()));
            for (long peerId : previous) {
                finalLinks.computeIfAbsent(peerId, ignored -> new HashSet<>()).remove(frameId);
            }
            Set<Long> desired = new HashSet<>(candidate.linkedFrameIds());
            finalLinks.put(frameId, desired);
            for (long peerId : desired) {
                finalLinks.computeIfAbsent(peerId, ignored -> new HashSet<>()).add(frameId);
            }
        }
        return finalLinks;
    }

    private ImportChanges planImportChanges(
            Map<Long, FrameImportCandidate> candidates, LockedImportFrames locked, Map<Long, Set<Long>> finalLinks) {
        Map<Long, Set<Long>> currentLinks = locked.currentLinks();
        Instant changedAt = locked.changedAt();
        Map<Long, Frame> currentFrames = locked.existingEntities().stream()
                .collect(Collectors.toMap(
                        FrameEntity::getFrameId,
                        entity -> mapper.toDomain(
                                entity, currentLinks.getOrDefault(entity.getFrameId(), Set.of()))));
        Map<Long, Frame> desiredFrames = new HashMap<>();
        Map<Long, List<FieldChange>> changesByFrameId = new HashMap<>();
        Map<Long, FrameImportOutcome> outcomes = new LinkedHashMap<>();
        Set<Long> newlyCreatedIds = new HashSet<>();

        for (FrameImportCandidate candidate : candidates.values()) {
            Frame current = currentFrames.get(candidate.frameId());
            Frame desired = desiredFrame(candidate, current, changedAt,
                    finalLinks.getOrDefault(candidate.frameId(), Set.of()));
            if (current != null && FrameEditableState.same(current, desired)) {
                outcomes.put(candidate.frameId(), FrameImportOutcome.UNCHANGED);
                continue;
            }

            desiredFrames.put(candidate.frameId(), desired);
            FrameSnapshot before = current == null ? FrameSnapshot.empty() : FrameSnapshot.from(current);
            List<FieldChange> changes = new ArrayList<>(ChangeDetector.detect(before, FrameSnapshot.from(desired)));
            changes.addAll(LinkDelta.between(before.linkedFrameIds(), desired.linkedFrameIds()).fieldChanges());
            changesByFrameId.put(candidate.frameId(), changes);
            if (current == null) {
                outcomes.put(candidate.frameId(), FrameImportOutcome.CREATED);
                newlyCreatedIds.add(candidate.frameId());
            } else {
                outcomes.put(candidate.frameId(), FrameImportOutcome.UPDATED);
            }
        }

        for (Frame current : currentFrames.values()) {
            if (candidates.containsKey(current.frameId())) {
                continue;
            }
            Set<Long> desiredLinks = finalLinks.getOrDefault(current.frameId(), current.linkedFrameIds());
            if (!current.linkedFrameIds().equals(desiredLinks)) {
                desiredFrames.put(current.frameId(), copyWithLinksAndTime(current, desiredLinks, changedAt));
                changesByFrameId.put(current.frameId(), LinkDelta.between(current.linkedFrameIds(), desiredLinks)
                        .fieldChanges());
            }
        }
        return new ImportChanges(desiredFrames, changesByFrameId, outcomes, newlyCreatedIds);
    }

    private void saveImportFrames(
            Map<Long, FrameImportCandidate> candidates, Set<String> formatCodes,
            LockedImportFrames locked, ImportChanges changes) {
        Map<Long, FrameEntity> entities = locked.entities();
        Instant changedAt = locked.changedAt();
        Map<Long, Frame> desiredFrames = changes.desiredFrames();
        Map<Long, List<FieldChange>> changesByFrameId = changes.changesByFrameId();
        List<FrameEntity> changedEntities = new ArrayList<>();
        for (long frameId : new TreeSet<>(changesByFrameId.keySet())) {
            Frame desired = desiredFrames.get(frameId);
            FrameEntity entity = entities.get(frameId);
            boolean creating = entity == null;
            if (creating) {
                entity = new FrameEntity();
                entity.setFrameId(frameId);
                entities.put(frameId, entity);
            }
            if (candidates.containsKey(frameId)) {
                FormatDefinitionEntity definition = importFormatReference(desired.format().formatCode(),
                        formatCodes);
                Instant previousUpdate = creating ? null : entity.getUpdatedAt();
                mapper.apply(desired, entity, definition);
                if (!creating) {
                    entity.setUpdatedAt(advanceUpdatedAt(previousUpdate, changedAt));
                }
            } else {
                entity.setUpdatedAt(advanceUpdatedAt(entity.getUpdatedAt(), changedAt));
            }
            changedEntities.add(entity);
        }
        frameRepository.saveAllAndFlush(changedEntities);
    }

    private void saveImportLinks(
            Map<Long, FrameEntity> entities, Map<Long, Set<Long>> currentLinks, Map<Long, Set<Long>> finalLinks) {
        Set<BusinessLinkPair> currentPairs = linkPairs(currentLinks);
        Set<BusinessLinkPair> desiredPairs = linkPairs(finalLinks);
        Set<BusinessLinkPair> removed = new HashSet<>(currentPairs);
        removed.removeAll(desiredPairs);
        Set<BusinessLinkPair> added = new HashSet<>(desiredPairs);
        added.removeAll(currentPairs);
        if (!removed.isEmpty()) {
            linkRepository.deleteAllByIdInBatch(removed.stream()
                    .map(pair -> new FrameLinkId(
                            entities.get(pair.lowerId()).getId(), entities.get(pair.upperId()).getId()))
                    .toList());
        }
        if (!added.isEmpty()) {
            linkRepository.saveAll(added.stream()
                    .map(pair -> new FrameLinkEntity(
                            entities.get(pair.lowerId()).getId(), entities.get(pair.upperId()).getId()))
                    .toList());
            linkRepository.flush();
        }
    }

    private void recordImportChanges(FrameImportGroup group, LockedImportFrames locked, ImportChanges changes) {
        Map<Long, FrameEntity> entities = locked.entities();
        Instant changedAt = locked.changedAt();
        Map<Long, List<FieldChange>> changesByFrameId = changes.changesByFrameId();
        Set<Long> newlyCreatedIds = changes.newlyCreatedIds();
        List<FrameChangeEntity> history = new ArrayList<>();
        for (long frameId : new TreeSet<>(changesByFrameId.keySet())) {
            FrameChangeDraft change = new FrameChangeDraft(
                    newlyCreatedIds.contains(frameId) ? FrameChangeType.CREATED : FrameChangeType.UPDATED,
                    FrameChangeSource.CSV_IMPORT,
                    group.actor(),
                    group.importJobId(),
                    changesByFrameId.get(frameId));
            history.add(changeEvent(
                    entities.get(frameId), change.type(), change, changedAt, change.fieldChanges()));
        }
        recordChanges(history);
    }

    private record LockedImportFrames(
            Set<Long> relatedIds,
            Instant changedAt,
            List<FrameEntity> existingEntities,
            Map<Long, FrameEntity> entities,
            Map<Long, Set<Long>> currentLinks) {
    }

    private record ImportChanges(
            Map<Long, Frame> desiredFrames,
            Map<Long, List<FieldChange>> changesByFrameId,
            Map<Long, FrameImportOutcome> outcomes,
            Set<Long> newlyCreatedIds) {
    }

    private void recordChanges(List<FrameChangeEntity> history) {
        changeRepository.saveAllAndFlush(history);
        searchOutbox.append(history.stream().map(change -> new FrameVersion(
                change.getBusinessFrameId(), change.getFrameVersion())).toList());
    }

    private Map<Long, Set<Long>> linksByBusinessId(List<FrameEntity> entities) {
        Map<Long, Set<Long>> byPk = loadLinks(entities);
        return entities.stream().collect(Collectors.toMap(
                FrameEntity::getFrameId,
                entity -> byPk.getOrDefault(entity.getId(), Set.of())));
    }

    private static Map<Long, Set<Long>> mutableLinks(
            Map<Long, Set<Long>> source, Collection<Long> includedIds) {
        Map<Long, Set<Long>> result = new HashMap<>();
        includedIds.forEach(id -> result.put(id,
                new HashSet<>(source.getOrDefault(id, Set.of()))));
        return result;
    }

    private static Frame desiredFrame(
            FrameImportCandidate candidate, Frame current, Instant changedAt, Set<Long> links) {
        return new Frame(
                candidate.frameId(),
                current == null ? null : current.description(),
                candidate.status(),
                candidate.statusReason(),
                current == null ? candidate.sourceCreatedAt() : current.createdAt(),
                current == null ? candidate.sourceModifiedAt() : changedAt,
                current == null ? 0 : current.version(),
                candidate.location(),
                candidate.format(),
                candidate.commercial(),
                candidate.externalReferences(),
                links);
    }

    private static Frame copyWithLinksAndTime(Frame current, Set<Long> links, Instant changedAt) {
        return new Frame(
                current.frameId(), current.description(), current.status(), current.statusReason(),
                current.createdAt(), changedAt, current.version(), current.location(), current.format(),
                current.commercial(), current.externalReferences(), links);
    }

    private static Set<BusinessLinkPair> linkPairs(Map<Long, Set<Long>> links) {
        Set<BusinessLinkPair> pairs = new HashSet<>();
        links.forEach((frameId, peers) -> peers.forEach(peerId ->
                pairs.add(BusinessLinkPair.of(frameId, peerId))));
        return pairs;
    }

    private record BusinessLinkPair(long lowerId, long upperId) {
        private static BusinessLinkPair of(long first, long second) {
            return first < second
                    ? new BusinessLinkPair(first, second)
                    : new BusinessLinkPair(second, first);
        }
    }

    private FrameChangeEntity changeEvent(
            FrameEntity entity, FrameChangeType type, FrameChangeDraft draft, Instant changedAt,
            List<FieldChange> changes) {
        long businessId = entity.getFrameId();
        long version = entity.getVersion();
        List<String> fields = changes.stream()
                .map(FieldChange::field)
                .map(field -> field.startsWith(LINK_FIELD + ".") ? LINK_FIELD : field)
                .distinct().toList();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                LOGGER.atInfo()
                        .addKeyValue("frameId", businessId)
                        .addKeyValue("version", version)
                        .addKeyValue("changedFields", fields)
                        .log("Frame changed");
            }
        });
        return new FrameChangeEntity(
                entity,
                version,
                type,
                draft.source(),
                draft.actor(),
                changedAt,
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
    public boolean existsByFrameId(long frameId) {
        return frameRepository.existsByFrameId(frameId);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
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
    public Set<String> findFormatCodes() {
        return formatDefinitionRepository.findAllByOrderByFormatCodeAsc().stream()
                .map(FormatDefinitionEntity::getFormatCode)
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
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
    public List<FrameVersion> findVersions() {
        return frameRepository.findVersions();
    }

    @Override
    @Transactional(readOnly = true)
    public List<FrameChange> findHistory(long frameId) {
        return readHistory(frameId, null, null, Pageable.unpaged());
    }

    @Override
    @Transactional(readOnly = true)
    public List<FrameChange> findHistory(long frameId, FrameChangeSource source, HistoryPosition before, int limit) {
        return readHistory(frameId, source, before, PageRequest.of(0, limit));
    }

    private List<FrameChange> readHistory(long frameId, FrameChangeSource source, HistoryPosition before,
            Pageable pageable) {
        Instant beforeTime = before == null ? null : before.changedAt();
        Long beforeId = before == null ? null : before.id();
        return changeRepository.findHistory(frameId, source, beforeTime, beforeId, pageable).stream()
                .map(change -> mapper.toDomain(change, frameId))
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

    private FormatDefinitionEntity importFormatReference(String formatCode, Set<String> formatCodes) {
        if (formatCode == null) {
            return null;
        }
        if (!formatCodes.contains(formatCode)) {
            throw new UnknownFormatException(formatCode);
        }
        return formatDefinitionRepository.getReferenceById(formatCode);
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
        String field = LINK_FIELD + "." + value;
        return new FieldChange(field, ChangeDetector.labelFor(field), added ? null : value, added ? value : null);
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

        List<FieldChange> fieldChanges() {
            List<FieldChange> changes = new ArrayList<>();
            new TreeSet<>(removed).forEach(id -> changes.add(linkChange(id, false)));
            new TreeSet<>(added).forEach(id -> changes.add(linkChange(id, true)));
            return changes;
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
