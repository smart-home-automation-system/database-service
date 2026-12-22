package cloud.cholewa.data.waste.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.List;

//The recipients of the waste reminders (V29, HAS-625): members of the household, referenced by their id. Names are
//matched with PostgreSQL's upper() on both sides, as V10 keeps them unique - never a Java toUpperCase, which disagrees
//for some letters. Every statement is one, so nothing a second caller does gets between its parts
@Repository
@RequiredArgsConstructor
public class WasteRecipientRepository {

    //the recipients by the names the registry spells now
    private static final String RECIPIENTS = """
        SELECT m.name
        FROM waste_recipients r
            JOIN household_members m ON m.id = r.member_id
        ORDER BY upper(m.name)""";

    //each name asked for, in the order given, with the member it names - none when it names nobody
    private static final String LOOK_UP = """
        SELECT i.requested, m.name, m.active
        FROM unnest(CAST(:names AS TEXT[])) WITH ORDINALITY AS i(requested, position)
            LEFT JOIN household_members m ON upper(m.name) = upper(i.requested)
        ORDER BY i.position""";

    //The list becomes the members named, in one statement: a recipient not named goes, a named one not yet a recipient
    //comes, one that stays keeps its row. Only members switched on - a member switched off after the check is left
    //out rather than written
    private static final String REPLACE = """
        WITH wanted AS (
            SELECT id FROM household_members
            WHERE active AND upper(name) IN (SELECT upper(n) FROM unnest(CAST(:names AS TEXT[])) AS i(n))
        ), removed AS (
            DELETE FROM waste_recipients r WHERE NOT EXISTS (SELECT 1 FROM wanted w WHERE w.id = r.member_id)
        )
        INSERT INTO waste_recipients (member_id, created_at)
        SELECT id, :createdAt FROM wanted
        ON CONFLICT (member_id) DO NOTHING""";

    private static final String NAMES = "names";

    private final R2dbcEntityTemplate template;

    public Flux<String> findNames() {
        return template.getDatabaseClient().sql(RECIPIENTS)
            .map((row, metadata) -> row.get("name", String.class))
            .all();
    }

    public Flux<NamedMember> lookUp(final List<String> names) {
        return template.getDatabaseClient().sql(LOOK_UP)
            .bind(NAMES, names.toArray(String[]::new))
            .map((row, metadata) -> new NamedMember(
                row.get("requested", String.class),
                row.get("name", String.class),
                Boolean.TRUE.equals(row.get("active", Boolean.class))))
            .all();
    }

    public Mono<Void> replace(final List<String> names, final LocalDateTime createdAt) {
        return template.getDatabaseClient().sql(REPLACE)
            .bind(NAMES, names.toArray(String[]::new))
            .bind("createdAt", createdAt)
            .then();
    }

    //a name asked for and the member it names: name null when it names nobody
    public record NamedMember(String requested, String name, boolean active) {
    }
}
