package com.aitravel.backend.me;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 修改昵称：去首尾空白后 1–24 字（与注册规则一致）。
 */
public record UpdateNicknameRequest(
		@NotBlank(message = "昵称不能为空")
		@Size(min = 1, max = 24, message = "昵称需为 1–24 字")
		String nickname) {
}
