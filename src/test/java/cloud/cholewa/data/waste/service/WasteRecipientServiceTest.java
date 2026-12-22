package cloud.cholewa.data.waste.service;

import cloud.cholewa.data.error.InvalidWasteRecipientsException;
import cloud.cholewa.data.waste.repository.WasteRecipientRepository;
import cloud.cholewa.data.waste.repository.WasteRecipientRepository.NamedMember;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WasteRecipientServiceTest {

    @Mock
    private WasteRecipientRepository repository;

    private WasteRecipientService sut;

    @BeforeEach
    void setUp() {
        sut = new WasteRecipientService(
            repository, Clock.fixed(Instant.parse("2026-12-22T18:00:00Z"), ZoneId.of("Europe/Warsaw")));
    }

    @Test
    void should_answer_the_recipients() {
        when(repository.findNames()).thenReturn(Flux.just("Anna", "Jan"));

        sut.recipients().as(StepVerifier::create)
            .assertNext(names -> assertThat(names).containsExactly("Anna", "Jan"))
            .verifyComplete();
    }

    //the time of the house is the one stored, the list as stored is the answer
    @Test
    void should_replace_the_list_checked_against_the_registry() {
        when(repository.lookUp(List.of("anna", "Jan"))).thenReturn(Flux.just(
            new NamedMember("anna", "Anna", true), new NamedMember("Jan", "Jan", true)));
        when(repository.replace(List.of("anna", "Jan"), LocalDateTime.of(2026, 12, 22, 19, 0))).thenReturn(Mono.empty());
        when(repository.findNames()).thenReturn(Flux.just("Anna", "Jan"));

        sut.replace(List.of("anna", "Jan")).as(StepVerifier::create)
            .assertNext(names -> assertThat(names).containsExactly("Anna", "Jan"))
            .verifyComplete();
    }

    @Test
    void should_write_nothing_of_a_list_the_registry_refuses() {
        when(repository.lookUp(List.of("Piotr"))).thenReturn(Flux.just(new NamedMember("Piotr", null, false)));

        sut.replace(List.of("Piotr")).as(StepVerifier::create)
            .verifyErrorMessage("No household member named [Piotr]");

        verify(repository, never()).replace(any(), any());
    }

    //a body refused as it stands asks the registry nothing
    @Test
    void should_ask_nothing_of_a_list_refused_as_it_stands() {
        final List<String> withNull = new ArrayList<>(Collections.singletonList(null));

        sut.replace(withNull).as(StepVerifier::create).verifyError(InvalidWasteRecipientsException.class);

        verifyNoInteractions(repository);
    }
}
