package com.rslima.ricash.users;

import com.rslima.ricash.ledgers.LedgerService;
import com.rslima.ricash.ledgers.exchangerates.ExchangeRateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@RequiredArgsConstructor
@Slf4j
public class UserServiceBean implements UserService {

    private final LedgerService ledgerService;
    private final UserRepository userRepository;
    private final IdentityProviderUsers identityProviderUsers;
    private final ExchangeRateService exchangeRateService;

    @Override
    @Transactional
    public void deleteUser(String userId) {
        final var ledgers = ledgerService.deleteAllOwnedBy(userId);
        userRepository.delete(userId);
        // Last, and deliberately inside the transaction (unlike the provider
        // sweeps, which never hold one open around HTTP calls): if the
        // identity provider fails, the data deletion rolls back and the user
        // can retry, instead of keeping a sign-in with no data or data with no
        // sign-in. The client's timeouts bound how long the rows stay locked.
        identityProviderUsers.delete(userId);
        log.info("Deleted the user's data: {} ledger(s)", ledgers);
    }

    @Override
    @Transactional
    public void linkSignInMethod(String userId, String otherSubject) {
        if (userId.equals(otherSubject)) {
            throw new IllegalArgumentException("That is the sign-in method you are signed in with; "
                    + "choose another one to link.");
        }
        userRepository.createIfAbsent(userId);
        final int ledgers = ledgerService.transferAllOwnedBy(otherSubject, userId);
        final var rates = exchangeRateService.transferManualRates(otherSubject, userId);
        userRepository.delete(otherSubject);
        // Last and inside the transaction, as in deleteUser: if the identity
        // provider refuses or fails, the data stays where it was.
        identityProviderUsers.link(userId, otherSubject);
        log.info("Linked a sign-in method: moved {} ledger(s) and {} manual rate(s), dropped {} duplicate rate(s)",
                ledgers, rates.moved(), rates.dropped());
    }

    @Override
    public List<SignInMethod> signInMethods(String userId) {
        return identityProviderUsers.signInMethods(userId);
    }
}
