package com.cachelab.store.common;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * The standard "envelope" every endpoint replies with, the same shape as OrderService.
 * {"responseCode":200,"message":"OK","errorMessage":null,"data":{...},"timestamp":"..."}
 */
@Getter
@Setter
@NoArgsConstructor
public class ApiResponse<T> {

    private int responseCode = 200;
    private String message = "OK";
    private String errorMessage;
    private T data;
    private LocalDateTime timestamp = LocalDateTime.now();

    public ApiResponse(T data) {
        this.data = data;
    }

    public ApiResponse(T data, int responseCode, String message) {
        this.data = data;
        this.responseCode = responseCode;
        this.message = message;
    }

    public ApiResponse(T data, int responseCode, String message, String errorMessage) {
        this(data, responseCode, message);
        this.errorMessage = errorMessage;
    }

    public void setResponseCodeAndMessage(int responseCode, String message) {
        this.responseCode = responseCode;
        this.message = message;
    }
}
