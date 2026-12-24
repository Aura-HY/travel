package com.aitravel.backend.travel;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** 地图参数只需数 KB，先限制 JSON 大小，避免解析超大请求。 */
@Component
public class MapRequestSizeFilter extends OncePerRequestFilter {
	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if ("POST".equals(request.getMethod()) && "/api/travel/map".equals(request.getRequestURI())) {
			long length = request.getContentLengthLong();
			if (length < 0 || length > 32 * 1024) { response.setStatus(413); return; }
		}
		chain.doFilter(request, response);
	}
}
