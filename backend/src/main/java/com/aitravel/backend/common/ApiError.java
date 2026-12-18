package com.aitravel.backend.common;

/**
 * 统一错误响应：业务接口返回稳定的 code 与中文 message，前端据此提示。
 */
public record ApiError(String code, String message) {

	public static ApiError of(String code, String message) {
		return new ApiError(code, message);
	}
}
