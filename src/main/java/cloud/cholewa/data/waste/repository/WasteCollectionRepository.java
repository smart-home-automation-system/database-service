package cloud.cholewa.data.waste.repository;

import cloud.cholewa.data.waste.model.WasteCollectionEntity;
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

    private static final String DATE = "date";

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

    //as every enum of this database is stored: the name of the constant
    private static List<String> names(final List<WasteFraction> fractions) {
        return fractions.stream().map(WasteFraction::name).toList();
    }
}
