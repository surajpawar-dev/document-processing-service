package com.suraj.groundly.documentprocessing.client.s3;

import java.io.InputStream;

public interface S3DocumentClient {

    InputStream readObject(String bucket, String key);

    /** Removes an object. Removing one that is already gone succeeds. */
    void deleteObject(String bucket, String key);
}
