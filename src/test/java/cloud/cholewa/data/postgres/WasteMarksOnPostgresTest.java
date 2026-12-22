package cloud.cholewa.data.postgres;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

//The marks of a waste collection day (HAS-625, V29) on a real PostgreSQL, through the API: the conditional updates
//(the first confirmation and the first reminder stay), the undo, the marks surviving a rewrite of the year and of the
//day, the answer leaving out a mark not set, and the checks of V29
class WasteMarksOnPostgresTest extends OnPostgres {

    private static final String MARKS = "SELECT put_out_at, put_out_by, advance_reminded_at, evening_reminded_at"
        + " FROM waste_collections WHERE date = '2027-01-11'";

    @Autowired
    private WebTestClient webTestClient;

    @BeforeEach
    void storeADayAndAMember() {
        webTestClient.put()
            .uri("/household/waste/collections/2027-01-11")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{\"fractions\": [\"mixed\", \"bio\"]}")
            .exchange()
            .expectStatus().isOk();
        member("Anna", "+48500000001");
        member("Jan", "+48500000002");
    }

    //the member as the registry spells the name, whatever the case it was given in; the first press stays
    @Test
    void should_keep_the_first_confirmation_who_and_when() {
        putOut("anna").expectStatus().isNoContent();
        final Map<String, Object> first = row(MARKS);

        putOut("Jan").expectStatus().isNoContent();

        assertThat(first).containsEntry("put_out_by", "Anna");
        assertThat(first.get("put_out_at")).isNotNull();
        assertThat(row(MARKS)).isEqualTo(first);
    }

    @Test
    void should_clear_a_confirmation_and_take_a_new_one() {
        putOut("Anna").expectStatus().isNoContent();

        webTestClient.delete().uri("/household/waste/collections/2027-01-11/put-out").exchange()
            .expectStatus().isNoContent();
        assertThat(row(MARKS)).containsEntry("put_out_at", null).containsEntry("put_out_by", null);

        putOut("Jan").expectStatus().isNoContent();
        assertThat(row(MARKS)).containsEntry("put_out_by", "Jan");
    }

    @Test
    void should_answer_an_undo_of_a_day_not_confirmed_as_done() {
        webTestClient.delete().uri("/household/waste/collections/2027-01-11/put-out").exchange()
            .expectStatus().isNoContent();
    }

    //each reminder once: the second mark keeps the first time, and the other reminder is a mark of its own
    @Test
    void should_mark_each_reminder_once() {
        reminded("advance").expectStatus().isNoContent();
        final Object advance = row(MARKS).get("advance_reminded_at");
        assertThat(advance).isNotNull();
        assertThat(row(MARKS)).containsEntry("evening_reminded_at", null);

        reminded("advance").expectStatus().isNoContent();
        reminded("evening").expectStatus().isNoContent();

        assertThat(row(MARKS)).containsEntry("advance_reminded_at", advance);
        assertThat(row(MARKS).get("evening_reminded_at")).isNotNull();
    }

    //a mark not set is left out of the answer, a mark set is there in the local time of the house
    @Test
    void should_answer_the_marks_that_are_set() {
        webTestClient.get()
            .uri("/household/waste/collections?from=2027-01-11&to=2027-01-12")
            .exchange()
            .expectStatus().isOk()
            .expectBody().json("""
                [{"date": "2027-01-11", "fractions": ["mixed", "bio"]}]""", JsonCompareMode.STRICT);

        putOut("Anna");
        reminded("evening");

        webTestClient.get()
            .uri("/household/waste/collections?from=2027-01-11&to=2027-01-12")
            .exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$[0].putOutBy").isEqualTo("Anna")
            .jsonPath("$[0].putOutAt").isNotEmpty()
            .jsonPath("$[0].eveningRemindedAt").isNotEmpty()
            .jsonPath("$[0].advanceRemindedAt").doesNotExist();
    }

    //the writes of the schedule name the fractions alone, so a day written again keeps every mark
    @Test
    void should_keep_the_marks_through_a_rewrite_of_the_year_and_of_the_day() {
        putOut("Anna");
        reminded("advance");
        reminded("evening");
        final Map<String, Object> marked = row(MARKS);

        webTestClient.put()
            .uri("/household/waste/schedule/2027")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("[{\"date\": \"2027-01-11\", \"fractions\": [\"mixed\"]}]")
            .exchange()
            .expectStatus().isNoContent();
        assertThat(row(MARKS)).isEqualTo(marked);

        webTestClient.put()
            .uri("/household/waste/collections/2027-01-11")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{\"fractions\": [\"bio\"]}")
            .exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.putOutBy").isEqualTo("Anna");
        assertThat(row(MARKS)).isEqualTo(marked);
    }

    //the name stays history: a removed member leaves the confirmation as it was
    @Test
    void should_keep_the_confirmation_of_a_member_removed() {
        putOut("Anna");

        webTestClient.delete().uri("/household/member/Anna").exchange().expectStatus().is2xxSuccessful();

        assertThat(row(MARKS)).containsEntry("put_out_by", "Anna");
    }

    //all three writes answer a day that is not stored with its code; an unknown member is no confirmation
    @Test
    void should_answer_a_day_not_stored_and_a_member_unknown() {
        webTestClient.put().uri("/household/waste/collections/2027-01-12/put-out?member=Anna").exchange()
            .expectStatus().isNotFound()
            .expectBody().jsonPath("$.errors[0].code").isEqualTo("NOT_FOUND_WASTE_COLLECTION");
        webTestClient.delete().uri("/household/waste/collections/2027-01-12/put-out").exchange()
            .expectStatus().isNotFound()
            .expectBody().jsonPath("$.errors[0].code").isEqualTo("NOT_FOUND_WASTE_COLLECTION");
        webTestClient.put().uri("/household/waste/collections/2027-01-12/reminded?kind=advance").exchange()
            .expectStatus().isNotFound()
            .expectBody().jsonPath("$.errors[0].code").isEqualTo("NOT_FOUND_WASTE_COLLECTION");

        putOut("Nobody").expectStatus().isNotFound()
            .expectBody().jsonPath("$.errors[0].code").isEqualTo("NOT_FOUND_HOUSEHOLD_MEMBER");
        assertThat(row(MARKS)).containsEntry("put_out_at", null);
    }

    //what a row written past the API may not hold: a time without a name, a name without a time, a name too short
    @Test
    void should_refuse_marks_the_schema_does_not_take() {
        assertThatThrownBy(() -> execute(
            "UPDATE waste_collections SET put_out_at = now() WHERE date = '2027-01-11'"))
            .hasMessageContaining("waste_collections_put_out_together");
        assertThatThrownBy(() -> execute(
            "UPDATE waste_collections SET put_out_by = 'Anna' WHERE date = '2027-01-11'"))
            .hasMessageContaining("waste_collections_put_out_together");
        assertThatThrownBy(() -> execute(
            "UPDATE waste_collections SET put_out_at = now(), put_out_by = 'An' WHERE date = '2027-01-11'"))
            .hasMessageContaining("waste_collections_put_out_by_name");
    }

    private WebTestClient.ResponseSpec putOut(final String member) {
        return webTestClient.put()
            .uri("/household/waste/collections/2027-01-11/put-out?member={member}", member)
            .exchange();
    }

    private WebTestClient.ResponseSpec reminded(final String kind) {
        return webTestClient.put()
            .uri("/household/waste/collections/2027-01-11/reminded?kind={kind}", kind)
            .exchange();
    }

    private void member(final String name, final String phone) {
        webTestClient.post()
            .uri("/household/member")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{\"name\": \"" + name + "\", \"phone\": \"" + phone + "\", \"active\": true}")
            .exchange()
            .expectStatus().isCreated();
    }
}
