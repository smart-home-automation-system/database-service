package cloud.cholewa.data.postgres;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.reactive.server.WebTestClient;

import static org.assertj.core.api.Assertions.assertThat;

//The recipients of the waste reminders (HAS-625, V29) on a real PostgreSQL, through the API: the names matched with
//upper() on both sides, the list replaced in one statement (a CTE that removes and an INSERT ... ON CONFLICT), a row
//that stays kept, and a removed member taken off the list by the foreign key
class WasteRecipientsOnPostgresTest extends OnPostgres {

    private static final String RECIPIENTS = "SELECT m.name, r.created_at FROM waste_recipients r"
        + " JOIN household_members m ON m.id = r.member_id ORDER BY m.name";

    @Autowired
    private WebTestClient webTestClient;

    @BeforeEach
    void storeTheMembers() {
        member("Anna", "+48500000001");
        member("Jan", "+48500000002");
        member("Ewa", "+48500000003");
    }

    @Test
    void should_answer_an_empty_list_while_nobody_is_named() {
        webTestClient.get().uri("/household/waste/recipients").exchange()
            .expectStatus().isOk()
            .expectBody().json("[]", JsonCompareMode.STRICT);
    }

    //the names in any case, answered as the registry spells them, in the order of the names
    @Test
    void should_store_the_members_named_whatever_the_case() {
        replace("[\"jan\", \"ANNA\"]")
            .expectStatus().isOk()
            .expectBody().json("[\"Anna\", \"Jan\"]", JsonCompareMode.STRICT);

        webTestClient.get().uri("/household/waste/recipients").exchange()
            .expectStatus().isOk()
            .expectBody().json("[\"Anna\", \"Jan\"]", JsonCompareMode.STRICT);
    }

    //a recipient not named goes, a new one comes, one that stays keeps its row
    @Test
    void should_replace_the_list_whole_and_keep_the_rows_that_stay() {
        replace("[\"Anna\", \"Jan\"]").expectStatus().isOk();
        final Object annaSince = rows(RECIPIENTS).getFirst().get("created_at");

        replace("[\"Anna\", \"Ewa\"]").expectStatus().isOk();

        assertThat(rows(RECIPIENTS)).extracting(row -> row.get("name")).containsExactly("Anna", "Ewa");
        assertThat(rows(RECIPIENTS).getFirst()).containsEntry("created_at", annaSince);
    }

    @Test
    void should_clear_the_list_written_empty() {
        replace("[\"Anna\"]").expectStatus().isOk();

        replace("[]").expectStatus().isOk().expectBody().json("[]", JsonCompareMode.STRICT);

        assertThat(rows(RECIPIENTS)).isEmpty();
    }

    //a refused list writes nothing - the list stored before stays as it was
    @Test
    void should_refuse_a_name_of_nobody_a_member_switched_off_and_a_member_named_twice() {
        replace("[\"Anna\"]").expectStatus().isOk();
        webTestClient.post().uri("/household/member/Ewa/deactivate").exchange().expectStatus().isOk();

        refused("[\"Jan\", \"Piotr\"]", "No household member named [Piotr]");
        refused("[\"Jan\", \"Ewa\"]", "[Ewa] is switched off");
        refused("[\"Jan\", \"jan\"]", "[Jan] is listed twice");
        refused("[\"Jan\", \" \"]", "A recipient has no name");

        assertThat(rows(RECIPIENTS)).extracting(row -> row.get("name")).containsExactly("Anna");
    }

    //a member switched off later stays on the list - the reader decides; a member removed is taken off it
    @Test
    void should_keep_a_member_switched_off_and_drop_a_member_removed() {
        replace("[\"Anna\", \"Jan\"]").expectStatus().isOk();

        webTestClient.post().uri("/household/member/Jan/deactivate").exchange().expectStatus().isOk();
        webTestClient.delete().uri("/household/member/Anna").exchange().expectStatus().is2xxSuccessful();

        webTestClient.get().uri("/household/waste/recipients").exchange()
            .expectStatus().isOk()
            .expectBody().json("[\"Jan\"]", JsonCompareMode.STRICT);
    }

    private void refused(final String body, final String details) {
        replace(body)
            .expectStatus().isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].code").isEqualTo("INVALID_WASTE_RECIPIENTS")
            .jsonPath("$.errors[0].details").isEqualTo(details);
    }

    private WebTestClient.ResponseSpec replace(final String body) {
        return webTestClient.put()
            .uri("/household/waste/recipients")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(body)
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
