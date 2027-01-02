package com.suraj.groundly.documentprocessing.exception;

import com.suraj.groundly.documentprocessing.platform.error.ApplicationException;

/** A call about "my data" that does not carry a person's own sign-in. */
public class SignInRequiredException extends ApplicationException {

    public SignInRequiredException() {
        super(
                ErrorCode.SIGN_IN_REQUIRED,
                "Downloading or deleting your data needs your own sign-in, not a service or"
                        + " signed-out call");
    }
}
