package com.workmap.common;

import org.apache.catalina.connector.ClientAbortException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApi(ApiException e) {
        return ResponseEntity.status(e.status())
                .body(ApiError.of(e.code(), e.getMessage(), e.details()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<ApiError> handleBadRequest(Exception e) {
        return ResponseEntity.badRequest()
                .body(ApiError.of("BAD_REQUEST", "请求参数格式不正确", null));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(NoResourceFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiError.of("NOT_FOUND", "资源不存在", null));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> handleMethod(HttpRequestMethodNotSupportedException e) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ApiError.of("METHOD_NOT_ALLOWED", "不支持的请求方法", null));
    }

    /**
     * 浏览器关闭标签页/网络中断时，SSE 长连接写入会抛出客户端中止异常。
     * 这是正常生命周期事件，不应写入错误日志，更不应尝试继续写响应
     * （SSE 响应的 Content-Type 为 text/event-stream，写 JSON 会再次失败）。
     */
    @ExceptionHandler({AsyncRequestNotUsableException.class, ClientAbortException.class})
    public void handleClientAbort(Exception e) {
        log.debug("客户端已断开连接，忽略异步响应写入失败: {}", e.getMessage());
    }

    @ExceptionHandler(java.io.IOException.class)
    public void handleIOException(java.io.IOException e, jakarta.servlet.http.HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        boolean sse = "/api/events".equals(request.getRequestURI())
                || (accept != null && accept.contains("text/event-stream"));
        if (sse) {
            log.debug("SSE 客户端已断开，忽略异步响应写入异常: {}", e.getMessage());
        } else {
            log.warn("响应写出时发生 IO 异常（客户端可能已断开）: {}", e.getMessage());
        }
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception e) {
        log.error("未处理的服务端异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiError.of("INTERNAL_ERROR", "服务器内部错误，请稍后重试", null));
    }
}