package com.companyz.ems.service;

import com.companyz.ems.dao.AuditDao;
import com.companyz.ems.dao.AuditDao.Action;
import com.companyz.ems.dao.UserDao;
import com.companyz.ems.model.Session;
import com.companyz.ems.model.UserAccount;
import com.companyz.ems.security.PasswordHasher;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/** Implementation of {@link AuthService} enforcing PBKDF2 verification, lockout, and audit logging. */
public final class AuthServiceImpl implements AuthService {

    private static final String INVALID_CREDENTIALS_MSG = "Invalid username or password.";
    private static final String ACCOUNT_LOCKED_MSG =
            "Account locked. Try again in " + LOCKOUT_MINUTES + " minutes.";

    private final UserDao userDao;
    private final AuditDao auditDao;
    private final PasswordHasher passwordHasher;
    private final Clock clock;
    private final String dummyHash;

    public AuthServiceImpl(UserDao userDao, AuditDao auditDao, PasswordHasher passwordHasher) {
        this(userDao, auditDao, passwordHasher, Clock.systemDefaultZone());
    }

    public AuthServiceImpl(
            UserDao userDao, AuditDao auditDao, PasswordHasher passwordHasher, Clock clock) {
        this.userDao = Objects.requireNonNull(userDao, "userDao");
        this.auditDao = Objects.requireNonNull(auditDao, "auditDao");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.dummyHash = this.passwordHasher.hash("dummy-password-for-timing".toCharArray());
    }

    @Override
    public Session login(String username, char[] password) {
        try {
            if (username == null || username.isBlank() || password == null || password.length == 0) {
                throw new AuthenticationException(INVALID_CREDENTIALS_MSG);
            }

            String trimmedUsername = username.trim();
            LocalDateTime now = LocalDateTime.now(clock);
            Optional<UserAccount> found = userDao.findByUsername(trimmedUsername);

            if (found.isEmpty()) {
                passwordHasher.verify(password, dummyHash);
                auditDao.record(null, Action.LOGIN_FAILED, "app_users", trimmedUsername, null, "Unknown user");
                throw new AuthenticationException(INVALID_CREDENTIALS_MSG);
            }

            UserAccount account = found.get();

            if (account.isLocked(now)) {
                auditDao.record(
                        account.userId(),
                        Action.LOGIN_FAILED,
                        "app_users",
                        String.valueOf(account.userId()),
                        null,
                        "Account locked");
                throw new AuthenticationException(ACCOUNT_LOCKED_MSG);
            }

            int priorFailures = account.failedAttempts();
            if (account.lockedUntil() != null) {
                userDao.resetFailedAttempts(account.userId());
                priorFailures = 0;
            }

            boolean valid = passwordHasher.verify(password, account.passwordHash());
            if (!valid) {
                int newFailures = priorFailures + 1;
                boolean shouldLock = newFailures >= MAX_FAILED_ATTEMPTS;
                LocalDateTime lockUntil = shouldLock ? now.plusMinutes(LOCKOUT_MINUTES) : null;

                userDao.recordFailedAttempt(account.userId(), lockUntil);
                auditDao.record(
                        account.userId(),
                        Action.LOGIN_FAILED,
                        "app_users",
                        String.valueOf(account.userId()),
                        null,
                        shouldLock ? "Account locked after " + newFailures + " attempts" : "Bad password");

                throw new AuthenticationException(shouldLock ? ACCOUNT_LOCKED_MSG : INVALID_CREDENTIALS_MSG);
            }

            if (priorFailures > 0 || account.lockedUntil() != null) {
                userDao.resetFailedAttempts(account.userId());
            }

            auditDao.record(
                    account.userId(),
                    Action.LOGIN,
                    "app_users",
                    String.valueOf(account.userId()),
                    null,
                    "Successful login");

            return new Session(account.userId(), account.username(), account.role(), account.empId());
        } finally {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
        }
    }
}