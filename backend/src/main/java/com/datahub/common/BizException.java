package com.datahub.common;

public class BizException extends RuntimeException {
    private final String code;
    private final Object detail;

    public BizException(String code, String message) {
        this(code, message, null);
    }

    public BizException(String code, String message, Object detail) {
        super(message);
        this.code = code;
        this.detail = detail;
    }

    public static BizException badRequest(String message) {
        return new BizException(ErrorCode.BAD_REQUEST, message);
    }

    public static BizException badRequest(String message, Object detail) {
        return new BizException(ErrorCode.BAD_REQUEST, message, detail);
    }

    public static BizException notFound(String message) {
        return new BizException(ErrorCode.NOT_FOUND, message);
    }

    public static BizException conflict(String message) {
        return new BizException(ErrorCode.CONFLICT, message);
    }

    public static BizException forbidden(String message) {
        return new BizException(ErrorCode.FORBIDDEN, message);
    }

    public String getCode() {
        return code;
    }

    public Object getDetail() {
        return detail;
    }
}