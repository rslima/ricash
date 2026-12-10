package com.rslima.ricash.users;

import com.rslima.ricash.ledgers.LedgerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Transactional;

@RequiredArgsConstructor
@Slf4j
public class UserServiceBean implements UserService {

    private final LedgerService ledgerService;
    private final UserRepository userRepository;
    private final IdentityProviderUsers identityProviderUsers;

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
}
