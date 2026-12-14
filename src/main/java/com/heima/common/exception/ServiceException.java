package com.heima.common.exception;

import lombok.Getter;
import lombok.ToString;

import java.io.Serial;

/**
 * 业务异常异常类
 *
 * @author yuanjianzhong
 * @version 1.0
 */
@Getter
@ToString
public class ServiceException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = -997101946070796354L;

    /**
     * 编码
     */
    private final int code;
    private final String message;

    public ServiceException(String message) {
        super(message);
        this.code = 500;
        this.message = message;
    }

    public ServiceException(String message, Throwable cause) {
        super(message, cause);
        this.code = 500;
        this.message = message;
    }

    public ServiceException(int code, String message) {
        super(message);
        this.code = code;
        this.message = message;
    }

}