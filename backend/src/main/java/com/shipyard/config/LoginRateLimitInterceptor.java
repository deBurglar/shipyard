package com.shipyard.config;

import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import com.shipyard.user.LoginRateLimitExceededException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class LoginRateLimitInterceptor implements HandlerInterceptor {

	private static final String UNKNOWN_CLIENT_ADDRESS = "unknown";

	private final LoginRateLimiter loginRateLimiter;

	public LoginRateLimitInterceptor(LoginRateLimiter loginRateLimiter) {
		this.loginRateLimiter = loginRateLimiter;
	}

	@Override
	public boolean preHandle(
			HttpServletRequest request,
			HttpServletResponse response,
			Object handler) {
		String clientAddress = request.getRemoteAddr();
		if (clientAddress == null || clientAddress.isBlank()) {
			clientAddress = UNKNOWN_CLIENT_ADDRESS;
		}

		if (HttpMethod.POST.matches(request.getMethod())
				&& !loginRateLimiter.tryAcquire(clientAddress)) {
			throw new LoginRateLimitExceededException();
		}
		return true;
	}
}
