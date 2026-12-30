package com.storepilot.common.exception;

import lombok.Getter;

@Getter
public class BizException extends RuntimeException {
    private final int code;
    private final int httpStatus;

    public BizException(int code, int httpStatus, String message) {
        super(message);
        this.code = code;
        this.httpStatus = httpStatus;
    }

    public static BizException badRequest(String message) {
        return new BizException(40000, 400, message);
    }

    public static BizException unauthorized(String message) {
        return new BizException(40100, 401, message);
    }

    public static BizException forbidden(String message) {
        return new BizException(40300, 403, message);
    }

    public static BizException notFound(String message) {
        return new BizException(40400, 404, message);
    }

    public static BizException conflict(String message) {
        return new BizException(40900, 409, message);
    }

    public static BizException business(String message) {
        return new BizException(42200, 422, message);
    }
}
