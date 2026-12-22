package cloud.cholewa.data.waste.service;

import cloud.cholewa.data.error.InvalidWasteScheduleException;
import cloud.cholewa.data.error.WasteCollectionNotFoundException;
import cloud.cholewa.data.waste.mapper.WasteCollectionMapperImpl;
import cloud.cholewa.data.waste.model.WasteCollectionEntity;
import cloud.cholewa.data.waste.repository.WasteCollectionRepository;
import cloud.cholewa.home.model.WasteCollection;
import cloud.cholewa.home.model.WasteCollectionEntry;
import cloud.cholewa.home.model.WasteFraction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ServerWebInputException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static cloud.cholewa.home.model.WasteFraction.BIO;
import static cloud.cholewa.home.model.WasteFraction.MIXED;
import static cloud.cholewa.home.model.WasteFraction.SELECTIVE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WasteCollectionServiceTest {

    private static final ZoneId HOUSE = ZoneId.of("Europe/Warsaw");
    private static final LocalDate DAY = LocalDate.of(2027, 1, 11);

    @Mock
    private WasteCollectionRepository repository;

    private WasteCollectionService sut;

    //23:30 of New Year's Eve in the house is 22:30 UTC of the same day: the house is in 2027 an hour before the pod
    @BeforeEach
    void setUp() {
        final Clock newYearsNight = Clock.fixed(Instant.parse("2026-12-31T23:30:00Z"), HOUSE);
        sut = new WasteCollectionService(repository, new WasteCollectionMapperImpl(), newYearsNight);
    }

    @Test
    void should_read_the_current_year_of_the_house_when_no_bound_is_given() {
        when(repository.findAllBetween(LocalDate.of(2027, 1, 1), LocalDate.of(2028, 1, 1)))
            .thenReturn(Flux.just(entity(DAY, MIXED, SELECTIVE, BIO)));

        sut.collections(null, null).as(StepVerifier::create)
            .assertNext(days -> assertThat(days).containsExactly(
                WasteCollection.builder().date(DAY).fractions(List.of(MIXED, SELECTIVE, BIO)).build()))
            .verifyComplete();
    }

    //a start alone reads to the end of its year, an end alone from the start of the current one
    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
        "2027-06-01, -,          2027-06-01, 2028-01-01",
        "2026-12-30, -,          2026-12-30, 2027-01-01",
        "-,          2027-01-15, 2027-01-01, 2027-01-15",
        "2026-12-22, 2027-01-05, 2026-12-22, 2027-01-05"
    })
    void should_fill_a_bound_left_out(
        final LocalDate from, final LocalDate to, final LocalDate expectedFrom, final LocalDate expectedTo
    ) {
        when(repository.findAllBetween(expectedFrom, expectedTo)).thenReturn(Flux.empty());

        sut.collections(from, to).as(StepVerifier::create)
            .assertNext(days -> assertThat(days).isEmpty())
            .verifyComplete();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
        "2027-01-11, 2027-01-11",
        "2027-02-01, 2027-01-11",
        "-,          2026-12-31",
        "1999-12-31, 2000-01-05",
        "2099-12-01, 2100-01-02",
        "+999999999-12-31, -"
    })
    void should_refuse_a_range_it_cannot_serve_before_any_query(final String from, final String to) {
        sut.collections(from == null ? null : LocalDate.parse(from), to == null ? null : LocalDate.parse(to))
            .as(StepVerifier::create)
            .verifyError(ServerWebInputException.class);

        verifyNoInteractions(repository);
    }

    //the time of the house is the one stored
    @Test
    void should_replace_a_year_with_its_days() {
        when(repository.replaceBetween(any(), any(), any(), any())).thenReturn(Mono.empty());

        sut.replaceYear(2027, List.of(entry(DAY, MIXED, BIO))).as(StepVerifier::create).verifyComplete();

        @SuppressWarnings("unchecked")
        final ArgumentCaptor<List<WasteCollectionEntity>> days = ArgumentCaptor.forClass(List.class);
        verify(repository).replaceBetween(
            eq(LocalDate.of(2027, 1, 1)), eq(LocalDate.of(2028, 1, 1)), days.capture(),
            eq(LocalDateTime.of(2027, 1, 1, 0, 30)));
        assertThat(days.getValue()).containsExactly(entity(DAY, MIXED, BIO));
    }

    @Test
    void should_write_nothing_of_a_refused_year() {
        sut.replaceYear(2027, List.of(entry(DAY, MIXED), entry(DAY, BIO))).as(StepVerifier::create)
            .verifyErrorMessage("2027-01-11 is listed twice");

        verifyNoInteractions(repository);
    }

    @Test
    void should_set_a_day_and_answer_it_as_it_is_stored() {
        when(repository.set(DAY, List.of(MIXED), LocalDateTime.of(2027, 1, 1, 0, 30))).thenReturn(Mono.empty());
        when(repository.findByDate(DAY)).thenReturn(Mono.just(entity(DAY, MIXED)));

        sut.setDay(DAY, List.of(MIXED)).as(StepVerifier::create)
            .assertNext(day -> assertThat(day)
                .isEqualTo(WasteCollection.builder().date(DAY).fractions(List.of(MIXED)).build()))
            .verifyComplete();
    }

    @Test
    void should_write_nothing_of_a_refused_day() {
        sut.setDay(DAY, List.of(MIXED, MIXED)).as(StepVerifier::create)
            .verifyError(InvalidWasteScheduleException.class);

        verifyNoInteractions(repository);
    }

    @Test
    void should_remove_a_stored_day() {
        when(repository.deleteByDate(DAY)).thenReturn(Mono.just(1L));

        sut.removeDay(DAY).as(StepVerifier::create).verifyComplete();
    }

    @Test
    void should_answer_a_day_that_is_not_stored_as_not_found() {
        when(repository.deleteByDate(DAY)).thenReturn(Mono.just(0L));

        sut.removeDay(DAY).as(StepVerifier::create)
            .verifyErrorSatisfies(error -> assertThat(error)
                .isInstanceOf(WasteCollectionNotFoundException.class)
                .hasMessage("No waste collection is stored for: 2027-01-11"));
    }

    private static WasteCollectionEntity entity(final LocalDate date, final WasteFraction... fractions) {
        return WasteCollectionEntity.builder().date(date).fractions(List.of(fractions)).build();
    }

    private static WasteCollectionEntry entry(final LocalDate date, final WasteFraction... fractions) {
        return WasteCollectionEntry.builder().date(date).fractions(List.of(fractions)).build();
    }
}
