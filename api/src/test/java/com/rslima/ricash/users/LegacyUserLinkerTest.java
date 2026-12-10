package com.rslima.ricash.users;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LegacyUserLinkerTest {

    @Mock
    private UserRepository userRepository;

    private LegacyUserLinker linker;

    @BeforeEach
    void setUp() {
        linker = new LegacyUserLinker(userRepository);
    }

    @Test
    void tokenWithoutALegacyId_hasNothingToLink() {
        linker.link("auth0|1", null);
        linker.link("auth0|1", " ");

        verifyNoInteractions(userRepository);
    }

    @Test
    void legacyIdEqualToTheSubject_hasNothingToLink() {
        linker.link("alice", "alice");

        verifyNoInteractions(userRepository);
    }

    @Test
    void eachSubjectIsLinkedOncePerProcess() {
        when(userRepository.relink("alice@example.com", "auth0|1")).thenReturn(1);

        linker.link("auth0|1", "alice@example.com");
        linker.link("auth0|1", "alice@example.com");

        verify(userRepository, times(1)).relink("alice@example.com", "auth0|1");
    }

    @Test
    void aSubjectWithNothingToMove_isNotCheckedAgain() {
        // A new user, or one linked by another process: the statement matched nothing.
        when(userRepository.relink("bob@example.com", "auth0|2")).thenReturn(0);

        linker.link("auth0|2", "bob@example.com");
        linker.link("auth0|2", "bob@example.com");

        verify(userRepository, times(1)).relink("bob@example.com", "auth0|2");
    }

    @Test
    void aFailedLink_isRetriedOnTheNextRequest() {
        when(userRepository.relink("carol@example.com", "auth0|3"))
                .thenThrow(new IllegalStateException("database down"))
                .thenReturn(1);

        assertThatThrownBy(() -> linker.link("auth0|3", "carol@example.com"))
                .isInstanceOf(IllegalStateException.class);
        linker.link("auth0|3", "carol@example.com");
        linker.link("auth0|3", "carol@example.com");

        verify(userRepository, times(2)).relink("carol@example.com", "auth0|3");
    }
}
