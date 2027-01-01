package com.suraj.groundly.documentprocessing.exception;

import com.suraj.groundly.documentprocessing.platform.error.ApplicationException;

public class CollectionNameTakenException extends ApplicationException {

    public CollectionNameTakenException(String name) {
        super(ErrorCode.COLLECTION_NAME_TAKEN, "You already have a collection named " + name);
    }
}
