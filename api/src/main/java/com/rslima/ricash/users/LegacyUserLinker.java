package com.rslima.ricash.users;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Moves users created before V17, keyed by the token's preferred_username
 * (usually the email), to their token subject on their first request. Their
 * ledgers and manual exchange rates follow through ON UPDATE CASCADE.
 *
 * <p>Each subject is handled once per process: after that the check costs a
 * set lookup. A failed attempt is not remembered, so the next request
 * retries. The rename is one guarded statement, so two processes racing for
 * the same user are safe: the second one matches nothing.
 */
@RequiredArgsConstructor
@Slf4j
public class LegacyUserLinker {

    private final UserRepository userRepository;
    private final Set<String> handledSubjects = ConcurrentHashMap.newKeySet();

    /**
     * @param subject  the token's subject, the user id from now on
     * @param legacyId the token's preferred_username, the id the user may
     *                 still be stored under; null when the token has none
     */
    public void link(String subject, String legacyId) {
        if (legacyId == null || legacyId.isBlank() || legacyId.equals(subject)
                || handledSubjects.contains(subject)) {
            return;
        }
        if (userRepository.relink(legacyId, subject) == 1) {
            // No ids: the MDC already carries the user's pseudonym.
            log.info("Linked a pre-V17 user to their token subject");
        }
        handledSubjects.add(subject);
    }
}
