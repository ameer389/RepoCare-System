package com.repocare.app.core.network;

public class ApiResult<T> {
    private boolean success;
    private T data;
    private String error;

    public ApiResult() {
    }

    private ApiResult(boolean success, T data, String error) {
        this.success = success;
        this.data = data;
        this.error = error;
    }

    public static <T> ApiResult<T> success(T data) {
        return new ApiResult<>(true, data, null);
    }

    public static <T> ApiResult<T> error(String message) {
        return new ApiResult<>(false, null, message);
    }

    public T getData() {
        return data;
    }

    public String getError() {
        return error;
    }

    public boolean isSuccess() {
        return success;
    }
}
