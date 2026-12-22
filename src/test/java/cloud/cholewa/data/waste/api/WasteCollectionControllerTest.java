package cloud.cholewa.data.waste.api;

import cloud.cholewa.data.config.ExceptionHandlerConfig;
import cloud.cholewa.data.error.InvalidWasteScheduleException;
import cloud.cholewa.data.error.WasteCollectionNotFoundException;
import cloud.cholewa.data.waste.service.WasteCollectionService;
import cloud.cholewa.home.model.WasteCollection;
import cloud.cholewa.home.model.WasteCollectionEntry;
import cloud.cholewa.home.model.WasteFraction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webflux.test.autoconfigure.WebFluxTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.List;

import static cloud.cholewa.home.model.WasteFraction.BIO;
import static cloud.cholewa.home.model.WasteFraction.CHRISTMAS_TREES;
import static cloud.cholewa.home.model.WasteFraction.MIXED;
import static cloud.cholewa.home.model.WasteFraction.SELECTIVE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Import(ExceptionHandlerConfig.class)
@WebFluxTest(controllers = WasteCollectionController.class)
class WasteCollectionControllerTest {

    private static final LocalDate FIRST_COLLECTION = LocalDate.of(2027, 1, 11);

    @Autowired
    private WebTestClient webTestClient;

    @MockitoBean
    private WasteCollectionService wasteCollectionService;

    //The JSON a reader gets, written out: the date as ISO text, the fractions by the values of the SDK
    //("christmas trees", not CHRISTMAS_TREES), and no mark at all while none is set
    @Test
    void should_return_the_collections_as_the_sdk_writes_them() {
        when(wasteCollectionService.collections(FIRST_COLLECTION, LocalDate.of(2027, 2, 1))).thenReturn(Mono.just(List.of(
            collection(FIRST_COLLECTION, MIXED, SELECTIVE, CHRISTMAS_TREES),
            collection(LocalDate.of(2027, 1, 25), MIXED, BIO)
        )));

        webTestClient.get()
            .uri("/household/waste/collections?from=2027-01-11&to=2027-02-01")
            .exchange()
            .expectStatus().isOk()
            .expectBody().json("""
                [
                  {"date": "2027-01-11", "fractions": ["mixed", "selective", "christmas trees"]},
                  {"date": "2027-01-25", "fractions": ["mixed", "bio"]}
                ]""", JsonCompareMode.STRICT);
    }

    @Test
    void should_leave_both_bounds_to_the_service_when_none_is_given() {
        when(wasteCollectionService.collections(null, null)).thenReturn(Mono.just(List.of()));

        webTestClient.get()
            .uri("/household/waste/collections")
            .exchange()
            .expectStatus().isOk()
            .expectBody().json("[]", JsonCompareMode.STRICT);
    }

    //a date in the form of a locale, a date that does not exist, a date with an offset - a bad request before the
    //service is asked
    @ParameterizedTest
    @ValueSource(strings = {
        "/household/waste/collections?from=11.01.2027",
        "/household/waste/collections?to=2027-02-30",
        "/household/waste/collections?from=2027-01-11%2B01:00"
    })
    void should_refuse_a_date_not_written_as_a_date(final String uri) {
        webTestClient.get()
            .uri(uri)
            .exchange()
            .expectStatus().isBadRequest();

        verifyNoInteractions(wasteCollectionService);
    }

    @Test
    void should_replace_a_year_with_the_days_of_the_body() {
        when(wasteCollectionService.replaceYear(eq(2027), any())).thenReturn(Mono.empty());

        webTestClient.put()
            .uri("/household/waste/schedule/2027")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("""
                [
                  {"date": "2027-01-11", "fractions": ["mixed", "selective", "bio"]},
                  {"date": "2027-04-24", "fractions": ["bulky"]}
                ]""")
            .exchange()
            .expectStatus().isNoContent();

        verify(wasteCollectionService).replaceYear(2027, List.of(
            entry(FIRST_COLLECTION, MIXED, SELECTIVE, BIO),
            entry(LocalDate.of(2027, 4, 24), WasteFraction.BULKY)
        ));
    }

    //the name of the code is what the dashboard words; the reason goes with it
    @Test
    void should_answer_a_refused_schedule_with_its_code_and_its_reason() {
        when(wasteCollectionService.replaceYear(anyInt(), any()))
            .thenReturn(Mono.error(new InvalidWasteScheduleException("2027-01-11 is listed twice")));

        webTestClient.put()
            .uri("/household/waste/schedule/2027")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("[]")
            .exchange()
            .expectStatus().isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].code").isEqualTo("INVALID_WASTE_SCHEDULE")
            .jsonPath("$.errors[0].details").isEqualTo("2027-01-11 is listed twice");
    }

    //a fraction the SDK does not know never reaches the service: the enum refuses it inside Jackson
    @Test
    void should_refuse_an_unknown_fraction_before_the_service_is_asked() {
        webTestClient.put()
            .uri("/household/waste/schedule/2027")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("""
                [{"date": "2027-01-11", "fractions": ["glass"]}]""")
            .exchange()
            .expectStatus().isBadRequest();

        verifyNoInteractions(wasteCollectionService);
    }

    @Test
    void should_refuse_a_year_that_is_no_number() {
        webTestClient.put()
            .uri("/household/waste/schedule/next")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("[]")
            .exchange()
            .expectStatus().isBadRequest();

        verifyNoInteractions(wasteCollectionService);
    }

    @Test
    void should_set_one_day_and_answer_it_as_it_is_stored() {
        when(wasteCollectionService.setDay(FIRST_COLLECTION, List.of(MIXED, BIO)))
            .thenReturn(Mono.just(collection(FIRST_COLLECTION, MIXED, BIO)));

        webTestClient.put()
            .uri("/household/waste/collections/2027-01-11")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("""
                {"fractions": ["mixed", "bio"]}""")
            .exchange()
            .expectStatus().isOk()
            .expectBody().json("""
                {"date": "2027-01-11", "fractions": ["mixed", "bio"]}""", JsonCompareMode.STRICT);
    }

    //a body without fractions is the service's to refuse, with its reason - not a bare validation failure
    @Test
    void should_hand_a_day_without_fractions_to_the_service() {
        when(wasteCollectionService.setDay(FIRST_COLLECTION, null))
            .thenReturn(Mono.error(new InvalidWasteScheduleException("2027-01-11 has no fraction")));

        webTestClient.put()
            .uri("/household/waste/collections/2027-01-11")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{}")
            .exchange()
            .expectStatus().isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].code").isEqualTo("INVALID_WASTE_SCHEDULE");
    }

    @Test
    void should_remove_a_day() {
        when(wasteCollectionService.removeDay(FIRST_COLLECTION)).thenReturn(Mono.empty());

        webTestClient.delete()
            .uri("/household/waste/collections/2027-01-11")
            .exchange()
            .expectStatus().isNoContent();

        verify(wasteCollectionService).removeDay(FIRST_COLLECTION);
    }

    @Test
    void should_answer_a_day_that_is_not_stored_with_its_code() {
        when(wasteCollectionService.removeDay(FIRST_COLLECTION))
            .thenReturn(Mono.error(WasteCollectionNotFoundException.forDate(FIRST_COLLECTION)));

        webTestClient.delete()
            .uri("/household/waste/collections/2027-01-11")
            .exchange()
            .expectStatus().isNotFound()
            .expectBody()
            .jsonPath("$.errors[0].code").isEqualTo("NOT_FOUND_WASTE_COLLECTION");
    }

    private static WasteCollection collection(final LocalDate date, final WasteFraction... fractions) {
        return WasteCollection.builder().date(date).fractions(List.of(fractions)).build();
    }

    private static WasteCollectionEntry entry(final LocalDate date, final WasteFraction... fractions) {
        return WasteCollectionEntry.builder().date(date).fractions(List.of(fractions)).build();
    }
}
