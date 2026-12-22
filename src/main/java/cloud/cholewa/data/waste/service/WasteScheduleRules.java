package cloud.cholewa.data.waste.service;

import cloud.cholewa.data.error.InvalidWasteScheduleException;
import cloud.cholewa.home.model.WasteCollectionEntry;
import cloud.cholewa.home.model.WasteFraction;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

//What a schedule written to this service must be (HAS-624), checked before any query runs. The bodies are not @Valid:
//a refusal is 400 INVALID_WASTE_SCHEDULE with the reason in details, which the dashboard words - Bean Validation would
//answer the name of a field without a code. The schema repeats what one row can say (V28)
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class WasteScheduleRules {

    //the leaflet of 2027 has 24 days; a year of collections every week of every fraction stays well below
    static final int MAX_DAYS_A_YEAR = 120;

    //the years the API answers for, the bound of the calendar of the house
    static final int FIRST_YEAR = 2000;
    static final int LAST_YEAR = 2099;

    //a whole year: every day in it, each once, none more than MAX_DAYS_A_YEAR
    static void checkYear(final int year, final List<WasteCollectionEntry> days) {
        checkYear(year);
        if (days.size() > MAX_DAYS_A_YEAR) {
            throw new InvalidWasteScheduleException(
                "A year holds at most " + MAX_DAYS_A_YEAR + " collection days, the schedule has " + days.size());
        }
        final Set<LocalDate> seen = new HashSet<>();
        for (final WasteCollectionEntry day : days) {
            //the model says the date is required, but nothing validates the body: JSON can leave it out
            if (day == null) {
                throw noDate(year);
            }
            final LocalDate date = Optional.ofNullable(day.getDate()).orElseThrow(() -> noDate(year));
            if (date.getYear() != year) {
                throw new InvalidWasteScheduleException(date + " is not a day of " + year);
            }
            if (!seen.add(date)) {
                throw new InvalidWasteScheduleException(date + " is listed twice");
            }
            checkFractions(date, day.getFractions());
        }
    }

    private static InvalidWasteScheduleException noDate(final int year) {
        return new InvalidWasteScheduleException("A collection day of " + year + " has no date");
    }

    //one day: within the years of the API, with its fractions
    static void checkDay(final LocalDate date, final List<WasteFraction> fractions) {
        checkYear(date.getYear());
        checkFractions(date, fractions);
    }

    static void checkYear(final int year) {
        if (year < FIRST_YEAR || year > LAST_YEAR) {
            throw new InvalidWasteScheduleException(
                "The schedule covers the years " + FIRST_YEAR + " to " + LAST_YEAR + ": " + year);
        }
    }

    //at least one fraction, none twice - six at most, as many as there are
    private static void checkFractions(final LocalDate date, final List<WasteFraction> fractions) {
        if (fractions == null || fractions.isEmpty()) {
            throw new InvalidWasteScheduleException(date + " has no fraction");
        }
        if (fractions.stream().anyMatch(Objects::isNull)) {
            throw new InvalidWasteScheduleException(date + " has a fraction that is null");
        }
        final Set<WasteFraction> seen = new HashSet<>();
        for (final WasteFraction fraction : fractions) {
            if (!seen.add(fraction)) {
                throw new InvalidWasteScheduleException(date + " lists " + fraction + " twice");
            }
        }
    }
}
