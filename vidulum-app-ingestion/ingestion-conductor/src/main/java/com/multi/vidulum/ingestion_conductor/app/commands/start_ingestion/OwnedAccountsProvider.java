package com.multi.vidulum.ingestion_conductor.app.commands.start_ingestion;

import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.user_financial_profile.api.OwnedAccountJson;
import com.multi.vidulum.user_financial_profile.api.UserFinancialProfileApi;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * The owner's own accounts, asked for once per upload.
 *
 * <p><b>Here rather than in the worker that needs them, and the reason is the contract's shape.</b>
 * {@code UserFinancialProfileApi.list()} takes no owner: it answers for whoever is holding the JWT. The
 * start of an ingestion is the one moment in the whole flow where somebody is - a Kafka listener holds
 * no security context, so asking there would answer for nobody, or for whatever the thread last
 * carried. The answer rides in {@code ValidateRowsCommand} instead.
 *
 * <p>The {@code owner} argument is therefore not used to query - it cannot be - but it is kept in the
 * signature deliberately: the day that contract gains a method taking a {@code UserId}, this is the one
 * place that changes, and the call sites already pass what it will need.
 *
 * <p>An interface, so a test can say what the owner's accounts are without raising an HTTP client.
 */
@FunctionalInterface
public interface OwnedAccountsProvider {

    OwnedAccounts of(UserId owner);

    /**
     * What the application wires.
     *
     * <p>An {@link ObjectProvider} because the profile module may not be on the classpath.
     * Self-transfer detection then finds nothing, which <b>under-detects rather than mis-detects</b>:
     * a transfer between the owner's own accounts is counted as spending, which is visibly wrong on a
     * screen rather than quietly wrong in a total.
     */
    @Slf4j
    @Component
    @RequiredArgsConstructor
    class FromUserFinancialProfile implements OwnedAccountsProvider {

        private final ObjectProvider<UserFinancialProfileApi> profile;

        @Override
        public OwnedAccounts of(UserId owner) {
            UserFinancialProfileApi api = profile.getIfAvailable();
            if (api == null) {
                log.debug("no user financial profile on the classpath - self-transfers will not be "
                        + "detected for {}", owner.getId());
                return OwnedAccounts.none();
            }
            return OwnedAccounts.of(
                    api.list().accounts().stream().map(OwnedAccountJson::iban).toList());
        }
    }
}
