package com.suraj.groundly.documentprocessing.service.cleaner;

import com.suraj.groundly.documentprocessing.service.reader.ReadDocument;

public interface TextCleaner {

    CleanedDocument clean(ReadDocument document);
}
