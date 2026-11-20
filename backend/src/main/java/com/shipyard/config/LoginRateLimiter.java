package com.shipyard.config;

import java.time.Clock;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class LoginRateLimiter {

	private final int maxAttempts;
	private final long windowMillis;
	private final Clock clock;
	private final Map<String, AttemptWindow> windows = new HashMap<>();
	private long lastCleanupMillis;

	@Autowired
	public LoginRateLimiter(
			@Value("${app.auth.login-rate-limit.max-attempts:10}") int maxAttempts,
			@Value("${app.auth.login-rate-limit.window-seconds:60}") long windowSeconds) {
		this(maxAttempts, windowSeconds, Clock.systemUTC());
	}

	LoginRateLimiter(int maxAttempts, long windowSeconds, Clock clock) {
		if (maxAttempts < 1) {
			throw new IllegalArgumentException("Login rate limit must allow at least one attempt.");
		}
		if (windowSeconds < 1) {
			throw new IllegalArgumentException("Login rate-limit window must be at least one second.");
		}

		this.maxAttempts = maxAttempts;
		try {
			this.windowMillis = Math.multiplyExact(windowSeconds, 1_000L);
		} catch (ArithmeticException exception) {
			throw new IllegalArgumentException("Login rate-limit window is too large.", exception);
		}
		this.clock = Objects.requireNonNull(clock);
	}

	public synchronized boolean tryAcquire(String clientAddress) {
		if (clientAddress == null || clientAddress.isBlank()) {
			throw new IllegalArgumentException("Client address must not be blank.");
		}

		long now = clock.millis();
		if (now - lastCleanupMillis >= windowMillis) {
			removeExpiredWindows(now);
			lastCleanupMillis = now;
		}

		AttemptWindow window = windows.get(clientAddress);
		if (window == null || now - window.startedAtMillis >= windowMillis) {
			window = new AttemptWindow(now);
			windows.put(clientAddress, window);
		}

		if (window.attempts >= maxAttempts) {
			return false;
		}

		window.attempts++;
		return true;
	}

	private void removeExpiredWindows(long now) {
		Iterator<AttemptWindow> iterator = windows.values().iterator();
		while (iterator.hasNext()) {
			if (now - iterator.next().startedAtMillis >= windowMillis) {
				iterator.remove();
			}
		}
	}

	private static final class AttemptWindow {
		private final long startedAtMillis;
		private int attempts;

		private AttemptWindow(long startedAtMillis) {
			this.startedAtMillis = startedAtMillis;
		}
	}
}
