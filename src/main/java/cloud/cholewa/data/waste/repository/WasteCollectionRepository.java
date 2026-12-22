package cloud.cholewa.data.waste.repository;

import cloud.cholewa.data.waste.model.WasteCollectionEntity;
import cloud.cholewa.data.waste.model.WasteReminder;
import cloud.cholewa.home.model.WasteFraction;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

//The collection days of the schedule (V28). Not an R2dbcRepository, for the reason of DayOffRepository: the key is
//the day a client names, and save() of an entity whose id is set is always an UPDATE. Every write is one statement,
//so nothing a second caller does can get between its parts
@Repository
@RequiredArgsConstructor
public class WasteCollectionRepository {

    //A whole year in one statement - one transaction: the days of the year the body leaves out are removed, the days
    //it names are written, a day stored already keeps its row and gets the fractions of the body (the marks of
    //HAS-625 stay). The days come as two arrays of the same length, a fraction list as the constant names joined
    //by commas (no name holds one) - PostgreSQL unnests no array of arrays of different lengths
    private static final String REPLACE_YEAR = """
        WITH incoming AS (
            SELECT CAST(day AS DATE) AS date, string_to_array(fractions, ',') AS fractions
            FROM unnest(CAST(:dates AS TEXT[]), CAST(:fractions AS TEXT[])) AS i(day, fractions)
        ), removed AS (
            DELETE FROM waste_collections w
            WHERE w.date >= :from AND w.date < :to
                AND NOT EXISTS (SELECT 1 FROM incoming i WHERE i.date = w.date)
        )
        INSERT INTO waste_collections (date, fractions, created_at)
        SELECT date, fractions, :createdAt FROM incoming
        ON CONFLICT (date) DO UPDATE SET fractions = EXCLUDED.fractions""";

    //one day: a day stored already keeps its row, its time and its marks
    private static final String SET_DAY = """
        INSERT INTO waste_collections (date, fractions, created_at)
        VALUES (:date, CAST(:fractions AS TEXT[]), :createdAt)
        ON CONFLICT (date) DO UPDATE SET fractions = EXCLUDED.fractions""";

    //HAS-625: the first confirmation stays, who and when - a second press changes nothing
    private static final String MARK_PUT_OUT = """
        UPDATE waste_collections
        SET put_out_at = COALESCE(put_out_at, :at),
            put_out_by = CASE WHEN put_out_at IS NULL THEN :member ELSE put_out_by END
        WHERE date = :date""";

    //the undo of a confirmation pressed by mistake; a day not confirmed stays as it is
    private static final String CLEAR_PUT_OUT = """
        UPDATE waste_collections SET put_out_at = NULL, put_out_by = NULL
        WHERE date = :date""";

    //each reminder once: the first time stays. A statement each, never a column named by the caller
    private static final String MARK_ADVANCE_REMINDED = """
        UPDATE waste_collections SET advance_reminded_at = COALESCE(advance_reminded_at, :at)
        WHERE date = :date""";

    private static final String MARK_EVENING_REMINDED = """
        UPDATE waste_collections SET evening_reminded_at = COALESCE(evening_reminded_at, :at)
        WHERE date = :date""";

    private static final String DATE = "date";
    private static final String AT = "at";

    private final R2dbcEntityTemplate template;

    //the days of a range, the start included and the end not, in the order of the calendar
    public Flux<WasteCollectionEntity> findAllBetween(final LocalDate from, final LocalDate to) {
        return template.select(
            Query.query(Criteria.where(DATE).greaterThanOrEquals(from).and(DATE).lessThan(to)).sort(Sort.by(DATE)),
            WasteCollectionEntity.class
        );
    }

    public Mono<WasteCollectionEntity> findByDate(final LocalDate date) {
        return template.selectOne(Query.query(Criteria.where(DATE).is(date)), WasteCollectionEntity.class);
    }

    //the days of the range from - to (the end not included) become the days given, each once
    public Mono<Void> replaceBetween(
        final LocalDate from,
        final LocalDate to,
        final Collection<WasteCollectionEntity> days,
        final LocalDateTime createdAt
    ) {
        return template.getDatabaseClient().sql(REPLACE_YEAR)
            .bind("dates", days.stream().map(day -> day.getDate().toString()).toArray(String[]::new))
            .bind("fractions", days.stream().map(day -> String.join(",", names(day.getFractions()))).toArray(String[]::new))
            .bind("from", from)
            .bind("to", to)
            .bind("createdAt", createdAt)
            .then();
    }

    public Mono<Void> set(final LocalDate date, final List<WasteFraction> fractions, final LocalDateTime createdAt) {
        return template.getDatabaseClient().sql(SET_DAY)
            .bind(DATE, date)
            .bind("fractions", names(fractions).toArray(String[]::new))
            .bind("createdAt", createdAt)
            .then();
    }

    //the number of rows that went: none when the day was not stored
    public Mono<Long> deleteByDate(final LocalDate date) {
        return template.delete(Query.query(Criteria.where(DATE).is(date)), WasteCollectionEntity.class);
    }

    //HAS-625: each mark one statement on the row of the day - the number of rows it found: none when the day is not
    //stored, one whether the mark was set now or before (PostgreSQL counts the rows matched)
    public Mono<Long> markPutOut(final LocalDate date, final LocalDateTime at, final String member) {
        return template.getDatabaseClient().sql(MARK_PUT_OUT)
            .bind(DATE, date)
            .bind(AT, at)
            .bind("member", member)
            .fetch()
            .rowsUpdated();
    }

    public Mono<Long> clearPutOut(final LocalDate date) {
        return template.getDatabaseClient().sql(CLEAR_PUT_OUT)
            .bind(DATE, date)
            .fetch()
            .rowsUpdated();
    }

    public Mono<Long> markReminded(final LocalDate date, final WasteReminder reminder, final LocalDateTime at) {
        final String statement = reminder == WasteReminder.ADVANCE ? MARK_ADVANCE_REMINDED : MARK_EVENING_REMINDED;
        return template.getDatabaseClient().sql(statement)
            .bind(DATE, date)
            .bind(AT, at)
            .fetch()
            .rowsUpdated();
    }

    //as every enum of this database is stored: the name of the constant
    private static List<String> names(final List<WasteFraction> fractions) {
        return fractions.stream().map(WasteFraction::name).toList();
    }
}
