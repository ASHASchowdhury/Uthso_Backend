package com.Digi_Med.Hospital.Management.security;

import com.Digi_Med.Hospital.Management.exception.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Slows password guessing: after N failed logins for one email within the window, that email is refused for the
 * window (429), whether or not the account exists, so the lock itself does not reveal which emails are real.
 * In-memory per application node; with several nodes behind a load balancer each node counts separately.
 */
@Component
public class LoginThrottle {

    private final int maxFailures;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    public LoginThrottle(@Value("${utsho.security.login-max-failures:5}") int maxFailures,
                         @Value("${utsho.security.login-lock:15m}") Duration window,
                         Clock clock) {
        this.maxFailures = maxFailures;
        this.window = window;
        this.clock = clock;
    }

    /** Throws 429 TOO_MANY_ATTEMPTS while the email is locked. */
    public void check(String email) {
        Deque<Instant> q = failures.get(key(email));
        if (q == null) {
            return;
        }
        synchronized (q) {
            prune(q);
            if (q.size() >= maxFailures) {
                long minutes = Math.max(1, Duration.between(clock.instant(), q.peekFirst().plus(window)).toMinutes() + 1);
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                        "Too many failed sign-ins. Try again in " + minutes + " minutes or ask an administrator.");
            }
        }
    }

    public void failed(String email) {
        Deque<Instant> q = failures.computeIfAbsent(key(email), k -> new ArrayDeque<>());
        synchronized (q) {
            prune(q);
            q.addLast(clock.instant());
        }
    }

    public void succeeded(String email) {
        failures.remove(key(email));
    }

    private void prune(Deque<Instant> q) {
        Instant cutoff = clock.instant().minus(window);
        while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) {
            q.pollFirst();
        }
    }

    private static String key(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
