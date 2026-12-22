package cloud.cholewa.data.waste.service;

import cloud.cholewa.data.error.InvalidWasteScheduleException;
import cloud.cholewa.home.model.WasteCollectionEntry;
import cloud.cholewa.home.model.WasteFraction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static cloud.cholewa.home.model.WasteFraction.BIO;
import static cloud.cholewa.home.model.WasteFraction.BULKY;
import static cloud.cholewa.home.model.WasteFraction.MIXED;
import static cloud.cholewa.home.model.WasteFraction.SELECTIVE;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WasteScheduleRulesTest {

    private static final LocalDate DAY = LocalDate.of(2027, 1, 11);

    @Test
    void should_accept_a_year_of_days_each_once() {
        assertThatCode(() -> WasteScheduleRules.checkYear(2027, List.of(
            entry(DAY, MIXED, SELECTIVE, BIO),
            entry(LocalDate.of(2027, 4, 24), BULKY),
            entry(LocalDate.of(2027, 12, 31), WasteFraction.values())
        ))).doesNotThrowAnyException();
    }

    @Test
    void should_accept_a_year_without_days() {
        assertThatCode(() -> WasteScheduleRules.checkYear(2027, List.of())).doesNotThrowAnyException();
    }

    @Test
    void should_accept_the_greatest_number_of_days() {
        final List<WasteCollectionEntry> days = IntStream.range(0, WasteScheduleRules.MAX_DAYS_A_YEAR)
            .mapToObj(i -> entry(LocalDate.of(2027, 1, 1).plusDays(i), MIXED))
            .toList();

        assertThatCode(() -> WasteScheduleRules.checkYear(2027, days)).doesNotThrowAnyException();
    }

    @Test
    void should_refuse_more_days_than_a_year_holds() {
        final List<WasteCollectionEntry> days = IntStream.rangeClosed(0, WasteScheduleRules.MAX_DAYS_A_YEAR)
            .mapToObj(i -> entry(LocalDate.of(2027, 1, 1).plusDays(i), MIXED))
            .toList();

        refused(2027, days, "A year holds at most 120 collection days, the schedule has 121");
    }

    @Test
    void should_refuse_a_day_of_another_year() {
        refused(2027, List.of(entry(DAY, MIXED), entry(LocalDate.of(2028, 1, 3), MIXED)), "2028-01-03 is not a day of 2027");
    }

    @Test
    void should_refuse_a_day_listed_twice() {
        refused(2027, List.of(entry(DAY, MIXED), entry(DAY, BIO)), "2027-01-11 is listed twice");
    }

    @Test
    void should_refuse_a_day_without_a_date() {
        refused(2027, List.of(WasteCollectionEntry.builder().fractions(List.of(MIXED)).build()),
            "A collection day of 2027 has no date");
    }

    @Test
    void should_refuse_a_day_that_is_null() {
        final List<WasteCollectionEntry> days = new ArrayList<>();
        days.add(null);

        refused(2027, days, "A collection day of 2027 has no date");
    }

    @Test
    void should_refuse_a_day_without_fractions() {
        refused(2027, List.of(entry(DAY)), "2027-01-11 has no fraction");
        refused(2027, List.of(WasteCollectionEntry.builder().date(DAY).fractions(null).build()), "2027-01-11 has no fraction");
    }

    @Test
    void should_refuse_a_fraction_listed_twice() {
        refused(2027, List.of(entry(DAY, MIXED, BIO, MIXED)), "2027-01-11 lists mixed twice");
    }

    @Test
    void should_refuse_a_fraction_that_is_null() {
        refused(2027, List.of(WasteCollectionEntry.builder().date(DAY).fractions(Arrays.asList(MIXED, null)).build()),
            "2027-01-11 has a fraction that is null");
    }

    @ParameterizedTest
    @ValueSource(ints = {1999, 2100, 0, -1})
    void should_refuse_a_year_outside_the_schedule(final int year) {
        assertThatThrownBy(() -> WasteScheduleRules.checkYear(year, List.of()))
            .isInstanceOf(InvalidWasteScheduleException.class)
            .hasMessage("The schedule covers the years 2000 to 2099: " + year);
    }

    @Test
    void should_check_one_day_as_a_day_of_a_year() {
        final List<WasteFraction> mixed = List.of(MIXED);
        final List<WasteFraction> none = List.of();
        final LocalDate outside = LocalDate.of(2100, Month.JANUARY, 4);

        assertThatCode(() -> WasteScheduleRules.checkDay(DAY, mixed)).doesNotThrowAnyException();
        assertThatThrownBy(() -> WasteScheduleRules.checkDay(DAY, none))
            .isInstanceOf(InvalidWasteScheduleException.class)
            .hasMessage("2027-01-11 has no fraction");
        assertThatThrownBy(() -> WasteScheduleRules.checkDay(outside, mixed))
            .isInstanceOf(InvalidWasteScheduleException.class)
            .hasMessage("The schedule covers the years 2000 to 2099: 2100");
    }

    private static void refused(final int year, final List<WasteCollectionEntry> days, final String reason) {
        assertThatThrownBy(() -> WasteScheduleRules.checkYear(year, days))
            .isInstanceOf(InvalidWasteScheduleException.class)
            .hasMessage(reason);
    }

    private static WasteCollectionEntry entry(final LocalDate date, final WasteFraction... fractions) {
        return WasteCollectionEntry.builder().date(date).fractions(List.of(fractions)).build();
    }
}
