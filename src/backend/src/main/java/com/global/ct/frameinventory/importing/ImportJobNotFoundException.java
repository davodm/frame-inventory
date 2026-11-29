package com.global.ct.frameinventory.importing;

public final class ImportJobNotFoundException extends RuntimeException {

    public ImportJobNotFoundException(long jobId) {
        super("Import Job not found: " + jobId);
    }
}
