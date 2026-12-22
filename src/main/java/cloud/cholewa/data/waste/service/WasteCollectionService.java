package cloud.cholewa.data.waste.service;

import cloud.cholewa.data.error.HouseholdMemberNotFoundException;
import cloud.cholewa.data.error.WasteCollectionNotFoundException;
import cloud.cholewa.data.household.model.HouseholdMemberEntity;
import cloud.cholewa.data.household.repository.HouseholdMemberRepository;
import cloud.cholewa.data.waste.mapper.WasteCollectionMapper;
import cloud.cholewa.data.waste.model.WasteCollectionEntity;
import cloud.cholewa.data.waste.model.WasteReminder;
import cloud.cholewa.data.waste.repository.WasteCollectionRepository;
import cloud.cholewa.home.model.WasteCollection;
import cloud.cholewa.home.model.WasteCollectionEntry;
import cloud.cholewa.home.model.WasteFraction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ServerWebInputException;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.util.List;

//The waste collection schedule of the house (HAS-624, epic HAS-622): dated collection days of the leaflet of the
//collection company, written a year at a time and corrected a day at a time. Read by notification-service, which
//reminds the household, and by the dashboard. HAS-625 adds the marks of a day: who confirmed the bins are out, and
//which reminder went - each set once, in the local time of the house
@Slf4j
@Service
@RequiredArgsConstructor
public class WasteCollectionService {

    //the first day the API does not answer for
    private static final LocalDate END_OF_SCHEDULE = LocalDate.of(WasteScheduleRules.LAST_YEAR + 1, Month.JANUARY, 1);
    private static final LocalDate START_OF_SCHEDULE = LocalDate.of(WasteScheduleRules.FIRST_YEAR, Month.JANUARY, 1);

    private final WasteCollectionRepository repository;
    private final WasteCollectionMapper mapper;
    private final HouseholdMemberRepository householdMemberRepository;
    private final Clock clock;

    //The days of a range, the start included and the end not, in the order of the calendar. A bound left out is the
    //current year of the house: the start its first day, the end the first day of the year after the start. The
    //range is checked first - a refused one runs no query; "now" is read when the read is subscribed to
    public Mono<List<WasteCollection>> collections(final LocalDate from, final LocalDate to) {
        return Mono.fromSupplier(() -> range(from, to))
            .flatMap(this::collectionsOf);
    }

    //The year becomes the days given: a day the body leaves out is removed, a day stored already keeps its marks.
    //Checked whole before the one statement that writes it
    public Mono<Void> replaceYear(final int year, final List<WasteCollectionEntry> days) {
        return Mono.fromRunnable(() -> WasteScheduleRules.checkYear(year, days))
            .then(Mono.defer(() -> writeYear(year, days)))
            .doOnSuccess(done -> log.info("Waste collection schedule of {} replaced: {} days", year, days.size()));
    }

    //Creates or replaces one day; a day stored already keeps its marks. The day as it is stored now
    public Mono<WasteCollection> setDay(final LocalDate date, final List<WasteFraction> fractions) {
        return Mono.fromRunnable(() -> WasteScheduleRules.checkDay(date, fractions))
            .then(Mono.defer(() -> repository.set(date, fractions, now())))
            .then(Mono.defer(() -> repository.findByDate(date)))
            .map(mapper::toWasteCollection)
            .doOnNext(day -> log.info("Waste collection set: {} {}", date, fractions));
    }

    public Mono<Void> removeDay(final LocalDate date) {
        return repository.deleteByDate(date)
            .filter(removed -> removed > 0)
            .switchIfEmpty(Mono.error(() -> WasteCollectionNotFoundException.forDate(date)))
            .doOnNext(removed -> log.info("Waste collection removed: {}", date))
            .then();
    }

    //The bins of the day are out, said by a member (HAS-625). The member must exist - a trace of who pressed, stored as
    //the registry spells the name - and is never judged by role, permission or being switched on. The first
    //confirmation stays, who and when, so a second press is no error
    public Mono<Void> putOut(final LocalDate date, final String member) {
        return householdMemberRepository.findByNameIgnoreCase(member)
            .switchIfEmpty(Mono.error(() -> HouseholdMemberNotFoundException.forName(member)))
            .flatMap(found -> markPutOut(date, found));
    }

    //the undo of a confirmation pressed by mistake - done also when nothing was confirmed
    public Mono<Void> undoPutOut(final LocalDate date) {
        return found(date, repository.clearPutOut(date))
            .doOnNext(changed -> log.info("Waste collection {}: put-out confirmation cleared", date))
            .then();
    }

    //notification-service sent that reminder of the day: the mark is set once and keeps its first time
    public Mono<Void> reminded(final LocalDate date, final WasteReminder reminder) {
        return found(date, Mono.defer(() -> repository.markReminded(date, reminder, now())))
            .doOnNext(changed -> log.info("Waste collection {}: {} reminder marked", date, reminder.getValue()))
            .then();
    }

    private Mono<Void> markPutOut(final LocalDate date, final HouseholdMemberEntity member) {
        return found(date, Mono.defer(() -> repository.markPutOut(date, now(), member.getName())))
            .doOnNext(changed -> log.info(
                "Waste collection {}: put out pressed by [{}] (a confirmation stored before stays)", date, member.getName()))
            .then();
    }

    //a mark found no row: the day is not stored
    private static Mono<Long> found(final LocalDate date, final Mono<Long> changed) {
        return changed
            .filter(rows -> rows > 0)
            .switchIfEmpty(Mono.error(() -> WasteCollectionNotFoundException.forDate(date)));
    }

    private Mono<List<WasteCollection>> collectionsOf(final Range range) {
        return repository.findAllBetween(range.from(), range.to())
            .map(mapper::toWasteCollection)
            .collectList()
            .doOnSubscribe(subscription -> log.info(
                "Querying for the waste collections from: {} to: {}", range.from(), range.to()));
    }

    private Mono<Void> writeYear(final int year, final List<WasteCollectionEntry> days) {
        final List<WasteCollectionEntity> entities = days.stream().map(WasteCollectionService::entity).toList();
        return repository.replaceBetween(
            LocalDate.of(year, Month.JANUARY, 1), LocalDate.of(year + 1, Month.JANUARY, 1), entities, now());
    }

    private static WasteCollectionEntity entity(final WasteCollectionEntry day) {
        return WasteCollectionEntity.builder().date(day.getDate()).fractions(day.getFractions()).build();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    //A bad request, answered like a parameter of the wrong type - 400 without a code, the way the calendar answers
    //a range it cannot serve
    private Range range(final LocalDate from, final LocalDate to) {
        final LocalDate start = from != null ? from : LocalDate.now(clock).withDayOfYear(1);
        //before anything is added to a date: a year of nine digits is a date too
        checkWithinSchedule(start);
        final LocalDate end = to != null ? to : start.withDayOfYear(1).plusYears(1);
        checkWithinSchedule(end.minusDays(1));
        if (!start.isBefore(end)) {
            throw new ServerWebInputException(
                "The range has to start before it ends: from [" + start + "] to [" + end + "]");
        }
        return new Range(start, end);
    }

    private static void checkWithinSchedule(final LocalDate date) {
        if (date.isBefore(START_OF_SCHEDULE) || !date.isBefore(END_OF_SCHEDULE)) {
            throw new ServerWebInputException("The schedule covers the years " + WasteScheduleRules.FIRST_YEAR
                + " to " + WasteScheduleRules.LAST_YEAR + ": [" + date + "]");
        }
    }

    private record Range(LocalDate from, LocalDate to) {
    }
}
