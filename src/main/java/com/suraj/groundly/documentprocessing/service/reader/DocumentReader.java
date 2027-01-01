package com.suraj.groundly.documentprocessing.service.reader;

import com.suraj.groundly.documentprocessing.enums.DocumentFormat;
import java.io.InputStream;
import java.util.Set;

/** Turns one kind of file into plain text. */
public interface DocumentReader {

    /** The file formats this reader handles. */
    Set<DocumentFormat> formats();

    ReadDocument read(InputStream inputStream, DocumentReadContext context);
}
