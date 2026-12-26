package com.multi.vidulum;

import com.multi.vidulum.common.auth.AuthenticatableUser;
import com.multi.vidulum.common.auth.AuthenticatableUserRepository;
import com.multi.vidulum.security.Role;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The users of this module's tests, in memory.
 *
 * <p>{@code DomainUserRepository} lives in {@code vidulum-app}, which no test module depends on - the
 * auth controller is in shared-kernel but the user storage is in the bootstrap. So every cross-module
 * test module carries its own: {@code vidulum-cashflow-tests} and {@code vidulum-wealth-tests} already
 * do, and this is the third. Copied rather than shared, because a test-jar dependency between two test
 * modules would be a stranger coupling than forty lines repeated.
 *
 * <p>The ids it mints look like production's - {@code U00000001} - because a cash flow's owner travels
 * on the saga's instructions and ends up in assertions.
 */
@Repository
public class InMemoryAuthenticatableUserRepository implements AuthenticatableUserRepository {

    private final Map<String, TestUser> usersByUsername = new ConcurrentHashMap<>();
    private final Map<String, TestUser> usersByEmail = new ConcurrentHashMap<>();
    private final AtomicInteger idCounter = new AtomicInteger(1);

    public TestUser saveUser(String username, String password, String email) {
        String userId = "U" + String.format("%08d", idCounter.getAndIncrement());
        TestUser user = new TestUser(userId, username, password, email);
        usersByUsername.put(username, user);
        usersByEmail.put(email, user);
        return user;
    }

    @Override
    public Optional<TestUser> findByUsername(String username) {
        return Optional.ofNullable(usersByUsername.get(username));
    }

    @Override
    public boolean existsByEmail(String email) {
        return usersByEmail.containsKey(email);
    }

    public record TestUser(
            String userId,
            String username,
            String password,
            String email
    ) implements AuthenticatableUser {

        @Override
        public String getAuthUserId() {
            return userId;
        }

        @Override
        public String getUsername() {
            return username;
        }

        @Override
        public String getPassword() {
            return password;
        }

        @Override
        public String getEmail() {
            return email;
        }

        @Override
        public Collection<? extends GrantedAuthority> getAuthorities() {
            return Role.USER.getAuthorities();
        }
    }
}
