package cloud.cholewa.data.postgres;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

//The waste collections (HAS-624) on a real PostgreSQL, through the API: the statement of a whole year (a CTE that
//removes and an INSERT ... ON CONFLICT that writes, both PostgreSQL's own), the array column of the fractions read and
//written as the constant names, the range of the read, and the checks of V28
class WasteCollectionsOnPostgresTest extends OnPostgres {

    private static final String FRACTIONS = "SELECT date, array_to_string(fractions, ',') AS fractions, created_at"
        + " FROM waste_collections ORDER BY date";

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void should_store_a_year_as_its_days() {
        replace(2027, """
            [
              {"date": "2027-01-11", "fractions": ["mixed", "selective", "christmas trees"]},
              {"date": "2027-01-25", "fractions": ["mixed", "bio"]}
            ]""");

        assertThat(rows(FRACTIONS))
            .extracting(day -> day.get("date"), day -> day.get("fractions"))
            .containsExactly(
                tuple(LocalDate.of(2027, 1, 11), "MIXED,SELECTIVE,CHRISTMAS_TREES"),
                tuple(LocalDate.of(2027, 1, 25), "MIXED,BIO"));
        assertThat(rows(FRACTIONS)).allSatisfy(day -> assertThat(day.get("created_at")).isNotNull());
    }

    //the year written again: a day left out goes, a day kept keeps its row (its time - and the marks of HAS-625), a
    //new one comes; the days of the years around it are not touched
    @Test
    void should_replace_only_the_days_of_its_year_and_keep_the_rows_of_the_days_that_stay() {
        replace(2026, """
            [{"date": "2026-12-28", "fractions": ["mixed"]}]""");
        replace(2028, """
            [{"date": "2028-01-03", "fractions": ["mixed"]}]""");
        replace(2027, """
            [
              {"date": "2027-01-11", "fractions": ["mixed"]},
              {"date": "2027-01-25", "fractions": ["bio"]}
            ]""");
        final Object keptSince = row("SELECT created_at FROM waste_collections WHERE date = '2027-01-11'").get("created_at");

        replace(2027, """
            [
              {"date": "2027-01-11", "fractions": ["mixed", "selective"]},
              {"date": "2027-02-08", "fractions": ["textiles"]}
            ]""");

        assertThat(rows(FRACTIONS))
            .extracting(day -> day.get("date").toString() + " " + day.get("fractions"))
            .containsExactly(
                "2026-12-28 MIXED",
                "2027-01-11 MIXED,SELECTIVE",
                "2027-02-08 TEXTILES",
                "2028-01-03 MIXED");
        assertThat(row("SELECT created_at FROM waste_collections WHERE date = '2027-01-11'"))
            .containsEntry("created_at", keptSince);
    }

    @Test
    void should_clear_a_year_written_without_days() {
        replace(2027, """
            [{"date": "2027-01-11", "fractions": ["mixed"]}]""");

        replace(2027, "[]");

        assertThat(rows(FRACTIONS)).isEmpty();
    }

    //a refused year writes nothing - the days stored before stay as they were
    @Test
    void should_keep_the_stored_year_when_a_new_one_is_refused() {
        replace(2027, """
            [{"date": "2027-01-11", "fractions": ["mixed"]}]""");

        webTestClient.put()
            .uri("/household/waste/schedule/2027")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("""
                [{"date": "2027-01-25", "fractions": ["mixed"]}, {"date": "2028-01-03", "fractions": ["mixed"]}]""")
            .exchange()
            .expectStatus().isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].code").isEqualTo("INVALID_WASTE_SCHEDULE")
            .jsonPath("$.errors[0].details").isEqualTo("2028-01-03 is not a day of 2027");

        assertThat(rows(FRACTIONS)).extracting(day -> day.get("date")).containsExactly(LocalDate.of(2027, 1, 11));
    }

    //the start included, the end not, in the order of the calendar
    @Test
    void should_answer_a_range_with_the_days_between_its_start_and_its_end() {
        replace(2027, """
            [
              {"date": "2027-02-08", "fractions": ["mixed"]},
              {"date": "2027-01-10", "fractions": ["bio"]},
              {"date": "2027-01-11", "fractions": ["mixed", "selective"]},
              {"date": "2027-01-25", "fractions": ["bulky"]}
            ]""");

        webTestClient.get()
            .uri("/household/waste/collections?from=2027-01-11&to=2027-02-08")
            .exchange()
            .expectStatus().isOk()
            .expectBody().json("""
                [
                  {"date": "2027-01-11", "fractions": ["mixed", "selective"]},
                  {"date": "2027-01-25", "fractions": ["bulky"]}
                ]""", JsonCompareMode.STRICT);
    }

    @Test
    void should_set_a_day_once_and_change_its_fractions_when_it_is_set_again() {
        setDay("2027-01-11", "[\"mixed\"]");
        final Object since = row(FRACTIONS).get("created_at");

        setDay("2027-01-11", "[\"bio\", \"textiles\"]")
            .jsonPath("$.date").isEqualTo("2027-01-11")
            .jsonPath("$.fractions[0]").isEqualTo("bio")
            .jsonPath("$.fractions[1]").isEqualTo("textiles");

        assertThat(row(FRACTIONS))
            .containsEntry("fractions", "BIO,TEXTILES")
            .containsEntry("created_at", since);
    }

    @Test
    void should_remove_a_day_and_answer_a_second_removal_as_not_found() {
        setDay("2027-01-11", "[\"mixed\"]");
        setDay("2027-01-25", "[\"bio\"]");

        webTestClient.delete().uri("/household/waste/collections/2027-01-11").exchange().expectStatus().isNoContent();

        assertThat(rows(FRACTIONS)).extracting(day -> day.get("date")).containsExactly(LocalDate.of(2027, 1, 25));
        webTestClient.delete()
            .uri("/household/waste/collections/2027-01-11")
            .exchange()
            .expectStatus().isNotFound()
            .expectBody()
            .jsonPath("$.errors[0].code").isEqualTo("NOT_FOUND_WASTE_COLLECTION");
    }

    //what a row written past the API may not hold: no fraction, a NULL among them, more than six
    @Test
    void should_refuse_a_row_the_schema_does_not_take() {
        assertThatThrownBy(() -> execute(
            "INSERT INTO waste_collections VALUES ('2027-01-11', '{}', now())"))
            .hasMessageContaining("waste_collections_fractions_count");
        assertThatThrownBy(() -> execute(
            "INSERT INTO waste_collections VALUES ('2027-01-11', ARRAY['MIXED', NULL], now())"))
            .hasMessageContaining("waste_collections_fractions_no_null");
        assertThatThrownBy(() -> execute(
            "INSERT INTO waste_collections VALUES ('2027-01-11', ARRAY['A', 'B', 'C', 'D', 'E', 'F', 'G'], now())"))
            .hasMessageContaining("waste_collections_fractions_count");
    }

    private void replace(final int year, final String body) {
        webTestClient.put()
            .uri("/household/waste/schedule/{year}", year)
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(body)
            .exchange()
            .expectStatus().isNoContent();
    }

    private WebTestClient.BodyContentSpec setDay(final String date, final String fractions) {
        return webTestClient.put()
            .uri("/household/waste/collections/{date}", date)
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{\"fractions\": " + fractions + "}")
            .exchange()
            .expectStatus().isOk()
            .expectBody();
    }
}
