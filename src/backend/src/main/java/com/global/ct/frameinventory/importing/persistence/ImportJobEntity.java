package com.global.ct.frameinventory.importing.persistence;

import com.global.ct.frameinventory.importing.ImportJobStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

@Entity
@Table(name = "import_job")
class ImportJobEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(nullable = false, length = 128)
    private String actor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ImportJobStatus status;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "total_rows", nullable = false)
    private int totalRows;

    @Column(name = "created_rows", nullable = false)
    private int createdRows;

    @Column(name = "updated_rows", nullable = false)
    private int updatedRows;

    @Column(name = "unchanged_rows", nullable = false)
    private int unchangedRows;

    @Column(name = "invalid_rows", nullable = false)
    private int invalidRows;

    @Column(name = "warning_count", nullable = false)
    private int warningCount;

    @Column(length = 1000)
    private String summary;

    @jakarta.persistence.Lob
    @Column(nullable = false, columnDefinition = "LONGTEXT")
    private String issues = "[]";

    @Column(name = "issues_truncated", nullable = false)
    private boolean issuesTruncated;

    @Version
    @Column(nullable = false)
    private long version;

    protected ImportJobEntity() {
    }

    ImportJobEntity(String fileName, String actor, ImportJobStatus status, Instant requestedAt) {
        this.fileName = fileName;
        this.actor = actor;
        this.status = status;
        this.requestedAt = requestedAt;
    }

    Long getId() { return id; }
    String getFileName() { return fileName; }
    String getActor() { return actor; }
    ImportJobStatus getStatus() { return status; }
    void setStatus(ImportJobStatus status) { this.status = status; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getStartedAt() { return startedAt; }
    void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    Instant getCompletedAt() { return completedAt; }
    void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
    int getTotalRows() { return totalRows; }
    void setTotalRows(int totalRows) { this.totalRows = totalRows; }
    int getCreatedRows() { return createdRows; }
    void addCreatedRows(int count) { createdRows += count; }
    int getUpdatedRows() { return updatedRows; }
    void addUpdatedRows(int count) { updatedRows += count; }
    int getUnchangedRows() { return unchangedRows; }
    void addUnchangedRows(int count) { unchangedRows += count; }
    int getInvalidRows() { return invalidRows; }
    void setInvalidRows(int invalidRows) { this.invalidRows = invalidRows; }
    int getWarningCount() { return warningCount; }
    void setWarningCount(int warningCount) { this.warningCount = warningCount; }
    String getSummary() { return summary; }
    void setSummary(String summary) { this.summary = summary; }
    String getIssues() { return issues; }
    void setIssues(String issues) { this.issues = issues; }
    boolean isIssuesTruncated() { return issuesTruncated; }
    void setIssuesTruncated(boolean issuesTruncated) { this.issuesTruncated = issuesTruncated; }
    long getVersion() { return version; }
}
