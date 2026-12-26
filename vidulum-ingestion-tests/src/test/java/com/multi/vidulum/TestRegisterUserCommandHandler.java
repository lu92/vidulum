package com.multi.vidulum;

import com.multi.vidulum.common.UserId;
import com.multi.vidulum.common.auth.AuthenticatableUser;
import com.multi.vidulum.common.auth.RegisterUserCommand;
import com.multi.vidulum.shared.cqrs.commands.CommandHandler;
import com.multi.vidulum.user_financial_profile.app.UserFinancialProfileService;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Registration, for a context that has no user module.
 *
 * <p>The real handler lives in {@code vidulum-app}; this one stores the user in memory and creates the
 * empty financial profile <b>synchronously</b>, because the Kafka {@code UserCreatedEventEmitter} that
 * normally does it is also in the bootstrap.
 *
 * <p>The profile is not optional here. Self-transfer detection asks
 * {@code UserFinancialProfileApi.list()} for the owner's own accounts, and that answer travels on
 * {@code ValidateRows} - so a registered user without a profile would make every row look like a
 * transfer to a stranger, and the validation tests would pass while testing the wrong thing.
 */
@Component
@AllArgsConstructor
public class TestRegisterUserCommandHandler
        implements CommandHandler<RegisterUserCommand, AuthenticatableUser> {

    private final InMemoryAuthenticatableUserRepository users;
    private final UserFinancialProfileService profiles;

    @Override
    public AuthenticatableUser handle(RegisterUserCommand command) {
        InMemoryAuthenticatableUserRepository.TestUser user = users.saveUser(
                command.getUsername(), command.getHashedPassword(), command.getEmail());
        profiles.createEmptyProfile(UserId.of(user.userId()));
        return user;
    }
}
