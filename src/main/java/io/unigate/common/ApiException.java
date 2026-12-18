package io.unigate.common;

import lombok.Getter;

/** 业务异常，携带 HTTP 状态码。 */
@Getter
public class ApiException extends RuntimeException {
    private final int status;
    private final String type;

    public ApiException(int status, String message) {
        this(status, message, null);
    }

    public ApiException(int status, String message, String type) {
        super(message);
        this.status = status;
        this.type = type;
    }

    public static ApiException badRequest(String msg) {
        return new ApiException(400, msg);
    }

    public static ApiException unauthorized(String msg) {
        return new ApiException(401, msg);
    }

    public static ApiException forbidden(String msg) {
        return new ApiException(403, msg);
    }

    public static ApiException notFound(String msg) {
        return new ApiException(404, msg);
    }

    public static ApiException badGateway(String msg) {
        return new ApiException(502, msg);
    }
}
