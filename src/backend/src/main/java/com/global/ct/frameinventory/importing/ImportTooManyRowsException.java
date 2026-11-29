package com.global.ct.frameinventory.importing;

public final class ImportTooManyRowsException extends RuntimeException {

    ImportTooManyRowsException() {
        super("A CSV import can contain at most 10,000 data records.");
    }
}
